package com.ghostrun.core.sim

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 一组 DOP（精度因子）值。 */
data class DopValues(
    val hdop: Double,
    val vdop: Double,
    val pdop: Double,
)

/**
 * 由合成卫星的仰角 / 方位角几何分布反算 DOP。
 *
 * 真实接收机不是「卫星越多 HDOP 就一定越小」：卫星全挤在低仰角同一侧时，
 * 几何矩阵接近奇异，HDOP 会明显变差。之前 GhostRun 的 HDOP 直接用卫星数查表，
 * 会出现「卫星都在低仰角但 HDOP 极好」的逻辑矛盾；这里按标准做法算：
 * 每颗星一条视线向量 → 设计矩阵 G（E/N/U/钟差）→ (GᵀG)⁻¹ → 取对角线。
 *
 * 纯 Kotlin/JVM，无 Android 依赖。
 */
object DopGeometry {

    /** 参与解算的最大卫星数（真实接收机也不会把所有可见星都塞进解算）。 */
    private const val MAX_USED = 16

    /**
     * 计算 DOP；可见星不足 4 颗或几何奇异时返回 null（调用方回退统计模型）。
     */
    fun compute(sats: List<SyntheticSatellite>): DopValues? {
        val used = sats
            .filter { it.elevationDeg > 0f && it.usedInFix }
            .sortedByDescending { it.cn0DbHz }
            .take(MAX_USED)
            .ifEmpty { return null }
        if (used.size < 4) return null

        val rows = Array(used.size) { DoubleArray(4) }
        used.forEachIndexed { index, sat ->
            val el = Math.toRadians(sat.elevationDeg.toDouble().coerceIn(0.0, 90.0))
            val az = Math.toRadians(sat.azimuthDeg.toDouble())
            val cosEl = cos(el)
            // 视线单位向量（东、北、天），取负号表示「从卫星指向接收机」。
            rows[index][0] = -sin(az) * cosEl
            rows[index][1] = -cos(az) * cosEl
            rows[index][2] = -sin(el)
            rows[index][3] = 1.0
        }

        val normal = Array(4) { i ->
            DoubleArray(4) { j ->
                var sum = 0.0
                for (row in rows) sum += row[i] * row[j]
                sum
            }
        }
        val inv = invert4(normal) ?: return null

        val h = inv[0][0] + inv[1][1]
        val v = inv[2][2]
        val p = h + v
        if (!h.isFinite() || !v.isFinite() || !p.isFinite()) return null
        if (h <= 0.0 || v <= 0.0) return null
        return DopValues(
            hdop = sqrt(h),
            vdop = sqrt(v),
            pdop = sqrt(p),
        )
    }

    /** 4×4 高斯-约当求逆；奇异时返回 null。 */
    private fun invert4(m: Array<DoubleArray>): Array<DoubleArray>? {
        val n = 4
        val a = Array(n) { DoubleArray(2 * n) }
        for (i in 0 until n) {
            for (j in 0 until n) a[i][j] = m[i][j]
            a[i][n + i] = 1.0
        }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) {
                if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            }
            if (abs(a[pivot][col]) < 1e-12) return null
            if (pivot != col) {
                val tmp = a[pivot]
                a[pivot] = a[col]
                a[col] = tmp
            }
            val pv = a[col][col]
            for (j in 0 until 2 * n) a[col][j] /= pv
            for (r in 0 until n) {
                if (r == col) continue
                val factor = a[r][col]
                if (factor == 0.0) continue
                for (j in 0 until 2 * n) a[r][j] -= factor * a[col][j]
            }
        }
        return Array(n) { i -> DoubleArray(n) { j -> a[i][n + j] } }
    }
}
