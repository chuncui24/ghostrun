package com.ghostrun.editor.model

import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.editor.map.WebMercator

/**
 * 画布上的一个视口：中心点 + 缩放级别。
 *
 * 缩放用瓦片地图的 z 级别（0~22），这样和在线地图一一对应。
 */
data class Viewport(
    val centerLat: Double = 36.667662,
    val centerLng: Double = 117.027707,
    val zoom: Double = 16.0,
) {
    init {
        require(zoom in 0.0..22.0) { "zoom must be 0..22" }
        require(centerLat in -85.0..85.0) { "centerLat out of range" }
    }

    fun center(): GeoPoint = GeoPoint(centerLat, centerLng)

    /** 把经纬度投影到屏幕像素（相对视口中心）。 */
    fun toScreen(lat: Double, lng: Double, widthPx: Double, heightPx: Double): Pair<Double, Double> {
        val (cx, cy) = WebMercator.project(centerLat, centerLng)
        val (px, py) = WebMercator.project(lat, lng)
        val ppm = WebMercator.pixelsPerMeter(zoom)
        val dx = (px - cx) * ppm
        val dy = -(py - cy) * ppm      // 屏幕 y 轴向下
        return (widthPx / 2.0 + dx) to (heightPx / 2.0 + dy)
    }

    /** 把屏幕像素反投影成经纬度。 */
    fun fromScreen(x: Double, y: Double, widthPx: Double, heightPx: Double): GeoPoint {
        val (cx, cy) = WebMercator.project(centerLat, centerLng)
        val ppm = WebMercator.pixelsPerMeter(zoom)
        val mx = (x - widthPx / 2.0) / ppm
        val my = -(y - heightPx / 2.0) / ppm
        return WebMercator.unproject(cx + mx, cy + my)
    }

    /** 按像素平移视口。 */
    fun panByPixels(dxPx: Double, dyPx: Double): Viewport {
        val (cx, cy) = WebMercator.project(centerLat, centerLng)
        val ppm = WebMercator.pixelsPerMeter(zoom)
        val ncx = cx + dxPx / ppm
        val ncy = cy - dyPx / ppm      // 屏幕向下 = 墨卡托 y 减小
        val c = WebMercator.unproject(ncx, ncy)
        return copy(centerLat = c.lat, centerLng = c.lng)
    }

    /** 以某个像素点为锚缩放（滚轮缩放要跟着鼠标走）。 */
    fun zoomAt(factor: Double, anchorX: Double, anchorY: Double, widthPx: Double, heightPx: Double): Viewport {
        val targetZoom = (zoom + factor).coerceIn(0.0, 22.0)
        if (targetZoom == zoom) return this
        // 先记录锚点对应的地理位置，缩放后再把它拉回锚点
        val anchorGeo = fromScreen(anchorX, anchorY, widthPx, heightPx)
        val zoomed = copy(zoom = targetZoom)
        val (ax, ay) = zoomed.toScreen(anchorGeo.lat, anchorGeo.lng, widthPx, heightPx)
        return zoomed.panByPixels(anchorX - ax, anchorY - ay)
    }

    /** 让整个轨迹刚好装进视口。 */
    fun fitTo(track: Track, widthPx: Double, heightPx: Double, paddingPx: Double = 48.0): Viewport {
        if (track.points.isEmpty()) return this
        val lats = track.points.map { it.lat }
        val lngs = track.points.map { it.lng }
        val minLat = lats.min()
        val maxLat = lats.max()
        val minLng = lngs.min()
        val maxLng = lngs.max()

        val center = GeoPoint((minLat + maxLat) / 2.0, (minLng + maxLng) / 2.0)
        // 先用一个足够小的缩放估算，再二分找能装下的最大缩放
        var lo = 1.0
        var hi = 22.0
        repeat(24) {
            val mid = (lo + hi) / 2.0
            val vp = Viewport(center.lat, center.lng, mid)
            val a = vp.toScreen(maxLat, minLng, widthPx, heightPx)
            val b = vp.toScreen(minLat, maxLng, widthPx, heightPx)
            val w = Math.abs(b.first - a.first) + paddingPx * 2
            val h = Math.abs(b.second - a.second) + paddingPx * 2
            if (w <= widthPx && h <= heightPx) lo = mid else hi = mid
        }
        return Viewport(center.lat, center.lng, lo)
    }
}

/**
 * 编辑器的画布状态：当前路线 + 视口 + 交互模式。
 */
data class EditorState(
    val track: Track = Track(
        id = Track.defaultId(),
        name = "未命名路线",
        points = emptyList(),
        loop = true,
        createdAt = System.currentTimeMillis(),
    ),
    val viewport: Viewport = Viewport(),
    val mode: EditMode = EditMode.DRAW,
    val selectedPointIndex: Int = -1,
    val dirty: Boolean = false,
    val filePath: String? = null,
    val statusMessage: String = "就绪",
) {
    /** 轨迹是否可以用于模拟（至少两个有效点）。 */
    fun isTrackUsable(): Boolean = track.isUsable()

    /** 轨迹长度，米。 */
    fun trackLengthMeters(): Double = track.lengthMeters()

    /** 当前选中点的坐标，未选中返回 null。 */
    fun selectedPoint(): TrackPoint? =
        track.points.getOrNull(selectedPointIndex)
}

/** 画布交互模式。 */
enum class EditMode {
    /** 点击添加点。 */
    DRAW,

    /** 拖动已有顶点。 */
    MOVE,

    /** 平移视口。 */
    PAN,

    /** 删除点击到的顶点。 */
    ERASE,
}
