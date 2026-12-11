package com.ghostrun.editor.server

import com.ghostrun.editor.map.AmapWebConfig
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorSecurityTest {

    private lateinit var tempDir: File

    @BeforeTest
    fun setUp() {
        tempDir = Files.createTempDirectory("ghostrun-editor-sec-").toFile()
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `loopback guard validates hosts origins and referers`() {
        assertTrue(LoopbackHttpGuard.isAllowedHost("127.0.0.1:8787"))
        assertTrue(LoopbackHttpGuard.isAllowedHost("localhost:8788"))
        assertTrue(LoopbackHttpGuard.isAllowedHost("[::1]:8788"))
        assertTrue(LoopbackHttpGuard.isAllowedHost("localhost"))
        assertFalse(LoopbackHttpGuard.isAllowedHost(null))
        assertFalse(LoopbackHttpGuard.isAllowedHost(""))
        assertFalse(LoopbackHttpGuard.isAllowedHost("evil.com"))
        assertFalse(LoopbackHttpGuard.isAllowedHost("127.0.0.1.evil.com:8787"))
        assertFalse(LoopbackHttpGuard.isAllowedHost("user@127.0.0.1:8787"))

        assertTrue(LoopbackHttpGuard.isAllowedOrigin(null))
        assertTrue(LoopbackHttpGuard.isAllowedOrigin("http://127.0.0.1:8788"))
        assertTrue(LoopbackHttpGuard.isAllowedOrigin("http://localhost:8788"))
        assertTrue(LoopbackHttpGuard.isAllowedOrigin("http://[::1]:8788"))
        assertTrue(LoopbackHttpGuard.isAllowedOrigin("tauri://tauri.localhost"))
        assertFalse(LoopbackHttpGuard.isAllowedOrigin("null"))
        assertFalse(LoopbackHttpGuard.isAllowedOrigin("https://evil.com"))
        assertFalse(LoopbackHttpGuard.isAllowedOrigin("http://localhost.evil.com:8788"))
        assertFalse(LoopbackHttpGuard.isAllowedOrigin("http://127.0.0.1:8788/path"))

        assertTrue(LoopbackHttpGuard.isSameOriginOrLoopbackReferer(null))
        assertTrue(LoopbackHttpGuard.isSameOriginOrLoopbackReferer("http://127.0.0.1:8788/index.html"))
        assertFalse(LoopbackHttpGuard.isSameOriginOrLoopbackReferer("https://attacker.example/page.html"))
    }

    @Test
    fun `api server enforces token on GET endpoints except health and blocks bad origin`() {
        val handler = EditorApiHandler(tempDir)
        val server = EditorApiServer(port = 0, handler = handler, token = "secret-token")
        val baseUrl = server.start().trimEnd('/')
        try {
            val health = request("$baseUrl/api/health")
            assertEquals(200, health.first)

            val noTokenList = request("$baseUrl/api/tracks")
            assertEquals(403, noTokenList.first)

            val noTokenExport = request("$baseUrl/api/tracks/export")
            assertEquals(403, noTokenExport.first)

            val noTokenConfig = request("$baseUrl/api/config")
            assertEquals(403, noTokenConfig.first)

            val badOrigin = request("$baseUrl/api/health", headers = mapOf("Origin" to "https://evil.com"))
            assertEquals(403, badOrigin.first)

            val badHost = request("$baseUrl/api/health", headers = mapOf("Host" to "evil.com:8787"))
            assertEquals(403, badHost.first)

            val okList = request("$baseUrl/api/tracks", headers = mapOf(EditorApiServer.TOKEN_HEADER to "secret-token"))
            assertEquals(200, okList.first)

            val okExport = request(
                "$baseUrl/api/tracks/export",
                headers = mapOf(EditorApiServer.TOKEN_HEADER to "secret-token"),
            )
            assertEquals(200, okExport.first)
        } finally {
            server.close()
        }
    }

    @Test
    fun `static site protects runtime config js and blocks traversal`() {
        val frontend = File(tempDir, "frontend").apply { mkdirs() }
        File(frontend, "index.html").writeText("<html>__AMAP_KEY__</html>")
        val dataDir = File(tempDir, "data").apply { mkdirs() }
        val runtimeConfig = File(dataDir, "config.js").apply {
            writeText("window.__ghostrunToken = 'secret-token';")
        }
        File(tempDir, "secret.txt").writeText("should-not-leak")

        val webServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        webServer.createContext("/") { ex ->
            StaticSite.serve(ex, frontend, { AmapWebConfig("", "") }, runtimeConfig)
        }
        webServer.start()
        val port = webServer.address.port
        try {
            val crossSite = request(
                "http://127.0.0.1:$port/config.js",
                headers = mapOf("Sec-Fetch-Site" to "cross-site"),
            )
            assertEquals(403, crossSite.first)

            val badStaticHost = request(
                "http://127.0.0.1:$port/index.html",
                headers = mapOf("Host" to "evil.com:$port"),
            )
            assertEquals(403, badStaticHost.first)

            val badReferer = request(
                "http://127.0.0.1:$port/config.js",
                headers = mapOf("Referer" to "https://evil.example/"),
            )
            assertEquals(403, badReferer.first)

            val sameOrigin = request(
                "http://127.0.0.1:$port/config.js",
                headers = mapOf(
                    "Sec-Fetch-Site" to "same-origin",
                    "Referer" to "http://127.0.0.1:$port/index.html",
                ),
            )
            assertEquals(200, sameOrigin.first)
            assertTrue(sameOrigin.second.contains("secret-token"))

            val traversal = request("http://127.0.0.1:$port/../secret.txt")
            assertEquals(400, traversal.first)
        } finally {
            webServer.stop(0)
        }
    }

    @Test
    fun `track handler rejects dot traversal ids`() {
        val handler = EditorApiHandler(tempDir)
        val dotDot = handler.handle("GET", "tracks/..", "")
        assertEquals(400, dotDot.status)
        val dot = handler.handle("DELETE", "tracks/.", "")
        assertEquals(400, dot.status)
        assertFailsWith<IllegalArgumentException> {
            val method = EditorApiHandler::class.java.getDeclaredMethod("trackFile", String::class.java)
            method.isAccessible = true
            try {
                method.invoke(handler, "..")
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw e.targetException
            }
        }
    }

    private fun request(urlStr: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val uri = URI(urlStr)
        val path = (uri.rawPath ?: "/").ifEmpty { "/" } + (uri.rawQuery?.let { "?$it" } ?: "")
        val hasHost = headers.keys.any { it.equals("Host", ignoreCase = true) }
        Socket(uri.host, uri.port).use { socket ->
            val out = socket.getOutputStream().bufferedWriter(Charsets.ISO_8859_1)
            out.write("GET $path HTTP/1.1\r\n")
            if (!hasHost) {
                out.write("Host: ${uri.host}:${uri.port}\r\n")
            }
            for ((k, v) in headers) {
                out.write("$k: $v\r\n")
            }
            out.write("Connection: close\r\n\r\n")
            out.flush()

            val raw = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
            val splitIdx = raw.indexOf("\r\n\r\n")
            val head = if (splitIdx >= 0) raw.substring(0, splitIdx) else raw
            val body = if (splitIdx >= 0) raw.substring(splitIdx + 4) else ""
            val statusLine = head.lineSequence().firstOrNull().orEmpty()
            val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: -1
            return code to body
        }
    }
}
