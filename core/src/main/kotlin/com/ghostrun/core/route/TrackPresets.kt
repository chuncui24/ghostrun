package com.ghostrun.core.route

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import kotlin.math.PI
import kotlin.math.ceil

/**
 * 预设路线生成器（阶段 2，2026-12-13）。
 *
 * 目前只提供「标准 400m 田径场跑道」：国内校园跑/体育打卡最常用的场景，
 * 用户只需要给一个中心点就能一键生成一条精确 400m 的闭环路线，
 * 不用再手工在地图上描点。
 *
 * 几何依据（IAAF 标准 400m 场地，第 1 道）：
 * - 两条平行直道各 [STRAIGHT_LENGTH_M] = 84.39 m；
 * - 弯道内突沿半径 [INNER_RADIUS_M] = 36.50 m；
 * - 第 1 道「跑线」距内突沿 0.30 m，所以跑线半径 [RUN_LINE_RADIUS_M] = 36.80 m；
 * - 周长 = 2 × 84.39 + 2π × 36.80 ≈ 400.00 m（误差 < 0.01 m）。
 *
 * 坐标一律 WGS-84（与存储/注入一致，见 AGENTS.md §3.1），展示时再转 GCJ-02。
 * 生成结果是普通 [Track]，走的是既有的 `simulationPoints()` / `lengthMeters()` 闭环真源
 * （AGENTS.md §3.4），这里不另算第二套点序列。
 */
object TrackPresets {

    /** 标准场地第 1 道跑线周长（米）。 */
    const val STANDARD_TRACK_LENGTH_M: Double = 400.0

    /** 直道长度（米）。 */
    const val STRAIGHT_LENGTH_M: Double = 84.39

    /** 弯道内突沿半径（米）。 */
    const val INNER_RADIUS_M: Double = 36.50

    /** 第 1 道跑线半径 = 内突沿半径 + 0.30 m（米）。 */
    const val RUN_LINE_RADIUS_M: Double = 36.80

    /** 弯道默认采样间隔（米）：约 2 m 一个点，模拟时航向变化足够平滑。 */
    private const val DEFAULT_ARC_STEP_M: Double = 2.0

    /** 直道默认采样间隔（米）。 */
    private const val DEFAULT_STRAIGHT_STEP_M: Double = 20.0

