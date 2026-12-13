package com.ghostrun.core.route

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TrackPresetsTest {

    private val center = GeoPoint(36.667662, 117.027707, 50.0)

    @Test
    fun `theoretical length matches the IAAF 400m standard`() {
        // 2 × 84.39 + 2π × 36.80 ≈ 400.00
        assertEquals(400.0, TrackPresets.theoreticalLengthMeters(), 0.01)
        assertEquals(TrackPresets.STANDARD_TRACK_LENGTH_M, TrackPresets.theoreticalLengthMeters(), 0.01)
    }

    @Test
    fun `generated track is usable and closed`() {
        val track = TrackPresets.standardTrack(center)
        assertTrue(track.isUsable(), "track must be usable")
        assertTrue(track.loop, "track must be a loop")
        val first = track.points.first().toGeo()
        val last = track.points.last().toGeo()
        // 末点必须回到起点（< 1 cm），否则模拟器走完会瞬移
        assertTrue(
            Geo.distanceMeters(first, last) < 0.01,
            "loop not closed: gap=${Geo.distanceMeters(first, last)}",
        )
    }

    @Test
    fun `generated track length is 400m within tolerance`() {
        val track = TrackPresets.standardTrack(center)
        // 折线近似圆弧会略短于理论值；2 m 采样间隔下误差应远小于 1 m
        assertEquals(TrackPresets.STANDARD_TRACK_LENGTH_M, track.lengthMeters(), 1.0)
    }

    @Test
    fun `altitude is preserved on every point`() {
        val track = TrackPresets.standardTrack(center)
        assertTrue(track.points.all { it.alt == center.alt }, "all points must keep center altitude")
    }

    @Test
    fun `heading rotates the whole track around the center`() {
        val eastWest = TrackPresets.standardTrack(center, headingDegrees = 90.0)
        val northSouth = TrackPresets.standardTrack(center, headingDegrees = 0.0)
        // 两条跑道周长一致，只是朝向差 90°
        assertEquals(eastWest.lengthMeters(), northSouth.lengthMeters(), 0.5)

        // 东西向直道：最东/最西点离中心比最北/最南点更远（直道沿东西向延伸）
        val ew = eastWest.geoPoints()
        val maxLng = ew.maxOf { it.lng }
        val minLng = ew.minOf { it.lng }
        val maxLat = ew.maxOf { it.lat }
        val minLat = ew.minOf { it.lat }
        val lngSpanMeters = Geo.distanceMeters(
            GeoPoint(center.lat, minLng),
            GeoPoint(center.lat, maxLng),
        )
        val latSpanMeters = Geo.distanceMeters(
            GeoPoint(minLat, center.lng),
            GeoPoint(maxLat, center.lng),
        )
        // 总长 = 直道 + 2R = 84.39 + 73.6；总宽 = 2R = 73.6
        assertEquals(84.39 + 2 * TrackPresets.RUN_LINE_RADIUS_M, lngSpanMeters, 1.0)
        assertEquals(2 * TrackPresets.RUN_LINE_RADIUS_M, latSpanMeters, 1.0)
    }

    @Test
    fun `finer arc sampling yields a longer polyline closer to the true arc`() {
        val coarse = TrackPresets.standardTrack(center, arcStepMeters = 10.0)
        val fine = TrackPresets.standardTrack(center, arcStepMeters = 1.0)
        assertTrue(fine.points.size > coarse.points.size, "finer sampling must add points")
        // 弦长 < 弧长，采样越密越接近 400 m
        assertTrue(fine.lengthMeters() >= coarse.lengthMeters(), "finer polyline must not be shorter")
        assertEquals(TrackPresets.STANDARD_TRACK_LENGTH_M, fine.lengthMeters(), 0.2)
    }

    @Test
    fun `non positive sampling steps are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            TrackPresets.standardTrack(center, arcStepMeters = 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            TrackPresets.standardTrack(center, straightStepMeters = -1.0)
        }
    }

    @Test
    fun `generated track carries the given name and id`() {
        val track = TrackPresets.standardTrack(center, name = "操场", id = "fixed-id")
        assertEquals("操场", track.name)
        assertEquals("fixed-id", track.id)
    }
}
