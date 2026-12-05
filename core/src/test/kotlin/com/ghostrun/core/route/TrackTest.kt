package com.ghostrun.core.route

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackTest {

    private fun track(points: List<TrackPoint>, loop: Boolean = true) =
        Track(id = "t", name = "测试", points = points, loop = loop)

    @Test
    fun `length is sum of segment lengths`() {
        val a = TrackPoint(36.0, 117.0)
        val b = TrackPoint(36.0, 117.001)   // ~95 m
        val c = TrackPoint(36.0, 117.002)
        // 开放轨迹：长度就是各段之和
        val t = track(listOf(a, b, c), loop = false)
        val expected = Geo.distanceMeters(a.toGeo(), b.toGeo()) +
            Geo.distanceMeters(b.toGeo(), c.toGeo())
        assertEquals(expected, t.lengthMeters(), 1e-6)
    }

    @Test
    fun `closed track length includes the closing segment`() {
        val a = TrackPoint(36.0, 117.0)
        val b = TrackPoint(36.0, 117.001)
        val c = TrackPoint(36.0, 117.002)
        val open = track(listOf(a, b, c), loop = false)
        val closed = track(listOf(a, b, c), loop = true)

        // 闭环比开放多一段 a→c 的回程
        val closing = Geo.distanceMeters(c.toGeo(), a.toGeo())
        assertEquals(open.lengthMeters() + closing, closed.lengthMeters(), 1e-6)
        assertTrue(closed.lengthMeters() > open.lengthMeters())
    }

    @Test
    fun `closed track with coincident endpoints does not double count`() {
        val a = TrackPoint(36.0, 117.0)
        val b = TrackPoint(36.0, 117.001)
        val t = track(listOf(a, b, a), loop = true)   // 首末已重合
        val expected = Geo.distanceMeters(a.toGeo(), b.toGeo()) * 2
        assertEquals(expected, t.lengthMeters(), 1e-6)
    }

    @Test
    fun `simulationPoints appends first point for closed track`() {
        val a = TrackPoint(36.0, 117.0)
        val b = TrackPoint(36.0, 117.001)
        val c = TrackPoint(36.0, 117.002)
        val closed = track(listOf(a, b, c), loop = true)
        val sim = closed.simulationPoints()
        assertEquals(4, sim.size, "should append first point")
        assertEquals(a.lat, sim.last().lat, 1e-9)
        assertEquals(a.lng, sim.last().lng, 1e-9)
    }

    @Test
    fun `simulationPoints is identity for open track`() {
        val a = TrackPoint(36.0, 117.0)
        val b = TrackPoint(36.0, 117.001)
        val open = track(listOf(a, b), loop = false)
        assertEquals(open.points, open.simulationPoints())
    }

    @Test
    fun `simulationPoints does not duplicate coincident endpoints`() {
        val a = TrackPoint(36.0, 117.0)
        val b = TrackPoint(36.0, 117.001)
        val t = track(listOf(a, b, a), loop = true)
        assertEquals(3, t.simulationPoints().size, "should not append again")
    }

    @Test
    fun `length of single point is zero`() {
        assertEquals(0.0, track(listOf(TrackPoint(36.0, 117.0))).lengthMeters(), 1e-9)
    }

    @Test
    fun `isUsable requires two distinct points`() {
        assertFalse(track(listOf(TrackPoint(36.0, 117.0))).isUsable())
        assertFalse(track(listOf(TrackPoint(36.0, 117.0), TrackPoint(36.0, 117.0))).isUsable())
        assertTrue(track(listOf(TrackPoint(36.0, 117.0), TrackPoint(36.0, 117.001))).isUsable())
    }

    @Test
    fun `loopAround produces usable track of right length`() {
        val center = GeoPoint(36.667662, 117.027707)
        val t = Track.loopAround("跑道", center, radiusMeters = 200.0)
        assertTrue(t.isUsable())
        // 200m 半径圆周长 ≈ 1257 m
        assertEquals(1256.6, t.lengthMeters(), 30.0)
        assertTrue(t.loop)
        assertTrue(t.points.size >= 8)
    }

    @Test
    fun `simplified removes near-duplicate points`() {
        val a = TrackPoint(36.0, 117.0)
        val near = TrackPoint(36.0, 117.0000001)   // ~1 cm away
        val far = TrackPoint(36.0, 117.01)
        val t = track(listOf(a, near, far))
        val s = t.simplified(toleranceMeters = 2.0)
        assertEquals(2, s.points.size, "should drop the near-duplicate")
        assertEquals(a, s.points[0])
        assertEquals(far, s.points[1])
    }

    @Test
    fun `simplified keeps shape points`() {
        val a = TrackPoint(36.0, 117.0)
        val b = TrackPoint(36.001, 117.0)     // ~111 m north
        val c = TrackPoint(36.001, 117.001)
        val t = track(listOf(a, b, c))
        val s = t.simplified(toleranceMeters = 2.0)
        assertEquals(3, s.points.size, "all three are distinct corners")
    }

    @Test
    fun `simplified on short track is a no-op`() {
        val t = track(listOf(TrackPoint(36.0, 117.0), TrackPoint(36.0, 117.001)))
        assertEquals(2, t.simplified().points.size)
    }

    @Test
    fun `simplified removes points closer than tolerance`() {
        // 64 顶点、100m 半径圆：相邻点间距约 9.8m
        // 容差 12m 应该删掉一半点，容差 5m 不应删任何点
        val t = Track.loopAround("r", GeoPoint(36.0, 117.0), 100.0, vertices = 64)

        val loose = t.simplified(12.0)
        assertTrue(loose.points.size < t.points.size,
            "tolerance 12m should reduce: ${loose.points.size} vs ${t.points.size}")

        val tight = t.simplified(5.0)
        assertEquals(t.points.size, tight.points.size,
            "tolerance 5m should not remove 9.8m-spaced points")

        // 宽松简化后总长仍应接近原长（圆弧被弦近似）
        assertEquals(t.lengthMeters(), loose.lengthMeters(), t.lengthMeters() * 0.05)
    }

    @Test
    fun `defaultId is unique`() {
        val ids = mutableSetOf<String>()
        repeat(50) { ids.add(Track.defaultId()) }
        assertEquals(50, ids.size, "ids should be unique, got ${ids.size}")
    }

    @Test
    fun `geoPoints converts every point`() {
        val t = track(listOf(TrackPoint(36.0, 117.0, 55.0), TrackPoint(36.001, 117.001, 56.0)))
        val geo = t.geoPoints()
        assertEquals(2, geo.size)
        assertEquals(36.0, geo[0].lat, 1e-9)
        assertEquals(55.0, geo[0].alt, 1e-9)
    }

    @Test
    fun `copy keeps identity`() {
        val t = track(listOf(TrackPoint(36.0, 117.0), TrackPoint(36.0, 117.001)))
        val renamed = t.copy(name = "新名字")
        assertEquals(t.id, renamed.id)
        assertEquals("新名字", renamed.name)
        assertEquals(t.points, renamed.points)
    }

    /**
     * 需求 1 的防呆：路线录制点偏移到 (0,0)。
     * 这里验证 (0,0) 这种明显无效的点会被 isUsable / lengthMeters 判定为不可用。
     */
    @Test
    fun `track with origin points is rejected`() {
        val t = track(listOf(TrackPoint(0.0, 0.0), TrackPoint(0.0, 0.0)))
        assertFalse(t.isUsable(), "origin-to-origin track must be unusable")
        assertEquals(0.0, t.lengthMeters(), 1e-9)
    }

    @Test
    fun `track from origin to real location is still valid`() {
        // (0,0) 到济南约 5000+ km，长度非零，但这种路线本身就是录制 bug 的产物
        val t = track(listOf(TrackPoint(0.0, 0.0), TrackPoint(36.667662, 117.027707)))
        assertTrue(t.lengthMeters() > 1_000_000.0, "should be flagged as absurd distance")
        // 由 app 层用距离阈值拒绝；core 只负责给出真实长度
    }
}
