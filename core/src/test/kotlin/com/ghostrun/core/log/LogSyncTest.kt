package com.ghostrun.core.log

import com.ghostrun.core.net.WebDavConfig
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 「归档 + 上传」全链路：本地真实打 zip，HTTP 打到本地 WebDAV 替身服务。 */
class LogSyncTest {

    private lateinit var logDir: File
    private lateinit var archiveDir: File
    private var server: HttpServer? = null
    private val puts = mutableListOf<Pair<String, ByteArray>>()

    @BeforeTest
    fun setUp() {
        logDir = Files.createTempDirectory("logsync-logs").toFile()
        archiveDir = Files.createTempDirectory("logsync-out").toFile()
        SimLog.init(logDir)
        SimLog.i("Mock", "simulation started")
    }

    @AfterTest
    fun tearDown() {
        SimLog.reset()
        server?.stop(0)
        server = null
        logDir.deleteRecursively()
        archiveDir.deleteRecursively()
    }

    /** @param putCode PUT 的返回码；其它方法固定返回「目录已存在」。 */
    private fun startServer(putCode: Int = 201): String {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { ex ->
            val body = ex.requestBody.readBytes()
            when (ex.requestMethod) {
                "PROPFIND" -> respond(ex, 207, LIST_MULTISTATUS)
                "MKCOL" -> respond(ex, 201)
                "PUT" -> {
                    puts += ex.requestURI.path to body
                    respond(ex, putCode)
                }
                else -> respond(ex, 405)
            }
        }
        http.start()
        server = http
        return "http://127.0.0.1:${http.address.port}/dav"
    }

    private fun respond(ex: HttpExchange, code: Int, body: String = "") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/xml")
        if (bytes.isEmpty()) {
            ex.sendResponseHeaders(code, -1)
        } else {
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        ex.close()
    }

    private fun sync(base: String, extraFiles: () -> List<File> = { emptyList() }) = LogSync(
        config = WebDavConfig(serverUrl = base, username = "u", password = "p", remotePath = "GhostRun/logs"),
        logDir = logDir,
        archiveDir = archiveDir,
        extraFiles = extraFiles,
        manifest = { mapOf("app" to "1.0") },
        retryDelayMs = 0L,
    )

    @Test
    fun `archives and uploads zip to remote dir`() {
        val result = sync(startServer()).archiveAndUpload("20261208-150405")

        assertTrue(result.ok, result.message)
        assertEquals("ghostrun-logs-20261208-150405.zip", result.archiveName)

        val zip = File(archiveDir, result.archiveName)
        assertTrue(zip.isFile)
        assertEquals(zip.length(), result.bytes)
        assertTrue(LogArchiver.entries(zip).contains("logs/simlog.log"))

        assertEquals(1, puts.size)
        assertTrue(
            puts[0].first.endsWith("/GhostRun/logs/ghostrun-logs-20261208-150405.zip"),
            puts[0].first,
        )
        assertEquals(zip.length(), puts[0].second.size.toLong())
    }

    @Test
    fun `extra files are archived too`() {
        val extra = File(logDir.parentFile, "logcat.txt").apply { writeText("logcat snapshot") }
        val result = sync(startServer()) { listOf(extra) }.archiveAndUpload("s")

        assertTrue(result.ok, result.message)
        val entries = LogArchiver.entries(File(archiveDir, result.archiveName))
        assertTrue(entries.contains("logs/logcat.txt"), entries.toString())
        assertTrue(entries.contains("logs/simlog.log"), entries.toString())
        extra.delete()
    }

    @Test
    fun `fails without full config`() {
        val result = LogSync(WebDavConfig(), logDir, archiveDir).archiveAndUpload("s")
        assertFalse(result.ok)
        assertTrue(result.message.contains("服务器地址"), result.message)
    }

    @Test
    fun `fails when there is nothing to archive`() {
        SimLog.clear()
        val result = sync(startServer()).archiveAndUpload("s")
        assertFalse(result.ok)
        assertTrue(result.message.contains("没有可归档"), result.message)
    }

    @Test
    fun `reports upload failure with status code`() {
        val result = sync(startServer(putCode = 401)).archiveAndUpload("s")
        assertFalse(result.ok)
        assertTrue(result.message.contains("401"), result.message)
        // 本地归档已经生成，失败时也要把归档名回传给 UI
        assertTrue(File(archiveDir, result.archiveName).isFile)
    }

    @Test
    fun `lists remote archives`() {
        val files = sync(startServer()).listRemote().getOrThrow()
        assertEquals(1, files.size)
        assertEquals("ghostrun-logs-20261208-150405.zip", files[0].name)
    }

    private companion object {
        val LIST_MULTISTATUS = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:href>/dav/GhostRun/logs/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
              </d:response>
              <d:response>
                <d:href>/dav/GhostRun/logs/ghostrun-logs-20261208-150405.zip</d:href>
                <d:propstat><d:prop><d:getcontentlength>1024</d:getcontentlength></d:prop></d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()
    }
}
