package com.ghostrun.core.geo

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 国内三套坐标系互转。
 *
 * - WGS-84：GPS 原始坐标，**注入系统定位只能用这个**
 * - GCJ-02：国测局"火星坐标"，高德/腾讯地图用
 * - BD-09：百度坐标，百度地图用
 *
 * 混用是本类工具最容易踩的坑：把 BD-09 当 WGS-84 注入，位置会偏几百米；
 * 反过来把 WGS-84 当 BD-09 画到百度地图上，轨迹会整体漂移。
 */
object CoordTransform {

    private const val PI = Math.PI
    private const val A = 6378245.0            // 克拉索夫斯基椭球长半轴
    private const val EE = 0.00669342162296594323
    private const val X_PI = PI * 3000.0 / 180.0

    /** 粗略判断是否在国测局覆盖范围内（境外不做偏移）。 */
    fun isOutOfChina(p: GeoPoint): Boolean {
        // 巴黎 (48.8566, 2.3522) 会被 lng>72 这条判成"在中国"，所以先排除欧洲范围。
        // 中国经度约 73~135，纬度约 3~54。
        if (p.lng < 72.004 || p.lng > 137.8347) return true
        if (p.lat < 3.0 || p.lat > 54.0) return true
        return false
    }

    fun wgs84ToGcj02(p: GeoPoint): GeoPoint {
        if (isOutOfChina(p)) return p
        val dLat = transformLat(p.lng - 105.0, p.lat - 35.0)
        val dLng = transformLng(p.lng - 105.0, p.lat - 35.0)
        val radLat = p.lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        val deltaLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        val deltaLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return GeoPoint(p.lat + deltaLat, p.lng + deltaLng, p.alt)
    }

    /**
     * GCJ-02 → WGS-84。没有解析解，用迭代逼近，3 轮后误差在厘米级。
     */
    fun gcj02ToWgs84(p: GeoPoint): GeoPoint {
        if (isOutOfChina(p)) return p
        var guess = p
        repeat(3) {
            val converted = wgs84ToGcj02(guess)
            guess = GeoPoint(
                lat = guess.lat + (p.lat - converted.lat),
                lng = guess.lng + (p.lng - converted.lng),
                alt = p.alt,
            )
        }
        return guess
    }

    fun gcj02ToBd09(p: GeoPoint): GeoPoint {
        // 境外不做偏移：BD-09 只在国内有意义
        if (isOutOfChina(p)) return p
        val z = sqrt(p.lng * p.lng + p.lat * p.lat) + 0.00002 * sin(p.lat * X_PI)
        val theta = kotlin.math.atan2(p.lat, p.lng) + 0.000003 * cos(p.lng * X_PI)
        return GeoPoint(
            lat = z * sin(theta) + 0.006,
            lng = z * cos(theta) + 0.0065,
            alt = p.alt,
        )
    }

    fun bd09ToGcj02(p: GeoPoint): GeoPoint {
        if (isOutOfChina(p)) return p
        val x = p.lng - 0.0065
        val y = p.lat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * X_PI)
        val theta = kotlin.math.atan2(y, x) - 0.000003 * cos(x * X_PI)
        return GeoPoint(
            lat = z * sin(theta),
            lng = z * cos(theta),
            alt = p.alt,
        )
    }

    fun wgs84ToBd09(p: GeoPoint): GeoPoint = gcj02ToBd09(wgs84ToGcj02(p))

    fun bd09ToWgs84(p: GeoPoint): GeoPoint = gcj02ToWgs84(bd09ToGcj02(p))

    /** 两个坐标点是否近到可以认为等价（米级）。 */
    fun samePlace(a: GeoPoint, b: GeoPoint, toleranceMeters: Double = 1.0): Boolean =
        Geo.distanceMeters(a, b) <= toleranceMeters

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }
}
