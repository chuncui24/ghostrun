package com.ghostrun.core.sim

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CompassMathTest {

    @Test
    fun `identity rotation vector points north`() {
        val yaw = CompassMath.yawFromRotationVector(0f, 0f, 0f, 1f)
        assertEquals(0.0, yaw, 0.001)
    }

    @Test
    fun `yaw follows AOSP getOrientation convention`() {
        // 绕 Z 轴 +30° 的四元数，getOrientation 的 azimuth 应为 330（顺时针 30°）
        val half = Math.toRadians(15.0)
        val yaw = CompassMath.yawFromRotationVector(0f, 0f, sin(half).toFloat(), cos(half).toFloat())
        assertEquals(330.0, yaw, 0.5)
    }

    @Test
    fun `rotate rotation vector to target bearing`() {
        // 先构造一个 yaw=30 的姿态（Z 轴 -30°）
        val half = Math.toRadians(-15.0)
        val x = 0f
        val y = 0f
        val z = sin(half).toFloat()
        val w = cos(half).toFloat()

        val rotated = CompassMath.rotateRotationVector(x, y, z, w, 120.0)
        assertNotNull(rotated)
        val yawAfter = CompassMath.yawFromRotationVector(rotated[0], rotated[1], rotated[2], rotated[3])
        assertEquals(120.0, yawAfter, 0.5)
    }

    @Test
    fun `rotation vector rewrite preserves tilt`() {
        // 有俯仰的旋转矢量：绕 X 轴 -20° 再绕 Z 轴 40°，伪装航向只改 yaw，不把手机“掰平”
        val pitchHalf = Math.toRadians(-10.0)
        val yawHalf = Math.toRadians(20.0)
        val qPitch = floatArrayOf(sin(pitchHalf).toFloat(), 0f, 0f, cos(pitchHalf).toFloat())
        val qYaw = floatArrayOf(0f, 0f, sin(yawHalf).toFloat(), cos(yawHalf).toFloat())
        // q = qYaw * qPitch
        val qx = qYaw[3] * qPitch[0] + qYaw[0] * qPitch[3]
        val qy = qYaw[3] * qPitch[1]
        val qz = qYaw[3] * qPitch[2] + qYaw[2] * qPitch[3]
        val qw = qYaw[3] * qPitch[3] - qYaw[2] * qPitch[2]

        val before = tiltDegrees(qx, qy, qz, qw)
        val rotated = CompassMath.rotateRotationVector(qx, qy, qz, qw, 200.0)
        assertNotNull(rotated)
        val after = tiltDegrees(rotated[0], rotated[1], rotated[2], rotated[3])
        assertEquals(before, after, 0.5)
        val yawAfter = CompassMath.yawFromRotationVector(rotated[0], rotated[1], rotated[2], rotated[3])
        assertEquals(200.0, yawAfter, 0.5)
    }

    @Test
    fun `magnetic field yaw points north`() {
        assertEquals(0.0, CompassMath.magneticYaw(0f, 10f), 0.001)
        assertEquals(90.0, CompassMath.magneticYaw(-10f, 0f), 0.001)
        assertEquals(180.0, CompassMath.magneticYaw(0f, -10f), 0.001)
        assertEquals(270.0, CompassMath.magneticYaw(10f, 0f), 0.001)
    }

    @Test
    fun `rotate magnetic field to target bearing`() {
        val rotated = CompassMath.rotateMagneticField(0f, 10f, 90.0)
        assertEquals(90.0, CompassMath.magneticYaw(rotated[0], rotated[1]), 0.5)
        // 旋转不改变磁场模长
        val norm = kotlin.math.sqrt(rotated[0] * rotated[0] + rotated[1] * rotated[1])
        assertEquals(10.0, norm.toDouble(), 0.01)
    }

    @Test
    fun `truncated rotation vector scalar is reconstructed`() {
        val scalar = CompassMath.scalarFromTruncated(0f, 0f, 0f)
        assertEquals(1.0f, scalar, 0.0001f)
        // 输入若已经超出单位球，clamp 到 0 而不是 NaN
        assertEquals(0.0f, CompassMath.scalarFromTruncated(1f, 1f, 1f), 0.0001f)
    }

    /** 重力方向相对机身 Z 轴的倾角（pitch），取自旋转矩阵第三行；绕重力轴转向不改变它。 */
    private fun tiltDegrees(x: Float, y: Float, z: Float, w: Float): Double {
        val r21 = 2.0 * (y.toDouble() * z.toDouble() + x.toDouble() * w.toDouble())
        return Math.toDegrees(kotlin.math.asin((-r21).coerceIn(-1.0, 1.0)))
    }
}
