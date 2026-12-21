package com.ghostrun.app.data

import android.content.Context
import android.content.SharedPreferences
import com.ghostrun.core.sim.HeartRateProfile
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SimulationConfig

/**
 * Health Connect 心率拦截策略（供设置页与 Xposed 跨进程共享）。
 */
enum class HeartRateStrategy {
    /** 智能防护（推荐）：仅当真实外设写入静息心率时原地替换为拟合运动心率。 */
    SMART_PROTECT,
    /** 强制注入：无真实记录时也构造同源心率记录。 */
    FORCE_INJECT,
    /** 关闭：不拦截 Health Connect 心率查询。 */
    DISABLED,
}

/**
 * 模拟期间的 WiFi 处理策略（设置页 → Service / LSPosed 模块跨进程共享）。
 *
 * 本任务只把选择落盘并传给 Service 字段，实际 WiFi 动作由后续任务实现。
 */
enum class WifiBlockMode {
    /** 不处理：保持系统默认 WiFi 状态。 */
    OFF,
    /** 系统关闭 WiFi：模拟期间直接关掉整机 WiFi（需 root，影响所有应用）。 */
    SYSTEM_OFF,
    /** 仅对目标 App 隐藏：只对目标进程伪装 WiFi 已断开（实验）。 */
    HOOK_TARGET,
}

/**
 * Miuix 主题外观模式。
 */
enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,

    /** 纯黑：强制深色，并把背景 / 卡片表面压成纯黑（对齐 SukiSU Nova 的 AMOLED 模式）。 */
    AMOLED,
}

/**
 * App 界面风格（同一应用内共存的两套 UI）。
 *
 * 默认 Miuix：原 miuix flavor 是完整实现；MD3E 为原 m3e flavor 的 Material3 简版。
 * 偏好落在与模拟配置相同的 SharedPreferences 里，切换后冷启动仍然保留。
 */
enum class AppUiTheme {
    MIUIX,
    MD3E,

    /** ColorOS 17 风格（COUI-Kit）：与 MD3E 共用页面结构，换成 COUI 的组件与色板。 */
    COUI,
}

/**
 * 通知样式：实况通知 / 小米超级岛二选一（设置页「通知」）。
 *
 * - [LIVE_UPDATE]：Android 16+（API 36.0+）的 `ProgressStyle` 原生实况通知，
 *   ColorOS 16+ 会自动渲染为流体云胶囊与卡片；系统不支持或未授权时退化为普通常驻通知。
 * - [HYPER_ISLAND]：小米焦点通知 / 超级岛（`miui.focus.param`），卡片由系统按模板排版；
 *   需要 HyperOS 3+ 与焦点通知权限，不支持时同样退化为普通常驻通知。
 *
 * 两条通知互斥：同一时间只发一种，避免两张岛卡片互相打架。
 */
enum class NotificationStyle {
    LIVE_UPDATE,
    HYPER_ISLAND,
}

