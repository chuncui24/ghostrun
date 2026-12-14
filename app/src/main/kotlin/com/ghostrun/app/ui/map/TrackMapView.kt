package com.ghostrun.app.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.location.LocationManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.BottomSheetDefaults as M3BottomSheetDefaults
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.material3.IconButton as M3IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet as M3ModalBottomSheet
import androidx.compose.material3.SnackbarHost as M3SnackbarHost
import androidx.compose.material3.SnackbarHostState as M3SnackbarHostState
import androidx.compose.material3.Text as M3Text
import androidx.compose.material3.rememberModalBottomSheetState as rememberM3ModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.ui.coui.CouiActionSheet
import com.ghostrun.app.ui.import.CouiAmapKeyDialog
import com.ghostrun.app.ui.import.M3eAmapKeyDialog
import com.ghostrun.app.ui.import.MiuixAmapKeyDialog
import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.app.ui.miuix.MiuixGlassPanel
import com.itos.coui.icons.CouiIcons
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAP_HOST = "appassets.androidplatform.net"
private const val MAP_PATH = "/assets/map/android-map.html"
private const val MAP_ASSET_PREFIX = "/assets/map/"
private const val MAP_BASE_URL = "https://$MAP_HOST$MAP_PATH"
private const val BRIDGE_NAME = "GhostRunBridge"

/**
 * 顶栏玻璃卡的大致高度：它压在铺满全屏的地图上，所以取景时也要当成不可用区，
 * 否则路线会钻到顶栏下面。实测：模拟页顶栏下沿约 135dp，编辑页多了搜索行约 167dp，
 * 取 140dp（全览时还会再加 CAMERA_FIT_GAP_DP 余量）两块都盖得住。
 */
private val CAMERA_TOP_INSET_DP = 140.dp

/**
 * 跟随/居中时当前定位点落在可视带的高度比例：0f = 可视带最上沿，0.5f = 正中，1f = 底部面板上沿。
 * 实机反馈「太靠下、路线被面板挡住」，取 0.3 让定位点和前方路线整体上移；要再上/下只改这一个数。
 */
private const val CAMERA_POINT_BAND_FRACTION = 0.3f

/** 全览取景时路线与可视带边缘之间留的余量（dp，等于 WebView 里的 CSS px），防止线宽贴着边缘被切。 */
private const val CAMERA_FIT_GAP_DP = 36f

/**
 * 地图取景用的「黄金可视带」：夹在顶栏下沿与底部面板上沿之间。
 * 布局给不出这块区域，只能由地图高度 + 页面实测的面板高度算出来。
 *
 * 单位一律是 **dp**，不是屏幕像素：WebView 的视口是 `width=device-width, initial-scale=1`，
 * 里面 1 CSS px 正好等于 1dp。之前这里用 LocalDensity 折成设备像素再发给 JS，
 * JS 又拿它跟容器的 CSS px 尺寸比，二者差了 density（常见 2.75 倍）——
 * 算出来的可用高度直接变成负数、相机中心被推出去十几公里，整条路线跑出屏幕。
 */
private data class CameraBand(
    val mapHeightDp: Float,
    val panelDp: Float,
    val topInsetDp: Float,
) {
    /** 面板还没量出来（0）或地图还没布局时不做任何避让，保持旧行为。 */
    val active: Boolean get() = panelDp > 0f && mapHeightDp > 0f

    val topDp: Float get() = if (active) topInsetDp.coerceAtMost(mapHeightDp * 0.4f) else 0f

    val bottomDp: Float get() = if (active) {
        (mapHeightDp - panelDp).coerceAtLeast(topDp + 1f)
    } else {
        mapHeightDp
    }

    val heightDp: Float get() = (bottomDp - topDp).coerceAtLeast(1f)

    /**
     * 让目标点落在可视带 [fraction] 高度处，相机中心需要相对屏幕中心南移的距离（dp）
     * （南移 ⇒ 目标点在画面上抬）。0 表示不避让。
     */
    fun centerOffsetDp(fraction: Float): Float {
        if (!active) return 0f
        val pointY = topDp + heightDp * fraction
        return (mapHeightDp / 2f - pointY).coerceAtLeast(0f)
    }

    /** 全览取景的内边距，顺序 [top, right, bottom, left]（dp/CSS px），保证路线整条落在可视带里。 */
    fun fitPaddingDp(gapDp: Float): List<Int> {
        if (!active) {
            val gap = gapDp.toInt()
            return listOf(gap, gap, gap, gap)
        }
        return listOf(
            (topDp + gapDp).toInt(),
            gapDp.toInt(),
            (mapHeightDp - bottomDp + gapDp).toInt(),
            gapDp.toInt(),
        )
    }
}

/**
 * 地图 WebView 外壳。
 *
 * 坐标约定与原生版一致：Track 是 WGS-84，传给 JS 前转 GCJ-02；
 * JS 点击回的 GCJ-02 在 Kotlin 侧转回 WGS-84，路线落盘永远是 WGS-84。
 */
