package com.ghostrun.app.data

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryWriteCoordinatorTest {

    private fun track(id: String, points: Int = 2) = Track(
        id = id,
        name = id,
        points = (0 until points).map { TrackPoint(30.0 + it * 0.001, 120.0) },
        loop = false,
    )

    @Test
    fun `decide keeps snapshot when generations unchanged`() {
        val g = LibraryWriteCoordinator.Generations(merge = 3, invalidate = 1)
        assertEquals(
            LibraryWriteCoordinator.Decision.WRITE_SNAPSHOT,
            LibraryWriteCoordinator.decide(g, g.copy()),
        )
    }

    @Test
    fun `decide merges when sync generation advanced`() {
        val captured = LibraryWriteCoordinator.Generations(merge = 3, invalidate = 1)
        val current = LibraryWriteCoordinator.Generations(merge = 4, invalidate = 1)
        assertEquals(
            LibraryWriteCoordinator.Decision.MERGE_INTO_DISK,
            LibraryWriteCoordinator.decide(captured, current),
        )
    }

    @Test
    fun `decide drops when invalidate generation advanced`() {
        val captured = LibraryWriteCoordinator.Generations(merge = 3, invalidate = 1)
        val current = LibraryWriteCoordinator.Generations(merge = 4, invalidate = 2)
        // invalidate 变化优先于 merge：恢复/清空后旧快照一律作废
        assertEquals(
            LibraryWriteCoordinator.Decision.DROP,
            LibraryWriteCoordinator.decide(captured, current),
        )
    }

    @Test
    fun `merge keeps freshly pulled route from disk`() {
        // 磁盘已含用户编辑后的 A 与同步刚拉入的 B；旧快照只有编辑前的 A'。
        val disk = TrackLibrary(listOf(track("A"), track("B")), "A")
        val staleSnapshot = TrackLibrary(listOf(track("A", points = 5)), "A")

        val merged = LibraryWriteCoordinator.merge(disk, staleSnapshot, changedIds = setOf("A"))

        // B 必须保留 —— 这是「同步拉入的新路线消失」的核心回归点。
        assertTrue(merged.tracks.any { it.id == "B" }, "同步拉入的 B 不应被过期快照抹掉")
        // 用户对 A 的编辑（快照里的版本）应当胜出。
        assertEquals(5, merged.tracks.first { it.id == "A" }.points.size)
    }

    @Test
    fun `merge only writes back routes the user actually changed`() {
        // 手机只改了 A；快照里的 B 是同步发生前的旧副本。
        // 磁盘上的 B' 是电脑端刚改完、同步拉进来的新版本，不能被旧 B 覆盖。
        val disk = TrackLibrary(listOf(track("A"), track("B", points = 7)), "A")
        val snapshot = TrackLibrary(listOf(track("A", points = 5), track("B", points = 2)), "A")

        val merged = LibraryWriteCoordinator.merge(disk, snapshot, changedIds = setOf("A"))

        assertEquals(5, merged.tracks.first { it.id == "A" }.points.size)
        assertEquals(7, merged.tracks.first { it.id == "B" }.points.size)
    }

    @Test
    fun `merge applies deletion recorded during sync window`() {
        // 用户在同步窗口里删掉了 B：合并时不能因为磁盘里还有 B 就让它复活。
        val disk = TrackLibrary(listOf(track("A"), track("B")), "A")
        val snapshot = TrackLibrary(listOf(track("A")), "A")

        val merged = LibraryWriteCoordinator.merge(
            disk,
            snapshot,
            changedIds = emptySet(),
            deletedIds = setOf("B"),
        )

        assertEquals(listOf("A"), merged.tracks.map { it.id })
    }

    @Test
    fun `merge adds route created during sync window`() {
        // 用户在同步窗口里新建了 C：磁盘没有，快照有且标记为改动，应写回。
        val disk = TrackLibrary(listOf(track("A"), track("B")), "A")
        val snapshot = TrackLibrary(listOf(track("A"), track("B"), track("C")), "C")

        val merged = LibraryWriteCoordinator.merge(disk, snapshot, changedIds = setOf("C"))

        assertEquals(setOf("A", "B", "C"), merged.tracks.map { it.id }.toSet())
        assertEquals("C", merged.activeTrackId)
    }

    @Test
    fun `merge does not resurrect route deleted from disk snapshot`() {
        // 磁盘已被同步/恢复更新为只有 A；旧快照仍记得已删除的 C。
        // merge 以后者为覆盖源，不会把磁盘上不存在的 C 重新加进来。
        val disk = TrackLibrary(listOf(track("A")), "A")
        val snapshot = TrackLibrary(listOf(track("A", points = 3)), "A")
        val merged = LibraryWriteCoordinator.merge(disk, snapshot, changedIds = setOf("A"))
        assertEquals(listOf("A"), merged.tracks.map { it.id })
    }

    @Test
    fun `merge falls back active id to disk when snapshot active missing`() {
        val disk = TrackLibrary(listOf(track("A"), track("B")), "B")
        val snapshot = TrackLibrary(listOf(track("A")), "GONE")
        val merged = LibraryWriteCoordinator.merge(disk, snapshot, changedIds = setOf("A"))
        // 快照的 active 不存在，回退到磁盘的选中项
        assertEquals("B", merged.activeTrackId)
    }
    @Test
    fun `merge applies dragged order and appends newly pulled routes`() {
        val disk = TrackLibrary(listOf(track("A"), track("B"), track("C"), track("D")), "A")
        val snapshot = TrackLibrary(listOf(track("C"), track("A"), track("B")), "C")
        val merged = LibraryWriteCoordinator.merge(
            disk, snapshot, changedIds = emptySet(), preferredOrder = listOf("C", "A", "B"),
        )
        assertEquals(listOf("C", "A", "B", "D"), merged.tracks.map { it.id })
    }

}
