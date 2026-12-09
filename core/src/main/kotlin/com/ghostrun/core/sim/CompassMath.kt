package com.ghostrun.core.sim

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 罗盘（航向）伪装用的数学。
 *
 * 为什么不能只改「方向传感器」：现代 App 极少直接读 `TYPE_ORIENTATION`，
 * 常见路径是 `TYPE_ROTATION_VECTOR`（四元数）→ 旋转矩阵 → `SensorManager.getOrientation()`，
 * 也有 SDK 直接读 `TYPE_MAGNETIC_FIELD` 自己算 atan2。三套数据源必须同时改写，
 * 否则目标 App 里地图箭头和罗盘会互相打架（一个朝路线、一个朝真实北）。
 *
 * 这里只做纯数学，Android 侧的 SensorEvent 替换由 Xposed 模块完成。
 *
 * 角度约定与 Android `SensorManager.getOrientation()` 的 azimuth 一致：
 * 0 = 正北，90 = 正东，顺时针增加，范围 [0, 360)。
 */
object CompassMath {

    /**
     * 从旋转矢量四元数 (x, y, z, w) 解出 azimuth。
     *
     * 与 AOSP `SensorManager.getOrientation()` 的 yaw 同一公式：
     * `atan2(R[1], R[4])`，其中 R 是四元数转出的 3x3 旋转矩阵（行主序）。
     * 旋转矩阵第一行第二列 = 2(xy - zw)，第二行第二列 = 1 - 2(x² + z²)。
     */
    fun yawFromRotationVector(x: Float, y: Float, z: Float, w: Float): Double {
        val r01 = 2.0 * (x.toDouble() * y.toDouble() - z.toDouble() * w.toDouble())
        val r11 = 1.0 - 2.0 * (x.toDouble() * x.toDouble() + z.toDouble() * z.toDouble())
        return normalizeDegrees(Math.toDegrees(atan2(r01, r11)))
    }

    /** 旋转矢量的第 4 个分量（scalar）在部分设备上缺失，按 Android 约定补出来。 */
    fun scalarFromTruncated(x: Float, y: Float, z: Float): Float {
        val remaining = 1.0 - (x.toDouble() * x + y.toDouble() * y + z.toDouble() * z)
        return sqrt(remaining.coerceAtLeast(0.0)).toFloat()
    }

    /**
     * 把旋转矢量四元数整体旋转，使解出来的 azimuth 等于 [targetBearingDeg]，保持俯仰/横滚不变。
     *
     * 推导：q 表示 device→ENU。绕 ENU 的 Z 轴（天顶）左乘一个 yaw 旋转 qΔ 后，
     * `getOrientation` 的 azimuth 变化恰好是 -θ（旋转矩阵 Rz(θ) 的 R[0][1] = -sinθ）。
     * 因此要让 azimuth 从 yaw 变到 bearing，需要 θ = yaw - bearing。
     *
     * @return [x, y, z, w]，已归一化；输入退化（全零）时返回 null。
     */
    fun rotateRotationVector(
        x: Float,
        y: Float,
        z: Float,
        w: Float,
        targetBearingDeg: Double,
    ): FloatArray? {
        val norm = sqrt((x.toDouble() * x + y.toDouble() * y + z.toDouble() * z + w.toDouble() * w))
        if (norm < 1e-6) return null
        val nx = (x / norm).toFloat()
        val ny = (y / norm).toFloat()
        val nz = (z / norm).toFloat()
        val nw = (w / norm).toFloat()

        val currentYaw = yawFromRotationVector(nx, ny, nz, nw)
        val theta = Math.toRadians(normalizeDiff(currentYaw - normalizeDegrees(targetBearingDeg)))
        val half = theta / 2.0
        val dz = sin(half)
        val dw = cos(half)

        // qΔ * q（qΔ 只有 z/w 分量）
        val rx = dw * nx - dz * ny
        val ry = dw * ny + dz * nx
        val rz = dw * nz + dz * nw
        val rw = dw * nw - dz * nz
        val resultNorm = sqrt(rx * rx + ry * ry + rz * rz + rw * rw)
        if (resultNorm < 1e-6) return null
        return floatArrayOf(
            (rx / resultNorm).toFloat(),
            (ry / resultNorm).toFloat(),
            (rz / resultNorm).toFloat(),
            (rw / resultNorm).toFloat(),
        )
    }

    /**
     * 磁场矢量的水平方位：与 `getOrientation` 的 azimuth 同一约定。
     *
     * 手机平放指北时 B=(0, Bn, 0)，azimuth 应为 0；指东时 B=(-Bn, 0, 0)，azimuth 应为 90，
     * 所以 yaw = atan2(-x, y)。
     */
    fun magneticYaw(x: Float, y: Float): Double =
        normalizeDegrees(Math.toDegrees(atan2(-x.toDouble(), y.toDouble())))

    /**
     * 旋转磁场水平分量，使由它算出的 azimuth 等于 [targetBearingDeg]。
     *
     * @return [x', y']；磁场本身不受 Z 影响。
     */
    fun rotateMagneticField(x: Float, y: Float, targetBearingDeg: Double): FloatArray {
        val currentYaw = magneticYaw(x, y)
        val theta = Math.toRadians(normalizeDiff(normalizeDegrees(targetBearingDeg) - currentYaw))
        val c = cos(theta)
        val s = sin(theta)
        return floatArrayOf(
            (x * c - y * s).toFloat(),
            (x * s + y * c).toFloat(),
        )
    }

    private fun normalizeDegrees(v: Double): Double {
        var d = v % 360.0
        if (d < 0.0) d += 360.0
        return d
    }

    /** 把角度差收敛到 (-180, 180]，避免 0/360 跨圈时转一大圈。 */
    private fun normalizeDiff(v: Double): Double {
        var d = v % 360.0
        if (d > 180.0) d -= 360.0
        if (d <= -180.0) d += 360.0
        return d
    }

    /** 仅用于测试与调用方断言：两个角度差是否在容差内。 */
    fun angularDistanceDeg(a: Double, b: Double): Double = abs(normalizeDiff(a - b))
}
