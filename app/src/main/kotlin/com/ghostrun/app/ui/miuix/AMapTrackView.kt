package com.ghostrun.app.ui.miuix

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptor
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.Polyline
import com.amap.api.maps.model.PolylineOptions
import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track

/**
 * 高德地图视图（miuix flavor 用）。
 *
 * - Track 存的是 WGS-84，画到高德前必须转成 GCJ-02；
 * - 点击地图拿到的是 GCJ-02，回写 Track 前必须转回 WGS-84；
 * - 支持渲染所有路径点（起点、途经点、终点）与实时模拟定位点；
 * - 仅在路线初次加载或切换路线时重置镜头，避免加点或模拟时镜头跳动。
 */
@Composable
internal fun AMapTrackView(
    track: Track,
    modifier: Modifier = Modifier,
    currentLocation: GeoPoint? = null,
    currentLocationTitle: String = "当前模拟位置",
    currentLocationSnippet: String = "定位运行中",
    cameraTarget: GeoPoint? = null,
    followTarget: GeoPoint? = null,
    satelliteMap: Boolean = false,
    onUserInteract: (() -> Unit)? = null,
    onMapClick: ((GeoPoint) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // TextureMapView 基于 TextureView，支持 Compose 页面切换动画与预测性返回的缩放/圆角裁剪。
    //
    // key 必须是 lifecycleOwner：mapView 的 onDestroy 绑在下面的 DisposableEffect 上，
    // 如果 remember 无 key，Activity 重建（系统深色模式切换、旋转、语言变更）后
    // remember 会复用一个已经被 onDestroy 的 mapView，直接白屏/崩溃。
    val mapView = remember(lifecycleOwner) {
        TextureMapView(context).apply {
            onCreate(Bundle())
            map.uiSettings.zoomPosition = com.amap.api.maps.AMapOptions.ZOOM_POSITION_RIGHT_CENTER
            // 高德自带的白色方形缩放按钮不符合 Miuix OS4；隐藏后由下方 MiuixMapZoomControl 接管。
            map.uiSettings.isZoomControlsEnabled = false
        }
    }
    // 记住上次重置镜头的路线 ID，避免每次刷新重置视角
    val cameraState = remember(mapView) { CameraCenteringState() }
    // 增量渲染 / 跟随节流状态：跨重组复用同一个对象，避免每帧 clear() 重建
    val renderState = remember(mapView) { RenderState() }

    // “跳转/定位”语义：仅首次进入或搜索跳转时用，带缩放（一次）。
    androidx.compose.runtime.LaunchedEffect(cameraTarget, mapView) {
        cameraTarget?.let { target ->
            val gcj = CoordTransform.wgs84ToGcj02(target)
            mapView.map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(gcj.lat, gcj.lng), 16f)
            )
        }
    }

    // “跟随”语义：录制时每个定位点只平移、不改缩放、无动画；带位移/时间节流，避免抖动。
    androidx.compose.runtime.LaunchedEffect(followTarget, mapView) {
        followTarget?.let { target ->
            val now = SystemClock.elapsedRealtime()
            val lastPoint = renderState.lastFollowPoint
            val moved = if (lastPoint == null) Double.MAX_VALUE else Geo.distanceMeters(lastPoint, target)
            if (moved >= 2.0 || now - renderState.lastFollowAtMs >= 1000L) {
                val gcj = CoordTransform.wgs84ToGcj02(target)
                mapView.map.moveCamera(CameraUpdateFactory.changeLatLng(LatLng(gcj.lat, gcj.lng)))
                renderState.lastFollowPoint = target
                renderState.lastFollowAtMs = now
            }
        }
    }

    DisposableEffect(mapView, lifecycleOwner) {
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                mapView.onResume()
            }

            override fun onPause(owner: LifecycleOwner) {
                mapView.onPause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    Box(modifier = modifier) {
        // mapView 换了实例时必须重建 AndroidView 节点，否则 factory 不会被重新调用，
        // 旧 view 会被继续复用。
        androidx.compose.runtime.key(mapView) {
            AndroidView(
                factory = { mapView },
                modifier = Modifier.fillMaxSize(),
                update = { view ->
                    val aMap = view.map
                    val targetMapType = if (satelliteMap) AMap.MAP_TYPE_SATELLITE else AMap.MAP_TYPE_NORMAL
                    if (aMap.mapType != targetMapType) {
                        aMap.mapType = targetMapType
                    }
                    // 用户主动拖动地图即暂停自动跟随（避免和用户抢镜头）
                    aMap.setOnMapTouchListener { _ -> onUserInteract?.invoke() }
                    renderTrack(
                        context = context,
                        aMap = aMap,
                        track = track,
                        currentLocation = currentLocation,
                        currentLocationTitle = currentLocationTitle,
                        currentLocationSnippet = currentLocationSnippet,
                        cameraState = cameraState,
                        renderState = renderState,
                        onMapClick = onMapClick,
                    )
                },
            )
        }

        MiuixMapZoomControl(
            onZoomIn = { mapView.map.animateCamera(CameraUpdateFactory.zoomIn()) },
            onZoomOut = { mapView.map.animateCamera(CameraUpdateFactory.zoomOut()) },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
        )
    }
}

