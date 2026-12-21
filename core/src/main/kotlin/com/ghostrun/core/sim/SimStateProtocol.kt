package com.ghostrun.core.sim

/**
 * 跨进程模拟状态协议（GhostRun → LSPosed 模块）。
 *
 * 为什么单独抽出来：Service 用 `Settings.Global` 写、目标进程里的模块解析。
 * 两端各自手写逗号下标，加字段时非常容易错位（历史上 `ghostrun_sim_state`
 * 就靠 `parts[0..3]` 硬编码）。这里把编码/解码收成一份可单测的实现。
 *
 * 兼容性：前 7 个字段与旧版（steps,cadence,speed,running,hr,strategy,profile）保持一致，
 * 新字段只能追加在尾部；旧串解码时缺失字段全部回默认值，不会崩。
 *
 * 传输优先级：主通道为 `StepProvider` + `libxposed` API 102 `XposedService.getRemotePreferences()` /
 * `XposedInterface.getRemotePreferences()`；`Settings.Global` 仅在无 `XposedService` 绑定时作过渡期降级兜底。
 */
data class SimStateSnapshot(
    val steps: Long = 0L,
    val cadenceSpm: Double = 0.0,
    val speedMps: Double = 0.0,
    val running: Boolean = false,
    val heartRateBpm: Int = 0,
    val heartRateStrategy: String = "SMART_PROTECT",
    val heartRateProfile: String = "STANDARD",
    /** 模拟是否处于暂停态（暂停时不再注入，但会话还没结束）。 */
    val paused: Boolean = false,
    /** 本帧可见卫星数。 */
    val satellites: Int = 0,
    /** 信号质量 0~3。 */
    val signalQuality: Int = 0,
    /** WGS-84 纬度的原始 long 位（SharedPreferences 不支持 double，用位模式无损存）。 */
    val latBits: Long = 0L,
    /** WGS-84 经度的原始 long 位。 */
    val lngBits: Long = 0L,
    val altitudeMeters: Double = 0.0,
    /** 航向，0=正北，顺时针。 */
    val bearingDeg: Double = 0.0,
    val hdop: Double = 0.0,
    val accuracyMeters: Double = 0.0,
    /** 本帧是否已锁定（false 时坐标不可信）。 */
    val fixed: Boolean = false,
    /**
     * 快照写入时刻（epoch ms）。模块据此判断状态是否已经过期：
     * GhostRun 被系统杀掉后 Settings.Global 里的旧串不会自己消失，
     * 没有时间戳就会变成「幽灵模拟」。0 表示旧版没有该字段，不做过期判定。
     */
    val updatedAtMs: Long = 0L,
) {
    val lat: Double get() = Double.fromBits(latBits)
    val lng: Double get() = Double.fromBits(lngBits)
}

object SimStateProtocol {

    /** Settings.Global 里的键名；仅作无 XposedService 绑定时的过渡期降级兜底。 */
    const val GLOBAL_KEY = "ghostrun_sim_state"

    /** libxposed API 102 RemotePreferences 分组与键名（仅作用域内目标进程可读）。 */
    const val REMOTE_PREFS_GROUP = "sim_state"
    const val REMOTE_STATE_KEY = "snapshot"

    /** #161：环境回放载荷（已解析到当前路线位置的 Wi-Fi/基站快照）的 RemotePreferences 键。 */
    const val REMOTE_ENV_KEY = "env"

    /** 旧版字段数（steps..hrProfile）。 */
    const val LEGACY_FIELD_COUNT = 7

    fun encode(s: SimStateSnapshot): String = buildString {
        append(s.steps)
        append(',').append(format(s.cadenceSpm))
        append(',').append(format(s.speedMps))
        append(',').append(if (s.running) 1 else 0)
        append(',').append(s.heartRateBpm)
        append(',').append(s.heartRateStrategy)
        append(',').append(s.heartRateProfile)
        append(',').append(if (s.paused) 1 else 0)
        append(',').append(s.satellites)
        append(',').append(s.signalQuality)
        append(',').append(s.latBits)
        append(',').append(s.lngBits)
        append(',').append(format(s.altitudeMeters))
        append(',').append(format(s.bearingDeg))
        append(',').append(format(s.hdop))
        append(',').append(format(s.accuracyMeters))
        append(',').append(if (s.fixed) 1 else 0)
        append(',').append(s.updatedAtMs)
    }

    /**
     * 解析状态串。无法解析（空串 / 位数不够 / 全部乱码）时返回 null，
     * 调用方据此决定「没有跨进程状态可用」，而不是拿默认值当真实状态。
     */
    fun decode(raw: String?): SimStateSnapshot? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(',')
        if (parts.size < LEGACY_FIELD_COUNT) return null

        val steps = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val cadence = parts.getOrNull(1)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        val speed = parts.getOrNull(2)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        val running = parts.getOrNull(3) == "1"
        val heartRate = parts.getOrNull(4)?.toIntOrNull() ?: 0

        return SimStateSnapshot(
            steps = steps,
            cadenceSpm = cadence,
            speedMps = speed,
            running = running,
            heartRateBpm = heartRate,
            heartRateStrategy = parts.getOrNull(5)?.takeIf { it.isNotBlank() } ?: "SMART_PROTECT",
            heartRateProfile = parts.getOrNull(6)?.takeIf { it.isNotBlank() } ?: "STANDARD",
            paused = parts.getOrNull(7) == "1",
            satellites = parts.getOrNull(8)?.toIntOrNull() ?: 0,
            signalQuality = parts.getOrNull(9)?.toIntOrNull() ?: 0,
            latBits = parts.getOrNull(10)?.toLongOrNull() ?: 0L,
            lngBits = parts.getOrNull(11)?.toLongOrNull() ?: 0L,
            altitudeMeters = parts.getOrNull(12)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0,
            bearingDeg = parts.getOrNull(13)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0,
            hdop = parts.getOrNull(14)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0,
            accuracyMeters = parts.getOrNull(15)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0,
            fixed = parts.getOrNull(16) == "1",
            updatedAtMs = parts.getOrNull(17)?.toLongOrNull() ?: 0L,
        )
    }

    private fun format(v: Double): String =
        if (v.isFinite()) String.format(java.util.Locale.US, "%.4f", v) else "0"
}
