package com.ghostrun.app.ui.coui

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.RequiresApi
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.home.rememberEnvironmentChecksState
import com.ghostrun.app.ui.import.TrackImportDialogStyle
import com.ghostrun.app.ui.import.TrackImportDialogs
import com.ghostrun.app.ui.import.rememberTrackImportController
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.app.xposed.ScopeProcessController
import com.ghostrun.app.xposed.ScopeTargets
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimulationConfig
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.icons.CouiIcons
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.Scaffold
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.checkbox.Checkbox
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** 弹窗退场时长：退出模拟时等它走完再切页，避免两段动画叠在同一个位置。 */
private const val couiDialogLeaveDelayMs = 300L

/**
 * AnimatedContent 的页面键。
 *
 * `settings` 之前漏了：COUI 设置子页（关于 / 法律文档等）切换时 targetState 不变，
 * 没有转场，内容还读实时状态。MD3E 那边已经按四个维度走，这里对齐。
 */
private data class CouiNavKey(
    val page: Int,
    val path: Int,
    val settings: Int,
    val permissionGuide: Boolean,
) {
    /** 谁更「靠里」：决定这次切换算前进还是返回。 */
    fun rank(): Int = page * 1000 + path * 100 + settings * 10 + if (permissionGuide) 1 else 0
}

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
    /** 应用内界面缩放（dp）；1.0 = 系统默认。 */
    uiScale: Float = SettingsStore.DEFAULT_UI_SCALE,
    /** 应用内字体缩放（sp）；1.0 = 系统默认。 */
    fontScale: Float = SettingsStore.DEFAULT_FONT_SCALE,
    useSatelliteMap: Boolean = false,
    wifiBlockMode: WifiBlockMode = WifiBlockMode.OFF,
    /** 隐身：最近任务里是否隐藏本应用。 */
    hideInRecents: Boolean = false,
    /** 通知样式：实况通知 / 小米超级岛二选一。 */
    notificationStyle: NotificationStyle = NotificationStyle.LIVE_UPDATE,
    recordingState: TrackRecorderState = TrackRecorderState(),
    gpsProviderEnabled: Boolean = true,
    mockPermission: Boolean,
    currentLocation: GeoPoint? = null,
    onTrackPointAdd: (GeoPoint) -> Unit,
    onTrackClear: () -> Unit,
    onTrackToggleLoop: (Boolean) -> Unit,
    onTrackLoadSample: (GeoPoint, Int) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onTrackReplaceIfUnchanged: (Track, Track) -> Boolean = { _, replacement ->
        onTrackReplace(replacement)
        true
    },
    onSelectTrack: (String) -> Unit = {},
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onDeleteTrack: (String) -> Unit = {},
    /** 长按拖拽排序：把第 from 条移到第 to 条（移动后的下标）。 */
    onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
    onCreateTrack: () -> Unit = {},
    /** 进入路线编辑会话：编辑期的改动只留在内存里，保存时才落盘。 */
    beginRouteEdit: () -> Unit = {},
    /** 结束编辑会话：true = 保存落盘；false = 丢弃并回滚。 */
    endRouteEdit: (Boolean) -> Unit = {},
    onConfigChange: (SimulationConfig) -> Unit,
    onHeartRateStrategyChange: (HeartRateStrategy) -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    onUiThemeChange: (AppUiTheme) -> Unit = {},
    onMonetChange: (Boolean) -> Unit,
    onThemeKeyColorChange: (Int) -> Unit = {},
    onThemePaletteStyleChange: (String) -> Unit = {},
    onThemeColorSpecChange: (String) -> Unit = {},
    onUiScaleChange: (Float) -> Unit = {},
    onFontScaleChange: (Float) -> Unit = {},
    onUseSatelliteMapChange: (Boolean) -> Unit = {},
    onWifiBlockModeChange: (WifiBlockMode) -> Unit = {},
    onHideInRecentsChange: (Boolean) -> Unit = {},
    onNotificationStyleChange: (NotificationStyle) -> Unit = {},
    /** 备份恢复 / 重置 / 清除本地数据后：重新从磁盘读取设置与路线库。 */
    onReloadFromPreferences: () -> Unit = {},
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
    onImportTrack: (Track) -> Unit = {},
    onRequestMockPermission: () -> Unit,
    onOpenOobe: () -> Unit = {},
    openSimulateTick: Int = 0,
) {
    // LSPosed 的服务是异步 bind 的：跟着连接状态自动重检，
    // 冷启动不再需要用户点右上角刷新才能看到「已就绪」。
    val environmentChecks = rememberEnvironmentChecksState()

    val settingsState = SettingsState(
        config = config,
        heartRateStrategy = heartRateStrategy,
        lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
        themeMode = themeMode,
        uiTheme = uiTheme,
        uiScale = uiScale,
        fontScale = fontScale,
        monetEnabled = monetEnabled,
        themeKeyColor = themeKeyColor,
        themePaletteStyle = themePaletteStyle,
        themeColorSpec = themeColorSpec,
        useSatelliteMap = useSatelliteMap,
        wifiBlockMode = wifiBlockMode,
        hideInRecents = hideInRecents,
        notificationStyle = notificationStyle,
    )
    val settingsActions = SettingsActions(
        onConfigChange = onConfigChange,
        onHeartRateStrategyChange = onHeartRateStrategyChange,
        onThemeModeChange = onThemeModeChange,
        onUiThemeChange = onUiThemeChange,
        onUiScaleChange = onUiScaleChange,
        onFontScaleChange = onFontScaleChange,
        onMonetChange = onMonetChange,
        onThemeKeyColorChange = onThemeKeyColorChange,
        onThemePaletteStyleChange = onThemePaletteStyleChange,
        onThemeColorSpecChange = onThemeColorSpecChange,
        onUseSatelliteMapChange = onUseSatelliteMapChange,
        onWifiBlockModeChange = onWifiBlockModeChange,
        onHideInRecentsChange = onHideInRecentsChange,
        onNotificationStyleChange = onNotificationStyleChange,
        onOpenOobe = onOpenOobe,
        onReloadFromPreferences = onReloadFromPreferences,
    )

    var currentPage by remember { mutableIntStateOf(0) }
    var pathStage by remember { mutableIntStateOf(0) }
    var settingsStage by remember { mutableIntStateOf(0) }
    var showPermissionGuide by remember { mutableStateOf(false) }
    var recordExitPromptTick by remember { mutableIntStateOf(0) }
    // 退出模拟的「是否结束作用域进程」确认（issue #33），与 Miuix / MD3E 同一口径。
    val scopeExitContext = LocalContext.current
    val scopeExitScope = rememberCoroutineScope()
    var scopeExitPrompt by remember { mutableStateOf(false) }
    var scopeExitBusy by remember { mutableStateOf(false) }
    var scopeStopExitAfter by remember { mutableStateOf(false) }
    // 记住上次「同时结束作用域进程」的勾选，默认 true（与 Miuix / MD3E 共用偏好）。
    var scopeKillOnExit by remember { mutableStateOf(SettingsStore(scopeExitContext).scopeKillOnExit) }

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

    // GPX / TCX 导入（issue #72）：launcher 在主题壳外创建（路径页需要拿到它），
    // 弹窗则由下方 CouiScope 内的 TrackImportDialogs 渲染，保证 COUI Dialog 规范。
    val trackImport = rememberTrackImportController(onImportTrack = onImportTrack)
    val launchTrackImport = trackImport::launch

    // 路线编辑页的退出确认：返回只弹窗，弹窗里选「保存 / 不保存」才真正退出。
    var editorExitPromptTick by remember { mutableIntStateOf(0) }

    fun startNewRoute() {
        // 先开会话再建草稿：丢弃时快照里没有这条草稿路线，回滚即等于「删掉」。
        beginRouteEdit()
        onCreateTrack()
        pathStage = 1
    }

    fun confirmNewRoute() {
        endRouteEdit(true)
        pathStage = 0
    }

    fun cancelNewRoute() {
        endRouteEdit(false)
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

    fun finishExitSimulation(killScope: Boolean) {
        if (scopeExitBusy) return
        val leavePage = scopeStopExitAfter
        scopeExitBusy = true
        scopeExitScope.launch {
            try {
                if (killScope) {
                    val targets = ScopeTargets.effective(SettingsStore(scopeExitContext))
                    if (targets.isNotEmpty()) {
                        val report = ScopeProcessController.forceStop(scopeExitContext, targets)
                        Toast.makeText(scopeExitContext, report.summary(), Toast.LENGTH_LONG).show()
                    }
                }
                onStop()
                scopeExitPrompt = false
                if (leavePage) {
                    // 先让 COUI 弹窗退场，再切页；同帧切换会和 AnimatedContent 的滑动转场叠在一起。
                    delay(couiDialogLeaveDelayMs)
                    pathStage = 0
                }
            } finally {
                // 退场窗口期间一直占着 busy：提前放开的话，这 300ms 里再按一次返回
                // 会重走一遍返回逻辑，可能二次切页或重弹确认框。
                scopeExitBusy = false
            }
        }
    }

    fun requestStop(exitAfter: Boolean) {
        if (running || paused || distanceMeters > 0.0) {
            scopeStopExitAfter = exitAfter
            scopeExitPrompt = true
        } else if (exitAfter) {
            pathStage = 0
        } else {
            onStop()
        }
    }

    fun exitSimulation() = requestStop(exitAfter = true)

    fun popBack() {
        when {
            showPermissionGuide -> showPermissionGuide = false
            // 法律文档（12–15）返回上一层是「关于」，不是直接退回设置首页。
            settingsStage != 0 -> settingsStage =
                if (settingsStage in COUI_LEGAL_DOC_STAGES) COUI_SETTINGS_STAGE_ABOUT else 0
            pathStage == 1 -> {
                if (running || paused) onStop()
                // 编辑页返回只弹「保存 / 不保存」，未确认前不落盘。
                editorExitPromptTick++
            }
            pathStage == 3 -> {
                if (hasUnsavedRecording) recordExitPromptTick++ else exitRecording()
            }
            pathStage == 2 -> exitSimulation()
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

    val selectPage: (Int) -> Unit = { index ->
        currentPage = index
        pathStage = 0
        settingsStage = 0
        showPermissionGuide = false
    }

    CouiScope(dark = dark) {
        // 导入弹窗必须在 CouiScope 内组合：官方 Dialog 才能拿到 COUI 材质与窗口背景源。
        TrackImportDialogs(
            controller = trackImport,
            config = config,
            dialogStyle = TrackImportDialogStyle.COUI,
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = CouiTheme.colorScheme.background,
            bottomBar = {
                if (!isDetail) {
                    CouiBottomBar(selected = currentPage, onSelect = selectPage)
                }
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CouiTheme.colorScheme.background)
            ) {
            Box(
                modifier = Modifier.fillMaxSize(),
            ) {
                AnimatedContent(
                    targetState = CouiNavKey(currentPage, pathStage, settingsStage, showPermissionGuide),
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
                        val forward = targetState.rank() >= initialState.rank()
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
                ) { (page, path, settings, permissionGuide) ->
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
                                    onTrackReplaceIfUnchanged = onTrackReplaceIfUnchanged,
                                    exitPromptTick = editorExitPromptTick,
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
                                    onBack = ::exitSimulation,
                                    onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                                    onConfigChange = onConfigChange,
                                    onStart = onStart,
                                    onPause = onPause,
                                    onResume = onResume,
                                    onStop = { requestStop(exitAfter = false) },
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
                                        // 录制结果已入库；进编辑页同样开会话，再改只是内存草稿。
                                        if (goToEditor) beginRouteEdit()
                                        pathStage = if (goToEditor) 1 else 0
                                    },
                                    onDiscardAndBack = ::exitRecording,
                                )
    
                                permissionGuide -> CouiPermissionGuideScreen(
                                    checks = environmentChecks.checks,
                                    scrollState = permissionGuideScrollState,
                                    onBack = { showPermissionGuide = false },
                                    onRequestLocation = onRequestPermission,
                                    onRequestMock = onRequestMockPermission,
                                )
    
                                page == 0 -> CouiHomeScreen(
                                    checks = environmentChecks.checks,
                                    scrollState = homeScrollState,
                                    onRecheck = { environmentChecks.recheck() },
                                    onOpenPermissionGuide = { showPermissionGuide = true },
                                )
    
                                page == 1 -> CouiRouteListScreen(
                                    tracks = tracks,
                                    activeTrackId = activeTrackId,
                                    scrollState = routeScrollState,
                                    onCreateRoute = ::startNewRoute,
                                    onImportClick = launchTrackImport,
                                    onSelectTrack = onSelectTrack,
                                    onOpenEditor = { id ->
                                        onSelectTrack(id)
                                        // 编辑已有路线同样进会话：改动只有点「保存」才落盘。
                                        beginRouteEdit()
                                        pathStage = 1
                                    },
                                    onOpenSimulate = { id ->
                                        onSelectTrack(id)
                                        pathStage = 2
                                    },
                                    onOpenRecord = {
                                        // 与 Miuix 一致：进入录制前先结束正在运行/暂停的模拟，
                                        // 避免模拟服务与真实 GPS 录制同时占着会话。
                                        if (running || paused) onStop()
                                        pathStage = 3
                                    },
                                    onRenameTrack = onRenameTrack,
                                    onDeleteTrack = onDeleteTrack,
                                    onMoveTrack = onMoveTrack,
                                )
    
                                else -> CouiSettingsScreen(
                                    state = settingsState,
                                    actions = settingsActions,
                                    stage = settings,
                                    onStageChange = { settingsStage = it },
                                    scrollState = settingsScrollState,
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // 退出模拟确认（issue #33）：两个常规按钮 + 正文勾选框。
        // 用 CouiContentDialog 而不是三动作 Dialog：勾选框需要自定义内容槽，
        // 「取消」也不会再和「仅停止退出」抢同一个 onDismiss。
        val killScopeOnExit = scopeKillOnExit
        CouiContentDialog(
            visible = scopeExitPrompt,
            title = if (scopeStopExitAfter) "结束模拟" else "停止模拟",
            message = "停止后真实定位会立即恢复。目标 App 如果还在运行，会看到坐标从模拟点跳回真实点（可能被判为异常）。",
            dismissLabel = "取消",
            confirmLabel = if (scopeStopExitAfter) "结束模拟" else "停止模拟",
            onConfirm = { finishExitSimulation(killScope = killScopeOnExit) },
            onDismiss = { if (!scopeExitBusy) scopeExitPrompt = false },
            confirmEnabled = !scopeExitBusy,
            content = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            scopeKillOnExit = !scopeKillOnExit
                            SettingsStore(scopeExitContext).scopeKillOnExit = scopeKillOnExit
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = scopeKillOnExit)
                    Column(
                        modifier = Modifier.padding(start = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        CouiText(
                            text = "同时关闭目标运动 App",
                            kind = CouiTextKind.ItemTitle,
                            color = CouiTheme.colorScheme.onSurface,
                        )
                        CouiText(
                            text = "避免真实定位恢复后被检测到坐标瞬间跳回；无 Root 时仅结束后台",
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        )
    }
}

/**
 * COUI 官方底栏。
 *
 * 必须放在 COUI [Scaffold] 的 `bottomBar` 槽位里：
 * 官方 [NavigationBar] 依赖 Scaffold 注入的 `LocalCouiBackdrop`，
 * 自己在外面裸挂会退化成黑玻璃。API 34 以下没有 RuntimeShader，
 * 用同色实心胶囊兜底；Android 14+ 全部走官方三主体浮层。
 */
@Composable
private fun CouiBottomBar(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    if (Build.VERSION.SDK_INT >= 34) {
        CouiBottomBar34(selected = selected, onSelect = onSelect)
    } else {
        CouiPlainBottomBar(selected = selected, onSelect = onSelect)
    }
}

@RequiresApi(34)
@Composable
private fun CouiBottomBar34(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val renderer = remember { runCatching { CouiFloatingRenderer() }.getOrNull() }
    if (renderer == null) {
        CouiPlainBottomBar(selected = selected, onSelect = onSelect)
        return
    }
    val items = listOf(
        CouiNavigationItem(title = "首页", icon = CouiIcons.Filled.Grid),
        CouiNavigationItem(title = "路径", icon = CouiIcons.Filled.Location),
        CouiNavigationItem(title = "设置", icon = CouiIcons.Filled.Setting),
    )
    NavigationBar(
        items = items,
        selectedIndex = selected,
        renderer = renderer,
        dark = CouiTheme.isDark,
        onSelection = onSelect,
    )
}

/** API 31–33 兜底底栏：结构与官方一致（图标 + 10sp 标签），仅没有玻璃材质。 */
@Composable
private fun CouiPlainBottomBar(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val items = listOf(
        CouiIcons.Filled.Grid to "首页",
        CouiIcons.Filled.Location to "路径",
        CouiIcons.Filled.Setting to "设置",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CouiTheme.colorScheme.surface)
            .navigationBarsPadding()
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, (icon, title) ->
            val active = index == selected
            val color = if (active) CouiTheme.colorScheme.accent
            else CouiTheme.colorScheme.onSurfaceVariant
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clickable { onSelect(index) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = color,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.size(4.dp))
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemSummary,
                    color = color,
                )
            }
        }
    }
}
