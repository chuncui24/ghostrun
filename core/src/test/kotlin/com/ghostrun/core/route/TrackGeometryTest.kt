package com.ghostrun.core.route

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackGeometryTest {

    /** 一个标准的 90° 直角拐弯：东行 100m 后北行 100m。 */
    private fun rightAngleTrack(): Track {
        val a = GeoPoint(36.0, 117.0)
        val b = Geo.offset(a, 100.0, 90.0)    // 向东 100m
        val c = Geo.offset(b, 100.0, 0.0)     // 向北 100m
        return Track(
            id = "ra", name = "直角",
            points = listOf(a, b, c).map { TrackPoint.of(it) },
        )
    }

    /** 一条简单的直线。 */
    private fun lineTrack(n: Int = 3): Track {
        val base = GeoPoint(36.0, 117.0)
        val pts = (0 until n).map { i ->
            TrackPoint.of(Geo.offset(base, i * 50.0, 45.0))
        }
        return Track(id = "line", name = "直线", points = pts)
    }

    // ================= 插值加密 =================

    @Test
    fun `densify adds points at roughly the step interval`() {
        // 一条 ~100m 直线，10m 一步应该出 ~11 个点
        val t = lineTrack(3)   // 2 段 × 50m = 100m
        val d = TrackGeometry.densify(t, 10.0)
        assertTrue(d.points.size >= 10, "got ${d.points.size}")
        assertTrue(d.points.size <= 14, "too many: ${d.points.size}")
    }

    @Test
    fun `densify preserves total length`() {
        val t = rightAngleTrack()
        val before = t.lengthMeters()
        val after = TrackGeometry.densify(t, 5.0).lengthMeters()
        // 加密不改变总长（只是加密采样）
        assertEquals(before, after, before * 0.02)
    }

    @Test
    fun `densify keeps endpoints`() {
        val t = lineTrack(3)
        val d = TrackGeometry.densify(t, 10.0)
        val first = t.points.first()
        val last = t.points.last()
        assertTrue(Geo.distanceMeters(d.points.first().toGeo(), first.toGeo()) < 0.01)
        assertTrue(Geo.distanceMeters(d.points.last().toGeo(), last.toGeo()) < 0.01)
    }

    @Test
    fun `densify keeps original points when asked`() {
        val t = lineTrack(3)
        val d = TrackGeometry.densify(t, 10.0, keepOriginal = true)
        // 原始点应该都还在
        for (op in t.points) {
            val found = d.points.any {
                Geo.distanceMeters(it.toGeo(), op.toGeo()) < 0.01
            }
            assertTrue(found, "original point ${op.lat},${op.lng} missing")
        }
    }

    @Test
    fun `densify with huge step is a no-op`() {
        val t = lineTrack(3)
        val d = TrackGeometry.densify(t, 100000.0)
        // 没有中间点可插，但首尾必须保留
        assertTrue(d.points.size >= 2, "got ${d.points.size}")
        assertTrue(d.points.size <= t.points.size + 1, "grew unexpectedly: ${d.points.size}")
        // 首尾必须和原来一致
        assertTrue(Geo.distanceMeters(d.points.first().toGeo(), t.points.first().toGeo()) < 0.01)
        assertTrue(Geo.distanceMeters(d.points.last().toGeo(), t.points.last().toGeo()) < 0.01)
    }

    @Test
    fun `densify keeps all three original points on a 3-point line`() {
        val t = lineTrack(3)
        val d = TrackGeometry.densify(t, 100000.0)
        // 原始 3 个点应该都保留（step 太大插不出中间点）
        for (op in t.points) {
            val found = d.points.any {
                Geo.distanceMeters(it.toGeo(), op.toGeo()) < 0.01
            }
            assertTrue(found, "original point missing: ${op.lat},${op.lng}")
        }
    }

    @Test
    fun `densify with zero step returns input`() {
        val t = lineTrack(3)
        assertEquals(t.points, TrackGeometry.densify(t, 0.0).points)
        assertEquals(t.points, TrackGeometry.densify(t, -5.0).points)
    }

    @Test
    fun `densify on single point returns input`() {
        val t = Track(id = "one", name = "one", points = listOf(TrackPoint(36.0, 117.0)))
        assertEquals(1, TrackGeometry.densify(t, 5.0).points.size)
    }

    @Test
    fun `densify does not produce duplicate consecutive points`() {
        val t = rightAngleTrack()
        val d = TrackGeometry.densify(t, 3.0)
        for (i in 0 until d.points.size - 1) {
            val dist = Geo.distanceMeters(d.points[i].toGeo(), d.points[i + 1].toGeo())
            assertTrue(dist > 0.01, "duplicate at $i: dist=$dist")
        }
    }

    // ================= 圆角化 =================

    @Test
    fun `roundCorners replaces right angle with arc`() {
        val t = rightAngleTrack()
        val r = TrackGeometry.roundCorners(t, radiusMeters = 8.0)
        // 圆角会引入额外的点
        assertTrue(r.points.size > t.points.size,
            "should add arc points: ${r.points.size} vs ${t.points.size}")
        // 但总长应该变短（走弦而不是直角）
        assertTrue(r.lengthMeters() < t.lengthMeters(),
            "rounded should be shorter: ${r.lengthMeters()} vs ${t.lengthMeters()}")
    }

    @Test
    fun `roundCorners shortens the path`() {
        val t = rightAngleTrack()
        val before = t.lengthMeters()
        val after = TrackGeometry.roundCorners(t, 10.0).lengthMeters()
        // 90° 拐角，半径 10m：省下 2*10 - π*10/2 ≈ 4.3m
        assertTrue(after < before, "should shorten: $after vs $before")
        assertTrue(after > before - 20.0, "shortened too much: $after vs $before")
    }

    @Test
    fun `roundCorners keeps endpoints`() {
        val t = rightAngleTrack()
        val r = TrackGeometry.roundCorners(t, 8.0)
        assertTrue(Geo.distanceMeters(r.points.first().toGeo(), t.points.first().toGeo()) < 0.01)
        assertTrue(Geo.distanceMeters(r.points.last().toGeo(), t.points.last().toGeo()) < 0.01)
    }

    @Test
    fun `roundCorners leaves straight line alone`() {
        val t = lineTrack(5)
        val r = TrackGeometry.roundCorners(t, 8.0)
        // 直线没有拐角，点数应该不变
        assertEquals(t.points.size, r.points.size)
        assertEquals(t.lengthMeters(), r.lengthMeters(), 0.01)
    }

    @Test
    fun `roundCorners with small angle threshold leaves gentle curve`() {
        // 一个很平缓的弯（170° 内角），默认阈值 45° 不该处理
        val a = GeoPoint(36.0, 117.0)
        val b = Geo.offset(a, 100.0, 0.0)
        val c = Geo.offset(b, 100.0, 10.0)   // 只偏 10°
        val t = Track(id = "g", name = "缓弯",
            points = listOf(a, b, c).map { TrackPoint.of(it) })
        val r = TrackGeometry.roundCorners(t, 8.0, minAngleDeg = 45.0)
        assertEquals(t.points.size, r.points.size, "gentle curve should be untouched")
    }

    @Test
    fun `roundCorners with aggressive threshold handles gentle curve`() {
        val a = GeoPoint(36.0, 117.0)
        val b = Geo.offset(a, 100.0, 0.0)
        val c = Geo.offset(b, 100.0, 30.0)
        val t = Track(id = "g2", name = "缓弯",
            points = listOf(a, b, c).map { TrackPoint.of(it) })
        val r = TrackGeometry.roundCorners(t, 8.0, minAngleDeg = 10.0)
        assertTrue(r.points.size > t.points.size, "should round a 30° bend")
    }

    @Test
    fun `roundCorners with huge radius does not eat the track`() {
        // 半径远大于边长，必须收缩，不能把点吞掉
        val t = rightAngleTrack()
        val r = TrackGeometry.roundCorners(t, radiusMeters = 5000.0)
        assertTrue(r.points.size >= 3, "must keep at least 3 points, got ${r.points.size}")
        assertTrue(r.lengthMeters() > 50.0, "path destroyed: ${r.lengthMeters()}")
        // 起终点必须还在
        assertTrue(Geo.distanceMeters(r.points.first().toGeo(), t.points.first().toGeo()) < 1.0)
        assertTrue(Geo.distanceMeters(r.points.last().toGeo(), t.points.last().toGeo()) < 1.0)
    }

    @Test
    fun `roundCorners with zero radius returns input`() {
        val t = rightAngleTrack()
        assertEquals(t.points, TrackGeometry.roundCorners(t, 0.0).points)
    }

    @Test
    fun `roundCorners on two points returns input`() {
        val t = lineTrack(2)
        assertEquals(t.points.size, TrackGeometry.roundCorners(t, 8.0).points.size)
    }

    @Test
    fun `roundCorners output has no duplicate points`() {
        val t = rightAngleTrack()
        val r = TrackGeometry.roundCorners(t, 8.0)
        for (i in 0 until r.points.size - 1) {
            val d = Geo.distanceMeters(r.points[i].toGeo(), r.points[i + 1].toGeo())
            assertTrue(d > 0.01, "duplicate at $i")
        }
    }

    @Test
    fun `roundCorners produces a smooth arc not a spike`() {
        // 圆角化后，拐点附近相邻点的转角应该明显小于 90°
        val t = rightAngleTrack()
        val r = TrackGeometry.roundCorners(t, 8.0)

        // 找到中间那段（圆弧），检查相邻点转角
        var maxTurn = 0.0
        for (i in 1 until r.points.size - 1) {
            val p = r.points[i - 1].toGeo()
            val c = r.points[i].toGeo()
            val n = r.points[i + 1].toGeo()
            val inB = Geo.bearingDegrees(p, c)
            val outB = Geo.bearingDegrees(c, n)
            var turn = outB - inB
            while (turn > 180) turn -= 360
            while (turn < -180) turn += 360
            maxTurn = maxOf(maxTurn, kotlin.math.abs(turn))
        }
        // 圆角化后最大转角应远小于 90°（每段只转 90/6=15°）
        assertTrue(maxTurn < 40.0, "still too sharp: $maxTurn")
    }

    // ================= 组合 =================

    @Test
    fun `smooth both rounds and densifies`() {
        val t = rightAngleTrack()
        val s = TrackGeometry.smooth(t, radiusMeters = 8.0, stepMeters = 4.0)
        // 应该比原轨迹点多（圆角加点 + 加密）
        assertTrue(s.points.size > t.points.size)
        // 总长应该比原轨迹短（圆角省了距离）
        assertTrue(s.lengthMeters() < t.lengthMeters())
        // 但不能短太多
        assertTrue(s.lengthMeters() > t.lengthMeters() * 0.8)
    }

    @Test
    fun `smooth preserves endpoints`() {
        val t = rightAngleTrack()
        val s = TrackGeometry.smooth(t, 8.0, 4.0)
        assertTrue(Geo.distanceMeters(s.points.first().toGeo(), t.points.first().toGeo()) < 0.01)
        assertTrue(Geo.distanceMeters(s.points.last().toGeo(), t.points.last().toGeo()) < 0.01)
    }

    @Test
    fun `smooth on straight line is stable`() {
        val t = lineTrack(4)
        val s = TrackGeometry.smooth(t, 8.0, 5.0)
        assertTrue(s.points.size >= t.points.size)
        assertEquals(t.lengthMeters(), s.lengthMeters(), t.lengthMeters() * 0.02)
    }

    @Test
    fun `smooth is idempotent enough`() {
        // 连续两次 smooth 不应该让轨迹崩掉
        val t = rightAngleTrack()
        val s1 = TrackGeometry.smooth(t, 8.0, 4.0)
        val s2 = TrackGeometry.smooth(s1, 8.0, 4.0)
        assertTrue(s2.points.size > 3)
        assertTrue(s2.lengthMeters() > 50.0)
        assertTrue(s2.lengthMeters() < t.lengthMeters() * 1.1)
    }

    // ================= 防呆 =================

    @Test
    fun `densify clamps tiny step to minimum`() {
        // 1cm 步长以前会让一条 10km 路线产出百万点把堆打满；现在必须被抬到下限。
        val t = lineTrack(3)   // 100m
        val d = TrackGeometry.densify(t, 0.01)

        // 100m / 0.5m 下限 ≈ 200 个点量级；按 1cm 算会是 10000 个。
        assertTrue(
            d.points.size < 1000,
            "步长应被夹到 ${TrackGeometry.MIN_DENSIFY_STEP_METERS}m，实际产出 ${d.points.size} 点",
        )
        assertTrue(d.points.size >= 100, "下限也不该把点数压得太少：${d.points.size}")
    }

    @Test
    fun `densify at exactly minimum step matches clamped result`() {
        // 传入下限本身与传入更小值应得到同样结果（证明是 coerce 而不是别的分支）。
        val t = lineTrack(3)
        val atMin = TrackGeometry.densify(t, TrackGeometry.MIN_DENSIFY_STEP_METERS)
        val belowMin = TrackGeometry.densify(t, 0.001)
        assertEquals(atMin.points.size, belowMin.points.size)
    }

    @Test
    fun `densify throws when output exceeds point cap`() {
        // 造一条足够长的路线 + 最小步长，必然突破上限。
        val base = GeoPoint(36.0, 117.0)
        val longTrack = Track(
            id = "long", name = "超长",
            points = (0..2).map { TrackPoint.of(Geo.offset(base, it * 400_000.0, 45.0)) },
        )
        val ex = runCatching {
            TrackGeometry.densify(longTrack, TrackGeometry.MIN_DENSIFY_STEP_METERS)
        }.exceptionOrNull()

        assertTrue(ex is IllegalArgumentException, "超限应抛 IllegalArgumentException，实际：$ex")
        assertTrue(
            ex.message.orEmpty().contains(TrackGeometry.MAX_DENSIFY_POINTS.toString()),
            "异常信息应带上上限，实际：${ex.message}",
        )
    }

    @Test
    fun `densify normal step stays well under cap`() {
        // 常规用法（10m 步长）绝不该触到上限，否则就是误伤。
        val t = rightAngleTrack()
        val d = TrackGeometry.densify(t, 10.0)
        assertTrue(d.points.size < TrackGeometry.MAX_DENSIFY_POINTS)
    }

    @Test
    fun `densify non-positive step still returns input unchanged`() {
        // 夹取不能破坏「<=0 表示不处理」的既有约定。
        val t = lineTrack(3)
        assertEquals(t.points.size, TrackGeometry.densify(t, 0.0).points.size)
        assertEquals(t.points.size, TrackGeometry.densify(t, -5.0).points.size)
    }

    @Test
    fun `geometry ops do not mutate input track`() {
        val t = rightAngleTrack()
        val originalSize = t.points.size
        val originalLen = t.lengthMeters()
        TrackGeometry.densify(t, 5.0)
        TrackGeometry.roundCorners(t, 8.0)
        TrackGeometry.smooth(t, 8.0, 4.0)
        assertEquals(originalSize, t.points.size)
        assertEquals(originalLen, t.lengthMeters(), 1e-6)
    }

    @Test
    fun `all ops preserve loop flag and metadata`() {
        val t = rightAngleTrack().copy(name = "元数据", loop = false, createdAt = 42L)
        val s = TrackGeometry.smooth(t, 8.0, 4.0)
        assertEquals("元数据", s.name)
        assertFalse(s.loop)
        assertEquals(42L, s.createdAt)
        assertEquals(t.id, s.id)
    }
}
