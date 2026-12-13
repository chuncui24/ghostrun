package com.ghostrun.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinateTextParserTest {

    @Test
    fun parsesPlainLatLngAndReversedLngLat() {
        val plain = CoordinateTextParser.parse("36.6676, 117.0277")
        assertNotNull(plain)
        assertEquals(36.6676, plain!!.point.lat, 1e-6)
        assertEquals(117.0277, plain.point.lng, 1e-6)

        val reversed = CoordinateTextParser.parse("117.0277,36.6676")
        assertNotNull(reversed)
        assertEquals(36.6676, reversed!!.point.lat, 1e-6)
        assertEquals(117.0277, reversed.point.lng, 1e-6)
        assertTrue(reversed.note.contains("lng,lat"))
    }

    @Test
    fun parsesGeoAndMapSchemeLinks() {
        val geo = CoordinateTextParser.parse("geo:36.6676,117.0277")
        assertNotNull(geo)
        assertEquals(36.6676, geo!!.point.lat, 1e-6)
        assertEquals(117.0277, geo.point.lng, 1e-6)

        val amapUri = CoordinateTextParser.parse("amapuri://navi?lat=36.6676&lon=117.0277")
        assertNotNull(amapUri)
        val expectedAmap = CoordTransform.gcj02ToWgs84(GeoPoint(36.6676, 117.0277))
        assertEquals(expectedAmap.lat, amapUri!!.point.lat, 1e-6)
        assertEquals(expectedAmap.lng, amapUri.point.lng, 1e-6)

        val amapMarker = CoordinateTextParser.parse("https://uri.amap.com/marker?position=117.0277,36.6676")
        assertNotNull(amapMarker)
        assertEquals(expectedAmap.lat, amapMarker!!.point.lat, 1e-6)
        assertEquals(expectedAmap.lng, amapMarker.point.lng, 1e-6)
        assertTrue(amapMarker.note.contains("lng,lat"))

        val baidu = CoordinateTextParser.parse("baidumap://map/marker?location=36.6676,117.0277")
        assertNotNull(baidu)
        val expectedBaidu = CoordTransform.bd09ToWgs84(GeoPoint(36.6676, 117.0277))
        assertEquals(expectedBaidu.lat, baidu!!.point.lat, 1e-6)
        assertEquals(expectedBaidu.lng, baidu.point.lng, 1e-6)

        val qq = CoordinateTextParser.parse("qqmap://map/marker?coord=36.6676,117.0277")
        assertNotNull(qq)
        assertEquals(expectedAmap.lat, qq!!.point.lat, 1e-6)
        assertEquals(expectedAmap.lng, qq.point.lng, 1e-6)
    }

    @Test
    fun rejectsEmptyAndOutOfRangeInputs() {
        assertNull(CoordinateTextParser.parse(""))
        assertNull(CoordinateTextParser.parse("   "))
        assertNull(CoordinateTextParser.parse("not a coordinate"))
        assertNull(CoordinateTextParser.parse("95.0,190.0"))
    }
}
