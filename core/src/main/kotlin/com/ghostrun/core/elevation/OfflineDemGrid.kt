package com.ghostrun.core.elevation

import com.ghostrun.core.geo.GeoPoint
import kotlin.math.exp

/**
 * 离线粗粒度 DEM 地形网格兜底（纯 JVM，无网络依赖）。
 *
 * 当 Open-Meteo 在线请求失败或设备离线时，按高斯核加权插值中国及周边主要地形锚点，
 * 给出合理的区域海拔（如青藏 ~4200m、云贵 ~1600m、川渝 ~500m、华北/华东平原 ~30-60m），
 * 避免离线时退化成写死的 50m 平海拔。
 */
object OfflineDemGrid {

    private data class Anchor(val lat: Double, val lng: Double, val altMeters: Double, val radiusDeg: Double)

    private val ANCHORS = listOf(
        // 青藏高原
        Anchor(31.5, 88.0, 4600.0, 7.0),
        Anchor(29.65, 91.1, 3650.0, 4.0),   // 拉萨
        Anchor(36.6, 101.7, 2260.0, 3.0),   // 西宁
        // 云贵高原
        Anchor(25.04, 102.71, 1890.0, 3.5), // 昆明
        Anchor(26.65, 106.63, 1100.0, 3.0), // 贵阳
        // 四川盆地
        Anchor(30.67, 104.07, 500.0, 2.5),  // 成都
        Anchor(29.56, 106.55, 260.0, 2.0),  // 重庆
        // 黄土高原 / 西北
        Anchor(36.06, 103.83, 1520.0, 3.0), // 兰州
        Anchor(34.34, 108.94, 410.0, 2.5),  // 西安
        Anchor(38.48, 106.23, 1110.0, 3.0), // 银川
        Anchor(43.82, 87.62, 800.0, 4.0),   // 乌鲁木齐
        // 华北 / 东北平原
        Anchor(39.90, 116.40, 45.0, 3.0),   // 北京
        Anchor(36.67, 117.03, 42.0, 2.5),   // 济南
        Anchor(45.80, 126.53, 130.0, 4.0),  // 哈尔滨
        // 华东 / 华南沿海
        Anchor(31.23, 121.47, 5.0, 2.5),    // 上海
        Anchor(23.13, 113.26, 18.0, 2.5),   // 广州
        Anchor(22.54, 114.06, 15.0, 2.0),   // 深圳
    )

    private const val DEFAULT_PLAIN_METERS = 35.0

    fun elevationMeters(lat: Double, lng: Double): Double {
        if (!lat.isFinite() || !lng.isFinite()) return DEFAULT_PLAIN_METERS
        var weightSum = 0.0
        var altSum = 0.0
        for (a in ANCHORS) {
            val dLat = lat - a.lat
            val dLng = lng - a.lng
            val distSq = dLat * dLat + dLng * dLng
            val rSq = a.radiusDeg * a.radiusDeg
            val w = exp(-distSq / (2.0 * rSq))
            if (w > 1e-4) {
                weightSum += w
                altSum += w * a.altMeters
            }
        }
        if (weightSum <= 1e-6) return DEFAULT_PLAIN_METERS
        val blended = (altSum + 0.05 * DEFAULT_PLAIN_METERS) / (weightSum + 0.05)
        return blended.coerceIn(0.0, 6000.0)
    }

    fun profileFor(points: List<GeoPoint>): ElevationProfile? {
        if (points.isEmpty()) return null
        val alts = points.map { elevationMeters(it.lat, it.lng) }
        return ElevationProfile.of(alts)
    }
}
