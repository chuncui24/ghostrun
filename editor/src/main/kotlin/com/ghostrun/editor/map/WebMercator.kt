package com.ghostrun.editor.map

import com.ghostrun.core.geo.GeoPoint
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan

/**
 * Web 墨卡托投影（EPSG:3857），和在线瓦片地图同一套算法。
 *
 * 这样编辑器画出来的轨迹，能和地图瓦片严丝合缝地叠在一起；
 * 换成 WGS-84 直接线性映射会明显偏。
 */
object WebMercator {

    /** 地球半径（墨卡托用的球半径，与 Geo.EARTH_RADIUS_M 略有不同，这里必须用 6378137）。 */
    const val EARTH_RADIUS = 6378137.0
    const val ORIGIN_SHIFT = Math.PI * EARTH_RADIUS      // 20037508.34
    const val MAX_LATITUDE = 85.05112878

    /** 经纬度 → 墨卡托平面坐标（米）。 */
    fun project(lat: Double, lng: Double): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-MAX_LATITUDE, MAX_LATITUDE)
        val x = lng * ORIGIN_SHIFT / 180.0
        val y = ln(tan((90.0 + clampedLat) * Math.PI / 360.0)) * EARTH_RADIUS
        return x to y
    }

    /** 墨卡托平面坐标（米）→ 经纬度。 */
    fun unproject(x: Double, y: Double): GeoPoint {
        val lng = (x / ORIGIN_SHIFT) * 180.0
        val lat = Math.toDegrees(2.0 * Math.atan(Math.exp(y / EARTH_RADIUS)) - Math.PI / 2.0)
        return GeoPoint(lat, lng)
    }

    /**
     * 线性缩放：给定中心点和缩放级别（瓦片地图的 z），返回每米对应的像素数。
     *
     * @param zoom 瓦片缩放级别，256px 瓦片
     */
    fun metersPerPixel(zoom: Double): Double {
        // 256 * 2^zoom 像素覆盖 2 * ORIGIN_SHIFT 米
        return 2.0 * ORIGIN_SHIFT / (256.0 * Math.pow(2.0, zoom))
    }

    /** 缩放级别 → 每米像素数的倒数，用于把像素距离换算成米。 */
    fun pixelsPerMeter(zoom: Double): Double = 1.0 / metersPerPixel(zoom)
}
