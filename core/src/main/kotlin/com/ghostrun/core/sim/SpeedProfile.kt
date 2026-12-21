package com.ghostrun.core.sim

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.route.Track
import kotlin.math.abs

/**
 * 路线速度系数剖面：弯道减速 + 起步/终点平滑加减速。
 *
 * 只产出 0..1 的系数，不直接改速度：模拟器把系数同时乘到速度和步频上，
 * 保证「配速慢 → 步频低」依然自洽（GhostRun 的第一性变量是步频，见 [TrackSimulator]）。
 *
 * 系数来源：
 * - **曲率**：按相邻三点的航向变化估算局部曲率，弯道半径越小系数越低；
 *   连续采样（2 m 一个点）的圆弧会被窗口平滑成一段稳定减速区，而不是每个点一顿。
 * - **起步**：全程已跑距离小于 [START_RAMP_METERS] 时，从 0.5 平滑升到 1。
 *   闭环路线只在第一次起步生效，之后每圈经过起点不再减速。
 * - **终点**：开环路线最后 [END_RAMP_METERS] 米、或多圈路线的最后一圈末段，
 *   平滑降到 0.45，避免「到点瞬间从 3 m/s 归零」。
 *
 * 纯 Kotlin/JVM，可直接单测。
 */
class SpeedProfile private constructor(
    private val cumulative: DoubleArray,
    private val factors: DoubleArray,
    private val totalLength: Double,
    private val loop: Boolean,
    private val loopCount: Int,
    private val maxFactor: Double,
) {

    /**
     * 取当前距离处的速度系数。
     *
     * @param distanceInLoop 圈内已跑距离（0..totalLength）
     * @param travelledMeters 本次模拟累计已跑距离，用于判断是否还在起步阶段
     * @param loopIndex 当前圈号（从 0 开始），用于判断是否已到最后一圈
     */
    fun factorAt(
        distanceInLoop: Double,
        travelledMeters: Double,
        loopIndex: Int,
    ): Double {
        if (factors.isEmpty() || totalLength <= 0.0) return 1.0
        val d = distanceInLoop.coerceIn(0.0, totalLength)
        var factor = interpolate(d)

        // 起步：只在整个模拟的最初几米生效，闭环每圈回到起点不重复减速。
        if (travelledMeters < START_RAMP_METERS) {
            factor *= rampFactor(travelledMeters / START_RAMP_METERS)
        }

        // 终点：开环总是减速；闭环只在最后一圈减速。
        val lastLoop = !loop || loopIndex >= loopCount - 1
        if (lastLoop) {
            val remaining = totalLength - d
            if (remaining < END_RAMP_METERS) {
                factor *= rampFactor(remaining / END_RAMP_METERS)
            }
        }
        return factor.coerceIn(MIN_FACTOR, maxFactor)
    }

    private fun interpolate(d: Double): Double {
        var lo = 0
        var hi = cumulative.size - 1
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (cumulative[mid] <= d) lo = mid else hi = mid
        }
        val span = cumulative[hi] - cumulative[lo]
        val t = if (span <= 0.0) 0.0 else ((d - cumulative[lo]) / span).coerceIn(0.0, 1.0)
        return factors[lo] + (factors[hi] - factors[lo]) * t
    }

    companion object {
        /** 最低速度系数：再慢也不至于让配速看起来像走路。 */
        const val MIN_FACTOR = 0.45

        /** 直道补偿上限：防止多弯小圈直道补偿过多导致速度失真。 */
        const val MAX_COMPENSATED_FACTOR = 1.35

        /** 起步坡道长度（米）。 */
        const val START_RAMP_METERS = 12.0

        /** 终点坡道长度（米）。 */
        const val END_RAMP_METERS = 18.0

        /** 曲率减速增益：系数 = 1 / (1 + GAIN × 曲率)。 */
        const val CURVATURE_GAIN = 26.0

        /** 曲率平滑窗口半径（采样点个数，2 m 采样下约 ±4 m）。 */
        private const val CURVATURE_WINDOW = 2

        /**
         * 为一条路线建立速度剖面。
         *
         * @param loopCount 模拟圈数，只影响「最后一圈才减速到终点」的判断。
         * @param compensateAverage 是否做直道均速补偿，使多弯道路线全圈均速接近设定值。
         */
        fun forTrack(
            track: Track,
            loopCount: Int = 1,
            compensateAverage: Boolean = false,
        ): SpeedProfile {
            val pts = track.simulationPoints()
            if (pts.size < 2) {
                return SpeedProfile(DoubleArray(0), DoubleArray(0), 0.0, track.loop, loopCount, 1.0)
            }
            val n = pts.size
            val cumulative = DoubleArray(n)
            for (i in 1 until n) {
                cumulative[i] = cumulative[i - 1] + Geo.distanceMeters(pts[i - 1].toGeo(), pts[i].toGeo())
            }
            val total = cumulative[n - 1]

            // 1) 局部曲率：三点航向变化 / 平均步长。
            val raw = DoubleArray(n)
            for (i in 1 until n - 1) {
                val a = pts[i - 1].toGeo()
                val b = pts[i].toGeo()
                val c = pts[i + 1].toGeo()
                val d1 = Geo.distanceMeters(a, b)
                val d2 = Geo.distanceMeters(b, c)
                if (d1 < 1e-3 || d2 < 1e-3) continue
                val delta = angleDeltaDegrees(
                    Geo.bearingDegrees(a, b),
                    Geo.bearingDegrees(b, c),
                )
                raw[i] = Math.toRadians(delta) / ((d1 + d2) / 2.0)
            }

            // 2) 平滑曲率：避免在直道/弯道接缝处出现一帧的急减速。
            val smoothed = DoubleArray(n)
            for (i in 0 until n) {
                var sum = 0.0
                var weight = 0.0
                for (k in -CURVATURE_WINDOW..CURVATURE_WINDOW) {
                    val idx = i + k
                    if (idx < 0 || idx >= n) continue
                    val w = (CURVATURE_WINDOW + 1 - abs(k)).toDouble()
                    sum += raw[idx] * w
                    weight += w
                }
                smoothed[i] = if (weight > 0.0) sum / weight else 0.0
            }

            val factors = DoubleArray(n) { i ->
                (1.0 / (1.0 + CURVATURE_GAIN * smoothed[i])).coerceIn(MIN_FACTOR, 1.0)
            }
            val maxFactor = if (compensateAverage) MAX_COMPENSATED_FACTOR else 1.0
            if (compensateAverage && total > 0.0) {
                // 3) 直道均速补偿：按路程加权迭代两次，使全圈曲率均值的倒数贴近 1.0，
                // 避免直道触顶封死时未补偿到位，同时保持弯道依然慢于直道。
                repeat(2) {
                    var weightedSum = 0.0
                    var freeWeightedSum = 0.0
                    var cappedLen = 0.0
                    for (i in 1 until n) {
                        val segLen = cumulative[i] - cumulative[i - 1]
                        if (segLen <= 0.0) continue
                        val mid = (factors[i - 1] + factors[i]) * 0.5
                        weightedSum += mid * segLen
                        if (factors[i - 1] >= maxFactor - 1e-6 && factors[i] >= maxFactor - 1e-6) {
                            cappedLen += segLen
                        } else {
                            freeWeightedSum += mid * segLen
                        }
                    }
                    if (weightedSum > 0.0 && weightedSum < total - 1e-6 && freeWeightedSum > 0.0) {
                        val targetFreeSum = total - cappedLen * maxFactor
                        val scale = (targetFreeSum / freeWeightedSum).coerceAtLeast(1.0)
                        for (i in 0 until n) {
                            factors[i] = (factors[i] * scale).coerceIn(MIN_FACTOR, maxFactor)
                        }
                    }
                }
            }
            return SpeedProfile(cumulative, factors, total, track.loop, loopCount, maxFactor)
        }

        /** 航向差的绝对值，归一到 0..180 度。 */
        internal fun angleDeltaDegrees(from: Double, to: Double): Double {
            var delta = (to - from) % 360.0
            if (delta < 0.0) delta += 360.0
            return if (delta > 180.0) 360.0 - delta else delta
        }

        /** 0..1 的平滑坡道：smoothstep，端点导数为 0。 */
        private fun rampFactor(t: Double): Double {
            val x = t.coerceIn(0.0, 1.0)
            val eased = x * x * (3.0 - 2.0 * x)
            return 0.5 + 0.5 * eased
        }
    }
}
