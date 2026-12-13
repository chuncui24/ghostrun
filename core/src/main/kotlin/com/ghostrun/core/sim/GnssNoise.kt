package com.ghostrun.core.sim

/**
 * 模拟器吐给外界的 GNSS 观测状态。
 *
 * 真实 GPS 接收机在跑动中是这样的：
 * - 卫星数在 8~14 之间抖动，偶尔掉到 6（树荫/楼间）
 * - HDOP 随可见卫星几何变化，0.8~2.5 是常见范围
 * - 定位精度跟着 HDOP 和卫星数一起抖，不会是固定值
 *
 * 旧工具把这些写死成常量，一眼假。这里全部按统计模型抖动。
 */
data class GnssState(
    /** 可见卫星数。真实跑动中 8~14。 */
    val satellites: Int,
    /** 水平精度因子，越小越好。1.0 附近是良好几何。 */
    val hdop: Double,
    /** 估算水平定位精度，米。 */
    val accuracyMeters: Double,
    /** 信号质量 0~3，0 最差。 */
    val signalQuality: Int,
    /** 是否已锁定（false 时坐标不可信）。 */
    val fixed: Boolean,
) {
    companion object {
        val DEFAULT = GnssState(satellites = 10, hdop = 1.2, accuracyMeters = 4.0, signalQuality = 3, fixed = true)

        /** 模拟结束/无路线时的静止状态：不给坐标可信度。 */
        val STATIONARY = GnssState(satellites = 0, hdop = 99.0, accuracyMeters = 999.0, signalQuality = 0, fixed = false)

        /** 卫星数范围。 */
        const val MIN_SATELLITES = 6
        const val MAX_SATELLITES = 14
        const val TYPICAL_SATELLITES = 11

        /** HDOP 范围。 */
        const val MIN_HDOP = 0.6
        const val MAX_HDOP = 2.5

        /** 信号质量范围。 */
        const val MIN_SIGNAL = 0
        const val MAX_SIGNAL = 3
    }
}

/**
 * GNSS 噪声模型。
 *
 * 卫星数和 HDOP 不是独立的：可见卫星越多、几何越好，HDOP 越小。
 * 所以这里让卫星数先抖，再由卫星数反推 HDOP 的中心值，而不是两个参数各抖各的。
 */