@SuppressLint("JavascriptInterface")
@Composable
internal fun TrackMapView(
    track: Track,
    modifier: Modifier = Modifier,
    currentLocation: GeoPoint? = null,
    currentLocationTitle: String = "当前模拟位置",
    currentLocationSnippet: String = "定位运行中",
    cameraTarget: GeoPoint? = null,
    followTarget: GeoPoint? = null,
    satelliteMap: Boolean = false,
    /** 显式指定地图明暗；null 表示跟随 App 的 themeMode / 系统深浅色。 */
    darkMap: Boolean? = null,
    onUserInteract: (() -> Unit)? = null,
    onMapClick: ((GeoPoint) -> Unit)? = null,
    /** 场地中心手柄（WGS-84）：非 null 时在地图上显示一个可拖拽的橙色十字。 */
    centerHandle: GeoPoint? = null,
    /** 拖动中心手柄结束后的回调（已转回 WGS-84）。 */
    onCenterHandleMoved: ((GeoPoint) -> Unit)? = null,
    /** 手绘模式：按住地图拖动即采样一条笔画（期间地图不平移、点击不加点）。 */
    freehand: Boolean = false,
    /** 手绘结束回调：WGS-84 点序列（已按约 4m 抽稀）。 */
    onFreehandComplete: ((List<GeoPoint>) -> Unit)? = null,
    /**
     * 地图页底部面板占用的高度（含外边距，由页面用 onSizeChanged 实测后传入）。
     * 提示条会显示在它上方：既不会像固定 340dp 那样悬在屏幕中央挡住轨迹，
     * 也不会被更高的模拟参数面板盖住。0 表示页面没有底部面板。
     */
    bottomPanelHeight: Dp = 0.dp,
) {
    val context = LocalContext.current
    val uiTheme = remember(context) { SettingsStore(context).uiTheme }
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnMapClick = rememberUpdatedState(onMapClick)
    val latestOnUserInteract = rememberUpdatedState(onUserInteract)
    val latestOnCenterHandleMoved = rememberUpdatedState(onCenterHandleMoved)
    val latestOnFreehandComplete = rememberUpdatedState(onFreehandComplete)
    val settings = remember(context) { SettingsStore(context) }
    val systemDark = isSystemInDarkTheme()
    val appDark = when (settings.themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
        AppThemeMode.SYSTEM -> systemDark
    }
    // 手动点过按钮才覆盖自动明暗；旧版本遗留的 map_dark_style 不再读取，
    // 这样升级后「自动」能重新跟上系统/App 主题。
    var manualDark by remember { mutableStateOf(MapDarkPreference.read(context)) }
    val mapDark = manualDark ?: darkMap ?: appDark

    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var rendererGeneration by remember { mutableIntStateOf(0) }
    var rendererCrashCount by remember { mutableIntStateOf(0) }
    var rendererFatal by remember { mutableStateOf<String?>(null) }
    val keyRevision = AmapRuntimeConfig.revision

    rendererFatal?.let {
        WebViewUnavailable(it)
        return
    }

    // 系统 WebView 缺失/被禁用时，WebView(context) 会直接抛 MissingWebViewPackageException；
    // 版本过低则高德 JS API 2.0 会白屏或渲染进程崩溃。先做门禁，别让用户面对无提示白屏。
    val webViewProblem = remember { checkWebView(context) }
    if (webViewProblem != null) {
        WebViewUnavailable(webViewProblem)
        return
    }
    val layerController = remember { MapLayerController() }
    val webViewResult = remember(lifecycleOwner, keyRevision, rendererGeneration, layerController) {
        runCatching { createMapWebView(context, layerController) }
    }
    val webView = webViewResult.getOrNull()
    if (webView == null) {
        val reason = webViewResult.exceptionOrNull()?.let {
            "${it.javaClass.simpleName}: ${it.message.orEmpty()}"
        }.orEmpty()
        WebViewUnavailable(reason)
        return
    }
    LaunchedEffect(keyRevision) {
        // 未配置高德 Key 时不再直接报错：地图页会自动降级到免 Key 的
        // Leaflet + OpenStreetMap 兜底引擎，桥协议与交互完全一致。
        // 只有兜底也起不来（CDN 不可达 / 瓦片全挂）时，JS 侧才通过 onError 给出可读提示。
        if (AmapRuntimeConfig.isComplete() && error?.contains("高德地图密钥") == true) {
            // 有完整 Key 时清掉旧的缺失提示，交由后续加载结果决定。
            error = null
        }
    }
    // 有 Key 也可能因为网络/DNS/域名白名单卡住，不能让用户继续面对无提示白底。
    LaunchedEffect(ready, error, showKeyDialog, keyRevision) {
        if (!ready && error == null && !showKeyDialog) {
            // 兜底引擎要串行试两个 CDN（各 8s 超时），预算比纯高德链路给得宽。
            val hasKey = AmapRuntimeConfig.isComplete()
            delay(if (hasKey) 15_000L else 30_000L)
            if (!ready && error == null && !showKeyDialog) {
                error = if (hasKey) {
                    "地图初始化超时：请检查网络、Web Key 是否有域名白名单，或安全密钥是否匹配。"
                } else {
                    "地图初始化超时：未配置高德 Key，正在使用免 Key 兜底地图，" +
                        "请检查网络能否访问 OpenStreetMap，或填写高德 Key 后重试。"
                }
            }
        }
    }
    val renderState = remember(webView) { RenderState() }
    var keyCheckMessage by remember { mutableStateOf<String?>(null) }
    val bridge = remember(webView) {
        MapBridge(
            webView = webView,
            onReady = {
                if (BuildConfig.DEBUG) Log.d("GhostRunMap", "bridge ready")
                error = null
                ready = true
            },
            initialDark = mapDark,
            onMapClick = { gcj ->
                val wgs = CoordTransform.gcj02ToWgs84(gcj)
                latestOnMapClick.value?.invoke(wgs)
            },
            onUserInteract = { latestOnUserInteract.value?.invoke() },
            onMapBusyCallback = { busy -> layerController.onMapBusy(busy) },
            onErrorCallback = { code, message ->
                if (code != "UNKNOWN_COMMAND") error = message.ifBlank { "地图加载失败（$code）" }
            },
            onKeyCheckedCallback = { ok, message ->
                keyCheckMessage = if (ok) message.ifBlank { "高德 Key 验证通过" } else message
            },
            onCenterMoved = { wgs -> latestOnCenterHandleMoved.value?.invoke(wgs) },
            onFreehandComplete = { points -> latestOnFreehandComplete.value?.invoke(points) },
        )
    }

    LaunchedEffect(bridge, ready, mapDark) {
        if (ready) bridge.setDark(mapDark)
    }
    LaunchedEffect(bridge, ready, centerHandle) {
        // 地图就绪 / WebView 重载后重放；centerHandle 变 null 时清除手柄。
        if (ready) bridge.setCenterHandle(centerHandle)
    }
    LaunchedEffect(bridge, ready, freehand) {
        if (ready) bridge.setFreehandMode(freehand)
    }
    val scope = rememberCoroutineScope()
    val m3Snackbar = remember { M3SnackbarHostState() }
    var miuixNotice by remember { mutableStateOf<String?>(null) }
    var couiNotice by remember { mutableStateOf<String?>(null) }
    // 提示条贴在底部面板上方 8dp，面板高度由页面实测传入，不再用固定的 340/360dp 猜。
    val noticeBottomPadding = bottomPanelHeight + 8.dp
    // 相机取景避让：地图铺满整屏，上被顶栏压、下被底部玻璃面板盖。取两者之间那条
    // 「可视带」来摆镜头——跟随/居中把定位点放在带的 CAMERA_POINT_BAND_FRACTION 处，
    // 全览则把整条路线装进带内，路线不会再钻到面板下面。0 = 无底部面板，行为与旧版一致。
    val density = LocalDensity.current
    // 地图自身高度（dp）：取景按「顶栏 → 面板上沿」这条可视带折算，不再靠面板高度猜。
    var mapHeightDp by remember { mutableStateOf(0f) }
    val cameraBand = CameraBand(
        mapHeightDp = mapHeightDp,
        panelDp = bottomPanelHeight.value,
        topInsetDp = CAMERA_TOP_INSET_DP.value,
    )
    val cameraBottomOffsetDp = cameraBand.centerOffsetDp(CAMERA_POINT_BAND_FRACTION)
    fun showLocateNotice(text: String) {
        when (uiTheme) {
            AppUiTheme.MIUIX -> {
                miuixNotice = text
                scope.launch {
                    delay(2400)
                    if (miuixNotice == text) miuixNotice = null
                }
            }
            AppUiTheme.MD3E -> scope.launch { m3Snackbar.showSnackbar(text) }
            AppUiTheme.COUI -> {
                couiNotice = text
                scope.launch {
                    delay(2400)
                    if (couiNotice == text) couiNotice = null
                }
            }
        }
    }
    LaunchedEffect(keyCheckMessage) {
        val msg = keyCheckMessage ?: return@LaunchedEffect
        showLocateNotice(msg)
        keyCheckMessage = null
    }
    fun locateHere() {
        val point = currentLocation ?: lastKnownLocation(context)
        if (point != null) {
            bridge.moveCamera(point, zoom = 16f, animate = true, offsetDp = cameraBottomOffsetDp)
            showLocateNotice(if (currentLocation != null) "已回到模拟位置" else "已回到当前位置")
        } else {
            showLocateNotice("未获得定位：请检查定位权限和系统 GPS")
        }
    }

    DisposableEffect(bridge, webView) {
        MapSearchBus.register(bridge)
        webView.addJavascriptInterface(bridge, BRIDGE_NAME)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? = interceptMapAsset(view, request.url)

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (BuildConfig.DEBUG) Log.d("GhostRunMap", "page started: $url size=${view.width}x${view.height}")
                ready = false
                renderState.reset()
                bridge.resetForReload()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (BuildConfig.DEBUG) Log.d("GhostRunMap", "page finished: $url size=${view.width}x${view.height}")
                bridge.sendInit()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                webError: android.webkit.WebResourceError,
            ) {
                super.onReceivedError(view, request, webError)
                if (request.isForMainFrame) {
                    if (BuildConfig.DEBUG) Log.d("GhostRunMap", "main frame error ${webError.errorCode}: ${webError.description} url=${request.url}")
                    error = "地图加载失败：${webError.description}"
                }
            }

            /**
             * WebView 渲染进程崩溃（JS API 2.0 / WebGL 在部分 GPU 上会触发）时，
             * 默认实现返回 false，系统会连同宿主 App 一起杀掉，表现就是「点模拟直接闪退」。
             * 返回 true 表示 App 自己处理：先保住进程，再销毁死掉的 WebView 并重建。
             */
            override fun onRenderProcessGone(
                view: WebView,
                detail: android.webkit.RenderProcessGoneDetail,
            ): Boolean {
                ready = false
                error = if (detail.didCrash()) {
                    "地图画面显示异常，正在自动重新加载…"
                } else {
                    "地图暂时被系统回收，正在重新加载…"
                }
                val didCrash = detail.didCrash()
                // 必须等本次回调返回后再销毁/重建，不能在回调里直接 removeView。
                view.post {
                    rendererCrashCount += 1
                    if (rendererCrashCount >= 2) {
                        rendererFatal = if (didCrash) {
                            "地图画面多次加载异常，请到应用商店更新「Android System WebView」或切换其他主题后重试。"
                        } else {
                            "地图画面多次被系统回收，请返回上一页重新进入。"
                        }
                    } else {
                        // 死掉的 WebView 不能再复用，否则后续 evaluateJavascript 会把整个 App 带走。
                        // 递增 generation 让 Compose 重建一个新的 WebView；旧的由 onRelease 销毁。
                        rendererGeneration += 1
                    }
                }
                return true
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val target = request.url
                // 地图页只允许留在虚拟源内；外部链接不接管，避免 WebView 变成浏览器。
                return target.host != MAP_HOST && target.toString() != "about:blank"
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                if (BuildConfig.DEBUG) {
                    Log.d(
                        "GhostRunMap",
                        "console ${consoleMessage.messageLevel()}: ${consoleMessage.message()} " +
                            "(${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})",
                    )
                }
                return true
            }
        }
        // WebView 在 Compose 首帧测量前常常是 0×0；此时 loadUrl，高德会按 0×0 建图，
        // 之后即使布局恢复也不会自动重算，实机表现就是「地图整块空白」。
        // 这里只登记布局变化，首次 loadUrl 由下面的 post 轮询等真正有尺寸再触发。
        val layoutListener = android.view.View.OnLayoutChangeListener { view, _, _, _, _, oldLeft, oldTop, oldRight, oldBottom ->
            val oldWidth = oldRight - oldLeft
            val oldHeight = oldBottom - oldTop
            if (view.width > 0 && view.height > 0 && (view.width != oldWidth || view.height != oldHeight)) {
                bridge.notifyViewportChanged()
            }
        }
        webView.addOnLayoutChangeListener(layoutListener)

        // 必须在 webViewClient 安装完成之后再 loadUrl，且等到 WebView 真正有尺寸。
        // 之前把 loadUrl 挪到 LaunchedEffect 会和 DisposableEffect 抢跑：
        // 页面用默认 WebViewClient 加载，onPageFinished 不回调，map.init 永远不发送，
        // 实机表现就是「页面背景出来了但地图空白、也没有错误提示」。
        val loadRunnable = object : Runnable {
            private var attempts = 0

            override fun run() {
                attempts += 1
                if (webView.width > 0 && webView.height > 0) {
                    if (BuildConfig.DEBUG) Log.d("GhostRunMap", "load url size=${webView.width}x${webView.height} attempts=$attempts")
                    webView.loadUrl("$MAP_BASE_URL?v=$keyRevision")
                } else if (attempts >= 60) {
                    // 极端情况下 AndroidView 一直没量出尺寸；不能无限等，先加载页面再靠 resize 修正。
                    if (BuildConfig.DEBUG) Log.d("GhostRunMap", "load url fallback size=0x0 attempts=$attempts")
                    webView.loadUrl("$MAP_BASE_URL?v=$keyRevision")
                } else {
                    if (BuildConfig.DEBUG && attempts % 10 == 0) {
                        Log.d("GhostRunMap", "wait size ${webView.width}x${webView.height} attempts=$attempts")
                    }
                    webView.postDelayed(this, 16)
                }
            }
        }
        webView.post(loadRunnable)

        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                webView.onResume()
            }

            override fun onPause(owner: LifecycleOwner) {
                webView.onPause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webView.removeOnLayoutChangeListener(layoutListener)
            webView.removeCallbacks(loadRunnable)
            bridge.dispose()
            // WebView 的实际销毁交给 AndroidView(onRelease)，这里只做不依赖 View 存活的清理。
            runCatching {
                webView.stopLoading()
                webView.removeJavascriptInterface(BRIDGE_NAME)
            }
        }
    }

    Box(
        modifier = modifier.onSizeChanged { mapHeightDp = with(density) { it.height.toDp().value } },
    ) {
        // 读一次 ready，让首帧初始化也走重组；AndroidView 的 update 块不会可靠地观察状态。
        val mapReady = ready
        key(rendererGeneration) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
                onRelease = { it.destroy() },
                update = { view ->
                    if (mapReady) {
                        renderTrack(view, bridge, renderState, track, currentLocation, satelliteMap, onMapClick != null)
                        renderCamera(bridge, renderState, track, cameraTarget, followTarget, cameraBand)
                    }
                },
            )
        }

        MiuixMapZoomControl(
            onZoomIn = { bridge.zoomBy(1) },
            onZoomOut = { bridge.zoomBy(-1) },
            darkMap = mapDark,
            onToggleTheme = {
                val next = !mapDark
                manualDark = next
                MapDarkPreference.write(context, next)
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                // 底部参数面板在模拟页最高 360dp，居中放会被整块挡住；
                // 放到顶栏下方固定位置，所有地图页都能完整看到。
                .padding(top = 168.dp, end = 12.dp),
        )

        MapLocateControl(
            uiTheme = uiTheme,
            onClick = { locateHere() },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 320.dp, end = 12.dp),
        )

        when (uiTheme) {
            AppUiTheme.MIUIX -> miuixNotice?.let { message ->
                MiuixMapToast(
                    text = message,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = noticeBottomPadding, start = 32.dp, end = 32.dp),
                )
            }

            AppUiTheme.MD3E -> M3SnackbarHost(
                hostState = m3Snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = noticeBottomPadding, start = 24.dp, end = 24.dp),
            )

            AppUiTheme.COUI -> couiNotice?.let { message ->
                CouiMapNotice(
                    text = message,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = noticeBottomPadding, start = 24.dp, end = 24.dp),
                )
            }
        }

        if (error != null && !showKeyDialog) {
            when (uiTheme) {
                AppUiTheme.MIUIX -> MiuixMapErrorSheet(
                    error = error ?: "地图加载失败",
                    onDismiss = { error = null },
                    onImport = {
                        error = null
                        showKeyDialog = true
                    },
                )

                AppUiTheme.COUI -> CouiMapErrorSheet(
                    error = error ?: "地图加载失败",
                    onDismiss = { error = null },
                    onImport = {
                        error = null
                        showKeyDialog = true
                    },
                )

                AppUiTheme.MD3E -> M3eMapErrorSheet(
                    error = error ?: "地图加载失败",
                    onDismiss = { error = null },
                    onImport = {
                        error = null
                        showKeyDialog = true
                    },
                )
            }
        }
    }

    if (showKeyDialog) {
        when (uiTheme) {
            AppUiTheme.MIUIX -> MiuixAmapKeyDialog(
                show = true,
                initialKey = AmapRuntimeConfig.key,
                initialSecurityCode = AmapRuntimeConfig.securityCode,
                onDismiss = { showKeyDialog = false },
                onSave = { k, s ->
                    AmapRuntimeConfig.save(context, k, s)
                    showKeyDialog = false
                    error = null
                },
            )
            AppUiTheme.COUI -> CouiAmapKeyDialog(
                show = true,
                initialKey = AmapRuntimeConfig.key,
                initialSecurityCode = AmapRuntimeConfig.securityCode,
                onDismiss = { showKeyDialog = false },
                onSave = { k, s ->
                    AmapRuntimeConfig.save(context, k, s)
                    showKeyDialog = false
                    error = null
                },
            )
            AppUiTheme.MD3E -> M3eAmapKeyDialog(
                show = true,
                initialKey = AmapRuntimeConfig.key,
                initialSecurityCode = AmapRuntimeConfig.securityCode,
                onDismiss = { showKeyDialog = false },
                onSave = { k, s ->
                    AmapRuntimeConfig.save(context, k, s)
                    showKeyDialog = false
                    error = null
                },
            )
        }
    }
}

