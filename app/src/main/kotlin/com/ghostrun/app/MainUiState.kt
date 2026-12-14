package com.ghostrun.app

import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimulationConfig

/**
 * 主界面的完整 UI 状态。
 *
 * 之前这 19 个字段是 `MainActivity` 上的 `by mutableStateOf` 实例字段，旋转屏幕/
 * 切深色/系统回收重建时会走一遍「先空态、再读 SharedPreferences」的闪帧。
 * 收进 ViewModel 的 StateFlow 后，配置变更直接复用同一份状态。
 *
 * 说明：
 * - [activeTrack] 与 [effectiveLocation] 是派生值，放在构造期算好，避免每次读取都新建对象；
 * - [recordingState] / [speedHistory] 等原本在 composition 里 collect，现由 ViewModel 统一持有。
 */
data class MainUiState(
    val permissionGranted: Boolean = false,
    val mockPermission: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val activeTrackId: String? = null,
    val config: SimulationConfig = SimulationConfig(),
    val running: Boolean = false,
    val paused: Boolean = false,
    val distanceMeters: Double = 0.0,
    val stepCount: Long = 0L,
    val cadenceSpm: Double = 0.0,
    val loopIndex: Int = 0,
    val heartRateBpm: Int = 0,
    val heartRateStrategy: HeartRateStrategy = HeartRateStrategy.SMART_PROTECT,
    val lastEnabledMaxSpeedMps: Float = SettingsStore.DEFAULT_MAX_SPEED_MPS,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val uiTheme: AppUiTheme = AppUiTheme.MIUIX,
    /**
     * 应用内界面缩放（dp）：1.0 = 系统默认。
     *
     * 只影响 GhostRun 的 Compose 组合，不改系统 density；
     * 和 [fontScale] 一起由根组合的 `LocalDensity` 应用。
     */
    val uiScale: Float = SettingsStore.DEFAULT_UI_SCALE,
    /** 应用内字体缩放（sp）：在系统字号与 [uiScale] 之上再乘一层。 */
    val fontScale: Float = SettingsStore.DEFAULT_FONT_SCALE,
    val monetEnabled: Boolean = false,
    /** 主题色 ARGB；0 = 不指定（设计默认 / 跟随壁纸）。 */
    val themeKeyColor: Int = 0,
    /** materialkolor PaletteStyle 名称。 */
    val themePaletteStyle: String = SettingsStore.DEFAULT_THEME_PALETTE_STYLE,
    /** materialkolor ColorSpec 名称。 */
    val themeColorSpec: String = SettingsStore.DEFAULT_THEME_COLOR_SPEC,
    val useSatelliteMap: Boolean = false,
    val wifiBlockMode: WifiBlockMode = WifiBlockMode.OFF,
    /** 隐身：从「最近任务」里隐藏本应用（Activity 任务级，不影响通知栏）。 */
    val hideInRecents: Boolean = false,
    /** 通知样式：实况通知 / 小米超级岛二选一。 */
    val notificationStyle: NotificationStyle = NotificationStyle.LIVE_UPDATE,
    val recordingState: TrackRecorderState = TrackRecorderState(),
    val gpsProviderEnabled: Boolean = true,
    val simPoint: GeoPoint? = null,
    val speedHistory: List<Double> = emptyList(),
    /**
     * 是否显示首次启动引导（issue #30）。
     *
     * 首启由 [SettingsStore.oobeCompleted] 决定；设置页「首次启动引导」会把这里重新置 true，
     * 只重放引导，不动任何配置。
     */
    val showOobe: Boolean = false,
    /**
     * 「打开模拟页」请求计数。
     *
     * 实况通知 / 常驻通知点进来时由 [MainViewModel.handleIntent] +1，
     * 主壳把这个值当一次事件消费：切到路径 tab 并进入模拟页。
     * 用计数而不是布尔，连续点两次通知也能各触发一次。
     *
     * OOBE 显示期间不会累加：主壳此时没有组合，事件会一直挂在状态里，
     * 等引导结束、主壳第一次组合时被误当成新事件消费。进入 / 退出 OOBE
     * 也会把这个计数清零，保证引导结束一定回到首页。
     */
    val openSimulateTick: Int = 0,
) {
    /** 当前选中路线；id 失效回退首条；空库给一个安全的空路线。 */
    val activeTrack: Track = tracks.firstOrNull { it.id == activeTrackId }
        ?: tracks.firstOrNull()
        ?: Track("", "未命名路线", emptyList(), false, 0L)

    /**
     * 地图上的当前位置。
     *
     * 模拟服务有实时点就用实时点；否则只要「运行中 / 暂停 / 已有里程」就按里程在路线上插值，
     * 这样从后台回到前台、服务刚重启的瞬间也不会把定位图标甩回原点。
     */
    val effectiveLocation: GeoPoint? = simPoint ?: if (running || paused || distanceMeters > 0.0) {
        activeTrack.pointAtDistance(distanceMeters)
    } else {
        null
    }

    /** 传给设置页的共享模型（issue #23）。 */
    fun settingsState(): SettingsState = SettingsState(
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
}

/** 主界面可触发的业务动作；由 [MainViewModel] 实现，Activity 只做转发。 */
interface MainUiActions {
    fun onTrackPointAdd(point: GeoPoint)
    fun onTrackClear()
    fun onTrackToggleLoop(loop: Boolean)

    /**
     * 载入示例跑道。[laps] = 1 → 标准 400m 单圈；2 → 标准 800m（同场地跑两圈）。
     */
    fun onTrackLoadSample(center: GeoPoint, laps: Int)
    fun onTrackReplace(track: Track)

    /**
     * 仅当异步操作开始时的路线仍是当前路线且内容未变化时替换。
     * 用于贴路等后台计算，避免旧结果覆盖用户后来选择或编辑的路线。
     */
    fun onTrackReplaceIfUnchanged(expected: Track, replacement: Track): Boolean
    fun onTrackPointDelete(index: Int)
    fun onSelectTrack(id: String)
    fun onRenameTrack(id: String, name: String)
    fun onDeleteTrack(id: String)

    /** 长按拖拽排序：把第 [fromIndex] 条路线移到 [toIndex]（移动后的下标）。 */
    fun onMoveTrack(fromIndex: Int, toIndex: Int)
    fun onCreateTrack()

    /**
     * 进入路线编辑会话。
     *
     * 编辑页里的加点 / 处理 / 贴路全部只改内存中的路线库，不写盘；
     * 只有点「保存」调到 [endRouteEdit]（commit = true）才真正落盘。
     */
    fun beginRouteEdit()

    /**
     * 结束编辑会话。
     *
     * @param commit true = 保存（把编辑结果写盘）；false = 丢弃（回滚到 [beginRouteEdit]
     *   时的路线库，新建的草稿路线也随之消失）。
     */
    fun endRouteEdit(commit: Boolean)

    fun onSaveRecordedTrack(track: Track)

    /** 导入 GPX / TCX：追加为新路线并选中（issue #72）。 */
    fun onImportTrack(track: Track)

    fun onConfigChange(config: SimulationConfig)
    fun onHeartRateStrategyChange(strategy: HeartRateStrategy)
    fun onThemeModeChange(mode: AppThemeMode)
    fun onUiThemeChange(theme: AppUiTheme)

    /** 应用内界面缩放（dp）。 */
    fun onUiScaleChange(scale: Float)

    /** 应用内字体缩放（sp）。 */
    fun onFontScaleChange(scale: Float)

    fun onMonetChange(enabled: Boolean)
    fun onThemeKeyColorChange(color: Int)
    fun onThemePaletteStyleChange(style: String)
    fun onThemeColorSpecChange(spec: String)
    fun onUseSatelliteMapChange(enabled: Boolean)
    fun onWifiBlockModeChange(mode: WifiBlockMode)

    /** 隐身：最近任务里是否隐藏本应用。 */
    fun onHideInRecentsChange(enabled: Boolean)

    /** 通知样式：实况通知 / 小米超级岛二选一。 */
    fun onNotificationStyleChange(style: NotificationStyle)

    /**
     * 备份恢复 / 重置设置 / 清除全部本地数据之后：重新从磁盘读取全部设置与路线库。
     *
     * 只由设置页「备份与恢复」在写盘完成后调用；普通设置项仍走各自的 setter。
     */
    fun reloadFromPreferences()

    /** 重新进入首次启动引导（issue #30）。 */
    fun onOpenOobe()

    /** 引导结束（完成或跳过）：落盘标记，之后不再主动出现。 */
    fun onFinishOobe()

    fun onStart()
    fun onPause()
    fun onResume()
    fun onStop()

    fun onPrepareRecording()
    fun onStartRecording()
    fun onPauseRecording()
    fun onResumeRecording()
    fun onResetRecording()
    fun onStopRecording()
}
