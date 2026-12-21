package com.ghostrun.core.env

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.route.TrackPoint

/**
 * 路线几何处理（贴路 / 圆角 / 重采样）会重建 `TrackPoint` 列表，
 * 这里把原点位上的环境锚点按「最近的未占用新点」迁过去（默认 30 m 内），
 * 避免一次贴路/平滑就把整条路线的实采锚点全部抹掉。
 */
object EnvAnchorTransfer {

    const val DEFAULT_MAX_DISTANCE_METERS = 30.0

    fun transferAnchors(
        source: List<TrackPoint>,
        target: List<TrackPoint>,
        maxDistanceMeters: Double = DEFAULT_MAX_DISTANCE_METERS,
    ): List<TrackPoint> {
        val anchors = source.filter { it.env != null && !it.env.isEmpty() }
        if (anchors.isEmpty() || target.isEmpty()) return target

        val used = BooleanArray(target.size) { target[it].env != null && !target[it].env!!.isEmpty() }
        val carried = arrayOfNulls<EnvAnchor>(target.size)
        for (src in anchors) {
            var bestIdx = -1
            var bestDist = Double.MAX_VALUE
            for (i in target.indices) {
                if (used[i]) continue
                val d = Geo.distanceMeters(src.toGeo(), target[i].toGeo())
                if (d <= maxDistanceMeters && d < bestDist) {
                    bestDist = d
                    bestIdx = i
                }
            }
            if (bestIdx >= 0) {
                used[bestIdx] = true
                carried[bestIdx] = src.env
            }
        }
        if (used.none { it } && carried.none { it != null }) return target
        return target.mapIndexed { i, p ->
            val env = carried[i] ?: return@mapIndexed p
            p.copy(env = env)
        }
    }
}