    /**
     * 生成一条标准 400m 田径场跑道（闭环，逆时针）。
     *
     * 布局（以 [headingDegrees] = 90 即直道东西向为例）：
     * - 两个弯道圆心在中心点东西两侧各 [STRAIGHT_LENGTH_M] / 2 处；
     * - 南侧直道自西向东、北侧直道自东向西，两条直道分别在中心线南北各 [RUN_LINE_RADIUS_M]；
     * - 东侧弯道绕东圆心从南扫到北（向东凸），西侧弯道绕西圆心从北扫回南（向西凸）。
     *
     * @param center 场地几何中心（WGS-84）。所有点沿用 [GeoPoint.alt]。
     * @param headingDegrees 直道朝向（0=正北，90=正东）。默认 90°（东西向直道）。
     * @param arcStepMeters 弯道采样间隔，越小点越密；必须 > 0。
     * @param straightStepMeters 直道采样间隔；必须 > 0。
     */
    fun standardTrack(
        center: GeoPoint,
        name: String = "标准 400m 跑道",
        headingDegrees: Double = 90.0,
        arcStepMeters: Double = DEFAULT_ARC_STEP_M,
        straightStepMeters: Double = DEFAULT_STRAIGHT_STEP_M,
        id: String = Track.defaultId(),
    ): Track {
        require(arcStepMeters > 0.0) { "arcStepMeters must be > 0, got $arcStepMeters" }
        require(straightStepMeters > 0.0) { "straightStepMeters must be > 0, got $straightStepMeters" }

        val half = STRAIGHT_LENGTH_M / 2.0
        // 两个弯道圆心：沿直道朝向一前一后各偏移半个直道长度。
        val frontCenter = Geo.offset(center, half, headingDegrees)
        val backCenter = Geo.offset(center, half, headingDegrees + 180.0)

        // 直道相对中心线的法向：两条直道分别在 heading±90 方向上偏移一个跑线半径。
        val sideBearing = headingDegrees + 90.0
        val otherSideBearing = headingDegrees - 90.0

        val points = ArrayList<TrackPoint>()

        // 1) 一侧直道：自 back 圆心走向 front 圆心
        points += straight(
            from = onCircle(backCenter, RUN_LINE_RADIUS_M, sideBearing),
            to = onCircle(frontCenter, RUN_LINE_RADIUS_M, sideBearing),
            stepMeters = straightStepMeters,
            includeStart = true,
        )

        // 2) front 侧弯道：绕 frontCenter 从 sideBearing 扫 180° 到 otherSideBearing（向外凸）
        points += arc(
            center = frontCenter,
            radius = RUN_LINE_RADIUS_M,
            startBearingDegrees = sideBearing,
            sweepDegrees = -180.0,
            stepMeters = arcStepMeters,
            includeStart = false,
        )

        // 3) 另一侧直道：自 front 圆心走回 back 圆心
        points += straight(
            from = onCircle(frontCenter, RUN_LINE_RADIUS_M, otherSideBearing),
            to = onCircle(backCenter, RUN_LINE_RADIUS_M, otherSideBearing),
            stepMeters = straightStepMeters,
            includeStart = false,
        )

        // 4) back 侧弯道：绕 backCenter 从 otherSideBearing 扫回 sideBearing，终点与起点重合 → 天然闭环
        points += arc(
            center = backCenter,
            radius = RUN_LINE_RADIUS_M,
            startBearingDegrees = otherSideBearing,
            sweepDegrees = -180.0,
            stepMeters = arcStepMeters,
            includeStart = false,
        )

        val track = Track(
            id = id,
            name = name,
            points = points,
            loop = true,
            createdAt = System.currentTimeMillis(),
        )
        require(track.isUsable()) { "generated track is not usable (points=${points.size})" }
        return track
    }

    /** 圆心 + 半径 + 方位角 → 圆上一点（高度沿用圆心）。 */
    private fun onCircle(center: GeoPoint, radiusMeters: Double, bearingDegrees: Double): GeoPoint =
        Geo.offset(center, radiusMeters, bearingDegrees).copy(alt = center.alt)

    /** 绕圆心按固定弧长间隔采样；includeStart=false 时不重复起点。 */
    private fun arc(
        center: GeoPoint,
        radius: Double,
        startBearingDegrees: Double,
        sweepDegrees: Double,
        stepMeters: Double,
        includeStart: Boolean,
    ): List<TrackPoint> {
        val arcLength = Math.abs(Math.toRadians(sweepDegrees)) * radius
        val segments = ceil(arcLength / stepMeters).toInt().coerceAtLeast(2)
        val out = ArrayList<TrackPoint>(segments + 1)
        for (i in 0..segments) {
            if (i == 0 && !includeStart) continue
            val bearing = startBearingDegrees + sweepDegrees * i.toDouble() / segments.toDouble()
            out += TrackPoint.of(onCircle(center, radius, bearing))
        }
        return out
    }

    /** 两点之间按固定间隔插点；includeStart=false 时不重复起点。 */
    private fun straight(
        from: GeoPoint,
        to: GeoPoint,
        stepMeters: Double,
        includeStart: Boolean,
    ): List<TrackPoint> {
        val length = Geo.distanceMeters(from, to)
        val segments = ceil(length / stepMeters).toInt().coerceAtLeast(1)
        val out = ArrayList<TrackPoint>(segments + 1)
        for (i in 0..segments) {
            if (i == 0 && !includeStart) continue
            val ratio = i.toDouble() / segments.toDouble()
            out += TrackPoint.of(Geo.interpolate(from, to, ratio))
        }
        return out
    }

    /** 理论周长（米），用于测试与校验，不参与生成。 */
    fun theoreticalLengthMeters(): Double =
        2.0 * STRAIGHT_LENGTH_M + 2.0 * PI * RUN_LINE_RADIUS_M
}
