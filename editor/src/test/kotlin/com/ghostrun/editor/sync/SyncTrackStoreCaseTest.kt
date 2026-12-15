package com.ghostrun.editor.sync

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class SyncTrackStoreCaseTest {

    private fun track(id: String) = Track(
        id = id,
        name = id,
        points = listOf(TrackPoint(36.0, 117.0), TrackPoint(36.001, 117.0)),
        loop = false,
    )

    @Test
    fun `ids differing only by case remain separate files`() {
        val dir = Files.createTempDirectory("ghostrun-sync-case").toFile()
        try {
            val store = SyncTrackStore(dir)
            assertTrue(store.write("RunA", track("RunA"), null) is SyncTrackStore.WriteResult.Ok)
            assertTrue(store.write("runa", track("runa"), null) is SyncTrackStore.WriteResult.Ok)
            assertEquals("RunA", store.read("RunA")?.id)
            assertEquals("runa", store.read("runa")?.id)
            assertEquals(2, store.list().size)
            assertEquals(2, java.io.File(dir, "tracks").listFiles()?.count { it.extension == "json" } ?: 0)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `many new writes stay readable through the index`() {
        val dir = Files.createTempDirectory("ghostrun-sync-many").toFile()
        try {
            val store = SyncTrackStore(dir)
            for (i in 0 until 200) {
                assertTrue(store.write("id-$i", track("id-$i"), null) is SyncTrackStore.WriteResult.Ok)
            }
            assertEquals(200, store.list().size)
            assertEquals("id-199", store.read("id-199")?.id)
        } finally {
            dir.deleteRecursively()
        }
    }
}
