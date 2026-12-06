package com.ghostrun.app.ui.miuix

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FiberManualRecord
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalContext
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
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import androidx.compose.runtime.derivedStateOf

/**
 * 页面路由。
 *
 * [rank] 决定前后方向：rank 变大 = 进二级页（新页从右侧推入），变小 = 返回。
 */
private sealed interface MiuixRoute {
    val rank: Int

    /** 二级页：隐藏悬浮底栏，返回手势可以预览目标页。 */
    val isDetail: Boolean

    data class TopTab(val index: Int) : MiuixRoute {
        override val rank: Int get() = index
        override val isDetail: Boolean get() = false
    }

    data class SettingsPage(val stage: Int) : MiuixRoute {
        override val rank: Int get() = 10 + stage
        override val isDetail: Boolean get() = true
    }

    data object PermissionGuide : MiuixRoute {
        override val rank: Int get() = 30
        override val isDetail: Boolean get() = true
    }

    data object RouteEditor : MiuixRoute {
        override val rank: Int get() = 31
        override val isDetail: Boolean get() = true
    }

    data object Simulate : MiuixRoute {
        override val rank: Int get() = 32
        override val isDetail: Boolean get() = true
    }

    data object RouteRecord : MiuixRoute {
        override val rank: Int get() = 33
        override val isDetail: Boolean get() = true
    }
}

/** 返回目标：预测返回手势要把它渲染在当前页下面（Miuix 官方标准做法）。 */
private fun MiuixRoute.parentRoute(): MiuixRoute? = when (this) {
    is MiuixRoute.TopTab -> if (index != 0) MiuixRoute.TopTab(0) else null
    is MiuixRoute.SettingsPage -> MiuixRoute.TopTab(2)
    MiuixRoute.PermissionGuide -> MiuixRoute.TopTab(0)
    MiuixRoute.RouteEditor, MiuixRoute.Simulate, MiuixRoute.RouteRecord -> MiuixRoute.TopTab(1)
}

private fun miuixSettingsStageTitle(stage: Int): String = when (stage) {
    1 -> "配速"
    2 -> "心率"
    3 -> "GNSS 仿真噪声"
    4 -> "反检测（WiFi）"
    5 -> "外观"
    6 -> "关于"
    else -> "设置"
}