/**
 * 设置持久化。
 *
 * 关键约束（HANDOFF round3 §3.5）：
 * **UI 和 Service 必须用同一套 SharedPreferences + 同一套 key**，
 * 否则设置页改的参数 Service 读不到，或者反过来。
 *
 * key 名与 [com.ghostrun.app.service.MockLocationService] 的 companion
 * 里的 KEY_SPEED / KEY_MAX_SPEED / KEY_LOOPS 保持一致；
 * Service 那边是 private，这里用同名常量复刻，改一处必须同步改另一处。
 *
 * 其余参数（步频/步幅/GNSS 抖动/路径抖动）目前只有 UI 用，
 * Service 侧走 SimulationConfig 默认值；接入 Service 时再把这些读进去。
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 配速模式：CADENCE（步频优先）或 SPEED（速度优先）。 */
    var pacingMode: PacingMode
        get() = runCatching {
            PacingMode.valueOf(prefs.getString(KEY_PACING_MODE, PacingMode.CADENCE.name)!!)
        }.getOrDefault(PacingMode.CADENCE)
        set(value) {
            prefs.edit().putString(KEY_PACING_MODE, value.name).apply()
        }

    /** 目标速度，m/s。 */
    var targetSpeedMps: Float
        get() = prefs.getFloat(KEY_SPEED, 2.8f)
        set(value) {
            prefs.edit().putFloat(KEY_SPEED, value).apply()
        }

    /** 基准步频，步/分。 */
    var baseCadenceSpm: Float
        get() = prefs.getFloat(KEY_CADENCE, 172f)
        set(value) {
            prefs.edit().putFloat(KEY_CADENCE, value).apply()
        }

    /** 步幅，米/步。 */
    var strideMeters: Float
        get() = prefs.getFloat(KEY_STRIDE, 0.85f)
        set(value) {
            prefs.edit().putFloat(KEY_STRIDE, value).apply()
        }

    /** 圈数。 */
    var loopCount: Int
        get() = prefs.getInt(KEY_LOOPS, 1)
        set(value) {
            prefs.edit().putInt(KEY_LOOPS, value.coerceAtLeast(1)).apply()
        }

    /**
     * 最大速度上限，m/s；未设置时默认开启 5.0 m/s，0 = 不限。
     *
     * 读盘必须钳制：`SimulationConfig` 对这个字段有 `require`（0 或 0.1..12），
     * 而 `MainViewModel` 在构造时就调 [toSimulationConfig]——一份 `max_speed=0.05`
     * 的备份（或手改过的值）会让 App 每次启动都崩，且界面出不来、无法自愈。
     */
    var maxSpeedMps: Float
        get() {
            val raw = if (prefs.contains(KEY_MAX_SPEED)) {
                prefs.getFloat(KEY_MAX_SPEED, DEFAULT_MAX_SPEED_MPS)
            } else {
                DEFAULT_MAX_SPEED_MPS
            }
            return if (raw == 0f || raw in MIN_MAX_SPEED_MPS..MAX_MAX_SPEED_MPS) raw else DEFAULT_MAX_SPEED_MPS
        }
        set(value) {
            val editor = prefs.edit().putFloat(KEY_MAX_SPEED, value)
            if (value > 0f) {
                editor.putFloat(KEY_LAST_MAX_SPEED, value)
            }
            editor.apply()
        }

    /** 关闭限速前最后一次有效上限，用于重新开启限速时恢复。 */
    var lastEnabledMaxSpeedMps: Float
        get() = prefs.getFloat(KEY_LAST_MAX_SPEED, DEFAULT_MAX_SPEED_MPS).coerceIn(1f, 12f)
        set(value) {
            prefs.edit().putFloat(KEY_LAST_MAX_SPEED, value.coerceIn(1f, 12f)).apply()
        }

    /** 卫星数抖动幅度 0~1。 */
    var gnssSatelliteJitterRatio: Float
        get() = prefs.getFloat(KEY_GNSS_JITTER, 0.18f)
        set(value) {
            prefs.edit().putFloat(KEY_GNSS_JITTER, value.coerceIn(0f, 1f)).apply()
        }

    /** 轨迹横向抖动，米。 */
    var pathJitterMeters: Float
        get() = prefs.getFloat(KEY_PATH_JITTER, 0.6f)
        set(value) {
            prefs.edit().putFloat(KEY_PATH_JITTER, value.coerceAtLeast(0f)).apply()
        }

    /** 轨迹横向抖动方向（双向 / 只偏左 / 只偏右）。 */
    var pathJitterSide: PathJitterSide
        get() = runCatching {
            PathJitterSide.valueOf(prefs.getString(KEY_PATH_JITTER_SIDE, PathJitterSide.SYMMETRIC.name)!!)
        }.getOrDefault(PathJitterSide.SYMMETRIC)
        set(value) {
            prefs.edit().putString(KEY_PATH_JITTER_SIDE, value.name).apply()
        }

    /** 海拔抖动，米。 */
    var altitudeJitterMeters: Float
        get() = prefs.getFloat(KEY_ALT_JITTER, 0.4f)
        set(value) {
            prefs.edit().putFloat(KEY_ALT_JITTER, value.coerceAtLeast(0f)).apply()
        }

    /** 真实跑步联动比例（LINKED 模式步频缩放），0.5~3.0，1.0 = 1:1。 */
    var linkRatio: Float
        get() = prefs.getFloat(KEY_LINK_RATIO, 1.0f)
        set(value) {
            prefs.edit().putFloat(KEY_LINK_RATIO, value.coerceIn(0.5f, 3.0f)).apply()
        }

    /** 联动静止超时：超过该秒数没有新步视为静止，步频回落。1~10 秒。 */
    var linkIdleTimeoutSec: Float
        get() = prefs.getFloat(KEY_LINK_IDLE_TIMEOUT_SEC, 3.0f)
        set(value) {
            prefs.edit().putFloat(KEY_LINK_IDLE_TIMEOUT_SEC, value.coerceIn(1f, 10f)).apply()
        }

    /** 传感器不可用/静止时是否回落到配置步频。 */
    var linkFallbackToConfig: Boolean
        get() = prefs.getBoolean(KEY_LINK_FALLBACK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_LINK_FALLBACK, value).apply()
        }

    // ---------- LSPosed 注入作用域（#29） ----------

    /**
     * 用户是否在 UI 里显式配置过作用域。
     *
     * 必须和「两个集合都为空」分开存：用户把预设全部取消勾选、也没加自定义时，
     * 语义是「一个目标都不注入」，不能再回退到编译期预设（否则取消勾选等于全选）。
     */
    var scopeConfigured: Boolean
        get() = prefs.getBoolean(KEY_SCOPE_CONFIGURED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SCOPE_CONFIGURED, value).apply()
        }

    /** 用户显式勾选的预设作用域目标（仅在 [scopeConfigured] 为 true 时有意义）。 */
    var enabledPresetScopeTargets: Set<String>
        get() = prefs.getStringSet(KEY_SCOPE_PRESET_TARGETS, emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet(KEY_SCOPE_PRESET_TARGETS, value).apply()
        }

    /** 用户自定义补充的作用域目标包名（不框死预设列表）。 */
    var customScopeTargets: Set<String>
        get() = prefs.getStringSet(KEY_SCOPE_CUSTOM_TARGETS, emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet(KEY_SCOPE_CUSTOM_TARGETS, value).apply()
        }

    /**
     * 退出模拟时是否默认勾选「同时结束作用域进程」。
     *
     * 弹窗里改一次就落盘一次，下次打开沿用上次的选择；默认 true（与原来的推荐动作一致）。
     */
    var scopeKillOnExit: Boolean
        get() = prefs.getBoolean(KEY_SCOPE_KILL_ON_EXIT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SCOPE_KILL_ON_EXIT, value).apply()
        }

    /** 联动运行期状态（Service 写入，UI/诊断读取）：ACTIVE / NO_PERMISSION / NO_SENSOR / FALLBACK / OFF。 */
    var linkStatus: String
        get() = prefs.getString(KEY_LINK_STATUS, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_LINK_STATUS, value).apply()
        }

    /** 心率仿真体质预设。 */
    var heartRateProfile: HeartRateProfile
        get() = runCatching {
            HeartRateProfile.valueOf(prefs.getString(KEY_HR_PROFILE, HeartRateProfile.STANDARD.name)!!)
        }.getOrDefault(HeartRateProfile.STANDARD)
        set(value) {
            prefs.edit().putString(KEY_HR_PROFILE, value.name).apply()
        }

    /** 心率生理微扰缩放系数（0 = 关闭抖动，1 = 默认）。 */
    var heartRateJitterScale: Float
        get() = prefs.getFloat(KEY_HR_JITTER_SCALE, 1f).coerceIn(0f, 2f)
        set(value) {
            prefs.edit().putFloat(KEY_HR_JITTER_SCALE, value.coerceIn(0f, 2f)).apply()
        }

    /** Health Connect 心率拦截策略。 */
    var heartRateStrategy: HeartRateStrategy
        get() = runCatching {
            HeartRateStrategy.valueOf(prefs.getString(KEY_HR_STRATEGY, HeartRateStrategy.SMART_PROTECT.name)!!)
        }.getOrDefault(HeartRateStrategy.SMART_PROTECT)
        set(value) {
            prefs.edit().putString(KEY_HR_STRATEGY, value.name).apply()
        }

    /** 模拟期间的 WiFi 处理策略。 */
    var wifiBlockMode: WifiBlockMode
        get() = runCatching {
            WifiBlockMode.valueOf(prefs.getString(KEY_WIFI_BLOCK_MODE, WifiBlockMode.OFF.name)!!)
        }.getOrDefault(WifiBlockMode.OFF)
        set(value) {
            prefs.edit().putString(KEY_WIFI_BLOCK_MODE, value.name).apply()
        }

    /** 主题外观模式。 */
    var themeMode: AppThemeMode
        get() = runCatching {
            AppThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)!!)
        }.getOrDefault(AppThemeMode.SYSTEM)
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value.name).apply()
        }

    /** 界面风格（Miuix / MD3E），默认 Miuix。 */
    var uiTheme: AppUiTheme
        get() = runCatching {
            AppUiTheme.valueOf(prefs.getString(KEY_UI_THEME, AppUiTheme.MIUIX.name)!!)
        }.getOrDefault(AppUiTheme.MIUIX)
        set(value) {
            prefs.edit().putString(KEY_UI_THEME, value.name).apply()
        }

    /**
     * 界面缩放（dp 密度）：0.85 / 1.0 / 1.15 / 1.30，1.0 = 系统默认。
     *
     * 这是**应用内**缩放，不改系统 `density`：只影响 GhostRun 自己的组合，
     * 不需要 `WRITE_SECURE_SETTINGS` / root，也不会把整机 UI 和其他 App 带偏。
     * 系统字号仍然照常生效，两者是相乘关系。
     */
    var uiScale: Float
        get() = prefs.getFloat(KEY_UI_SCALE, DEFAULT_UI_SCALE)
            .takeIf { it.isFinite() && it in MIN_UI_SCALE..MAX_UI_SCALE }
            ?: DEFAULT_UI_SCALE
        set(value) {
            prefs.edit().putFloat(KEY_UI_SCALE, value.coerceIn(MIN_UI_SCALE, MAX_UI_SCALE)).apply()
        }

    /**
     * 字体缩放（sp）：在 [uiScale] 与系统字号之上再乘一层，0.85 / 1.0 / 1.15 / 1.30。
     *
     * 只影响文字，不影响控件尺寸；和 Android「字体大小」的语义一致。
     */
    var fontScale: Float
        get() = prefs.getFloat(KEY_FONT_SCALE, DEFAULT_FONT_SCALE)
            .takeIf { it.isFinite() && it in MIN_FONT_SCALE..MAX_FONT_SCALE }
            ?: DEFAULT_FONT_SCALE
        set(value) {
            prefs.edit().putFloat(KEY_FONT_SCALE, value.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)).apply()
        }

    /** 地图是否使用卫星底图（方便路线绘制）。 */
    var useSatelliteMap: Boolean
        get() = prefs.getBoolean(KEY_SATELLITE_MAP, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SATELLITE_MAP, value).apply()
        }

    /**
     * 隐身：本应用是否从「最近任务（多任务界面）」里隐藏。
     *
     * 只控制 Activity 任务的 `excludeFromRecents`，由 [com.ghostrun.app.MainActivity] 在
     * onCreate 与开关变化时调用 `setExcludeFromRecents` 应用；不影响通知栏与前台服务。
     */
    var hideInRecents: Boolean
        get() = prefs.getBoolean(KEY_HIDE_IN_RECENTS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_HIDE_IN_RECENTS, value).apply()
        }

    /**
     * 低性能模式：关闭 Miuix 实时毛玻璃等重效果，照顾老机与长距离省电。
     *
     * 只影响渲染效果，不改变模拟精度与数据。
     */
    var lowPerformance: Boolean
        get() = prefs.getBoolean(KEY_LOW_PERFORMANCE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LOW_PERFORMANCE, value).apply()
        }

    /**
     * 悬浮控制球：模拟运行时在其他 App 上层显示可拖动小球，
     * 点按暂停 / 继续、长按停止（需要「显示在其他应用上层」权限）。
     */
    var floatingBall: Boolean
        get() = prefs.getBoolean(KEY_FLOATING_BALL, false)
        set(value) {
            prefs.edit().putBoolean(KEY_FLOATING_BALL, value).apply()
        }

    /** 通知样式：实况通知（默认）/ 小米超级岛，二选一。 */
    var notificationStyle: NotificationStyle
        get() = runCatching {
            NotificationStyle.valueOf(
                prefs.getString(KEY_NOTIFICATION_STYLE, NotificationStyle.LIVE_UPDATE.name)!!,
            )
        }.getOrDefault(NotificationStyle.LIVE_UPDATE)
        set(value) {
            prefs.edit().putString(KEY_NOTIFICATION_STYLE, value.name).apply()
        }

    /** 是否启用 Monet 动态取色（跟随系统壁纸颜色）；默认关闭，走设计好的固定配色。 */
    var monetEnabled: Boolean
        get() = prefs.getBoolean(KEY_MONET_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_MONET_ENABLED, value).apply()

    /**
     * 主题色 ARGB。0 = 不指定：MD3E 走设计默认绿 / 开了 Monet 则跟随壁纸，
     * Miuix 走官方 Light/Dark 或 Monet 壁纸色。
     *
     * 对齐 SukiSU Nova 的 keyColor：选了主题色后，配色优先由这个种子生成。
     */
    var themeKeyColor: Int
        get() = prefs.getInt(KEY_THEME_KEY_COLOR, 0)
        set(value) = prefs.edit().putInt(KEY_THEME_KEY_COLOR, value).apply()

    /** 配色风格（materialkolor PaletteStyle 的 name）：TonalSpot / Vibrant / Expressive … */
    var themePaletteStyle: String
        get() = prefs.getString(KEY_THEME_PALETTE_STYLE, DEFAULT_THEME_PALETTE_STYLE)
            ?: DEFAULT_THEME_PALETTE_STYLE
        set(value) = prefs.edit().putString(KEY_THEME_PALETTE_STYLE, value).apply()

    /** 配色标准（materialkolor ColorSpec.SpecVersion 的 name）：SPEC_2021 / SPEC_2025。 */
    var themeColorSpec: String
        get() = prefs.getString(KEY_THEME_COLOR_SPEC, DEFAULT_THEME_COLOR_SPEC)
            ?: DEFAULT_THEME_COLOR_SPEC
        set(value) = prefs.edit().putString(KEY_THEME_COLOR_SPEC, value).apply()

    /** 当前保存的路线 JSON，用于持久化（MockLocationService 模拟进度恢复用，保留兼容）。 */
    var trackJson: String?
        get() = prefs.getString(KEY_TRACK_JSON, null)
        set(value) {
            prefs.edit().putString(KEY_TRACK_JSON, value).apply()
        }

    /**
     * 多路线库 JSON（`{"version":1,"activeTrackId":...,"tracks":[...]}`）。
     * 路线列表真源；首次升级时若为空而 [trackJson] 有值，MainActivity 会做单条迁移。
     */
    var tracksJson: String?
        get() = prefs.getString(KEY_TRACKS_JSON, null)
        set(value) {
            prefs.edit().putString(KEY_TRACKS_JSON, value).apply()
        }

    /** 当前选中的路线 id。 */
    var activeTrackId: String?
        get() = prefs.getString(KEY_ACTIVE_TRACK_ID, null)
        set(value) {
            prefs.edit().putString(KEY_ACTIVE_TRACK_ID, value).apply()
        }

    /**
     * 首次启动引导（OOBE）是否已完成（issue #30）。
     *
     * 只控制「是否主动弹出引导」；设置页始终可以重新进入，重入不会复位任何配置。
     */
    var oobeCompleted: Boolean
        get() = prefs.getBoolean(KEY_OOBE_COMPLETED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_OOBE_COMPLETED, value).apply()
        }

    /**
     * 组装一份 [SimulationConfig]，与 [com.ghostrun.app.service.MockLocationService] 共用同一份持久化字段。
     */
    /**
     * 把 Float 安全转成 Double：NaN / Infinity 回落到默认值。
     *
     * 必须单独处理：`coerceIn` 对 NaN 无效（NaN 的比较恒为 false，会原样返回），
     * 而 `SimulationConfig` 的 `require(x > 0.0)` 遇到 NaN 会抛。
     */
    private fun Float.safeDouble(default: Double): Double =
        toDouble().takeIf { it.isFinite() } ?: default

    /**
     * 把当前落盘值组装成 [SimulationConfig]。
     *
     * 每个字段都必须先过 `safeDouble` 再 `coerceIn`：各 getter 是裸读 prefs，
     * 只有 setter 才钳制，所以一份坏备份（或手改过的值）能绕过 UI 直接把越界值
     * 送进 `SimulationConfig.init` 的 `require`，而 `MainViewModel` 构造时就调这里——
     * 结果是每次启动都崩、界面出不来、无法自愈。
     */
    fun toSimulationConfig(): SimulationConfig {
        val rawMax = maxSpeedMps.safeDouble(DEFAULT_MAX_SPEED_MPS.toDouble())
        return SimulationConfig(
            pacingMode = pacingMode,
            targetSpeedMps = targetSpeedMps.safeDouble(2.8).coerceAtLeast(0.1),
            baseCadenceSpm = baseCadenceSpm.safeDouble(172.0).coerceAtLeast(1.0),
            strideMeters = strideMeters.safeDouble(0.85).coerceAtLeast(0.1),
            loopCount = loopCount.coerceAtLeast(1),
            // 0 = 不限速；其余必须落在 0.1..12（与 SimulationConfig 的 require 对齐）。
            maxSpeedMps = if (rawMax == 0.0 || rawMax in 0.1..12.0) rawMax else DEFAULT_MAX_SPEED_MPS.toDouble(),
            gnssSatelliteJitterRatio = gnssSatelliteJitterRatio.safeDouble(0.18).coerceIn(0.0, 1.0),
            pathJitterMeters = pathJitterMeters.safeDouble(0.6).coerceAtLeast(0.0),
            pathJitterSide = pathJitterSide,
            altitudeJitterMeters = altitudeJitterMeters.safeDouble(0.4).coerceAtLeast(0.0),
            heartRateProfile = heartRateProfile,
            heartRateJitterScale = heartRateJitterScale.safeDouble(1.0).coerceIn(0.0, 2.0),
            linkRatio = linkRatio.safeDouble(1.0).coerceIn(0.5, 3.0),
            linkIdleTimeoutSec = linkIdleTimeoutSec.safeDouble(3.0).coerceIn(1.0, 10.0),
            linkFallbackToConfig = linkFallbackToConfig,
            speedProfileEnabled = prefs.getBoolean(KEY_SPEED_PROFILE_ENABLED, true),
            speedProfileCompensate = prefs.getBoolean(KEY_SPEED_PROFILE_COMPENSATE, true),
        )
    }

    /**
     * 一次性把整份 [SimulationConfig] 落盘。
     *
     * 设置页/模拟页的滑条是每帧回调的：逐个走 setter 会产生 16 次
     * `prefs.edit().apply()`（16 次异步磁盘写），拖动时非常浪费。
     * 这里合并成一次 editor，语义与逐个 setter 完全一致。
     */
    fun writeSimulationConfig(cfg: SimulationConfig) {
        val editor = prefs.edit()
            .putString(KEY_PACING_MODE, cfg.pacingMode.name)
            .putFloat(KEY_SPEED, cfg.targetSpeedMps.toFloat())
            .putFloat(KEY_CADENCE, cfg.baseCadenceSpm.toFloat())
            .putFloat(KEY_STRIDE, cfg.strideMeters.toFloat())
            .putInt(KEY_LOOPS, cfg.loopCount.coerceAtLeast(1))
            .putFloat(KEY_MAX_SPEED, cfg.maxSpeedMps.toFloat())
            .putFloat(KEY_GNSS_JITTER, cfg.gnssSatelliteJitterRatio.toFloat().coerceIn(0f, 1f))
            .putFloat(KEY_PATH_JITTER, cfg.pathJitterMeters.toFloat().coerceAtLeast(0f))
            .putString(KEY_PATH_JITTER_SIDE, cfg.pathJitterSide.name)
            .putFloat(KEY_ALT_JITTER, cfg.altitudeJitterMeters.toFloat().coerceAtLeast(0f))
            .putString(KEY_HR_PROFILE, cfg.heartRateProfile.name)
            .putFloat(KEY_HR_JITTER_SCALE, cfg.heartRateJitterScale.toFloat().coerceIn(0f, 2f))
            .putFloat(KEY_LINK_RATIO, cfg.linkRatio.toFloat().coerceIn(0.5f, 3.0f))
            .putFloat(KEY_LINK_IDLE_TIMEOUT_SEC, cfg.linkIdleTimeoutSec.toFloat().coerceIn(1f, 10f))
            .putBoolean(KEY_LINK_FALLBACK, cfg.linkFallbackToConfig)
            .putBoolean(KEY_SPEED_PROFILE_ENABLED, cfg.speedProfileEnabled)
            .putBoolean(KEY_SPEED_PROFILE_COMPENSATE, cfg.speedProfileCompensate)
        // 与 maxSpeedMps setter 保持一致：开启限速时顺手记下最后一次有效上限
        if (cfg.maxSpeedMps > 0.0) {
            editor.putFloat(KEY_LAST_MAX_SPEED, cfg.maxSpeedMps.toFloat().coerceIn(1f, 12f))
        }
        editor.apply()
    }

    /**
     * 一次性迁移：把旧版本混用键里的「运行态」复制到新的独立键。
     *
     * 旧版本里 `track_json` / `cadence` 同时承载用户设置与运行态（见 [KEY_SIM_TRACK_JSON] 处的说明）。
     * 升级后新代码只读 `sim_track_json` / `live_cadence`，不迁移的话升级用户会：
     *   - 丢续跑路线（老 prefs 里续跑路线写在 `track_json`）；
     *   - 实时步频读到默认 0（老 prefs 里实时步频写在 `cadence`）。
     *
     * **只复制、绝不删除或改写旧键**：`track_json` / `cadence` 现在仍然分别是路线库的
     * 「当前路线」与用户配置的基准步频，删掉会直接毁掉用户数据。
     *
     * 旧值语义有歧义（同一个键既存用户设置也存运行态，无法区分），因此只在
     * 「上次确实有模拟在跑」时才迁移，避免把用户的当前路线误当成续跑路线、
     * 把用户基准步频误当成实时步频。
     *
     * 幂等：迁移过就写 [KEY_RUNTIME_KEYS_MIGRATED]，重复调用直接返回。
     */
    fun migrateRuntimeKeysIfNeeded() {
        if (prefs.getBoolean(KEY_RUNTIME_KEYS_MIGRATED, false)) return

        val editor = prefs.edit()
        // 只有上次确实在跑（running 或 paused）才迁移：否则 `track_json` 里就是用户的
        // 当前路线、`cadence` 里就是用户基准步频，搬过去反而会制造「幽灵续跑」。
        val simWasActive = prefs.getBoolean(KEY_RUNNING, false) || prefs.getBoolean(KEY_PAUSED, false)
        if (simWasActive) {
            prefs.getString(KEY_TRACK_JSON, null)
                ?.takeIf { it.isNotBlank() }
                ?.let { editor.putString(KEY_SIM_TRACK_JSON, it) }
            val liveCadence = prefs.getFloat(KEY_CADENCE, 0f)
            if (liveCadence > 0f) editor.putFloat(KEY_LIVE_CADENCE, liveCadence)
            // 旧版本没有这两个键，续跑时按 0 处理（回起点重新开始圈内位置）。
            editor.putFloat(KEY_SIM_DISTANCE_IN_LOOP, 0f)
            editor.putInt(KEY_SIM_LOOP_INDEX, 0)
            // 旧版本没有 updated_at。写成当前时刻：迁移后服务马上会接手并持续刷新，
            // 写 0 会让模块侧按「旧版本」处理而跳过过期判定（幽灵模拟）。
            editor.putLong(KEY_SIM_UPDATED_AT, System.currentTimeMillis())
        }
        editor.putBoolean(KEY_RUNTIME_KEYS_MIGRATED, true)
        // commit 而非 apply：调用方（Service.onCreate）紧接着就要读这些键，
        // 异步落盘会读到还没写进去的旧值。
        editor.commit()
    }

    /** Wi-Fi / 基站环境伪装模式（OFF / BLIND / PLAYBACK）。 */
    var envSpoofMode: EnvSpoofMode
        get() = runCatching {
            EnvSpoofMode.valueOf(prefs.getString(KEY_ENV_SPOOF_MODE, EnvSpoofMode.BLIND.name)!!)
        }.getOrDefault(EnvSpoofMode.BLIND)
        set(value) {
            prefs.edit().putString(KEY_ENV_SPOOF_MODE, value.name).apply()
        }

    /**
     * #161：录制路线时是否自动采集环境锚点（Wi-Fi / 基站实采快照）。
     * 默认开启：关闭「环境伪装」或不需要回放的场景可在设置页关掉。
     */
    var envCaptureEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENV_CAPTURE_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_ENV_CAPTURE_ENABLED, value).apply()
        }

    /** 运行期环境回放载荷（Service 写，StepProvider 读给目标进程模块）；未运行时为空串。 */
    var envWire: String
        get() = prefs.getString(KEY_ENV_WIRE, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_ENV_WIRE, value).apply()
        }

    /** Xposed 目标进程直注定位（不依赖开发者选项 TestProvider）。 */
    var directLocationInjection: Boolean
        get() = prefs.getBoolean(KEY_DIRECT_LOC_INJECT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_DIRECT_LOC_INJECT, value).apply()
        }

    /** 外部广播自动化控制（默认关闭）。 */
    var externalControlEnabled: Boolean
        get() = prefs.getBoolean(KEY_EXTERNAL_CONTROL, false)
        set(value) {
            prefs.edit().putBoolean(KEY_EXTERNAL_CONTROL, value).apply()
        }

    /** 自定义 su 可执行文件路径（留空则用系统默认 su）。 */
    var customSuPath: String
        get() = prefs.getString(KEY_CUSTOM_SU_PATH, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_CUSTOM_SU_PATH, value.trim()).apply()
        }

    /** 应用图标伪装样式（DEFAULT / CALCULATOR / NOTES）。 */
    var appIconStyle: String
        get() = prefs.getString(KEY_APP_ICON_STYLE, "DEFAULT") ?: "DEFAULT"
        set(value) {
            prefs.edit().putString(KEY_APP_ICON_STYLE, value).apply()
        }

    companion object {
        const val PREFS_NAME = "ghostrun_mock"

        // 下面四个 key 必须与 MockLocationService companion 里的同名常量一致
        const val KEY_SPEED = "speed"
        const val KEY_MAX_SPEED = "max_speed"
        const val KEY_LOOPS = "loops"
        const val KEY_TRACK_JSON = "track_json"
        const val KEY_TRACKS_JSON = "tracks_json"
        const val KEY_ACTIVE_TRACK_ID = "active_track_id"
        const val KEY_NOTIFICATION_STYLE = "notification_style"
        const val KEY_OOBE_COMPLETED = "oobe_completed"
        const val KEY_SCOPE_CONFIGURED = "scope_configured"
        const val KEY_SCOPE_PRESET_TARGETS = "scope_preset_targets"
        const val KEY_SCOPE_CUSTOM_TARGETS = "scope_custom_targets"
        const val KEY_SCOPE_KILL_ON_EXIT = "scope_kill_on_exit"
        const val KEY_DISTANCE = "distance"
        const val KEY_STEPS = "steps"
        const val KEY_RUNNING = "running"
        const val KEY_PAUSED = "paused"
        const val KEY_HEART_RATE = "heart_rate"
        const val KEY_HR_PROFILE = "hr_profile"
        const val KEY_HR_STRATEGY = "hr_strategy"
        const val KEY_HR_JITTER_SCALE = "hr_jitter_scale"
        const val KEY_LAST_MAX_SPEED = "last_max_speed"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_UI_THEME = "ui_theme"
        const val KEY_UI_SCALE = "ui_scale"
        const val KEY_FONT_SCALE = "font_scale"
        const val KEY_THEME_KEY_COLOR = "theme_key_color"
        const val KEY_THEME_PALETTE_STYLE = "theme_palette_style"
        const val KEY_THEME_COLOR_SPEC = "theme_color_spec"
        const val KEY_SATELLITE_MAP = "use_satellite_map"
        const val KEY_HIDE_IN_RECENTS = "hide_in_recents"
        const val KEY_LOW_PERFORMANCE = "low_performance"
        const val KEY_FLOATING_BALL = "floating_ball"
        const val KEY_ENV_SPOOF_MODE = "env_spoof_mode"
        const val KEY_ENV_CAPTURE_ENABLED = "env_capture_enabled"
        const val KEY_ENV_WIRE = "env_wire"
        const val KEY_DIRECT_LOC_INJECT = "direct_loc_inject"
        const val KEY_EXTERNAL_CONTROL = "external_control"
        const val KEY_CUSTOM_SU_PATH = "custom_su_path"
        const val KEY_APP_ICON_STYLE = "app_icon_style"
        private const val KEY_MONET_ENABLED = "monet_enabled"
        const val DEFAULT_THEME_PALETTE_STYLE = "TonalSpot"
        const val DEFAULT_THEME_COLOR_SPEC = "SPEC_2025"
        const val KEY_PATH_JITTER_SIDE = "path_jitter_side"
        const val KEY_WIFI_BLOCK_MODE = "wifi_block_mode"
        const val KEY_LINK_RATIO = "link_ratio"
        const val KEY_LINK_IDLE_TIMEOUT_SEC = "link_idle_timeout_sec"
        const val KEY_LINK_FALLBACK = "link_fallback"
        const val KEY_SPEED_PROFILE_ENABLED = "speed_profile_enabled"
        const val KEY_SPEED_PROFILE_COMPENSATE = "speed_profile_compensate"
        const val KEY_LINK_STATUS = "link_status"

        const val DEFAULT_MAX_SPEED_MPS = 5.0f

        /** 界面缩放的默认值与合法区间（与 UI 的四档预设一致）。 */
        const val DEFAULT_UI_SCALE = 1.0f
        const val MIN_UI_SCALE = 0.85f
        const val MAX_UI_SCALE = 1.30f

        /** 字体缩放的默认值与合法区间。 */
        const val DEFAULT_FONT_SCALE = 1.0f
        const val MIN_FONT_SCALE = 0.85f
        const val MAX_FONT_SCALE = 1.30f

        /** [maxSpeedMps] 的合法区间，与 `SimulationConfig` 的 require 对齐。 */
        const val MIN_MAX_SPEED_MPS = 0.1f
        const val MAX_MAX_SPEED_MPS = 12.0f

        // ---- 模拟运行态（Service 写、Service / StepProvider / UI 读）----
        // 这些键以前和用户设置共用（`track_json` / `cadence`），导致：
        //   - 模拟中切换路线会覆盖服务的续跑路线，进程重启后跑在另一条路线上；
        //   - 服务每 2s 把实时步频写进 `cadence`，正常停止时还写 0，
        //     用户配置的基准步频被静默改写（下次模拟直接 1 步/分）。
        // 现在运行态一律用独立键，用户设置键只由 UI 写。
        /** 服务续跑用的路线 JSON（与路线库的 [KEY_TRACK_JSON] 语义不同）。 */
        const val KEY_SIM_TRACK_JSON = "sim_track_json"
        /** 运行期实时步频（与用户配置的基准步频 [KEY_CADENCE] 语义不同）。 */
        const val KEY_LIVE_CADENCE = "live_cadence"
        /**
         * 运行期实时速度，m/s（与用户配置的目标速度 [KEY_SPEED] 语义不同）。
         *
         * StepProvider 以前误读 [KEY_SPEED]：CADENCE / LINKED / 暂停 / 限速态下，
         * 模块拿到的速度与实际注入的 `Location.speed` 不一致，$GPRMC 也跟着错。
         */
        const val KEY_LIVE_SPEED = "live_speed"
        /** 圈内已跑距离，进程被杀后据此回到原位置而不是跳回起点。 */
        const val KEY_SIM_DISTANCE_IN_LOOP = "sim_distance_in_loop"
        /** 当前圈序号。 */
        const val KEY_SIM_LOOP_INDEX = "sim_loop_index"
        /** 模拟状态最后刷新时刻（epoch ms）：模块据此判断状态是否还活着。 */
        const val KEY_SIM_UPDATED_AT = "sim_updated_at"
        /** 运行态键一次性迁移标记：见 [migrateRuntimeKeysIfNeeded]。 */
        const val KEY_RUNTIME_KEYS_MIGRATED = "runtime_keys_migrated"

        // 以下 key 目前只有 UI 用
        const val KEY_PACING_MODE = "pacing_mode"
        const val KEY_CADENCE = "cadence"
        const val KEY_STRIDE = "stride"
        const val KEY_GNSS_JITTER = "gnss_jitter"
        const val KEY_PATH_JITTER = "path_jitter"
        const val KEY_ALT_JITTER = "alt_jitter"

        // ---- 模拟帧实时状态（#75：供 LSPosed 模块在目标进程里补 GNSS/罗盘） ----
        // 坐标用 long 位模式存：SharedPreferences 没有 double，float 掉精会让注入点偏移 ~1m。
        const val KEY_FRAME_LAT_BITS = "frame_lat_bits"
        const val KEY_FRAME_LNG_BITS = "frame_lng_bits"
        const val KEY_FRAME_ALT = "frame_alt"
        const val KEY_FRAME_BEARING = "frame_bearing"
        const val KEY_FRAME_SATELLITES = "frame_satellites"
        const val KEY_FRAME_HDOP = "frame_hdop"
        const val KEY_FRAME_ACCURACY = "frame_accuracy"
        const val KEY_FRAME_SIGNAL_QUALITY = "frame_signal_quality"
        const val KEY_FRAME_FIXED = "frame_fixed"
    }
}
