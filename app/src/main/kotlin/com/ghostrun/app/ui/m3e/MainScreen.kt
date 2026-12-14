package com.ghostrun.app.ui.m3e

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.home.rememberEnvironmentChecksState
import com.ghostrun.app.ui.RouteEditorScreen
import com.ghostrun.app.ui.RouteSimulateScreen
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
import com.itos.coui.backdrop.ProvideCouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar as CouiNavigationBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** 弹窗退场时长：退出模拟时等它走完再切页，避免两段动画叠在同一个位置。 */
private const val m3eDialogLeaveDelayMs = 300L

/**
 * AnimatedContent 的页面键：四个维度都要参与，否则切到不参与的那个维度时没有转场。
 *
 * `settings` 必须在这里（设置子页靠它触发滑动转场，内容也读这份快照而不是实时状态）；
 * `permissionGuide` 之前漏了 —— 打开 / 退出权限引导页时 targetState 不变，
 * 页面会直接硬切，和外层状态对不上。
 */
private data class M3eNavKey(
    val page: Int,
    val path: Int,
    val settings: Int,
    val permissionGuide: Boolean,
) {
    /** 谁更「靠里」：决定这次切换算前进还是返回。 */
    fun rank(): Int = page * 1000 + path * 100 + settings * 10 + if (permissionGuide) 1 else 0
}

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
    /** 主题色 ARGB；0 = 设计默认 / 跟随壁纸。 */
    themeKeyColor: Int = 0,
    themePaletteStyle: String = "TonalSpot",
    themeColorSpec: String = "SPEC_2025",
    /** 应用内界面缩放（dp）；1.0 = 系统默认。 */
    uiScale: Float = SettingsStore.DEFAULT_UI_SCALE,
    /** 应用内字体缩放（sp）；1.0 = 系统默认。 */
    fontScale: Float = SettingsStore.DEFAULT_FONT_SCALE,
    useSatelliteMap: Boolean = false,
    wifiBlockMode: com.ghostrun.app.data.WifiBlockMode = com.ghostrun.app.data.WifiBlockMode.OFF,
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
    onTrackPointDelete: (Int) -> Unit,
    onSelectTrack: (String) -> Unit = {},
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onDeleteTrack: (String) -> Unit = {},
    /** 长按拖拽排序：把第 from 条移到第 to 条（移动后的下标）。 */
    onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
    onCreateTrack: () -> Unit = {},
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
    onWifiBlockModeChange: (com.ghostrun.app.data.WifiBlockMode) -> Unit = {},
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
    /** 设置页「首次启动引导」重入入口（issue #30）。 */
    onOpenOobe: () -> Unit = {},
    /** 通知点进来时 +1：主壳切到「路径 → 模拟」。 */
    openSimulateTick: Int = 0,
    /** 设计原语：MD3E 或 COUI（第三套 ColorOS 皮肤）。 */
    skin: M3eSkin = M3eSkin.MD3E,
) {
    // LSPosed 的服务是异步 bind 的：跟着连接状态自动重检，
    // 冷启动不再需要用户点右上角刷新才能看到「已就绪」。
    val environmentChecks = rememberEnvironmentChecksState()

    // 设置页共享模型（issue #23）：业务值与动作不再平铺成 14 个参数。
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
    // pathStage：0 = 路线列表；1 = 编辑；2 = 模拟；3 = 真实路径录制。
    var pathStage by remember { mutableIntStateOf(0) }
    var settingsStage by remember { mutableIntStateOf(0) }
    var showPermissionGuide by remember { mutableStateOf(false) }
    // 录制页「有未保存轨迹时先弹确认」的触发计数：返回手势/返回键只负责 +1，
    // 由录制页自己决定弹不弹（与 Miuix 侧 recordExitPromptTick 同一做法）。
    var recordExitPromptTick by remember { mutableIntStateOf(0) }
    // 退出模拟的「是否结束作用域进程」确认（issue #33），与 Miuix 侧同一口径。
    val scopeExitContext = LocalContext.current
    val scopeExitScope = rememberCoroutineScope()
    var scopeExitPrompt by remember { mutableStateOf(false) }
    var scopeExitBusy by remember { mutableStateOf(false) }
    var scopeStopExitAfter by remember { mutableStateOf(false) }
    // 记住上次「同时结束作用域进程」的勾选，默认 true（和 Miuix 侧同一份偏好）。
    var scopeKillOnExit by remember { mutableStateOf(SettingsStore(scopeExitContext).scopeKillOnExit) }

    // 实况通知 / 常驻通知点进来：直接落到「路径 → 模拟」。
    // 没有可用路线（服务已停、路线被删）时退回路径列表，不硬进空模拟页。
    LaunchedEffect(openSimulateTick) {
        if (openSimulateTick <= 0) return@LaunchedEffect
        settingsStage = 0
        showPermissionGuide = false
        currentPage = 1
        pathStage = if (tracks.isNotEmpty()) 2 else 0
    }

    // 滚动状态提升到这里：转场期间旧页仍被 AnimatedContent 保持在合成里，
    // 共用同一个 ScrollState 才能保证返回时位置和离开前完全一致（与 Miuix 侧同一思路）。
    val homeScrollState = rememberScrollState()
    val routeScrollState = rememberScrollState()
    val permissionGuideScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()
    val settingsSubPageScrollState = rememberScrollState()

    // GPX / TCX 导入（issue #72）：launcher 在主题壳外创建，弹窗在 M3eTheme 内渲染。
    val trackImport = rememberTrackImportController(onImportTrack = onImportTrack)
    val launchTrackImport = trackImport::launch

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
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }

    val isDetail = pathStage != 0 || settingsStage != 0 || showPermissionGuide
    val navBarSpace = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // 与 Miuix 侧 hasUnsavedRecording 同一口径：有进度就别让返回手势直接把人踢出录制页。
    val hasUnsavedRecording: Boolean =
        recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()

    /** 退出录制页：必须先停服务（MockLocationService 停止 + TestProviderManager.unregister + 落盘复位）。 */
    fun exitRecording() {
        onStopRecording()
        pathStage = 0
    }

    // 预测性返回：手势进行中只把 progress 喂给「当前页」（转场静止时 AnimatedContent 里
    // 只有当前页），不做任何跨页 alpha；松手提交走原来的 pop 逻辑，取消则回弹。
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
                    // 先让弹窗退场，再切页；同帧切换会和 AnimatedContent 的滑动转场叠在一起。
                    delay(m3eDialogLeaveDelayMs)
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
            pathStage == 1 -> {
                if (running || paused) onStop()
                cancelNewRoute()
            }
            pathStage == 3 -> {
                // 有进度时只弹确认（录制页自己监听 recordExitPromptTick）；没进度直接退。
                if (hasUnsavedRecording) recordExitPromptTick++ else exitRecording()
            }
            pathStage == 2 -> exitSimulation()
            pathStage != 0 -> {
                if (running || paused) onStop()
                pathStage = 0
            }
            // 法律文档（阶段 12–15）返回上一层是「关于」，而不是直接退回设置首页。
            else -> settingsStage =
                if (settingsStage in M3E_LEGAL_DOC_STAGES) M3E_SETTINGS_STAGE_ABOUT else 0
        }
    }

    PredictiveBackHandler(enabled = isDetail) { progress ->
        try {
            backGestureActive = true
            progress.collect { backProgress = it.progress }
            // 手势提交：交给原有 pop 逻辑，缩放/圆角/阴影由下面的回弹动画归位。
            backGestureActive = false
            popBack()
        } catch (e: CancellationException) {
            // 手势取消：不 pop，交给回弹动画回到 0。
            backGestureActive = false
        }
    }

    // 手势结束（取消或提交）后把 progress 平滑收回到 0，避免页面"啪"地跳回原尺寸。
    LaunchedEffect(backGestureActive) {
        if (!backGestureActive && backProgress > 0f) {
            animate(backProgress, 0f, animationSpec = tween(200)) { value, _ ->
                backProgress = value
            }
        }
    }

    val couiSkin = skin == M3eSkin.COUI
    // COUI 底栏是真正的玻璃材质，需要一份「不含底栏自身」的页面图层做采样。
    val navBackdrop = rememberCouiBackdrop(diagnosticName = "m3e-nav")
    // RuntimeShader 创建可能失败（ROM 裁剪）：失败就退回 MD3E 药丸底栏，不崩。
    // 只有真的走 COUI 皮肤才建：MD3E 皮肤下无条件创建会白编译一份用不上的 AGSL 着色器。
    val couiNavRenderer = remember(couiSkin) {
        if (couiSkin && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { CouiFloatingRenderer() }.getOrNull()
        } else {
            null
        }
    }

    M3eTheme(
        dark = dark,
        monet = monetEnabled && !couiSkin,
        keyColor = themeKeyColor,
        paletteStyle = themePaletteStyle,
        colorSpec = themeColorSpec,
        amoled = themeMode == AppThemeMode.AMOLED && !couiSkin,
        skin = skin,
    ) {
        TrackImportDialogs(
            controller = trackImport,
            config = config,
            dialogStyle = TrackImportDialogStyle.MATERIAL,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (couiSkin) Modifier.couiBackdrop(navBackdrop) else Modifier),
            ) {
            AnimatedContent(
                targetState = M3eNavKey(currentPage, pathStage, settingsStage, showPermissionGuide),
                // 预测性返回的几何：手势进行中容器里只有当前页，所以这层变换只作用在当前页上，
                // 不涉及任何 alpha（§28 禁止跨页半透明）。p = 0 时是无圆角矩形 + 零阴影，等于没加。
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
                    // 与 Miuix 侧同一套「只有一页在动」几何：旧页原地不动，避免被裁掉标题、
                    // 也避免两页各露一半的接缝。两页都不透明，不做 alpha 交叉。
                    val forward = targetState.rank() >= initialState.rank()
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
            ) { (page, path, stage, guide) ->
                // 大屏限宽 + 留白：内容水平居中、最大 840dp；窄屏（< 840dp）行为完全不变。
                // 只包一层，不改页面内部结构（与 Miuix 侧 MiuixPageFrame 同一做法）。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxSize()
                            // 每页自带不透明底：转场时下层页不能从上层页透出来（§28）。
                            .background(MaterialTheme.colorScheme.background)
                            // 编辑页 / 模拟页 / 录制页要沉浸：地图铺到状态栏后面，页头自己加 statusBarsPadding；
                            // 其他页面仍从这里统一让出状态栏。
                            .then(if (path == 1 || path == 2 || path == 3) Modifier else Modifier.statusBarsPadding())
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
                            onTrackReplaceIfUnchanged = onTrackReplaceIfUnchanged,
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
                            onBack = ::exitSimulation,
                            onToggleSatelliteMap = { onUseSatelliteMapChange(!useSatelliteMap) },
                            onConfigChange = onConfigChange,
                            onStart = onStart,
                            onPause = onPause,
                            onResume = onResume,
                            onStop = { requestStop(exitAfter = false) },
                            onRequestMockPermission = onRequestMockPermission,
                        )

                        path == 3 -> M3eRouteRecordScreen(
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
                                // m3e 的页面状态是单个 pathStage 整数，不存在 Miuix 那边
                                // 「同帧 pop+push 被判成 replace」的问题，直接落到目标页即可：
                                // 保存后进编辑页（1），否则回列表（0）。
                                pathStage = if (goToEditor) 1 else 0
                            },
                            onDiscardAndBack = ::exitRecording,
                        )

                        guide -> M3ePermissionGuideScreen(
                            checks = environmentChecks.checks,
                            scrollState = permissionGuideScrollState,
                            onBack = { showPermissionGuide = false },
                            onRequestLocation = onRequestPermission,
                            onRequestMock = onRequestMockPermission,
                        )

                        page == 0 -> M3eHomeScreen(
                            checks = environmentChecks.checks,
                            scrollState = homeScrollState,
                            onRecheck = { environmentChecks.recheck() },
                            onOpenPermissionGuide = { showPermissionGuide = true },
                        )

                        page == 1 -> M3eRouteListScreen(
                            tracks = tracks,
                            activeTrackId = activeTrackId,
                            scrollState = routeScrollState,
                            onCreateRoute = ::startNewRoute,
                            onImportClick = launchTrackImport,
                            onSelectTrack = onSelectTrack,
                            onOpenEditor = { id ->
                                onSelectTrack(id)
                                pathStage = 1
                            },
                            onOpenSimulate = { id ->
                                onSelectTrack(id)
                                pathStage = 2
                            },
                            onOpenRecord = {
                                // 与 Miuix / COUI 一致：进入录制前先结束正在运行 / 暂停的模拟，
                                // 否则模拟服务与真实 GPS 录制会同时占着会话。
                                if (running || paused) onStop()
                                pathStage = 3
                            },
                            onRenameTrack = onRenameTrack,
                            onDeleteTrack = onDeleteTrack,
                            onMoveTrack = onMoveTrack,
                        )

                        else -> M3eSettingsScreen(
                            state = settingsState,
                            actions = settingsActions,
                            homeScrollState = settingsScrollState,
                            subPageScrollState = settingsSubPageScrollState,
                            // 必须用 AnimatedContent 解构出来的 stage：
                            // 用外层的 settingsStage 会让「正在退出的那一页」也渲染成新页面，
                            // 转场看起来就是「新页从自己身上滑过去」。
                            stage = stage,
                            onStageChange = { settingsStage = it },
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
                if (couiSkin && Build.VERSION.SDK_INT >= 34 && couiNavRenderer != null) {
                    // ColorOS 悬浮胶囊底栏：玻璃材质由 COUI 自己画，页面图层只负责提供采样源。
                    // 低版本（31–33）没有 RuntimeShader，退回 MD3E 药丸底栏。
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        ProvideCouiBackdrop(navBackdrop) {
                            CouiNavigationBar(
                                renderer = couiNavRenderer,
                                items = M3eCouiNavItems,
                                selectedIndex = currentPage,
                                onSelection = selectPage,
                            )
                        }
                    }
                } else {
                    M3eFloatingNavBar(
                        selected = currentPage,
                        onSelect = selectPage,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(
                                start = M3eSpace.d24,
                                end = M3eSpace.d24,
                                bottom = navBarSpace + M3eSpace.d12,
                            ),
                    )
                }
            }

            if (scopeExitPrompt) {
                // 退出模拟确认（issue #33）：
                // - dismiss「取消」：留在模拟页；
                // - confirm「结束模拟」：停服务、退页，是否顺带结束作用域进程由正文勾选框决定。
                // 两个常规按钮 + 正文勾选框，避免三按钮把文案挤到换行。
                val killScopeOnExit = scopeKillOnExit
                M3eConfirmDialog(
                    title = if (scopeStopExitAfter) "结束模拟" else "停止模拟",
                    text = "停止后真实定位会立即恢复。目标 App 如果还在运行，会看到坐标从模拟点跳回真实点（可能被判为异常）。",
                    confirmLabel = if (scopeStopExitAfter) "结束模拟" else "停止模拟",
                    onConfirm = { finishExitSimulation(killScope = killScopeOnExit) },
                    onDismiss = { if (!scopeExitBusy) scopeExitPrompt = false },
                    confirmEnabled = !scopeExitBusy,
                    extraContent = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scopeKillOnExit = !scopeKillOnExit
                                    SettingsStore(scopeExitContext).scopeKillOnExit = scopeKillOnExit
                                }
                                .padding(vertical = M3eSpace.d6),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = scopeKillOnExit,
                                onCheckedChange = null,
                            )
                            Column(
                                modifier = Modifier.padding(start = M3eSpace.d6),
                                verticalArrangement = Arrangement.spacedBy(M3eSpace.d2),
                            ) {
                                Text(
                                    text = "同时关闭目标运动 App",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = LocalTextStyle.current.merge(M3eType.body),
                                )
                                Text(
                                    text = "避免真实定位恢复后被检测到坐标瞬间跳回；无 Root 时仅结束后台",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = LocalTextStyle.current.merge(M3eType.bodySmall),
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

/** COUI 底栏条目：未选中用 Outlined，选中换 Filled（ColorOS 的配对规则）。 */
private val M3eCouiNavItems = listOf(
    CouiNavigationItem(title = "首页", icon = Icons.Outlined.Home, selectedIcon = Icons.Filled.Home),
    CouiNavigationItem(title = "路径", icon = Icons.Outlined.Map, selectedIcon = Icons.Filled.Map),
    CouiNavigationItem(title = "设置", icon = Icons.Outlined.Settings, selectedIcon = Icons.Filled.Settings),
)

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
        // 大屏限宽：胶囊最大 560dp 并水平居中（外层 align 已做居中）；
        // 窄屏（< 560dp + 左右留白）行为完全不变。
        modifier = modifier.widthIn(max = 560.dp).fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = M3eSpace.d10, vertical = M3eSpace.d8),
            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d6),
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
                            Spacer(modifier = Modifier.size(M3eSpace.d6))
                            Text(
                                text = item.label,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                style = LocalTextStyle.current.merge(M3eType.navLabel),
                            )
                        }
                    }
                }
            }
        }
    }
}
