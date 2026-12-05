package com.ghostrun.core.geo

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * WGS-84 坐标点（注入系统定位必须用这套坐标）。
 *
 * 百度/高德返回的是 BD-09 / GCJ-02，展示和存盘可以用它们，
 * 但最后交给 LocationManager 的一定要是 WGS-84。
 */
data class GeoPoint(
    val lat: Double,
    val lng: Double,
    val alt: Double = 0.0,
)

/** 球形地球的几何计算。所有角度均为度，距离为米。 */
object Geo {

    const val EARTH_RADIUS_M: Double = 6_371_008.8

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1) * cos(lat2) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** 从 a 指向 b 的航向，0=正北，90=正东，范围 [0,360)。 */
    fun bearingDegrees(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        return normalizeBearing(Math.toDegrees(atan2(y, x)))
    }

    /** 从 from 出发，按指定航向走 meters 米后的点。 */
    fun offset(from: GeoPoint, meters: Double, bearingDegrees: Double): GeoPoint {
        if (meters == 0.0) return from
        val brng = Math.toRadians(bearingDegrees)
        val lat1 = Math.toRadians(from.lat)
        val lng1 = Math.toRadians(from.lng)
        val angular = meters / EARTH_RADIUS_M
        val lat2 = asin(
            sin(lat1) * cos(angular) + cos(lat1) * sin(angular) * cos(brng)
        )
        val lng2 = lng1 + atan2(
            sin(brng) * sin(angular) * cos(lat1),
            cos(angular) - sin(lat1) * sin(lat2)
        )
        return GeoPoint(
            lat = Math.toDegrees(lat2),
            lng = normalizeLongitude(Math.toDegrees(lng2)),
            alt = from.alt,
        )
    }

    fun interpolate(a: GeoPoint, b: GeoPoint, ratio: Double): GeoPoint {
        val t = ratio.coerceIn(0.0, 1.0)
        return GeoPoint(
            lat = a.lat + (b.lat - a.lat) * t,
            lng = a.lng + wrapLongitudeDelta(b.lng - a.lng) * t,
            alt = a.alt + (b.alt - a.alt) * t,
        )
    }

    fun normalizeBearing(deg: Double): Double {
        val r = deg % 360.0
        return if (r < 0) r + 360.0 else r
    }

    fun normalizeLongitude(lng: Double): Double {
        var r = lng
        while (r > 180.0) r -= 360.0
        while (r < -180.0) r += 360.0
        return r
    }

    private fun wrapLongitudeDelta(d: Double): Double {
        var r = d
        while (r > 180.0) r -= 360.0
        while (r < -180.0) r += 360.0
        return r
    }

    /** 采样：把折线按固定间隔切开，用于画轨迹和统计。 */
    fun sampleAlong(points: List<GeoPoint>, stepMeters: Double): List<GeoPoint> {
        if (points.size < 2 || stepMeters <= 0.0) return points
        // 整条线比一个采样间隔还短，没有中间点可插，直接返回原样
        val total = (0 until points.size - 1)
            .sumOf { distanceMeters(points[it], points[it + 1]) }
        if (total < stepMeters) return points

        val out = ArrayList<GeoPoint>()
        out.add(points.first())
        // 已走过但还没到下一个采样点的距离
        var sinceLastSample = 0.0
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val seg = distanceMeters(a, b)
            if (seg <= 0.0) continue
            var consumed = 0.0
            while (sinceLastSample + (seg - consumed) >= stepMeters) {
                val need = stepMeters - sinceLastSample
                consumed += need
                out.add(interpolate(a, b, consumed / seg))
                sinceLastSample = 0.0
            }
            sinceLastSample += (seg - consumed)
        }
        // 终点必须出现
        val last = points.last()
        if (distanceMeters(out.last(), last) > 1e-6) out.add(last)
        return out
    }

    /** 以 center 为圆心生成一个闭环（近似椭圆的跑道）。 */
    fun loopAround(
        center: GeoPoint,
        radiusMeters: Double,
        vertices: Int = 64,
        alt: Double = center.alt,
    ): List<GeoPoint> {
        val n = max(8, vertices)
        val ring = (0 until n).map { i ->
            offset(center, radiusMeters, 360.0 * i / n).copy(alt = alt)
        }
        return ring + ring.first()
    }

    fun ceilingDiv(a: Double, b: Double): Double = if (b <= 0.0) 0.0 else ceil(a / b)
}
