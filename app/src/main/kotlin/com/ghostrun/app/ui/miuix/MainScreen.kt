package com.ghostrun.app.ui.miuix

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.app.ui.common.GhostRunLegal
import com.ghostrun.app.ui.import.TrackImportDialogStyle
import com.ghostrun.app.ui.import.TrackImportDialogs
import com.ghostrun.app.ui.import.rememberTrackImportController
import com.ghostrun.app.home.rememberEnvironmentChecksState
import com.ghostrun.app.xposed.ScopeProcessController
import com.ghostrun.app.xposed.ScopeTargets
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimulationConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import androidx.compose.ui.state.ToggleableState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.HomeButton
import top.yukonga.miuix.kmp.icon.symbol.MapAlbum
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import kotlin.math.roundToInt

/**
 * 页面路由。
 *
 * 实现 miuix-nav 的 [NavKey]：NavDisplay 用它做条目身份（contentKey）与 saveable state 命名空间，
 * 所以成员必须是 data class / data object（`toString()` 要值稳定，不能是默认的身份哈希）。
 * 内存栈（[navBackStackOf]）不要求 `@Serializable`，所以不引入 kotlinx.serialization 插件。
 *
 * [rank] 保留给底栏与返回判定；[isDetail] 决定底栏是否隐藏。
 */
private sealed interface MiuixRoute : NavKey {
    val rank: Int

    /** 二级页：隐藏悬浮底栏。 */
    val isDetail: Boolean

    /**
     * 一级页容器（首页 / 路径 / 设置三个 tab 共用这一个 NavDisplay 条目）。
     *
     * 为什么不再用 `TopTab(index)`：三个 tab 各自占一个 contentKey 时，切 tab 只能 `replace`，
     * 而 NavDisplay 的转场挂在 `lastIndex` 上，replace 不触发转场 → 要么瞬切（没有动画），
     * 要么在容器上补整页 alpha（闪白，见 §50）。合成一个条目之后，tab 切换由条目内部的
     * `HorizontalPager` + `springAnimateToPage` 负责（Miuix 官方的 pager 动效），三页并排、
     * 各自不透明底，位移归 pager，全程没有跨页 alpha。
     */
    data object Tabs : MiuixRoute {
        override val rank: Int get() = 0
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

    data object About : MiuixRoute {
        override val rank: Int get() = 34
        override val isDetail: Boolean get() = true
    }

    /** 关于页里的法律文档：docId 对应 [com.ghostrun.app.ui.common.GhostRunLegal] 的文档 id。 */
    data class AboutDoc(val docId: String) : MiuixRoute {
        override val rank: Int get() = 35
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

/**
 * 全局默认转场：几何与 [NavTransitions.MiuixDefault] 一致，但**去掉被覆盖页的 alpha**。
 *
 * §28 禁止跨页 alpha：两个 fillMaxSize 页面之间只要出现一帧半透明，上下两页文字就会互相透视。
 * 所以这里只设 translationX，不设 alpha；压暗也交给 `NavDisplayEffects.dimAmount = 0f` 关掉。
 * 圆角走 `NavDisplayEffects` + [rememberNavSystemCornerRadius]，不在转场里自己裁。
 */
private val ghostRunSlide = navGraphicsTransition(opaqueDepth = 1f) { scope ->
    val w = scope.layoutSize.width.toFloat()
    val d = scope.relativeDepth
    val rtl = scope.layoutDirection == LayoutDirection.Rtl
    if (d <= 0f) {
        // 进入 / 离开栈顶：整幅从尾边滑入（RTL 镜像），吸附到整像素避免抗锯齿边闪烁。
        translationX = ((if (rtl) -1f else 1f) * (-d).coerceIn(0f, 1f) * w).roundToInt().toFloat()
    } else {
        // 被覆盖：向首边视差 1/4 屏，保持不透明。
        translationX = (if (rtl) 1f else -1f) * d.coerceIn(0f, 1f) * w * 0.25f
    }
}

/**
 * 无缝（Expansion）唯一的动效令牌：所有二级页共用同一时长 + 同一曲线。
 *
 * 之前每处 Expansion 吃的是库默认 `NavMotion`（500ms tween + 库内 easing），
 * 再叠加「部分入口没挂源 → 退化成 ghostRunSlide 的滑动」，实机上看起来就是
 * 「每个页面的速率 / 曲率都不一样」。这里把时长、缓动、手势释放的弹簧参数全部收成常量，
 * 任何入口都不允许单独调时间；新增二级页只挂 [expansionTransition] 即可。
 */
private val ghostRunNavMotion = NavMotion(
    // 轻甩返回 / 取消：临界阻尼，不回弹。刚度按 340ms 反推（t ≈ -ln(0.0025)/√k ≈ 0.34s），
    // 与 programmatic 的 340ms tween 对齐：顶栏返回按钮、系统返回键、边缘返回手势三者同速。
    // 之前用 146（≈500ms），实机表现为「点按钮返回快、用手势/系统返回慢」。
    commit = NavSettleSpec.Spring(dampingRatio = 1f, stiffness = 360f, clampOvershoot = true),
    cancel = NavSettleSpec.Spring(dampingRatio = 1f, stiffness = 360f, clampOvershoot = true),
    // 点击 push / pop：固定时长，与源矩形大小无关。
    programmatic = NavSettleSpec.Tween(
        durationMillis = 460,
        easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f),
    ),
)

/**
 * GlassDialog 退场动画的时长（OS4 玻璃弹窗，库内约 300ms）。
 *
 * 退出模拟时如果「关弹窗」和「NavDisplay 收起页面」同帧发生，两个动画会叠在一起：
 * 实机上表现为弹窗还没消失，模拟页已经缩成一张浮在列表上的小卡片。离场前等弹窗退干净。
 */
private const val dialogLeaveDelayMs = 300L

/**
 * 无缝（Expansion）唯一的圆角令牌：所有源都声明同一组圆角，容器也按同一半径收敛。
 *
 * 之前源有 0dp（卡片中段分类行）/ 16dp（胶囊按钮）/ 20dp（玻璃卡）三套半径，
 * 展开第一段（源 → movingRadius）的曲率因此各不相同。统一成控制件圆角 16dp：
 * 源第一帧的贴合误差最多 4dp（同色底，肉眼不可见），但每一处 Expansion 的曲率变化完全一致。
 */
private val ghostRunExpansionCorners = NavTransitionCorners(GhostShapes.control)
private val ghostRunExpansionRadius = GhostShapes.control

// ---------------------------------------------------------------------------private fun miuixSettingsStageTitle(stage: Int): String = when (stage) {
    1 -> "配速"
    2 -> "心率"
    3 -> "定位信号拟真"
    4 -> "反检测"
    5 -> "主题设置"
    6 -> "关于"
    7 -> "目标应用管理"
    8 -> "应用隐身"
    9 -> "通知"
    10 -> "地图与高德 Key"
    11 -> "备份与恢复"
    13 -> "注入与自动化"
    14 -> "性能与悬浮球"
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
    monetEnabled: Boolean,
    /** 主题色 ARGB；0 = 官方默认 / 跟随壁纸。 */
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

