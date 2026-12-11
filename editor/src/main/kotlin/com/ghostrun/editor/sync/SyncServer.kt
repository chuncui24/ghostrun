package com.ghostrun.editor.sync

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.sync.TrackFingerprint
import com.ghostrun.editor.server.EditorLogStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executors

/**
 * 局域网配对 / 同步服务（PR-C1）。
 *
 * 为什么和 [com.ghostrun.editor.server.EditorApiServer] 分开：
 * - 编辑器主 API（8787）只监听 127.0.0.1，暴露出去等于把整个路线库给同网段；
 * - 这里单独绑一个端口、只挂配对与同步路由，未配对时唯一可访问的是 `/api/info`；
 * - 浏览器请求一律拒绝（带 `Origin` 头即 403），只接受手机原生客户端。
 *
 * 路由：
 *   GET  /api/info        设备名 / 版本 / 配对窗口是否打开（无需令牌）
 *   POST /api/pair        {pin, deviceId, deviceName} → {token}
 *   GET  /api/sync/state  同步状态（需要 X-GhostRun-Token）
 *   GET  /api/sync/tracks           路线元数据列表（需要令牌）
 *   GET  /api/sync/tracks/{id}      单条路线 + 指纹（需要令牌）
 *   PUT  /api/sync/tracks/{id}      {baseHash, track} 上行写入（需要令牌，带乐观锁）
 *   GET  /api/sync/commands?wait=25 手机长轮询「电脑发起的同步」（需要令牌）
 *   POST /api/sync/commands/{id}/result  手机回报同步结果（需要令牌）
 *
 * 电脑主动推/拉手机走「命令队列」而不是反向连手机：手机不是服务端，后台也起不了
 * 稳定监听；手机前台长轮询 `commands`，电脑把请求排进队列，手机取走后跑同一套同步引擎。
 *
 * 数据面从 PR-C2 起接在 `/api/sync/tracks*` 上；没有传 [tracks] 时这些路由返回 404，
 * 单测里只测配对通道时不必准备数据目录。
 */
