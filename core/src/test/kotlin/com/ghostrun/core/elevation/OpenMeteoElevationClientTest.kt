package com.ghostrun.core.elevation

import com.ghostrun.core.geo.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 全部走可注入的请求实现（internal 那个重载），**不真联网**，CI 断网也能跑。
 */
class OpenMeteoElevationClientTest {

    private fun point(i: Int): GeoPoint = GeoPoint(lat = 36.0 + i * 0.001, lng = 117.0 + i * 0.001)

    private fun body(values: List<Double>): String =
        """{"elevation":[${values.joinToString(",")}]}"""

    private fun coordinateCount(url: String): Int =
        url.substringAfter("latitude=").substringBefore("&").split(",").size

    @Test
    fun `single batch keeps order and issues one request`() {
        val points = (0 until 10).map { point(it) }
        val urls = mutableListOf<String>()
        val result = OpenMeteoElevationClient.fetchElevations(points) { url ->
            urls += url
            body((0 until 10).map { it * 1.5 })
        }
        assertNotNull(result)
        assertEquals(1, urls.size)
        assertEquals((0 until 10).map { it * 1.5 }, result)
        assertTrue(urls[0].startsWith("https://api.open-meteo.com/v1/elevation?latitude="))
        assertEquals(10, coordinateCount(urls[0]))
    }

    @Test
    fun `more than 100 coordinates are split into batches and concatenated`() {
        val points = (0 until 250).map { point(it) }
        val urls = mutableListOf<String>()
        val result = OpenMeteoElevationClient.fetchElevations(points) { url ->
            urls += url
            body(List(coordinateCount(url)) { 1.0 })
        }
        assertNotNull(result)
        assertEquals(3, urls.size, "250 个坐标应拆成 100 + 100 + 50 三批")
        assertEquals(listOf(100, 100, 50), urls.map { coordinateCount(it) })
        assertEquals(250, result.size)
    }

    @Test
    fun `request url uses comma separated coordinates with us locale`() {
        val url = OpenMeteoElevationClient.buildRequestUrl(
            listOf(GeoPoint(36.667662, 117.027707), GeoPoint(36.667700, 117.027800)),
        )
        assertEquals(
            "https://api.open-meteo.com/v1/elevation" +
                "?latitude=36.667662,36.667700&longitude=117.027707,117.027800",
            url,
        )
    }

    @Test
    fun `parse reads elevation values`() {
        val parsed = OpenMeteoElevationClient.parseElevations(body(listOf(12.5, 13.0, 14.25)), 3)
        assertEquals(listOf(12.5, 13.0, 14.25), parsed)
    }

    @Test
    fun `parse rejects malformed bodies`() {
        assertNull(OpenMeteoElevationClient.parseElevations("{", 1), "非 JSON")
        assertNull(OpenMeteoElevationClient.parseElevations("""{"foo":[1.0]}""", 1), "缺 elevation")
        assertNull(OpenMeteoElevationClient.parseElevations(body(listOf(1.0)), 2), "长度对不上")
        assertNull(OpenMeteoElevationClient.parseElevations("""{"elevation":[1.0,null]}""", 2), "含 null")
        assertNull(OpenMeteoElevationClient.parseElevations("""{"elevation":["x"]}""", 1), "非数字")
        assertNull(OpenMeteoElevationClient.parseElevations(body(listOf(1.0)), 0), "期望 0 个")
    }

    @Test
    fun `fetch returns null when a request fails`() {
        val points = (0 until 5).map { point(it) }
        assertNull(OpenMeteoElevationClient.fetchElevations(points) { null })
    }

    @Test
    fun `fetch returns null when a later batch fails`() {
        val points = (0 until 150).map { point(it) }
        var calls = 0
        val result = OpenMeteoElevationClient.fetchElevations(points) { url ->
            calls++
            if (calls == 1) body(List(coordinateCount(url)) { 1.0 }) else null
        }
        assertNull(result, "任一批失败就整体失败，回退平海拔")
        assertEquals(2, calls)
    }

    @Test
    fun `fetch returns null instead of throwing`() {
        val points = (0 until 3).map { point(it) }
        assertNull(
            OpenMeteoElevationClient.fetchElevations(points) {
                throw java.io.IOException("simulated network failure")
            },
        )
    }

    @Test
    fun `fetch returns null for empty or non finite input`() {
        assertNull(OpenMeteoElevationClient.fetchElevations(emptyList()) { error("不应发请求") })
        assertNull(
            OpenMeteoElevationClient.fetchElevations(listOf(GeoPoint(Double.NaN, 117.0))) {
                error("不应发请求")
            },
        )
    }

    @Test
    fun `fetch result feeds the profile one to one`() {
        val points = (0 until 5).map { point(it) }
        val elevations = OpenMeteoElevationClient.fetchElevations(points) { url ->
            body(List(coordinateCount(url)) { it -> it * 10.0 })
        }
        val profile = ElevationProfile.of(assertNotNull(elevations))!!
        assertEquals(5, profile.sampleCount)
        assertEquals(0.0, profile.altitudeAt(0.0), 1e-9)
        assertEquals(40.0, profile.altitudeAt(1.0), 1e-9)
    }

    @Test
    fun `fetchProfile returns null without coordinates`() {
        assertNull(OpenMeteoElevationClient.fetchProfile(emptyList()))
    }
}
