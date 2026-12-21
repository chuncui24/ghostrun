package com.ghostrun.core.route

import com.ghostrun.core.env.EnvAnchor
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.io.TrackJsonCodec

/**
 * 路径录制阶段。
 */
enum class RecordingPhase {
    IDLE,
    RECORDING,
    PAUSED,
    /** 已停止采集但轨迹还在内存里等用户保存（通知栏停止，P1-15）。 */
    STOPPED,
}

/**
 * 单次定位采样输入（WGS-84）。
 */
data class RecordedLocationSample(
    val lat: Double,
    val lng: Double,
    val alt: Double = 0.0,
    val accuracyMeters: Double? = null,
    val speedMps: Double? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val isMock: Boolean = false,
)

/**
 * 路径录制过滤与采样配置。
 */
data class TrackRecorderConfig(
    /** 允许采纳的最大定位精度半径（米），超出则视为漂移噪点丢弃。 */
    val maxAccuracyMeters: Double = 25.0,
    /** 相邻录制点最小间距（米），避免静止原地堆叠大量重复点。 */
    val minPointDistanceMeters: Double = 4.0,
    /** 触发跳变拦截的最小单步位移（米）。 */
    val minJumpGuardDistanceMeters: Double = 60.0,
    /** 瞬时推算速度上限（m/s），超出视为 GPS 跳变异常。 */
    val maxJumpSpeedMps: Double = 25.0,
    /** 起终点距离小于该阈值时，保存弹窗默认建议勾选闭环（米）。 */
    val autoLoopThresholdMeters: Double = 25.0,
) {
    init {
        require(maxAccuracyMeters > 0.0) { "maxAccuracyMeters must be positive" }
        require(minPointDistanceMeters >= 0.0) { "minPointDistanceMeters must not be negative" }
        require(minJumpGuardDistanceMeters > 0.0) { "minJumpGuardDistanceMeters must be positive" }
        require(maxJumpSpeedMps > 0.0) { "maxJumpSpeedMps must be positive" }
        require(autoLoopThresholdMeters >= 0.0) { "autoLoopThresholdMeters must not be negative" }
    }
}

enum class SampleDecision {
    ACCEPTED,
    IGNORED_NOT_RECORDING,
    REJECTED_MOCK,
    REJECTED_INVALID_COORDINATE,
    REJECTED_LOW_ACCURACY,
    REJECTED_JUMP,
    IGNORED_TOO_CLOSE,
}

/**
 * 对外可观察的录制快照。
 */
data class TrackRecorderState(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val points: List<TrackPoint> = emptyList(),
    val totalDistanceMeters: Double = 0.0,
    val activeElapsedMillis: Long = 0L,
    val currentLocation: GeoPoint? = null,
    val lastAccuracyMeters: Double? = null,
    val currentSpeedMps: Double = 0.0,
    val rejectedMockCount: Int = 0,
    val rejectedLowAccuracyCount: Int = 0,
    val rejectedJumpCount: Int = 0,
    val suggestLoop: Boolean = false,
    /** #161：已绑定了实采环境锚点的航点数（0 表示该路线无法回放环境）。 */
    val envAnchorCount: Int = 0,
)

/**
 * 纯 Kotlin 路径录制采样器：
 * - 拒绝模拟定位点（isMock）与非法坐标（含 (0,0)）；
 * - 过滤低精度与超速跳变点；
 * - 按最小步长采样成 WGS-84 轨迹并统计累计距离与有效用时。
 */
