package com.ghostrun.app.ui

import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track

/**
 * 「示例」按钮用的路线中心：已有路线取点集质心，空路线退到一个固定的默认中心。
 *
 * 之前这份实现在 5 个文件里各写了一遍（RouteFlowScreens / MiuixRouteScreens /
 * RouteDrawScreen / RouteInfoBar / RouteCanvas），改一处必漏四处。
 *
 * 注意：这个默认值只用于「在地图上生成一条示例跑道」，**不参与任何位置注入**，
 * 注入路径上的「绝不注入默认坐标」约束（AGENTS §3.3）不受影响。
 */
internal const val DEFAULT_EDITOR_CENTER_LAT = 39.9087
internal const val DEFAULT_EDITOR_CENTER_LNG = 116.3975

internal fun currentEditorCenter(track: Track): GeoPoint {
    if (track.points.isEmpty()) {
        return GeoPoint(DEFAULT_EDITOR_CENTER_LAT, DEFAULT_EDITOR_CENTER_LNG)
    }
    var lat = 0.0
    var lng = 0.0
    for (point in track.points) {
        lat += point.lat
        lng += point.lng
    }
    return GeoPoint(lat / track.points.size, lng / track.points.size)
}
