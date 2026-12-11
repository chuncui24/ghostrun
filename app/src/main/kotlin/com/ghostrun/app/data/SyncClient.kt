package com.ghostrun.app.data

import org.json.JSONObject
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/** 电脑端 `/api/info` 的返回。 */
data class EditorInfo(
    val name: String,
    val version: String,
    val apiVersion: Int,
    val pairingOpen: Boolean,
)

/** 配对成功的产物：长期令牌 + 电脑名。 */
data class PairInfo(
    val token: String,
    val pcName: String,
)

/** `/api/sync/state` 的返回；C1 只用到条数。 */
data class EditorState(
    val schema: Int,
    val tracks: Int,
)

/** 电脑端一条路线的元数据（PR-C2）：只够判断拉/推/冲突，不含点序列。 */
data class RemoteTrackMeta(
    val id: String,
    val name: String,
    val hash: String,
    val pointCount: Int,
)

/** 电脑端路线库快照。 */
data class RemoteTrackLibrary(
    val schema: Int,
    val tracks: List<RemoteTrackMeta>,
)

/** 电脑端单条路线：原始 JSON（WGS-84，与磁盘同格式）+ 指纹。 */
data class RemoteTrack(
    val hash: String,
    val json: String,
)

sealed interface PushTrackResult {
    data class Ok(val hash: String) : PushTrackResult

    /** 电脑上这条路线在拉取之后被改过；调用方应重新规划而不是覆盖。 */
    data class Conflict(val remoteHash: String) : PushTrackResult

    data class Err(val message: String, val offline: Boolean = false) : PushTrackResult
}

/** 电脑发起的同步命令（PR-C2）：手机取走后按 [mode] 跑同步。 */
data class SyncCommand(
    val id: String,
    val mode: TrackSyncMode,
)

sealed interface SyncResult<out T> {
    data class Ok<T>(val value: T) : SyncResult<T>

    /**
     * [offline] 表示这次失败发生在「没连上电脑」这一层（拒绝连接 / 超时 / DNS），
     * 而不是电脑回了 HTTP 错误。设置页据此把「已配对」改成「未连接」。
     */
    data class Err(val message: String, val offline: Boolean = false) : SyncResult<Nothing>
}

/**
 * 手机 → 电脑的局域网客户端。
 *
 * C1 只做配对与连通性；C2 起加上路线库的列表 / 单条读取 / 上行写入，
 * 全部走同一个长期令牌，且只连用户自己配对过的地址（明文 HTTP、局域网内）。
 * 超时压得比较短：这是「人站在电脑前操作」的场景，卡住要立刻给反馈。
 */
object SyncClient {

    private const val CONNECT_TIMEOUT_MS = 3_000
    private const val READ_TIMEOUT_MS = 6_000

    /** 单条路线上行可能几十万点，读超时放宽到 20 秒。 */
    private const val UPLOAD_TIMEOUT_MS = 20_000
    private const val TOKEN_HEADER = "X-GhostRun-Token"

    fun info(host: String, port: Int): SyncResult<EditorInfo> =
        request(host, port, "GET", "/api/info", null, null).map { json ->
            EditorInfo(
                name = json.optString("name").ifBlank { "GhostRun Editor" },
                version = json.optString("version"),
                apiVersion = json.optInt("apiVersion"),
                pairingOpen = json.optBoolean("pairingOpen"),
            )
        }

    /**
     * 先用 `/api/info` 探活并拿电脑名，再提交 PIN。
     *
     * 先探活是为了把「连不上」和「配对码错」两类错误分开：手机端提示能精确到该改什么。
     */
    fun pair(
        host: String,
        port: Int,
        pin: String,
        deviceId: String,
        deviceName: String,
    ): SyncResult<PairInfo> {
        val reachable = when (val probe = info(host, port)) {
            is SyncResult.Err -> return probe
            is SyncResult.Ok -> probe.value
        }
        if (reachable.apiVersion != API_VERSION) {
            return SyncResult.Err(
                "电脑端版本不匹配（协议 ${reachable.apiVersion}），请把两端都更新到最新版",
            )
        }
        val body = JSONObject()
            .put("pin", pin)
            .put("deviceId", deviceId)
            .put("deviceName", deviceName)
            .toString()
        return request(host, port, "POST", "/api/pair", body, null).map { json ->
            PairInfo(token = json.optString("token"), pcName = reachable.name)
        }
    }

    fun state(host: String, port: Int, token: String): SyncResult<EditorState> =
        request(host, port, "GET", "/api/sync/state", null, token).map { json ->
            EditorState(schema = json.optInt("schema"), tracks = json.optInt("tracks"))
        }

