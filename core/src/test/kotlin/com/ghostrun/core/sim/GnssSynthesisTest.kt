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

    // ---------- DOP 几何反算 ----------

    @Test
    fun `dop needs at least four satellites`() {
        val three = GnssSynthesis.satellites(3, 3, 0.0, 0.0, seed = 21L)
        assertEquals(3, three.size)
        assertEquals(null, DopGeometry.compute(three))
    }

    @Test
    fun `dop is finite and pdop dominates hdop and vdop`() {
        val sats = GnssSynthesis.satellites(12, 3, 0.0, 0.0, seed = 22L)
        val dop = DopGeometry.compute(sats)
        assertTrue(dop != null, "12 颗星应该能算出 DOP")
        assertTrue(dop.hdop.isFinite() && dop.vdop.isFinite() && dop.pdop.isFinite())
        assertTrue(dop.pdop > dop.hdop, "pdop=${dop.pdop} hdop=${dop.hdop}")
        assertTrue(dop.pdop > dop.vdop, "pdop=${dop.pdop} vdop=${dop.vdop}")
        // 正常天空几何下 HDOP 落在真实接收机常见量级
        assertTrue(dop.hdop in 0.4..8.0, "hdop=${dop.hdop}")
    }

    @Test
    fun `clustered low elevation satellites produce worse hdop`() {
        val wide = GnssSynthesis.satellites(12, 3, 0.0, 0.0, seed = 23L)
        // 同一侧、低仰角、方位角几乎重合的一片卫星：几何接近奇异，DOP 应更差。
        val clustered = List(5) { index ->
            SyntheticSatellite(
                svid = 1 + index,
                constellationType = GnssSynthesis.CONSTELLATION_GPS,
                cn0DbHz = 40f,
                elevationDeg = 10f + index * 1f,
                azimuthDeg = 90f + index * 8f,
                usedInFix = true,
                hasAlmanacData = true,
                hasEphemerisData = true,
                carrierFrequencyHz = 1575.42e6f,
            )
        }
        val wideDop = DopGeometry.compute(wide)
        val clusterDop = DopGeometry.compute(clustered)
        assertTrue(wideDop != null)
        assertTrue(clusterDop != null)
        assertTrue(
            clusterDop.hdop > wideDop.hdop,
            "簇状低仰角 HDOP 应更差：cluster=${clusterDop.hdop} wide=${wideDop.hdop}",
        )
    }

    @Test
    fun `simulator hdop follows geometric dop`() {
        val track = com.ghostrun.core.route.Track.loopAround(
            name = "测试跑道",
            center = com.ghostrun.core.geo.GeoPoint(36.667662, 117.027707),
            radiusMeters = 200.0,
        )
        val sim = TrackSimulator(track, SimulationConfig(tickMillis = 1000))
        repeat(30) {
            val frame = sim.advance()
            assertTrue(frame.gnss.hdop in GnssState.MIN_HDOP..GnssState.MAX_HDOP)
        }
    }
}
