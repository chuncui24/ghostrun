package com.ghostrun.core.route

import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.Geo
import kotlin.math.abs

/** 路线检查结果：识别常见脏点与异常段。 */
data class TrackValidationReport(
    val pointCount: Int,
    val lengthMeters: Double,
    /** 经纬度接近 (0, 0) 的原点脏数据数量。 */
    val zeroOriginCount: Int,
    /** 位于中国大陆边界之外的坐标点数量（不含 (0,0)）。 */
    val outOfChinaCount: Int,
    /** 相邻点跳变超过 [TrackValidator.MAX_SEGMENT_METERS] 的段数。 */
    val jumpSegmentCount: Int,
    /** 最大单段跳变距离，米。 */
    val maxJumpMeters: Double,
    /** 相邻点间距小于 [TrackValidator.DUPLICATE_TOLERANCE_METERS] 的重复点数。 */
    val duplicateCount: Int,
) {
    val hasIssues: Boolean
        get() = pointCount < 2 ||
            zeroOriginCount > 0 ||
            outOfChinaCount > 0 ||
            jumpSegmentCount > 0 ||
            duplicateCount > 0

    val canAutoClean: Boolean
        get() = zeroOriginCount > 0 || duplicateCount > 0
}

/** 路线合法性检查与基础脏点清理工具。 */
object TrackValidator {
    const val MAX_SEGMENT_METERS = 50.0
    const val DUPLICATE_TOLERANCE_METERS = 0.5
    private const val ZERO_EPSILON_DEG = 1e-4

    fun isZeroOrigin(point: TrackPoint): Boolean =
        abs(point.lat) < ZERO_EPSILON_DEG && abs(point.lng) < ZERO_EPSILON_DEG

    fun inspect(track: Track): TrackValidationReport {
        val pts = track.points
        var zeroCount = 0
        var foreignCount = 0
        for (pt in pts) {
            if (isZeroOrigin(pt)) {
                zeroCount++
            } else if (CoordTransform.isOutOfChina(pt.toGeo())) {
                foreignCount++
            }
        }

        var jumpCount = 0
        var maxJump = 0.0
        var duplicateCount = 0
        for (i in 0 until pts.size - 1) {
            val dist = Geo.distanceMeters(pts[i].toGeo(), pts[i + 1].toGeo())
            if (dist > MAX_SEGMENT_METERS) {
                jumpCount++
                if (dist > maxJump) maxJump = dist
            } else if (dist < DUPLICATE_TOLERANCE_METERS) {
                duplicateCount++
            }
        }

        return TrackValidationReport(
            pointCount = pts.size,
            lengthMeters = track.lengthMeters(),
            zeroOriginCount = zeroCount,
            outOfChinaCount = foreignCount,
            jumpSegmentCount = jumpCount,
            maxJumpMeters = maxJump,
            duplicateCount = duplicateCount,
        )
    }

    /** 清理明显脏点：移除 (0,0) 点及间距小于 0.5m 的连续重复点。 */
    fun cleanObviousIssues(track: Track): Track {
        val nonZero = track.points.filterNot(::isZeroOrigin)
        if (nonZero.size <= 1) return track.copy(points = nonZero)
        val deduped = ArrayList<TrackPoint>(nonZero.size)
        deduped.add(nonZero.first())
        for (i in 1 until nonZero.size) {
            val candidate = nonZero[i]
            if (Geo.distanceMeters(deduped.last().toGeo(), candidate.toGeo()) >= DUPLICATE_TOLERANCE_METERS) {
                deduped.add(candidate)
            }
        }
        return track.copy(points = deduped)
    }
}
