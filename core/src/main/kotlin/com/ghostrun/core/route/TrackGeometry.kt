package com.ghostrun.core.route

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 轨迹编辑算法：插值加密 + 圆角化。
 *
 * 两个操作都保持坐标系不变（调用方决定用 WGS-84 还是 GCJ-02），
 * 因为它们只做相对几何运算，不涉及绝对坐标。
 */
object TrackGeometry {

    // ---------- 插值加密 ----------

    /**
     * 沿轨迹按固定间隔插入点，把稀疏轨迹加密。
     *
     * 用途：手绘的轨迹点很稀（比如每 50m 一个），模拟时轨迹会是折线，
     * 加密后能更贴合真实运动路径。
     *
     * @param stepMeters 采样间隔，米。小于等于 0 表示不处理。
     * @param keepOriginal 是否保留原始点。false 时只输出等距采样点。
     * @return 加密后的轨迹
     */
    fun densify(track: Track, stepMeters: Double, keepOriginal: Boolean = true): Track {
        if (stepMeters <= 0.0 || track.points.size < 2) return track

        val pts = track.points
        val out = ArrayList<TrackPoint>()

        // 首点始终保留
        out.add(pts.first())

        var sinceLast = 0.0   // 距上一个输出点的距离
        for (i in 0 until pts.size - 1) {
            val a = pts[i].toGeo()
            val b = pts[i + 1].toGeo()
            val segLen = Geo.distanceMeters(a, b)
            if (segLen <= 0.0) continue

            var consumed = 0.0
            // 在段内按 stepMeters 切分
            while (sinceLast + (segLen - consumed) >= stepMeters) {
                val need = stepMeters - sinceLast
                consumed += need
                val ratio = consumed / segLen
                val p = Geo.interpolate(a, b, ratio)
                out.add(TrackPoint(p.lat, p.lng, p.alt))
                sinceLast = 0.0
            }
            sinceLast += (segLen - consumed)

            // keepOriginal 时，段末的原始点必须保留
            // （否则 step 太大时中间点会丢）
            if (keepOriginal) {
                val orig = pts[i + 1]
                val lastOut = out.last()
                if (Geo.distanceMeters(lastOut.toGeo(), orig.toGeo()) > 0.01) {
                    out.add(orig)
                    sinceLast = 0.0
                }
            }
        }

        // 终点必须保留
        val last = pts.last()
        if (Geo.distanceMeters(out.last().toGeo(), last.toGeo()) > 0.01) {
            out.add(last)
        }

        return track.copy(points = dedupe(out))
    }

    // ---------- 圆角化 ----------

    /**
     * 把轨迹的尖角改成圆角。
     *
     * 真实跑步/骑行不会走 90° 直角，拐弯是弧线。
     * 这个方法在每个超过阈值角度的拐点处，用一段圆弧替换掉尖角。
     *
     * 算法：对拐点 P，取前后两个方向向量，算出角平分线方向和内切圆半径，
     * 在两边各退 `r / tan(θ/2)` 的距离找到切点，然后在两切点之间按弧长采样。
     *
     * @param radiusMeters 圆角半径，米。太大会吃掉短边，自动收缩。
     * @param minAngleDeg  触发圆角的最小角度（度）。90° 直角 = 90。
     *                     设小一点能处理更平缓的弯。
     * @return 圆角化后的轨迹
     */
    fun roundCorners(
        track: Track,
        radiusMeters: Double = 6.0,
        minAngleDeg: Double = 45.0,
        arcSegments: Int = 6,
    ): Track {
        val pts = track.points
        if (pts.size < 3 || radiusMeters <= 0.0) return track

        val out = ArrayList<TrackPoint>(pts.size)
        out.add(pts.first())

        for (i in 1 until pts.size - 1) {
            val prev = pts[i - 1].toGeo()
            val curr = pts[i].toGeo()
            val next = pts[i + 1].toGeo()

            val arc = cornerArc(prev, curr, next, radiusMeters, minAngleDeg, arcSegments)
            if (arc == null) {
                // 不需要圆角，原样保留
                out.add(pts[i])
            } else {
                out.addAll(arc.map { TrackPoint(it.lat, it.lng, it.alt) })
            }
        }

        out.add(pts.last())
        return track.copy(points = dedupe(out))
    }

