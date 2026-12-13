package com.ghostrun.core.route

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 预设路线生成器（阶段 2，2026-12-13）。
 *
 * 提供「标准田径场跑道」的单圈 400m 与双圈 800m 两个预设：国内校园跑/体育打卡最常用的场景，
 * 用户只需要给一个中心点就能一键生成一条精确 400m / 800m 的闭环路线，
 * 不用再手工在地图上描点。
 *
 * 800m 预设沿用同一块标准场地的几何，点序列跑两圈（800m 比赛就是两圈），
 * 不做「把场地放大到周长 800m」这种现实中不存在的形状。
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

    /** 双圈预设总长（米）：标准场地跑两圈。 */
    const val TWO_LAP_TRACK_LENGTH_M: Double = STANDARD_TRACK_LENGTH_M * 2.0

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
     * 生成一条标准田径场跑道（闭环，逆时针）。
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
     * @param laps 圈数，必须 >= 1。> 1 时点序列连续跑多圈（总长为 400 × laps），
     *   后一圈去掉与上一圈末点重合的首点，接缝处不会出现 0 距离重复点。
     */
    fun standardTrack(
        center: GeoPoint,
        name: String = "标准 400m 跑道",
        headingDegrees: Double = 90.0,
        arcStepMeters: Double = DEFAULT_ARC_STEP_M,
        straightStepMeters: Double = DEFAULT_STRAIGHT_STEP_M,
        id: String = Track.defaultId(),
        laps: Int = 1,
        straightMeters: Double = STRAIGHT_LENGTH_M,
        radiusMeters: Double = RUN_LINE_RADIUS_M,
    ): Track {
        require(laps >= 1) { "laps must be >= 1, got $laps" }
        require(straightMeters > 0.0) { "straightMeters must be > 0, got $straightMeters" }
        require(radiusMeters > 0.0) { "radiusMeters must be > 0, got $radiusMeters" }
        require(arcStepMeters > 0.0) { "arcStepMeters must be > 0, got $arcStepMeters" }
        require(straightStepMeters > 0.0) { "straightStepMeters must be > 0, got $straightStepMeters" }

        val lap = lapPoints(
            center = center,
            headingDegrees = headingDegrees,
            arcStepMeters = arcStepMeters,
            straightStepMeters = straightStepMeters,
            straightMeters = straightMeters,
            radiusMeters = radiusMeters,
        )
        // 单圈直接用；多圈的每一圈都从第二点开始接上一圈（首点已由上一圈末点表示）。
        val points = if (laps == 1) {
            lap
        } else {
            ArrayList<TrackPoint>(lap.size * laps - (laps - 1)).apply {
                addAll(lap)
                repeat(laps - 1) { addAll(lap.subList(1, lap.size)) }
            }
        }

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

    /**
     * 标准 800m 预设：同一块 IAAF 400m 场地跑两圈（800m 比赛 = 两圈），总长约 800m。
     *
     * 几何与 [standardTrack] 完全一致，只是圈数为 2；画面上仍是标准田径场形状，
     * 两圈点序列在接缝处共享同一个起终点，不会产生重复点。
     */
    fun standardTrack800m(
        center: GeoPoint,
        name: String = "标准 800m 跑道",
        headingDegrees: Double = 90.0,
        arcStepMeters: Double = DEFAULT_ARC_STEP_M,
        straightStepMeters: Double = DEFAULT_STRAIGHT_STEP_M,
        id: String = Track.defaultId(),
    ): Track = standardTrack(
        center = center,
        name = name,
        headingDegrees = headingDegrees,
        arcStepMeters = arcStepMeters,
        straightStepMeters = straightStepMeters,
        id = id,
        laps = 2,
    )

    /** 单圈点序列：两条直道 + 两个弯道，首末点重合。 */
    private fun lapPoints(
        center: GeoPoint,
        headingDegrees: Double,
        arcStepMeters: Double,
        straightStepMeters: Double,
        straightMeters: Double,
        radiusMeters: Double,
    ): List<TrackPoint> {
        val half = straightMeters / 2.0
        // 两个弯道圆心：沿直道朝向一前一后各偏移半个直道长度。
        val frontCenter = Geo.offset(center, half, headingDegrees)
        val backCenter = Geo.offset(center, half, headingDegrees + 180.0)

        // 直道相对中心线的法向：两条直道分别在 heading±90 方向上偏移一个跑线半径。
        val sideBearing = headingDegrees + 90.0
        val otherSideBearing = headingDegrees - 90.0

        val points = ArrayList<TrackPoint>()

        // 1) 一侧直道：自 back 圆心走向 front 圆心
        points += straight(
            from = onCircle(backCenter, radiusMeters, sideBearing),
            to = onCircle(frontCenter, radiusMeters, sideBearing),
            stepMeters = straightStepMeters,
            includeStart = true,
        )

        // 2) front 侧弯道：绕 frontCenter 从 sideBearing 扫 180° 到 otherSideBearing（向外凸）
        points += arc(
            center = frontCenter,
            radius = radiusMeters,
            startBearingDegrees = sideBearing,
            sweepDegrees = -180.0,
            stepMeters = arcStepMeters,
            includeStart = false,
        )

        // 3) 另一侧直道：自 front 圆心走回 back 圆心
        points += straight(
            from = onCircle(frontCenter, radiusMeters, otherSideBearing),
            to = onCircle(backCenter, radiusMeters, otherSideBearing),
            stepMeters = straightStepMeters,
            includeStart = false,
        )

        // 4) back 侧弯道：绕 backCenter 从 otherSideBearing 扫回 sideBearing，终点与起点重合 → 天然闭环
        points += arc(
            center = backCenter,
            radius = radiusMeters,
            startBearingDegrees = otherSideBearing,
            sweepDegrees = -180.0,
            stepMeters = arcStepMeters,
            includeStart = false,
        )
        return points
    }

    /**
     * 自定义周长跑道：按 IAAF 400m 场地的比例整体缩放。
     *
     * 直道与弯道半径同步缩放，所以形状仍是标准田径场；
     * 适合 200m / 300m 这类非标准场地，或者需要一圈正好是某个距离的打卡场景。
     *
     * @param totalMeters 目标周长，100–2000 米。
     */
    fun customTrack(
        center: GeoPoint,
        totalMeters: Double,
        name: String = "自定义 ${totalMeters.roundToInt()}m 跑道",
        headingDegrees: Double = 90.0,
        arcStepMeters: Double = DEFAULT_ARC_STEP_M,
        straightStepMeters: Double = DEFAULT_STRAIGHT_STEP_M,
        id: String = Track.defaultId(),
    ): Track {
        require(totalMeters in 100.0..2000.0) { "totalMeters must be in 100..2000, got $totalMeters" }
        val scale = totalMeters / STANDARD_TRACK_LENGTH_M
        return standardTrack(
            center = center,
            name = name,
            headingDegrees = headingDegrees,
            arcStepMeters = arcStepMeters,
            straightStepMeters = straightStepMeters,
            id = id,
            straightMeters = STRAIGHT_LENGTH_M * scale,
            radiusMeters = RUN_LINE_RADIUS_M * scale,
        )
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
