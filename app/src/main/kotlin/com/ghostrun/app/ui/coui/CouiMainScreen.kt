package com.ghostrun.app.ui.coui

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimulationConfig
import com.itos.coui.backdrop.ProvideCouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar as CouiNavigationBar
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * COUI 主壳（ColorOS 17 / COUI-Kit）。
 *
 * 与 Miuix、MD3E 并列的第三套**独立界面套件**：
 * - 自己的首页（ColorOS 大标题 + 分组卡片 + 状态行）；
 * - 自己的路径页（主操作胶囊 + 次级文字操作，不再是 MD3E 的四段连接按钮组）；
 * - 自己的设置页（单页分组设置，不再走 MD3E 的「分类卡 + 子页」）；
 * - 自己的编辑 / 模拟 / 录制页（面板、按钮、状态色全部 COUI 原语）；
 * - 自己的底栏（API 34+ 用 COUI 玻璃 NavigationBar，31–33 退回 COUI 胶囊底栏）。
 *
 * 唯一与另外两套共用的是业务回调（`MainActivity` 的模拟/录制状态机）。
 */
@Composable
fun CouiMainScreen(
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
    uiTheme: AppUiTheme = AppUiTheme.COUI,
    monetEnabled: Boolean,
    themeKeyColor: Int = 0,
    themePaletteStyle: String = "TonalSpot",
    themeColorSpec: String = "SPEC_2025",
    useSatelliteMap: Boolean = false,
    wifiBlockMode: WifiBlockMode = WifiBlockMode.OFF,
    /** 隐身：最近任务里是否隐藏本应用。 */
    hideInRecents: Boolean = false,
    recordingState: TrackRecorderState = TrackRecorderState(),
    gpsProviderEnabled: Boolean = true,
    mockPermission: Boolean,
    currentLocation: GeoPoint? = null,
    onTrackPointAdd: (GeoPoint) -> Unit,
    onTrackClear: () -> Unit,
    onTrackToggleLoop: (Boolean) -> Unit,
    onTrackLoadSample: (GeoPoint) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onSelectTrack: (String) -> Unit = {},
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onDeleteTrack: (String) -> Unit = {},
    onCreateTrack: () -> Unit = {},
    onConfigChange: (SimulationConfig) -> Unit,
    onHeartRateStrategyChange: (HeartRateStrategy) -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    onUiThemeChange: (AppUiTheme) -> Unit = {},
    onMonetChange: (Boolean) -> Unit,
    onThemeKeyColorChange: (Int) -> Unit = {},
    onThemePaletteStyleChange: (String) -> Unit = {},
    onThemeColorSpecChange: (String) -> Unit = {},
    onUseSatelliteMapChange: (Boolean) -> Unit = {},
    onWifiBlockModeChange: (WifiBlockMode) -> Unit = {},
    onHideInRecentsChange: (Boolean) -> Unit = {},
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
    onOpenOobe: () -> Unit = {},
    openSimulateTick: Int = 0,
) {
    val context = LocalContext.current
    var environmentChecks by remember { mutableStateOf(listOf<EnvCheck>()) }

    val settingsState = SettingsState(
        config = config,
        heartRateStrategy = heartRateStrategy,
        lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
        themeMode = themeMode,
        uiTheme = uiTheme,
        monetEnabled = monetEnabled,
        themeKeyColor = themeKeyColor,
        themePaletteStyle = themePaletteStyle,
        themeColorSpec = themeColorSpec,
        useSatelliteMap = useSatelliteMap,
        wifiBlockMode = wifiBlockMode,
        hideInRecents = hideInRecents,
    )
    val settingsActions = SettingsActions(
        onConfigChange = onConfigChange,
        onHeartRateStrategyChange = onHeartRateStrategyChange,
        onThemeModeChange = onThemeModeChange,
        onUiThemeChange = onUiThemeChange,
        onMonetChange = onMonetChange,
        onThemeKeyColorChange = onThemeKeyColorChange,
        onThemePaletteStyleChange = onThemePaletteStyleChange,
        onThemeColorSpecChange = onThemeColorSpecChange,
        onUseSatelliteMapChange = onUseSatelliteMapChange,
        onWifiBlockModeChange = onWifiBlockModeChange,
        onHideInRecentsChange = onHideInRecentsChange,
        onOpenOobe = onOpenOobe,
    )

    LaunchedEffect(Unit) {
        environmentChecks = withContext(Dispatchers.IO) {
            EnvironmentChecker(context).checkAll()
        }
    }

    var currentPage by remember { mutableIntStateOf(0) }
    var pathStage by remember { mutableIntStateOf(0) }
    var settingsStage by remember { mutableIntStateOf(0) }
    var showPermissionGuide by remember { mutableStateOf(false) }
    var recordExitPromptTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(openSimulateTick) {
        if (openSimulateTick <= 0) return@LaunchedEffect
        showPermissionGuide = false
        settingsStage = 0
        currentPage = 1
        pathStage = if (tracks.isNotEmpty()) 2 else 0
    }

    val homeScrollState = rememberScrollState()
    val routeScrollState = rememberScrollState()
    val permissionGuideScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()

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

    val dark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }

    val isDetail = pathStage != 0 || settingsStage != 0 || showPermissionGuide
    val navBarSpace = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val hasUnsavedRecording: Boolean =
        recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()

    fun exitRecording() {
        onStopRecording()
        pathStage = 0
    }

    var backProgress by remember { mutableFloatStateOf(0f) }
    var backGestureActive by remember { mutableStateOf(false) }

    fun popBack() {
        when {
            showPermissionGuide -> showPermissionGuide = false
            settingsStage != 0 -> settingsStage = 0
            pathStage == 1 -> {
                if (running || paused) onStop()
                cancelNewRoute()
            }
            pathStage == 3 -> {
                if (hasUnsavedRecording) recordExitPromptTick++ else exitRecording()
            }
            pathStage != 0 -> {
                if (running || paused) onStop()
                pathStage = 0
            }
        }
    }

    PredictiveBackHandler(enabled = isDetail) { progress ->
        try {
            backGestureActive = true
            progress.collect { backProgress = it.progress }
            backGestureActive = false
            popBack()
        } catch (e: CancellationException) {
            backGestureActive = false
        }
    }

    LaunchedEffect(backGestureActive) {
        if (!backGestureActive && backProgress > 0f) {
            animate(backProgress, 0f, animationSpec = tween(200)) { value, _ ->
                backProgress = value
            }
        }
    }

    val navBackdrop = rememberCouiBackdrop(diagnosticName = "coui-nav")
    val couiNavRenderer = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { CouiFloatingRenderer() }.getOrNull()
        } else {
            null
        }
    }

    CouiScope(dark = dark) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CouiTheme.colorScheme.background)
        ) {
            // 背景模糊的「采样源」只包页面内容：把采样它的浮层（底栏）也包进来，
            // HyperOS 的 MI 背景模糊会在 RenderThread 递归 prepareTree 直到栈溢出（signal 11）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .couiBackdrop(navBackdrop),
            ) {
                AnimatedContent(
                    targetState = Triple(currentPage, pathStage, showPermissionGuide),
                    modifier = Modifier.graphicsLayer {
                        val p = backProgress
                        val scale = 1f - 0.04f * p
                        scaleX = scale
                        scaleY = scale
                        shape = RoundedCornerShape(28.dp * p)
                        clip = true
                        shadowElevation = 16.dp.toPx() * p
                    },
                    transitionSpec = {
                        fun rank(t: Triple<Int, Int, Boolean>) = t.first * 100 + t.second * 10 + (if (t.third) 1 else 0)
                        val forward = rank(targetState) >= rank(initialState)
                        val spec = tween<androidx.compose.ui.unit.IntOffset>(260)
                        if (forward) {
                            ContentTransform(
                                targetContentEnter = slideInHorizontally(spec) { it },
                                initialContentExit = slideOutHorizontally(spec) { 1 },
                                targetContentZIndex = 1f,
                                sizeTransform = null,
                            )
                        } else {
                            ContentTransform(
                                targetContentEnter = slideInHorizontally(spec) { 1 },
                                initialContentExit = slideOutHorizontally(spec) { it },
                                targetContentZIndex = -1f,
                                sizeTransform = null,
                            )
                        }
                    },
                    label = "coui_page",
                ) { (page, path, permissionGuide) ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CouiTheme.colorScheme.background),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 840.dp)
                                .fillMaxSize()
                                .background(CouiTheme.colorScheme.background)
                                .then(if (path == 1 || path == 2 || path == 3) Modifier else Modifier.statusBarsPadding())
                                .padding(bottom = navBarSpace),
                        ) {
                            when {
                                path == 1 -> CouiRouteEditorScreen(
                                    track = track,
                                    satelliteMap = useSatelliteMap,
                                    onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                                    onBack = ::cancelNewRoute,
                                    onConfirm = ::confirmNewRoute,
                                    onTrackPointAdd = onTrackPointAdd,
                                    onTrackClear = onTrackClear,
                                    onTrackToggleLoop = onTrackToggleLoop,
                                    onTrackLoadSample = onTrackLoadSample,
                                    onTrackReplace = onTrackReplace,
                                )
    
                                path == 2 -> CouiRouteSimulateScreen(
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
                                    currentLocation = currentLocation,
                                    mockPermission = mockPermission,
                                    onBack = { pathStage = 0 },
                                    onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                                    onConfigChange = onConfigChange,
                                    onStart = onStart,
                                    onPause = onPause,
                                    onResume = onResume,
                                    onStop = onStop,
                                    onRequestMockPermission = onRequestMockPermission,
                                )
    
                                path == 3 -> CouiRouteRecordScreen(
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
    
                                permissionGuide -> CouiPermissionGuideScreen(
                                    checks = environmentChecks,
                                    scrollState = permissionGuideScrollState,
                                    onBack = { showPermissionGuide = false },
                                    onRequestLocation = onRequestPermission,
                                    onRequestMock = onRequestMockPermission,
                                )
    
                                page == 0 -> CouiHomeScreen(
                                    checks = environmentChecks,
                                    scrollState = homeScrollState,
                                    onRecheck = {
                                        environmentChecks = EnvironmentChecker(context).checkAll()
                                    },
                                    onOpenPermissionGuide = { showPermissionGuide = true },
                                )
    
                                page == 1 -> CouiRouteListScreen(
                                    tracks = tracks,
                                    activeTrackId = activeTrackId,
                                    scrollState = routeScrollState,
                                    onCreateRoute = ::startNewRoute,
                                    onSelectTrack = onSelectTrack,
                                    onOpenEditor = { id ->
                                        onSelectTrack(id)
                                        pathStage = 1
                                    },
                                    onOpenSimulate = { id ->
                                        onSelectTrack(id)
                                        pathStage = 2
                                    },
                                    onOpenRecord = { pathStage = 3 },
                                    onRenameTrack = onRenameTrack,
                                    onDeleteTrack = onDeleteTrack,
                                )
    
                                else -> CouiSettingsScreen(
                                    state = settingsState,
                                    actions = settingsActions,
                                    stage = settingsStage,
                                    onStageChange = { settingsStage = it },
                                    scrollState = settingsScrollState,
                                )
                            }
                        }
                    }
                }
            }

            if (!isDetail) {
                val selectPage: (Int) -> Unit = { index ->
                    currentPage = index
                    pathStage = 0
                    settingsStage = 0
                    showPermissionGuide = false
                }
                if (Build.VERSION.SDK_INT >= 34 && couiNavRenderer != null) {
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        ProvideCouiBackdrop(navBackdrop) {
                            CouiNavigationBar(
                                renderer = couiNavRenderer,
                                items = CouiNavItems,
                                selectedIndex = currentPage,
                                onSelection = selectPage,
                            )
                        }
                    }
                } else {
                    CouiFloatingNavBar(
                        selected = currentPage,
                        onSelect = selectPage,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(
                                start = 24.dp,
                                end = 24.dp,
                                bottom = navBarSpace + 12.dp,
                            ),
                    )
                }
            }
        }
    }
}

