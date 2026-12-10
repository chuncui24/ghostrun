package com.ghostrun.editor.sync

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.sync.TrackFingerprint
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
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
    private val stateProvider: () -> JSONObject = { JSONObject() },
    private val onPaired: (SyncPairing.Device) -> Unit = {},
    private val log: (String) -> Unit = {},
) : Closeable {

    private var server: HttpServer? = null

    /** 实际监听的端口；端口被占时会往后顺延。 */
    var boundPort: Int = 0
        private set

    fun start(): Int {
        val s = bind()
        s.createContext("/api/") { exchange -> handle(exchange) }
        s.createContext("/") { exchange ->
            respondJson(exchange, 404, error("not_found"))
        }
        s.executor = Executors.newFixedThreadPool(3) { runnable ->
            Thread(runnable, "ghostrun-sync").apply { isDaemon = true }
        }
        s.start()
        server = s
        boundPort = s.address.port
        return boundPort
    }

    override fun close() {
        runCatching { server?.stop(0) }
        server = null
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
            exchange.responseHeaders.add("Cache-Control", "no-store")

            val path = exchange.requestURI.path
            val method = exchange.requestMethod.uppercase()
            when {
                method == "GET" && path == "/api/info" -> handleInfo(exchange)
                method == "POST" && path == "/api/pair" -> handlePair(exchange)
                method == "GET" && path == "/api/sync/state" -> handleState(exchange)
                method == "GET" && path == "/api/sync/tracks" -> handleTracks(exchange)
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

    private fun handleTrackById(exchange: HttpExchange, method: String, rawId: String) {
        if (!authorized(exchange)) return
        val store = tracks ?: run {
            respondJson(exchange, 404, error("sync_not_ready"))
            return
        }
        val id = runCatching { URLDecoder.decode(rawId, StandardCharsets.UTF_8.name()) }.getOrElse { rawId }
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
        private const val MAX_TRACK_ID = 128
        private const val TRACKS_PREFIX = "/api/sync/tracks/"

        private val DEVICE_ID = Regex("^[A-Za-z0-9_-]{6,64}$")
    }
}
