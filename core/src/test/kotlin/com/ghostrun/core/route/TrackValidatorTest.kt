package com.ghostrun.core.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackValidatorTest {

    @Test
    fun `clean track reports no issues`() {
        val t = Track(
            id = "ok",
            name = "操场",
            points = listOf(
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.667862, 117.027707),
                TrackPoint(36.667862, 117.027957),
            ),
            loop = false,
        )
        val report = TrackValidator.inspect(t)
        assertFalse(report.hasIssues)
        assertEquals(0, report.zeroOriginCount)
        assertEquals(0, report.outOfChinaCount)
        assertEquals(0, report.jumpSegmentCount)
        assertEquals(0, report.duplicateCount)
    }

    @Test
    fun `detects zero origin, out of china, jump, and duplicate points`() {
        val t = Track(
            id = "dirty",
            name = "脏路线",
            points = listOf(
                TrackPoint(0.0, 0.0),
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.669000, 117.027707),
                TrackPoint(48.8566, 2.3522),
            ),
            loop = false,
        )
        val report = TrackValidator.inspect(t)
        assertTrue(report.hasIssues)
        assertTrue(report.canAutoClean)
        assertEquals(1, report.zeroOriginCount)
        assertEquals(1, report.outOfChinaCount)
        assertEquals(1, report.duplicateCount)
        assertTrue(report.jumpSegmentCount >= 2)
        assertTrue(report.maxJumpMeters > 50.0)
    }

    @Test
    fun `cleanObviousIssues removes zero origin and duplicates`() {
        val t = Track(
            id = "clean",
            name = "待清理",
            points = listOf(
                TrackPoint(0.0, 0.0),
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.667662, 117.027708),
                TrackPoint(36.667862, 117.027707),
            ),
            loop = false,
        )
        val cleaned = TrackValidator.cleanObviousIssues(t)
        assertEquals(2, cleaned.points.size)
        val report = TrackValidator.inspect(cleaned)
        assertEquals(0, report.zeroOriginCount)
        assertEquals(0, report.duplicateCount)
    }

    // ---------- P2-5 ----------

    @Test
    fun `closed track detects jump on the closing segment`() {
        // 三个点两两相邻很近，但末点离首点很远：以前只查相邻点，
        // 这条「闭合处瞬移 10 公里」的路线能通过校验。
        val t = Track(
            id = "close-jump",
            name = "闭合跳变",
            // 相邻各差 0.0003°（约 33m，低于 50m 阈值），但末点回到首点要跨 66m。
            points = listOf(
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.667962, 117.027707),
                TrackPoint(36.668262, 117.027707),
            ),
            loop = true,
        )
        val report = TrackValidator.inspect(t)
        assertEquals(1, report.jumpSegmentCount)
        assertTrue(report.maxJumpMeters > TrackValidator.MAX_SEGMENT_METERS)
    }

    @Test
    fun `open track does not check a closing segment`() {
        val t = Track(
            id = "open",
            name = "开环",
            points = listOf(
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.667762, 117.027707),
                TrackPoint(36.667862, 117.027707),
            ),
            loop = false,
        )
        assertEquals(0, TrackValidator.inspect(t).jumpSegmentCount)
    }

    @Test
    fun `well formed closed track reports no jump`() {
        val t = Track.loopAround(
            name = "跑道",
            center = com.ghostrun.core.geo.GeoPoint(36.667662, 117.027707),
            radiusMeters = 200.0,
            id = "ok-loop",
        )
        assertEquals(0, TrackValidator.inspect(t).jumpSegmentCount)
    }
}
