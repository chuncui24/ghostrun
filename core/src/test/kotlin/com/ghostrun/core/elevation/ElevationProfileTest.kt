package com.ghostrun.core.elevation

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ElevationProfileTest {

    private fun loopTrack(radius: Double = 200.0, id: String = "t1"): Track =
        Track.loopAround(
            name = "测试跑道",
            center = GeoPoint(36.667662, 117.027707),
            radiusMeters = radius,
            id = id,
        )

    private fun openTrack(): Track = Track(
        id = "open",
        name = "开放路线",
        points = listOf(
            TrackPoint(36.000000, 117.000000),
            TrackPoint(36.001000, 117.001000),
            TrackPoint(36.002000, 117.002000),
        ),
        loop = false,
    )

    // ---------- ElevationProfile ----------

    @Test
    fun `of rejects empty and non finite samples`() {
        assertNull(ElevationProfile.of(emptyList()))
        assertNull(ElevationProfile.of(listOf(1.0, Double.NaN)))
        assertNull(ElevationProfile.of(listOf(1.0, Double.POSITIVE_INFINITY)))
    }

    @Test
    fun `of keeps sample count and hits samples exactly`() {
        val profile = ElevationProfile.of(listOf(100.0, 200.0, 300.0))!!
        assertEquals(3, profile.sampleCount)
        assertEquals(100.0, profile.altitudeAt(0.0), 1e-9)
        assertEquals(200.0, profile.altitudeAt(0.5), 1e-9)
        assertEquals(300.0, profile.altitudeAt(1.0), 1e-9)
    }

    @Test
    fun `altitudeAt interpolates linearly between samples`() {
        val profile = ElevationProfile.of(listOf(100.0, 200.0, 400.0))!!
        assertEquals(150.0, profile.altitudeAt(0.25), 1e-9)
        assertEquals(300.0, profile.altitudeAt(0.75), 1e-9)
    }

    @Test
    fun `altitudeAt clamps out of range and NaN`() {
        val profile = ElevationProfile.of(listOf(100.0, 200.0))!!
        assertEquals(100.0, profile.altitudeAt(-3.0), 1e-9)
        assertEquals(200.0, profile.altitudeAt(7.0), 1e-9)
        assertEquals(100.0, profile.altitudeAt(Double.NaN), 1e-9)
    }

    @Test
    fun `flat profile returns the same altitude everywhere`() {
        val profile = ElevationProfile.flat(50.0)
        assertEquals(1, profile.sampleCount)
        assertEquals(50.0, profile.altitudeAt(0.0), 1e-9)
        assertEquals(50.0, profile.altitudeAt(0.37), 1e-9)
        assertEquals(50.0, profile.altitudeAt(1.0), 1e-9)
    }

    // ---------- ElevationSampler ----------

    @Test
    fun `default sample count matches the api batch limit`() {
        assertEquals(
            OpenMeteoElevationClient.MAX_COORDINATES_PER_REQUEST,
            ElevationSampler.DEFAULT_MAX_SAMPLES,
            "默认采样点数必须等于 Open-Meteo 单次请求上限，否则会多发一次请求",
        )
    }

    @Test
    fun `sampler respects the sample limit and keeps the ends`() {
        val track = loopTrack()
        val samples = ElevationSampler.sampleTrack(track, 11)
        assertEquals(11, samples.size)
        val pts = track.simulationPoints()
        assertTrue(Geo.distanceMeters(samples.first(), pts.first().toGeo()) < 0.01, "首样本 = 起点")
        assertTrue(Geo.distanceMeters(samples.last(), pts.last().toGeo()) < 0.01, "末样本 = simulationPoints 终点")
    }

    @Test
    fun `sampler aligns with the track distance used by the simulator`() {
        val track = loopTrack()
        val total = track.lengthMeters()
        val samples = ElevationSampler.sampleTrack(track, 21)
        for (i in 0 until samples.size - 1) {
            val expected = track.pointAtDistance(total * i.toDouble() / (samples.size - 1).toDouble())!!
            assertTrue(
                Geo.distanceMeters(samples[i], expected) < 0.05,
                "第 $i 个样本应落在累计里程 ${total * i / (samples.size - 1)} m 处",
            )
        }
    }

    @Test
    fun `sampler spaces samples evenly along a closed loop`() {
        val track = loopTrack()
        val total = track.lengthMeters()
        val samples = ElevationSampler.sampleTrack(track, 11)
        val step = total / (samples.size - 1)
        for (i in 0 until samples.size - 1) {
            val gap = Geo.distanceMeters(samples[i], samples[i + 1])
            assertTrue(gap > step * 0.9 && gap < step * 1.1, "相邻样本间距应约等于 $step，实际 $gap")
        }
    }

    @Test
    fun `sampler works on open tracks too`() {
        val track = openTrack()
        val samples = ElevationSampler.sampleTrack(track, 5)
        assertEquals(5, samples.size)
        assertTrue(Geo.distanceMeters(samples.first(), track.points.first().toGeo()) < 0.01)
        assertTrue(Geo.distanceMeters(samples.last(), track.points.last().toGeo()) < 0.01)
    }

    @Test
    fun `sampler never invents coordinates for unusable tracks`() {
        assertTrue(ElevationSampler.sampleTrack(Track("empty", "空", emptyList())).isEmpty())
        val single = Track("one", "单点", listOf(TrackPoint(36.0, 117.0)))
        assertEquals(1, ElevationSampler.sampleTrack(single).size)
        assertTrue(Geo.distanceMeters(ElevationSampler.sampleTrack(single).first(), GeoPoint(36.0, 117.0)) < 0.01)
    }

    @Test
    fun `sampler clamps a silly sample count to at least two`() {
        val samples = ElevationSampler.sampleTrack(loopTrack(), 1)
        assertEquals(2, samples.size)
    }
}