/**
 * Miuix flavor 主壳。
 *
 * 2026-12-06 第三轮（对齐 Miuix 官方 `NavTransitions.MiuixDefault` + 用户实机反馈）：
 *
 * 1. **标题栏属于页面自己**：每个页面是 `Column { TopAppBar / SmallTopAppBar; 内容 }`。
 *    转场时标题栏跟着页面一起滑，不会出现「新页标题瞬间顶掉旧页大标题」的跳变。
 * 2. **内容穿透到底栏下面**：外层不再给底部留白，页面自己给滚动内容加底部 padding，
 *    列表可以滑到悬浮胶囊底下（HyperOS 的做法），不会出现一条被截断的白带。
 * 3. **预测返回按官方标准**：手势中把「返回目标页」渲染在当前页下面（视差 -25% 宽、alpha 0.9、
 *    压一层 55% 暗色遮罩），当前页整幅右移 + 28dp 圆角裁剪；松手取消弹性回位，提交直接落位。
 * 4. 转场只做位移，不做跨页 alpha 交叉（否则两页文字互相透）。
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
    var settingsStage by remember { mutableIntStateOf(0) }
    var showPermissionGuide by remember { mutableStateOf(false) }
    var recordExitPromptTick by remember { mutableIntStateOf(0) }

    // 新建路线是草稿：进编辑页只是开始，点「保存」才算建好；直接返回时丢掉空草稿。
    var pendingDraft by remember { mutableStateOf(false) }
    var draftTrackId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeTrackId, pendingDraft) {
        if (pendingDraft) {
            draftTrackId = activeTrackId
            pendingDraft = false
        }
    }

    fun startNewRoute() {
        onCreateTrack()
        pendingDraft = true
        pathStage = 1
    }

    fun confirmNewRoute() {
        draftTrackId = null
        pathStage = 0
    }

    fun cancelNewRoute() {
        val id = draftTrackId
        if (id != null && id == activeTrackId) {
            val draft = tracks.firstOrNull { it.id == id }
            if (draft == null || draft.points.isEmpty()) {
                onDeleteTrack(id)
            }
        }
        draftTrackId = null
        pathStage = 0
    }

    // 一级页的滚动状态提升到这里：预测返回手势中「返回目标页」要在当前页下面再渲染一份，
    // 共用同一个 ScrollState 才能保证手势里看到的位置和松手后完全一致。
    val homeScrollState = rememberScrollState()
    val routeScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()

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
        selectedPage == 2 && settingsStage > 0 -> MiuixRoute.SettingsPage(settingsStage)
        else -> MiuixRoute.TopTab(selectedPage)
    }
    val hideBottomBar = currentRoute.isDetail
    val backTarget = currentRoute.parentRoute()

    fun exitSimulation() {
        if (running || paused) onStop()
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
        settingsStage = 0
        showPermissionGuide = false
    }

    fun performBack() {
        when (currentRoute) {
            MiuixRoute.PermissionGuide -> showPermissionGuide = false
            MiuixRoute.Simulate -> exitSimulation()
            MiuixRoute.RouteEditor -> cancelNewRoute()
            MiuixRoute.RouteRecord -> {
                val hasUnsavedRecording =
                    recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()
                if (hasUnsavedRecording) {
                    recordExitPromptTick++
                } else {
                    exitRecording()
                }
            }
            is MiuixRoute.SettingsPage -> settingsStage = 0
            is MiuixRoute.TopTab -> if (currentRoute.index != 0) selectedPage = 0
        }
    }

    // 预测性返回：手势进度直接驱动「当前页右移 + 目标页视差」，松手取消时弹性回位。
    val canGoBack = backTarget != null
    val backProgress = remember { Animatable(0f) }
    // 只订阅「是否在跟手」这个布尔量：进度本身在 graphicsLayer 里读，
    // 这样拖动时只走绘制阶段，不会每帧重组整棵树。
    val gestureActive by remember { derivedStateOf { backProgress.value > 0.001f } }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    // 手势提交后不再播常规转场：当前页已经在屏幕外、目标页也已经画在下面，直接落位最自然。
    var skipNextTransition by remember { mutableStateOf(false) }

    LaunchedEffect(currentRoute) {
        skipNextTransition = false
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
            // 只有「返回确实会切页」时才跳过常规转场：
            // 录制页有未保存数据时返回只是弹确认框，路由不变，这时候跳过转场会把标记留成 true。
            val backChangesRoute = !(
                currentRoute == MiuixRoute.RouteRecord &&
                    (recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty())
                )
            skipNextTransition = backChangesRoute
            performBack()
            backProgress.snapTo(0f)
        } catch (_: CancellationException) {
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = folmeSpring(damping = 0.85f, response = 0.35f),
            )
        }
    }

    // 底栏收起进度：只驱动「绘制」的位移，不参与布局（§29）。
    val bottomBarProgress by animateFloatAsState(
        targetValue = if (hideBottomBar) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (hideBottomBar) 180 else 220,
            easing = SinOutEasing,
        ),
        label = "bottom_bar_progress",
    )

    /**
     * 渲染一个路由对应的页面（含它自己的标题栏）。
     *
     * 定义成 MainScreen 内的局部函数，方便直接拿到全部业务回调；
     * 一级页与二级页共用同一个入口，保证预测返回手势里「底层页」和正常转场渲染的是同一套 UI。
     */
    @Composable
    fun RouteHost(route: MiuixRoute) {
        when (route) {
            MiuixRoute.PermissionGuide -> MiuixPermissionGuideScreen(
                checks = environmentChecks,
                onBack = { showPermissionGuide = false },
                onRequestLocation = onRequestPermission,
                onRequestMock = onRequestMockPermission,
            )

            is MiuixRoute.TopTab -> when (route.index) {
                0 -> MiuixTabPage(title = "GhostRun", subtitle = "运行环境") { conn ->
                    MiuixHomeScreen(
                        checks = environmentChecks,
                        showDiagnostics = showHomeDiagnostics,
                        onShowDiagnosticsChange = onShowHomeDiagnosticsChange,
                        onRecheck = { refreshChecks() },
                        onOpenPermissionGuide = { showPermissionGuide = true },
                        scrollConnection = conn,
                        scrollState = homeScrollState,
                        bottomPadding = 104.dp,
                    )
                }

                1 -> MiuixTabPage(
                    title = "路径",
                    subtitle = if (tracks.isEmpty()) "还没有路线" else "共 " + tracks.size + " 条路线",
                    actions = {
                        IconButton(onClick = {
                            if (running || paused) onStop()
                            pathStage = 3
                        }) {
                            Icon(
                                imageVector = Icons.Filled.FiberManualRecord,
                                contentDescription = "录制轨迹",
                            )
                        }
                        IconButton(onClick = ::startNewRoute) {
                            Icon(imageVector = Icons.Filled.Add, contentDescription = "新建路线")
                        }
                    },
                ) { conn ->
                    MiuixRouteListScreen(
                        tracks = tracks,
                        activeTrackId = activeTrackId,
                        onCreateRoute = ::startNewRoute,
                        onOpenRecord = {
                            if (running || paused) onStop()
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
                        scrollConnection = conn,
                        scrollState = routeScrollState,
                        bottomPadding = 104.dp,
                    )
                }

                else -> MiuixTabPage(title = "设置", subtitle = "配速、心率、外观与关于") { conn ->
                    MiuixSettingsScreen(
                        config = config,
                        heartRateStrategy = heartRateStrategy,
                        lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
                        themeMode = themeMode,
                        uiTheme = uiTheme,
                        wifiBlockMode = wifiBlockMode,
                        stage = 0,
                        onStageChange = { settingsStage = it },
                        onOpenPermissionGuide = { showPermissionGuide = true },
                        onConfigChange = onConfigChange,
                        onHeartRateStrategyChange = onHeartRateStrategyChange,
                        onThemeModeChange = onThemeModeChange,
                        onUiThemeChange = onUiThemeChange,
                        onWifiBlockModeChange = onWifiBlockModeChange,
                        scrollConnection = conn,
                        homeScrollState = settingsScrollState,
                        bottomPadding = 104.dp,
                    )
                }
            }

            is MiuixRoute.SettingsPage -> MiuixTabPage(
                title = miuixSettingsStageTitle(route.stage),
                large = false,
                onBack = { settingsStage = 0 },
            ) {
                MiuixSettingsScreen(
                    config = config,
                    heartRateStrategy = heartRateStrategy,
                    lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
                    themeMode = themeMode,
                    uiTheme = uiTheme,
                    wifiBlockMode = wifiBlockMode,
                    stage = route.stage,
                    onStageChange = { settingsStage = it },
                    onOpenPermissionGuide = { showPermissionGuide = true },
                    onConfigChange = onConfigChange,
                    onHeartRateStrategyChange = onHeartRateStrategyChange,
                    onThemeModeChange = onThemeModeChange,
                    onUiThemeChange = onUiThemeChange,
                    onWifiBlockModeChange = onWifiBlockModeChange,
                    bottomPadding = 24.dp,
                )
            }

            MiuixRoute.RouteEditor -> MiuixRouteEditorScreen(
                track = track,
                satelliteMap = useSatelliteMap,
                onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                onBack = ::cancelNewRoute,
                onTrackPointAdd = onTrackPointAdd,
                onTrackClear = onTrackClear,
                onTrackToggleLoop = onTrackToggleLoop,
                onTrackLoadSample = onTrackLoadSample,
                onTrackReplace = onTrackReplace,
                onSaveRoute = ::confirmNewRoute,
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

    MiuixTheme(controller = controller) {
        Scaffold(
            containerColor = MiuixTheme.colorScheme.background,
            bottomBar = {
                // 高度恒定、隐藏只靠 translationY（§29）。不要在外面再包
                // windowInsetsPadding(navigationBars)：FloatingNavigationBar 自带底部安全区。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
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
        ) {
            // 不使用 Scaffold 的 padding：顶部由每个页面自己的标题栏处理，
            // 底部让内容穿透到悬浮底栏下面（页面自己给滚动内容加底部留白）。
            Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background)) {
                // 预测返回手势中：先把「返回目标页」画在下面，再压一层暗色遮罩。
                if (gestureActive && backTarget != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = backProgress.value
                                translationX = -0.25f * (1f - p) * size.width
                                alpha = 1f - 0.1f * (1f - p)
                            },
                    ) {
                        RouteHost(route = backTarget)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.55f * (1f - backProgress.value) }
                            .background(Color.Black),
                    )
                }

                AnimatedContent(
                    targetState = currentRoute,
                    transitionSpec = {
                        if (skipNextTransition) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            routeTransition(initialState, targetState)
                        }
                    },
                    label = "miuix_page_transition",
                ) { route ->
                    val isTop = route == currentRoute
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // 页面自己必须不透明（转场时两页共存），且只做位移、不改 alpha。
                            // 跟手进度在 graphicsLayer 里读，拖动时只重绘不重组。
                            .graphicsLayer {
                                val p = if (isTop) backProgress.value else 0f
                                translationX = p * size.width
                                shape = if (p > 0.001f) {
                                    RoundedCornerShape((28f * p).dp)
                                } else {
                                    androidx.compose.ui.graphics.RectangleShape
                                }
                                clip = p > 0.001f
                            }
                            .background(MiuixTheme.colorScheme.background),
                    ) {
                        RouteHost(route = route)
                    }
                }
            }
        }
    }
}

