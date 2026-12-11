package com.ghostrun.core.sync

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.route.TrackProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TrackSyncPlannerTest {

    private fun meta(id: String, hash: String, name: String = id) =
        SyncTrackMeta(id = id, name = name, hash = hash, pointCount = 2)

    private fun track(name: String = "路线", profile: TrackProfile? = null): Track = Track(
        id = "t1",
        name = name,
        points = listOf(TrackPoint(24.78, 113.59), TrackPoint(24.781, 113.591)),
        loop = false,
        createdAt = 1000L,
        profile = profile,
    )

    @Test
    fun `两端一致时不需要传输，并刷新基线`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "h1")),
            remote = listOf(meta("a", "h1")),
            lastSynced = emptyMap(),
        )
        assertTrue(plan.isEmpty)
        assertEquals(1, plan.unchanged)
        assertEquals("h1", plan.synced["a"])
    }

    @Test
    fun `只有本地有且从未同步时推送`() {
        val plan = TrackSyncPlanner.plan(listOf(meta("a", "h1")), emptyList(), emptyMap())
        assertEquals(1, plan.pushes.size)
        assertEquals(TrackSyncDirection.PUSH, plan.pushes.first().direction)
        assertEquals(null, plan.pushes.first().remoteHash)
    }

    @Test
    fun `只有远端有且从未同步时拉取`() {
        val plan = TrackSyncPlanner.plan(emptyList(), listOf(meta("a", "h1")), emptyMap())
        assertEquals(1, plan.pulls.size)
        assertEquals(TrackSyncDirection.PULL, plan.pulls.first().direction)
        assertEquals("h1", plan.pulls.first().remoteHash)
    }

    @Test
    fun `本地改动、远端等于基线时推送`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "local")),
            remote = listOf(meta("a", "base")),
            lastSynced = mapOf("a" to "base"),
        )
        assertEquals(1, plan.pushes.size)
        assertEquals("base", plan.pushes.first().remoteHash)
    }

    @Test
    fun `远端改动、本地等于基线时拉取`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "base")),
            remote = listOf(meta("a", "remote")),
            lastSynced = mapOf("a" to "base"),
        )
        assertEquals(1, plan.pulls.size)
        assertEquals("remote", plan.pulls.first().remoteHash)
    }

    @Test
    fun `两端都改且不等于基线时判冲突`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "local")),
            remote = listOf(meta("a", "remote")),
            lastSynced = mapOf("a" to "base"),
        )
        assertTrue(plan.pulls.isEmpty() && plan.pushes.isEmpty())
        assertEquals(listOf("a"), plan.conflicts)
    }

    @Test
    fun `电脑删了、本地没改时保持现状（C2 不传播删除）`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "base")),
            remote = emptyList(),
            lastSynced = mapOf("a" to "base"),
        )
        assertTrue(plan.isEmpty)
        assertEquals(1, plan.unchanged)
    }

    @Test
    fun `本地删了、电脑没改时也不上传删除`() {
        val plan = TrackSyncPlanner.plan(
            local = emptyList(),
            remote = listOf(meta("a", "base")),
            lastSynced = mapOf("a" to "base"),
        )
        assertTrue(plan.isEmpty)
    }

    @Test
    fun `一端删除、另一端改过时判冲突`() {
        val deletedOnPc = TrackSyncPlanner.plan(
            local = listOf(meta("a", "local")),
            remote = emptyList(),
            lastSynced = mapOf("a" to "base"),
        )
        assertEquals(listOf("a"), deletedOnPc.conflicts)

        val deletedOnPhone = TrackSyncPlanner.plan(
            local = emptyList(),
            remote = listOf(meta("a", "remote")),
            lastSynced = mapOf("a" to "base"),
        )
        assertEquals(listOf("a"), deletedOnPhone.conflicts)
    }

    @Test
    fun `显式推送时，电脑已删除、本地未改也重新推送`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "h1")),
            remote = emptyList(),
            lastSynced = mapOf("a" to "h1"),
            pushMissingRemote = true,
        )
        assertEquals(1, plan.pushes.size)
        assertEquals("a", plan.pushes.first().id)
        assertEquals(null, plan.pushes.first().remoteHash)
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test
    fun `显式推送时，电脑已删除、本地改过也推送而非冲突`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "local")),
            remote = emptyList(),
            lastSynced = mapOf("a" to "base"),
            pushMissingRemote = true,
        )
        assertEquals(1, plan.pushes.size)
        assertEquals("a", plan.pushes.first().id)
        assertEquals(null, plan.pushes.first().remoteHash)
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test
    fun `默认仍尊重电脑端删除`() {
        val plan = TrackSyncPlanner.plan(
            local = listOf(meta("a", "h1")),
            remote = emptyList(),
            lastSynced = mapOf("a" to "h1"),
        )
        assertTrue(plan.pushes.isEmpty())
        assertEquals(1, plan.unchanged)
    }

    @Test
    fun `指纹对内容变化敏感、对等价实例稳定`() {
        val first = track()
        val same = first.copy(points = first.points.toList())
        assertEquals(TrackFingerprint.of(first), TrackFingerprint.of(same))

        assertNotEquals(TrackFingerprint.of(first), TrackFingerprint.of(first.copy(name = "改过")))
        assertNotEquals(
            TrackFingerprint.of(first),
            TrackFingerprint.of(first.copy(points = first.points.dropLast(1))),
        )
        assertNotEquals(
            TrackFingerprint.of(first),
            TrackFingerprint.of(first.copy(profile = TrackProfile(loopCount = 3))),
        )
    }
}
