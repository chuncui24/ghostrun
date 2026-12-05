package com.ghostrun.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.TrackPoint

/** 真机发现 1 像素=1 米会导致屏幕几下点击就画出几百米路线；改为 1 像素=0.5 米。 */
private const val METERS_PER_PIXEL = 0.5

/**
 * 路线画布。
 *
 * 用法：外面给一组 **WGS-84** 点，这里等距圆柱投影成米制平面再画。
 *
 * 坐标约定（HANDOFF 第 1 节硬约束）：
 * - 传进来的是 WGS-84（[TrackPoint] 存的就是 WGS-84）
 * - 投影中心 = 路线质心（没有路线就用天安门），以米为单位，
 *   所以线宽、圆点半径、虚线间距都是真实米数
 *
 * 关键坑（HANDOFF 第 6 节第 1 条）：**折线不会自动闭合**。
 * 闭环轨迹首尾不重合时必须显式补一条从末点回到首点的虚线，
 * 否则看起来就是「路线没闭合」。
 *
 * 这一版把投影/反投影逻辑提成公开函数，方便单测直接验算，
 * 不用起 Android 环境。
 */
@Composable
fun RouteCanvas(
    points: List<TrackPoint>,
    loop: Boolean,
    modifier: Modifier = Modifier,
    onMapClick: (GeoPoint) -> Unit = {},
    interactive: Boolean = true,
    /** 当前注入位置（WGS-84），画一个黄点。 */
    livePosition: GeoPoint? = null,
    /** 选中的点序号（高亮）。 */
    selectedIndex: Int = -1,
) {
    val center = remember(points) { centroid(points) }
    val projected = remember(points, center) { project(points, center) }
    val closed = remember(points, loop) {
        loop && points.size >= 3 && !firstLastCoincident(points)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { }
                .then(
                    if (interactive) {
                        Modifier.pointerInput(center) {
                            detectTapGestures { offset ->
                                val geo = unproject(offset, size, center)
                                if (geo != null) onMapClick(geo)
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (projected.isEmpty()) return@Canvas

            drawTrack(
                projected = projected,
                closed = closed,
                selectedIndex = selectedIndex,
                livePosition = livePosition,
                center = center,
            )
        }
    }
}

// ---------- 画 ----------

private fun DrawScope.drawTrack(
    projected: List<Proj>,
    closed: Boolean,
    selectedIndex: Int,
    livePosition: GeoPoint?,
    center: GeoPoint,
) {
    if (projected.size >= 2) {
        val stroke = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        val path = Path()
        path.moveTo(projected[0].x, projected[0].y)
        for (i in 1 until projected.size) path.lineTo(projected[i].x, projected[i].y)
        drawPath(path, color = Color(0xFF4F8CFF), style = stroke)

        // 闭合段：半透明虚线，视觉上和主线区分
        if (closed) {
            val first = projected.first()
            val last = projected.last()
            val closePath = Path()
            closePath.moveTo(last.x, last.y)
            closePath.lineTo(first.x, first.y)
            drawPath(
                closePath,
                color = Color(0x734F8CFF),
                style = Stroke(
                    width = 8f,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 18f)),
                ),
            )
        }
    }

    // 起点 / 终点
    if (projected.isNotEmpty()) {
        val start = Offset(projected.first().x, projected.first().y)
        drawCircle(color = Color(0xFF34C759), radius = 16f, center = start)
        if (!closed && projected.size >= 2) {
            val end = Offset(projected.last().x, projected.last().y)
            drawCircle(color = Color(0xFFFF3B30), radius = 16f, center = end)
        }
    }

    // 选中的点：白圈 + 蓝心，方便手指对位
    if (selectedIndex in projected.indices) {
        val p = projected[selectedIndex]
        val c = Offset(p.x, p.y)
        drawCircle(color = Color.White, radius = 22f, center = c)
        drawCircle(color = Color(0xFF0A84FF), radius = 12f, center = c)
    }

    // 实时注入位置
    livePosition?.let { live ->
        val lp = projectPoint(live, center)
        val lo = Offset(lp.x, lp.y)
        drawCircle(color = Color(0xFFFFD60A), radius = 14f, center = lo)
        drawCircle(color = Color(0x66FFD60A), radius = 34f, center = lo)
    }
}

// ---------- 投影 ----------

class Proj(val x: Float, val y: Float)

/**
 * 等距圆柱近似：以中心纬度为基准，把经纬度换算成米。
 *
 * 之所以不用 Web 墨卡托：本画布只在几百米尺度上工作，
 * 等距圆柱的形变在这个尺度上可以忽略，而实现要简单得多。
 */
fun projectPoint(p: GeoPoint, center: GeoPoint): Proj {
    val mPerDegLat = 111_320.0
    val mPerDegLng = 111_320.0 * Math.cos(Math.toRadians(center.lat))
    val metersX = (p.lng - center.lng) * mPerDegLng
    val metersY = (center.lat - p.lat) * mPerDegLat
    val x = (metersX / METERS_PER_PIXEL).toFloat()
    val y = (metersY / METERS_PER_PIXEL).toFloat()
    return Proj(x, y)
}

fun project(points: List<TrackPoint>, center: GeoPoint): List<Proj> =
    points.map { projectPoint(GeoPoint(it.lat, it.lng, it.alt), center) }

/**
 * 反投影：画布坐标 → WGS-84。
 *
 * @param screenCenter 画布中心对应的经纬度（= 投影中心）
 * @param size 画布尺寸（像素）
 */
fun unproject(offset: Offset, size: IntSize, center: GeoPoint): GeoPoint? {
    if (size.width <= 0 || size.height <= 0) return null
    val dx = offset.x - size.width / 2f
    val dy = offset.y - size.height / 2f
    val pixelDistance = Math.sqrt((dx * dx + dy * dy).toDouble())
    val meters = pixelDistance * METERS_PER_PIXEL
    if (meters < 1e-6) return center
    val bearing = Math.toDegrees(Math.atan2(dx.toDouble(), -dy.toDouble()))
    return Geo.offset(center, meters, bearing)
}

/** 画布中心：路线质心，空路线时用天安门（WGS-84）。 */
fun centroid(points: List<TrackPoint>): GeoPoint {
    if (points.isEmpty()) return GeoPoint(39.9087, 116.3975)
    var lat = 0.0
    var lng = 0.0
    for (p in points) {
        lat += p.lat
        lng += p.lng
    }
    return GeoPoint(lat / points.size, lng / points.size)
}

fun firstLastCoincident(points: List<TrackPoint>): Boolean {
    if (points.size < 2) return false
    val a = points.first().toGeo()
    val b = points.last().toGeo()
    return Geo.distanceMeters(a, b) < 0.01
}
