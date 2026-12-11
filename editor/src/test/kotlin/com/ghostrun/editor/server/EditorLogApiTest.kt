package com.ghostrun.editor.server

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 桌面网页编辑器日志查看与导出端点单测。
 */
class EditorLogApiTest {

    private lateinit var dataDir: File
    private lateinit var desktopLogFile: File

    @BeforeTest
    fun setUp() {
        dataDir = Files.createTempDirectory("ghostrun-editor-logs-").toFile()
        desktopLogFile = File(dataDir, "launcher.log")
    }

    @AfterTest
    fun tearDown() {
        dataDir.deleteRecursively()
    }

    @Test
    fun `get logs returns desktop tail and phone logs metadata`() {
        val lines = (1..600).map { "line-$it" }
        desktopLogFile.writeText(lines.joinToString("\n"), Charsets.UTF_8)

        val store = EditorLogStore(dataDir)
        val saved = store.savePhoneLog(
            deviceId = "dev_123456",
            deviceName = "Xiaomi 15",
            appVersion = "0.6.15",
            capturedAt = 1_700_000_000_000L,
            content = "I/GhostRunMock: tick ok\nW/GhostRunMock: gps jitter",
        )

        val handler = EditorApiHandler(
            dataDir = dataDir,
            desktopLogProvider = { desktopLogFile },
            onRequestPhoneLogs = { true },
        )

        val res = handler.handle("GET", "logs", "")
        assertEquals(200, res.status)
        val json = JSONObject(res.body)
        assertTrue(json.getBoolean("ok"))
        assertTrue(json.getBoolean("canRequestPhoneLogs"))

        val desktop = json.getJSONObject("desktop")
        assertTrue(desktop.getBoolean("available"))
        assertEquals(600, desktop.getInt("totalLines"))
        assertTrue(desktop.getBoolean("truncated"))
        val returnedLines = desktop.getJSONArray("lines")
        assertEquals(EditorLogStore.DEFAULT_TAIL_LINES, returnedLines.length())
        assertEquals("line-600", returnedLines.getString(returnedLines.length() - 1))

        val phoneLogs = json.getJSONArray("phoneLogs")
        assertEquals(1, phoneLogs.length())
        assertEquals(saved.id, phoneLogs.getJSONObject(0).getString("id"))
        assertEquals("Xiaomi 15", phoneLogs.getJSONObject(0).getString("deviceName"))
    }

    @Test
    fun `export desktop and phone logs return downloadable plain text`() {
        desktopLogFile.writeText("boot line 1\nboot line 2", Charsets.UTF_8)
        val store = EditorLogStore(dataDir)
        val saved = store.savePhoneLog(
            deviceId = "dev_123456",
            deviceName = "Pixel",
            appVersion = "0.6.15",
            capturedAt = 1_700_000_000_000L,
            content = "phone-log-body",
        )

        val handler = EditorApiHandler(dataDir, desktopLogProvider = { desktopLogFile })

        val desktopExport = handler.handle("GET", "logs/desktop/export", "")
        assertEquals(200, desktopExport.status)
        assertEquals("boot line 1\nboot line 2", desktopExport.body)
        assertTrue(desktopExport.headers["Content-Disposition"]?.contains("launcher.log") == true)

        val phoneDetail = handler.handle("GET", "logs/phone/${saved.id}", "")
        assertEquals(200, phoneDetail.status)
        assertEquals("phone-log-body", JSONObject(phoneDetail.body).getString("content"))

        val phoneExport = handler.handle("GET", "logs/phone/${saved.id}/export", "")
        assertEquals(200, phoneExport.status)
        assertEquals("phone-log-body", phoneExport.body)
        assertTrue(phoneExport.headers["Content-Disposition"]?.contains("ghostrun-phone-${saved.id}.log") == true)
    }

    @Test
    fun `rejects unsafe phone log id and supports delete and pull`() {
        val store = EditorLogStore(dataDir)
        val saved = store.savePhoneLog(
            deviceId = "dev_123456",
            deviceName = "Phone",
            appVersion = "0.6.15",
            capturedAt = 1_700_000_000_000L,
            content = "abc",
        )
        var pulled = false
        val handler = EditorApiHandler(
            dataDir = dataDir,
            desktopLogProvider = { null },
            onRequestPhoneLogs = {
                pulled = true
                true
            },
        )

        assertEquals(404, handler.handle("GET", "logs/phone/..%2Fsecret", "").status)
        assertEquals(404, handler.handle("GET", "logs/desktop/export", "").status)

        val pullRes = handler.handle("POST", "logs/phone/pull", "")
        assertEquals(200, pullRes.status)
        assertTrue(pulled)
        assertTrue(JSONObject(pullRes.body).getBoolean("triggered"))

        assertEquals(200, handler.handle("DELETE", "logs/phone/${saved.id}", "").status)
        assertFalse(store.listPhoneLogs().any { it.id == saved.id })
    }
}