@Composable
private fun WebViewUnavailable(reason: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFEEF1F5)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            BasicText(
                text = "系统 WebView 不可用",
                style = TextStyle(
                    color = Color(0xFF111827),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
            BasicText(
                text = "当前设备无法创建地图画面，请先到应用商店安装或更新「Android System WebView」后再试。" +
                    if (reason.isBlank()) "" else "\n\n$reason",
                style = TextStyle(
                    color = Color(0xFF4B5563),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                ),
            )
        }
    }
}

/** 地图渲染前提：WebView 存在，且 Chromium 主版本 >= 70（高德 JS API 2.0 / WebGL 的底线）。 */
private fun checkWebView(context: android.content.Context): String? = try {
    val pkg = WebView.getCurrentWebViewPackage()
    if (pkg == null) {
        "系统 WebView 未安装或未启用，请安装/启用 Android System WebView 后重试。"
    } else {
        val major = pkg.versionName?.substringBefore('.')?.toIntOrNull()
        if (major != null && major < 70) {
            "手机系统自带的网页组件（Android System WebView）版本过低，请到应用商店更新后再打开地图。"
        } else {
            null
        }
    }
} catch (t: Throwable) {
    "读取系统 WebView 版本失败：${t.javaClass.simpleName}: ${t.message.orEmpty()}"
}

