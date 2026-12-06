package com.ghostrun.core.sim

import kotlin.math.roundToInt

/**
 * 设置页滑条的取值范围。
 *
 * 两套 UI（Miuix / MD3E）之前各存一份同名常量，数值完全一致、改一处必漏另一处。
 * 这里作为唯一事实源，UI 层只负责把值渲染成文字。
 */
object SettingsLimits {
    const val MIN_MAX_SPEED_MPS = 1.0
    const val MAX_MAX_SPEED_MPS = 12.0

    const val MIN_CADENCE_SPM = 60.0
    const val MAX_CADENCE_SPM = 200.0

    const val MIN_STRIDE_METERS = 0.5
    const val MAX_STRIDE_METERS = 1.5

    const val MAX_LOOPS = 20

    const val MAX_PATH_JITTER_METERS = 3.0
    const val MAX_ALTITUDE_JITTER_METERS = 2.0

    const val MAX_HEART_RATE_JITTER_SCALE = 2.0

    /** 圈数 ≥ 该值视为「无限跑」，与 SimulationConfig 的既有口径一致。 */
    const val INFINITE_LOOP_THRESHOLD = Int.MAX_VALUE / 2
}

/**
 * 设置页滑条 ↔ 配置值的纯换算。
 *
 * 抽出来的原因：Miuix 与 MD3E 两套设置页各写了一遍同样的「fraction 还原 + 步进取整 + 钳制」，
 * 19:19 完全对称。UI 层不可测，这部分天然可测，统一到这里后只有一处可能算错。
 *
 * 所有 `*FromFraction` 都接受未钳制的 fraction 并在内部钳制，UI 不需要再 coerce。
 */
object SettingsMath {

    private fun fractionOf(value: Double, min: Double, max: Double): Double {
        if (max <= min) return 0.0
        return ((value - min) / (max - min)).coerceIn(0.0, 1.0)
    }

    private fun step(raw: Double, scale: Double, min: Double, max: Double): Double =
        ((raw * scale).roundToInt() / scale).coerceIn(min, max)

    // ---------- 配速 ----------

    fun maxSpeedFraction(mps: Double): Double =
        fractionOf(mps, SettingsLimits.MIN_MAX_SPEED_MPS, SettingsLimits.MAX_MAX_SPEED_MPS)

    fun maxSpeedFromFraction(fraction: Double): Double {
        val f = fraction.coerceIn(0.0, 1.0)
        val raw = SettingsLimits.MIN_MAX_SPEED_MPS +
            (SettingsLimits.MAX_MAX_SPEED_MPS - SettingsLimits.MIN_MAX_SPEED_MPS) * f
        return step(raw, 10.0, SettingsLimits.MIN_MAX_SPEED_MPS, SettingsLimits.MAX_MAX_SPEED_MPS)
    }

    /** 打开「全局速度上限」：恢复上次启用值（钳到合法区间）；关闭写 0（0 = 不限）。 */
    fun maxSpeedForSwitch(enabled: Boolean, lastEnabledMps: Double): Double =
        if (enabled) {
            lastEnabledMps.coerceIn(SettingsLimits.MIN_MAX_SPEED_MPS, SettingsLimits.MAX_MAX_SPEED_MPS)
        } else {
            0.0
        }

    fun cadenceFraction(spm: Double): Double =
        fractionOf(spm, SettingsLimits.MIN_CADENCE_SPM, SettingsLimits.MAX_CADENCE_SPM)

    fun cadenceFromFraction(fraction: Double): Double {
        val f = fraction.coerceIn(0.0, 1.0)
        return (SettingsLimits.MIN_CADENCE_SPM +
            (SettingsLimits.MAX_CADENCE_SPM - SettingsLimits.MIN_CADENCE_SPM) * f).roundToInt().toDouble()
    }

    fun strideFraction(meters: Double): Double =
        fractionOf(meters, SettingsLimits.MIN_STRIDE_METERS, SettingsLimits.MAX_STRIDE_METERS)

    fun strideFromFraction(fraction: Double): Double {
        val f = fraction.coerceIn(0.0, 1.0)
        val raw = SettingsLimits.MIN_STRIDE_METERS +
            (SettingsLimits.MAX_STRIDE_METERS - SettingsLimits.MIN_STRIDE_METERS) * f
        return step(raw, 100.0, SettingsLimits.MIN_STRIDE_METERS, SettingsLimits.MAX_STRIDE_METERS)
    }

    fun isInfiniteLoop(loopCount: Int): Boolean = loopCount >= SettingsLimits.INFINITE_LOOP_THRESHOLD

    fun loopCountForSwitch(infinite: Boolean): Int =
        if (infinite) Int.MAX_VALUE else 1

    fun loopFraction(loopCount: Int): Double {
        val loops = loopCount.coerceIn(1, SettingsLimits.MAX_LOOPS)
        return ((loops - 1).toDouble() / (SettingsLimits.MAX_LOOPS - 1)).coerceIn(0.0, 1.0)
    }

    fun loopFromFraction(fraction: Double): Int {
        val f = fraction.coerceIn(0.0, 1.0)
        return (1 + (f * (SettingsLimits.MAX_LOOPS - 1)).roundToInt())
            .coerceIn(1, SettingsLimits.MAX_LOOPS)
    }

    // ---------- 心率 ----------

    fun heartRateJitterFraction(scale: Double): Double =
        (scale / SettingsLimits.MAX_HEART_RATE_JITTER_SCALE).coerceIn(0.0, 1.0)

    fun heartRateJitterFromFraction(fraction: Double): Double {
        val f = fraction.coerceIn(0.0, 1.0)
        return step(
            f * SettingsLimits.MAX_HEART_RATE_JITTER_SCALE,
            10.0,
            0.0,
            SettingsLimits.MAX_HEART_RATE_JITTER_SCALE,
        )
    }

    // ---------- GNSS ----------

    fun satelliteJitterFraction(ratio: Double): Double = ratio.coerceIn(0.0, 1.0)

    fun satelliteJitterFromFraction(fraction: Double): Double =
        step(fraction.coerceIn(0.0, 1.0), 100.0, 0.0, 1.0)

    fun pathJitterFraction(meters: Double): Double =
        (meters / SettingsLimits.MAX_PATH_JITTER_METERS).coerceIn(0.0, 1.0)

    fun pathJitterFromFraction(fraction: Double): Double =
        step(
            fraction.coerceIn(0.0, 1.0) * SettingsLimits.MAX_PATH_JITTER_METERS,
            10.0,
            0.0,
            SettingsLimits.MAX_PATH_JITTER_METERS,
        )

    fun altitudeJitterFraction(meters: Double): Double =
        (meters / SettingsLimits.MAX_ALTITUDE_JITTER_METERS).coerceIn(0.0, 1.0)

    fun altitudeJitterFromFraction(fraction: Double): Double =
        step(
            fraction.coerceIn(0.0, 1.0) * SettingsLimits.MAX_ALTITUDE_JITTER_METERS,
            10.0,
            0.0,
            SettingsLimits.MAX_ALTITUDE_JITTER_METERS,
        )
}