class TrackRecorder(
    val config: TrackRecorderConfig = TrackRecorderConfig(),
) {
    private var phase: RecordingPhase = RecordingPhase.IDLE
    private val points = ArrayList<TrackPoint>()
    private var totalDistanceMeters: Double = 0.0
    private var accumulatedElapsedMillis: Long = 0L
    private var segmentStartMillis: Long = 0L
    private var lastAcceptedTimestampMillis: Long? = null
    private var currentLocation: GeoPoint? = null
    private var lastAccuracyMeters: Double? = null
    private var currentSpeedMps: Double = 0.0
    private var rejectedMockCount: Int = 0
    private var rejectedLowAccuracyCount: Int = 0
    private var rejectedJumpCount: Int = 0

    @Synchronized
    fun start(nowMs: Long = System.currentTimeMillis()) {
        points.clear()
        totalDistanceMeters = 0.0
        accumulatedElapsedMillis = 0L
        segmentStartMillis = nowMs
        lastAcceptedTimestampMillis = null
        currentSpeedMps = 0.0
        rejectedMockCount = 0
        rejectedLowAccuracyCount = 0
        rejectedJumpCount = 0
        phase = RecordingPhase.RECORDING
    }

    @Synchronized
    fun pause(nowMs: Long = System.currentTimeMillis()) {
        if (phase != RecordingPhase.RECORDING) return
        accumulatedElapsedMillis += (nowMs - segmentStartMillis).coerceAtLeast(0L)
        currentSpeedMps = 0.0
        phase = RecordingPhase.PAUSED
    }

    @Synchronized
    fun resume(nowMs: Long = System.currentTimeMillis()) {
        if (phase != RecordingPhase.PAUSED) return
        segmentStartMillis = nowMs
        // 暂停期间人可能已移动，清除上一时间戳避免恢复瞬间误判速度跳变
        lastAcceptedTimestampMillis = null
        phase = RecordingPhase.RECORDING
    }

    @Synchronized
    fun stop(nowMs: Long = System.currentTimeMillis()) {
        if (phase == RecordingPhase.RECORDING) {
            accumulatedElapsedMillis += (nowMs - segmentStartMillis).coerceAtLeast(0L)
        }
        currentSpeedMps = 0.0
        // 有轨迹时进入 STOPPED 等用户保存；空录停掉就回 IDLE，别凭空弹保存弹窗。
        phase = if (points.isNotEmpty()) RecordingPhase.STOPPED else RecordingPhase.IDLE
    }

    @Synchronized
    fun reset() {
        phase = RecordingPhase.IDLE
        points.clear()
        totalDistanceMeters = 0.0
        accumulatedElapsedMillis = 0L
        segmentStartMillis = 0L
        lastAcceptedTimestampMillis = null
        currentLocation = null
        lastAccuracyMeters = null
        currentSpeedMps = 0.0
        rejectedMockCount = 0
        rejectedLowAccuracyCount = 0
        rejectedJumpCount = 0
    }

    @Synchronized
    fun onSample(sample: RecordedLocationSample): SampleDecision {
        if (sample.isMock) {
            rejectedMockCount++
            return SampleDecision.REJECTED_MOCK
        }
        if (!sample.lat.isFinite() ||
            !sample.lng.isFinite() ||
            !TrackJsonCodec.isValidCoordinate(sample.lat, sample.lng)
        ) {
            return SampleDecision.REJECTED_INVALID_COORDINATE
        }

        val accuracy = sample.accuracyMeters
        if (accuracy != null && (!accuracy.isFinite() || accuracy <= 0.0 || accuracy > config.maxAccuracyMeters)) {
            rejectedLowAccuracyCount++
            return SampleDecision.REJECTED_LOW_ACCURACY
        }

        val safeAlt = if (sample.alt.isFinite()) sample.alt else 0.0
        val geo = GeoPoint(sample.lat, sample.lng, safeAlt)
        currentLocation = geo
        lastAccuracyMeters = accuracy

        if (phase != RecordingPhase.RECORDING) {
            return SampleDecision.IGNORED_NOT_RECORDING
        }

        val reportedSpeed = sample.speedMps?.takeIf { it.isFinite() && it >= 0.0 }
        val prevPoint = points.lastOrNull()
        if (prevPoint == null) {
            points.add(TrackPoint.of(geo))
            lastAcceptedTimestampMillis = sample.timestampMs
            currentSpeedMps = reportedSpeed ?: 0.0
            return SampleDecision.ACCEPTED
        }

        val dist = Geo.distanceMeters(prevPoint.toGeo(), geo)
        val prevTime = lastAcceptedTimestampMillis
        val dtSec = if (prevTime != null && sample.timestampMs > prevTime) {
            (sample.timestampMs - prevTime) / 1000.0
        } else {
            null
        }

        if (prevTime != null && dist >= config.minJumpGuardDistanceMeters) {
            val effectiveDt = (dtSec ?: 0.5).coerceAtLeast(0.1)
            val impliedSpeed = dist / effectiveDt
            if (impliedSpeed > config.maxJumpSpeedMps) {
                rejectedJumpCount++
                return SampleDecision.REJECTED_JUMP
            }
        }

        if (dist < config.minPointDistanceMeters) {
            if (reportedSpeed != null) {
                currentSpeedMps = reportedSpeed
            }
            return SampleDecision.IGNORED_TOO_CLOSE
        }

        points.add(TrackPoint.of(geo))
        totalDistanceMeters += dist
        currentSpeedMps = reportedSpeed ?: if (dtSec != null && dtSec > 0.0) dist / dtSec else currentSpeedMps
        lastAcceptedTimestampMillis = sample.timestampMs
        return SampleDecision.ACCEPTED
    }

    @Synchronized
    fun shouldSuggestLoop(): Boolean {
        if (points.size < 3 || totalDistanceMeters < 30.0) return false
        return Geo.distanceMeters(points.first().toGeo(), points.last().toGeo()) <= config.autoLoopThresholdMeters
    }

    /**
     * 已采集的航点数。
     *
     * 给「要不要重发快照」的判断用：不需要像 [snapshot] 那样把整份点列表拷出来。
     */
    @Synchronized
    fun pointCount(): Int = points.size

    /**
     * #161：把环境锚点挂到刚采纳的最后一个航点上。
     * 录制服务按 100 m / 30 s 节流采样后调用；没有航点或锚点为空时忽略。
     */
    @Synchronized
    fun attachEnvToLastPoint(anchor: EnvAnchor): Boolean {
        if (points.isEmpty() || anchor.isEmpty()) return false
        val idx = points.lastIndex
        points[idx] = points[idx].copy(env = anchor.normalized())
        return true
    }

    @Synchronized
    fun snapshot(nowMs: Long = System.currentTimeMillis()): TrackRecorderState {
        val elapsed = if (phase == RecordingPhase.RECORDING) {
            accumulatedElapsedMillis + (nowMs - segmentStartMillis).coerceAtLeast(0L)
        } else {
            accumulatedElapsedMillis
        }
        return TrackRecorderState(
            phase = phase,
            points = points.toList(),
            totalDistanceMeters = totalDistanceMeters,
            activeElapsedMillis = elapsed,
            currentLocation = currentLocation,
            lastAccuracyMeters = lastAccuracyMeters,
            currentSpeedMps = currentSpeedMps,
            rejectedMockCount = rejectedMockCount,
            rejectedLowAccuracyCount = rejectedLowAccuracyCount,
            rejectedJumpCount = rejectedJumpCount,
            suggestLoop = shouldSuggestLoop(),
            envAnchorCount = points.count { it.env != null && !it.env.isEmpty() },
        )
    }

    @Synchronized
    fun buildTrack(
        name: String,
        loop: Boolean = shouldSuggestLoop(),
        id: String = Track.defaultId(),
        createdAt: Long = System.currentTimeMillis(),
        simplifyToleranceMeters: Double = 0.0,
    ): Track {
        val raw = Track(
            id = id,
            name = name.ifBlank { "录制路线" },
            points = points.toList(),
            loop = loop,
            createdAt = createdAt,
        )
        return if (simplifyToleranceMeters > 0.0 && raw.points.size >= 3) {
            raw.simplified(simplifyToleranceMeters)
        } else {
            raw
        }
    }
}