/**
 * 控制 WebView 的渲染层：
 * - 初始静息用软件层，避开 HyperOS 4 + WebView 160 上高德 canvas 标注层整层闪；
 * - 用户第一次拖动（超过 touchSlop）后切硬件层并保持，保证跟手，也避免
 *   「拖动后回软件层」导致地图停住时整块变空白。实测拖动后再停在硬件层，
 *   POI/文字标点保持稳定，不再周期性消失。
 */
private class MapLayerController {
    private var view: WebView? = null
    private var dragging = false
    private var downX = 0f
    private var downY = 0f

    fun attach(target: WebView) {
        view = target
        val touchSlop = android.view.ViewConfiguration.get(target.context).scaledTouchSlop
        target.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    dragging = false
                    downX = event.x
                    downY = event.y
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (!dragging &&
                        (kotlin.math.abs(event.x - downX) > touchSlop ||
                            kotlin.math.abs(event.y - downY) > touchSlop)
                    ) {
                        dragging = true
                        if (target.layerType != android.view.View.LAYER_TYPE_HARDWARE) {
                            target.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                        }
                    }
                }
            }
            false
        }
    }

    /** 地图瓦片加载完成后强制整帧重绘，避免硬件层只补画局部区域的观感。 */
    fun onMapBusy(busy: Boolean) {
        if (!busy) view?.postInvalidateOnAnimation()
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createMapWebView(
    context: android.content.Context,
    layerController: MapLayerController,
): WebView =
    WebView(context).apply {
        // 静息固定软件层，避开 HyperOS 4 + WebView 160 透明 canvas 标注层整层闪；
        // 只有确认发生拖动后才临时切硬件层，保证跟手。轻点/程序化相机不动硬件层，
        // 避免每次触摸都整屏闪一下。
        setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
        setBackgroundColor(AndroidColor.rgb(0xEE, 0xF1, 0xF5))
        isScrollContainer = false
        overScrollMode = android.view.View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        isLongClickable = false
        setOnLongClickListener { true }
        layerController.attach(this)

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            loadWithOverviewMode = false
            useWideViewPort = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = true
            setGeolocationEnabled(false)
        }
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
    }

