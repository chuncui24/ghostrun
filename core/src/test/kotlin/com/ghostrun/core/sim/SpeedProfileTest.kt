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
        val track = straightTrack(100.0, loop = true)
        val profile = SpeedProfile.forTrack(track, loopCount = 3)
        val endOfLoop0 = profile.factorAt(distanceInLoop = 99.0, travelledMeters = 99.0, loopIndex = 0)
        val endOfLastLoop = profile.factorAt(distanceInLoop = 99.0, travelledMeters = 299.0, loopIndex = 2)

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
}
