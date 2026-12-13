package com.ghostrun.core.elevation

import com.ghostrun.core.geo.GeoPoint
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineDemGridTest {

    @Test
    fun differentiatesHighlandFromCoastalPlain() {
        val lhasa = OfflineDemGrid.elevationMeters(29.65, 91.1)
        val kunming = OfflineDemGrid.elevationMeters(25.04, 102.71)
        val shanghai = OfflineDemGrid.elevationMeters(31.23, 121.47)

        assertTrue("Lhasa should be > 3000m, got $lhasa", lhasa > 3000.0)
        assertTrue("Kunming should be > 1400m, got $kunming", kunming > 1400.0)
        assertTrue("Shanghai should be < 50m, got $shanghai", shanghai < 50.0)
    }

    @Test
    fun buildsProfileForPoints() {
        val profile = OfflineDemGrid.profileFor(
            listOf(GeoPoint(36.6676, 117.0277), GeoPoint(36.6686, 117.0287)),
        )
        assertNotNull(profile)
        assertTrue(profile!!.altitudeAt(0.5) > 0.0)
    }
}