    fun refreshChecks() {
        environmentChecks.recheck()
    }

    var recordExitPromptTick by remember { mutableIntStateOf(0) }
    // 路线编辑页的退出确认：返回时只弹窗，不在弹窗里确认就不落盘。
    var editorExitPromptTick by remember { mutableIntStateOf(0) }
    // 退出模拟的「是否结束作用域进程」确认（issue #33）。
    // 真实定位在 onStop 后立即恢复；目标 App 若还活着，会看到坐标从模拟点跳回真实点，
    // 这正是要避免的“瞬移”。所以先杀进程、再停模拟，并在弹窗里把选择权交给用户。
    val scopeExitContext = LocalContext.current
    val scopeExitScope = rememberCoroutineScope()
    var scopeExitPrompt by remember { mutableStateOf(false) }
    var scopeExitBusy by remember { mutableStateOf(false) }
    // true = 这次停止之后还要退出模拟页；false = 只停止、留在页面上。
    var scopeStopExitAfter by remember { mutableStateOf(false) }
    // 弹窗里的勾选项：默认沿用上次选择（首次为 true）。
    var scopeKillOnExit by remember { mutableStateOf(SettingsStore(scopeExitContext).scopeKillOnExit) }

    // miuix-nav 内存栈：NavDisplay 的唯一真源。contentKey 由路由值本身决定，
    // 所以同一个路由值不能在栈里出现两次（否则 reconcile 会抛 IllegalArgumentException）。
    val backStack = remember { navBackStackOf(MiuixRoute.Tabs) }
    val nav = remember(backStack) { NavController(backStack) }

    /** 三个一级 tab 的选中项：不再进 backStack，由 [MiuixRoute.Tabs] 这一条自己持有。 */
    var selectedTopTab by remember { mutableIntStateOf(0) }

    // 新建路线是草稿：进编辑页只是开始，点「保存」才把它落进路线库；
    // 直接返回由编辑会话快照回滚，不需要再单独记草稿 id。
    fun pushRoute(key: MiuixRoute) {
        if (key !in backStack) {
            nav.push(key)
        } else {
            // 已在栈里：回到已有实例（popUntil 恒保留根），不要静默吞掉点击。
            nav.popUntil { it == key }
        }
    }

    /**
     * 分两帧执行的 push。
     *
     * 同一帧里 pop + push 会让 `backStack.lastIndex` 保持不变，`NavDisplay` 的
     * `animateTopTo`（`LaunchedEffect(target)`）不会重启、离开条目又因为
     * `index < currentSize` 被 `renderEntries` 直接过滤掉 —— 结果是**完全没有转场**的瞬切。
     * 所以先让 pop 落地一帧（离开条目开始退场），下一帧再 push（lastIndex 变化 → 真正触发进入转场）。
     */
    var pendingPush by remember { mutableStateOf<MiuixRoute?>(null) }

    /**
     * 一级 tab 的「页面外壳状态」必须和 scrollState 一样活过 tab 切换。
     *
     * tab 切换的动效改成条目内 `HorizontalPager` + `springAnimateToPage`（见 [MiuixRoute.Tabs]），
     * 不再往 NavDisplay 容器上叠整页 alpha（§28 禁止跨页 alpha，叠了就是实机那层灰白闪烁）。
     *
     * 但两个页面同时留在合成里时，另外两个「切回来闪一下」的问题会被放大：
     * 1. `MiuixScrollBehavior` / `TopAppBarState` 是页面内部 remember 的，切走就丢；scrollState 却
     *    提升在 MainScreen。切回一个已经滚过的 tab，第一帧是「大标题完全展开 + 正文已经滚上去」，
     *    第二帧才重新塌下去 —— 就是一次跳动。现在三个 tab 各带一份 behavior+state，切走不丢。
     * 2. 顶栏高度是布局后才量出来的，新页面第一帧 `barHeightPx = 0`，正文会先画在栏底（甚至压住
     *    大标题），下一帧才落到栏下。三个 tab 各记一份上次量到的高度，第二帧起就稳定。
     */
    val homeScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val routeScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val settingsScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val homeBarHeightPx = remember { mutableIntStateOf(0) }
    val routeBarHeightPx = remember { mutableIntStateOf(0) }
    val settingsBarHeightPx = remember { mutableIntStateOf(0) }

