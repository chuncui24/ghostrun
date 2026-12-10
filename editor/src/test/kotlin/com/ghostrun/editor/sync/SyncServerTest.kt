package com.ghostrun.editor.sync

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * 真正起一个 [SyncServer] 走 HTTP，验证配对通道的鉴权边界：
 * - 未配对时只有 `/api/info` 能访问；
 * - PIN 错一次剩余次数减一，对了才发令牌；
 * - 没有令牌 / 令牌错 → 401；
 * - 带 `Origin` 的浏览器请求一律 403。
 */
class SyncServerTest {

    private var server: SyncServer? = null

    private fun newStore(): File =
        Files.createTempFile("ghostrun-sync-it", ".properties").toFile().also { it.delete() }

    private fun startServer(pairing: SyncPairing): SyncServer {
        val s = SyncServer(
            preferredPort = 0,
            pairing = pairing,
            deviceName = "TEST-PC",
            version = "0.0.0-test",
            stateProvider = { JSONObject().put("revision", 0).put("tracks", 3) },
        )
        s.start()
        server = s
        return s
    }

    @After
    fun tearDown() {
        server?.close()
    }

    private data class Response(val code: Int, val json: JSONObject, val contentType: String?)

    private fun call(
        port: Int,
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
        origin: String? = null,
    ): Response {
        val conn = (URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 3000
            readTimeout = 3000
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            token?.let { setRequestProperty(SyncServer.TOKEN_HEADER, it) }
            origin?.let { setRequestProperty("Origin", it) }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            return Response(code, json, conn.getHeaderField("Content-Type"))
        } finally {
            conn.disconnect()
        }
    }

    @Test
    fun `未配对时 info 可访问、state 被拒`() {
        val pairing = SyncPairing(newStore())
        val s = startServer(pairing)

        val info = call(s.boundPort, "GET", "/api/info")
        assertEquals(200, info.code)
        assertEquals("TEST-PC", info.json.optString("name"))
        assertEquals(1, info.json.optInt("apiVersion"))
        assertFalse(info.json.optBoolean("pairingOpen"))

        val state = call(s.boundPort, "GET", "/api/sync/state")
        assertEquals(401, state.code)
        assertEquals("unauthorized", state.json.optString("error"))
    }

    @Test
    fun `PIN 错一次后正确配对，令牌可读 state`() {
        val pairing = SyncPairing(newStore())
        val s = startServer(pairing)
        val pin = pairing.openPairing()
        val wrong = if (pin == "000000") "000001" else "000000"

        val bad = call(
            s.boundPort,
            "POST",
            "/api/pair",
            """{"pin":"$wrong","deviceId":"device-test-1","deviceName":"Pixel"}""",
        )
        assertEquals(403, bad.code)
        assertEquals("pin_invalid", bad.json.optString("error"))
        assertEquals(2, bad.json.optInt("remainingAttempts"))

        val ok = call(
            s.boundPort,
            "POST",
            "/api/pair",
            """{"pin":"$pin","deviceId":"device-test-1","deviceName":"Pixel"}""",
        )
        assertEquals(200, ok.code)
        val token = ok.json.optString("token")
        assertTrue(token.isNotBlank())

        // 配对成功后 PIN 立即失效，同一张码不能再用。
        val reuse = call(
            s.boundPort,
            "POST",
            "/api/pair",
            """{"pin":"$pin","deviceId":"device-test-2","deviceName":"Other"}""",
        )
        assertEquals(403, reuse.code)
        assertEquals("pairing_closed", reuse.json.optString("error"))

        val state = call(s.boundPort, "GET", "/api/sync/state", token = token)
        assertEquals(200, state.code)
        assertEquals(3, state.json.optInt("tracks"))
        assertEquals("device-test-1", state.json.optString("deviceId"))

        val badToken = call(s.boundPort, "GET", "/api/sync/state", token = "deadbeef")
        assertEquals(401, badToken.code)
    }

    @Test
    fun `浏览器来源一律拒绝`() {
        val pairing = SyncPairing(newStore())
        val s = startServer(pairing)
        pairing.openPairing()

        // HttpURLConnection 把 Origin 当受限头直接吞掉，这里改用原生长连接把 Origin 发出去。
        val info = rawRequest(
            s.boundPort,
            "GET /api/info HTTP/1.1\r\n" +
                "Host: 127.0.0.1:${s.boundPort}\r\n" +
                "Origin: http://evil.example\r\n" +
                "Connection: close\r\n\r\n",
        )
        assertTrue(info.startsWith("HTTP/1.1 403"))
        assertTrue(info.contains("origin_not_allowed"))

        val body = """{"pin":"123456","deviceId":"device-test-3","deviceName":"Browser"}"""
        val pair = rawRequest(
            s.boundPort,
            "POST /api/pair HTTP/1.1\r\n" +
                "Host: 127.0.0.1:${s.boundPort}\r\n" +
                "Origin: http://evil.example\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${body.toByteArray(StandardCharsets.UTF_8).size}\r\n" +
                "Connection: close\r\n\r\n" +
                body,
        )
        assertTrue(pair.startsWith("HTTP/1.1 403"))
        assertTrue(pair.contains("origin_not_allowed"))
    }

    private fun rawRequest(port: Int, request: String): String {
        java.net.Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 3000
            socket.getOutputStream().apply {
                write(request.toByteArray(StandardCharsets.UTF_8))
                flush()
            }
            return socket.getInputStream().readBytes().toString(StandardCharsets.UTF_8)
        }
    }

    @Test
    fun `未知路由返回 404 且响应是 JSON`() {
        val pairing = SyncPairing(newStore())
        val s = startServer(pairing)

        val r = call(s.boundPort, "GET", "/api/other")
        assertEquals(404, r.code)
        assertEquals("not_found", r.json.optString("error"))
        assertTrue(r.contentType?.startsWith("application/json") == true)
    }
}
