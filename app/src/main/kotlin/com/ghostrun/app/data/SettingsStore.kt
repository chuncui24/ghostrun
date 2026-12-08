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

    /** 最大速度上限，m/s；未设置时默认开启 5.0 m/s，0 = 不限。 */
    var maxSpeedMps: Float
        get() = if (prefs.contains(KEY_MAX_SPEED)) prefs.getFloat(KEY_MAX_SPEED, DEFAULT_MAX_SPEED_MPS) else DEFAULT_MAX_SPEED_MPS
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

    // ── 日志 WebDAV 上传 ───────────────────────────────────────────────────
    // 配置只存本地 SharedPreferences；上传时由 LogSyncController 读出来组装 WebDavConfig。

    /** WebDAV 服务器地址，例如 `https://dav.example.com/remote.php/dav/files/user`。 */
    var webDavUrl: String
        get() = prefs.getString(KEY_WEBDAV_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WEBDAV_URL, value.trim()).apply()

    var webDavUsername: String
        get() = prefs.getString(KEY_WEBDAV_USERNAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WEBDAV_USERNAME, value.trim()).apply()

    var webDavPassword: String
        get() = prefs.getString(KEY_WEBDAV_PASSWORD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WEBDAV_PASSWORD, value).apply()

    /** 远端目录（相对服务器地址）；空串表示直接放服务器根目录。 */
    var webDavRemotePath: String
        get() = prefs.getString(KEY_WEBDAV_REMOTE_PATH, DEFAULT_WEBDAV_REMOTE_PATH) ?: DEFAULT_WEBDAV_REMOTE_PATH
        set(value) = prefs.edit().putString(KEY_WEBDAV_REMOTE_PATH, value.trim()).apply()

    /** 模拟结束后是否自动归档并上传一次。 */
    var webDavAutoUpload: Boolean
        get() = prefs.getBoolean(KEY_WEBDAV_AUTO_UPLOAD, false)
        set(value) = prefs.edit().putBoolean(KEY_WEBDAV_AUTO_UPLOAD, value).apply()

    /** 最近一次成功上传的时间戳（0 = 从未上传）。 */
    var webDavLastSyncAt: Long
        get() = prefs.getLong(KEY_WEBDAV_LAST_SYNC_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_WEBDAV_LAST_SYNC_AT, value).apply()

    /** 最近一次操作结果文案（重启后仍能看到上次的结果）。 */
    var webDavLastMessage: String
        get() = prefs.getString(KEY_WEBDAV_LAST_MESSAGE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WEBDAV_LAST_MESSAGE, value).apply()

    /**
     * 组装一份 [SimulationConfig]，与 [com.ghostrun.app.service.MockLocationService] 共用同一份持久化字段。
     */
    fun toSimulationConfig(): SimulationConfig {
        val speed = targetSpeedMps.toDouble().coerceAtLeast(0.1)
        return SimulationConfig(
            pacingMode = pacingMode,
            targetSpeedMps = speed,
            baseCadenceSpm = baseCadenceSpm.toDouble().coerceAtLeast(1.0),
            strideMeters = strideMeters.toDouble().coerceAtLeast(0.1),
            loopCount = loopCount.coerceAtLeast(1),
            maxSpeedMps = maxSpeedMps.toDouble(),
            gnssSatelliteJitterRatio = gnssSatelliteJitterRatio.toDouble(),
            pathJitterMeters = pathJitterMeters.toDouble(),
            pathJitterSide = pathJitterSide,
            altitudeJitterMeters = altitudeJitterMeters.toDouble(),
            heartRateProfile = heartRateProfile,
            heartRateJitterScale = heartRateJitterScale.toDouble(),
            linkRatio = linkRatio.toDouble(),
            linkIdleTimeoutSec = linkIdleTimeoutSec.toDouble(),
            linkFallbackToConfig = linkFallbackToConfig,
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
        // 与 maxSpeedMps setter 保持一致：开启限速时顺手记下最后一次有效上限
        if (cfg.maxSpeedMps > 0.0) {
            editor.putFloat(KEY_LAST_MAX_SPEED, cfg.maxSpeedMps.toFloat().coerceIn(1f, 12f))
        }
        editor.apply()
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
        const val KEY_OOBE_COMPLETED = "oobe_completed"
        const val KEY_WEBDAV_URL = "webdav_url"
        const val KEY_WEBDAV_USERNAME = "webdav_username"
        const val KEY_WEBDAV_PASSWORD = "webdav_password"
        const val KEY_WEBDAV_REMOTE_PATH = "webdav_remote_path"
        const val KEY_WEBDAV_AUTO_UPLOAD = "webdav_auto_upload"
        const val KEY_WEBDAV_LAST_SYNC_AT = "webdav_last_sync_at"
        const val KEY_WEBDAV_LAST_MESSAGE = "webdav_last_message"
        const val DEFAULT_WEBDAV_REMOTE_PATH = "GhostRun/logs"
        const val KEY_SCOPE_CONFIGURED = "scope_configured"
        const val KEY_SCOPE_PRESET_TARGETS = "scope_preset_targets"
        const val KEY_SCOPE_CUSTOM_TARGETS = "scope_custom_targets"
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
        const val KEY_THEME_KEY_COLOR = "theme_key_color"
        const val KEY_THEME_PALETTE_STYLE = "theme_palette_style"
        const val KEY_THEME_COLOR_SPEC = "theme_color_spec"
        const val KEY_SATELLITE_MAP = "use_satellite_map"
        const val KEY_HIDE_IN_RECENTS = "hide_in_recents"
        private const val KEY_MONET_ENABLED = "monet_enabled"
        const val DEFAULT_THEME_PALETTE_STYLE = "TonalSpot"
        const val DEFAULT_THEME_COLOR_SPEC = "SPEC_2025"
        const val KEY_PATH_JITTER_SIDE = "path_jitter_side"
        const val KEY_WIFI_BLOCK_MODE = "wifi_block_mode"
        const val KEY_LINK_RATIO = "link_ratio"
        const val KEY_LINK_IDLE_TIMEOUT_SEC = "link_idle_timeout_sec"
        const val KEY_LINK_FALLBACK = "link_fallback"
        const val KEY_LINK_STATUS = "link_status"

        const val DEFAULT_MAX_SPEED_MPS = 5.0f

        // 以下 key 目前只有 UI 用
        const val KEY_PACING_MODE = "pacing_mode"
        const val KEY_CADENCE = "cadence"
        const val KEY_STRIDE = "stride"
        const val KEY_GNSS_JITTER = "gnss_jitter"
        const val KEY_PATH_JITTER = "path_jitter"
        const val KEY_ALT_JITTER = "alt_jitter"
    }
}