    LaunchedEffect(pendingPush) {
        val key = pendingPush ?: return@LaunchedEffect
        withFrameNanos { }
        if (pendingPush == key) {
            pendingPush = null
            pushRoute(key)
        }
    }

    // 实况通知 / 常驻通知点进来：回到「路径」一级页，下一帧再 push 模拟页
    // （同帧 pop + push 会被 NavDisplay 判成 replace → 没有转场）。
    // 路线库为空（服务已停、路线被删）时只落到路径列表，不硬进空模拟页。
    LaunchedEffect(openSimulateTick) {
        if (openSimulateTick <= 0) return@LaunchedEffect
        if (backStack.lastOrNull() == MiuixRoute.Simulate) return@LaunchedEffect
        nav.popUntil { it is MiuixRoute.Tabs }
        // 通知进来先落到「路径」tab，再 push 模拟页；tab 自己的 1/8 位移会被模拟页的展开动画盖住。
        selectedTopTab = 1
        if (tracks.isNotEmpty()) pendingPush = MiuixRoute.Simulate
    }

    fun startNewRoute() {
        // 先开会话再建草稿：丢弃时快照里没有这条草稿路线，回滚即等于「删掉」。
        beginRouteEdit()
        onCreateTrack()
        pushRoute(MiuixRoute.RouteEditor)
    }

    fun confirmNewRoute() {
        endRouteEdit(true)
        nav.pop()
    }

    fun cancelNewRoute() {
        endRouteEdit(false)
        nav.pop()
    }

    /** 编辑页返回：一律先问，弹窗里选「保存 / 不保存」才真正退出。 */
    fun promptEditorExit() {
        editorExitPromptTick++
    }

    // 一级页的滚动状态提升到这里：二级页盖上来时一级页仍被 NavDisplay 保持在合成里，
    // 共用同一个 ScrollState 才能保证返回时位置和离开前完全一致。
    val homeScrollState = rememberScrollState()
    val routeScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()

    // GPX / TCX 导入（issue #72）：launcher 在主题壳外创建（RouteHost 需要拿到它），
    // 弹窗则由下方 MiuixTheme 内的 TrackImportDialogs 渲染，保证 GlassDialog 规范。
    val trackImport = rememberTrackImportController(onImportTrack = onImportTrack)
    val launchTrackImport = trackImport::launch

