package com.ghostrun.core.geo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoordTransformTest {

    private fun pt(lat: Double, lng: Double) = GeoPoint(lat, lng)

    /** 济南市中心，中国境内，偏移量明显。 */
    private val jinan = pt(36.667662, 117.027707)

    /** 境外点，不应被偏移。 */
    private val paris = pt(48.8566, 2.3522)

    @Test
    fun `out of china detection`() {
        assertTrue(CoordTransform.isOutOfChina(paris), "Paris should be out of China")
        assertTrue(!CoordTransform.isOutOfChina(jinan), "Jinan should be in China")
    }

    @Test
    fun `wgs84 to gcj02 shifts by a few hundred meters in china`() {
        val gcj = CoordTransform.wgs84ToGcj02(jinan)
        val shift = Geo.distanceMeters(jinan, gcj)
        // 国内偏移量通常在 100~800 米
        assertTrue(shift in 50.0..1200.0, "shift = $shift m")
    }

    @Test
    fun `gcj02 round trip returns to wgs84 within centimeters`() {
        val gcj = CoordTransform.wgs84ToGcj02(jinan)
        val back = CoordTransform.gcj02ToWgs84(gcj)
        val err = Geo.distanceMeters(jinan, back)
        assertTrue(err < 0.05, "round trip error = $err m")
    }

    @Test
    fun `bd09 round trip returns to wgs84 within centimeters`() {
        val bd = CoordTransform.wgs84ToBd09(jinan)
        val back = CoordTransform.bd09ToWgs84(bd)
        val err = Geo.distanceMeters(jinan, back)
        assertTrue(err < 0.05, "round trip error = $err m")
    }

    @Test
    fun `bd09 and gcj02 differ`() {
        val gcj = CoordTransform.wgs84ToGcj02(jinan)
        val bd = CoordTransform.wgs84ToBd09(jinan)
        val diff = Geo.distanceMeters(gcj, bd)
        assertTrue(diff in 500.0..900.0, "bd09-gcj02 diff = $diff m")
    }

    @Test
    fun `out of china coordinates are not shifted`() {
        assertEquals(paris.lat, CoordTransform.wgs84ToGcj02(paris).lat, 1e-9)
        assertEquals(paris.lng, CoordTransform.wgs84ToGcj02(paris).lng, 1e-9)
        assertEquals(paris.lat, CoordTransform.wgs84ToBd09(paris).lat, 1e-9)
    }

    @Test
    fun `altitude is preserved through transforms`() {
        val p = GeoPoint(jinan.lat, jinan.lng, 55.0)
        assertEquals(55.0, CoordTransform.wgs84ToGcj02(p).alt, 1e-9)
        assertEquals(55.0, CoordTransform.wgs84ToBd09(p).alt, 1e-9)
        assertEquals(55.0, CoordTransform.bd09ToWgs84(CoordTransform.wgs84ToBd09(p)).alt, 1e-9)
    }

    @Test
    fun `samePlace compares with tolerance`() {
        val a = pt(36.0, 117.0)
        val b = Geo.offset(a, 0.5, 90.0)   // 0.5 m away
        assertTrue(CoordTransform.samePlace(a, b, 1.0))
        assertTrue(!CoordTransform.samePlace(a, b, 0.1))
    }

    @Test
    fun `transform is deterministic`() {
        val a = CoordTransform.wgs84ToGcj02(jinan)
        val b = CoordTransform.wgs84ToGcj02(jinan)
        assertEquals(a.lat, b.lat, 1e-12)
        assertEquals(a.lng, b.lng, 1e-12)
    }
}