/**
 * 地图缩放：Miuix OS4 竖向胶囊。
 *
 * 不用高德自带的白色方形按钮，避免地图上出现一套和 Miuix 无关的控件。
 * 放在右侧垂直居中，不挡底部操作条；上下两个 [IconButton] 中间用 1dp 分隔线。
 */
@Composable
private fun MiuixMapZoomControl(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MiuixGlassPanel(
        modifier = modifier.width(46.dp),
        cornerRadius = GhostShapes.mapOverlay,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(
                onClick = onZoomIn,
                modifier = Modifier.size(46.dp),
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = "放大地图",
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(1.dp)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            )
            IconButton(
                onClick = onZoomOut,
                modifier = Modifier.size(46.dp),
            ) {
                Text(
                    text = "−",
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

private class CameraCenteringState {
    var lastCenteredTrackId: String? = null
}

/** 增量渲染 + 跟随节流的持久状态（由 remember 持有，跨重组复用同一实例）。 */
private class RenderState {
    var trackId: String? = null
    var pointCount: Int = -1
    var loop: Boolean = false

    /** displayPoints 的缓存键：路线 id + 点数 + 闭环 + 点内容哈希。 */
    var displayKey: String? = null
    /** WGS-84 → GCJ-02 之后的显示点，按 [displayKey] 缓存。 */
    var displayPoints: List<LatLng> = emptyList()

    var polyline: Polyline? = null
    var startMarker: Marker? = null
    var endMarker: Marker? = null
    var currentMarker: Marker? = null
    val waypointMarkers = ArrayList<Marker>()

    // 跟随节流
    var lastFollowPoint: GeoPoint? = null
    var lastFollowAtMs: Long = 0L
}

private fun renderTrack(
    context: Context,
    aMap: AMap,
    track: Track,
    currentLocation: GeoPoint?,
    currentLocationTitle: String,
    currentLocationSnippet: String,
    cameraState: CameraCenteringState,
    renderState: RenderState,
    onMapClick: ((GeoPoint) -> Unit)?,
) {
    val density = context.resources.displayMetrics.density

    // WGS-84 → GCJ-02 是纯三角函数，1000 点路线每次重组都重算一遍非常浪费
    // （currentLocation 每秒变一次 → AndroidView 的 update 每秒跑一次）。
    // 键里带上点内容哈希：撤销到「点数相同但内容不同」的历史版本时也要重画。
    val displayKey = track.id + "|" + track.points.size + "|" + track.loop + "|" + track.points.hashCode()
    val geometryChanged = renderState.displayKey != displayKey
    if (geometryChanged) {
        renderState.displayKey = displayKey
        renderState.displayPoints = track.points.map { point ->
            val gcj = CoordTransform.wgs84ToGcj02(
                GeoPoint(point.lat, point.lng, point.alt),
            )
            LatLng(gcj.lat, gcj.lng)
        }
    }
    val displayPoints = renderState.displayPoints

    if (displayPoints.isEmpty()) {
        // 路线被清空：移除已有图元
        renderState.polyline?.remove()
        renderState.polyline = null
        renderState.startMarker?.remove()
        renderState.startMarker = null
        renderState.endMarker?.remove()
        renderState.endMarker = null
        clearWaypoints(renderState)
        renderState.trackId = track.id
        renderState.pointCount = 0
        renderState.loop = track.loop
        cameraState.lastCenteredTrackId = null
    } else if (geometryChanged) {
        val linePoints = if (track.loop && displayPoints.size >= 2 &&
            displayPoints.first() != displayPoints.last()
        ) {
            displayPoints + displayPoints.first()
        } else {
            displayPoints
        }

        // Polyline：复用，仅更新点集
        val poly = renderState.polyline
        if (poly == null) {
            renderState.polyline = aMap.addPolyline(
                PolylineOptions()
                    .addAll(linePoints)
                    .color(0xFF4F8CFF.toInt())
                    .width(8f),
            )
        } else {
            poly.setPoints(linePoints)
        }

        // 起点标记：复用，仅更新位置
        val firstPt = displayPoints.first()
        val sm = renderState.startMarker
        if (sm == null) {
            renderState.startMarker = aMap.addMarker(
                MarkerOptions()
                    .position(firstPt)
                    .icon(MarkerIconFactory.getStartBadge(density))
                    .anchor(0.5f, 0.5f)
                    .title("起点")
                    .snippet("第 1 点"),
            )
        } else {
            sm.setPosition(firstPt)
            sm.setTitle("起点")
            sm.setSnippet("第 1 点")
        }

        // 途经点：点数过多（长距离录制轨迹）时跳过中间圆点，避免大量 Marker 卡顿
        clearWaypoints(renderState)
        if (displayPoints.size <= 80) {
            val lastIntermediateIdx = if (track.loop) displayPoints.size - 1 else displayPoints.size - 2
            for (i in 1..lastIntermediateIdx) {
                if (i < displayPoints.size) {
                    renderState.waypointMarkers.add(
                        aMap.addMarker(
                            MarkerOptions()
                                .position(displayPoints[i])
                                .icon(MarkerIconFactory.getWaypointDot(density))
                                .anchor(0.5f, 0.5f)
                                .title("第 ${i + 1} 点")
                                .snippet("途经点"),
                        ),
                    )
                }
            }
        }

        // 终点标记（非闭环且点数 > 1）：复用，仅更新位置
        if (!track.loop && displayPoints.size > 1) {
            val lastPt = displayPoints.last()
            val em = renderState.endMarker
            if (em == null) {
                renderState.endMarker = aMap.addMarker(
                    MarkerOptions()
                        .position(lastPt)
                        .icon(MarkerIconFactory.getEndBadge(density))
                        .anchor(0.5f, 0.5f)
                        .title("终点")
                        .snippet("第 ${displayPoints.size} 点"),
                )
            } else {
                em.setPosition(lastPt)
                em.setTitle("终点")
                em.setSnippet("第 ${displayPoints.size} 点")
            }
        } else {
            renderState.endMarker?.remove()
            renderState.endMarker = null
        }

        renderState.trackId = track.id
        renderState.pointCount = displayPoints.size
        renderState.loop = track.loop
    }

    // 仅在首次有路线或更换路线时定位一次（带缩放），用户操作时不抢视角
    if (displayPoints.isNotEmpty() && cameraState.lastCenteredTrackId != track.id) {
        cameraState.lastCenteredTrackId = track.id
        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(displayPoints.first(), 16f))
    }

    // 当前定位蓝点：复用 Marker，仅更新位置
    val cur = currentLocation
    if (cur != null) {
        val curGcj = CoordTransform.wgs84ToGcj02(cur)
        val curLatLng = LatLng(curGcj.lat, curGcj.lng)
        val cm = renderState.currentMarker
        if (cm == null) {
            renderState.currentMarker = aMap.addMarker(
                MarkerOptions()
                    .position(curLatLng)
                    .icon(MarkerIconFactory.getCurrentLocationDot(density))
                    .anchor(0.5f, 0.5f)
                    .zIndex(100f)
                    .title(currentLocationTitle)
                    .snippet(currentLocationSnippet),
            )
        } else {
            cm.setPosition(curLatLng)
            cm.setTitle(currentLocationTitle)
            cm.setSnippet(currentLocationSnippet)
        }
    } else {
        renderState.currentMarker?.remove()
        renderState.currentMarker = null
    }

    if (onMapClick != null) {
        aMap.setOnMapClickListener { latLng ->
            val wgs = CoordTransform.gcj02ToWgs84(
                GeoPoint(latLng.latitude, latLng.longitude),
            )
            onMapClick(wgs)
        }
    } else {
        aMap.setOnMapClickListener(null)
    }
}

private fun clearWaypoints(state: RenderState) {
    for (m in state.waypointMarkers) {
        try {
            m.remove()
        } catch (_: Throwable) {
        }
    }
    state.waypointMarkers.clear()
}

/**
 * 标记点位图标生成与缓存工厂。
 */
private object MarkerIconFactory {
    private var startDesc: BitmapDescriptor? = null
    private var endDesc: BitmapDescriptor? = null
    private var waypointDesc: BitmapDescriptor? = null
    private var curLocDesc: BitmapDescriptor? = null

    fun getStartBadge(density: Float): BitmapDescriptor {
        startDesc?.let { return it }
        val size = (26 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val center = size / 2f
        val radius = center - 2 * density

        paint.color = 0xFF34C759.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawCircle(center, center, radius, paint)

        paint.color = 0xFFFFFFFF.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * density
        canvas.drawCircle(center, center, radius, paint)

        paint.style = Paint.Style.FILL
        paint.textSize = 13 * density
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        val fontMetrics = paint.fontMetrics
        val textY = center - (fontMetrics.ascent + fontMetrics.descent) / 2
        canvas.drawText("起", center, textY, paint)

        val desc = BitmapDescriptorFactory.fromBitmap(bitmap)
        startDesc = desc
        return desc
    }

    fun getEndBadge(density: Float): BitmapDescriptor {
        endDesc?.let { return it }
        val size = (26 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val center = size / 2f
        val radius = center - 2 * density

        paint.color = 0xFFFF3B30.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawCircle(center, center, radius, paint)

        paint.color = 0xFFFFFFFF.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * density
        canvas.drawCircle(center, center, radius, paint)

        paint.style = Paint.Style.FILL
        paint.textSize = 13 * density
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        val fontMetrics = paint.fontMetrics
        val textY = center - (fontMetrics.ascent + fontMetrics.descent) / 2
        canvas.drawText("终", center, textY, paint)

        val desc = BitmapDescriptorFactory.fromBitmap(bitmap)
        endDesc = desc
        return desc
    }

    fun getWaypointDot(density: Float): BitmapDescriptor {
        waypointDesc?.let { return it }
        val size = (16 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val center = size / 2f
        val radius = center - 1.5f * density

        paint.color = 0xFF4F8CFF.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawCircle(center, center, radius, paint)

        paint.color = 0xFFFFFFFF.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * density
        canvas.drawCircle(center, center, radius, paint)

        val desc = BitmapDescriptorFactory.fromBitmap(bitmap)
        waypointDesc = desc
        return desc
    }

    fun getCurrentLocationDot(density: Float): BitmapDescriptor {
        curLocDesc?.let { return it }
        val size = (34 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val center = size / 2f

        // 外层微透光晕
        paint.color = 0x330A84FF.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawCircle(center, center, center - 1 * density, paint)

        // 中层实心蓝点
        val innerRadius = 8.5f * density
        paint.color = 0xFF0A84FF.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawCircle(center, center, innerRadius, paint)

        // 白边
        paint.color = 0xFFFFFFFF.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * density
        canvas.drawCircle(center, center, innerRadius, paint)

        // 中心小白点
        paint.color = 0xFFFFFFFF.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawCircle(center, center, 2.5f * density, paint)

        val desc = BitmapDescriptorFactory.fromBitmap(bitmap)
        curLocDesc = desc
        return desc
    }
}
