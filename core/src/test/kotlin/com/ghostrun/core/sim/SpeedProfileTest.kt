package com.ghostrun.core.sim

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedProfileTest {

    private fun straightTrack(lengthMeters: Double, stepMeters: Double = 2.0, loop: Boolean = false): Track {
        val pts = ArrayList<TrackPoint>()
        var d = 0.0
        val start = GeoPoint(36.6676, 117.0277)
        while (d <= lengthMeters) {
            val p = Geo.offset(start, d, 90.0)
            pts.add(TrackPoint(p.lat, p.lng))
            d += stepMeters
        }
        return Track(id = "t1", name = "straight", points = pts, loop = loop)
    }

    private fun sharpTurnTrack(): Track {
        val pts = ArrayList<TrackPoint>()
        val start = GeoPoint(36.6676, 117.0277)
        // 60m east, then sharp 90-degree turn north for 60m (sampled every 2m)
        for (i in 0..30) {
            val p = Geo.offset(start, i * 2.0, 90.0)
            pts.add(TrackPoint(p.lat, p.lng))
        }
        val corner = Geo.offset(start, 60.0, 90.0)
        for (i in 1..30) {
            val p = Geo.offset(corner, i * 2.0, 0.0)
            pts.add(TrackPoint(p.lat, p.lng))
        }
        return Track(id = "t2", name = "turn", points = pts, loop = false)
    }

    private fun closedSquareTrack(sideMeters: Double = 100.0, stepMeters: Double = 2.0): Track {
        val c0 = GeoPoint(36.6676, 117.0277)
        val c1 = Geo.offset(c0, sideMeters, 90.0)
        val c2 = Geo.offset(c1, sideMeters, 0.0)
        val c3 = Geo.offset(c0, sideMeters, 0.0)
        val corners = listOf(c0, c1, c2, c3, c0)
        val pts = ArrayList<TrackPoint>()
        for (i in 0 until 4) {
            val from = corners[i]
            val to = corners[i + 1]
            val segLen = Geo.distanceMeters(from, to)
            val bearing = Geo.bearingDegrees(from, to)
            var d = 0.0
            while (d < segLen - 1e-6) {
                val p = Geo.offset(from, d, bearing)
                pts.add(TrackPoint(p.lat, p.lng))
                d += stepMeters
            }
        }
        return Track(id = "t3", name = "square", points = pts, loop = true)
    }

    @Test
    fun startAndEndRampsScaleWithinBounds() {
        val track = straightTrack(100.0, loop = false)
        val profile = SpeedProfile.forTrack(track, loopCount = 1)
        val startFactor = profile.factorAt(distanceInLoop = 1.0, travelledMeters = 1.0, loopIndex = 0)
        val midFactor = profile.factorAt(distanceInLoop = 50.0, travelledMeters = 50.0, loopIndex = 0)
        val endFactor = profile.factorAt(distanceInLoop = 99.0, travelledMeters = 99.0, loopIndex = 0)

        assertTrue(startFactor in SpeedProfile.MIN_FACTOR..1.0)
        assertTrue(startFactor < midFactor)
        assertTrue(midFactor > 0.95)
        assertTrue(endFactor in SpeedProfile.MIN_FACTOR..1.0)
        assertTrue(endFactor < midFactor)
    }

    @Test
    fun closedMultiLoopDoesNotSlowDownAtEndOfNonFinalLoop() {
        val track = closedSquareTrack(sideMeters = 100.0, stepMeters = 2.0)
        val lapLen = track.lengthMeters()
        val profile = SpeedProfile.forTrack(track, loopCount = 3)
        val endOfLoop0 = profile.factorAt(distanceInLoop = lapLen - 1.0, travelledMeters = lapLen - 1.0, loopIndex = 0)
        val endOfLastLoop = profile.factorAt(distanceInLoop = lapLen - 1.0, travelledMeters = lapLen * 3 - 1.0, loopIndex = 2)

        assertTrue(endOfLoop0 > 0.95)
        assertTrue(endOfLastLoop < endOfLoop0)
    }

    @Test
    fun sharpTurnSlowsDownRelativeToStraightSection() {
        val track = sharpTurnTrack()
        val profile = SpeedProfile.forTrack(track, loopCount = 1)
        val straightMid = profile.factorAt(distanceInLoop = 30.0, travelledMeters = 30.0, loopIndex = 0)
        val corner = profile.factorAt(distanceInLoop = 60.0, travelledMeters = 60.0, loopIndex = 0)

        assertTrue(corner in SpeedProfile.MIN_FACTOR..1.0)
        assertTrue(corner < straightMid)
    }

    @Test
    fun compensatedProfileRaisesStraightAboveOneAndApproachesUnitAverage() {
        val track = closedSquareTrack(sideMeters = 100.0, stepMeters = 2.0)
        val lapLen = track.lengthMeters()
        val raw = SpeedProfile.forTrack(track, loopCount = 10, compensateAverage = false)
        val comp = SpeedProfile.forTrack(track, loopCount = 10, compensateAverage = true)

        val straightRaw = raw.factorAt(distanceInLoop = 50.0, travelledMeters = 450.0, loopIndex = 1)
        val straightComp = comp.factorAt(distanceInLoop = 50.0, travelledMeters = 450.0, loopIndex = 1)
        val cornerComp = comp.factorAt(distanceInLoop = 100.0, travelledMeters = 500.0, loopIndex = 1)

        assertTrue(straightRaw <= 1.0)
        assertTrue(straightComp > 1.0 && straightComp <= SpeedProfile.MAX_COMPENSATED_FACTOR)
        assertTrue(cornerComp < straightComp)

        // 第二圈（不含起步/终点坡道）采样均值应接近 1.0
        val samples = 200
        var sum = 0.0
        for (i in 0 until samples) {
            val d = lapLen * (i + 0.5) / samples
            sum += comp.factorAt(distanceInLoop = d, travelledMeters = lapLen + d, loopIndex = 1)
        }
        val avg = sum / samples
        assertTrue("expected compensated lap average near 1.0, got $avg", avg in 0.96..1.04)
    }
}
