package com.ghostrun.core.log

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LogArchiverTest {

    private lateinit var root: File
    private lateinit var srcDir: File
    private lateinit var outDir: File

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("log-archive-test").toFile()
        srcDir = File(root, "logs").apply { mkdirs() }
        outDir = File(root, "out")
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `archive zips logs plus manifest`() {
        val a = File(srcDir, "a.log").apply { writeText("hello a\n") }
        val b = File(srcDir, "b.log").apply { writeText("hello b\n") }
        val missing = File(srcDir, "missing.log")

        val zip = LogArchiver.archive(
            sourceFiles = listOf(a, b, missing),
            outputDir = outDir,
            stamp = "20261208-150405",
            manifest = mapOf("app" to "1.0", "device" to "Pixel"),
        )

        assertTrue(zip.isFile)
        assertEquals("ghostrun-logs-20261208-150405.zip", zip.name)

        val entries = LogArchiver.entries(zip)
        assertEquals(3, entries.size, entries.toString())
        assertTrue(entries.containsAll(listOf("logs/a.log", "logs/b.log", LogArchiver.MANIFEST_ENTRY)))

        assertEquals("hello a\n", LogArchiver.readEntry(zip, "logs/a.log"))
        val manifest = LogArchiver.readEntry(zip, LogArchiver.MANIFEST_ENTRY)!!
        assertTrue(manifest.contains("app=1.0"), manifest)
        assertTrue(manifest.contains("device=Pixel"), manifest)
        assertNull(LogArchiver.readEntry(zip, "logs/missing.log"))
    }

    @Test
    fun `manifest flattens newlines`() {
        val a = File(srcDir, "a.log").apply { writeText("x") }
        val zip = LogArchiver.archive(listOf(a), outDir, "s", mapOf("note" to "line1\nline2"))
        val manifest = LogArchiver.readEntry(zip, LogArchiver.MANIFEST_ENTRY)!!
        assertTrue(manifest.contains("note=line1 line2"), manifest)
    }
}
