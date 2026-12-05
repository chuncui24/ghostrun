package com.ghostrun.core.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GnssNoiseTest {

    @Test
    fun `satellite count stays within configured range`() {
        val noise = GnssNoise(seed = 42L, satelliteJitterRatio = 0.30)
        var min = Int.MAX_VALUE
        var max = Int.MIN_VALUE
        var t = 0.0
        repeat(2000) {
            val s = noise.advance(1.0)
            t += 1.0
            min = minOf(min, s.satellites)
            max = maxOf(max, s.satellites)
            assertTrue(s.satellites in GnssState.MIN_SATELLITES..GnssState.MAX_SATELLITES,
                "satellites=${s.satellites} out of range")
        }
        assertTrue(max > min, "satellites never changed: $min..$max")
        assertTrue(min >= GnssState.MIN_SATELLITES && max <= GnssState.MAX_SATELLITES)
    }

    @Test
    fun `satellite count actually varies over time`() {
        val noise = GnssNoise(seed = 7L, satelliteJitterRatio = 0.35)
        val seen = mutableSetOf<Int>()
        repeat(600) { seen.add(noise.advance(1.0).satellites) }
        assertTrue(seen.size >= 3, "only saw $seen")
    }

    @Test
    fun `zero jitter keeps satellites at typical`() {
        val noise = GnssNoise(seed = 1L, satelliteJitterRatio = 0.0)
        val seen = mutableSetOf<Int>()
        repeat(300) { seen.add(noise.advance(1.0).satellites) }
        assertEquals(setOf(GnssState.TYPICAL_SATELLITES), seen, "with zero jitter should be constant, got $seen")
    }

    @Test
    fun `hdop stays in realistic range`() {
        val noise = GnssNoise(seed = 99L)
        repeat(1000) {
            val s = noise.advance(1.0)
            assertTrue(s.hdop in GnssState.MIN_HDOP..GnssState.MAX_HDOP, "hdop=${s.hdop}")
        }
    }

    @Test
    fun `more satellites means better hdop`() {
        // 直接验证内部关系：卫星数上升时 HDOP 应下降。
        // 用固定随机源消除噪声干扰，只看趋势。
        val noise = GnssNoise(seed = 5L, satelliteJitterRatio = 0.4)
        // 收集 (satellites, hdop) 对，按卫星数分组比较平均值
        val bySat = mutableMapOf<Int, MutableList<Double>>()
        repeat(3000) {
            val s = noise.advance(1.0)
            bySat.getOrPut(s.satellites) { mutableListOf() }.add(s.hdop)
        }
        val avg = bySat.mapValues { (_, v) -> v.average() }
        // 取卫星数最少和最多的两组比较
        val lowSat = avg.keys.min()
        val highSat = avg.keys.max()
        if (lowSat != highSat) {
            assertTrue(avg[lowSat]!! > avg[highSat]!!,
                "expected better HDOP at high satellites: low($lowSat)=${avg[lowSat]} high($highSat)=${avg[highSat]}")
        }
    }

    @Test
    fun `accuracy degrades when satellites drop`() {
        val noise = GnssNoise(seed = 3L, satelliteJitterRatio = 0.45)
        var lowSatAcc = 0.0
        var lowSatCount = 0
        var highSatAcc = 0.0
        var highSatCount = 0
        repeat(1500) {
            val s = noise.advance(1.0)
            if (s.satellites <= 7) { lowSatAcc += s.accuracyMeters; lowSatCount++ }
            if (s.satellites >= 13) { highSatAcc += s.accuracyMeters; highSatCount++ }
        }
        if (lowSatCount > 10 && highSatCount > 10) {
            val lowAvg = lowSatAcc / lowSatCount
            val highAvg = highSatAcc / highSatCount
            assertTrue(lowAvg > highAvg,
                "expected worse accuracy at low satellites: low=$lowAvg high=$highAvg")
        }
    }

    @Test
    fun `signal quality is within zero to three`() {
        val noise = GnssNoise(seed = 11L, satelliteJitterRatio = 0.4)
        repeat(1000) {
            val s = noise.advance(1.0)
            assertTrue(s.signalQuality in 0..3, "quality=${s.signalQuality}")
        }
    }

    @Test
    fun `reset restores initial state`() {
        val noise = GnssNoise(seed = 13L, satelliteJitterRatio = 0.4)
        repeat(100) { noise.advance(1.0) }
        noise.reset()
        val a = noise.advance(0.0)
        val b = GnssNoise(seed = 13L, satelliteJitterRatio = 0.4).advance(0.0)
        assertEquals(b.satellites, a.satellites)
        assertEquals(b.hdop, a.hdop, 1e-9)
    }

    @Test
    fun `retargetJitter changes behaviour at runtime`() {
        val noise = GnssNoise(seed = 17L, satelliteJitterRatio = 0.0)
        val constant = mutableSetOf<Int>()
        repeat(300) { constant.add(noise.advance(1.0).satellites) }
        assertEquals(1, constant.size)

        noise.retargetJitter(0.4)
        val varied = mutableSetOf<Int>()
        repeat(300) { varied.add(noise.advance(1.0).satellites) }
        assertTrue(varied.size > 1, "should vary after retargetJitter, got $varied")
    }

    @Test
    fun `stationary state is unfixed`() {
        assertFalse(GnssState.STATIONARY.fixed)
        assertEquals(0, GnssState.STATIONARY.satellites)
    }

    @Test
    fun `deterministic for same seed`() {
        val a = GnssNoise(seed = 123L)
        val b = GnssNoise(seed = 123L)
        repeat(500) {
            val sa = a.advance(1.0)
            val sb = b.advance(1.0)
            assertEquals(sa.satellites, sb.satellites)
            assertEquals(sa.hdop, sb.hdop, 1e-9)
            assertEquals(sa.accuracyMeters, sb.accuracyMeters, 1e-9)
        }
    }

    @Test
    fun `constructor rejects bad params`() {
        runCatching { GnssNoise(seed = 1L, satelliteJitterRatio = 1.5) }
            .onSuccess { throw AssertionError("should reject ratio > 1") }
        runCatching { GnssNoise(seed = 1L, minSatellites = 30, maxSatellites = 10) }
            .onSuccess { throw AssertionError("should reject max < min") }
        runCatching { GnssNoise(seed = 1L, retargetSeconds = 0.0) }
            .onSuccess { throw AssertionError("should reject non-positive retarget") }
    }
}
