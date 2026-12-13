package com.ghostrun.core.elevation

import kotlin.math.floor

/**
 * 沿路线的海拔剖面：等距采样点上的海拔（米），按「已跑距离 / 路线总长」线性插值。
 *
 * 采样点必须由 [ElevationSampler.sampleTrack] 产生：第 i 个样本对应
 * `fraction = i / (n - 1)`，与 `TrackSimulator.progressInLoop` 是同一把尺子，
 * 剖面才和 `Track.simulationPoints()`（闭环唯一真源，AGENTS.md §3.4）对齐。
 *
 * 纯 Kotlin/JVM，不依赖 Android，可以直接跑单测。
 */
class ElevationProfile private constructor(private val altitudes: DoubleArray) {

    /** 样本数。 */
    val sampleCount: Int get() = altitudes.size

    /**
     * 路线进度 [fraction]（0..1）处的海拔，样本之间线性插值。
     *
     * 越界值夹到 [0, 1]；NaN 按 0 处理；单样本剖面恒返回该样本。
     */
    fun altitudeAt(fraction: Double): Double {
        if (altitudes.isEmpty()) return 0.0
        if (altitudes.size == 1) return altitudes[0]
        val f = if (fraction.isNaN()) 0.0 else fraction.coerceIn(0.0, 1.0)
        val position = f * (altitudes.size - 1)
        val lower = floor(position).toInt().coerceIn(0, altitudes.size - 2)
        val ratio = position - lower
        return altitudes[lower] + (altitudes[lower + 1] - altitudes[lower]) * ratio
    }

    companion object {
        /**
         * 用一串采样海拔建剖面。
         *
         * 空列表、含非有限值（NaN / Infinity，对应服务端 JSON null）时返回 null：
         * 宁可整体回退平海拔，也不要给出一条半截错位的剖面。
         */
        fun of(samples: List<Double>): ElevationProfile? {
            if (samples.isEmpty()) return null
            if (samples.any { !it.isFinite() }) return null
            return ElevationProfile(samples.toDoubleArray())
        }

        /** 平海拔剖面：整条路线同一个海拔，等价于旧的 `SimulationConfig.baseAltitudeMeters`。 */
        fun flat(altitude: Double): ElevationProfile = ElevationProfile(doubleArrayOf(altitude))
    }
}
