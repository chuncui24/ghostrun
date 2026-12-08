package com.ghostrun.core.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * WebDAV 客户端测试：纯函数 + 真实本地 HTTP 服务（走 [HttpLite] 全链路）。
 *
 * 用 `com.sun.net.httpserver` 起服务而不是 mock 传输层，是为了让 PROPFIND / MKCOL
 * 这些 `HttpURLConnection` 拒绝的方法真的跑一遍 Socket 实现。
 */
class WebDavClientTest {

    private data class Recorded(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String,
    )

    private var server: HttpServer? = null
    private val recorded = mutableListOf<Recorded>()

    private fun start(handler: (HttpExchange, Recorded) -> Unit): String {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { ex ->
            val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val record = Recorded(
                method = ex.requestMethod,
                path = ex.requestURI.path,
                headers = ex.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString(",") },
                body = body,
            )
            recorded += record
            handler(ex, record)
        }
        http.start()
        server = http
        return "http://127.0.0.1:${http.address.port}"
    }

    @AfterTest
    fun tearDown() {
        server?.stop(0)
        server = null
        recorded.clear()
    }

    private fun respond(
        ex: HttpExchange,
        code: Int,
        body: String = "",
        contentType: String = "application/xml",
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", contentType)
        if (bytes.isEmpty()) {
            ex.sendResponseHeaders(code, -1)
        } else {
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        ex.close()
    }

    private fun client(base: String, remotePath: String = "GhostRun/logs") = WebDavClient(
        WebDavConfig(serverUrl = base, username = "user", password = "pass", remotePath = remotePath),
        SocketWebDavTransport,
        retryDelayMs = 0L,
    )

    // ── 纯函数 ─────────────────────────────────────────────────────────────

    @Test
    fun `normalize remote path strips url and duplicate slashes`() {
        assertEquals("a/b", normalizeRemotePath("https://dav.example.com/a//b/"))
        assertEquals("", normalizeRemotePath("  /  "))
        assertEquals("GhostRun/logs", normalizeRemotePath(" /GhostRun//logs/ "))
    }

    @Test
    fun `dir url encodes chinese segments`() {
        assertEquals("http://h/dav/GhostRun/logs", resolveWebDavDirUrl("http://h/dav/", "GhostRun/logs"))
        assertEquals("http://h/%E6%97%A5%E5%BF%97", resolveWebDavDirUrl("http://h", "日志"))
        assertEquals("http://h", resolveWebDavDirUrl("http://h/", ""))
    }

    @Test
    fun `encode keeps unreserved chars and existing escapes`() {
        assertEquals("a-b_c.d~e", encodePathSegment("a-b_c.d~e"))
        assertEquals("%E4%B8%AD", encodePathSegment("中"))
        assertEquals("%E4%B8%AD", encodePathSegment("%E4%B8%AD"))
    }

    @Test
    fun `basic auth header is base64 of user colon pass`() {
        assertEquals("Basic dXNlcjpwYXNz", basicAuthHeader("user", "pass"))
    }

    @Test
    fun `percent decode restores utf8`() {
        assertEquals("中文 a", percentDecode("%E4%B8%AD%E6%96%87%20a"))
        assertEquals("plain", percentDecode("plain"))
    }

    @Test
    fun `collection url always ends with slash`() {
        assertEquals("http://h/dav/", collectionUrl("http://h/dav"))
        assertEquals("http://h/dav/", collectionUrl("http://h/dav/"))
    }

    // ── 连接测试 ───────────────────────────────────────────────────────────

    @Test
    fun `test connection succeeds on multistatus`() {
        val base = start { ex, _ -> respond(ex, 207, MULTISTATUS) }
        val result = client(base).testConnection()
        assertTrue(result is WebDavResult.Ok, result.toString())

        val request = recorded.single()
        assertEquals("PROPFIND", request.method)
        // 集合地址必须带尾斜杠，否则服务端 301 会把 PROPFIND 降级成 GET
        assertTrue(request.path.endsWith("/GhostRun/logs/"), request.path)
        assertEquals("0", request.headers["depth"])
        assertTrue(request.headers["authorization"]?.startsWith("Basic ") == true)
    }

    @Test
    fun `test connection reports auth failure`() {
        val base = start { ex, _ -> respond(ex, 401) }
        val result = client(base).testConnection()
        assertTrue(result is WebDavResult.Fail)
        assertTrue(result.message.contains("认证"), result.message)
    }

    @Test
    fun `test connection rejects html directory page`() {
        val base = start { ex, _ -> respond(ex, 200, "<html><body>Index of /</body></html>", "text/html") }
        val result = client(base).testConnection()
        assertTrue(result is WebDavResult.Fail)
        assertTrue(result.message.contains("不是 WebDAV"), result.message)
    }

    @Test
    fun `test connection probes root when path is missing`() {
        val base = start { ex, rec ->
            if (rec.path.startsWith("/dav/GhostRun")) respond(ex, 404) else respond(ex, 207, MULTISTATUS)
        }
        val result = client("$base/dav").testConnection()
        assertTrue(result is WebDavResult.Ok, result.toString())
        assertTrue(result.message.contains("自动创建"), result.message)
        assertEquals(2, recorded.size)
    }

    @Test
    fun `test connection handles chunked response`() {
        val base = start { ex, _ ->
            ex.responseHeaders.add("Content-Type", "application/xml")
            // 长度未知 → 服务端用 chunked 传输
            ex.sendResponseHeaders(207, 0)
            ex.responseBody.use { it.write(MULTISTATUS.toByteArray(Charsets.UTF_8)) }
        }
        val result = client(base).testConnection()
        assertTrue(result is WebDavResult.Ok, result.toString())
    }

    @Test
    fun `test connection needs full config`() {
        val result = WebDavClient(WebDavConfig()).testConnection()
        assertTrue(result is WebDavResult.Fail)
        assertTrue(result.message.contains("服务器地址"), result.message)
    }

    // ── 目录 ───────────────────────────────────────────────────────────────

    @Test
    fun `ensure remote dir creates every missing level`() {
        val base = start { ex, rec ->
            when (rec.method) {
                "PROPFIND" -> if (rec.path.startsWith("/dav/GhostRun")) respond(ex, 404) else respond(ex, 207, MULTISTATUS)
                "MKCOL" -> respond(ex, 201)
                else -> respond(ex, 405)
            }
        }
        assertTrue(client("$base/dav").ensureRemoteDir())

        val mkcols = recorded.filter { it.method == "MKCOL" }
        assertEquals(2, mkcols.size)
        assertTrue(mkcols.all { it.path.endsWith("/") }, mkcols.map { it.path }.toString())
    }

    @Test
    fun `mkcol 405 counts as already exists`() {
        val base = start { ex, rec ->
            when (rec.method) {
                "PROPFIND" -> if (rec.path.startsWith("/dav/GhostRun")) respond(ex, 404) else respond(ex, 207, MULTISTATUS)
                "MKCOL" -> respond(ex, 405)
                else -> respond(ex, 405)
            }
        }
        assertTrue(client("$base/dav").ensureRemoteDir())
    }

    @Test
    fun `ensure remote dir fails when mkcol is rejected`() {
        val base = start { ex, rec ->
            when (rec.method) {
                "PROPFIND" -> if (rec.path.startsWith("/dav/GhostRun")) respond(ex, 404) else respond(ex, 207, MULTISTATUS)
                "MKCOL" -> respond(ex, 409)
                else -> respond(ex, 405)
            }
        }
        assertFalse(client("$base/dav").ensureRemoteDir())
    }

    // ── 上传 / 列表 / 删除 ─────────────────────────────────────────────────

    @Test
    fun `upload puts bytes with auth and content type`() {
        val base = start { ex, rec ->
            when (rec.method) {
                "PROPFIND" -> respond(ex, 207, MULTISTATUS)
                "PUT" -> respond(ex, 201)
                else -> respond(ex, 405)
            }
        }
        val result = client("$base/dav").upload("ghostrun-logs-2026.zip", "hello".toByteArray(), "application/zip")
        assertTrue(result is WebDavResult.Ok, result.toString())

        val put = recorded.single { it.method == "PUT" }
        assertEquals("/dav/GhostRun/logs/ghostrun-logs-2026.zip", put.path)
        assertEquals("hello", put.body)
        assertEquals("application/zip", put.headers["content-type"])
        assertTrue(put.headers["authorization"]?.startsWith("Basic ") == true)
    }

    @Test
    fun `upload still tries put when directory cannot be created`() {
        val base = start { ex, rec ->
            when (rec.method) {
                "PROPFIND" -> if (rec.path.startsWith("/dav/GhostRun")) respond(ex, 404) else respond(ex, 207, MULTISTATUS)
                "MKCOL" -> respond(ex, 409)
                "PUT" -> respond(ex, 403)
                else -> respond(ex, 405)
            }
        }
        val result = client("$base/dav").upload("a.zip", byteArrayOf(1))
        assertTrue(result is WebDavResult.Fail)
        assertTrue(result.message.contains("403"), result.message)
        assertTrue(result.message.contains("写入权限"), result.message)
    }

    @Test
    fun `list parses files and skips the collection itself`() {
        val base = start { ex, _ -> respond(ex, 207, LIST_MULTISTATUS) }
        val files = client("$base/dav").list().getOrThrow()
        assertEquals(1, files.size)
        assertEquals("ghostrun-logs-20261208-150405.zip", files[0].name)
        assertEquals(2048L, files[0].size)
        assertTrue(files[0].lastModified.contains("08 Dec 2026"), files[0].lastModified)
    }

    @Test
    fun `list fails on html response`() {
        val base = start { ex, _ -> respond(ex, 200, "<html>index</html>", "text/html") }
        assertTrue(client("$base/dav").list().isFailure)
    }

    @Test
    fun `delete treats 404 as already gone`() {
        val base = start { ex, _ -> respond(ex, 404) }
        assertTrue(client("$base/dav").delete("gone.zip") is WebDavResult.Ok)
    }

    private companion object {
        val MULTISTATUS = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:href>/dav/GhostRun/logs/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()

        val LIST_MULTISTATUS = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/GhostRun/logs/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/GhostRun/logs/ghostrun-logs-20261208-150405.zip</D:href>
                <D:propstat><D:prop>
                  <D:getcontentlength>2048</D:getcontentlength>
                  <D:getlastmodified>Tue, 08 Dec 2026 07:04:05 GMT</D:getlastmodified>
                </D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()
    }
}