private fun interceptMapAsset(view: WebView, uri: Uri): WebResourceResponse? {
    if (uri.host != MAP_HOST) return null
    val path = uri.path ?: return null
    if (!path.startsWith(MAP_ASSET_PREFIX)) return null

    val name = path.removePrefix(MAP_ASSET_PREFIX)
    if (name.isBlank() || name.contains("..") || name.startsWith('/')) {
        return emptyResponse()
    }

    return try {
        if (name == "android-map.html") {
            val html = view.context.assets.open("map/$name").bufferedReader().use { it.readText() }
                // URL 属性上下文用百分号编码，JS 字面量上下文用 jsString，两种不能混用。
                .replace("__AMAP_KEY_URL__", urlQueryValue(AmapRuntimeConfig.key))
                .replace("__AMAP_KEY__", jsString(AmapRuntimeConfig.key))
                .replace("__AMAP_SEC__", jsString(AmapRuntimeConfig.securityCode))
            WebResourceResponse(
                "text/html",
                "UTF-8",
                200,
                "OK",
                mapOf("Cache-Control" to "no-store", "Pragma" to "no-cache"),
                ByteArrayInputStream(html.toByteArray(Charsets.UTF_8)),
            )
        } else {
            val mime = when {
                name.endsWith(".js") -> "application/javascript"
                name.endsWith(".css") -> "text/css"
                name.endsWith(".svg") -> "image/svg+xml"
                name.endsWith(".png") -> "image/png"
                else -> "application/octet-stream"
            }
            WebResourceResponse(
                mime,
                "UTF-8",
                200,
                "OK",
                mapOf("Cache-Control" to "no-store", "Pragma" to "no-cache"),
                view.context.assets.open("map/$name"),
            )
        }
    } catch (_: Throwable) {
        emptyResponse()
    }
}

private fun emptyResponse(): WebResourceResponse =
    WebResourceResponse(
        "text/plain",
        "UTF-8",
        404,
        "Not Found",
        emptyMap<String, String>(),
        ByteArrayInputStream(ByteArray(0)),
    )

/**
 * 把值写成内联 <script> 里的 JS 字符串字面量。
 *
 * 除了常规转义，还必须转义 `<` / `>`：值里带 `</script>` 会直接结束内联脚本块，
 * 后面就能注入任意 JS（Key 是用户配置的字符串，不能假设它一定干净）。
 */
private fun jsString(value: String): String =
    value.replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("<", "\\u003c")
        .replace(">", "\\u003e")

/** URL query 里的值：只需要百分号编码（HTML 属性上下文由外层双引号保证）。 */
private fun urlQueryValue(value: String): String =
    java.net.URLEncoder.encode(value, "UTF-8")

private class RenderState {
    var trackFingerprint: String? = null
    var trackId: String? = null
    var pointCount: Int = -1
    var loop: Boolean = false
    var firstPoint: GeoPoint? = null
    var lastPoint: GeoPoint? = null

    var currentLocation: GeoPoint? = null
    var satellite: Boolean? = null
    var clickEnabled: Boolean? = null

    var lastCenteredTrackId: String? = null
    var lastCameraTarget: GeoPoint? = null

    var lastFollowPoint: GeoPoint? = null
    var lastFollowAtMs: Long = 0L
    /** 上一次取景用的可视带；变了就说明之前的取景作废，要重取。 */
    var lastBand: CameraBand? = null

    fun reset() {
        trackFingerprint = null
        trackId = null
        pointCount = -1
        loop = false
        firstPoint = null
        lastPoint = null
        currentLocation = null
        satellite = null
        clickEnabled = null
        lastCenteredTrackId = null
        lastCameraTarget = null
        lastFollowPoint = null
        lastFollowAtMs = 0L
        lastBand = null
    }
}

private fun renderTrack(
    webView: WebView,
    bridge: MapBridge,
    state: RenderState,
    track: Track,
    currentLocation: GeoPoint?,
    satelliteMap: Boolean,
    clickEnabled: Boolean,
) {
    val fingerprint = track.id + "|" + track.points.size + "|" + track.loop + "|" + track.points.hashCode()
    if (fingerprint != state.trackFingerprint) {
        val canAppend = track.id == state.trackId &&
            state.pointCount >= 0 &&
            track.points.size == state.pointCount + 1 &&
            track.loop == state.loop &&
            track.points.isNotEmpty() &&
            track.points.firstOrNull()?.toGeo() == state.firstPoint &&
            state.lastPoint != null &&
            track.points.getOrNull(track.points.size - 2)?.toGeo() == state.lastPoint

        if (canAppend) {
            bridge.sendTrackAppend(track.points.last().toGeo(), track.loop)
            state.pointCount = track.points.size
            state.lastPoint = track.points.last().toGeo()
        } else {
            if (track.id != state.trackId) {
                // 切路线时允许 cameraTarget 重新生效；同一个路线加点不重设镜头。
                state.lastCameraTarget = null
                state.lastCenteredTrackId = null
            }
            bridge.sendTrackReplace(track)
            state.trackId = track.id
            state.pointCount = track.points.size
            state.loop = track.loop
            state.firstPoint = track.points.firstOrNull()?.toGeo()
            state.lastPoint = track.points.lastOrNull()?.toGeo()
        }
        state.trackFingerprint = fingerprint
    }

    if (currentLocation != state.currentLocation) {
        bridge.sendCurrentPosition(currentLocation)
        state.currentLocation = currentLocation
    }

    if (satelliteMap != state.satellite) {
        bridge.setSatellite(satelliteMap)
        state.satellite = satelliteMap
    }

    if (clickEnabled != state.clickEnabled) {
        bridge.setClickEnabled(clickEnabled)
        state.clickEnabled = clickEnabled
    }
}

