package com.ghostrun.core.sim

/**
 * 配速模式。
 *
 * - [CADENCE]：指定步频（步/分）+ 步幅，速度由二者推导。
 * - [SPEED]：指定速度，步频由速度反推。
 * - [LINKED]：步频由外部实时联动（cadenceProvider）给出，速度按同一等式再乘 [SimulationConfig.linkRatio]。
 *
 * 前两种模式最终都会得到「速度 = 步频 / 60 × 步幅」这同一个等式。
 * 旧工具的问题正是只做了一半：只改速度，步频是摆设，
 * 于是学校 App 的「配速-步频」校验必然对不上。
 */
enum class PacingMode {
    CADENCE,
    SPEED,
    LINKED,
}

/**
 * 轨迹横向抖动方向。
 *
 * - [SYMMETRIC]：左右对称摆动（默认，最像真实 GPS）。
 * - [LEFT] / [RIGHT]：只向一侧偏移，用于贴边/压线等特殊场景。
 */
enum class PathJitterSide {
    SYMMETRIC,
    LEFT,
    RIGHT,
}

data class SimulationConfig(
    val pacingMode: PacingMode = PacingMode.CADENCE,
    /** [PacingMode.SPEED] 下使用的目标速度，m/s。 */
    val targetSpeedMps: Double = 2.8,
    /** [PacingMode.CADENCE] 下的基准步频，步/分。 */
    val baseCadenceSpm: Double = 172.0,
    /** 步幅，米/步。身高 175 左右跑步约 0.85~1.0。 */
    val strideMeters: Double = 0.85,
    val loopCount: Int = 1,
    /** 定位注入间隔，毫秒。1Hz 最像真实 GPS。 */
    val tickMillis: Long = 1000,

    /** 步频自然漂移幅度（相对值），0 表示完全匀速。 */
    val cadenceJitterRatio: Double = 0.04,
    /** 每隔多少秒重新采样一次步频目标。 */
    val cadenceRetargetSeconds: Double = 4.0,
    /** 步频向目标靠拢的平滑系数，0~1，越大越跳。 */
    val cadenceSmoothing: Double = 0.35,

    /** 轨迹横向抖动幅度，米。真实 GPS 不会完美贴线。 */
    val pathJitterMeters: Double = 0.6,
    /** 轨迹横向抖动方向。 */
    val pathJitterSide: PathJitterSide = PathJitterSide.SYMMETRIC,
    /** 海拔抖动幅度，米。 */
    val altitudeJitterMeters: Double = 0.4,
    val baseAltitudeMeters: Double = 50.0,

    val seed: Long = 20261121L,

    /**
     * 最大速度上限，m/s。真实跑步联动时用它约束注入速度，
     * 避免"配速 1 分/公里"这种一眼假的数据。
     *
     * 0 或负数表示不限制。
     */
    val maxSpeedMps: Double = 0.0,

    /** 卫星数抖动幅度 0~1，0 表示卫星数恒定。 */
    val gnssSatelliteJitterRatio: Double = 0.18,

    /** 心率仿真体质预设（一般体质 / 体质较差者）。 */
    val heartRateProfile: HeartRateProfile = HeartRateProfile.STANDARD,
    /** 心率生理微扰缩放系数（0 表示关闭 RSA 与高斯扰动，1 为默认）。 */
    val heartRateJitterScale: Double = 1.0,

    /** [PacingMode.LINKED] 下的速度放大倍数（1.0 表示严格按「步频/60×步幅」联动）。 */
    val linkRatio: Double = 1.0,
    /** [PacingMode.LINKED] 下外部步频断流的容忍时长，秒（当前仅作配置保留）。 */
    val linkIdleTimeoutSec: Double = 3.0,
    /** [PacingMode.LINKED] 下外部步频不可用时是否回退到 [pacingMode] 自身推导。 */
    val linkFallbackToConfig: Boolean = true,
    /** 是否启用弯道减速与起停加减速拟真速度剖面。 */
    val speedProfileEnabled: Boolean = true,
    /** 开启速度拟真时，是否在直道略微补偿以使全圈均速接近设定目标。 */
    val speedProfileCompensate: Boolean = true,
) {
    init {
        require(targetSpeedMps > 0.0) { "targetSpeedMps must be positive" }
        require(baseCadenceSpm > 0.0) { "baseCadenceSpm must be positive" }
        require(strideMeters > 0.0) { "strideMeters must be positive" }
        require(loopCount > 0) { "loopCount must be positive" }
        require(tickMillis in 100..10_000) { "tickMillis out of range" }
        require(cadenceJitterRatio in 0.0..0.5) { "cadenceJitterRatio out of range" }
        require(cadenceSmoothing in 0.0..1.0) { "cadenceSmoothing out of range" }
        require(pathJitterMeters >= 0.0) { "pathJitterMeters must not be negative" }
        require(altitudeJitterMeters >= 0.0) { "altitudeJitterMeters must not be negative" }
        require(gnssSatelliteJitterRatio in 0.0..1.0) { "gnssSatelliteJitterRatio must be 0..1" }
        require(heartRateJitterScale in 0.0..2.0) { "heartRateJitterScale must be 0..2" }
        require(linkRatio in 0.5..3.0) { "linkRatio must be in 0.5..3.0" }
        require(linkIdleTimeoutSec in 1.0..10.0) { "linkIdleTimeoutSec must be in 1.0..10.0" }
        if (maxSpeedMps > 0.0) {
            require(maxSpeedMps in 0.1..12.0) { "maxSpeedMps must be in 0.1..12 m/s" }
        } else {
            require(maxSpeedMps == 0.0) { "maxSpeedMps must be 0 (unlimited) or in 0.1..12" }
        }
    }

    /** 是否启用了最大速度约束。 */
    fun hasMaxSpeed(): Boolean = maxSpeedMps > 0.0

    /** 把速度夹到 [0, maxSpeedMps] 区间内；未设置上限时原样返回。 */
    fun clampSpeed(speedMps: Double): Double {
        if (!hasMaxSpeed()) return speedMps
        return speedMps.coerceIn(0.0, maxSpeedMps)
    }

    /**
     * 速度滑条 → 目标速度 的映射。
     *
     * 滑条是非线性的：低速区（走路~慢跑）给更多刻度，高速区（冲刺）压缩，
     * 因为真实跑步的可调区间集中在 2~4 m/s。
     *
     * @param fraction 0..1
     * @return m/s，落在 [minSpeedMps, effectiveMaxSpeed]
     */
    fun speedFromSlider(fraction: Double, minSpeedMps: Double = 0.5): Double {
        val f = fraction.coerceIn(0.0, 1.0)
        val top = if (hasMaxSpeed()) maxSpeedMps else SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS
        val lo = minSpeedMps.coerceIn(0.0, top)
        // 用幂曲线 1.6 次方：低速段分辨率高
        val shaped = Math.pow(f, 1.6)
        return lo + (top - lo) * shaped
    }

    /** 反向映射：速度 → 滑条位置 0..1。 */
    fun sliderFromSpeed(speedMps: Double, minSpeedMps: Double = 0.5): Double {
        val top = if (hasMaxSpeed()) maxSpeedMps else SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS
        val lo = minSpeedMps.coerceIn(0.0, top)
        if (top <= lo) return 0.0
        val v = speedMps.coerceIn(lo, top)
        val shaped = (v - lo) / (top - lo)
        return Math.pow(shaped, 1.0 / 1.6).coerceIn(0.0, 1.0)
    }

    /** 由步频推速度：v = cadence/60 × stride。 */
    fun speedForCadence(cadenceSpm: Double): Double = cadenceSpm / 60.0 * strideMeters

    /** 由速度推步频：cadence = v/stride × 60。 */
    fun cadenceForSpeed(speedMps: Double): Double = speedMps / strideMeters * 60.0

    /**
     * 给定速度下的合理步频区间（步/分，含慢走）。
     *
     * 用步幅边界反推：大步幅 1.45 m 对应下界，慢走小步 0.45 m 对应上界，
     * 即 lo = 速度 / 1.45 × 60、hi = 速度 / 0.45 × 60，再夹到 30~260。
     * 速度非正时退回全区间 30.0..260.0。
     */
    fun plausibleCadenceRange(speedMps: Double): ClosedFloatingPointRange<Double> {
        if (speedMps <= 0.0) return 30.0..260.0
        val lo = (speedMps / 1.45 * 60).coerceIn(30.0, 260.0)
        val hi = (speedMps / 0.45 * 60).coerceIn(30.0, 260.0)
        return lo..hi
    }

    /** 进入模拟时的基准步频。 */
    fun resolvedBaseCadence(): Double = when (pacingMode) {
        PacingMode.CADENCE -> baseCadenceSpm
        PacingMode.SPEED -> cadenceForSpeed(targetSpeedMps)
        PacingMode.LINKED -> baseCadenceSpm
    }

    /**
     * 步频下限。
     *
     * 上界必须也夹在 260：`maxCadence()` 末尾有 `coerceAtLeast(minCadence())`，
     * 而 SPEED 模式下 `resolvedBaseCadence()` = 速度/步幅×60 可以远大于 260
     * （12 m/s 配 0.45 m 步幅 → 1600 spm），此时 minCadence 会把 maxCadence
     * 顶回 1200 以上，注入的步频直接突破生理极限。
     */
    fun minCadence(): Double = (resolvedBaseCadence() * 0.75).coerceIn(40.0, 260.0)

    fun maxCadence(): Double = (resolvedBaseCadence() * 1.25).coerceAtMost(260.0).coerceAtLeast(minCadence())

    companion object {
        /** 关闭全局速度上限时，速度滑条右端（1.0）对应的自由极值速度（m/s，约 43.2 km/h）。 */
        const val DEFAULT_UNCAPPED_SPEED_MPS = 12.0
    }
}
