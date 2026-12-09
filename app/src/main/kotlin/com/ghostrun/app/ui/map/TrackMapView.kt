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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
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
) {
    val context = LocalContext.current
    val uiTheme = remember(context) { SettingsStore(context).uiTheme }
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnMapClick = rememberUpdatedState(onMapClick)
    val latestOnUserInteract = rememberUpdatedState(onUserInteract)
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
        if (!AmapRuntimeConfig.isComplete()) {
            error = "未配置有效的高德 Web Key / 安全密钥（均应为 32 位十六进制），点下方按钮导入。"
        }
    }
    // 有 Key 也可能因为网络/DNS/域名白名单卡住，不能让用户继续面对无提示白底。
    LaunchedEffect(ready, error) {
        if (!ready && error == null) {
            delay(15_000)
            if (!ready && error == null) {
                error = "地图初始化超时：请检查网络、Web Key 是否有域名白名单，或安全密钥是否匹配。"
            }
        }
    }
    val renderState = remember(webView) { RenderState() }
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
        )
    }

    LaunchedEffect(bridge, ready, mapDark) {
        if (ready) bridge.setDark(mapDark)
    }
    val scope = rememberCoroutineScope()
    val m3Snackbar = remember { M3SnackbarHostState() }
    var miuixNotice by remember { mutableStateOf<String?>(null) }
    var couiNotice by remember { mutableStateOf<String?>(null) }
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
    fun locateHere() {
        val point = currentLocation ?: lastKnownLocation(context)
        if (point != null) {
            bridge.moveCamera(point, zoom = 16f, animate = true)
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
                    "地图渲染进程崩溃（WebGL/GPU 不兼容），正在重建地图…"
                } else {
                    "地图渲染进程被系统回收，正在重建地图…"
                }
                val didCrash = detail.didCrash()
                // 必须等本次回调返回后再销毁/重建，不能在回调里直接 removeView。
                view.post {
                    rendererCrashCount += 1
                    if (rendererCrashCount >= 2) {
                        rendererFatal = if (didCrash) {
                            "地图渲染进程连续崩溃（WebGL/GPU 不兼容），已停止重建 WebView。请更新系统 WebView 或改用其他主题后重试。"
                        } else {
                            "地图渲染进程连续被系统回收，已停止重建 WebView。请返回重进。"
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

    Box(modifier = modifier) {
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
                        renderCamera(bridge, renderState, track, cameraTarget, followTarget)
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
                        .padding(bottom = 360.dp, start = 32.dp, end = 32.dp),
                )
            }

            AppUiTheme.MD3E -> M3SnackbarHost(
                hostState = m3Snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 360.dp, start = 24.dp, end = 24.dp),
            )

            AppUiTheme.COUI -> couiNotice?.let { message ->
                CouiMapNotice(
                    text = message,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 340.dp, start = 24.dp, end = 24.dp),
                )
            }
        }

        if (error != null) {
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
                text = "地图页无法创建 WebView。请安装或更新「Android System WebView」后重试。" +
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
            "系统 WebView 版本过低（Chromium $major，至少需要 70），请更新 Android System WebView 后重试。"
        } else {
            null
        }
    }
} catch (t: Throwable) {
    "读取系统 WebView 版本失败：${t.javaClass.simpleName}: ${t.message.orEmpty()}"
}

/**
 * 控制 WebView 的渲染层：
 * - 静息用软件层，避开 HyperOS 4 + WebView 160 上高德 canvas 标注层整层闪；
 * - 用户拖动（超过 touchSlop）时切硬件层保证跟手；
 * - 松手后不立刻切回软件层，而是等 JS 报告地图 `complete`（新瓦片加载完）再切，
 *   避免「滑完地图正在加载新区块时切软件层」造成的二次卡顿。
 */
private class MapLayerController {
    private var view: WebView? = null
    private var dragging = false
    private var mapBusy = false
    private var downX = 0f
    private var downY = 0f
    private var pendingRestore: Runnable? = null

    fun attach(target: WebView) {
        view = target
        val touchSlop = android.view.ViewConfiguration.get(target.context).scaledTouchSlop
        target.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    cancelPendingRestore()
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
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    scheduleRestore(700L)
                }
            }
            false
        }
        target.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) = Unit
            override fun onViewDetachedFromWindow(v: android.view.View) {
                cancelPendingRestore()
            }
        })
    }

    /** JS 侧 movestart/zoomstart 置 true，complete（瓦片加载完）置 false。 */
    fun onMapBusy(busy: Boolean) {
        mapBusy = busy
        if (busy) {
            cancelPendingRestore()
        } else if (!dragging) {
            scheduleRestore(500L)
        }
    }

    private fun scheduleRestore(delayMs: Long) {
        val target = view ?: return
        if (dragging || mapBusy) return
        if (target.layerType == android.view.View.LAYER_TYPE_SOFTWARE) return
        cancelPendingRestore()
        val restore = Runnable {
            if (view === target && target.layerType != android.view.View.LAYER_TYPE_SOFTWARE) {
                target.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
            }
        }
        pendingRestore = restore
        target.postDelayed(restore, delayMs)
    }

    private fun cancelPendingRestore() {
        val target = view ?: return
        pendingRestore?.let { target.removeCallbacks(it) }
        pendingRestore = null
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

private fun jsString(value: String): String =
    value.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\r", "\\r")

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
) {
    val target = cameraTarget
    if (target != null && target != state.lastCameraTarget) {
        bridge.moveCamera(target, zoom = 16f, animate = true)
        state.lastCameraTarget = target
        state.lastCenteredTrackId = track.id
    } else if (target == null && track.points.isNotEmpty() && state.lastCenteredTrackId != track.id) {
        bridge.moveCamera(track.points.first().toGeo(), zoom = 16f, animate = false)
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
        bridge.moveCamera(follow, zoom = null, animate = false)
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
                Icon(
                    imageVector = MiuixIcons.Symbol.DisplayBrightness.toImageVector(),
                    contentDescription = if (darkMap) "切换为浅色地图" else "切换为深色地图",
                    tint = if (darkMap) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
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

    fun moveCamera(center: GeoPoint, zoom: Float?, animate: Boolean) {
        val display = CoordTransform.wgs84ToGcj02(center)
        val payload = JSONObject()
            .put("center", JSONArray().put(display.lat).put(display.lng))
            .put("animate", animate)
        if (zoom != null) payload.put("zoom", zoom)
        dispatch("camera.move", payload)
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



