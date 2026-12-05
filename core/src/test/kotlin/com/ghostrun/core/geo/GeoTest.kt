package com.ghostrun.core.geo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeoTest {

    private fun pt(lat: Double, lng: Double) = GeoPoint(lat, lng)

    @Test
    fun `distance of zero-length is zero`() {
        assertEquals(0.0, Geo.distanceMeters(pt(36.0, 117.0), pt(36.0, 117.0)), 1e-9)
    }

    @Test
    fun `distance is symmetric`() {
        val a = pt(36.667662, 117.027707)
        val b = pt(36.670000, 117.031000)
        assertEquals(Geo.distanceMeters(a, b), Geo.distanceMeters(b, a), 1e-9)
    }

    @Test
    fun `one degree latitude is about 111km`() {
        val a = pt(0.0, 0.0)
        val b = pt(1.0, 0.0)
        val d = Geo.distanceMeters(a, b)
        assertTrue(d in 110_000.0..112_000.0, "got $d")
    }

    @Test
    fun `bearing due north is 0`() {
        val bearing = Geo.bearingDegrees(pt(0.0, 0.0), pt(0.001, 0.0))
        assertEquals(0.0, bearing, 1.0)
    }

    @Test
    fun `bearing due east is 90`() {
        val bearing = Geo.bearingDegrees(pt(0.0, 0.0), pt(0.0, 0.001))
        assertEquals(90.0, bearing, 1.0)
    }

    @Test
    fun `offset then back returns to start`() {
        val start = pt(36.667662, 117.027707)
        val moved = Geo.offset(start, 500.0, 45.0)
        val back = Geo.offset(moved, 500.0, 45.0 + 180.0)
        assertTrue(Geo.distanceMeters(start, back) < 2.0, "drift = ${Geo.distanceMeters(start, back)}")
    }

    @Test
    fun `offset distance matches requested`() {
        val start = pt(36.0, 117.0)
        val moved = Geo.offset(start, 300.0, 123.0)
        assertEquals(300.0, Geo.distanceMeters(start, moved), 1.0)
    }

    @Test
    fun `normalize longitude wraps to minus 180 through 180`() {
        assertEquals(-170.0, Geo.normalizeLongitude(190.0), 1e-9)
        assertEquals(170.0, Geo.normalizeLongitude(-190.0), 1e-9)
        assertEquals(10.0, Geo.normalizeLongitude(10.0), 1e-9)
    }

    @Test
    fun `interpolate at endpoints returns endpoints`() {
        val a = pt(36.0, 117.0)
        val b = pt(36.1, 117.1)
        assertEquals(a.lat, Geo.interpolate(a, b, 0.0).lat, 1e-9)
        assertEquals(b.lat, Geo.interpolate(a, b, 1.0).lat, 1e-9)
    }

    @Test
    fun `interpolate midpoint is halfway`() {
        val a = pt(36.0, 117.0)
        val b = pt(36.1, 117.1)
        val mid = Geo.interpolate(a, b, 0.5)
        assertEquals(36.05, mid.lat, 1e-9)
        assertEquals(117.05, mid.lng, 1e-9)
    }

    @Test
    fun `interpolate handles antimeridian crossing`() {
        val a = pt(0.0, 179.0)
        val b = pt(0.0, -179.0)
        val mid = Geo.interpolate(a, b, 0.5)
        // 应该经过 180 而不是 0
        assertTrue(Math.abs(mid.lng) > 170.0, "got ${mid.lng}")
    }

    @Test
    fun `loop around returns closed polyline`() {
        val ring = Geo.loopAround(pt(36.667662, 117.027707), 200.0, 32)
        assertEquals(33, ring.size, "ring should be closed")
        assertEquals(ring.first().lat, ring.last().lat, 1e-9)
        assertEquals(ring.first().lng, ring.last().lng, 1e-9)
    }

    @Test
    fun `loop radius is respected`() {
        val center = pt(36.0, 117.0)
        val ring = Geo.loopAround(center, 150.0, 64)
        for (p in ring.dropLast(1)) {
            val d = Geo.distanceMeters(center, p)
            assertTrue(d in 148.0..152.0, "got $d")
        }
    }

    @Test
    fun `sampleAlong produces points at roughly the step interval`() {
        val a = pt(36.0, 117.0)
        val b = pt(36.0, 117.01)   // ~950 m
        val samples = Geo.sampleAlong(listOf(a, b), 100.0)
        assertTrue(samples.size >= 9, "got ${samples.size}")
        assertEquals(a.lat, samples.first().lat, 1e-9)
    }

    @Test
    fun `sampleAlong on short segment returns input unchanged`() {
        val a = pt(36.0, 117.0)
        // 段长 ~95m < 采样间隔 200m，应原样返回
        val samples = Geo.sampleAlong(listOf(a, pt(36.0, 117.001)), 200.0)
        assertEquals(2, samples.size)
        assertEquals(a.lat, samples[0].lat, 1e-9)
    }

    @Test
    fun `sampleAlong always includes endpoints`() {
        val a = pt(36.0, 117.0)
        val b = pt(36.005, 117.005)   // ~780 m
        val samples = Geo.sampleAlong(listOf(a, b), 100.0)
        assertEquals(a.lat, samples.first().lat, 1e-9)
        assertEquals(b.lat, samples.last().lat, 1e-9)
        assertEquals(b.lng, samples.last().lng, 1e-9)
    }

    @Test
    fun `sampleAlong spacing is roughly the step`() {
        val a = pt(36.0, 117.0)
        val b = pt(36.0, 117.01)   // ~950 m
        val samples = Geo.sampleAlong(listOf(a, b), 100.0)
        for (i in 0 until samples.size - 2) {
            val d = Geo.distanceMeters(samples[i], samples[i + 1])
            assertTrue(d in 95.0..105.0, "spacing at $i = $d")
        }
    }
}
