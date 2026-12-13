package com.ghostrun.core.sim

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DopGeometryTest {

    private fun sat(
        svid: Int,
        el: Float,
        az: Float,
        used: Boolean = true,
    ) = SyntheticSatellite(
        svid = svid,
        constellationType = GnssSynthesis.CONSTELLATION_GPS,
        cn0DbHz = 38f,
        elevationDeg = el,
        azimuthDeg = az,
        usedInFix = used,
        hasAlmanacData = true,
        hasEphemerisData = true,
        carrierFrequencyHz = 1575.42e6f,
    )

    @Test
    fun returnsNullWhenFewerThanFourUsedSatellites() {
        val three = listOf(sat(1, 45f, 0f), sat(2, 45f, 120f), sat(3, 45f, 240f))
        assertNull(DopGeometry.compute(three))

        val oneUnused = listOf(
            sat(1, 45f, 0f),
            sat(2, 45f, 120f),
            sat(3, 45f, 240f),
            sat(4, 60f, 60f, used = false),
        )
        assertNull(DopGeometry.compute(oneUnused))
    }

    @Test
    fun computesFinitePositiveDopForWellDistributedConstellation() {
        val good = listOf(
            sat(1, 30f, 0f),
            sat(2, 30f, 90f),
            sat(3, 30f, 180f),
            sat(4, 30f, 270f),
            sat(5, 75f, 45f),
        )
        val dop = DopGeometry.compute(good)
        assertNotNull(dop)
        assertTrue(dop!!.hdop.isFinite() && dop.hdop > 0.0)
        assertTrue(dop.vdop.isFinite() && dop.vdop > 0.0)
        assertTrue(dop.pdop >= dop.hdop)
    }

    @Test
    fun clusteredLowElevationDegradesOrReturnsNull() {
        val good = listOf(
            sat(1, 35f, 0f),
            sat(2, 35f, 90f),
            sat(3, 35f, 180f),
            sat(4, 35f, 270f),
            sat(5, 80f, 30f),
        )
        val clustered = listOf(
            sat(1, 10f, 10f),
            sat(2, 11f, 12f),
            sat(3, 12f, 14f),
            sat(4, 13f, 16f),
        )
        val goodDop = DopGeometry.compute(good)!!
        val badDop = DopGeometry.compute(clustered)
        if (badDop != null) {
            assertTrue(badDop.hdop > goodDop.hdop)
        }
    }
}