private fun renderCamera(
    bridge: MapBridge,
    state: RenderState,
    track: Track,
    cameraTarget: GeoPoint?,
    followTarget: GeoPoint?,
    band: CameraBand,
) {
    // 面板高度 / 地图尺寸变了（首帧面板还没量出来、面板展开收起、横竖屏切换），
    // 之前那次取景就不成立了——清掉「已居中」标记，按当前状态重新取一次。
    if (band != state.lastBand) {
        state.lastBand = band
        state.lastCenteredTrackId = null
        state.lastFollowPoint = null
    }
    val offsetDp = band.centerOffsetDp(CAMERA_POINT_BAND_FRACTION)
    val target = cameraTarget
    if (target != null && target != state.lastCameraTarget) {
        bridge.moveCamera(target, zoom = 16f, animate = true, offsetDp = offsetDp)
        state.lastCameraTarget = target
        state.lastCenteredTrackId = track.id
    } else if (target == null && track.points.isNotEmpty() && state.lastCenteredTrackId != track.id) {
        if (followTarget != null) {
            // 正在跟随模拟点时换路线（track.id 变了）只平移、不重设缩放：
            // 全览会强制改 zoom，模拟运行中就是一次缩放跳变（issue #133）。
            bridge.moveCamera(track.points.first().toGeo(), zoom = null, animate = false, offsetDp = offsetDp)
        } else {
            // 没有指定镜头点时做全览：整条路线装进可视带，而不是只把起点居中——
            // 只居中起点时，起点之后的路线会延伸到面板下面（实机反馈「路线被遮挡」）。
            bridge.fitCamera(padding = band.fitPaddingDp(CAMERA_FIT_GAP_DP))
        }
        state.lastCenteredTrackId = track.id
    }

    val follow = followTarget
    if (follow == null) {
        state.lastFollowPoint = null
        state.lastFollowAtMs = 0L
        return
    }
    val now = SystemClock.elapsedRealtime()
    val moved = state.lastFollowPoint?.let { Geo.distanceMeters(it, follow) } ?: Double.MAX_VALUE
    if (moved >= 2.0 || now - state.lastFollowAtMs >= 1000L) {
        bridge.moveCamera(follow, zoom = null, animate = false, offsetDp = offsetDp)
        state.lastFollowPoint = follow
        state.lastFollowAtMs = now
    }
}

@Composable
private fun LocateGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    // 高德/系统常见的定位图标是“准星”：外圈 + 四向刻度 + 实心中心。
    // Miuix 的 Location 图标是图钉，中间留白会透出按钮底色，看起来像莫名白点，这里统一画准星。
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f - 1.dp.toPx()
        val tick = 3.dp.toPx()
        val stroke = 1.4.dp.toPx()
        drawCircle(color = tint, radius = radius, center = center, style = Stroke(width = stroke))
        drawCircle(color = tint, radius = 2.2.dp.toPx(), center = center)
        drawLine(tint, Offset(center.x, 0f), Offset(center.x, tick), strokeWidth = stroke)
        drawLine(tint, Offset(center.x, size.height - tick), Offset(center.x, size.height), strokeWidth = stroke)
        drawLine(tint, Offset(0f, center.y), Offset(tick, center.y), strokeWidth = stroke)
        drawLine(tint, Offset(size.width - tick, center.y), Offset(size.width, center.y), strokeWidth = stroke)
    }
}

