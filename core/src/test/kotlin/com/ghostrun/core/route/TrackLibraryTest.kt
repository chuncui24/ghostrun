package com.ghostrun.core.route

import com.ghostrun.core.io.TrackJsonCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackLibraryTest {

    private fun t(id: String, name: String = id, pts: Int = 2): Track =
        Track(
            id = id,
            name = name,
            points = List(pts) { TrackPoint(36.0 + it * 0.001, 117.0) },
            loop = false,
        )

    @Test
    fun `empty library has null active`() {
        val lib = TrackLibrary()
        assertNull(lib.activeTrack)
        assertNull(lib.activeTrackId)
    }

    @Test
    fun `add appends and selects by default`() {
        val lib = TrackLibrary().add(t("a")).add(t("b"))
        assertEquals(listOf("a", "b"), lib.tracks.map { it.id })
        assertEquals("b", lib.activeTrackId)
        assertEquals("b", lib.activeTrack?.id)
    }

    @Test
    fun `add with select false keeps active but appends`() {
        val lib = TrackLibrary().add(t("a")).add(t("b"), select = false)
        assertEquals(2, lib.tracks.size)
        assertEquals("a", lib.activeTrackId)
    }

    @Test
    fun `add same id replaces instead of duplicating`() {
        val a = t("a", name = "old")
        val lib = TrackLibrary().add(a).add(a.copy(name = "new"))
        assertEquals(1, lib.tracks.size)
        assertEquals("new", lib.tracks.first().name)
    }

    @Test
    fun `replace keeps order`() {
        val lib = TrackLibrary().add(t("a")).add(t("b")).replace(t("a", name = "A2"))
        assertEquals(listOf("a", "b"), lib.tracks.map { it.id })
        assertEquals("A2", lib.tracks.first().name)
    }

    @Test
    fun `remove active falls back to first`() {
        val lib = TrackLibrary().add(t("a")).add(t("b")).remove("b")
        assertEquals(listOf("a"), lib.tracks.map { it.id })
        assertEquals("a", lib.activeTrackId)
    }

    @Test
    fun `remove non-active keeps active`() {
        val lib = TrackLibrary().add(t("a")).add(t("b")).remove("a")
        assertEquals("b", lib.activeTrackId)
    }

    @Test
    fun `select and rename`() {
        val lib = TrackLibrary().add(t("a")).add(t("b")).select("a").rename("a", "A!")
        assertEquals("a", lib.activeTrackId)
        assertEquals("A!", lib.tracks.first { it.id == "a" }.name)
    }

    @Test
    fun `move down keeps active id`() {
        val lib = TrackLibrary(listOf(t("a"), t("b"), t("c")), "c").move(0, 2)
        assertEquals(listOf("b", "c", "a"), lib.tracks.map { it.id })
        assertEquals("c", lib.activeTrackId)
    }

    @Test
    fun `move up keeps active id`() {
        val lib = TrackLibrary(listOf(t("a"), t("b"), t("c")), "a").move(2, 0)
        assertEquals(listOf("c", "a", "b"), lib.tracks.map { it.id })
        assertEquals("a", lib.activeTrackId)
    }

    @Test
    fun `move out of range is a no-op`() {
        val lib = TrackLibrary(listOf(t("a"), t("b")))
        assertEquals(listOf("a", "b"), lib.move(0, 5).tracks.map { it.id })
        assertEquals(listOf("a", "b"), lib.move(-1, 0).tracks.map { it.id })
        assertEquals(listOf("a", "b"), lib.move(1, 1).tracks.map { it.id })
    }

    @Test
    fun `normalized fixes missing active id`() {
        val lib = TrackLibrary(listOf(t("a"), t("b")), "zzz").normalized()
        assertEquals("a", lib.activeTrackId)
    }

    @Test
    fun `rename blank uses default name`() {
        val lib = TrackLibrary().add(t("a", name = "x")).rename("a", "  ")
        assertEquals("未命名路线", lib.tracks.first().name)
    }

    @Test
    fun `library json round trip`() {
        val lib = TrackLibrary(listOf(t("a", "A"), t("b", "B")), "b")
        val json = TrackJsonCodec.encodeLibrary(lib)
        val back = TrackJsonCodec.decodeLibrary(json)
        assertEquals(listOf("a", "b"), back.tracks.map { it.id })
        assertEquals("b", back.activeTrackId)
        assertEquals("B", back.activeTrack?.name)
    }

    @Test
    fun `decodeLibrary accepts legacy single track`() {
        val single = TrackJsonCodec.encode(t("solo", "Solo"))
        val lib = TrackJsonCodec.decodeLibrary(single)
        assertEquals(1, lib.tracks.size)
        assertEquals("solo", lib.activeTrackId)
        assertEquals("Solo", lib.tracks.first().name)
    }

    @Test
    fun `decodeLibrary blank returns empty`() {
        val lib = TrackJsonCodec.decodeLibrary("   ")
        assertTrue(lib.tracks.isEmpty())
        assertNull(lib.activeTrack)
    }
    @Test
    fun `replace new route keeps current selection`() {
        val lib = TrackLibrary(listOf(t("a"), t("b")), "a")
        val next = lib.replace(t("c"))
        assertEquals(listOf("a", "b", "c"), next.tracks.map { it.id })
        assertEquals("a", next.activeTrackId)
    }

    @Test
    fun `replace into empty library selects the new route`() {
        val next = TrackLibrary().replace(t("a"))
        assertEquals("a", next.activeTrackId)
    }

}