    // Miuix 只认 MonetSystem / MonetLight / MonetDark 三种取色模式；
    // 选了主题色时也要走 Monet，否则 ThemeController 会忽略 keyColor。
    val paletteActive = monetEnabled || themeKeyColor != 0
    val colorSchemeMode = when (themeMode) {
        AppThemeMode.SYSTEM -> if (paletteActive) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
        AppThemeMode.LIGHT  -> if (paletteActive) ColorSchemeMode.MonetLight  else ColorSchemeMode.Light
        // AMOLED 在 Miuix 侧退化为深色：MIUIX 没有纯黑配色，保持官方 Dark 色板。
        AppThemeMode.DARK,
        AppThemeMode.AMOLED -> if (paletteActive) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
    }
    val miuixPaletteStyle = remember(themePaletteStyle) {
        runCatching { ThemePaletteStyle.valueOf(themePaletteStyle) }
            .getOrDefault(ThemePaletteStyle.TonalSpot)
    }
    val miuixColorSpec = remember(themeColorSpec) {
        if (themeColorSpec.endsWith("2021")) ThemeColorSpec.Spec2021 else ThemeColorSpec.Spec2025
    }
    val miuixKeyColor = if (themeKeyColor != 0) Color(themeKeyColor) else null
    val controller = remember(colorSchemeMode, miuixKeyColor, miuixPaletteStyle, miuixColorSpec) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = miuixKeyColor,
            paletteStyle = miuixPaletteStyle,
            colorSpec = miuixColorSpec,
        )
    }

    val currentRoute: MiuixRoute = backStack.lastOrNull() as? MiuixRoute ?: MiuixRoute.Tabs
    // 底栏选中项：由一级页容器自己持有（tab 切换不再 replace，栈里永远只有一条 Tabs）。
    val selectedTabIndex: Int = selectedTopTab
    val hasUnsavedRecording: Boolean =
        recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()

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
                    // 先让 GlassDialog 退场，再 pop；同帧执行会和 NavDisplay 的收起转场打架。
                    delay(dialogLeaveDelayMs)
                    nav.pop()
                }
            } finally {
                // 退场窗口（弹窗收起 + 300ms + pop）期间必须一直占着 busy：
                // 提前放开的话，这 300ms 里再按一次返回会再走一遍 performBack，
                // 轻则重弹确认框，重则二次 pop 把首页也弹掉。
                scopeExitBusy = false
            }
        }
    }

    fun requestStop(exitAfter: Boolean) {
        // 只有真的跑过（运行中/暂停/已有里程）才值得问；直接进模拟页又立刻退出不该被拦。
        if (running || paused || distanceMeters > 0.0) {
            scopeStopExitAfter = exitAfter
            scopeExitPrompt = true
        } else if (exitAfter) {
            nav.pop()
        } else {
            onStop()
        }
    }

    fun exitSimulation() = requestStop(exitAfter = true)

    fun exitRecording() {
        onStopRecording()
        nav.pop()
    }

    fun selectTopTab(index: Int) {
        val top = backStack.lastOrNull()
        if (top == MiuixRoute.Simulate && (running || paused)) {
            onStop()
        }
        if (top == MiuixRoute.RouteRecord) {
            onStopRecording()
        }
        nav.popUntil { it is MiuixRoute.Tabs }
        if (selectedTopTab != index) {
            selectedTopTab = index
        }
    }

    /** 设置页的 stage 跳转：0 = 回到一级页；其余在设置二级页之间同层替换。 */
    fun openSettingsStage(stage: Int) {
        if (stage <= 0) {
            nav.popUntil { it is MiuixRoute.Tabs }
            return
        }
        val key = MiuixRoute.SettingsPage(stage)
        if (key in backStack) {
            nav.popUntil { it == key }
            return
        }
        if (backStack.lastOrNull() is MiuixRoute.SettingsPage) {
            // 设置 stage 之间：不能同帧 pop + push（会被 NavDisplay 判成 replace → 瞬切），
            // 分两帧执行才能保住原来的滑动转场。
            nav.pop()
            pendingPush = key
        } else {
            nav.push(key)
        }
    }

    fun performBack() {
        when (val top = backStack.lastOrNull()) {
            is MiuixRoute.Tabs -> if (selectedTopTab != 0) selectTopTab(0)
            is MiuixRoute.SettingsPage -> nav.popUntil { it is MiuixRoute.Tabs }
            is MiuixRoute.PermissionGuide -> nav.pop()
            is MiuixRoute.RouteEditor -> promptEditorExit()
            is MiuixRoute.Simulate -> exitSimulation()
            is MiuixRoute.RouteRecord -> {
                if (hasUnsavedRecording) recordExitPromptTick++ else exitRecording()
            }
            else -> nav.pop()
        }
    }

    // 预测性返回由 NavDisplay 接管：手势进度直接驱动 ghostRunSlide 的 relativeDepth，
    // 提交时调 onBack（= performBack），取消时由 NavDisplay 的共享弹簧回位。

    // OS4 底栏：GlassNavigationBar 自己处理「收起/展开」的玻璃动画（visible 参数），
    // 不参与上层布局动画，页面也不会因为底栏高度变化而重排（§29）。

    /**
     * 渲染一个路由对应的页面（含它自己的标题栏）。
     *
     * 定义成 MainScreen 内的局部函数，方便直接拿到全部业务回调；
     * NavDisplay 的 entry<T> 把它当作条目内容，转场时上下两层渲染的是同一套 UI。
     */
    @Composable
    fun RouteHost(route: MiuixRoute) {
        when (route) {
            MiuixRoute.PermissionGuide -> MiuixTabPage(
                title = "权限引导",
                subtitle = "定位、模拟位置与注入能力",
                large = false,
                onBack = { nav.pop() },
            ) { _, topPadding ->
                MiuixPermissionGuideScreen(
                    checks = environmentChecks.checks,
                    onRequestLocation = onRequestPermission,
                    onRequestMock = onRequestMockPermission,
                    onRecheck = { environmentChecks.recheck() },
                    topPadding = topPadding,
                )
            }

            MiuixRoute.About -> MiuixAboutScreen(
                onBack = { nav.pop() },
                onOpenDoc = { pushRoute(MiuixRoute.AboutDoc(it)) },
            )

            is MiuixRoute.AboutDoc -> {
                // 文档页也是标准 Glass 顶栏 + 滚动正文：标题用文件名，副标题固定显示更新日期，
                // 与关于页的卡片列表视觉一脉相承，不在文档正文里再重复标题。
                val doc = GhostRunLegal.byId(route.docId)
                MiuixTabPage(
                    title = doc?.title ?: "法律信息",
                    subtitle = if (doc != null) "最后更新 " + doc.updated else null,
                    large = false,
                    onBack = { nav.pop() },
                ) { connection, topPadding ->
                    if (doc != null) {
                        MiuixLegalDocScreen(
                            doc = doc,
                            nestedScrollConnection = connection,
                            topPadding = topPadding,
                        )
                    }
                }
            }

            MiuixRoute.Tabs -> {
                // 一级 tab 用 Miuix 官方的 pager 方案：HorizontalPager + springAnimateToPage
                // （miuix 文档约定的「点击 tab / 导航项」动效）。三页并排、各自不透明底，
                // 位移由 pager 负责，没有任何跨页 alpha（§28）。
                val tabPagerState = rememberPagerState(initialPage = selectedTopTab) { 3 }
                LaunchedEffect(selectedTopTab) {
                    if (tabPagerState.currentPage != selectedTopTab) {
                        tabPagerState.springAnimateToPage(selectedTopTab)
                    }
                }
                HorizontalPager(
                    state = tabPagerState,
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxSize(),
                ) { index ->
                    when (index) {
                0 -> MiuixTabPage(
                    title = "GhostRun",
                    subtitle = "运行环境",
                    scrollBehavior = homeScrollBehavior,
                    barHeightState = homeBarHeightPx,
                    actions = {
                        GlassIconButton(onClick = { refreshChecks() }) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                                contentDescription = "重新检测",
                                tint = MiuixTheme.colorScheme.onBackground,
                            )
                        }
                    },
                ) { conn, topPadding ->
                    MiuixHomeScreen(
                        checks = environmentChecks.checks,
                        onOpenPermissionGuide = { pushRoute(MiuixRoute.PermissionGuide) },
                        scrollConnection = conn,
                        scrollState = homeScrollState,
                        topPadding = topPadding,
                        bottomPadding = 120.dp,
                        // 首页状态卡本身没有 onClick（不导航），不挂 Expansion 源；
                        // 挂了也永远不会成为 pressed source，只会误导后来的人。
                        // 权限引导行 → 权限页（同 Card 内最后一行）。
                        permissionRowModifier = Modifier.navTransitionSource(
                            MiuixRoute.PermissionGuide,
                            cornerRadius = ghostRunExpansionRadius,
                            containerColor = MiuixTheme.colorScheme.surfaceContainer,
                            corners = ghostRunExpansionCorners,
                            sourceKey = "homePermissionGuide",
                        ),
                    )
                }

                1 -> MiuixTabPage(
                    title = "路径",
                    subtitle = if (tracks.isEmpty()) "还没有路线" else "共 " + tracks.size + " 条路线",
                    scrollBehavior = routeScrollBehavior,
                    barHeightState = routeBarHeightPx,
                    actions = {
                        // 与首页右上角「重新检测」同一个 GlassIconButton：玻璃圆底 + 图标。
                        // 之前两个玻璃胶囊贴太近，是间距问题不是组件问题——第二个补 10dp start padding。
                        // 两个按钮都要挂 Expansion 源：不挂的话 RouteRecord / RouteEditor 只能在库内
                        // 退化成 ghostRunSlide（整幅横滑），和无缝动画的速率、曲率都对不上。
                        // 导入 GPX / TCX（issue #72）：与「录制 / 新建」并排，先导入、再录制、最后新建。
                        GlassIconButton(onClick = launchTrackImport) {
                            Icon(
                                imageVector = Icons.Filled.FileOpen,
                                contentDescription = "导入 GPX / TCX",
                            )
                        }
                        GlassIconButton(
                            onClick = {
                                if (running || paused) onStop()
                                pushRoute(MiuixRoute.RouteRecord)
                            },
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .navTransitionSource(
                                    MiuixRoute.RouteRecord,
                                    cornerRadius = ghostRunExpansionRadius,
                                    corners = ghostRunExpansionCorners,
                                    sourceKey = "routeRecord",
                                ),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Recording.toImageVector(),
                                contentDescription = "录制轨迹",
                            )
                        }
                        GlassIconButton(
                            onClick = ::startNewRoute,
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .navTransitionSource(
                                    MiuixRoute.RouteEditor,
                                    cornerRadius = ghostRunExpansionRadius,
                                    corners = ghostRunExpansionCorners,
                                    sourceKey = "routeCreate",
                                ),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                contentDescription = "新建路线",
                            )
                        }
                    },
                ) { conn, topPadding ->
                    MiuixRouteListScreen(
                        tracks = tracks,
                        activeTrackId = activeTrackId,
                        onCreateRoute = ::startNewRoute,
                        onOpenRecord = {
                            if (running || paused) onStop()
                            pushRoute(MiuixRoute.RouteRecord)
                        },
                        onSelectTrack = onSelectTrack,
                        onOpenEditor = { id ->
                            onSelectTrack(id)
                            // 编辑已有路线同样进会话：改动只有点「保存」才落盘。
                            beginRouteEdit()
                            pushRoute(MiuixRoute.RouteEditor)
                        },
                        onOpenSimulate = { id ->
                            onSelectTrack(id)
                            pushRoute(MiuixRoute.Simulate)
                        },
                        onRenameTrack = onRenameTrack,
                        onDeleteTrack = onDeleteTrack,
                        onMoveTrack = onMoveTrack,
                        scrollConnection = conn,
                        scrollState = routeScrollState,
                        topPadding = topPadding,
                        bottomPadding = 120.dp,
                        // 无缝（Expansion）入口之一：卡片内的「编辑」按钮 → 路线编辑页。
                        // 源必须挂在按钮上，不能挂整张卡：`navTransitionSource` 是「按下的那个源获胜」，
                        // 整卡源覆盖按钮的触控区，动画就会从整张卡扩开，和「模拟」不一致。
                        editButtonModifier = Modifier.navTransitionSource(
                            MiuixRoute.RouteEditor,
                            cornerRadius = ghostRunExpansionRadius,
                            containerColor = MiuixTheme.colorScheme.surfaceContainer,
                            corners = ghostRunExpansionCorners,
                            sourceKey = "routeEdit",
                        ),
                        // 卡片内的「模拟」按钮 → 模拟页：从按钮的胶囊扩展开场。
                        simulateButtonModifier = Modifier.navTransitionSource(
                            MiuixRoute.Simulate,
                            cornerRadius = ghostRunExpansionRadius,
                            containerColor = MiuixTheme.colorScheme.surfaceContainer,
                            corners = ghostRunExpansionCorners,
                            sourceKey = "routeSimulate",
                        ),
                        // 空态「还没有路线」整行 → 编辑页，同样从行本身扩开。
                        createRouteModifier = Modifier.navTransitionSource(
                            MiuixRoute.RouteEditor,
                            cornerRadius = ghostRunExpansionRadius,
                            containerColor = MiuixTheme.colorScheme.surfaceContainer,
                            corners = ghostRunExpansionCorners,
                            sourceKey = "routeCreateEmpty",
                        ),
                    )
                }

                else -> MiuixTabPage(
                    title = "设置",
                    subtitle = "配速、心率、隐身与关于",
                    scrollBehavior = settingsScrollBehavior,
                    barHeightState = settingsBarHeightPx,
                ) { conn, topPadding ->
                    // 组合期先取色：categoryRowModifier 是普通 (Int) -> Modifier 回调，
                    // 在里面直接读 MiuixTheme.colorScheme 会触发 composable 调用错误。
                    val categoryContainerColor = MiuixTheme.colorScheme.surfaceContainer
                    MiuixSettingsScreen(
                        state = settingsState,
                        actions = settingsActions,
                        stage = 0,
                        onStageChange = { openSettingsStage(it) },
                        onOpenAbout = { pushRoute(MiuixRoute.About) },
                        scrollConnection = conn,
                        homeScrollState = settingsScrollState,
                        topPadding = topPadding,
                        bottomPadding = 120.dp,
                        // 七个分类行 → 各自子页的无缝（Expansion）源。
                        // 圆角全部走 ghostRunExpansionCorners：不再按「首行 / 末行 / 中段」各给一套，
                        // 否则同一张卡里点不同行，展开的曲率会各不相同（实机反馈）。
                        // 行本身仍由 Card 负责裁圆角，源只描述展开起点。
                        categoryRowModifier = { stage ->
                            Modifier.navTransitionSource(
                                MiuixRoute.SettingsPage(stage),
                                cornerRadius = ghostRunExpansionRadius,
                                containerColor = categoryContainerColor,
                                corners = ghostRunExpansionCorners,
                                sourceKey = "settingsCategory$stage",
                            )
                        },
                        aboutRowModifier = Modifier.navTransitionSource(
                            MiuixRoute.About,
                            cornerRadius = ghostRunExpansionRadius,
                            containerColor = MiuixTheme.colorScheme.surfaceContainer,
                            corners = ghostRunExpansionCorners,
                            sourceKey = "settingsAbout",
                        ),
                    )
                }
            }
            }
            }

            is MiuixRoute.SettingsPage -> MiuixTabPage(
                title = miuixSettingsStageTitle(route.stage),
                large = false,
                onBack = { nav.popUntil { it is MiuixRoute.Tabs } },
            ) { _, topPadding ->
                MiuixSettingsScreen(
                    state = settingsState,
                    actions = settingsActions,
                    stage = route.stage,
                    onStageChange = { openSettingsStage(it) },
                    topPadding = topPadding,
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
                onTrackReplaceIfUnchanged = onTrackReplaceIfUnchanged,
                onSaveRoute = ::confirmNewRoute,
                exitPromptTick = editorExitPromptTick,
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
                onStop = { requestStop(exitAfter = false) },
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
                    // 退出录制页；选择「去编辑」时下一帧再进编辑页。
                    // 同帧 pop + push 会被 NavDisplay 判成替换（lastIndex 不变 → 无转场），分两帧才真正触发转场。
                    nav.pop()
                    if (goToEditor) {
                        // 录制结果已入库，这里同样进编辑会话：再改也只是内存里的草稿。
                        beginRouteEdit()
                        pendingPush = MiuixRoute.RouteEditor
                    }
                },
                onDiscardAndBack = ::exitRecording,
            )
        }
    }

    MiuixTheme(controller = controller, textStyles = GhostMiuixTextStyles) {
        // 所有二级页共用的无缝（Expansion）转场；containerColor 必须是目标页背景色。
        // 必须在 MiuixTheme {} 内部读：LocalColors 是 staticCompositionLocalOf，
        // 在主题外读到的是库默认浅色 surface，与 app 的深色 / Monet 无关。
        // 时长 / 曲线 / 圆角全部来自 ghostRunNavMotion 与 ghostRunExpansionRadius，
        // 不要在这里或某个 entry 上单独调，否则各处无缝动画又会各走各的。
        // 运行时着色器不可用（API 31-32 / 极老 GPU / 软件渲染）时关闭全部玻璃采样，
        // 避免退化成半透明糊层或离屏图层脏区残留。
        val glassSupported = glassEffectsEnabled()
        val expansionContainerColor = MiuixTheme.colorScheme.surface
        val expansionTransition = remember(expansionContainerColor, glassSupported) {
            if (glassSupported) {
                NavTransitions.expansion(
                    containerColor = expansionContainerColor,
                    cornerRadius = ghostRunExpansionRadius,
                    motion = ghostRunNavMotion,
                )
            } else {
                // API 31-32 上 NavTransitions.expansion 存在局部裁剪/源元素镂空残留，
                // 回退为整幅不透明横滑，保证二级页完整渲染。
                ghostRunSlide
            }
        }

        val backdrop = if (glassSupported) {
            rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
        } else {
            null
        }
        CompositionLocalProvider(
            LocalMiuixBackdrop provides backdrop,
            // Squircle：Miuix 的 Card / Button 等在 shader 可用时走超椭圆轮廓；
            // 和 Gallery 的「Enable Squircle Shapes」同一条路径。
            LocalSquircleEnabled provides true,
        ) {
            Scaffold(
            containerColor = MiuixTheme.colorScheme.surface,
            bottomBar = {
                // 使用 Miuix 自带的 OS4 玻璃底栏；高度恒定，隐藏由 visible 自己完成动画。
                // 不要在外面再包 navigationBarsPadding：GlassNavigationBar 自带底部安全区。
                // 底栏常驻组合（禁止 AnimatedVisibility，否则 Scaffold 的 contentPadding 会突变成 0，
                // 正在跑的页面转场会整块重排，§29）；大屏只做限宽 + 居中。
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassNavigationBar(
                        items = listOf(
                            GlassNavigationItem(
                                icon = MiuixIcons.Symbol.HomeButton.toImageVector(),
                                label = "首页",
                            ),
                            GlassNavigationItem(
                                icon = MiuixIcons.Symbol.MapAlbum.toImageVector(),
                                label = "路径",
                            ),
                            GlassNavigationItem(
                                icon = MiuixIcons.Symbol.Settings.toImageVector(),
                                label = "设置",
                            ),
                        ),
                        selectedIndex = selectedTabIndex,
                        onSelect = { selectTopTab(it) },
                        backdrop = if (glassSupported) backdrop else null,
                        // 用栈顶路由判定：二级页隐藏，返回一级页后恢复。
                        visible = currentRoute.isDetail.not(),
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                    )
                }
            },
        ) {
            // 不使用 Scaffold 的 padding：顶部由每个页面自己的标题栏处理，
            // 底部让内容穿透到悬浮底栏下面（页面自己给滚动内容加底部留白）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MiuixTheme.colorScheme.surface),
            ) {
                // layerBackdrop 挂在 NavDisplay 容器上：玻璃采样的是「页面内容本身」，
                // 而 NavDisplay 的根 Box 正好装着全部条目（含 effects.backdropColor 那一层）。
                NavDisplay(
                    backStack = backStack,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
                    onBack = { performBack() },
                    transition = ghostRunSlide,
                    effects = NavDisplayEffects(
                        enableCornerClip = glassSupported,
                        cornerClipRadius = rememberNavSystemCornerRadius(),
                        cornerClipMode = NavCornerClipMode.Leading,
                        // §28：禁止跨页 alpha，所以不压暗。
                        dimAmount = 0f,
                        // 被覆盖层与滑入层之间露出的那条缝用页面底色填满，保持不透明。
                        backdropColor = MiuixTheme.colorScheme.surface,
                    ),
                ) {
                    entry<MiuixRoute.Tabs> { key ->
                        MiuixPageFrame { RouteHost(key) }
                    }
                    entry<MiuixRoute.SettingsPage>(transition = expansionTransition) { key ->
                        MiuixPageFrame { RouteHost(key) }
                    }
                    entry<MiuixRoute.PermissionGuide>(transition = expansionTransition) {
                        MiuixPageFrame { RouteHost(MiuixRoute.PermissionGuide) }
                    }
                    entry<MiuixRoute.About>(transition = expansionTransition) {
                        MiuixPageFrame { RouteHost(MiuixRoute.About) }
                    }
                    entry<MiuixRoute.AboutDoc>(transition = expansionTransition) { key ->
                        MiuixPageFrame { RouteHost(key) }
                    }
                    entry<MiuixRoute.RouteEditor>(transition = expansionTransition) {
                        MiuixPageFrame { RouteHost(MiuixRoute.RouteEditor) }
                    }
                    entry<MiuixRoute.Simulate>(transition = expansionTransition) {
                        MiuixPageFrame { RouteHost(MiuixRoute.Simulate) }
                    }
                    entry<MiuixRoute.RouteRecord>(transition = expansionTransition) {
                        MiuixPageFrame { RouteHost(MiuixRoute.RouteRecord) }
                    }
                }

                // 三个 NavDisplay 覆盖不到的返回场景（它只在 backStack.size > 1 时接管手势）：
                // 1. 录制页有未保存轨迹时返回只弹确认框 —— 若交给 NavDisplay，提交后栈不变，
                //    共享驱动不会重新落位，页面会卡在跟手位置；
                // 2. 模拟页运行 / 暂停 / 已有里程时返回同样只弹确认框，同一个卡死机制；
                // 3. 非首页 Tab 上返回回首页（历史行为）。
                // 组合在 NavDisplay 之后 → 后注册 → 在共享 dispatcher 的 LIFO 仲裁里优先。
                val blockBackForRecord =
                    currentRoute == MiuixRoute.RouteRecord && hasUnsavedRecording
                // 编辑页同理：返回只弹「保存 / 不保存」，未确认前不落盘，页面也不跟手。
                val blockBackForEditor = currentRoute == MiuixRoute.RouteEditor
                val blockBackForSimulate =
                    currentRoute == MiuixRoute.Simulate && (running || paused || distanceMeters > 0.0)
                val backToHomeTab =
                    backStack.size == 1 && currentRoute == MiuixRoute.Tabs && selectedTopTab != 0
                // 录制页拦截返回：消费掉整个手势（NavDisplay 收不到 progress，页面不会跟手，
                // 也就不存在「卡在跟手位置」），只有 commit 才弹确认框，cancel 什么都不做。
                // 行为变化：录制页有未保存轨迹时，返回手势不再有跟手动画 + 弹性回位。
                PredictiveBackHandler(enabled = blockBackForRecord) { progress ->
                    progress.collect { }
                    recordExitPromptTick++
                }
                // 模拟页同理：没跑过的时候（running/paused/distance 都是 0）拦截是关的，
                // 返回手势仍然由 NavDisplay 正常跟手滑回首页。
                PredictiveBackHandler(enabled = blockBackForEditor) { progress ->
                    progress.collect { }
                    promptEditorExit()
                }
                PredictiveBackHandler(enabled = blockBackForSimulate) { progress ->
                    progress.collect { }
                    exitSimulation()
                }
                BackHandler(enabled = backToHomeTab) { selectTopTab(0) }

                // GPX / TCX 导入弹窗：必须放在根 Scaffold 的 content 内。
                // GlassDialog 默认 renderInRootScaffold，用 Scaffold 提供的 overlay 容器做进出场；
                // 放在 Scaffold 外面（哪怕还在 MiuixTheme 内）会拿不到容器，结果就是「点了没弹窗」。
                TrackImportDialogs(
                    controller = trackImport,
                    config = config,
                    dialogStyle = TrackImportDialogStyle.MIUIX,
                )

                // 退出模拟确认（issue #33）：
                // - 勾选框决定「是否同时结束作用域进程」，选择会落盘、下次沿用；
                // - 底部只有「取消 / 结束模拟」两个按钮，长文案不再挤在按钮里。
                GlassDialog(
                    show = scopeExitPrompt,
                    title = if (scopeStopExitAfter) "结束模拟" else "停止模拟",
                    backdrop = null,
                    onDismissRequest = {
                        if (!scopeExitBusy) scopeExitPrompt = false
                    },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "停止后真实定位会立即恢复。目标 App 如果还在运行，会看到坐标从模拟点跳回真实点（可能被判为异常）。",
                            color = MiuixTheme.colorScheme.onSurfaceSecondary,
                            fontSize = MiuixTheme.textStyles.body1.fontSize,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !scopeExitBusy) {
                                    val next = !scopeKillOnExit
                                    scopeKillOnExit = next
                                    SettingsStore(scopeExitContext).scopeKillOnExit = next
                                }
                                .padding(top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                state = ToggleableState(scopeKillOnExit),
                                onClick = null,
                            )
                            Column(modifier = Modifier.padding(start = 12.dp)) {
                                Text(
                                    text = "同时关闭目标运动 App",
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = MiuixTheme.textStyles.body1.fontSize,
                                )
                                Text(
                                    text = "避免真实定位恢复后被检测到坐标瞬间跳回；无 Root 时仅结束后台",
                                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                                )
                            }
                        }
                        MiuixDialogActions(
                            dismissText = "取消",
                            confirmText = when {
                                scopeExitBusy -> "处理中…"
                                scopeStopExitAfter -> "结束模拟"
                                else -> "停止模拟"
                            },
                            onDismiss = { if (!scopeExitBusy) scopeExitPrompt = false },
                            onConfirm = { finishExitSimulation(killScope = scopeKillOnExit) },
                            confirmEnabled = !scopeExitBusy,
                        )
                    }
                }
            }
        }
        }
    }
}

