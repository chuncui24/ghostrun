package com.ghostrun.core.sim

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 心率仿真体质预设。
 *
 * 不同体能水平在相同配速/步频下的心血管响应差异显著：
 * - [STANDARD]：一般体质（健康青年/大学生，中等有氧基础）。
 * - [LOW_FITNESS]：体质较差者（较少锻炼/心肺耐力偏弱：静息心率偏高、
 *   同配速心率更高、起跑冲升更快、心血管漂移更早且更大、停跑恢复更慢）。
 */
enum class HeartRateProfile {
    STANDARD,
    LOW_FITNESS;

    fun toParams(jitterScale: Double = 1.0): HeartRateParams = when (this) {
        STANDARD -> HeartRateParams.STANDARD
        LOW_FITNESS -> HeartRateParams.LOW_FITNESS
    }.scaledJitter(jitterScale)
}

/**
 * 跑步心率生理动力学参数组。
 *
 * 模型包含四个生理维度：
 * 1. **稳态映射**：由当前速度 $v$ 与步频 $c$ 决定目标心率 $HR_{steady}(v, c)$；
 * 2. **一阶惯性响应**：起跑爬升（时间常数 $\tau_{rise}$）与停跑恢复（时间常数 $\tau_{fall}$）；
 * 3. **心血管漂移**：持续跑动超过阈值时长后心率缓慢线性上升（有上限）；
 * 4. **呼吸性窦性心律不齐（RSA）与高斯微扰**：避免心率曲线呈现不自然的平直整数。
 */
