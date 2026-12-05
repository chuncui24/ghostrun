package com.ghostrun.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.ghostrun.app.data.AppThemeMode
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
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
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
            is MiuixRoute.TopTab -> if (currentRoute.index != 0) selectedPage = 0
        }
    }

    // 预测性返回：非首页根节点时拦截，并随侧滑手势实时缩放预览，松手取消时弹性回位
    val canGoBack = currentRoute != MiuixRoute.TopTab(0)
    val backProgress = remember { Animatable(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    LaunchedEffect(currentRoute) {
        backProgress.snapTo(0f)
    }

    PredictiveBackHandler(enabled = canGoBack) { progress ->
        try {
            progress.collect { backEvent ->
                backSwipeEdge = backEvent.swipeEdge
                backProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            performBack()
        } catch (_: CancellationException) {
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = folmeSpring(damping = 0.85f, response = 0.35f),
            )
        }
    }

    MiuixTheme(controller = controller) {
        Scaffold(
            bottomBar = {
                AnimatedVisibility(
                    visible = !hideBottomBar,
                    enter = slideInVertically(animationSpec = tween(260, easing = SinOutEasing)) { it } +
                        fadeIn(animationSpec = tween(200, easing = SinOutEasing)),
                    exit = slideOutVertically(animationSpec = tween(220, easing = SinOutEasing)) { it } +
                        fadeOut(animationSpec = tween(160, easing = SinOutEasing)),
                ) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedPage == 0,
                            onClick = { selectTopTab(0) },
                            icon = Icons.Filled.Home,
                            label = "首页",
                        )
                        NavigationBarItem(
                            selected = selectedPage == 1,
                            onClick = { selectTopTab(1) },
                            icon = Icons.Filled.Map,
                            label = "路径",
                        )
                        NavigationBarItem(
                            selected = selectedPage == 2,
                            onClick = { selectTopTab(2) },
                            icon = Icons.Filled.Settings,
                            label = "设置",
                        )
                    }
                }
            },
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MiuixTheme.colorScheme.background)
                    .padding(paddingValues),
            ) {
                AnimatedContent(
                    targetState = currentRoute,
                    transitionSpec = { routeTransition(initialState, targetState) },
                    label = "miuix_page_transition",
                ) { route ->
                    val progress = if (route == currentRoute) backProgress.value else 0f
                    val edgeSign = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    val previewShape = if (progress > 0.001f) {
                        RoundedCornerShape((28f * progress).dp)
                    } else {
                        RectangleShape
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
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
                            },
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
                                    wifiBlockMode = wifiBlockMode,
                                    onConfigChange = onConfigChange,
                                    onHeartRateStrategyChange = onHeartRateStrategyChange,
                                    onThemeModeChange = onThemeModeChange,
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

private fun routeTransition(initial: MiuixRoute, target: MiuixRoute): ContentTransform {
    return when {
        !initial.isDetail && target.isDetail -> {
            val enter = slideInHorizontally(
                animationSpec = tween(220, easing = SinOutEasing),
            ) { it } + fadeIn(animationSpec = tween(180, easing = SinOutEasing))
            val exit = slideOutHorizontally(
                animationSpec = tween(220, easing = SinOutEasing),
            ) { -(it / 4) } + fadeOut(animationSpec = tween(180, easing = SinOutEasing), targetAlpha = 0.85f)
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = 1f,
                sizeTransform = null,
            )
        }

        initial.isDetail && !target.isDetail -> {
            val enter = slideInHorizontally(
                animationSpec = tween(200, easing = SinOutEasing),
            ) { -(it / 4) } + fadeIn(animationSpec = tween(180, easing = SinOutEasing), initialAlpha = 0.85f)
            val exit = slideOutHorizontally(
                animationSpec = tween(200, easing = SinOutEasing),
            ) { it } + fadeOut(animationSpec = tween(180, easing = SinOutEasing))
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = 0f,
                sizeTransform = null,
            )
        }

        else -> {
            val forward = target.rank >= initial.rank
            val enter = slideInHorizontally(
                animationSpec = tween(180, easing = SinOutEasing),
            ) { if (forward) (it * 0.14f).toInt() else -(it * 0.14f).toInt() } +
                fadeIn(animationSpec = tween(160, easing = SinOutEasing))
            val exit = slideOutHorizontally(
                animationSpec = tween(180, easing = SinOutEasing),
            ) { if (forward) -(it * 0.14f).toInt() else (it * 0.14f).toInt() } +
                fadeOut(animationSpec = tween(160, easing = SinOutEasing))
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                sizeTransform = null,
            )
        }
    }
}
