package com.ghostrun.core.sim

import kotlin.math.abs
import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeartRateModelTest {

    @Test
    fun `steady state matches calibration formula`() {
        val model = HeartRateModel(seed = 1L, params = HeartRateParams.STANDARD)
        // 配速 5'00"/km (3.33 m/s)，步频 174 spm -> ~159 bpm
        val steady = model.steadyStateHr(speedMps = 3.33, cadenceSpm = 174.0)
        assertEquals(159.04, steady, 0.05)

        // 静止速度回落到静息心率
        assertEquals(HeartRateParams.STANDARD.restingHrBpm, model.steadyStateHr(0.0, 0.0), 1e-9)
        assertEquals(HeartRateParams.STANDARD.restingHrBpm, model.steadyStateHr(0.05, 40.0), 1e-9)
    }

    @Test
    fun `steady state increases with speed and cadence and respects bounds`() {
        val model = HeartRateModel(seed = 1L, params = HeartRateParams.STANDARD)
        val slow = model.steadyStateHr(2.0, 160.0)
        val fast = model.steadyStateHr(3.5, 160.0)
        val highCadence = model.steadyStateHr(3.5, 185.0)
        assertTrue(fast > slow, "faster speed should raise HR: slow=$slow fast=$fast")
        assertTrue(highCadence > fast, "higher cadence should raise HR: fast=$fast high=$highCadence")

        val clampedLow = model.steadyStateHr(0.2, 60.0)
        val clampedHigh = model.steadyStateHr(8.0, 220.0)
        assertEquals(HeartRateParams.STANDARD.minActiveHrBpm, clampedLow, 1e-9)
        assertEquals(HeartRateParams.STANDARD.maxHrBpm, clampedHigh, 1e-9)
    }

    @Test
    fun `cardiac lag phase matches exponential rise and is tick-rate invariant`() {
        val params = HeartRateParams.STANDARD.scaledJitter(0.0)
        val m1 = HeartRateModel(seed = 1L, params = params)
        val m2 = HeartRateModel(seed = 1L, params = params)

        val speed = 3.0
        val cadence = 172.0

        // 1 Hz 推进 50 秒（刚好等于 tauRiseSeconds）
        lateinit var s1: HeartRateState
        repeat(50) { s1 = m1.advance(1.0, speed, cadence) }

        // 4 Hz 推进 50 秒
        lateinit var s2: HeartRateState
        repeat(200) { s2 = m2.advance(0.25, speed, cadence) }

        val steady = m1.steadyStateHr(speed, cadence)
        val expectedAtTau = params.restingHrBpm + (steady - params.restingHrBpm) * (1.0 - exp(-1.0))

        assertEquals(expectedAtTau, s1.coreHrBpm, 1e-6)
        assertEquals(s1.coreHrBpm, s2.coreHrBpm, 1e-6)
        assertEquals(m1.estimateSteadyCurveAt(50.0, speed, cadence), s1.coreHrBpm, 1e-6)
    }

    @Test
    fun `cardiac drift starts after threshold and caps at maxDrift`() {
        val params = HeartRateParams.STANDARD.scaledJitter(0.0)
        val model = HeartRateModel(seed = 2L, params = params)

        // 跑满 driftStartSeconds (480s)，漂移应仍为 0
        repeat(480) {
            val s = model.advance(1.0, 2.8, 170.0)
            assertEquals(0.0, s.driftBpm, 1e-9, "drift appeared before threshold at step $it")
        }

        // 再跑 600 秒（10 分钟），漂移约 0.004 * 600 = 2.4 bpm
        lateinit var after10Min: HeartRateState
        repeat(600) { after10Min = model.advance(1.0, 2.8, 170.0) }
        assertEquals(2.4, after10Min.driftBpm, 1e-6)

        // 再跑很久，漂移封顶在 maxDriftBpm (12.0 bpm)
        repeat(5000) { model.advance(1.0, 2.8, 170.0) }
        val saturated = model.advance(1.0, 2.8, 170.0)
        assertEquals(params.maxDriftBpm, saturated.driftBpm, 1e-6)
        assertTrue(saturated.bpm <= params.maxHrBpm.toInt())
    }

    @Test
    fun `recovery phase decays smoothly toward resting heart rate`() {
        val params = HeartRateParams.STANDARD.scaledJitter(0.0)
        val model = HeartRateModel(seed = 3L, params = params)

        // 先跑 12 分钟进入稳态并累积一定漂移
        repeat(720) { model.advance(1.0, 3.2, 174.0) }
        val endState = model.advance(1.0, 3.2, 174.0)
        assertTrue(endState.bpm > 150)
        assertTrue(endState.driftBpm > 0.0)

        // 停跑 60 秒（等于 tauFallSeconds），核心心率应按 e^-1 回落
        lateinit var after60s: HeartRateState
        repeat(60) { after60s = model.advance(1.0, 0.0, 0.0, running = false) }
        val expectedCore = params.restingHrBpm +
            (endState.coreHrBpm - params.restingHrBpm) * exp(-1.0)
        assertEquals(expectedCore, after60s.coreHrBpm, 1e-5)
        assertTrue(after60s.bpm < 110, "expected HR below 110 after 1 min rest, got ${after60s.bpm}")
        assertTrue(after60s.driftBpm < endState.driftBpm, "drift should decay during rest")

        // 长时间休息后回到静息心率附近
        repeat(600) { after60s = model.advance(1.0, 0.0, 0.0, running = false) }
        assertEquals(params.restingHrBpm, after60s.coreHrBpm, 0.1)
    }

    @Test
    fun `low fitness profile has higher HR earlier drift and slower recovery than standard`() {
        val std = HeartRateModel(seed = 10L, params = HeartRateProfile.STANDARD.toParams(jitterScale = 0.0))
        val low = HeartRateModel(seed = 10L, params = HeartRateProfile.LOW_FITNESS.toParams(jitterScale = 0.0))

        // 1. 静息心率更高
        assertTrue(low.currentBpm > std.currentBpm)

        // 2. 同配速（2.8 m/s, 172 spm）跑 15 分钟：稳态、漂移均明显高于一般体质
        lateinit var sStd: HeartRateState
        lateinit var sLow: HeartRateState
        repeat(900) {
            sStd = std.advance(1.0, 2.8, 172.0)
            sLow = low.advance(1.0, 2.8, 172.0)
        }
        assertTrue(sLow.bpm - sStd.bpm >= 15, "std=${sStd.bpm}, low=${sLow.bpm}")
        assertTrue(sLow.driftBpm > sStd.driftBpm, "stdDrift=${sStd.driftBpm}, lowDrift=${sLow.driftBpm}")

        // 3. 停跑 60 秒后：体质较差者保留的超出静息心率比例更大（恢复更慢）
        val stdExcessBefore = sStd.coreHrBpm - std.params.restingHrBpm
        val lowExcessBefore = sLow.coreHrBpm - low.params.restingHrBpm
        repeat(60) {
            sStd = std.advance(1.0, 0.0, 0.0, running = false)
            sLow = low.advance(1.0, 0.0, 0.0, running = false)
        }
        val stdRemainRatio = (sStd.coreHrBpm - std.params.restingHrBpm) / stdExcessBefore
        val lowRemainRatio = (sLow.coreHrBpm - low.params.restingHrBpm) / lowExcessBefore
        assertTrue(
            lowRemainRatio > stdRemainRatio,
            "expected slower recovery ratio for low fitness: low=$lowRemainRatio std=$stdRemainRatio",
        )
    }

    @Test
    fun `dynamic speed change transitions smoothly without sudden jump`() {
        val model = HeartRateModel(seed = 5L, params = HeartRateParams.STANDARD.scaledJitter(0.0))
        repeat(240) { model.advance(1.0, 2.4, 160.0) }
        val before = model.advance(1.0, 2.4, 160.0)

        // 突然加速到 3.8 m/s，下一秒心率不应直接跳到新稳态
        val next = model.advance(1.0, 3.8, 185.0)
        val newSteady = model.steadyStateHr(3.8, 185.0)
        assertTrue(next.coreHrBpm > before.coreHrBpm)
        assertTrue(newSteady - next.coreHrBpm > 10.0, "should lag behind new steady state")
        assertTrue(abs(next.bpm - before.bpm) <= 3, "1s delta should be smooth: ${before.bpm} -> ${next.bpm}")
    }

    @Test
    fun `biological noise produces realistic variation and is deterministic per seed`() {
        val m1 = HeartRateModel(seed = 42L, params = HeartRateParams.STANDARD)
        val m2 = HeartRateModel(seed = 42L, params = HeartRateParams.STANDARD)

        // 先进入稳态
        repeat(240) {
            m1.advance(1.0, 2.8, 172.0)
            m2.advance(1.0, 2.8, 172.0)
        }

        val seen = mutableSetOf<Int>()
        repeat(60) {
            val a = m1.advance(1.0, 2.8, 172.0)
            val b = m2.advance(1.0, 2.8, 172.0)
            assertEquals(a.bpm, b.bpm)
            seen.add(a.bpm)
        }
        assertTrue(seen.size >= 3, "expected biological jitter around steady HR, got $seen")
    }

    @Test
    fun `snapshot restore and reset work cleanly`() {
        val m = HeartRateModel(seed = 7L, params = HeartRateParams.STANDARD.scaledJitter(0.0))
        repeat(600) { m.advance(1.0, 3.0, 172.0) }
        val snap = m.snapshot()
        val expectedNext = m.advance(1.0, 3.0, 172.0)

        val restored = HeartRateModel(seed = 99L, params = HeartRateParams.STANDARD.scaledJitter(0.0))
        restored.restore(snap)
        val actualNext = restored.advance(1.0, 3.0, 172.0)
        assertEquals(expectedNext.coreHrBpm, actualNext.coreHrBpm, 1e-9)
        assertEquals(expectedNext.driftBpm, actualNext.driftBpm, 1e-9)

        m.reset()
        assertEquals(HeartRateParams.STANDARD.restingHrBpm, m.currentCoreHrBpm, 1e-9)
        assertEquals(0.0, m.currentDriftBpm, 1e-9)
        assertEquals(0.0, m.currentActiveSeconds, 1e-9)
    }

    @Test
    fun `runtime profile update preserves current inertia`() {
        val m = HeartRateModel(seed = 8L, params = HeartRateProfile.STANDARD.toParams(0.0))
        repeat(180) { m.advance(1.0, 2.8, 170.0) }
        val beforeCore = m.currentCoreHrBpm

        m.updateParams(HeartRateProfile.LOW_FITNESS.toParams(0.0))
        assertEquals(beforeCore, m.currentCoreHrBpm, 1e-9)
        val next = m.advance(1.0, 2.8, 170.0)
        assertTrue(next.targetSteadyHrBpm > beforeCore)
        assertTrue(next.coreHrBpm > beforeCore)
    }

    @Test
    fun `invalid params are rejected`() {
        runCatching { HeartRateParams.STANDARD.copy(restingHrBpm = 20.0) }
            .onSuccess { throw AssertionError("should reject low restingHrBpm") }
        runCatching { HeartRateParams.STANDARD.copy(tauRiseSeconds = 0.0) }
            .onSuccess { throw AssertionError("should reject non-positive tauRiseSeconds") }
        runCatching { HeartRateParams.STANDARD.copy(maxHrBpm = 100.0) }
            .onSuccess { throw AssertionError("should reject maxHrBpm < minActiveHrBpm") }
    }
}
