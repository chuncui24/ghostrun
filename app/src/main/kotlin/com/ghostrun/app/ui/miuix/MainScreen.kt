package com.ghostrun.app.ui.miuix

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimulationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.anim.SinOutEasing
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private sealed interface MiuixRoute {
    val rank: Int
    val isDetail: Boolean

    data class TopTab(val index: Int) : MiuixRoute {
        override val rank: Int get() = index
        override val isDetail: Boolean get() = false
    }

    data object PermissionGuide : MiuixRoute {
        override val rank: Int get() = 10
        override val isDetail: Boolean get() = true
    }

    data object RouteEditor : MiuixRoute {
        override val rank: Int get() = 11
        override val isDetail: Boolean get() = true
    }

    data object Simulate : MiuixRoute {
        override val rank: Int get() = 12
        override val isDetail: Boolean get() = true
    }

    data object RouteRecord : MiuixRoute {
        override val rank: Int get() = 13
        override val isDetail: Boolean get() = true
    }
}

/**
 * Miuix flavor 主壳。
 *
 * 页面层级：
 * - 首页：只读自检状态；「权限引导」进入二级页面；
 * - 路径：一级列表 -> 二级编辑 / 二级模拟（全屏地图 + 悬浮控件）；
 * - 设置：心率模拟、安全配速、GNSS 噪声与主题外观。
 *
 * 关键：
 * - 路径编辑页、模拟页和权限引导页隐藏底部导航，把整屏留给地图/内容；
 * - 退出模拟页即自动停止模拟；
 * - 全页接入切换动画与 Android 预测性返回（Predictive Back）跟手缩放预览。
 */
