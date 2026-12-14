package com.ghostrun.app.data

import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RoadSnapperTest {

    /** 沿经线铺一条直线，点间距约 11.1m（0.0001° 纬度）。 */
    private fun straightTrack(points: Int, loop: Boolean = false): Track = Track(
        id = "t",
        name = "t",
        points = (0 until points).map { TrackPoint(24.8 + it * 0.0001, 113.59) },
        loop = loop,
        createdAt = 0L,
    )

    @Test
    fun `pickTrace keeps endpoints and respects the point cap`() {
        // 2000 个点 ≈ 22km：间距被放大到 total/(MAX_POINTS-1)，总数封顶 200。
        val trace = RoadSnapper.pickTrace(straightTrack(2000))
        assertEquals(200, trace.size)
        assertEquals(24.8, trace.first().lat, 1e-9)
        assertEquals(24.8 + 1999 * 0.0001, trace.last().lat, 1e-9)
    }

    @Test
    fun `pickTrace samples no tighter than the target step`() {
        val trace = RoadSnapper.pickTrace(straightTrack(400))
        assertTrue(trace.size in 3..200)
        // 末段是「补上原路线终点」的那一段，允许短于目标间距；其余每段都不应过密。
        for (i in 1 until trace.size - 1) {
            val step = RoadSnapper.polylineLength(listOf(trace[i - 1], trace[i]))
            // 50m 目标间距，取点落在原顶点上，允许 12m（顶点间距）的粒度误差。
            assertTrue(step >= 50.0 - 12.0, "第 $i 段过密：$step")
        }
    }

    @Test
    fun `pickTrace keeps loop closed`() {
        val closed = Track(
            id = "loop",
            name = "loop",
            points = (0..40).map { TrackPoint(24.8 + it * 0.0001, 113.59) } +
                TrackPoint(24.8, 113.59),
            loop = true,
            createdAt = 0L,
        )
        val trace = RoadSnapper.pickTrace(closed)
        assertEquals(trace.first(), trace.last())
    }

    @Test
    fun `chunkTrace overlaps one point between batches`() {
        val points = (0 until 250).map { GeoPoint(24.8 + it * 0.0001, 113.59) }
        val chunks = RoadSnapper.chunkTrace(points)
        assertEquals(3, chunks.size)
        assertEquals(100, chunks[0].size)
        assertEquals(chunks[0].last(), chunks[1].first())
        assertEquals(chunks[1].last(), chunks[2].first())
        assertEquals(points.last(), chunks.last().last())
    }

    @Test
    fun `chunkTrace keeps a short trace in one request`() {
        val points = (0 until 60).map { GeoPoint(24.8 + it * 0.0001, 113.59) }
        assertEquals(1, RoadSnapper.chunkTrace(points).size)
    }

    @Test
    fun `length guard rejects the 10km to 18km blowup`() {
        assertFalse(RoadSnapper.lengthAcceptable(10_310.0, 18_456.0))
        assertTrue(RoadSnapper.lengthAcceptable(10_310.0, 10_900.0))
        assertTrue(RoadSnapper.lengthAcceptable(10_310.0, 8_500.0))
    }

    @Test
    fun `length guard rejects empty geometry`() {
        assertFalse(RoadSnapper.lengthAcceptable(1_000.0, 0.0))
    }

    @Test
    fun `polylineLength sums segment distances`() {
        val line = listOf(
            GeoPoint(24.8, 113.59),
            GeoPoint(24.8001, 113.59),
            GeoPoint(24.8002, 113.59),
        )
        val single = RoadSnapper.polylineLength(listOf(line[0], line[1]))
        assertEquals(single * 2, RoadSnapper.polylineLength(line), 1e-6)
        assertEquals(0.0, RoadSnapper.polylineLength(listOf(line[0])), 1e-9)
    }
}