/**
 * 大屏限宽 + 留白：内容水平居中，最大 840dp。
 *
 * 窄屏（宽度 < 840dp）行为完全不变；平板/桌面上只是不再把内容拉满整屏。
 * 不改页面内部结构，只包一层。
 */
@Composable
private fun MiuixPageFrame(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 每页自带不透明底：NavDisplay 只有一层全局 backdropColor（静止时被不透明的栈顶页盖住），
            // NavEntryHost 的 entryModifier / contentModifier 都不带背景，dimAmount = 0f 也没有遮罩；
            // opaqueDepth = 1f 保留的被覆盖页会从上层页的透明区透出来（§28「控件堆叠」）。
            .background(MiuixTheme.colorScheme.surface),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
        ) {
            content()
        }
    }
}

/**
 * 顶部栏 + 内容。
 *
 * 按 Miuix Gallery 的 `TopAppBar Style = Glass` 规范：使用 [GlassTopAppBar]，
 * 大标题随滚动折叠、按钮是玻璃胶囊（[GlassIconButton] 继承栏材质）。
 *
 * 关键约束：玻璃栏不能复用页面外层 `LocalMiuixBackdrop`——它自身的采样层里包含这条栏，
 * 会形成自采样递归（RenderThread 在 `MiBackgroundBlurBlend` 栈溢出）。所以这里单独建一份
 * `barBackdrop`，只录「标题栏以下的内容」，玻璃只采样它；`progressiveBlur` 让栏底出现
 * Miuix 的渐进模糊带。
 */
