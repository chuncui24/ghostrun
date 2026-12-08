package com.ghostrun.core.log

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SimLogTest {

    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("simlog-test").toFile()
        SimLog.init(dir)
    }

    @AfterTest
    fun tearDown() {
        SimLog.reset()
        dir.deleteRecursively()
    }

    private fun currentText(): String = File(dir, "simlog.log").readText()

    @Test
    fun `writes timestamped lines with level and tag`() {
        SimLog.i("Mock", "started")
        SimLog.w("Mock", "no sensor")
        SimLog.e("Mock", "boom", IllegalStateException("bad state"))

        val text = currentText()
        assertTrue(text.contains(" I/Mock started"), text)
        assertTrue(text.contains(" W/Mock no sensor"), text)
        assertTrue(text.contains(" E/Mock boom"), text)
        assertTrue(text.contains("IllegalStateException"), text)
    }

    @Test
    fun `event writes structured line`() {
        SimLog.event("Mock", "start", "mode=速度优先 cadence=170")
        assertTrue(currentText().contains("event=start mode=速度优先 cadence=170"))
    }

    @Test
    fun `rotates when file exceeds limit`() {
        SimLog.init(dir, maxFileBytes = 1024L, maxFiles = 3)
        repeat(200) { SimLog.i("T", "line $it " + "x".repeat(40)) }

        val files = SimLog.files()
        assertTrue(files.size >= 2, files.map { it.name }.toString())
        assertTrue(files.size <= 3, files.map { it.name }.toString())
        assertEquals("simlog.log", files.first().name)
        assertTrue(files.any { it.name == "simlog.1.log" }, files.map { it.name }.toString())
        assertTrue(SimLog.totalBytes() > 0)
    }

    @Test
    fun `clear removes every log file`() {
        SimLog.init(dir, maxFileBytes = 1024L, maxFiles = 3)
        repeat(200) { SimLog.i("T", "line $it " + "x".repeat(40)) }
        assertTrue(SimLog.files().isNotEmpty())

        SimLog.clear()
        assertTrue(SimLog.files().isEmpty())
        assertEquals(0L, SimLog.totalBytes())
    }

    @Test
    fun `writes are dropped before init`() {
        SimLog.reset()
        SimLog.i("T", "ignored")
        assertTrue(SimLog.files().isEmpty())
    }
}