data class HeartRateParams(
    /** 静息心率，bpm。 */
    val restingHrBpm: Double,
    /** 参考速度与参考步频下的稳态基准心率，bpm。 */
    val baseSteadyHrBpm: Double,
    /** 参考速度，m/s。 */
    val refSpeedMps: Double,
    /** 参考步频，spm（步/分）。 */
    val refCadenceSpm: Double,
    /** 速度增益系数，bpm / (m/s)。 */
    val speedGainBpmPerMps: Double,
    /** 步频增益系数，bpm / spm。 */
    val cadenceGainBpmPerSpm: Double,
    /** 运动状态稳态心率下限，bpm。 */
    val minActiveHrBpm: Double,
    /** 最大心率上限，bpm。 */
    val maxHrBpm: Double,
    /** 输出心率绝对下限（允许静息微扰略低于 restingHrBpm），bpm。 */
    val minOutputHrBpm: Double = 45.0,
    /** 起跑/加速一阶惯性上升时间常数，秒。 */
    val tauRiseSeconds: Double,
    /** 减速/停跑恢复时间常数，秒。 */
    val tauFallSeconds: Double,
    /** 触发心血管漂移的累计运动时长阈值，秒。 */
    val driftStartSeconds: Double,
    /** 心血管漂移上升速率，bpm/s。 */
    val driftRateBpmPerSec: Double,
    /** 心血管漂移最大累积增量，bpm。 */
    val maxDriftBpm: Double,
    /** 呼吸性窦性心律不齐（RSA）正弦振幅，bpm。 */
    val rsaAmplitudeBpm: Double,
    /** 跑步呼吸周期，秒。 */
    val rsaPeriodSeconds: Double,
    /** Ornstein-Uhlenbeck 生理微扰稳态标准差，bpm。 */
    val noiseSigmaBpm: Double,
    /** 生理微扰相关时间常数，秒（保证不同采样间隔下抖动方差一致）。 */
    val noiseTauSeconds: Double = 1.2,
) {
    init {
        require(restingHrBpm in 35.0..120.0) { "restingHrBpm out of range: $restingHrBpm" }
        require(minOutputHrBpm in 30.0..restingHrBpm) { "minOutputHrBpm out of range: $minOutputHrBpm" }
        require(minActiveHrBpm in restingHrBpm..maxHrBpm) { "minActiveHrBpm out of range: $minActiveHrBpm" }
        require(maxHrBpm in minActiveHrBpm..220.0) { "maxHrBpm out of range: $maxHrBpm" }
        require(baseSteadyHrBpm in minActiveHrBpm..maxHrBpm) { "baseSteadyHrBpm out of range: $baseSteadyHrBpm" }
        require(refSpeedMps > 0.0) { "refSpeedMps must be positive" }
        require(refCadenceSpm > 0.0) { "refCadenceSpm must be positive" }
        require(speedGainBpmPerMps >= 0.0) { "speedGainBpmPerMps must not be negative" }
        require(cadenceGainBpmPerSpm >= 0.0) { "cadenceGainBpmPerSpm must not be negative" }
        require(tauRiseSeconds > 0.0) { "tauRiseSeconds must be positive" }
        require(tauFallSeconds > 0.0) { "tauFallSeconds must be positive" }
        require(driftStartSeconds >= 0.0) { "driftStartSeconds must not be negative" }
        require(driftRateBpmPerSec >= 0.0) { "driftRateBpmPerSec must not be negative" }
        require(maxDriftBpm >= 0.0) { "maxDriftBpm must not be negative" }
        require(rsaAmplitudeBpm >= 0.0) { "rsaAmplitudeBpm must not be negative" }
        require(rsaPeriodSeconds > 0.0) { "rsaPeriodSeconds must be positive" }
        require(noiseSigmaBpm >= 0.0) { "noiseSigmaBpm must not be negative" }
        require(noiseTauSeconds > 0.0) { "noiseTauSeconds must be positive" }
    }

    /** 按比例缩放 RSA 与高斯微扰幅度；传 0.0 可关闭随机扰动。 */
    fun scaledJitter(scale: Double): HeartRateParams {
        val s = scale.coerceIn(0.0, 2.0)
        return copy(
            rsaAmplitudeBpm = rsaAmplitudeBpm * s,
            noiseSigmaBpm = noiseSigmaBpm * s,
        )
    }

    companion object {
        /**
         * 一般体质预设（健康青年大学生）。
         * - 静息 68 bpm；6 分半左右（2.5 m/s, 160 spm）稳态约 142 bpm；
         * - 5 分钟配速（3.33 m/s, 174 spm）稳态约 159 bpm；
         * - 起跑 τ=50s，恢复 τ=60s，8 分钟后开始温和漂移。
         */
        val STANDARD = HeartRateParams(
            restingHrBpm = 68.0,
            baseSteadyHrBpm = 142.0,
            refSpeedMps = 2.5,
            refCadenceSpm = 160.0,
            speedGainBpmPerMps = 18.0,
            cadenceGainBpmPerSpm = 0.15,
            minActiveHrBpm = 105.0,
            maxHrBpm = 185.0,
            minOutputHrBpm = 45.0,
            tauRiseSeconds = 50.0,
            tauFallSeconds = 60.0,
            driftStartSeconds = 480.0,
            driftRateBpmPerSec = 0.004,
            maxDriftBpm = 12.0,
            rsaAmplitudeBpm = 1.5,
            rsaPeriodSeconds = 3.2,
            noiseSigmaBpm = 1.0,
            noiseTauSeconds = 1.2,
        )

        /**
         * 体质较差者预设（较少锻炼、心肺耐力偏弱人群）。
         * - 静息 80 bpm；相同配速下稳态心率显著更高（基准 158 bpm，速度增益更陡 22 bpm/(m/s)）；
         * - 交感启动更急（τ_rise=38s），停跑后心率回落明显更慢（τ_fall=95s）；
         * - 5 分钟后即出现较明显的心血管疲劳漂移（+4.2 bpm/10min）。
         */
        val LOW_FITNESS = HeartRateParams(
            restingHrBpm = 80.0,
            baseSteadyHrBpm = 158.0,
            refSpeedMps = 2.5,
            refCadenceSpm = 160.0,
            speedGainBpmPerMps = 22.0,
            cadenceGainBpmPerSpm = 0.18,
            minActiveHrBpm = 115.0,
            maxHrBpm = 195.0,
            minOutputHrBpm = 50.0,
            tauRiseSeconds = 38.0,
            tauFallSeconds = 95.0,
            driftStartSeconds = 300.0,
            driftRateBpmPerSec = 0.007,
            maxDriftBpm = 16.0,
            rsaAmplitudeBpm = 1.8,
            rsaPeriodSeconds = 2.8,
            noiseSigmaBpm = 1.2,
            noiseTauSeconds = 1.2,
        )
    }
}

/** 单次心率步进后的观测状态。 */
data class HeartRateState(
    /** 最终输出心率（四舍五入整数，bpm）。 */
    val bpm: Int,
    /** 不含漂移与瞬时扰动的一阶惯性核心心率（bpm）。 */
    val coreHrBpm: Double,
    /** 当前累积的心血管漂移量（bpm）。 */
    val driftBpm: Double,
    /** 当前速度/步频对应的稳态目标心率（bpm）。 */
    val targetSteadyHrBpm: Double,
)

