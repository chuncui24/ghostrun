package com.ghostrun.core.sim

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.elevation.ElevationProfile
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * 轨迹模拟器：给定一条路线和一份配置，每调用一次 [advance] 前进一个 tick。
 *
 * 设计上刻意把「步频」当第一性变量：先定步频，速度由 `v = cadence/60 × stride`
 * 推导。这样注入出去的位置速度和注入给计步器的步数天然自洽，
 * 不会出现旧工具那种「速度 15m/s、步频 0」的硬伤。
 *
 * 纯 Kotlin/JVM，不依赖 Android，可以直接跑单测。
 */
class TrackSimulator(
    track: Track,
    config: SimulationConfig,
    seed: Long = config.seed,
) {
    private val random = Random(seed)

    var track: Track = track
        private set

    var config: SimulationConfig = config
        private set

    private var cumulative: DoubleArray = DoubleArray(0)
    private var totalLength: Double = 0.0

    private var distanceInLoop: Double = 0.0
    private var loopIndex: Int = 0
    private var totalDistance: Double = 0.0
    private var elapsedMillis: Long = 0L
    private var stepAccumulator: Double = 0.0
    private var stepCount: Long = 0L
    private var finished: Boolean = false

    /** [PacingMode.LINKED] 下的外部实时步频源；null 表示没有联动数据。 */
    private var cadenceProvider: (() -> Double?)? = null

    private var cadence: Double = 0.0
    private var cadenceTarget: Double = 0.0
    /** 最近一帧实际生效步频（乘过 speedProfile 缩放），供 snapshot() 同步给跨进程通道。 */
    private var lastEffectiveCadence: Double = 0.0
    private var altitude: Double = 0.0
    private var altitudeTarget: Double = 0.0
    private var pathOffset: Double = 0.0
    private var pathOffsetTarget: Double = 0.0

    /** 真实地形海拔剖面；null = 回退 [SimulationConfig.baseAltitudeMeters] 平海拔。 */
    private var elevationProfile: ElevationProfile? = null

    /**
     * 弯道减速 / 起停加减速剖面；null = 匀速（保持旧行为）。
     *
     * 默认关闭是为了不改变既有调用方与单测的语义；App 的模拟服务会主动开启
     * （见 `MockLocationService`），桌面编辑器侧不涉及速度推导，无需设置。
     */
    private var speedProfile: SpeedProfile? = null

    /** 上一帧航向 / 已运行秒数：给「合成卫星几何反算 DOP」当输入（1 Hz 下用上一帧足够）。 */
    private var gnssBearingDeg: Double = 0.0
    private var gnssElapsedSeconds: Double = 0.0

    /** GNSS 噪声源，与模拟器同生命周期。 */
    private val gnssNoise = GnssNoise(
        seed = seed,
        satelliteJitterRatio = config.gnssSatelliteJitterRatio,
        dopProvider = { count ->
            DopGeometry.compute(
                GnssSynthesis.satellites(
                    count = count,
                    signalQuality = 3,
                    bearingDeg = gnssBearingDeg,
                    elapsedSeconds = gnssElapsedSeconds,
                    seed = 20_261_121L,
                ),
            )
        },
    )
    private var lastGnss: GnssState = GnssState.DEFAULT

    /** 生理心率模型，与模拟器同生命周期。 */
    private val heartRateModel = HeartRateModel(
        seed = seed xor 0x4852_4D4FL,
        params = config.heartRateProfile.toParams(jitterScale = config.heartRateJitterScale),
    )
    private var lastHeartRateBpm: Int = heartRateModel.currentBpm

    init {
        require(track.isUsable()) { "track must have at least two distinct points" }
        rebuildGeometry()
        cadence = config.resolvedBaseCadence()
        cadenceTarget = cadence
        lastEffectiveCadence = cadence
        altitude = baseAltitudeAt(0.0)
        altitudeTarget = altitude
    }

    val isFinished: Boolean get() = finished

    val trackLengthMeters: Double get() = totalLength

    val progressInLoop: Double
        get() = if (totalLength <= 0.0) 0.0 else (distanceInLoop / totalLength).coerceIn(0.0, 1.0)

    val currentLoopIndex: Int get() = loopIndex

    val currentTotalDistance: Double get() = totalDistance

    val currentStepCount: Long get() = stepCount

    val currentCadence: Double get() = cadence

    /** 最近一帧的 GNSS 观测状态。 */
    val lastGnssState: GnssState get() = lastGnss

    /** 最近一帧的拟合心率（bpm）。 */
    val currentHeartRateBpm: Int get() = lastHeartRateBpm

    /** 设置/清除外部步频源（[PacingMode.LINKED] 联动），传 null 解除联动。 */
    fun setCadenceProvider(provider: (() -> Double?)?) {
        cadenceProvider = provider
    }

    /**
     * 设置/清除真实地形海拔剖面；传 null 恢复 [SimulationConfig.baseAltitudeMeters] 平海拔。
     *
     * 剖面必须与当前路线同源：按 `track.simulationPoints()` 等距采样（见
     * `core.elevation.ElevationSampler`），第 i 个样本对应 `fraction = i / (n - 1)`，
     * 与 [progressInLoop] 同一把尺子。换路线时 [updateTrack] 会自动清空。
     *
     * 基准海拔换了，altitude / altitudeTarget 里那套平滑状态属于旧基准，
     * 这里直接对齐到新基准，否则会从平海拔慢慢「爬」过去，像一段不存在的陡坡。
     */
    fun setElevationProfile(profile: ElevationProfile?) {
        elevationProfile = profile
        val base = baseAltitudeAt(progressInLoop)
        altitude = base
        altitudeTarget = base
    }

    /** 设置/清除速度剖面（弯道减速 + 起停加减速），传 null 恢复匀速。 */
    fun setSpeedProfile(profile: SpeedProfile?) {
        speedProfile = profile
    }

    /** 进度 [fraction] 处的基准海拔：有剖面走剖面，否则回退平海拔。 */
    private fun baseAltitudeAt(fraction: Double): Double =
        elevationProfile?.altitudeAt(fraction) ?: config.baseAltitudeMeters

    fun updateConfig(newConfig: SimulationConfig) {
        if (newConfig.pathJitterSide != config.pathJitterSide) {
            // 抖动方向变了，旧的横向偏移不再有意义，归零重新起步
            pathOffset = 0.0
            pathOffsetTarget = 0.0
        }
        if (speedProfile != null && (newConfig.loopCount != config.loopCount ||
                newConfig.speedProfileCompensate != config.speedProfileCompensate)
        ) {
            speedProfile = if (newConfig.speedProfileEnabled) {
                SpeedProfile.forTrack(track, newConfig.loopCount, newConfig.speedProfileCompensate)
            } else {
                null
            }
        }
        config = newConfig
        gnssNoise.retargetJitter(newConfig.gnssSatelliteJitterRatio)
        heartRateModel.updateParams(
            newConfig.heartRateProfile.toParams(jitterScale = newConfig.heartRateJitterScale),
        )
        val base = newConfig.resolvedBaseCadence()
        cadence = base
        cadenceTarget = base
        lastEffectiveCadence = base
    }

    /** 换路线：按已跑总里程重新定位，不打断计时。 */
    fun updateTrack(newTrack: Track) {
        require(newTrack.isUsable()) { "track must have at least two distinct points" }
        track = newTrack
        // 路线换了，旧剖面不再对齐，必须清空并回退平海拔
        elevationProfile = null
        rebuildGeometry()
        // 速度剖面是按点序列算的：路线换了必须重算，否则弯道位置全部错位。
        if (speedProfile != null) {
            speedProfile = SpeedProfile.forTrack(newTrack, config.loopCount, config.speedProfileCompensate)
        }
        distanceInLoop = if (totalLength <= 0.0) 0.0 else totalDistance % totalLength
    }

    /**
     * 推进一步。
     *
     * @param dtMillis 距上一次推进的真实时间差；传真实值可以抵抗 Handler 抖动。
     */
    fun advance(dtMillis: Long = config.tickMillis): SimFrame {
        val dtMs = dtMillis.coerceAtLeast(0L)
        val dt = dtMs / 1000.0
        elapsedMillis += dtMs

        if (finished || totalLength <= 0.0) {
            // 终点必须取 simulationPoints()：闭环且首末不重合时它会在尾部追加首点，
            // 路线真正的终点是「回到起点」那个点。用 points.last() 会停在闭环的
            // 倒数第二个点上，与 locate(totalLength) 的结果对不上。
            val end = track.simulationPoints().last().toGeo()
            lastGnss = GnssState.STATIONARY
            val hr = heartRateModel.advance(
                dtSeconds = dt,
                speedMps = 0.0,
                cadenceSpm = 0.0,
                running = false,
            )
            lastHeartRateBpm = hr.bpm
            return SimFrame(
                point = end,
                bearingDeg = 0.0,
                speedMps = 0.0,
                cadenceSpm = 0.0,
                totalDistanceMeters = totalDistance,
                stepCount = stepCount,
                stepsThisTick = 0,
                loopIndex = loopIndex,
                elapsedMillis = elapsedMillis,
                finished = true,
                gnss = lastGnss,
                heartRateBpm = hr.bpm,
            )
        }

        gnssElapsedSeconds = elapsedMillis / 1000.0
        lastGnss = gnssNoise.advance(dt)

        val linked = config.pacingMode == PacingMode.LINKED && cadenceProvider != null
        if (linked) {
            cadence = (cadenceProvider!!.invoke() ?: 0.0).coerceIn(0.0, 260.0)
        } else {
            updateCadence(dt)
        }
        val active = if (linked) cadence >= 20.0 else true

        val rawSpeed = if (active) {
            config.speedForCadence(cadence) * (if (linked) config.linkRatio else 1.0)
        } else {
            0.0
        }
        val speed = config.clampSpeed(rawSpeed)

        // 弯道减速 + 起停加减速：只改系数，速度与步频必须同步缩放，
        // 否则位移按降速后的值算、步数仍按原步频算，配速与步频会互相矛盾。
        val speedFactor = speedProfile?.factorAt(
            distanceInLoop = distanceInLoop,
            travelledMeters = totalDistance,
            loopIndex = loopIndex,
        ) ?: 1.0
        val pacedSpeed = speed * speedFactor

        // 限速或剖面生效时步频必须同比例下调/微调：否则位移按降速后的 speed 算、步数仍按原
        // cadence 算，步频与配速就脱节了（目标 App 会看到「配速慢但步频高」的矛盾数据）。
        val effectiveCadence = if (rawSpeed > 0.0) {
            (cadence * (pacedSpeed / rawSpeed)).coerceIn(0.0, 260.0)
        } else {
            cadence
        }
        lastEffectiveCadence = if (finished || !active) 0.0 else effectiveCadence

        val stepsF = if (active) effectiveCadence / 60.0 * dt else 0.0
        stepAccumulator += stepsF
        val wholeSteps = floor(stepAccumulator)
        stepAccumulator -= wholeSteps
        stepCount += wholeSteps.toLong()

        val wanted = pacedSpeed * dt
        var remaining = wanted
        while (remaining > 0.0 && !finished) {
            val toLoopEnd = totalLength - distanceInLoop
            if (remaining < toLoopEnd) {
                distanceInLoop += remaining
                remaining = 0.0
            } else {
                remaining -= toLoopEnd
                distanceInLoop = 0.0
                loopIndex += 1
                if (loopIndex >= config.loopCount) {
                    finished = true
                    distanceInLoop = totalLength
                }
            }
        }
        totalDistance += (wanted - remaining)

        val at = locate(if (finished) totalLength else distanceInLoop)
        gnssBearingDeg = at.bearing
        val point = applyNaturalVariation(at.point, at.bearing, progressInLoop)
        val hr = heartRateModel.advance(
            dtSeconds = dt,
            speedMps = pacedSpeed,
            cadenceSpm = effectiveCadence,
            running = active && !finished,
        )
        lastHeartRateBpm = hr.bpm

        return SimFrame(
            point = point,
            bearingDeg = at.bearing,
            speedMps = if (finished || !active) 0.0 else pacedSpeed,
            cadenceSpm = if (finished || !active) 0.0 else effectiveCadence,
            totalDistanceMeters = totalDistance,
            stepCount = stepCount,
            stepsThisTick = wholeSteps.toInt(),
            loopIndex = loopIndex,
            elapsedMillis = elapsedMillis,
            finished = finished,
            gnss = lastGnss,
            heartRateBpm = hr.bpm,
        )
    }

    fun snapshot(): SimSnapshot {
        val hrSnap = heartRateModel.snapshot()
        return SimSnapshot(
            distanceInLoop = distanceInLoop,
            loopIndex = loopIndex,
            totalDistanceMeters = totalDistance,
            elapsedMillis = elapsedMillis,
            stepCount = stepCount,
            cadenceSpm = if (finished) 0.0 else lastEffectiveCadence,
            finished = finished,
            heartRateCoreBpm = hrSnap.coreHrBpm,
            heartRateDriftBpm = hrSnap.driftBpm,
            heartRateActiveSeconds = hrSnap.activeSeconds,
        )
    }

    fun restore(snapshot: SimSnapshot) {
        distanceInLoop = snapshot.distanceInLoop.coerceIn(0.0, totalLength)
        loopIndex = snapshot.loopIndex.coerceAtLeast(0)
        totalDistance = snapshot.totalDistanceMeters.coerceAtLeast(0.0)
        elapsedMillis = snapshot.elapsedMillis.coerceAtLeast(0L)
        stepCount = snapshot.stepCount.coerceAtLeast(0L)
        finished = snapshot.finished
        if (snapshot.cadenceSpm > 0.0) {
            cadence = snapshot.cadenceSpm.coerceIn(config.minCadence(), config.maxCadence())
            cadenceTarget = cadence
            lastEffectiveCadence = cadence
        }
        if (snapshot.heartRateCoreBpm > 0.0) {
            heartRateModel.restore(
                HeartRateSnapshot(
                    coreHrBpm = snapshot.heartRateCoreBpm,
                    driftBpm = snapshot.heartRateDriftBpm,
                    activeSeconds = snapshot.heartRateActiveSeconds,
                ),
            )
            lastHeartRateBpm = heartRateModel.currentBpm
        }
    }

    private fun rebuildGeometry() {
        // 用 simulationPoints()：闭环轨迹会把首点追加到末尾，
        // 这样走完最后一段是回到起点，而不是瞬移
        val pts = track.simulationPoints()
        cumulative = DoubleArray(pts.size)
        cumulative[0] = 0.0
        for (i in 1 until pts.size) {
            cumulative[i] = cumulative[i - 1] + Geo.distanceMeters(pts[i - 1].toGeo(), pts[i].toGeo())
        }
        totalLength = cumulative.lastOrNull() ?: 0.0
    }

    private fun updateCadence(dt: Double) {
        val base = config.resolvedBaseCadence()
        val jitter = config.cadenceJitterRatio
        if (jitter <= 0.0) {
            cadence = base
            cadenceTarget = base
            return
        }
        if (config.cadenceRetargetSeconds > 0.0) {
            val p = (dt / config.cadenceRetargetSeconds).coerceIn(0.0, 1.0)
            if (random.nextDouble() < p) {
                cadenceTarget = base * (1.0 + (random.nextDouble() * 2.0 - 1.0) * jitter)
            }
        }
        cadence += (cadenceTarget - cadence) * config.cadenceSmoothing
        cadence = cadence.coerceIn(config.minCadence(), config.maxCadence())
    }

    private fun applyNaturalVariation(p: GeoPoint, bearing: Double, fraction: Double): GeoPoint {
        var out = p
        if (config.pathJitterMeters > 0.0) {
            if (random.nextDouble() < 0.3) {
                pathOffsetTarget = samplePathOffsetTarget(config.pathJitterSide, random.nextDouble()) * config.pathJitterMeters
            }
            pathOffset += (pathOffsetTarget - pathOffset) * 0.2
            if (pathOffset != 0.0) {
                out = Geo.offset(out, pathOffset, bearing + 90.0)
            }
        }
        val baseAltitude = baseAltitudeAt(fraction)
        if (config.altitudeJitterMeters > 0.0) {
            if (random.nextDouble() < 0.3) {
                altitudeTarget = baseAltitude +
                    (random.nextDouble() * 2.0 - 1.0) * config.altitudeJitterMeters
            }
            altitude += (altitudeTarget - altitude) * 0.2
            out = out.copy(alt = altitude)
        } else {
            out = out.copy(alt = baseAltitude)
        }
        return out
    }

    private class Located(val point: GeoPoint, val bearing: Double)

    private fun locate(distance: Double): Located {
        // 必须和 rebuildGeometry() 用同一份点序列，否则索引对不上
        val pts = track.simulationPoints()
        if (pts.size < 2) {
            return Located(pts.firstOrNull()?.toGeo() ?: GeoPoint(0.0, 0.0), 0.0)
        }
        val d = distance.coerceIn(0.0, totalLength)
        var lo = 0
        var hi = cumulative.size - 1
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (cumulative[mid] <= d) lo = mid else hi = mid
        }
        if (lo >= pts.size - 1) lo = pts.size - 2
        val segStart = cumulative[lo]
        val segLen = cumulative[lo + 1] - segStart
        val ratio = if (segLen <= 0.0) 1.0 else ((d - segStart) / segLen).coerceIn(0.0, 1.0)
        val a = pts[lo].toGeo()
        val b = pts[lo + 1].toGeo()
        return Located(Geo.interpolate(a, b, ratio), Geo.bearingDegrees(a, b))
    }

    companion object {
        /** 跑完整条路线（含圈数）的预计耗时，秒。 */
        fun estimateDurationSeconds(track: Track, config: SimulationConfig): Double {
            val base = config.resolvedBaseCadence()
            val speed = config.speedForCadence(base)
            if (speed <= 0.0) return 0.0
            return track.lengthMeters() * config.loopCount / speed
        }

        /** 跑完整条路线的预计步数。 */
        fun estimateSteps(track: Track, config: SimulationConfig): Long {
            val base = config.resolvedBaseCadence()
            val stepsPerSecond = base / 60.0
            return (estimateDurationSeconds(track, config) * stepsPerSecond).roundToLong()
        }
    }
}

/**
 * 把 0..1 的均匀随机数 [r] 按抖动方向 [side] 映射为归一化横向偏移目标：
 *
 * - [PathJitterSide.SYMMETRIC]：-1..1，左右对称；
 * - [PathJitterSide.RIGHT]：0..1，只向右；
 * - [PathJitterSide.LEFT]：-1..0，只向左。
 */
internal fun samplePathOffsetTarget(side: PathJitterSide, r: Double): Double {
    val x = r.coerceIn(0.0, 1.0)
    return when (side) {
        PathJitterSide.SYMMETRIC -> x * 2.0 - 1.0
        PathJitterSide.RIGHT -> x
        PathJitterSide.LEFT -> -x
    }
}
