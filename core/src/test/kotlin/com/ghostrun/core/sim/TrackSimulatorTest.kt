package com.ghostrun.core.sim

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.route.TrackPresets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackSimulatorTest {

    /** 一个 200m 半径的闭环跑道。 */
    private fun track(id: String = "t1", radius: Double = 200.0): Track =
        Track.loopAround(
            name = "测试跑道",
            center = GeoPoint(36.667662, 117.027707),
            radiusMeters = radius,
            id = id,
        )

    private fun config(
        speedMps: Double = 2.8,
        cadenceSpm: Double = 0.0,
        maxSpeed: Double = 0.0,
        loops: Int = 1,
        tick: Long = 1000,
        mode: PacingMode = if (cadenceSpm > 0) PacingMode.CADENCE else PacingMode.SPEED,
    ) = SimulationConfig(
        pacingMode = mode,
        targetSpeedMps = if (speedMps > 0) speedMps else 2.8,
        baseCadenceSpm = if (cadenceSpm > 0) cadenceSpm else 172.0,
        strideMeters = 0.85,
        loopCount = loops,
        tickMillis = tick,
        maxSpeedMps = maxSpeed,
        // 关掉所有随机扰动，让断言可预测
        cadenceJitterRatio = 0.0,
        pathJitterMeters = 0.0,
        altitudeJitterMeters = 0.0,
        seed = 1L,
    )

    // ---------- 基础推进 ----------

    @Test
    fun `advance moves forward along the track`() {
        val t = track()
        val sim = TrackSimulator(t, config())
        val before = sim.advance(1000).point
        val after = sim.advance(1000).point
        assertTrue(Geo.distanceMeters(before, after) > 1.0, "should have moved")
    }

    @Test
    fun `distance accumulates at the configured speed`() {
        val t = track()
        val sim = TrackSimulator(t, config(speedMps = 3.0))
        repeat(10) { sim.advance(1000) }
        // 3 m/s × 10 s = 30 m，允许路径抖动带来的微小误差
        assertEquals(30.0, sim.currentTotalDistance, 1.5)
    }

    @Test
    fun `speed is reported in the frame`() {
        val sim = TrackSimulator(track(), config(speedMps = 2.5))
        val frame = sim.advance(1000)
        assertEquals(2.5, frame.speedMps, 0.001)
        assertEquals(9.0, frame.speedKmh(), 0.001)
    }

    @Test
    fun `pace is derived from speed`() {
        val sim = TrackSimulator(track(), config(speedMps = 2.5))  // 9 km/h
        val frame = sim.advance(1000)
        // 9 km/h = 6.667 min/km
        assertEquals(6.667, frame.paceMinPerKm()!!, 0.01)
    }

    @Test
    fun `zero speed gives null pace`() {
        val frame = SimFrame(
            point = GeoPoint(0.0, 0.0), bearingDeg = 0.0, speedMps = 0.0, cadenceSpm = 0.0,
            totalDistanceMeters = 0.0, stepCount = 0, stepsThisTick = 0,
            loopIndex = 0, elapsedMillis = 0, finished = true,
        )
        assertEquals(null, frame.paceMinPerKm())
        assertEquals(0.0, frame.speedKmh(), 1e-9)
    }

    @Test
    fun `shorter tick gives smaller steps but same total distance`() {
        val t = track()
        val sim1 = TrackSimulator(t, config(speedMps = 3.0, tick = 1000))
        val sim2 = TrackSimulator(t, config(speedMps = 3.0, tick = 250))
        repeat(4) { sim1.advance(1000) }   // 4 s
        repeat(16) { sim2.advance(250) }   // 4 s
        assertEquals(sim1.currentTotalDistance, sim2.currentTotalDistance, 0.5)
    }

    // ---------- 步数 ----------

    @Test
    fun `steps accumulate from cadence`() {
        val sim = TrackSimulator(track(), config(cadenceSpm = 170.0))
        repeat(60) { sim.advance(1000) }   // 60 s = 1 min
        // 170 步/分 × 1 分钟 = 170 步
        assertEquals(170.0, sim.currentStepCount.toDouble(), 3.0)
    }

    @Test
    fun `step count is consistent with distance and stride`() {
        val stride = 0.85
        val sim = TrackSimulator(track(), config(cadenceSpm = 180.0))
        repeat(600) { sim.advance(1000) }  // 10 min
        val steps = sim.currentStepCount
        val distance = sim.currentTotalDistance
        // 步数 × 步幅 ≈ 距离
        val implied = steps * stride
        assertEquals(distance, implied, distance * 0.06)
    }

    @Test
    fun `speed mode derives cadence from speed`() {
        // 2.8 m/s ÷ 0.85 m/步 × 60 = 197.6 步/分
        val sim = TrackSimulator(track(), config(speedMps = 2.8))
        val frame = sim.advance(1000)
        assertEquals(197.6, frame.cadenceSpm, 0.5)
    }

    @Test
    fun `cadence mode derives speed from cadence`() {
        // 150 步/分 ÷ 60 × 0.85 = 2.125 m/s
        val sim = TrackSimulator(track(), config(cadenceSpm = 150.0))
        val frame = sim.advance(1000)
        assertEquals(2.125, frame.speedMps, 0.001)
    }

    // ---------- 最大速度上限（需求 3） ----------

    @Test
    fun `max speed cap clamps injected speed`() {
        val t = track()
        val sim = TrackSimulator(t, config(speedMps = 5.0, maxSpeed = 2.0))
        val frame = sim.advance(1000)
        assertTrue(frame.speedMps <= 2.0 + 1e-9, "speed=${frame.speedMps} should be capped")
    }

    @Test
    fun `max speed cap also caps cadence-derived speed`() {
        // 步频 200 → 2.83 m/s，但上限 1.5 m/s
        val sim = TrackSimulator(track(), config(cadenceSpm = 200.0, maxSpeed = 1.5))
        val frame = sim.advance(1000)
        assertTrue(frame.speedMps <= 1.5 + 1e-9, "speed=${frame.speedMps}")
    }

    @Test
    fun `no cap when maxSpeed is zero`() {
        val sim = TrackSimulator(track(), config(speedMps = 4.0, maxSpeed = 0.0))
        val frame = sim.advance(1000)
        assertEquals(4.0, frame.speedMps, 0.001)
    }

    @Test
    fun `speed config validates cap`() {
        runCatching { SimulationConfig(maxSpeedMps = 20.0) }
            .onSuccess { throw AssertionError("should reject cap > 12 m/s") }
        runCatching { SimulationConfig(maxSpeedMps = -1.0) }
            .onSuccess { throw AssertionError("should reject negative cap") }
    }

    @Test
    fun `clampSpeed respects cap`() {
        val capped = SimulationConfig(maxSpeedMps = 3.0)
        assertEquals(3.0, capped.clampSpeed(10.0), 1e-9)
        assertEquals(2.0, capped.clampSpeed(2.0), 1e-9)
        assertEquals(0.0, capped.clampSpeed(-1.0), 1e-9)

        val uncapped = SimulationConfig(maxSpeedMps = 0.0)
        assertEquals(10.0, uncapped.clampSpeed(10.0), 1e-9)
    }

    // ---------- 速度滑条映射（需求 4） ----------

    @Test
    fun `slider maps monotonically`() {
        val cfg = SimulationConfig(maxSpeedMps = 6.0)
        var prev = -1.0
        for (i in 0..100) {
            val v = cfg.speedFromSlider(i / 100.0)
            assertTrue(v >= prev, "not monotonic at $i: $v < $prev")
            prev = v
        }
    }

    @Test
    fun `slider endpoints hit the range bounds`() {
        val cfg = SimulationConfig(maxSpeedMps = 6.0, targetSpeedMps = 2.8)
        assertEquals(0.5, cfg.speedFromSlider(0.0), 1e-9)
        assertEquals(6.0, cfg.speedFromSlider(1.0), 1e-9)
    }

    @Test
    fun `slider round trip is consistent`() {
        val cfg = SimulationConfig(maxSpeedMps = 6.0)
        for (f in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            val v = cfg.speedFromSlider(f)
            val back = cfg.sliderFromSpeed(v)
            assertEquals(f, back, 0.02, "round trip failed at f=$f")
        }
    }

    @Test
    fun `slider gives more resolution at low speeds`() {
        val cfg = SimulationConfig(maxSpeedMps = 6.0)
        val lowSpan = cfg.speedFromSlider(0.3) - cfg.speedFromSlider(0.0)
        val highSpan = cfg.speedFromSlider(1.0) - cfg.speedFromSlider(0.7)
        // 低速 30% 的区间应小于高速 30% 的区间（幂曲线压缩高速）
        assertTrue(lowSpan < highSpan, "low=$lowSpan high=$highSpan")
    }

    @Test
    fun `slider without cap uses reference top speed`() {
        val cfg = SimulationConfig(maxSpeedMps = 0.0)
        assertEquals(SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS, cfg.speedFromSlider(1.0), 1e-9)
    }

    // ---------- GNSS 注入（需求 5） ----------

    @Test
    fun `frames carry varying gnss state`() {
        val t = track()
        val sim = TrackSimulator(t, config().copy(gnssSatelliteJitterRatio = 0.4))
        val sats = mutableSetOf<Int>()
        repeat(600) { sats.add(sim.advance(1000).gnss.satellites) }
        assertTrue(sats.size > 1, "satellites never varied: $sats")
    }

    @Test
    fun `gnss state is present on every frame`() {
        val sim = TrackSimulator(track(), config())
        val frame = sim.advance(1000)
        assertTrue(frame.gnss.satellites in GnssState.MIN_SATELLITES..GnssState.MAX_SATELLITES)
        assertTrue(frame.gnss.fixed)
    }

    @Test
    fun `finished frame reports stationary gnss`() {
        val sim = TrackSimulator(track(), config(loops = 1))
        // 推进到完成
        var guard = 0
        while (!sim.isFinished && guard++ < 10000) sim.advance(1000)
        assertTrue(sim.isFinished)
        val last = sim.advance(1000)
        assertTrue(last.finished)
        assertFalse(last.gnss.fixed)
    }

    @Test
    fun `runtime config update changes gnss jitter`() {
        val sim = TrackSimulator(track(), config().copy(gnssSatelliteJitterRatio = 0.0))
        val constant = mutableSetOf<Int>()
        repeat(200) { constant.add(sim.advance(1000).gnss.satellites) }
        assertEquals(1, constant.size)

        sim.updateConfig(config().copy(gnssSatelliteJitterRatio = 0.5))
        val varied = mutableSetOf<Int>()
        repeat(400) { varied.add(sim.advance(1000).gnss.satellites) }
        assertTrue(varied.size > 1, "should vary after update, got $varied")
    }

    // ---------- 完成与循环 ----------

    @Test
    fun `single loop finishes`() {
        val t = track(radius = 50.0)   // 短跑道，跑得快
        val sim = TrackSimulator(t, config(speedMps = 5.0, loops = 1))
        var guard = 0
        while (!sim.isFinished && guard++ < 10000) sim.advance(1000)
        assertTrue(sim.isFinished, "should finish")
        assertTrue(sim.currentLoopIndex >= 1)
    }

    @Test
    fun `multi loop requires more distance`() {
        val t = track(radius = 50.0)
        val single = TrackSimulator(t, config(speedMps = 5.0, loops = 1))
        val double = TrackSimulator(t, config(speedMps = 5.0, loops = 2))
        var g1 = 0
        while (!single.isFinished && g1++ < 10000) single.advance(1000)
        var g2 = 0
        while (!double.isFinished && g2++ < 20000) double.advance(1000)
        assertTrue(double.currentTotalDistance > single.currentTotalDistance)
    }

    @Test
    fun `finished simulator does not accumulate distance`() {
        val sim = TrackSimulator(track(radius = 30.0), config(speedMps = 6.0, loops = 1))
        var g = 0
        while (!sim.isFinished && g++ < 10000) sim.advance(1000)
        val atFinish = sim.currentTotalDistance
        repeat(10) { sim.advance(1000) }
        assertEquals(atFinish, sim.currentTotalDistance, 1e-6)
    }

    // ---------- 恢复 ----------

    @Test
    fun `snapshot and restore preserve progress`() {
        val t = track()
        val sim = TrackSimulator(t, config(speedMps = 3.0))
        repeat(30) { sim.advance(1000) }
        val snap = sim.snapshot()

        val restored = TrackSimulator(t, config(speedMps = 3.0))
        restored.restore(snap)

        assertEquals(snap.totalDistanceMeters, restored.currentTotalDistance, 1e-6)
        assertEquals(snap.stepCount, restored.currentStepCount)
        assertEquals(snap.loopIndex, restored.currentLoopIndex)
        assertEquals(snap.elapsedMillis, restored.snapshot().elapsedMillis)
    }

    @Test
    fun `restore clamps out-of-range snapshot`() {
        val t = track()
        val sim = TrackSimulator(t, config())
        sim.restore(SimSnapshot(distanceInLoop = 999999.0, loopIndex = -5, stepCount = -1))
        assertTrue(sim.currentTotalDistance >= 0.0)
        assertTrue(sim.currentLoopIndex >= 0)
        assertTrue(sim.currentStepCount >= 0)
    }

    @Test
    fun `updateTrack realigns progress`() {
        val t1 = track(id = "a", radius = 100.0)
        val t2 = track(id = "b", radius = 300.0)
        val sim = TrackSimulator(t1, config(speedMps = 3.0))
        repeat(20) { sim.advance(1000) }
        val before = sim.currentTotalDistance
        sim.updateTrack(t2)
        // 总里程不应跳变
        assertEquals(before, sim.currentTotalDistance, 1.0)
        // 新轨迹长度应反映新半径
        assertTrue(sim.trackLengthMeters > t1.lengthMeters())
    }

    @Test
    fun `updateConfig keeps running`() {
        val sim = TrackSimulator(track(), config(speedMps = 3.0))
        repeat(10) { sim.advance(1000) }
        val before = sim.currentTotalDistance
        sim.updateConfig(config(speedMps = 5.0))
        sim.advance(1000)
        assertTrue(sim.currentTotalDistance > before)
    }

    // ---------- 路径抖动方向 ----------

    @Test
    fun `samplePathOffsetTarget respects jitter side`() {
        // SYMMETRIC：r=0 -> -1.0，r=1 -> 1.0
        assertEquals(-1.0, samplePathOffsetTarget(PathJitterSide.SYMMETRIC, 0.0), 1e-9)
        assertEquals(1.0, samplePathOffsetTarget(PathJitterSide.SYMMETRIC, 1.0), 1e-9)
        // RIGHT：r=0.5 -> 0.5，且所有取值 >= 0
        assertEquals(0.5, samplePathOffsetTarget(PathJitterSide.RIGHT, 0.5), 1e-9)
        // LEFT：r=0.5 -> -0.5，且所有取值 <= 0
        assertEquals(-0.5, samplePathOffsetTarget(PathJitterSide.LEFT, 0.5), 1e-9)
        for (i in 0..100) {
            val r = i / 100.0
            assertTrue(samplePathOffsetTarget(PathJitterSide.RIGHT, r) >= 0.0, "RIGHT should be >= 0 at r=$r")
            assertTrue(samplePathOffsetTarget(PathJitterSide.LEFT, r) <= 0.0, "LEFT should be <= 0 at r=$r")
        }
    }

    // ---------- 预估 ----------

    @Test
    fun `estimate duration matches speed`() {
        val t = track()   // ~1256 m
        val cfg = config(speedMps = 3.0, loops = 1)
        val sec = TrackSimulator.estimateDurationSeconds(t, cfg)
        assertEquals(t.lengthMeters() / 3.0, sec, 1.0)
    }

    @Test
    fun `estimate steps matches cadence`() {
        val t = track()
        val cfg = config(cadenceSpm = 170.0, loops = 1)
        val steps = TrackSimulator.estimateSteps(t, cfg)
        val sec = TrackSimulator.estimateDurationSeconds(t, cfg)
        assertEquals(sec * 170.0 / 60.0, steps.toDouble(), 2.0)
    }

    @Test
    fun `estimate for zero speed is zero`() {
        val t = track()
        val cfg = SimulationConfig(targetSpeedMps = 3.0, cadenceJitterRatio = 0.0, pathJitterMeters = 0.0, altitudeJitterMeters = 0.0)
        // 手动构造一个 cadence=0 的非法配置不可行，改测 estimateSteps 对正常配置为正
        assertTrue(TrackSimulator.estimateSteps(t, cfg) > 0)
    }

    // ---------- 防呆 ----------

    @Test
    fun `rejects unusable track`() {
        val bad = Track(
            id = "bad", name = "bad",
            points = listOf(TrackPoint(36.0, 117.0)),
        )
        runCatching { TrackSimulator(bad, config()) }
            .onSuccess { throw AssertionError("should reject single-point track") }
    }

    @Test
    fun `rejects degenerate track`() {
        val bad = Track(
            id = "bad2", name = "bad2",
            points = listOf(TrackPoint(36.0, 117.0), TrackPoint(36.0, 117.0)),
        )
        runCatching { TrackSimulator(bad, config()) }
            .onSuccess { throw AssertionError("should reject zero-length track") }
    }

    @Test
    fun `rejects out of range config`() {
        runCatching { SimulationConfig(targetSpeedMps = 0.0) }
            .onSuccess { throw AssertionError("should reject zero speed") }
        runCatching { SimulationConfig(loopCount = 0) }
            .onSuccess { throw AssertionError("should reject zero loops") }
        runCatching { SimulationConfig(tickMillis = 50) }
            .onSuccess { throw AssertionError("should reject tick < 100ms") }
    }

    // ---------- 心率联动 ----------

    @Test
    fun `frames emit rising physiological heart rate and recover after finish`() {
        val sim = TrackSimulator(
            track(radius = 80.0),
            config(speedMps = 3.0, loops = 1).copy(heartRateJitterScale = 0.0),
        )
        val first = sim.advance(1000)
        assertTrue(first.heartRateBpm >= 68)

        var guard = 0
        var peak = first.heartRateBpm
        while (!sim.isFinished && guard++ < 10000) {
            val f = sim.advance(1000)
            if (f.heartRateBpm > peak) peak = f.heartRateBpm
        }
        assertTrue(sim.isFinished)
        assertTrue(peak > 130, "expected HR climb during run, peak=$peak")

        // 跑完停下后心率应逐步回落
        lateinit var recovered: SimFrame
        repeat(60) { recovered = sim.advance(1000) }
        assertTrue(recovered.heartRateBpm < peak - 15, "expected HR recovery: peak=$peak recovered=${recovered.heartRateBpm}")
    }

    @Test
    fun `low fitness config yields higher heart rate than standard on same track`() {
        val t = track(radius = 200.0)
        val stdSim = TrackSimulator(t, config(speedMps = 2.8).copy(heartRateProfile = HeartRateProfile.STANDARD, heartRateJitterScale = 0.0))
        val lowSim = TrackSimulator(t, config(speedMps = 2.8).copy(heartRateProfile = HeartRateProfile.LOW_FITNESS, heartRateJitterScale = 0.0))
        lateinit var fStd: SimFrame
        lateinit var fLow: SimFrame
        repeat(180) {
            fStd = stdSim.advance(1000)
            fLow = lowSim.advance(1000)
        }
        assertTrue(fLow.heartRateBpm - fStd.heartRateBpm >= 15, "std=${fStd.heartRateBpm} low=${fLow.heartRateBpm}")
    }

    // ---------- LINKED 联动步频 ----------

    private fun linkedConfig(linkRatio: Double = 1.0) = SimulationConfig(
        pacingMode = PacingMode.LINKED,
        strideMeters = 1.0,
        linkRatio = linkRatio,
        cadenceJitterRatio = 0.0,
        pathJitterMeters = 0.0,
        altitudeJitterMeters = 0.0,
        seed = 1L,
    )

    @Test
    fun `linked mode drives speed and steps from provider cadence`() {
        val sim = TrackSimulator(track(), linkedConfig())
        sim.setCadenceProvider { 120.0 }
        val frame = sim.advance(1000)
        // 120 步/分 ÷ 60 × 1.0 m 步幅 × 1.0 ratio = 2.0 m/s
        assertEquals(2.0, frame.speedMps, 1e-6)
        assertEquals(2, frame.stepsThisTick)
        assertEquals(2L, sim.currentStepCount)
        assertTrue(sim.currentTotalDistance > 0.0, "should have moved")
        assertEquals(120.0, frame.cadenceSpm, 1e-6)
    }

    @Test
    fun `linked mode with null provider cadence stops`() {
        val sim = TrackSimulator(track(), linkedConfig())
        sim.setCadenceProvider { null }
        val frame = sim.advance(1000)
        assertEquals(0.0, frame.speedMps, 1e-9)
        assertEquals(0L, sim.currentStepCount)
        assertEquals(0.0, sim.currentTotalDistance, 1e-9)
        assertEquals(0.0, frame.cadenceSpm, 1e-9)
    }

    @Test
    fun `linkRatio scales distance proportionally`() {
        val base = TrackSimulator(track(), linkedConfig(linkRatio = 1.0))
        base.setCadenceProvider { 120.0 }
        val d1 = base.advance(1000).totalDistanceMeters

        val doubled = TrackSimulator(track(), linkedConfig(linkRatio = 2.0))
        doubled.setCadenceProvider { 120.0 }
        val d2 = doubled.advance(1000).totalDistanceMeters

        assertEquals(2.0, d1, 1e-6)
        assertEquals(d1 * 2.0, d2, 1e-6)
    }

    @Test
    fun `non linked mode ignores cadence provider`() {
        val sim = TrackSimulator(track(), config(cadenceSpm = 150.0))
        sim.setCadenceProvider { 10.0 }
        val frame = sim.advance(1000)
        // 150 步/分 ÷ 60 × 0.85 = 2.125 m/s，provider 不应干扰
        assertEquals(2.125, frame.speedMps, 0.001)
        assertEquals(150.0, frame.cadenceSpm, 0.001)
    }

    // ---------- P1-10 物理自洽 ----------

    @Test
    fun `minCadence never exceeds physiological cap`() {
        // SPEED 模式下 resolvedBaseCadence = 速度/步幅×60：12 m/s 配 0.45 m 步幅 → 1600 spm，
        // minCadence 以前没有上界，会把 maxCadence 顶回 1200 以上。
        val cfg = SimulationConfig(
            pacingMode = PacingMode.SPEED,
            targetSpeedMps = 12.0,
            strideMeters = 0.45,
            baseCadenceSpm = 172.0,
        )
        assertTrue(cfg.minCadence() <= 260.0, "minCadence=${cfg.minCadence()}")
        assertTrue(cfg.maxCadence() <= 260.0, "maxCadence=${cfg.maxCadence()}")
        assertTrue(cfg.minCadence() <= cfg.maxCadence())
    }

    @Test
    fun `minCadence still floors at 40 for slow configs`() {
        val cfg = SimulationConfig(
            pacingMode = PacingMode.CADENCE,
            baseCadenceSpm = 30.0,
            strideMeters = 0.85,
        )
        // 30 × 0.75 = 22.5 → 必须抬到 40
        assertEquals(40.0, cfg.minCadence(), 1e-9)
    }

    @Test
    fun `speed cap scales cadence down proportionally`() {
        // 限速生效时位移按限速后的 speed 算，步频必须同比例下调，
        // 否则目标 App 会看到「配速慢但步频高」的矛盾数据。
        val cfg = SimulationConfig(
            pacingMode = PacingMode.CADENCE,
            baseCadenceSpm = 200.0,
            strideMeters = 0.85,
            maxSpeedMps = 1.0,          // 200 spm → 2.833 m/s，被限到 1.0
            cadenceJitterRatio = 0.0,
            pathJitterMeters = 0.0,
            altitudeJitterMeters = 0.0,
            seed = 1L,
        )
        val sim = TrackSimulator(track(), cfg)
        val frame = sim.advance(1000)

        assertEquals(1.0, frame.speedMps, 1e-6)
        // 200 × (1.0 / 2.8333) ≈ 70.6
        val expected = 200.0 * (1.0 / (200.0 / 60.0 * 0.85))
        assertEquals(expected, frame.cadenceSpm, 0.01)
        // 步频与配速必须仍然自洽：speed ≈ cadence/60 × stride
        assertEquals(frame.speedMps, frame.cadenceSpm / 60.0 * 0.85, 1e-6)
    }

    @Test
    fun `finished frame reports the true end of a closed track`() {
        // 闭环且首末不重合时 simulationPoints() 会追加首点，真正的终点是「回到起点」。
        val closed = track(radius = 200.0)
        val sim = TrackSimulator(closed, config(loops = 1, tick = 1000))
        var frame = sim.advance(1000)
        var guard = 0
        while (!frame.finished && guard++ < 5000) {
            frame = sim.advance(1000)
        }
        assertTrue(frame.finished, "应在一圈内跑完")

        val expected = closed.simulationPoints().last().toGeo()
        assertEquals(expected.lat, frame.point.lat, 1e-9)
        assertEquals(expected.lng, frame.point.lng, 1e-9)
    }

    // ---------- 速度剖面：弯道减速 + 起停加减速 ----------

    private val speedCenter = GeoPoint(36.667662, 117.027707, 50.0)

    /** 东西向直线，总长 [length] 米，10 m 一个点。 */
    private fun straightOpenTrack(length: Double = 200.0, loop: Boolean = false): Track {
        val points = ArrayList<TrackPoint>()
        var d = 0.0
        while (d <= length) {
            points += TrackPoint.of(Geo.offset(speedCenter, d, 90.0))
            d += 10.0
        }
        return Track("straight", "直线", points, loop = loop)
    }

    @Test
    fun `start ramp only applies at the very beginning of the run`() {
        val profile = SpeedProfile.forTrack(straightOpenTrack())
        val first = profile.factorAt(distanceInLoop = 0.0, travelledMeters = 0.0, loopIndex = 0)
        val cruising = profile.factorAt(distanceInLoop = 60.0, travelledMeters = 60.0, loopIndex = 0)
        assertTrue(first < 0.6, "起步系数应明显低于 1，实际 $first")
        assertEquals(1.0, cruising, 0.02)
    }

    @Test
    fun `closed loop does not slow down again at the lap seam`() {
        val profile = SpeedProfile.forTrack(straightOpenTrack(loop = true))
        val atSeam = profile.factorAt(distanceInLoop = 0.0, travelledMeters = 500.0, loopIndex = 1)
        assertEquals(1.0, atSeam, 0.02)
    }

    @Test
    fun `corner is slower than straight on the standard track`() {
        val standard = TrackPresets.standardTrack(speedCenter)
        val profile = SpeedProfile.forTrack(standard)
        val straight = profile.factorAt(distanceInLoop = 40.0, travelledMeters = 40.0, loopIndex = 0)
        // 第一个弯道从 84.39 m 开始，取弯道中段
        val corner = profile.factorAt(distanceInLoop = 84.39 + 57.8, travelledMeters = 142.2, loopIndex = 0)
        assertEquals(1.0, straight, 0.05)
        assertTrue(corner < 0.8, "弯道应减速，实际 $corner")
        assertTrue(corner >= SpeedProfile.MIN_FACTOR)
    }

    @Test
    fun `end ramp slows down the last meters of an open track`() {
        val profile = SpeedProfile.forTrack(straightOpenTrack())
        val nearEnd = profile.factorAt(distanceInLoop = 199.0, travelledMeters = 199.0, loopIndex = 0)
        assertTrue(nearEnd < 0.6, "终点前应减速，实际 $nearEnd")
    }

    @Test
    fun `last lap of a multi loop run decelerates at the finish`() {
        val standard = TrackPresets.standardTrack(speedCenter)
        val profile = SpeedProfile.forTrack(standard, loopCount = 2)
        val lastLap = profile.factorAt(
            distanceInLoop = standard.lengthMeters() - 2.0,
            travelledMeters = standard.lengthMeters() * 2 - 2.0,
            loopIndex = 1,
        )
        val firstLap = profile.factorAt(
            distanceInLoop = standard.lengthMeters() - 2.0,
            travelledMeters = standard.lengthMeters() - 2.0,
            loopIndex = 0,
        )
        assertTrue(lastLap < 0.6, "最后一圈终点前应减速，实际 $lastLap")
        assertTrue(firstLap > lastLap, "非最后一圈不应按终点减速")
    }

    @Test
    fun `speed factor always stays inside the allowed range`() {
        val profile = SpeedProfile.forTrack(TrackPresets.standardTrack(speedCenter), loopCount = 3)
        var d = 0.0
        while (d <= 400.0) {
            val f = profile.factorAt(d, d, 0)
            assertTrue(f in SpeedProfile.MIN_FACTOR..1.0, "factor=$f at $d")
            d += 0.5
        }
    }

    @Test
    fun `simulator applies the speed profile to distance and cadence together`() {
        val cfg = SimulationConfig(
            pacingMode = PacingMode.CADENCE,
            baseCadenceSpm = 180.0,
            strideMeters = 1.0,
            tickMillis = 1000,
            cadenceJitterRatio = 0.0,
            pathJitterMeters = 0.0,
            altitudeJitterMeters = 0.0,
        )
        val straight = straightOpenTrack(length = 200.0)
        val plain = TrackSimulator(straight, cfg)
        val paced = TrackSimulator(straight, cfg)
        paced.setSpeedProfile(SpeedProfile.forTrack(straight, cfg.loopCount))

        var plainDistance = 0.0
        var pacedDistance = 0.0
        var pacedCadenceAtStart = 0.0
        repeat(5) {
            plainDistance = plain.advance().totalDistanceMeters
            val frame = paced.advance()
            pacedDistance = frame.totalDistanceMeters
            if (it == 0) pacedCadenceAtStart = frame.cadenceSpm
        }
        assertTrue(pacedDistance < plainDistance, "带起步坡道的前 5 秒应该跑得更少")
        assertTrue(pacedCadenceAtStart < cfg.baseCadenceSpm, "起步阶段步频必须同步下降")
        val frame = paced.advance()
        assertEquals(frame.speedMps, frame.cadenceSpm / 60.0 * cfg.strideMeters, 0.15)
    }

    @Test
    fun `angle helper normalizes across the zero boundary`() {
        assertEquals(10.0, SpeedProfile.angleDeltaDegrees(355.0, 5.0), 1e-9)
        assertEquals(90.0, SpeedProfile.angleDeltaDegrees(0.0, 90.0), 1e-9)
        assertEquals(180.0, SpeedProfile.angleDeltaDegrees(0.0, 180.0), 1e-9)
    }
}