/** COUI 底栏条目：未选中 Outlined，选中 Filled。 */
private val CouiNavItems = listOf(
    CouiNavigationItem(title = "首页", icon = Icons.Outlined.Home, selectedIcon = Icons.Filled.Home),
    CouiNavigationItem(title = "路径", icon = Icons.Outlined.Map, selectedIcon = Icons.Filled.Map),
    CouiNavigationItem(title = "设置", icon = Icons.Outlined.Settings, selectedIcon = Icons.Filled.Settings),
)

/** 低版本（31–33）的 COUI 胶囊底栏：与 COUI NavigationBar 同一套视觉语言。 */
@Composable
private fun CouiFloatingNavBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val labels = listOf("首页", "路径", "设置")
    val icons = listOf(Icons.Outlined.Home, Icons.Outlined.Map, Icons.Outlined.Settings)
    val selectedIcons = listOf(Icons.Filled.Home, Icons.Filled.Map, Icons.Filled.Settings)

    Row(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(CouiTheme.colorScheme.card)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        if (active) CouiTheme.colorScheme.accent.copy(alpha = 0.14f)
                        else CouiTheme.colorScheme.card,
                    )
                    .clickable { onSelect(index) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (active) selectedIcons[index] else icons[index],
                    contentDescription = label,
                    tint = if (active) CouiTheme.colorScheme.accent else CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                if (active) {
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = label,
                        style = CouiType.navLabel,
                        color = CouiTheme.colorScheme.accent,
                    )
                }
            }
        }
    }
}

