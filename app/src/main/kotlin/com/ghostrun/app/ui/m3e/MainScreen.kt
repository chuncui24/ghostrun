package com.ghostrun.app.ui.m3e

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.app.ui.RouteEditorScreen
import com.ghostrun.app.ui.RouteSimulateScreen
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimulationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * MD3E 主壳（Material 3 表达性风格）。
 *
 * 与 Miuix 那套是**两个独立的界面套件**，只是共用业务回调：
 * - 自己的配色/圆角/字号/组件（[M3eDesign]）；
 * - 自己的悬浮底栏（药丸选中态，不是 Material 默认的 NavigationBar）；
 * - 自己的设置页（完整六类设置，不是只有一个主题切换的占位）；
 * - 自己的关于页。
 *
 * 页面层级与 Miuix 一致：一级 tab -> 二级（编辑/模拟/设置子页/权限引导）。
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
    uiTheme: AppUiTheme = AppUiTheme.MD3E,
    monetEnabled: Boolean,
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
    onMonetChange: (Boolean) -> Unit,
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

    LaunchedEffect(Unit) {
        environmentChecks = withContext(Dispatchers.IO) {
            EnvironmentChecker(context).checkAll()
        }
    }

    var currentPage by remember { mutableIntStateOf(0) }
    var pathStage by remember { mutableIntStateOf(0) }
    var settingsStage by remember { mutableIntStateOf(0) }
    var showPermissionGuide by remember { mutableStateOf(false) }

    // 新建路线是「草稿」：点了新建只是进编辑页，必须点「确定」才算真的建好；
    // 直接返回时把空草稿删掉，路线列表里不会留下一条「新路线」。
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
            // 只在草稿还没画点时丢弃：已经画了轨迹却误触返回，不删用户的数据。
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
        AppThemeMode.DARK -> true
    }

    val isDetail = pathStage != 0 || settingsStage != 0 || showPermissionGuide
    val navBarSpace = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BackHandler(enabled = isDetail) {
        when {
            showPermissionGuide -> showPermissionGuide = false
            pathStage == 1 -> {
                if (running || paused) onStop()
                cancelNewRoute()
            }
            pathStage != 0 -> {
                if (running || paused) onStop()
                pathStage = 0
            }
            else -> settingsStage = 0
        }
    }

    M3eTheme(dark = dark, monet = monetEnabled) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            AnimatedContent(
                targetState = Triple(currentPage, pathStage, settingsStage),
                transitionSpec = {
                    // 与 Miuix 侧同一套「只有一页在动」几何：旧页原地不动，避免被裁掉标题、
                    // 也避免两页各露一半的接缝。两页都不透明，不做 alpha 交叉。
                    fun rank(t: Triple<Int, Int, Int>) = t.first * 100 + t.second * 10 + t.third
                    val forward = rank(targetState) >= rank(initialState)
                    val spec = tween<androidx.compose.ui.unit.IntOffset>(260)
                    if (forward) {
                        ContentTransform(
                            targetContentEnter = slideInHorizontally(spec) { it },
                            // 1px 而非 0：0px 退出会被 Compose 当成已完成，旧页提前移除。
                            initialContentExit = slideOutHorizontally(spec) { 1 },
                            targetContentZIndex = 1f,
                            sizeTransform = null,
                        )
                    } else {
                        ContentTransform(
                            // 返回目标页保留 1px 入场位移，确保第一帧就参与合成。
                            targetContentEnter = slideInHorizontally(spec) { 1 },
                            initialContentExit = slideOutHorizontally(spec) { it },
                            targetContentZIndex = -1f,
                            sizeTransform = null,
                        )
                    }
                },
                label = "m3e_page",
            ) { (page, path, stage) ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        // 编辑页要沉浸：地图铺到状态栏后面，页头自己加 statusBarsPadding；
                        // 其他页面仍从这里统一让出状态栏。
                        .then(if (path == 1 || path == 2) Modifier else Modifier.statusBarsPadding())
                        // 一级页只让出系统导航栏：内容可以滑到悬浮胶囊底下（和 Miuix 侧一致），
                        // 页面自己在滚动内容末尾补 96dp 空白，避免最后一项被胶囊压住。
                        .padding(bottom = navBarSpace),
                ) {
                    when {
                        path == 1 -> RouteEditorScreen(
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

                        path == 2 -> RouteSimulateScreen(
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

                        showPermissionGuide -> M3ePermissionGuideScreen(
                            checks = environmentChecks,
                            onBack = { showPermissionGuide = false },
                            onRequestLocation = onRequestPermission,
                            onRequestMock = onRequestMockPermission,
                        )

                        page == 0 -> M3eHomeScreen(
                            checks = environmentChecks,
                            onRecheck = {
                                environmentChecks = EnvironmentChecker(context).checkAll()
                            },
                            onOpenPermissionGuide = { showPermissionGuide = true },
                        )

                        page == 1 -> M3eRouteListScreen(
                            tracks = tracks,
                            activeTrackId = activeTrackId,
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
                            onRenameTrack = onRenameTrack,
                            onDeleteTrack = onDeleteTrack,
                        )

                        else -> M3eSettingsScreen(
                            config = config,
                            heartRateStrategy = heartRateStrategy,
                            lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
                            themeMode = themeMode,
                            uiTheme = uiTheme,
                            monetEnabled = monetEnabled,
                            wifiBlockMode = wifiBlockMode,
                            // 必须用 AnimatedContent 解构出来的 stage：
                            // 用外层的 settingsStage 会让「正在退出的那一页」也渲染成新页面，
                            // 转场看起来就是「新页从自己身上滑过去」。
                            stage = stage,
                            onStageChange = { settingsStage = it },
                            onOpenPermissionGuide = { showPermissionGuide = true },
                            onConfigChange = onConfigChange,
                            onHeartRateStrategyChange = onHeartRateStrategyChange,
                            onThemeModeChange = onThemeModeChange,
                            onUiThemeChange = onUiThemeChange,
                            onMonetChange = onMonetChange,
                            onWifiBlockModeChange = onWifiBlockModeChange,
                        )
                    }
                }
            }

            if (!isDetail) {
                M3eFloatingNavBar(
                    selected = currentPage,
                    onSelect = { index ->
                        currentPage = index
                        pathStage = 0
                        settingsStage = 0
                        showPermissionGuide = false
                    },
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

private data class M3eNavItem(val label: String, val icon: ImageVector)

/**
 * MD3E 悬浮底栏：药丸容器 + 选中项药丸。
 *
 * 不用 Material 的 NavigationBar（它是贴底的整条，不是悬浮胶囊）；
 * 这里按表达性风格做成浮在内容之上的胶囊，选中项是 secondaryContainer 药丸。
 */
@Composable
private fun M3eFloatingNavBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        M3eNavItem("首页", Icons.Filled.Home),
        M3eNavItem("路径", Icons.Filled.Map),
        M3eNavItem("设置", Icons.Filled.Settings),
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selected
                Surface(
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = CircleShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    onClick = { onSelect(index) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = item.label,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
