package com.ghostrun.app.data

import org.json.JSONObject
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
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

sealed interface SyncResult<out T> {
    data class Ok<T>(val value: T) : SyncResult<T>
    data class Err(val message: String) : SyncResult<Nothing>
}

/**
 * 手机 → 电脑的局域网客户端（PR-C1）。
 *
 * 只连用户自己配对过的地址，走明文 HTTP（局域网内、配对窗口 5 分钟）。
 * 超时压得比较短：配对是「人站在电脑前操作」的场景，卡住要立刻给反馈，
 * 不能让 UI 转圈十几秒。
 */
object SyncClient {

    private const val CONNECT_TIMEOUT_MS = 3_000
    private const val READ_TIMEOUT_MS = 6_000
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

    private fun request(
        host: String,
        port: Int,
        method: String,
        path: String,
        body: String?,
        token: String?,
    ): SyncResult<JSONObject> {
        val url = runCatching { URL("http://$host:$port$path") }.getOrElse {
            return SyncResult.Err("地址格式不对：$host:$port")
        }
        var connection: HttpURLConnection? = null
        return try {
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                if (token != null) setRequestProperty(TOKEN_HEADER, token)
            }

            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (code in 200..299 && json.optBoolean("ok", false)) {
                SyncResult.Ok(json)
            } else {
                SyncResult.Err(failureMessage(code, json))
            }
        } catch (t: Throwable) {
            SyncResult.Err(networkMessage(t))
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
}
