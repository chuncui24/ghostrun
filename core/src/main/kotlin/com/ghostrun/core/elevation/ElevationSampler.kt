package com.ghostrun.core.elevation

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track

/**
 * 沿路线等距采样坐标，用来向海拔服务要一串海拔。
 *
 * 必须走 `Track.simulationPoints()`（闭环会把首点接到末尾），并用与
 * `TrackSimulator.rebuildGeometry()` 相同的 haversine 累加算累计里程：
 * 采样点、累计里程、模拟器注入的位置三者共用同一份点序列，
 * 剖面才和注入的坐标一一对应（AGENTS.md §3.4：闭环轨迹只认一个真源）。
 *
 * 采样位置 = `total * i / (n - 1)`，与 [ElevationProfile.altitudeAt] 的 fraction 同一把尺子。
 */
object ElevationSampler {

    /**
     * 默认采样点数。
     *
     * 与 [OpenMeteoElevationClient.MAX_COORDINATES_PER_REQUEST] 保持一致（Open-Meteo
     * 单次请求最多 100 个坐标），这样一条路线只需要一次请求。
     */
    const val DEFAULT_MAX_SAMPLES: Int = 100

    /**
     * 沿路线等距采样 [maxSamples] 个点。
     *
     * 第 i 个点对应 `fraction = i / (n - 1)`；首点 = 路线起点，末点 = 路线终点
     * （闭环时即回到起点）。路线不可用（点太少 / 长度为 0）时返回空列表或单点，
     * 交给上层回退平海拔，绝不编造坐标（AGENTS.md §3.3）。
     */
    fun sampleTrack(track: Track, maxSamples: Int = DEFAULT_MAX_SAMPLES): List<GeoPoint> {
        val points = track.simulationPoints()
        if (points.isEmpty()) return emptyList()
        if (points.size == 1) return listOf(points[0].toGeo())

        val cumulative = DoubleArray(points.size)
        cumulative[0] = 0.0
        for (i in 1 until points.size) {
            cumulative[i] = cumulative[i - 1] + Geo.distanceMeters(points[i - 1].toGeo(), points[i].toGeo())
        }
        val total = cumulative[points.size - 1]
        if (total <= 0.0) return listOf(points[0].toGeo())

        val count = maxSamples.coerceAtLeast(2)
        val out = ArrayList<GeoPoint>(count)
        var segment = 0
        for (i in 0 until count) {
            val distance = total * i.toDouble() / (count - 1).toDouble()
            // 与 TrackSimulator.locate() 等价：找 cumulative[segment] <= distance <= cumulative[segment + 1]
            while (segment < points.size - 2 && cumulative[segment + 1] < distance) {
                segment++
            }
            val segmentStart = cumulative[segment]
            val segmentLength = cumulative[segment + 1] - segmentStart
            val ratio = if (segmentLength <= 0.0) 1.0 else ((distance - segmentStart) / segmentLength).coerceIn(0.0, 1.0)
            out.add(Geo.interpolate(points[segment].toGeo(), points[segment + 1].toGeo(), ratio))
        }
        return out
    }
}
