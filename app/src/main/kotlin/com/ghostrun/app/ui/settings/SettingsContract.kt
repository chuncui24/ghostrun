package com.ghostrun.app.ui.settings

import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.core.sim.SimulationConfig

/**
 * 设置页的共享数据模型。
 *
 * 两套 UI（Miuix / MD3E）之前各有一份 14 参数的入口签名，业务值 + 回调全部平铺，
 * 新增一个设置项要同时改两个签名和两个调用点。这里把「业务值」收进一个不可变模型，
 * 「业务动作」收进 [SettingsActions]，UI 只负责渲染与转发。
 */
data class SettingsState(
    val config: SimulationConfig,
    val heartRateStrategy: HeartRateStrategy,
    val lastEnabledMaxSpeedMps: Float,
    val themeMode: AppThemeMode,
    val uiTheme: AppUiTheme,
    /** 应用内界面缩放（dp）；1.0 = 系统默认。 */
    val uiScale: Float = 1.0f,
    /** 应用内字体缩放（sp）；1.0 = 系统默认。 */
    val fontScale: Float = 1.0f,
    val monetEnabled: Boolean,
    val themeKeyColor: Int = 0,
    val themePaletteStyle: String = "TonalSpot",
    val themeColorSpec: String = "SPEC_2025",
    val useSatelliteMap: Boolean,
    val wifiBlockMode: WifiBlockMode,
    /** 隐身：从「最近任务」里隐藏本应用。 */
    val hideInRecents: Boolean = false,
    /** 通知样式：实况通知 / 小米超级岛二选一。 */
    val notificationStyle: NotificationStyle = NotificationStyle.LIVE_UPDATE,
)

/**
 * 设置页可触发的业务动作。
 *
 * 用「一组 lambda」而不是接口：两套 UI 都只是转发，不需要多态实现，
 * 传值也比匿名 object 更轻。新增设置项时只有这里和两个控件需要加。
 */
class SettingsActions(
    val onConfigChange: (SimulationConfig) -> Unit,
    val onHeartRateStrategyChange: (HeartRateStrategy) -> Unit,
    val onThemeModeChange: (AppThemeMode) -> Unit,
    val onUiThemeChange: (AppUiTheme) -> Unit,
    val onUiScaleChange: (Float) -> Unit = {},
    val onFontScaleChange: (Float) -> Unit = {},
    val onMonetChange: (Boolean) -> Unit,
    val onThemeKeyColorChange: (Int) -> Unit = {},
    val onThemePaletteStyleChange: (String) -> Unit = {},
    val onThemeColorSpecChange: (String) -> Unit = {},
    val onUseSatelliteMapChange: (Boolean) -> Unit,
    val onWifiBlockModeChange: (WifiBlockMode) -> Unit,
    val onHideInRecentsChange: (Boolean) -> Unit = {},
    val onNotificationStyleChange: (NotificationStyle) -> Unit = {},
    /** 重新进入首次启动引导（issue #30）；只重放引导，不改配置。 */
    val onOpenOobe: () -> Unit = {},
    /**
     * 备份恢复 / 重置设置 / 清除全部本地数据之后：重新从磁盘读取设置与路线库。
     *
     * 只由「备份与恢复」页在写盘成功后调用；普通设置项仍走各自 setter，不走这里。
     */
    val onReloadFromPreferences: () -> Unit = {},
)
