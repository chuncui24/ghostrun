package com.ghostrun.core.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AtomicFileWriterTest {

    @Test
    fun writesAndReplacesTargetWithoutLeavingTempFile() {
        val dir = Files.createTempDirectory("ghostrun-atomic").toFile()
        try {
            val target = dir.resolve("tracks.json")
            AtomicFileWriter.writeUtf8Atomically(target, """{"v":1}""")
            assertEquals("""{"v":1}""", target.readText(Charsets.UTF_8))
            assertFalse(dir.resolve("tracks.json.tmp").exists())

            AtomicFileWriter.writeUtf8Atomically(target, """{"v":2,"ok":true}""")
            assertEquals("""{"v":2,"ok":true}""", target.readText(Charsets.UTF_8))
            assertTrue(target.exists())
            assertFalse(dir.resolve("tracks.json.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
