package com.ghostrun.core.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsMathTest {

    @Test
    fun `fraction and value round trip stays within one step`() {
        // 1.0..12.0，步进 0.1：任意 fraction 还原后回算的 fraction 误差不超过半步。
        val stepFraction = 0.1 / (SettingsLimits.MAX_MAX_SPEED_MPS - SettingsLimits.MIN_MAX_SPEED_MPS)
        var f = 0.0
        while (f <= 1.0) {
            val value = SettingsMath.maxSpeedFromFraction(f)
            val back = SettingsMath.maxSpeedFraction(value)
            assertTrue(kotlin.math.abs(back - f) <= stepFraction + 1e-9, "f=$f value=$value back=$back")
            f += 0.05
        }
    }

    @Test
    fun `max speed clamps out of range fractions`() {
        assertEquals(SettingsLimits.MIN_MAX_SPEED_MPS, SettingsMath.maxSpeedFromFraction(-3.0))
        assertEquals(SettingsLimits.MAX_MAX_SPEED_MPS, SettingsMath.maxSpeedFromFraction(9.0))
        assertEquals(0.0, SettingsMath.maxSpeedFraction(-1.0), 0.0)
        assertEquals(1.0, SettingsMath.maxSpeedFraction(99.0), 0.0)
    }

    @Test
    fun `speed switch restores last enabled value and writes zero when off`() {
        assertEquals(5.5, SettingsMath.maxSpeedForSwitch(true, 5.5), 1e-9)
        // 上次值超出合法区间时钳到边界
        assertEquals(
            SettingsLimits.MAX_MAX_SPEED_MPS,
            SettingsMath.maxSpeedForSwitch(true, 99.0),
            1e-9,
        )
        assertEquals(0.0, SettingsMath.maxSpeedForSwitch(false, 5.5), 0.0)
    }

    @Test
    fun `cadence snaps to whole steps per minute`() {
        // 60..200 共 140 的跨度，0.5 位置 = 130
        assertEquals(130.0, SettingsMath.cadenceFromFraction(0.5), 0.0)
        // 0.3333 * 140 = 46.66 -> 47 => 107
        assertEquals(107.0, SettingsMath.cadenceFromFraction(0.3333), 0.0)
        assertEquals(1.0, SettingsMath.cadenceFraction(999.0), 0.0)
        assertEquals(0.0, SettingsMath.cadenceFraction(0.0), 0.0)
    }

    @Test
    fun `stride snaps to centimeters`() {
        // 0.5..1.5，中间 1.0
        assertEquals(1.0, SettingsMath.strideFromFraction(0.5), 0.0)
        // 0.3333 -> 0.5+0.3333 = 0.8333 -> 0.83
        assertEquals(0.83, SettingsMath.strideFromFraction(0.3333), 1e-9)
        assertEquals(1.5, SettingsMath.strideFromFraction(2.0), 0.0)
    }

    @Test
    fun `loop count maps to integer rings and infinite threshold`() {
        assertEquals(1, SettingsMath.loopCountForSwitch(false))
        assertEquals(Int.MAX_VALUE, SettingsMath.loopCountForSwitch(true))
        assertFalse(SettingsMath.isInfiniteLoop(20))
        assertTrue(SettingsMath.isInfiniteLoop(Int.MAX_VALUE))

        assertEquals(0.0, SettingsMath.loopFraction(1), 0.0)
        assertEquals(1.0, SettingsMath.loopFraction(20), 0.0)
        assertEquals(1, SettingsMath.loopFromFraction(0.0))
        assertEquals(20, SettingsMath.loopFromFraction(1.0))
        // 超出范围钳制
        assertEquals(1, SettingsMath.loopFromFraction(-1.0))
        assertEquals(20, SettingsMath.loopFromFraction(3.0))
    }

    @Test
    fun `heart rate jitter snaps to one decimal within 0 to 2`() {
        assertEquals(1.0, SettingsMath.heartRateJitterFromFraction(0.5), 1e-9)
        assertEquals(0.0, SettingsMath.heartRateJitterFromFraction(0.0), 0.0)
        assertEquals(2.0, SettingsMath.heartRateJitterFromFraction(1.0), 0.0)
        // 0.3333 => 0.6666 -> 0.7
        assertEquals(0.7, SettingsMath.heartRateJitterFromFraction(0.3333), 1e-9)
        assertEquals(0.5, SettingsMath.heartRateJitterFraction(1.0), 0.0)
    }

    @Test
    fun `satellite jitter snaps to percent`() {
        assertEquals(0.37, SettingsMath.satelliteJitterFromFraction(0.369), 1e-9)
        assertEquals(1.0, SettingsMath.satelliteJitterFromFraction(2.0), 0.0)
        assertEquals(0.0, SettingsMath.satelliteJitterFromFraction(-1.0), 0.0)
    }

    @Test
    fun `path and altitude jitter snap to decimeter and clamp`() {
        assertEquals(1.5, SettingsMath.pathJitterFromFraction(0.5), 1e-9)
        assertEquals(3.0, SettingsMath.pathJitterFromFraction(1.0), 0.0)
        assertEquals(1.0, SettingsMath.altitudeJitterFromFraction(0.5), 1e-9)
        assertEquals(2.0, SettingsMath.altitudeJitterFromFraction(9.0), 0.0)
        assertEquals(0.5, SettingsMath.pathJitterFraction(1.5), 0.0)
        assertEquals(0.5, SettingsMath.altitudeJitterFraction(1.0), 0.0)
    }
}