    /**
     * 计算一个拐点的圆角弧。
     *
     * 算法（不用圆心，避免方向判断出错）：
     * 1. 找到两个切点：从拐点沿进/出方向各退 tangentLen
     * 2. 在两个切点之间，用二次贝塞尔曲线近似圆弧
     *    控制点就是拐点本身，这样曲线必然经过拐点附近且平滑
     *
     * @return 圆弧上的点列表；角度不够尖或半径不可行时返回 null
     */
    private fun cornerArc(
        prev: GeoPoint,
        curr: GeoPoint,
        next: GeoPoint,
        radius: Double,
        minAngleDeg: Double,
        segments: Int,
    ): List<GeoPoint>? {
        val d1 = Geo.distanceMeters(prev, curr)   // 前一段长
        val d2 = Geo.distanceMeters(curr, next)   // 后一段长
        if (d1 < 1e-6 || d2 < 1e-6) return null

        val brgIn = Geo.bearingDegrees(prev, curr)    // 进入方向
        val brgOut = Geo.bearingDegrees(curr, next)   // 离开方向

        // 转角：从进入方向转到离开方向
        var turn = brgOut - brgIn
        while (turn > 180.0) turn -= 360.0
        while (turn < -180.0) turn += 360.0
        val turnAbs = abs(turn)
        val interiorAngle = 180.0 - turnAbs   // 拐点内角

        // 内角越接近 180（越平缓）越不需要圆角
        if (interiorAngle > 180.0 - minAngleDeg) return null
        if (turnAbs < 1.0) return null   // 几乎不拐，跳过

        // 切点到拐点的距离，受两边长度限制
        val halfTurn = Math.toRadians(turnAbs / 2.0)
        if (sin(halfTurn) < 1e-9) return null
        var r = radius
        var tangentLen = r / Math.tan(halfTurn)
        val maxTangent = min(d1, d2) * 0.45
        if (tangentLen > maxTangent) {
            // 半径太大，按边长收缩
            r = maxTangent * Math.tan(halfTurn)
            tangentLen = maxTangent
            if (r < 0.3) return null   // 收缩后还是太小，放弃
        }

        // 两个切点
        val p0 = Geo.offset(curr, -tangentLen, brgIn)   // 进入侧切点
        val p2 = Geo.offset(curr, tangentLen, brgOut)   // 离开侧切点

        // 二次贝塞尔：P0 → 控制点(curr) → P2
        // 这样曲线必然从 p0 平滑过渡到 p2，且贴近原拐点
        val n = max(2, segments)
        val out = ArrayList<GeoPoint>(n + 1)
        for (i in 0..n) {
            val t = i.toDouble() / n
            val inv = 1.0 - t
            val lat = inv * inv * p0.lat + 2 * inv * t * curr.lat + t * t * p2.lat
            val lng = inv * inv * p0.lng + 2 * inv * t * curr.lng + t * t * p2.lng
            val alt = inv * inv * p0.alt + 2 * inv * t * curr.alt + t * t * p2.alt
            out.add(GeoPoint(lat, lng, alt))
        }
        return out
    }

    // ---------- 组合与工具 ----------

    /**
     * 一步到位：先圆角化再加密。
     *
     * 顺序很重要——先圆角能把直角变成弧，再加密让弧更平滑。
     * 反过来先加密会让圆角算法面对一堆密集点，算出的弧不标准。
     */
    fun smooth(track: Track, radiusMeters: Double = 6.0, stepMeters: Double = 3.0): Track {
        val rounded = roundCorners(track, radiusMeters)
        return densify(rounded, stepMeters)
    }

    /** 去掉连续重复点（距离 < 1cm 视为重复）。 */
    private fun dedupe(points: List<TrackPoint>): List<TrackPoint> {
        if (points.size < 2) return points
        val out = ArrayList<TrackPoint>(points.size)
        out.add(points.first())
        for (i in 1 until points.size) {
            val last = out.last()
            if (Geo.distanceMeters(last.toGeo(), points[i].toGeo()) > 0.01) {
                out.add(points[i])
            }
        }
        // 确保终点在
        if (Geo.distanceMeters(out.last().toGeo(), points.last().toGeo()) > 0.01) {
            out.add(points.last())
        }
        return out
    }
}
