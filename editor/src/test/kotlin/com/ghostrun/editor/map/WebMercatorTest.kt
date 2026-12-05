package com.ghostrun.editor.map

import com.ghostrun.core.geo.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WebMercatorTest {

    @Test
    fun `origin projects to zero`() {
        val (x, y) = WebMercator.project(0.0, 0.0)
        assertEquals(0.0, x, 1e-6)
        assertEquals(0.0, y, 1e-6)
    }

    @Test
    fun `project and unproject round trip`() {
        val lat = 36.667662
        val lng = 117.027707
        val (x, y) = WebMercator.project(lat, lng)
        val back = WebMercator.unproject(x, y)
        assertEquals(lat, back.lat, 1e-9)
        assertEquals(lng, back.lng, 1e-9)
    }

    @Test
    fun `equator longitude maps linearly`() {
        val (x0, y0) = WebMercator.project(0.0, 0.0)
        val (x180, _) = WebMercator.project(0.0, 180.0)
        assertEquals(0.0, x0, 1e-6)
        assertEquals(0.0, y0, 1e-6)
        // 180 度经度正好是 ORIGIN_SHIFT
        assertEquals(WebMercator.ORIGIN_SHIFT, x180, 1.0)
    }

    @Test
    fun `latitude is clamped at mercator limit`() {
        // 89.9 度会超出墨卡托有效范围，应被夹到 MAX_LATITUDE
        val (_, y) = WebMercator.project(89.9, 0.0)
        val (_, yMax) = WebMercator.project(WebMercator.MAX_LATITUDE, 0.0)
        assertEquals(yMax, y, 1e-6)
    }

    @Test
    fun `meters per pixel shrinks as zoom increases`() {
        val z10 = WebMercator.metersPerPixel(10.0)
        val z16 = WebMercator.metersPerPixel(16.0)
        assertTrue(z16 < z10, "higher zoom should be finer: z10=$z10 z16=$z16")
    }

    @Test
    fun `meters per pixel at zoom 0 covers the world in 256px`() {
        // 缩放 0 时，256 像素应覆盖 2*ORIGIN_SHIFT 米
        val mpp = WebMercator.metersPerPixel(0.0)
        val worldWidth = 2.0 * WebMercator.ORIGIN_SHIFT
        assertEquals(worldWidth, mpp * 256.0, 1.0)
    }

    @Test
    fun `pixels per meter is inverse of meters per pixel`() {
        val z = 15.0
        assertEquals(1.0, WebMercator.pixelsPerMeter(z) * WebMercator.metersPerPixel(z), 1e-9)
    }

    @Test
    fun `project is monotonic in longitude`() {
        val (xA, _) = WebMercator.project(0.0, 10.0)
        val (xB, _) = WebMercator.project(0.0, 20.0)
        assertTrue(xB > xA, "longitude should increase eastward")
    }

    @Test
    fun `unproject of projected equator is zero`() {
        val (x, y) = WebMercator.project(0.0, 0.0)
        val p = WebMercator.unproject(x, y)
        assertEquals(0.0, p.lat, 1e-9)
        assertEquals(0.0, p.lng, 1e-9)
    }
}
