package com.ghostrun.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track

/**
 * #161：路线编辑页的环境锚点查看 / 重采 / 清理辅助。
 */
object EnvAnchorOps {

    const val PRIVACY_HINT =
        "约每 100 m 或 30 s 采集一次周边 Wi-Fi BSSID 与基站标识（含位置），仅保存在本机路线中；导出/分享时可选择剥离环境快照。"

    const val PLAYBACK_SUBTITLE =
        "目标 App 扫描周边 Wi-Fi / 基站时看到的内容：清空致盲不返回任何结果，" +
            "快照回放按路线上实采的环境锚点沿途插值回放（无锚点路线自动回退清空致盲）"

    data class RecaptureResult(val track: Track?, val message: String)

    /** 路线几何上离 [lat]/[lng] 最近的航点下标。 */
    fun nearestPointIndex(track: Track, lat: Double, lng: Double): Int? {
        if (track.points.isEmpty()) return null
        val target = GeoPoint(lat, lng)
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        track.points.forEachIndexed { index, p ->
            val d = Geo.distanceMeters(p.toGeo(), target)
            if (d < bestDist) {
                bestDist = d
                bestIdx = index
            }
        }
        return bestIdx
    }

    /**
     * 用设备最近一次定位找到路线上最近的航点，并采集当前 Wi-Fi / 基站环境重采该点锚点。
     * 没有定位权限 / 定位不可用 / 环境采集为空时返回可展示的失败原因。
     */
    fun recaptureNearest(context: Context, track: Track): RecaptureResult {
        if (track.points.isEmpty()) return RecaptureResult(null, "路线为空，无法重采环境锚点")
        val app = context.applicationContext
        val hasPermission = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) return RecaptureResult(null, "需要定位权限才能重采环境锚点")
        val location = latestLocation(app)
            ?: return RecaptureResult(null, "无法获取当前位置，请到定位可用处重试")
        val idx = nearestPointIndex(track, location.latitude, location.longitude)
            ?: return RecaptureResult(null, "路线为空，无法重采环境锚点")
        val anchor = EnvSnapshotStore.captureCurrentEnvironment(app)
            ?: return RecaptureResult(null, "采集失败：请确认系统定位已开启后重试")
        val nearest = track.points[idx].toGeo()
        val distance = Geo.distanceMeters(nearest, GeoPoint(location.latitude, location.longitude))
        val updated = track.copy(
            points = track.points.mapIndexed { i, p -> if (i == idx) p.copy(env = anchor) else p },
        )
        return RecaptureResult(
            updated,
            "已重采并写入最近航点（距当前位置 %.0f m）：Wi-Fi %d 个、基站 %d 个"
                .format(distance, anchor.wifis.size, anchor.cells.size),
        )
    }

    /** 路线锚点概览文案：用于路线编辑页查看。 */
    fun summary(track: Track): String {
        val anchors = track.points.mapIndexedNotNull { i, p ->
            p.env?.takeIf { !it.isEmpty() }?.let { i to it }
        }
        if (anchors.isEmpty()) {
            return "暂无实采环境锚点。回放模式将回退为「清空致盲」；实地录制一次该路线即可自动采集。"
        }
        val wiFiTotal = anchors.sumOf { it.second.wifis.size }
        val cellTotal = anchors.sumOf { it.second.cells.size }
        val indices = anchors.joinToString("、") { (i, _) -> "#${i + 1}" }
        return "已采集 ${anchors.size} 个环境锚点（航点 $indices），共 Wi-Fi $wiFiTotal 条、基站 $cellTotal 条。\n" +
            "回放模式会按当前路线位置在锚点之间插值 Wi-Fi / 基站信号。"
    }

    @SuppressLint("MissingPermission") // 调用前已在 recaptureNearest 检查 ACCESS_FINE_LOCATION
    private fun latestLocation(context: Context): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        return best
    }
}