class GnssNoise(
    private val seed: Long,
    /** 卫星数抖动幅度，0~1。0 表示卫星数恒定。 */
    var satelliteJitterRatio: Double = 0.18,
    /** 每隔多少秒重新采样一次卫星目标数。 */
    val retargetSeconds: Double = 6.0,
    /** 向目标靠拢的平滑系数。 */
    val smoothing: Double = 0.30,
    val minSatellites: Int = GnssState.MIN_SATELLITES,
    val maxSatellites: Int = GnssState.MAX_SATELLITES,
    /**
     * 可选的几何 DOP 提供者：入参是当前卫星数，返回真实几何反算的 DOP。
     * null 或返回 null 时回退「卫星数 → HDOP」的统计模型。
     */
    private val dopProvider: ((Int) -> DopValues?)? = null,
) {
    init {
        require(satelliteJitterRatio in 0.0..1.0) { "satelliteJitterRatio must be 0..1" }
        require(smoothing in 0.0..1.0) { "smoothing must be 0..1" }
        require(minSatellites in 4..20) { "minSatellites out of range" }
        require(maxSatellites in minSatellites..30) { "maxSatellites must be >= minSatellites" }
        require(retargetSeconds > 0.0) { "retargetSeconds must be positive" }
    }

    private var random = kotlin.random.Random(seed)
    private var currentSatellites: Double = GnssState.TYPICAL_SATELLITES.toDouble()
    private var targetSatellites: Double = currentSatellites
    private var elapsedSeconds: Double = 0.0

    /** 重置到初始状态（换路线、重启模拟时调用）。 */
    fun reset() {
        currentSatellites = GnssState.TYPICAL_SATELLITES.toDouble()
        targetSatellites = currentSatellites
        elapsedSeconds = 0.0
        // 重建随机源，保证 reset 后的序列与新建实例一致
        random = kotlin.random.Random(seed)
    }

    /** 运行中调整抖动幅度（设置页改了参数立刻生效）。 */
    fun retargetJitter(ratio: Double) {
        require(ratio in 0.0..1.0) { "satelliteJitterRatio must be 0..1" }
        satelliteJitterRatio = ratio
        if (ratio <= 0.0) {
            targetSatellites = GnssState.TYPICAL_SATELLITES.toDouble()
        }
    }

    /** 推进 dt 秒并返回当前 GNSS 状态。 */
    fun advance(dtSeconds: Double): GnssState {
        elapsedSeconds += dtSeconds.coerceAtLeast(0.0)

        if (satelliteJitterRatio > 0.0 && elapsedSeconds >= retargetSeconds) {
            val half = (maxSatellites - minSatellites) / 2.0
            val center = (minSatellites + maxSatellites) / 2.0
            targetSatellites = center + (random.nextDouble() * 2.0 - 1.0) * half * satelliteJitterRatio
            targetSatellites = targetSatellites.coerceIn(minSatellites.toDouble(), maxSatellites.toDouble())
            elapsedSeconds = 0.0
        }

        currentSatellites += (targetSatellites - currentSatellites) * smoothing
        currentSatellites = currentSatellites.coerceIn(minSatellites.toDouble(), maxSatellites.toDouble())

        val satellites = currentSatellites.toInt()
        // 优先用合成卫星几何反算 DOP；几何奇异/星数不足时回退统计模型。
        val geometric = dopProvider?.invoke(satellites)
        val hdop = (geometric?.hdop ?: hdopForSatellites(satellites)) +
            (random.nextDouble() - 0.5) * 0.12
        val clampedHdop = hdop.coerceIn(GnssState.MIN_HDOP, GnssState.MAX_HDOP)

        val accuracy = accuracyFor(satellites, clampedHdop) * (0.9 + random.nextDouble() * 0.2)
        val quality = signalQualityFor(satellites, clampedHdop)

        return GnssState(
            satellites = satellites,
            hdop = round2(clampedHdop),
            accuracyMeters = round1(accuracy),
            signalQuality = quality,
            fixed = satellites >= 5,
        )
    }

    /**
     * 卫星数 → HDOP 中心值。
     * 可见卫星越多，几何越好，HDOP 越小；饱和在 0.8 附近。
     */
    private fun hdopForSatellites(satellites: Int): Double {
        val t = satellites.coerceIn(minSatellites, maxSatellites).toDouble()
        val span = (maxSatellites - minSatellites).toDouble().coerceAtLeast(1.0)
        val ratio = (t - minSatellites) / span           // 0..1
        // 从 2.2 降到 0.8，带一点凸性（前几颗卫星贡献最大）
        return 2.2 - 1.4 * Math.sqrt(ratio.coerceIn(0.0, 1.0))
    }

    /**
     * 精度 ≈ HDOP × 基准误差，再按卫星数打折。
     * 这是教科书近似，够用且不会出现固定值。
     */
    private fun accuracyFor(satellites: Int, hdop: Double): Double {
        val base = 2.0 + (maxSatellites - satellites).coerceAtLeast(0) * 0.35
        return (hdop * base).coerceIn(1.5, 40.0)
    }

    private fun signalQualityFor(satellites: Int, hdop: Double): Int {
        val score = satellites.toDouble() / maxSatellites.toDouble() - (hdop - GnssState.MIN_HDOP) / 3.0
        return when {
            score > 0.55 -> 3
            score > 0.25 -> 2
            score > 0.00 -> 1
            else -> 0
        }
    }

    private fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0
    private fun round1(v: Double): Double = Math.round(v * 10.0) / 10.0
}
