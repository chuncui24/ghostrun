package com.ghostrun.core.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GnssSynthesisTest {

    @Test
    fun `zero satellites means no fix`() {
        assertTrue(GnssSynthesis.satellites(0, 0, 0.0, 0.0).isEmpty())
    }

    @Test
    fun `satellite count and cn0 follow input`() {
        val sats = GnssSynthesis.satellites(12, 3, 0.0, 0.0, seed = 1L)
        assertEquals(12, sats.size)
        for (sat in sats) {
            assertTrue(sat.cn0DbHz in 5f..48f, "cn0=${sat.cn0DbHz}")
            assertTrue(sat.elevationDeg in 8f..84f, "elevation=${sat.elevationDeg}")
            assertTrue(sat.azimuthDeg in 0f..360f, "azimuth=${sat.azimuthDeg}")
            assertTrue(sat.svid > 0)
            assertTrue(sat.carrierFrequencyHz > 1_000_000f)
        }
        // 大多数卫星参与定位，但不要求全部
        assertTrue(sats.count { it.usedInFix } >= 10)
    }

    @Test
    fun `poor signal lowers cn0`() {
        val good = GnssSynthesis.satellites(10, 3, 0.0, 0.0, seed = 2L)
        val bad = GnssSynthesis.satellites(10, 0, 0.0, 0.0, seed = 2L)
        val goodAvg = good.map { it.cn0DbHz }.average()
        val badAvg = bad.map { it.cn0DbHz }.average()
        assertTrue(goodAvg > badAvg + 10.0, "good=$goodAvg bad=$badAvg")
    }

    @Test
    fun `constellation mix contains gps and beidou`() {
        val sats = GnssSynthesis.satellites(12, 3, 0.0, 0.0, seed = 3L)
        assertTrue(sats.any { it.constellationType == GnssSynthesis.CONSTELLATION_GPS })
        assertTrue(sats.any { it.constellationType == GnssSynthesis.CONSTELLATION_BEIDOU })
        assertTrue(sats.map { it.constellationType }.toSet().size >= 2)
    }

    @Test
    fun `azimuth follows bearing so the sky rotates with the runner`() {
        val north = GnssSynthesis.satellites(10, 3, 0.0, 0.0, seed = 4L)
        val east = GnssSynthesis.satellites(10, 3, 90.0, 0.0, seed = 4L)
        for (i in north.indices) {
            val delta = CompassMath.angularDistanceDeg(
                north[i].azimuthDeg.toDouble(),
                east[i].azimuthDeg.toDouble(),
            )
            assertEquals(90.0, delta, 0.5, "satellite $i should shift with bearing")
        }
    }

    @Test
    fun `same input yields same sky`() {
        val a = GnssSynthesis.satellites(11, 2, 37.0, 5.0, seed = 9L)
        val b = GnssSynthesis.satellites(11, 2, 37.0, 5.0, seed = 9L)
        assertEquals(a, b)
    }
}