@Composable
private fun MiuixTabPage(
    title: String,
    subtitle: String? = null,
    large: Boolean = true,
    onBack: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    /**
     * 一级 tab 从 MainScreen 传入，和 scrollState 一起活过 `replace`；
     * 二级页传 null，用页面自己的。
     */
    scrollBehavior: ScrollBehavior? = null,
    /** 同上：一级 tab 各记一份上次量到的栏高，避免切回来的第一帧正文压在栏底。 */
    barHeightState: MutableIntState? = null,
    content: @Composable (NestedScrollConnection, Dp) -> Unit,
) {
    val behavior = scrollBehavior ?: MiuixScrollBehavior()
    val glassSupported = glassEffectsEnabled()
    val surface = MiuixTheme.colorScheme.surface
    val barBackdrop = if (glassSupported) {
        rememberLayerBackdrop(backgroundColor = surface)
    } else {
        null
    }
    // 栏的高度要在布局后才知道；内容用同一份高度做滚动内容的内边距，
    // 因此首屏内容正好落在栏下方，往上滑时才钻进栏底（OS4 的穿透）。
    val density = LocalDensity.current
    val measuredBarHeightPx = barHeightState ?: remember { mutableIntStateOf(0) }
    val barHeight = with(density) { measuredBarHeightPx.intValue.toDp() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 页内根也不透明：与 MiuixPageFrame 的外层底色一致，避免转场时透出被覆盖页。
            .background(surface),
    ) {
        // 内容铺满整页并单独录玻璃采样；标题栏浮在上面，才能采样到「内容钻进栏底」的画面。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (barBackdrop != null) Modifier.layerBackdrop(barBackdrop) else Modifier),
        ) {
            content(behavior.nestedScrollConnection, barHeight)
        }
        // OS4 顶部渐变模糊带：独立于库内 GlassTopAppBar 的滚动判定，页面一滚动就生效。
        // 高度必须严格等于栏高（内容 topPadding 也是它），带子不能压到首屏正文上。
        MiuixOs4TopBlurBand(
            backdrop = barBackdrop,
            modifier = Modifier.align(Alignment.TopCenter),
            height = barHeight,
        )
        GlassTopAppBar(
            title = title,
            largeTitle = title,
            subtitle = subtitle.orEmpty(),
            expandable = large,
            scrollBehavior = behavior,
            backdrop = barBackdrop,
            // 渐变模糊由上面的 MiuixOs4TopBlurBand 统一负责，避免两层带子叠加后过度发灰。
            progressiveBlur = false,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { measuredBarHeightPx.intValue = it.height },
            navigationIcon = {
                if (onBack != null) {
                    GlassIconButton(onClick = onBack) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                            contentDescription = "返回",
                        )
                    }
                }
            },
            actions = { actions?.invoke(this) },
        )
    }
}