    /**
     * 可取消版长轮询。
     *
     * 阻塞版 [nextCommand] 挂在 `withContext(Dispatchers.IO)` 上时，协程取消并不会
     * 打断 `HttpURLConnection` 的阻塞读——App 切后台后这条最长 33 秒的 socket 仍然
     * 占着，反复切前后台会在后台堆积长连接与 IO 线程。
     *
     * 这里用 `invokeOnCancellation` 拿到 connection 并立刻 `disconnect()`，
     * 让取消能真正掐断 socket。
     */
    suspend fun nextCommandCancellable(
        host: String,
        port: Int,
        token: String,
        waitSeconds: Int = 25,
    ): SyncResult<SyncCommand?> = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val wait = waitSeconds.coerceIn(1, 30)
        val connRef = java.util.concurrent.atomic.AtomicReference<HttpURLConnection?>(null)
        // 取消时立刻断开：disconnect 会让阻塞读抛异常，从而解除挂起。
        cont.invokeOnCancellation {
            runCatching { connRef.get()?.disconnect() }
        }
        val result = request(
            host = host,
            port = port,
            method = "GET",
            path = "/api/sync/commands?wait=$wait",
            body = null,
            token = token,
            readTimeoutMs = wait * 1000 + 8_000,
            onConnection = { conn -> connRef.set(conn) },
        ).map { json ->
            json.optJSONObject("command")?.let { command ->
                val id = command.optString("id")
                if (id.isBlank()) {
                    null
                } else {
                    SyncCommand(id = id, mode = TrackSyncMode.fromWire(command.optString("mode")))
                }
            }
        }
        // 已取消时 resume 会抛，CancellationException 是正常路径，吞掉即可。
        if (cont.isActive) cont.resume(result) { _, _, _ -> }
    }

    /**
     * 长轮询电脑发起的同步命令（PR-C2 反向触发）。
     *
     * 没有命令时服务端会挂到 [waitSeconds] 秒再回 `command: null`；
     * 读超时必须比服务端等待长，否则手机先超时、命令还在服务端排队。
     */
    fun nextCommand(
        host: String,
        port: Int,
        token: String,
        waitSeconds: Int = 25,
    ): SyncResult<SyncCommand?> {
        val wait = waitSeconds.coerceIn(1, 30)
        return request(
            host = host,
            port = port,
            method = "GET",
            path = "/api/sync/commands?wait=$wait",
            body = null,
            token = token,
            readTimeoutMs = wait * 1000 + 8_000,
        ).map { json ->
            json.optJSONObject("command")?.let { command ->
                val id = command.optString("id")
                if (id.isBlank()) {
                    null
                } else {
                    SyncCommand(id = id, mode = TrackSyncMode.fromWire(command.optString("mode")))
                }
            }
        }
    }

    /** 回报命令执行结果；电脑端用它更新「手机连接」页的状态文案。 */
    fun reportCommand(
        host: String,
        port: Int,
        token: String,
        id: String,
        mode: TrackSyncMode,
        outcome: TrackSyncOutcome,
    ): SyncResult<Unit> {
        val path = "/api/sync/commands/" + URLEncoder.encode(id, Charsets.UTF_8.name()) + "/result"
        val body = JSONObject()
            .put("ok", outcome.ok)
            .put("summary", outcome.summary(mode))
            .toString()
        return request(host, port, "POST", path, body, token, UPLOAD_TIMEOUT_MS).map { }
    }

    /** 路线库元数据列表。 */
    fun tracks(host: String, port: Int, token: String): SyncResult<RemoteTrackLibrary> =
        request(host, port, "GET", "/api/sync/tracks", null, token).map { json ->
            val arr = json.optJSONArray("tracks")
            val list = ArrayList<RemoteTrackMeta>(arr?.length() ?: 0)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val hash = o.optString("hash")
                    if (id.isBlank() || hash.isBlank()) continue
                    list += RemoteTrackMeta(
                        id = id,
                        name = o.optString("name").ifBlank { "未命名路线" },
                        hash = hash,
                        pointCount = o.optInt("pointCount"),
                    )
                }
            }
            RemoteTrackLibrary(schema = json.optInt("schema"), tracks = list)
        }

    /** 上传手机端运行日志到电脑编辑器，返回电脑端保存的日志行数。 */
    fun uploadLogs(
        host: String,
        port: Int,
        token: String,
        appVersion: String,
        content: String,
        capturedAt: Long = System.currentTimeMillis(),
    ): SyncResult<Int> {
        val body = JSONObject()
            .put("appVersion", appVersion)
            .put("capturedAt", capturedAt)
            .put("content", content)
            .toString()
        return request(
            host = host,
            port = port,
            method = "POST",
            path = "/api/sync/logs",
            body = body,
            token = token,
            readTimeoutMs = UPLOAD_TIMEOUT_MS,
        ).map { json -> json.optInt("lineCount", content.lines().size) }
    }

    fun track(host: String, port: Int, token: String, id: String): SyncResult<RemoteTrack> {
        val path = "/api/sync/tracks/" + URLEncoder.encode(id, Charsets.UTF_8.name())
        return request(host, port, "GET", path, null, token).map { json ->
            RemoteTrack(
                hash = json.optString("hash"),
                json = json.optJSONObject("track")?.toString() ?: "{}",
            )
        }
    }

    /**
     * 把一条路线写到电脑上。
     *
     * [baseHash] 是拉取时看到的远端指纹，电脑拿它做乐观锁：内容变了返回 409。
     */
    fun pushTrack(
        host: String,
        port: Int,
        token: String,
        id: String,
        baseHash: String?,
        trackJson: String,
    ): PushTrackResult {
        val path = "/api/sync/tracks/" + URLEncoder.encode(id, Charsets.UTF_8.name())
        val body = JSONObject()
            .put("baseHash", baseHash ?: JSONObject.NULL)
            .put("track", runCatching { JSONObject(trackJson) }.getOrNull() ?: JSONObject())
            .toString()
        return when (val raw = rawRequest(host, port, "PUT", path, body, token, UPLOAD_TIMEOUT_MS)) {
            is SyncResult.Err -> PushTrackResult.Err(raw.message, raw.offline)
            is SyncResult.Ok -> {
                val response = raw.value
                when {
                    response.code in 200..299 && response.json.optBoolean("ok", false) ->
                        PushTrackResult.Ok(response.json.optString("hash"))

                    response.code == 409 && response.json.optString("error") == "conflict" ->
                        PushTrackResult.Conflict(response.json.optString("hash"))

                    else -> PushTrackResult.Err(failureMessage(response.code, response.json))
                }
            }
        }
    }

    private data class RawResponse(val code: Int, val json: JSONObject)

    private fun request(
        host: String,
        port: Int,
        method: String,
        path: String,
        body: String?,
        token: String?,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
        onConnection: ((HttpURLConnection) -> Unit)? = null,
    ): SyncResult<JSONObject> = when (
        val raw = rawRequest(host, port, method, path, body, token, readTimeoutMs, onConnection)
    ) {
        is SyncResult.Err -> raw
        is SyncResult.Ok -> {
            val response = raw.value
            if (response.code in 200..299 && response.json.optBoolean("ok", false)) {
                SyncResult.Ok(response.json)
            } else {
                SyncResult.Err(failureMessage(response.code, response.json))
            }
        }
    }

    private fun rawRequest(
        host: String,
        port: Int,
        method: String,
        path: String,
        body: String?,
        token: String?,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
        /** 连接建立后立刻回调；可取消的长轮询用它拿到 connection 以便取消时 disconnect。 */
        onConnection: ((HttpURLConnection) -> Unit)? = null,
    ): SyncResult<RawResponse> {
        // IPv6 字面量必须加方括号：fe80::1 直接拼进 URL 会让 InetAddress 解析失败。
        val cleanHost = host.trim().let { h ->
            if (h.contains(':') && !h.startsWith("[")) "[$h]" else h
        }
        val url = runCatching { URL("http://$cleanHost:$port$path") }.getOrElse {
            return SyncResult.Err("地址格式不对：$host:$port", offline = true)
        }
        var connection: HttpURLConnection? = null
        return try {
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                useCaches = false
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                if (token != null) setRequestProperty(TOKEN_HEADER, token)
            }
            onConnection?.invoke(connection)

            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            SyncResult.Ok(RawResponse(code, json))
        } catch (t: Throwable) {
            SyncResult.Err(networkMessage(t), offline = true)
        } finally {
            connection?.disconnect()
        }
    }

    private fun failureMessage(code: Int, json: JSONObject): String = when (json.optString("error")) {
        "pin_invalid" -> {
            val left = json.optInt("remainingAttempts", 0)
            if (left > 0) "配对码不对，还可以再试 $left 次" else "配对码连续输错，请在电脑上刷新配对码"
        }
        "pairing_closed" -> "配对码已失效，请在电脑上点「刷新配对码」"
        "unauthorized" -> "配对已失效，请重新配对"
        "origin_not_allowed" -> "电脑拒绝了这次请求"
        "invalid_request" -> "参数不合法，检查地址与 6 位配对码"
        "not_found" -> "电脑端没有这个接口，可能版本太旧"
        "sync_not_ready" -> "电脑端还没准备好路线同步，请更新电脑端"
        "track_not_found" -> "电脑上已经没有这条路线"
        "invalid_track" -> "电脑认为这条路线不合法：${json.optString("message").ifBlank { "格式错误" }}"
        "body_too_large", "payload_too_large" -> "内容太大，电脑端拒收"
        "empty_log" -> "没有可上传的日志内容"
        else -> "电脑返回错误（HTTP $code）"
    }

    private fun networkMessage(t: Throwable): String = when (t) {
        is SocketTimeoutException -> "连接超时：确认手机和电脑在同一个 Wi-Fi"
        is ConnectException -> "连不上电脑：检查地址、端口和防火墙"
        is UnknownHostException -> "解析不到这个地址，请直接填 IP"
        else -> "网络错误：${t.message ?: t.javaClass.simpleName}"
    }

    private inline fun <T, R> SyncResult<T>.map(transform: (T) -> R): SyncResult<R> = when (this) {
        is SyncResult.Ok -> SyncResult.Ok(transform(value))
        is SyncResult.Err -> this
    }

    /** 与编辑器 `SyncServer.API_VERSION` 对齐。 */
    const val API_VERSION = 1

    /** 与编辑器 `SyncServer.SCHEMA_VERSION` 对齐：路线库同步的数据结构版本。 */
    const val SCHEMA_VERSION = 1
}
