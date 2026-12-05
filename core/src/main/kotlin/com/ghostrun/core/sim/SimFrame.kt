package com.ghostrun.core.sim

import com.ghostrun.core.geo.GeoPoint

/**
 * 模拟器推进一步后的完整状态。定位注入和传感器注入都从这里取数，
 * 保证两边永远来自同一时刻、同一条轨迹。
 */
data class SimFrame(
    val point: GeoPoint,
    val bearingDeg: Double,
    val speedMps: Double,
    val cadenceSpm: Double,
    val totalDistanceMeters: Double,
    val stepCount: Long,
    val stepsThisTick: Int,
    val loopIndex: Int,
    val elapsedMillis: Long,
    val finished: Boolean,
    /** 本帧的 GNSS 观测状态（卫星数/HDOP/精度），用于注入。 */
    val gnss: GnssState = GnssState.DEFAULT,
    /** 本帧拟合心率（bpm），由 [HeartRateModel] 基于配速、步频与累计时长实时计算。 */
    val heartRateBpm: Int = 0,
) {
    /** 实时配速，分/公里。0 速度时返回 null。 */
    fun paceMinPerKm(): Double? = if (speedMps <= 0.0) null else 1000.0 / speedMps / 60.0

    /** 实时速度，km/h。 */
    fun speedKmh(): Double = speedMps * 3.6
}

/** 可落盘的进度快照，进程被杀后从这里恢复，避免"重启回到默认坐标"。 */
data class SimSnapshot(
    val distanceInLoop: Double = 0.0,
    val loopIndex: Int = 0,
    val totalDistanceMeters: Double = 0.0,
    val elapsedMillis: Long = 0L,
    val stepCount: Long = 0L,
    val cadenceSpm: Double = 0.0,
    val finished: Boolean = false,
    val heartRateCoreBpm: Double = 0.0,
    val heartRateDriftBpm: Double = 0.0,
    val heartRateActiveSeconds: Double = 0.0,
)