/** 用于进程恢复或持久化快照的心率状态。 */
data class HeartRateSnapshot(
    val coreHrBpm: Double,
    val driftBpm: Double,
    val activeSeconds: Double,
)

/**
 * 跑步生理心率动力学仿真器。
 *
 * 采用离散精确一阶惯性递推：
 * $HR_{core}(t + Delta t) = HR_{core}(t) + (HR_{target}(t) - HR_{core}(t)) cdot (1 - e^{-Delta t / 	au})$
 *
 * 当速度与步频恒定时，结果与解析公式 $HR_{rest} + (HR_{steady} - HR_{rest})(1 - e^{-t/	au})$
 * 完全一致；同时在实时调速、暂停休息或真实跑步联动等变速场景下保持平滑过渡，不会出现阶跃跳变。
 *
 * 纯 Kotlin/JVM 实现，无 Android 依赖。
 */
class HeartRateModel(
    private val seed: Long,
    params: HeartRateParams = HeartRateParams.STANDARD,
) {
    var params: HeartRateParams = params
        private set

    private var random: Random = Random(seed)

    private var coreHrBpm: Double = params.restingHrBpm
    private var driftBpm: Double = 0.0
    private var activeSeconds: Double = 0.0
    private var phaseSeconds: Double = 0.0
    private var noiseBpm: Double = 0.0

    val currentCoreHrBpm: Double get() = coreHrBpm
    val currentDriftBpm: Double get() = driftBpm
    val currentActiveSeconds: Double get() = activeSeconds
    val currentBpm: Int
        get() = (coreHrBpm + driftBpm + noiseBpm)
            .coerceIn(params.minOutputHrBpm, params.maxHrBpm)
            .roundToInt()

    /** 计算给定速度与步频下的稳态目标心率（不含起跑滞后、漂移与噪声）。 */
    fun steadyStateHr(speedMps: Double, cadenceSpm: Double): Double {
        if (speedMps <= ACTIVE_SPEED_THRESHOLD_MPS) return params.restingHrBpm
        val raw = params.baseSteadyHrBpm +
            params.speedGainBpmPerMps * (speedMps - params.refSpeedMps) +
            params.cadenceGainBpmPerSpm * (cadenceSpm - params.refCadenceSpm)
        return raw.coerceIn(params.minActiveHrBpm, params.maxHrBpm)
    }

    /**
     * 恒定配速场景下的无状态解析估计（含起跑爬升与心血管漂移，不含瞬时微扰）。
     * 适合预览整段配速的心率曲线或离线批量补全。
     */
    fun estimateSteadyCurveAt(
        elapsedSeconds: Double,
        speedMps: Double,
        cadenceSpm: Double,
    ): Double {
        val t = elapsedSeconds.coerceAtLeast(0.0)
        val steady = steadyStateHr(speedMps, cadenceSpm)
        if (speedMps <= ACTIVE_SPEED_THRESHOLD_MPS) return params.restingHrBpm
        val transient = params.restingHrBpm +
            (steady - params.restingHrBpm) * (1.0 - exp(-t / params.tauRiseSeconds))
        val drift = (params.driftRateBpmPerSec * (t - params.driftStartSeconds).coerceAtLeast(0.0))
            .coerceIn(0.0, params.maxDriftBpm)
        return (transient + drift).coerceIn(params.minOutputHrBpm, params.maxHrBpm)
    }

    /** 停跑恢复期的无状态指数回落估计（不含瞬时微扰）。 */
    fun estimateRecoveryAt(recoverySeconds: Double, endHrBpm: Double): Double {
        val t = recoverySeconds.coerceAtLeast(0.0)
        val raw = params.restingHrBpm +
            (endHrBpm - params.restingHrBpm) * exp(-t / params.tauFallSeconds)
        return raw.coerceIn(params.minOutputHrBpm, params.maxHrBpm)
    }

    /** 运行时更新生理参数（例如切换体质预设或微扰开关），保留当前心率惯性状态。 */
    fun updateParams(newParams: HeartRateParams) {
        params = newParams
        coreHrBpm = coreHrBpm.coerceIn(newParams.minOutputHrBpm, newParams.maxHrBpm)
        driftBpm = driftBpm.coerceIn(0.0, newParams.maxDriftBpm)
        if (newParams.noiseSigmaBpm == 0.0) {
            noiseBpm = 0.0
        }
    }

    /** 推进一个时间步长，返回当前瞬时心率状态。 */
    fun advance(
        dtSeconds: Double,
        speedMps: Double,
        cadenceSpm: Double,
        running: Boolean = true,
    ): HeartRateState {
        val dt = dtSeconds.coerceAtLeast(0.0)
        phaseSeconds += dt

        val active = running && speedMps > ACTIVE_SPEED_THRESHOLD_MPS
        val targetCore = if (active) steadyStateHr(speedMps, cadenceSpm) else params.restingHrBpm

        if (active) {
            val prevActive = activeSeconds
            activeSeconds += dt
            val prevAbove = (prevActive - params.driftStartSeconds).coerceAtLeast(0.0)
            val currAbove = (activeSeconds - params.driftStartSeconds).coerceAtLeast(0.0)
            val driftDt = (currAbove - prevAbove).coerceAtLeast(0.0)
            if (driftDt > 0.0) {
                driftBpm = (driftBpm + params.driftRateBpmPerSec * driftDt)
                    .coerceIn(0.0, params.maxDriftBpm)
            }
        } else if (dt > 0.0 && driftBpm > 0.0) {
            // 停跑恢复期：体温与漂移随恢复时间常数同步衰减
            driftBpm *= exp(-dt / params.tauFallSeconds)
        }

        if (dt > 0.0) {
            val tau = if (targetCore >= coreHrBpm) params.tauRiseSeconds else params.tauFallSeconds
            val alpha = 1.0 - exp(-dt / tau)
            coreHrBpm += (targetCore - coreHrBpm) * alpha
        }

        val rsa = computeRsa(active)
        if (dt > 0.0) {
            updateNoise(dt)
        } else if (params.noiseSigmaBpm == 0.0) {
            noiseBpm = 0.0
        }

        val total = (coreHrBpm + driftBpm + rsa + noiseBpm)
            .coerceIn(params.minOutputHrBpm, params.maxHrBpm)

        return HeartRateState(
            bpm = total.roundToInt(),
            coreHrBpm = coreHrBpm,
            driftBpm = driftBpm,
            targetSteadyHrBpm = targetCore,
        )
    }

    fun snapshot(): HeartRateSnapshot = HeartRateSnapshot(
        coreHrBpm = coreHrBpm,
        driftBpm = driftBpm,
        activeSeconds = activeSeconds,
    )

    fun restore(snapshot: HeartRateSnapshot) {
        coreHrBpm = snapshot.coreHrBpm.coerceIn(params.minOutputHrBpm, params.maxHrBpm)
        driftBpm = snapshot.driftBpm.coerceIn(0.0, params.maxDriftBpm)
        activeSeconds = snapshot.activeSeconds.coerceAtLeast(0.0)
    }

    fun reset() {
        random = Random(seed)
        coreHrBpm = params.restingHrBpm
        driftBpm = 0.0
        activeSeconds = 0.0
        phaseSeconds = 0.0
        noiseBpm = 0.0
    }

    private fun computeRsa(active: Boolean): Double {
        if (params.rsaAmplitudeBpm <= 0.0) return 0.0
        val amp = if (active) params.rsaAmplitudeBpm else params.rsaAmplitudeBpm * 0.4
        val period = if (active) params.rsaPeriodSeconds else params.rsaPeriodSeconds * 1.4
        return amp * sin(2.0 * PI * phaseSeconds / period)
    }

    private fun updateNoise(dt: Double) {
        if (params.noiseSigmaBpm <= 0.0) {
            noiseBpm = 0.0
            return
        }
        val decay = exp(-dt / params.noiseTauSeconds)
        val innovationScale = sqrt((1.0 - decay * decay).coerceAtLeast(0.0))
        noiseBpm = noiseBpm * decay + nextGaussian() * params.noiseSigmaBpm * innovationScale
    }

    private fun nextGaussian(): Double {
        val u1 = random.nextDouble().coerceAtLeast(1e-12)
        val u2 = random.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    companion object {
        /** 低于此速度视为静止/停跑（进入心率恢复阶段），m/s。 */
        const val ACTIVE_SPEED_THRESHOLD_MPS = 0.1
    }
}