@Composable
fun MainScreen(
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    track: Track,
    tracks: List<Track> = emptyList(),
    activeTrackId: String? = null,
    config: SimulationConfig,
    running: Boolean,
    paused: Boolean = false,
    distanceMeters: Double,
    stepCount: Long,
    cadenceSpm: Double,
    loopIndex: Int,
    heartRateBpm: Int = 0,
    speedHistory: List<Double> = emptyList(),
    heartRateStrategy: HeartRateStrategy = HeartRateStrategy.SMART_PROTECT,
    lastEnabledMaxSpeedMps: Float = SettingsStore.DEFAULT_MAX_SPEED_MPS,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    uiTheme: AppUiTheme = AppUiTheme.MIUIX,
    showHomeDiagnostics: Boolean = true,
    useSatelliteMap: Boolean = false,
    wifiBlockMode: com.ghostrun.app.data.WifiBlockMode = com.ghostrun.app.data.WifiBlockMode.OFF,
    recordingState: TrackRecorderState = TrackRecorderState(),
    gpsProviderEnabled: Boolean = true,
    mockPermission: Boolean,
    currentLocation: GeoPoint? = null,
    onTrackPointAdd: (GeoPoint) -> Unit,
    onTrackClear: () -> Unit,
    onTrackToggleLoop: (Boolean) -> Unit,
    onTrackLoadSample: (GeoPoint) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onTrackPointDelete: (Int) -> Unit,
    onSelectTrack: (String) -> Unit = {},
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onDeleteTrack: (String) -> Unit = {},
    onCreateTrack: () -> Unit = {},
    onConfigChange: (SimulationConfig) -> Unit,
    onHeartRateStrategyChange: (HeartRateStrategy) -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    onUiThemeChange: (AppUiTheme) -> Unit = {},
    onShowHomeDiagnosticsChange: (Boolean) -> Unit = {},
    onUseSatelliteMapChange: (Boolean) -> Unit = {},
    onWifiBlockModeChange: (com.ghostrun.app.data.WifiBlockMode) -> Unit = {},
    onStart: () -> Unit,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onStop: () -> Unit,
    onPrepareRecording: () -> Unit = {},
    onStartRecording: () -> Unit = {},
    onPauseRecording: () -> Unit = {},
    onResumeRecording: () -> Unit = {},
    onResetRecording: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onSaveRecordedTrack: (Track) -> Unit = {},
    onRequestMockPermission: () -> Unit,
) {
    val context = LocalContext.current
    var environmentChecks by remember { mutableStateOf(listOf<EnvCheck>()) }
    val scope = rememberCoroutineScope()

    fun refreshChecks() {
        scope.launch {
            val checks = withContext(Dispatchers.IO) {
                EnvironmentChecker(context).checkAll()
            }
            withContext(Dispatchers.Main) {
                environmentChecks = checks
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshChecks()
    }

    var selectedPage by remember { mutableIntStateOf(0) }
    var pathStage by remember { mutableIntStateOf(0) }
    // 设置子页 stage 提升到主壳：MiuixSettingsScreen 内部持有它时，本壳的返回逻辑
    // 只看到 TopTab(2)，手势返回会把 selectedPage 置 0 直接回首页，而子页返回按钮
    // 却只把 stage 置 0 —— 两条返回路径层级不一致。提升后两条路径共用同一个状态。
    var settingsStage by remember { mutableIntStateOf(0) }
    var showPermissionGuide by remember { mutableStateOf(false) }
    var recordExitPromptTick by remember { mutableIntStateOf(0) }

    val colorSchemeMode = when (themeMode) {
        AppThemeMode.SYSTEM -> ColorSchemeMode.System
        AppThemeMode.LIGHT -> ColorSchemeMode.Light
        AppThemeMode.DARK -> ColorSchemeMode.Dark
    }
    val controller = remember(colorSchemeMode) { ThemeController(colorSchemeMode) }

    val currentRoute: MiuixRoute = when {
        showPermissionGuide -> MiuixRoute.PermissionGuide
        selectedPage == 1 && pathStage == 1 -> MiuixRoute.RouteEditor
        selectedPage == 1 && pathStage == 2 -> MiuixRoute.Simulate
        selectedPage == 1 && pathStage == 3 -> MiuixRoute.RouteRecord
        else -> MiuixRoute.TopTab(selectedPage)
    }
    val hideBottomBar = currentRoute.isDetail

    fun exitSimulation() {
        if (running || paused) {
            onStop()
        }
        pathStage = 0
    }

    fun exitRecording() {
        onStopRecording()
        pathStage = 0
    }

    fun selectTopTab(index: Int) {
        if (selectedPage == 1 && pathStage == 2 && (running || paused)) {
            onStop()
        }
        if (selectedPage == 1 && pathStage == 3) {
            onStopRecording()
        }
        selectedPage = index
        pathStage = 0
        // 原来 MiuixSettingsScreen 离开组合时 remember 状态会自动清零；
        // stage 提升到这里后必须显式重置，否则从设置子页切走再回来会直接落在子页。
        settingsStage = 0
        showPermissionGuide = false
    }

    fun performBack() {
        when (currentRoute) {
            MiuixRoute.PermissionGuide -> showPermissionGuide = false
            MiuixRoute.Simulate -> exitSimulation()
            MiuixRoute.RouteEditor -> pathStage = 0
            MiuixRoute.RouteRecord -> {
                val hasUnsavedRecording =
                    recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()
                if (hasUnsavedRecording) {
                    recordExitPromptTick++
                } else {
                    exitRecording()
                }
            }
            is MiuixRoute.TopTab -> {
                // 设置子页的顶层路由仍是 TopTab(2)，手势返回必须先退回设置主页，
                // 不能像普通 tab 那样直接回首页。这里与子页左上角按钮共用
                // settingsStage = 0，保证系统手势与点击返回是同一页面层级。
                if (currentRoute.index == 2 && settingsStage > 0) {
                    settingsStage = 0
                } else if (currentRoute.index != 0) {
                    selectedPage = 0
                }
            }
        }
    }

    // 预测性返回：非首页根节点时拦截，并随侧滑手势实时缩放预览，松手取消时弹性回位
    val canGoBack = currentRoute != MiuixRoute.TopTab(0)
    val backProgress = remember { Animatable(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    // 手势结束后（提交或取消）预览缩放要平滑归位。
    // 之前这里是 snapTo(0f)：提交返回的一瞬间，正在滑出的二级页会从 0.9x 猛跳回 1x，
    // 叠加上整幅位移看起来就是「画面抽一下」。
    LaunchedEffect(currentRoute) {
        if (backProgress.value > 0.001f) {
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(200, easing = SinOutEasing),
            )
        }
    }

    PredictiveBackHandler(enabled = canGoBack) { progress ->
        try {
            progress.collect { backEvent ->
                backSwipeEdge = backEvent.swipeEdge
                backProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            performBack()
            // 提交返回后必须复位预览进度：设置子页退回设置主页时顶层路由不变，
            // LaunchedEffect(currentRoute) 不会触发，残留的 progress 会让页面停在缩小+圆角状态。
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(200, easing = SinOutEasing),
            )
        } catch (_: CancellationException) {
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = folmeSpring(damping = 0.85f, response = 0.35f),
            )
        }
    }

    // 底栏收起进度：只驱动「绘制」的位移，不参与布局。
    //
    // 之前用 AnimatedVisibility 控制底栏，有个隐藏的时序耦合：
    //   Scaffold 是 SubcomposeLayout，contentPadding 的底部取的是 bottomBar 的「测量高度」。
    //   · 退出动画期间 slideOutVertically 只改绘制偏移，高度仍然是 H
    //     → 页面一直被挤在 H 以上，新页面看起来「要先等底栏收起」；
    //   · 动画结束的那一帧 AnimatedVisibility 把内容从组合里移除，高度从 H 突变成 0
    //     → 此时页面转场（260/240 ms）还没跑完，padding 一变整块重排，就是那下「突然往下收缩/跳动」。
    // 现在底栏始终留在组合里、高度恒定，只对绘制做位移动画，布局在转场期间完全稳定。
    val bottomBarProgress by animateFloatAsState(
        targetValue = if (hideBottomBar) 1f else 0f,
        animationSpec = tween(
            // 收起必须比页面推入（260 ms）先结束，否则两段动画会互相拖拽、看起来「底栏慢半拍」。
            durationMillis = if (hideBottomBar) 180 else 220,
            easing = SinOutEasing,
        ),
        label = "bottom_bar_progress",
    )

    MiuixTheme(controller = controller) {
        Scaffold(
            bottomBar = {
                // MIUIX 自带 OS4 悬浮底栏，不再自制胶囊。
                // §29 硬规则仍适用：这一层常驻组合、高度恒定，隐藏只靠 translationY。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .graphicsLayer {
                            translationY = size.height * bottomBarProgress
                        },
                ) {
                    FloatingNavigationBar {
                        FloatingNavigationBarItem(
                            selected = selectedPage == 0,
                            onClick = { selectTopTab(0) },
                            icon = Icons.Filled.Home,
                            label = "首页",
                        )
                        FloatingNavigationBarItem(
                            selected = selectedPage == 1,
                            onClick = { selectTopTab(1) },
                            icon = Icons.Filled.Map,
                            label = "路径",
                        )
                        FloatingNavigationBarItem(
                            selected = selectedPage == 2,
                            onClick = { selectTopTab(2) },
                            icon = Icons.Filled.Settings,
                            label = "设置",
                        )
                    }
                }
            },
        ) { paddingValues ->
            val layoutDirection = LocalLayoutDirection.current
            val density = LocalDensity.current
            // 底栏常驻组合，所以 Scaffold 给的底部值恒定 = 底栏高度（含导航栏安全区），不会再跳变。
            val bottomBarSpace = paddingValues.calculateBottomPadding()
            // 二级页没有底栏，只让出系统导航栏安全区（与改动前 Scaffold 在无 bottomBar 时的取值一致：
            // Scaffold 用的是 systemBars ∪ displayCutout，这里保持一致）。
            val systemBarInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
            val systemBarSpace = with(density) { systemBarInsets.getBottom(this).toDp() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MiuixTheme.colorScheme.background)
                    // 底部留白不再由外层统一施加：一级页要让位给底栏，二级页要铺到屏幕底部。
                    // 留白改到每个页面内部按「自己是不是二级页」决定，转场期间两页各自稳定。
                    .padding(
                        start = paddingValues.calculateStartPadding(layoutDirection),
                        top = paddingValues.calculateTopPadding(),
                        end = paddingValues.calculateEndPadding(layoutDirection),
                    ),
            ) {
                AnimatedContent(
                    targetState = currentRoute,
                    transitionSpec = { routeTransition(initialState, targetState) },
                    label = "miuix_page_transition",
                ) { route ->
                    // 只有「当前页」和「正在退出的二级页」跟随预测性返回手势缩放。
                    // 入场页必须保持 0：否则退场页在缩小、入场页也在缩小/变淡，两页都会透出对方。
                    val progress = if (
                        route == currentRoute || (route.isDetail && !currentRoute.isDetail)
                    ) {
                        backProgress.value
                    } else {
                        0f
                    }
                    val edgeSign = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    val previewShape = if (progress > 0.001f) {
                        RoundedCornerShape((28f * progress).dp)
                    } else {
                        RectangleShape
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // 页面自己必须是不透明的：转场时两页同时存在，
                            // 页面根布局若是透明的，下层页面的文字/卡片会直接透上来（「控件堆叠」）。
                            // 放在 graphicsLayer 之后，缩放与圆角裁剪才会带着背景一起走。
                            .graphicsLayer {
                                if (progress > 0.001f) {
                                    val scale = 1f - 0.10f * progress
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = edgeSign * progress * 36.dp.toPx()
                                    alpha = 1f - 0.08f * progress
                                    shape = previewShape
                                    clip = true
                                }
                            }
                            .background(MiuixTheme.colorScheme.background)
                            // 底部留白由「页面自己是不是二级页」决定，而不是由底栏当前的高度决定：
                            // 一级页让出底栏高度，二级页铺到屏幕底部（只留系统导航栏安全区）。
                            // 这两个值都是恒定的，转场期间页面高度不随底栏动画变化 → 不会重排/跳动。
                            .padding(
                                bottom = if (route.isDetail) systemBarSpace else bottomBarSpace,
                            ),
                    ) {
                        when (route) {
                            MiuixRoute.PermissionGuide -> MiuixPermissionGuideScreen(
                                checks = environmentChecks,
                                onBack = { showPermissionGuide = false },
                                onRequestLocation = onRequestPermission,
                                onRequestMock = onRequestMockPermission,
                            )

                            is MiuixRoute.TopTab -> when (route.index) {
                                0 -> MiuixHomeScreen(
                                    checks = environmentChecks,
                                    showDiagnostics = showHomeDiagnostics,
                                    onShowDiagnosticsChange = onShowHomeDiagnosticsChange,
                                    onRecheck = { refreshChecks() },
                                    onOpenPermissionGuide = { showPermissionGuide = true },
                                )

                                1 -> MiuixRouteListScreen(
                                    tracks = tracks,
                                    activeTrackId = activeTrackId,
                                    onCreateRoute = {
                                        onCreateTrack()
                                        pathStage = 1
                                    },
                                    onOpenRecord = {
                                        if (running || paused) {
                                            onStop()
                                        }
                                        pathStage = 3
                                    },
                                    onSelectTrack = onSelectTrack,
                                    onOpenEditor = { id ->
                                        onSelectTrack(id)
                                        pathStage = 1
                                    },
                                    onOpenSimulate = { id ->
                                        onSelectTrack(id)
                                        pathStage = 2
                                    },
                                    onRenameTrack = onRenameTrack,
                                    onDeleteTrack = onDeleteTrack,
                                )

                                else -> MiuixSettingsScreen(
                                    config = config,
                                    heartRateStrategy = heartRateStrategy,
                                    lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
                                    themeMode = themeMode,
                                    uiTheme = uiTheme,
                                    wifiBlockMode = wifiBlockMode,
                                    stage = settingsStage,
                                    onStageChange = { settingsStage = it },
                                    onOpenPermissionGuide = { showPermissionGuide = true },
                                    onConfigChange = onConfigChange,
                                    onHeartRateStrategyChange = onHeartRateStrategyChange,
                                    onThemeModeChange = onThemeModeChange,
                                    onUiThemeChange = onUiThemeChange,
                                    onWifiBlockModeChange = onWifiBlockModeChange,
                                )
                            }

                            MiuixRoute.RouteEditor -> MiuixRouteEditorScreen(
                                track = track,
                                satelliteMap = useSatelliteMap,
                                onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                                onBack = { pathStage = 0 },
                                onTrackPointAdd = onTrackPointAdd,
                                onTrackClear = onTrackClear,
                                onTrackToggleLoop = onTrackToggleLoop,
                                onTrackLoadSample = onTrackLoadSample,
                                onTrackReplace = onTrackReplace,
                                onSaveRoute = { pathStage = 0 },
                            )

                            MiuixRoute.Simulate -> MiuixSimulateScreen(
                                track = track,
                                config = config,
                                running = running,
                                paused = paused,
                                distanceMeters = distanceMeters,
                                stepCount = stepCount,
                                cadenceSpm = cadenceSpm,
                                loopIndex = loopIndex,
                                heartRateBpm = heartRateBpm,
                                speedHistory = speedHistory,
                                satelliteMap = useSatelliteMap,
                                mockPermission = mockPermission,
                                currentLocation = currentLocation,
                                onBack = ::exitSimulation,
                                onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                                onConfigChange = onConfigChange,
                                onStart = onStart,
                                onPause = onPause,
                                onResume = onResume,
                                onRequestMockPermission = onRequestMockPermission,
                            )

                            MiuixRoute.RouteRecord -> MiuixRouteRecordScreen(
                                recordingState = recordingState,
                                gpsProviderEnabled = gpsProviderEnabled,
                                permissionGranted = permissionGranted,
                                satelliteMap = useSatelliteMap,
                                exitPromptTick = recordExitPromptTick,
                                onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                                onRequestPermission = onRequestPermission,
                                onPrepareRecording = onPrepareRecording,
                                onStartRecording = onStartRecording,
                                onPauseRecording = onPauseRecording,
                                onResumeRecording = onResumeRecording,
                                onResetRecording = onResetRecording,
                                onSaveTrack = { recordedTrack, goToEditor ->
                                    onSaveRecordedTrack(recordedTrack)
                                    pathStage = if (goToEditor) 1 else 0
                                },
                                onDiscardAndBack = ::exitRecording,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 全屏页面转场。
 *
 * 2026-12-05 修复「返回动画控件堆叠」后定下的硬规则，改动前先读：
 *
 * 1. **禁止任何跨页 alpha 过渡**（fadeIn / fadeOut）。
 *    这些页面都是 fillMaxSize 的全屏页面，一旦中间出现 alpha < 1 的帧，
 *    上层页面的文字就会半透明、把下层页面的文字透上来，视觉上就是两套 UI 叠在一起。
 *    原有的写法恰好是「入场页 fadeIn(0 -> 1) + 退场页 fadeOut(1 -> 0)」，
 *    动画速度被调慢后整段都是双层半透明，这就是录屏里那团「堆叠」。
 *
 * 2. **按「谁盖住谁」定 zIndex，不靠先后顺序碰运气**：
 *    - 进入二级页：二级页整幅推入并盖住父页 -> targetContentZIndex = 1f
 *    - 从二级页返回：二级页在上面滑走、父页在下面回位 -> targetContentZIndex = -1f
 *    两页 zIndex 都为 0 时绘制顺序不确定，返回动画会随帧抖动。
 *
 * 3. **只用位移建立层次**：盖住观众的那一页整幅移动，被盖住的那一页只做 1/4 视差。
 *    这样屏幕上任意时刻都是两块互不重叠的画面（左新右旧 / 左旧右新）。
 */
private fun routeTransition(initial: MiuixRoute, target: MiuixRoute): ContentTransform {
    return when {
        // 一级页 -> 二级页：二级页从右侧整幅推入，父页让出 1/4 屏做视差
        !initial.isDetail && target.isDetail -> {
            val enter = slideInHorizontally(
                animationSpec = tween(260, easing = SinOutEasing),
            ) { it }
            val exit = slideOutHorizontally(
                animationSpec = tween(260, easing = SinOutEasing),
            ) { -(it / 4) }
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = 1f,
                sizeTransform = null,
            )
        }

        // 二级页 -> 一级页（返回）：二级页整幅滑出屏外，父页从 -1/4 视差回位。
        // 二级页压在上面（zIndex 靠 targetContentZIndex = -1f 把父页压到下层），
        // 父页是在二级页让出的空隙里「露出来」的，而不是两页一起半透明。
        initial.isDetail && !target.isDetail -> {
            val enter = slideInHorizontally(
                animationSpec = tween(240, easing = SinOutEasing),
            ) { -(it / 4) }
            val exit = slideOutHorizontally(
                animationSpec = tween(240, easing = SinOutEasing),
            ) { it }
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = -1f,
                sizeTransform = null,
            )
        }

        // 一级 tab 之间：新页整幅盖上来、旧页反向小幅让位，纯位移、无淡入淡出。
        // 两页都不透明且新页在上层，所以重叠区域只会被完整盖住，不会透出下层文字。
        else -> {
            val forward = target.rank >= initial.rank
            val enter = slideInHorizontally(
                animationSpec = tween(200, easing = SinOutEasing),
            ) { if (forward) (it * 0.14f).toInt() else -(it * 0.14f).toInt() }
            val exit = slideOutHorizontally(
                animationSpec = tween(200, easing = SinOutEasing),
            ) { if (forward) -(it * 0.14f).toInt() else (it * 0.14f).toInt() }
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = 1f,
                sizeTransform = null,
            )
        }
    }
}