class SyncServer(
    private val preferredPort: Int,
    private val pairing: SyncPairing,
    private val deviceName: String,
    private val version: String,
    private val tracks: SyncTrackStore? = null,
    private val logs: EditorLogStore? = null,
    private val stateProvider: () -> JSONObject = { JSONObject() },
    private val onPaired: (SyncPairing.Device) -> Unit = {},
    private val onCommandResult: (id: String, summary: String) -> Unit = { _, _ -> },
    private val log: (String) -> Unit = {},
) : Closeable {

    private var server: HttpServer? = null

    /** 长轮询用的执行器，close() 里必须一起关。 */
    private var executor: java.util.concurrent.ExecutorService? = null

    /** 当前等待手机取走的同步命令；同一时间只允许一个，避免连点叠加。 */
    private data class PendingCommand(val id: String, val mode: String, var delivered: Boolean = false)

    private val commandLock = Object()
    private var pendingCommand: PendingCommand? = null

    /** 实际监听的端口；端口被占时会往后顺延。 */
    var boundPort: Int = 0
        private set

    fun start(): Int {
        val s = bind()
        s.createContext("/api/") { exchange -> handle(exchange) }
        s.createContext("/") { exchange ->
            respondJson(exchange, 404, error("not_found"))
        }
        // 长轮询会把工作线程阻塞最多 30 秒。固定 5 线程的池在手机切前后台、
        // 残留几条没断开的旧连接时会瞬间耗尽，之后手机取路线 / 回报结果全部被堵死。
        // 虚拟线程按任务创建、不占平台线程，阻塞等待正是它的预期用法。
        s.executor = Executors.newVirtualThreadPerTaskExecutor()
        s.start()
        server = s
        boundPort = s.address.port
        return boundPort
    }

    override fun close() {
        runCatching { server?.stop(0) }
        server = null
        synchronized(commandLock) {
            pendingCommand = null
            commandLock.notifyAll()
        }
        // 以前只 stop 了 HttpServer，executor 从不关闭：每次重启服务都会留下一批
        // 还在跑长轮询的线程。必须显式 shutdownNow。
        runCatching { executor?.shutdownNow() }
        executor = null
    }

    /**
     * 电脑侧发起一次同步：排进队列，等手机前台长轮询取走。
     *
     * [mode] 是手机视角：`push` = 手机把本地路线推到电脑，`pull` = 手机从电脑拉，
     * `both` = 双向（手机设置页的手动同步就是这一档）。
     */
    fun requestSync(mode: String): String {
        val id = UUID.randomUUID().toString()
        synchronized(commandLock) {
            pendingCommand = PendingCommand(id, mode)
            commandLock.notifyAll()
        }
        log("已请求手机同步：$mode")
        return id
    }

    /** 依次尝试 preferredPort 起 20 个端口，都被占就交给系统分配。 */
    private fun bind(): HttpServer {
        var last: Throwable? = null
        for (port in preferredPort until preferredPort + PORT_TRIES) {
            if (port !in PORT_RANGE) continue
            try {
                return HttpServer.create(InetSocketAddress("0.0.0.0", port), 0)
            } catch (t: Throwable) {
                last = t
            }
        }
        return try {
            HttpServer.create(InetSocketAddress("0.0.0.0", 0), 0)
        } catch (t: Throwable) {
            throw last ?: t
        }
    }

    private fun handle(exchange: HttpExchange) {
        try {
            // 任意浏览器页面都带 Origin；手机原生请求不带。
            // 拒绝浏览器可以同时挡掉 DNS rebinding 和恶意网页的跨站请求。
            if (exchange.requestHeaders.getFirst("Origin") != null) {
                respondJson(exchange, 403, error("origin_not_allowed"))
                return
            }
            // Origin 只在 CORS 请求里出现。<img src> / <script src> 这类简单跨站 GET
            // 不带 Origin，而 DNS rebinding 之后的请求连 Sec-Fetch-Site 都会变成 same-origin，
            // 所以再加一道：浏览器显式标了跨站就直接拒。手机原生请求不带这个头。
            val fetchSite = exchange.requestHeaders.getFirst("Sec-Fetch-Site")?.trim()
            if (fetchSite != null &&
                !fetchSite.equals("same-origin", ignoreCase = true) &&
                !fetchSite.equals("none", ignoreCase = true)
            ) {
                respondJson(exchange, 403, error("origin_not_allowed"))
                return
            }
            exchange.responseHeaders.add("Cache-Control", "no-store")

            val path = exchange.requestURI.path
            val method = exchange.requestMethod.uppercase()
            when {
                method == "GET" && path == "/api/info" -> handleInfo(exchange)
                method == "POST" && path == "/api/pair" -> handlePair(exchange)
                method == "GET" && path == "/api/sync/state" -> handleState(exchange)
                method == "GET" && path == "/api/sync/tracks" -> handleTracks(exchange)
                method == "POST" && path == "/api/sync/logs" -> handleUploadLogs(exchange)
                method == "GET" && path == "/api/sync/commands" -> handleCommands(exchange)
                method == "POST" && path.startsWith(COMMANDS_PREFIX) &&
                    path.endsWith("/result") ->
                    handleCommandResult(exchange, path.removePrefix(COMMANDS_PREFIX).removeSuffix("/result"))
                path.startsWith(TRACKS_PREFIX) -> handleTrackById(exchange, method, path.removePrefix(TRACKS_PREFIX))
                else -> respondJson(exchange, 404, error("not_found"))
            }
        } catch (t: Throwable) {
            runCatching {
                respondJson(exchange, 500, error("internal_error"))
            }
            log("同步服务处理失败：${t.message ?: t.javaClass.simpleName}")
        } finally {
            exchange.close()
        }
    }

    private fun handleInfo(exchange: HttpExchange) {
        val body = JSONObject()
            .put("ok", true)
            .put("service", SERVICE)
            .put("apiVersion", API_VERSION)
            .put("version", version)
            .put("name", deviceName)
            .put("pairingOpen", pairing.pairingOpen())
            .put("pairedCount", pairing.devices().size)
        respondJson(exchange, 200, body)
    }

    private fun handlePair(exchange: HttpExchange) {
        val raw = readBody(exchange) ?: run {
            respondJson(exchange, 413, error("body_too_large"))
            return
        }
        val src = runCatching { JSONObject(raw) }.getOrNull() ?: run {
            respondJson(exchange, 400, error("invalid_json"))
            return
        }

        val pin = src.optString("pin").trim()
        val deviceId = src.optString("deviceId").trim()
        val deviceName = src.optString("deviceName").trim()
        if (pin.length != 6 || !DEVICE_ID.matches(deviceId)) {
            respondJson(exchange, 400, error("invalid_request"))
            return
        }

        when (val result = pairing.pair(pin, deviceId, deviceName)) {
            is SyncPairing.PairResult.Ok -> {
                log("已配对设备：${result.device.name}")
                onPaired(result.device)
                respondJson(
                    exchange,
                    200,
                    JSONObject()
                        .put("ok", true)
                        .put("apiVersion", API_VERSION)
                        .put("token", result.device.token),
                )
            }

            is SyncPairing.PairResult.Rejected -> {
                log("配对失败：${result.reason}（剩余 ${result.remainingAttempts} 次）")
                respondJson(
                    exchange,
                    403,
                    JSONObject()
                        .put("ok", false)
                        .put("error", result.reason)
                        .put("remainingAttempts", result.remainingAttempts),
                )
            }
        }
    }

    private fun handleState(exchange: HttpExchange) {
        val device = pairing.verify(exchange.requestHeaders.getFirst(TOKEN_HEADER))
        if (device == null) {
            respondJson(exchange, 401, error("unauthorized"))
            return
        }
        val body = stateProvider()
        body.put("ok", true)
        body.put("schema", SCHEMA_VERSION)
        body.put("deviceId", device.id)
        respondJson(exchange, 200, body)
    }

    /** 路线元数据列表：只回 id/name/hash/pointCount，手机据指纹决定拉推。 */
    private fun handleTracks(exchange: HttpExchange) {
        if (!authorized(exchange)) return
        val store = tracks ?: run {
            respondJson(exchange, 404, error("sync_not_ready"))
            return
        }
        val arr = JSONArray()
        for (meta in store.list()) {
            arr.put(
                JSONObject()
                    .put("id", meta.id)
                    .put("name", meta.name)
                    .put("hash", meta.hash)
                    .put("pointCount", meta.pointCount),
            )
        }
        respondJson(
            exchange,
            200,
            JSONObject().put("ok", true).put("schema", SCHEMA_VERSION).put("tracks", arr),
        )
    }

    /**
     * 手机长轮询：有命令立刻返回，没有就挂起最多 `wait` 秒（默认 25，封顶 30）。
     *
     * 用长轮询而不是让手机每秒轮询：配对后两端都在等，频繁请求没必要；
     * 电脑点「推送」时手机通常几百毫秒内就能收到。
     */
    private fun handleCommands(exchange: HttpExchange) {
        if (!authorized(exchange)) return
        val waitSec = queryParam(exchange, "wait")?.toIntOrNull()?.coerceIn(0, MAX_COMMAND_WAIT_SEC)
            ?: DEFAULT_COMMAND_WAIT_SEC
        val command = awaitCommand(waitSec * 1000L)
        // awaitCommand 返回的是内部对象，这里才序列化成手机认识的 {id, mode}。
        val payload = command?.let {
            JSONObject().put("id", it.id).put("mode", it.mode)
        } ?: JSONObject.NULL
        try {
            respondJson(
                exchange,
                200,
                JSONObject().put("ok", true).put("command", payload),
            )
        } catch (t: Throwable) {
            // 写回失败说明这条长轮询已经死了（手机切后台 / 断网 / 进程被杀）。
            // 命令不能跟着一起丢：放回队列，让下一次真正在线的轮询取走。
            // 不放回的话，电脑点「推送」后手机永远收不到，用户只会看到一直转圈。
            if (command != null) requeueCommand(command)
            throw t
        }
    }

    /** 手机执行完命令后回报结果；只认当前队列里的同 id 命令，重复回报当成功处理。 */
    private fun handleCommandResult(exchange: HttpExchange, id: String) {
        if (!authorized(exchange)) return
        if (id.isBlank() || id.length > MAX_TRACK_ID) {
            respondJson(exchange, 400, error("invalid_request"))
            return
        }
        val raw = readBody(exchange) ?: run {
            respondJson(exchange, 413, error("body_too_large"))
            return
        }
        val src = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        val ok = src.optBoolean("ok", true)
        val summary = src.optString("summary").ifBlank {
            if (ok) "同步完成" else "同步失败"
        }
        synchronized(commandLock) {
            if (pendingCommand?.id == id) {
                pendingCommand = null
                commandLock.notifyAll()
            }
        }
        onCommandResult(id, summary)
        log("手机回报同步结果：$summary")
        respondJson(exchange, 200, JSONObject().put("ok", true))
    }

    /** 阻塞等一条还没被取走的命令；超时返回 null。 */
    private fun awaitCommand(waitMs: Long): PendingCommand? {
        val deadline = System.currentTimeMillis() + waitMs
        synchronized(commandLock) {
            while (server != null) {
                val command = pendingCommand
                if (command != null && !command.delivered) {
                    // 先占位，防止两条并发长轮询拿到同一条命令。
                    // 真正「送达」以写回成功为准，写失败由 requeueCommand 撤销。
                    command.delivered = true
                    return command
                }
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) return null
                commandLock.wait(left)
            }
            return null
        }
    }

    /**
     * 响应写回失败时撤销占位，让命令回到可被取走的状态。
     *
     * 只在仍是同一条命令时撤销：期间电脑可能已经发了新命令或手机已回报结果。
     */
    private fun requeueCommand(command: PendingCommand) {
        synchronized(commandLock) {
            if (pendingCommand?.id == command.id) {
                pendingCommand?.delivered = false
                commandLock.notifyAll()
                log("长轮询写回失败，命令已放回队列：${command.id}")
            }
        }
    }

    private fun queryParam(exchange: HttpExchange, name: String): String? =
        exchange.requestURI.rawQuery
            ?.split('&')
            ?.mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx) to part.substring(idx + 1)
            }
            ?.firstOrNull { it.first == name }
            ?.second
            ?.let { runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrNull() }

    private fun handleTrackById(exchange: HttpExchange, method: String, rawId: String) {
        if (!authorized(exchange)) return
        val store = tracks ?: run {
            respondJson(exchange, 404, error("sync_not_ready"))
            return
        }
        // requestURI.path 已经是 URI 解码后的结果，这里不能再解一次：
        // URLDecoder 会把「+」当成空格、还会把 %XX 再解一遍，
        // 导致 id 里带 + 或 % 的路线永远对不上（手机侧正是用 encodeURIComponent 发的）。
        val id = rawId
        if (id.isBlank() || id.length > MAX_TRACK_ID || '/' in id) {
            respondJson(exchange, 400, error("invalid_request"))
            return
        }
        when (method) {
            "GET" -> {
                val track = store.read(id) ?: run {
                    respondJson(exchange, 404, error("track_not_found"))
                    return
                }
                respondJson(
                    exchange,
                    200,
                    JSONObject()
                        .put("ok", true)
                        .put("schema", SCHEMA_VERSION)
                        .put("hash", TrackFingerprint.of(track))
                        .put("track", TrackJsonCodec.encodeObject(track)),
                )
            }

            "PUT" -> {
                val raw = readBody(exchange, MAX_TRACK_BODY) ?: run {
                    respondJson(exchange, 413, error("body_too_large"))
                    return
                }
                val src = runCatching { JSONObject(raw) }.getOrNull() ?: run {
                    respondJson(exchange, 400, error("invalid_json"))
                    return
                }
                val trackObj = src.optJSONObject("track") ?: run {
                    respondJson(exchange, 400, error("invalid_request"))
                    return
                }
                val track = try {
                    TrackJsonCodec.decodeObject(trackObj)
                } catch (t: Throwable) {
                    respondJson(exchange, 400, error("invalid_track").put("message", t.message.orEmpty()))
                    return
                }
                val baseHash = src.optString("baseHash").takeIf { it.isNotBlank() }
                when (val result = store.write(id, track, baseHash)) {
                    is SyncTrackStore.WriteResult.Ok -> {
                        log("收到路线：${track.name}（${track.points.size} 点）")
                        respondJson(exchange, 200, JSONObject().put("ok", true).put("hash", result.hash))
                    }

                    is SyncTrackStore.WriteResult.Conflict -> {
                        respondJson(
                            exchange,
                            409,
                            JSONObject()
                                .put("ok", false)
                                .put("error", "conflict")
                                .put("hash", result.currentHash),
                        )
                    }

                    is SyncTrackStore.WriteResult.Invalid -> {
                        respondJson(
                            exchange,
                            400,
                            error("invalid_track").put("message", result.message),
                        )
                    }
                }
            }

            else -> respondJson(exchange, 404, error("not_found"))
        }
    }

    private fun authorized(exchange: HttpExchange): Boolean {
        if (pairing.verify(exchange.requestHeaders.getFirst(TOKEN_HEADER)) != null) return true
        respondJson(exchange, 401, error("unauthorized"))
        return false
    }

    /** 有上限地读请求体：配对请求最多几 KB，不需要 readBytes 那种无上限读取。 */
    private fun readBody(exchange: HttpExchange, limit: Int = MAX_BODY): String? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        exchange.requestBody.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > limit) return null
                out.write(buf, 0, n)
            }
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private fun handleUploadLogs(exchange: HttpExchange) {
        val device = pairing.verify(exchange.requestHeaders.getFirst(TOKEN_HEADER))
        if (device == null) {
            respondJson(exchange, 401, error("unauthorized"))
            return
        }
        val logStore = logs ?: run {
            respondJson(exchange, 404, error("sync_not_ready"))
            return
        }
        val body = readBody(exchange, MAX_LOG_BODY) ?: run {
            respondJson(exchange, 413, error("payload_too_large"))
            return
        }
        val json = runCatching { JSONObject(body) }.getOrNull() ?: run {
            respondJson(exchange, 400, error("invalid_json"))
            return
        }
        val content = json.optString("content", "")
        if (content.isBlank()) {
            respondJson(exchange, 400, error("empty_log"))
            return
        }
        val appVersion = json.optString("appVersion", "")
        val capturedAt = json.optLong("capturedAt", 0L)
        val meta = logStore.savePhoneLog(
            deviceId = device.id,
            deviceName = device.name,
            appVersion = appVersion,
            capturedAt = capturedAt,
            content = content,
        )
        log("收到手机日志：${meta.deviceName}（${meta.lineCount} 行）")
        respondJson(
            exchange,
            200,
            JSONObject()
                .put("ok", true)
                .put("id", meta.id)
                .put("savedAt", meta.savedAt)
                .put("lineCount", meta.lineCount),
        )
    }

    private fun respondJson(exchange: HttpExchange, status: Int, body: JSONObject) {
        val bytes = body.toString().toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun error(code: String): JSONObject = JSONObject().put("ok", false).put("error", code)

    companion object {
        /** 主 API 是 8787、前端是 8788，同步服务默认 8790，留一个空位给以后。 */
        const val DEFAULT_PORT = 8790

        const val TOKEN_HEADER = "X-GhostRun-Token"

        /** 协议版本：手机端发现不匹配时提示升级，不做向前兼容猜测。 */
        const val API_VERSION = 1

        /** 同步快照的 schema 版本（C2 起用于路线库同步）。 */
        const val SCHEMA_VERSION = 1

        private const val SERVICE = "ghostrun-editor"
        private const val PORT_TRIES = 20
        private val PORT_RANGE = 1024..65535
        private const val MAX_BODY = 8 * 1024

        /** 上行一条路线可能几十万点，8KB 不够；4MB 对正常录制的路线绰绰有余。 */
        private const val MAX_TRACK_BODY = 4 * 1024 * 1024
        private const val MAX_LOG_BODY = 2 * 1024 * 1024
        private const val MAX_TRACK_ID = 128
        private const val TRACKS_PREFIX = "/api/sync/tracks/"
        private const val COMMANDS_PREFIX = "/api/sync/commands/"

        /** 手机长轮询默认挂 25 秒：比 HTTP 读超时短，避免两端一起超时。 */
        private const val DEFAULT_COMMAND_WAIT_SEC = 25
        private const val MAX_COMMAND_WAIT_SEC = 30

        private val DEVICE_ID = Regex("^[A-Za-z0-9_-]{6,64}$")
    }
}
