package com.ghostrun.core.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HeartRateInterceptionPlannerTest {

    @Test
    fun decideAction_respectsStrategyRunningStateAndExistingRecords() {
        assertEquals(
            HeartRateInterceptionAction.BYPASS,
            HeartRateInterceptionPlanner.decideAction("DISABLED", isRunning = true, liveHeartRateBpm = 155, hasRealRecords = true),
        )
        assertEquals(
            HeartRateInterceptionAction.PASS_THROUGH_NOT_RUNNING,
            HeartRateInterceptionPlanner.decideAction("SMART_PROTECT", isRunning = false, liveHeartRateBpm = 155, hasRealRecords = true),
        )
        assertEquals(
            HeartRateInterceptionAction.PASS_THROUGH_NOT_RUNNING,
            HeartRateInterceptionPlanner.decideAction("FORCE_INJECT", isRunning = true, liveHeartRateBpm = 0, hasRealRecords = false),
        )
        assertEquals(
            HeartRateInterceptionAction.REWRITE_EXISTING,
            HeartRateInterceptionPlanner.decideAction("SMART_PROTECT", isRunning = true, liveHeartRateBpm = 158, hasRealRecords = true),
        )
        assertEquals(
            HeartRateInterceptionAction.PASS_THROUGH_EMPTY,
            HeartRateInterceptionPlanner.decideAction("SMART_PROTECT", isRunning = true, liveHeartRateBpm = 158, hasRealRecords = false),
        )
        assertEquals(
            HeartRateInterceptionAction.INJECT_SYNTHETIC,
            HeartRateInterceptionPlanner.decideAction("FORCE_INJECT", isRunning = true, liveHeartRateBpm = 158, hasRealRecords = false),
        )
    }

    @Test
    fun historyBuffer_interpolatesAndFallsBackWhenStale() {
        val buf = HeartRateHistoryBuffer(maxWindowMillis = 60_000L, maxEntries = 100)
        assertEquals(150, buf.resolveBpmAt(10_000L, fallbackBpm = 150))

        buf.record(10_000L, 120)
        buf.record(20_000L, 160)

        assertEquals(120, buf.resolveBpmAt(10_000L, fallbackBpm = 150))
        assertEquals(140, buf.resolveBpmAt(15_000L, fallbackBpm = 150))
        assertEquals(160, buf.resolveBpmAt(20_000L, fallbackBpm = 150))
        assertEquals(160, buf.resolveBpmAt(25_000L, fallbackBpm = 150))

        assertEquals(150, buf.resolveBpmAt(5_000_000L, fallbackBpm = 150, maxLookupDistanceMs = 30_000L))
        assertEquals(listOf(120, 160), buf.samplesInWindow(10_000L, 20_000L))

        buf.record(80_000L, 170)
        assertEquals(listOf(160, 170), buf.samplesInWindow(0L, 100_000L))
    }

    @Test
    fun synthesizeSampleTimestamps_boundsSampleCountAndPreservesEndpoints() {
        assertEquals(listOf(1_000L), HeartRateInterceptionPlanner.synthesizeSampleTimestamps(1_000L, 1_000L))

        val normal = HeartRateInterceptionPlanner.synthesizeSampleTimestamps(0L, 20_000L, intervalMs = 5_000L)
        assertEquals(listOf(0L, 5_000L, 10_000L, 15_000L, 20_000L), normal)

        val large = HeartRateInterceptionPlanner.synthesizeSampleTimestamps(0L, 3_600_000L, intervalMs = 5_000L, maxSamples = 60)
        assertTrue(large.size <= 60)
        assertEquals(0L, large.first())
        assertEquals(3_600_000L, large.last())
    }

    @Test
    fun computeAggregateStats_computesAvgMinMaxAndCount() {
        assertNull(HeartRateInterceptionPlanner.computeAggregateStats(emptyList()))
        val stats = HeartRateInterceptionPlanner.computeAggregateStats(listOf(140, 150, 162))!!
        assertEquals(151L, stats.avgBpm)
        assertEquals(140L, stats.minBpm)
        assertEquals(162L, stats.maxBpm)
        assertEquals(3L, stats.count)
    }
}
