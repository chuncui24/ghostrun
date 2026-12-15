package com.ghostrun.core.io

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BackupIntegrityTest {

    private fun track(id: String) = Track(
        id = id,
        name = id,
        points = listOf(TrackPoint(36.0, 117.0), TrackPoint(36.001, 117.0)),
        loop = false,
    )

    private fun validJson(): String = BackupCodec.encode(
        GhostRunBackup(appVersion = "test", library = TrackLibrary(listOf(track("a")), "a")),
    )

    @Test
    fun `missing library is marked absent and cannot be restored`() {
        val root = JSONObject(validJson())
        root.remove("library")
        val backup = BackupCodec.decode(root.toString())
        assertFalse(backup.libraryIntegrity.present)
        assertNotNull(BackupCodec.validateLibraryForRestore(backup))
    }

    @Test
    fun `corrupted track entry is counted instead of silently dropped`() {
        val root = JSONObject(validJson())
        root.getJSONObject("library").getJSONArray("tracks").put(JSONObject().put("id", "bad"))
        val backup = BackupCodec.decode(root.toString())
        assertEquals(2, backup.libraryIntegrity.declaredEntries)
        assertEquals(1, backup.libraryIntegrity.parsedEntries)
        assertEquals(1, backup.libraryIntegrity.invalidEntries)
        assertFalse(backup.libraryIntegrity.complete)
        assertNotNull(BackupCodec.validateLibraryForRestore(backup))
    }

    @Test
    fun `valid empty library stays distinguishable from a missing one`() {
        val backup = BackupCodec.decode(BackupCodec.encode(GhostRunBackup(library = TrackLibrary())))
        assertTrue(backup.libraryIntegrity.present)
        assertTrue(backup.libraryIntegrity.complete)
        assertEquals(0, backup.libraryIntegrity.declaredEntries)
        assertEquals(null, BackupCodec.validateLibraryForRestore(backup))
    }
}