@Composable
private fun MapLocateControl(
    uiTheme: AppUiTheme,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (uiTheme) {
        AppUiTheme.MIUIX -> MiuixGlassPanel(
            modifier = modifier.width(46.dp),
            cornerRadius = 23.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onClick,
                    modifier = Modifier.size(46.dp),
                ) {
                    LocateGlyph(
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        AppUiTheme.COUI -> Box(
            modifier = modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(CouiTheme.colorScheme.surface)
                .border(1.dp, CouiTheme.colorScheme.outlineVariant, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            LocateGlyph(
                tint = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }

        AppUiTheme.MD3E -> FilledTonalIconButton(
            onClick = onClick,
            modifier = modifier.size(46.dp),
            shape = CircleShape,
        ) {
            M3Icon(
                imageVector = Icons.Filled.MyLocation,
                contentDescription = "回到当前位置",
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MiuixMapToast(
    text: String,
    modifier: Modifier = Modifier,
) {
    // HyperOS / MIUIX 的系统 toast 是深色半透明胶囊，宽度随文案收缩；
    // 不能用 Miuix Snackbar 的默认全宽 Material 条，否则和 Miuix 页面完全不是一套。
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xF2292929))
            .padding(horizontal = 20.dp, vertical = 11.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun CouiMapNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(CouiTheme.colorScheme.surface)
            .border(1.dp, CouiTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        M3Icon(
            imageVector = CouiIcons.Filled.Location,
            contentDescription = null,
            tint = CouiTheme.colorScheme.accent,
            modifier = Modifier.size(16.dp),
        )
        CouiText(
            text = text,
            kind = CouiTextKind.ItemSummary,
            color = CouiTheme.colorScheme.onSurface,
            maxLines = 2,
        )
    }
}

private fun lastKnownLocation(context: Context): GeoPoint? {
    val granted = context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED ||
        context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    if (!granted) return null
    return try {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val candidates = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider ->
                runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            }
        val best = candidates.maxByOrNull { it.time } ?: return null
        // LocationManager 给的是 WGS-84，交给 moveCamera 统一转 GCJ-02。
        GeoPoint(best.latitude, best.longitude)
    } catch (_: SecurityException) {
        null
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun CouiMapErrorSheet(
    error: String,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
) {
    val visible = remember(error) { mutableStateOf(true) }
    CouiActionSheet(
        visible = visible,
        title = "地图加载失败",
        confirmLabel = "导入高德 Key",
        onConfirm = {
            visible.value = false
            onDismiss()
            onImport()
        },
        content = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CouiText(
                    text = error,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                val currentKey = AmapRuntimeConfig.key
                if (currentKey.isNotBlank()) {
                    CouiText(
                        text = "当前 Web Key 尾号 ${currentKey.takeLast(4)} · " +
                            if (AmapRuntimeConfig.hasSecurityCode()) {
                                "securityJsCode 已配置"
                            } else {
                                "securityJsCode 缺失"
                            },
                        kind = CouiTextKind.ItemSummary,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun M3eMapErrorSheet(
    error: String,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
) {
    val sheetState = rememberM3ModalBottomSheetState(skipPartiallyExpanded = true)
    M3ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { M3BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            M3Text(
                text = "地图加载失败",
                style = MaterialTheme.typography.titleLarge,
            )
            M3Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val currentKey = AmapRuntimeConfig.key
            if (currentKey.isNotBlank()) {
                M3Text(
                    text = "当前 Web Key 尾号 ${currentKey.takeLast(4)} · " +
                        if (AmapRuntimeConfig.hasSecurityCode()) {
                            "securityJsCode 已配置"
                        } else {
                            "securityJsCode 缺失"
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            M3Button(
                onClick = onImport,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                M3Text("导入高德 Key")
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun MiuixMapErrorSheet(
    error: String,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
) {
    OverlayBottomSheet(
        show = true,
        title = "地图加载失败",
        onDismissRequest = onDismiss,
        onDismissFinished = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = error,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            val currentKey = AmapRuntimeConfig.key
            if (currentKey.isNotBlank()) {
                Text(
                    text = "当前 Web Key 尾号 ${currentKey.takeLast(4)} · " +
                        if (AmapRuntimeConfig.hasSecurityCode()) {
                            "securityJsCode 已配置"
                        } else {
                            "securityJsCode 缺失"
                        },
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
            MiuixButton(
                onClick = onImport,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("导入高德 Key")
            }
        }
    }
}

@Composable
private fun MiuixMapZoomControl(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    darkMap: Boolean,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MiuixGlassPanel(
        modifier = modifier.width(46.dp),
        cornerRadius = 23.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.size(46.dp),
            ) {
                // 图标表达「当前是哪种地图」：浅色地图=太阳，深色地图=月亮。
                // 旧实现两种状态都用 Miuix 的 DisplayBrightness（太阳），深色下还把它染成 primary，
                // 于是不管切到哪一边都是同一个浅色小太阳，看不出当前状态，也没法判断点下去会变成什么。
                Icon(
                    imageVector = if (darkMap) {
                        Icons.Outlined.DarkMode
                    } else {
                        Icons.Outlined.LightMode
                    },
                    contentDescription = if (darkMap) "当前深色地图，切换为浅色地图" else "当前浅色地图，切换为深色地图",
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

private const val MAP_PREFS = "ghostrun_mock"
// 新 key：只记录用户手动切过的结果。旧 map_dark_style 是早期实现的全局值，故意不再读取，
// 否则升级后它会继续压住 themeMode，自动明暗永远不生效。
private const val MAP_DARK_KEY = "map_dark_manual"

/** 手动覆盖地图明暗；null 表示跟随 App / 系统的自动明暗。 */
private object MapDarkPreference {
    fun read(context: android.content.Context): Boolean? {
        val prefs = context.getSharedPreferences(MAP_PREFS, android.content.Context.MODE_PRIVATE)
        return if (prefs.contains(MAP_DARK_KEY)) prefs.getBoolean(MAP_DARK_KEY, false) else null
    }

    fun write(context: android.content.Context, dark: Boolean) {
        context.getSharedPreferences(MAP_PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .putBoolean(MAP_DARK_KEY, dark)
            .apply()
    }
}

private class MapBridge(
    private val webView: WebView,
    private val onReady: () -> Unit,
    private val onMapClick: (GeoPoint) -> Unit,
    private val onUserInteract: () -> Unit,
    private val onMapBusyCallback: (Boolean) -> Unit,
    private val onErrorCallback: (String, String) -> Unit,
    private val onKeyCheckedCallback: (Boolean, String) -> Unit,
    private val onCenterMoved: (GeoPoint) -> Unit,
    private val onFreehandComplete: (List<GeoPoint>) -> Unit,
    initialDark: Boolean = false,
) : MapSearchHandle {
    private var dark: Boolean = initialDark
    private val mainHandler = Handler(Looper.getMainLooper())
    private val seq = AtomicInteger(0)
    private val searchSeq = AtomicInteger(0)
    private val searches = ConcurrentHashMap<Int, (GeoPoint?, String?) -> Unit>()
    private val placeSearches = ConcurrentHashMap<Int, (List<MapPlaceResult>?, String?) -> Unit>()
    private var initialized = false
    private var disposed = false

    fun sendInit() {
        if (initialized || disposed) return
        initialized = true
        dispatch(
            "map.init",
            JSONObject()
                .put("viewMode", "2D")
                .put("zoom", 16)
                .put("style", if (dark) "amap://styles/dark" else "amap://styles/normal"),
        )
    }

    /** WebView 进程恢复/重新加载后，JS 侧状态是全新的，Kotlin 侧也要重放一次初始化与整条路线。 */
    fun resetForReload() {
        if (disposed) return
        initialized = false
    }

    fun sendTrackReplace(track: Track) {
        val points = JSONArray()
        track.points.forEach { p ->
            // Track 持久化的是 WGS-84，高德底图是 GCJ-02。这里是唯一出境口，
            // 必须逐点转换，否则路线会整体偏移几百米（小米运动健康里显示正常，
            // 正是因为它的地图按 GCJ-02 绘制）。
            val display = CoordTransform.wgs84ToGcj02(p.toGeo())
            points.put(
                JSONArray()
                    .put(display.lat)
                    .put(display.lng)
                    .put(display.alt),
            )
        }
        dispatch(
            "track.replace",
            JSONObject()
                .put("id", track.id)
                .put("loop", track.loop)
                .put("points", points),
        )
    }

    fun sendTrackAppend(point: GeoPoint, loop: Boolean) {
        val display = CoordTransform.wgs84ToGcj02(point)
        dispatch(
            "track.append",
            JSONObject()
                .put("point", JSONArray().put(display.lat).put(display.lng).put(display.alt))
                .put("loop", loop),
        )
    }

    fun sendCurrentPosition(point: GeoPoint?) {
        dispatch(
            "position.update",
            JSONObject().put(
                "point",
                point?.let { p ->
                    val display = CoordTransform.wgs84ToGcj02(p)
                    JSONArray().put(display.lat).put(display.lng).put(display.alt)
                } ?: JSONObject.NULL,
            ),
        )
    }

    fun setSatellite(enabled: Boolean) {
        dispatch("layer.set", JSONObject().put("satellite", enabled))
    }

    fun setDark(enabled: Boolean) {
        if (dark == enabled) return
        dark = enabled
        dispatch(
            "theme.set",
            JSONObject().put("style", if (enabled) "amap://styles/dark" else "amap://styles/normal"),
        )
    }

    fun setClickEnabled(enabled: Boolean) {
        dispatch("interaction.set", JSONObject().put("click", enabled))
    }

    /** 显示 / 移动 / 清除场地中心手柄；坐标在出口处转 GCJ-02（与路线一致）。 */
    fun setCenterHandle(point: GeoPoint?) {
        val payload = JSONObject()
        if (point == null) {
            payload.put("point", JSONObject.NULL)
        } else {
            val display = CoordTransform.wgs84ToGcj02(point)
            payload.put("point", JSONArray().put(display.lat).put(display.lng))
        }
        dispatch("track.centerHandle", payload)
    }

    /** 开 / 关手绘模式；关闭时 JS 会把最后一条未完成的笔画直接提交。 */
    fun setFreehandMode(enabled: Boolean) {
        dispatch("draw.mode", JSONObject().put("enabled", enabled))
    }

    /**
     * 移动相机。[offsetDp] 是底部面板遮挡的高度（dp = WebView 里的 CSS px），
     * 传出去后 JS 会把相机中心南移这段距离，让目标点上抬到面板上方。
     */
    fun moveCamera(center: GeoPoint, zoom: Float?, animate: Boolean, offsetDp: Float = 0f) {
        val display = CoordTransform.wgs84ToGcj02(center)
        val payload = JSONObject()
            .put("center", JSONArray().put(display.lat).put(display.lng))
            .put("animate", animate)
        if (zoom != null) payload.put("zoom", zoom)
        if (offsetDp > 0f) payload.put("offsetPx", offsetDp.toDouble())
        dispatch("camera.move", payload)
    }

    /** 全览：把整条路线装进可视带。[padding] 顺序 [top, right, bottom, left]，单位 dp（= JS 的 CSS px）。 */
    fun fitCamera(padding: List<Int>) {
        dispatch(
            "camera.fit",
            JSONObject().put("padding", JSONArray(padding)),
        )
    }

    fun zoomBy(delta: Int) {
        dispatch("camera.zoom", JSONObject().put("delta", delta))
    }

    fun notifyViewportChanged() {
        if (disposed) return
        dispatch("map.resize", JSONObject())
    }

    override fun search(query: String, onResult: (GeoPoint?, String?) -> Unit): Boolean {
        if (disposed) return false
        val requestId = searchSeq.incrementAndGet()
        searches[requestId] = onResult
        dispatch(
            "search.geocode",
            JSONObject()
                .put("requestId", requestId)
                .put("address", query),
        )
        mainHandler.postDelayed({
            val cb = searches.remove(requestId) ?: return@postDelayed
            cb(null, "搜索超时，请检查网络或地图是否加载完成")
        }, 8000)
        return true
    }

    override fun searchPlaces(
        query: String,
        onResult: (List<MapPlaceResult>?, String?) -> Unit,
    ): Boolean {
        if (disposed) return false
        val requestId = searchSeq.incrementAndGet()
        placeSearches[requestId] = onResult
        dispatch(
            "search.places",
            JSONObject()
                .put("requestId", requestId)
                .put("query", query),
        )
        mainHandler.postDelayed({
            val cb = placeSearches.remove(requestId) ?: return@postDelayed
            cb(null, "搜索超时，请检查网络或地图是否加载完成")
        }, 8000)
        return true
    }

    private fun dispatch(cmd: String, payload: JSONObject) {
        if (disposed) return
        val run: () -> Unit = {
            if (!disposed) {
                val frame = JSONObject()
                    .put("v", 1)
                    .put("seq", seq.incrementAndGet())
                    .put("cmd", cmd)
                    .put("payload", payload)
                val js =
                    "window.GhostRunMap && window.GhostRunMap.dispatch(${JSONObject.quote(frame.toString())});"
                webView.evaluateJavascript(js, null)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run() else mainHandler.post(run)
    }

    @JavascriptInterface
    fun onReady(payload: String) {
        mainHandler.post { if (!disposed) onReady() }
    }

    @JavascriptInterface
    fun onMapClick(lat: Double, lng: Double) {
        mainHandler.post {
            if (!disposed) onMapClick(GeoPoint(lat, lng))
        }
    }

    /** 中心手柄拖动结束（GCJ-02）→ 转回 WGS-84 交给上层。 */
    @JavascriptInterface
    fun onTrackCenterMoved(lat: Double, lng: Double) {
        mainHandler.post {
            if (!disposed) onCenterMoved(CoordTransform.gcj02ToWgs84(GeoPoint(lat, lng)))
        }
    }

    /** 手绘结束：JS 回传整条笔画（GCJ-02 `[lat,lng]` 数组），逐点转回 WGS-84。 */
    @JavascriptInterface
    fun onFreehandPath(pathJson: String) {
        val points = runCatching {
            val array = JSONArray(pathJson)
            buildList {
                for (i in 0 until array.length()) {
                    val pair = array.optJSONArray(i) ?: continue
                    val lat = pair.optDouble(0, Double.NaN)
                    val lng = pair.optDouble(1, Double.NaN)
                    if (!lat.isFinite() || !lng.isFinite()) continue
                    add(CoordTransform.gcj02ToWgs84(GeoPoint(lat, lng)))
                }
            }
        }.getOrElse { emptyList() }
        if (points.size < 2) return
        mainHandler.post {
            if (!disposed) onFreehandComplete(points)
        }
    }

    @JavascriptInterface
    fun onUserInteract() {
        mainHandler.post { if (!disposed) onUserInteract() }
    }

    @JavascriptInterface
    fun onMapBusy(busy: Boolean) {
        mainHandler.post { if (!disposed) onMapBusyCallback(busy) }
    }

    @JavascriptInterface
    fun onError(code: String, message: String) {
        mainHandler.post { if (!disposed) onErrorCallback(code, message) }
    }

    /** 高德 Key 真实校验结果：JS 侧用一次地理编码请求探测后回调。 */
    @JavascriptInterface
    fun onKeyChecked(ok: Boolean, message: String) {
        mainHandler.post { if (!disposed) onKeyCheckedCallback(ok, message) }
    }

    @JavascriptInterface
    fun onFrameAck(seq: Int) {
        // 当前只用于诊断；地图命令不依赖 ack。
    }

    @JavascriptInterface
    fun onDiagnostics(json: String) {
        // 留作设置页诊断；当前不写入日志，避免泄露 Key/路径。
    }

    @JavascriptInterface
    fun onSearchResult(requestId: Int, lat: Double, lng: Double, note: String, error: String) {
        mainHandler.post {
            val cb = searches.remove(requestId) ?: return@post
            if (error.isNotBlank()) {
                cb(null, error)
            } else {
                val wgs = CoordTransform.gcj02ToWgs84(GeoPoint(lat, lng))
                cb(wgs, note.ifBlank { "已定位" })
            }
        }
    }

    @JavascriptInterface
    fun onSearchResults(requestId: Int, itemsJson: String, error: String) {
        mainHandler.post {
            val cb = placeSearches.remove(requestId) ?: return@post
            if (error.isNotBlank()) {
                cb(null, error)
                return@post
            }
            val results = runCatching {
                val items = JSONArray(itemsJson)
                buildList {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val lat = item.optDouble("lat", Double.NaN)
                        val lng = item.optDouble("lng", Double.NaN)
                        if (!lat.isFinite() || !lng.isFinite()) continue
                        add(
                            MapPlaceResult(
                                name = item.optString("name").ifBlank { "未命名地点" },
                                address = item.optString("address"),
                                // 高德返回 GCJ-02；路线/相机一律用 WGS-84。
                                point = CoordTransform.gcj02ToWgs84(GeoPoint(lat, lng)),
                            ),
                        )
                    }
                }
            }.getOrElse { emptyList() }
            cb(results, null)
        }
    }

    fun dispose() {
        disposed = true
        searches.clear()
        placeSearches.clear()
        MapSearchBus.unregister(this)
    }
}

internal interface MapSearchHandle {
    fun search(query: String, onResult: (GeoPoint?, String?) -> Unit): Boolean
    fun searchPlaces(query: String, onResult: (List<MapPlaceResult>?, String?) -> Unit): Boolean
}

internal object MapSearchBus {
    private val current = AtomicReference<MapSearchHandle?>(null)

    fun register(handle: MapSearchHandle) {
        current.set(handle)
    }

    fun unregister(handle: MapSearchHandle) {
        current.compareAndSet(handle, null)
    }

    fun search(query: String, onResult: (GeoPoint?, String?) -> Unit): Boolean {
        val handle = current.get() ?: return false
        return handle.search(query, onResult)
    }

    fun searchPlaces(
        query: String,
        onResult: (List<MapPlaceResult>?, String?) -> Unit,
    ): Boolean {
        val handle = current.get() ?: return false
        return handle.searchPlaces(query, onResult)
    }
}