/**
 * 顶部栏 + 内容。
 *
 * 一级页用 [TopAppBar]（大标题随滚动折叠），二级页用带返回键的 [SmallTopAppBar]。
 * 标题栏在页面内部，所以转场时它会跟着页面一起滑。
 */
@Composable
private fun MiuixTabPage(
    title: String,
    subtitle: String? = null,
    large: Boolean = true,
    onBack: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable (NestedScrollConnection) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    Column(modifier = Modifier.fillMaxSize()) {
        if (large) {
            TopAppBar(
                title = title,
                largeTitle = title,
                subtitle = subtitle.orEmpty(),
                color = MiuixTheme.colorScheme.background,
                scrollBehavior = scrollBehavior,
                actions = { actions?.invoke(this) },
            )
        } else {
            SmallTopAppBar(
                title = title,
                subtitle = subtitle.orEmpty(),
                color = MiuixTheme.colorScheme.background,
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    }
                },
                actions = { actions?.invoke(this) },
            )
        }
        content(scrollBehavior.nestedScrollConnection)
    }
}

/**
 * 页面转场（对齐 Miuix `NavTransitions.MiuixDefault`）：
 * - 进入：整幅从右侧滑入（translationX: +width -> 0）；
 * - 被覆盖页：向左侧视差 1/4 屏 + alpha 0.9；
 * - 返回时方向相反。
 * 全程只有位移和 0.9 的轻微压暗，没有跨页 alpha 交叉。
 */
private fun routeTransition(initial: MiuixRoute, target: MiuixRoute): ContentTransform {
    val forward = target.rank >= initial.rank
    val pushLike = target.isDetail || initial.isDetail
    val duration = if (pushLike) 300 else 220
    val spec = tween<androidx.compose.ui.unit.IntOffset>(duration, easing = SinOutEasing)

    return if (forward) {
        // 前进：新页整幅从右侧推入；被覆盖的旧页只做 1/4 屏视差 + alpha 0.9。
        ContentTransform(
            targetContentEnter = slideInHorizontally(spec) { it },
            initialContentExit = slideOutHorizontally(spec) { -(it / 4) } +
                fadeOut(tween(duration), targetAlpha = 0.9f),
            targetContentZIndex = 1f,
            sizeTransform = null,
        )
    } else {
        // 返回：上层页整幅向右滑走；下层页从 -1/4 屏回位。
        // 之前写反了（上层只走 1/4、下层从整幅进来），看起来像「父页从左边撞进来」。
        ContentTransform(
            targetContentEnter = slideInHorizontally(spec) { -(it / 4) },
            initialContentExit = slideOutHorizontally(spec) { it },
            targetContentZIndex = -1f,
            sizeTransform = null,
        )
    }
}
