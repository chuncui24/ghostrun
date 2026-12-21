package com.ghostrun.core.route

import com.ghostrun.core.env.EnvAnchor
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint

/**
 * 路线上的一点。存 WGS-84 原始坐标，展示时再转成地图坐标系。
 *
 * [env] 是绑在该点上的实采环境锚点（Wi-Fi / 基站快照，稀疏存储，默认 null）：
 * 随路线一起序列化与同步，删点 / 反转 / 裁剪时不会与点位错位。
 */
data class TrackPoint(
    val lat: Double,
    val lng: Double,
    val alt: Double = 0.0,
    val env: EnvAnchor? = null,
) {
    fun toGeo(): GeoPoint = GeoPoint(lat, lng, alt)

    companion object {
        fun of(p: GeoPoint): TrackPoint = TrackPoint(p.lat, p.lng, p.alt)
    }
}

data class Track(
    val id: String,
    val name: String,
    val points: List<TrackPoint>,
    val loop: Boolean = true,
    val createdAt: Long = 0L,
    /**
     * 路线自带的模拟参数快照（编辑器 ↔ App 联动）。
     *
     * `null` = 完全使用全局设置，与旧数据行为一致；非 null 时按字段逐项回退
     * （见 [TrackProfile.applyTo]）。它只是「建议值」，不改 `SimulationConfig` 本身。
     */
    val profile: TrackProfile? = null,
) {
    fun isUsable(): Boolean = points.size >= 2 && lengthMeters() > 1.0

    fun geoPoints(): List<GeoPoint> = points.map { it.toGeo() }

    /**
     * 用于模拟的点序列。
     *
     * 闭环轨迹必须把首点追加到末尾，否则模拟器走完最后一个点后
     * 会瞬移回起点，产生一段凭空的跳跃。追加后首末相连，
     * 模拟出来的运动是连续的。
     *
     * 结果按实例缓存：模拟器每个 tick、地图每帧重组、列表页每张卡片都会调它，
     * 不缓存的话闭环路线每次都要新建一份 `points + first`。
     */
    fun simulationPoints(): List<TrackPoint> = cachedSimulationPoints

    private val cachedSimulationPoints: List<TrackPoint> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (points.size < 2) return@lazy points
        if (!loop) return@lazy points
        val first = points.first()
        val last = points.last()
        // 首末已经重合就不重复追加
        if (Geo.distanceMeters(first.toGeo(), last.toGeo()) < 0.01) return@lazy points
        points + first
    }

    /**
     * 折线总长。
     *
     * 闭环时算上首尾相连的那一段，这样显示的长度和实际模拟跑的距离一致。
     *
     * 结果按实例缓存：这是纯 O(n) 的 haversine 累加，而调用点遍布
     * 列表页（每张卡片）、编辑页副标题、地图渲染和每秒进度刷新。
     */
    fun lengthMeters(): Double = cachedLengthMeters

    private val cachedLengthMeters: Double by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val pts = cachedSimulationPoints
        if (pts.size < 2) return@lazy 0.0
        var sum = 0.0
        for (i in 0 until pts.size - 1) {
            sum += Geo.distanceMeters(pts[i].toGeo(), pts[i + 1].toGeo())
        }
        sum
    }

    fun simplified(toleranceMeters: Double = 2.0): Track {
        if (points.size < 3) return this
        val kept = ArrayList<TrackPoint>(points.size)
        kept.add(points.first())
        for (i in 1 until points.size - 1) {
            val prev = kept.last()
            if (Geo.distanceMeters(prev.toGeo(), points[i].toGeo()) >= toleranceMeters) {
                kept.add(points[i])
            }
        }
        kept.add(points.last())
        return copy(points = kept)
    }

    /** 路线上的环境锚点数量（仅统计非空环境快照）。 */
    fun envAnchorCount(): Int = cachedEnvAnchorCount

    private val cachedEnvAnchorCount: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        points.count { it.env != null && !it.env.isEmpty() }
    }

    /** 剥离全部环境锚点（导出 / 分享时的隐私选项）；没有锚点时原样返回。 */
    fun stripEnvAnchors(): Track {
        if (points.none { it.env != null }) return this
        return copy(points = points.map { if (it.env != null) it.copy(env = null) else it })
    }

    /**
     * 计算路线上指定距离处（米）的坐标。
     *
     * 闭环轨迹按周长取模循环；开环轨迹 clamp 在 [0, totalLength]。
     */
    fun pointAtDistance(distanceMeters: Double): GeoPoint? {
        val pts = simulationPoints()
        if (pts.isEmpty()) return null
        if (pts.size == 1) return pts.first().toGeo()
        val total = lengthMeters()
        if (total <= 0.0) return pts.first().toGeo()
        val d = if (loop) {
            val rem = distanceMeters % total
            if (rem < 0.0) rem + total else rem
        } else {
            distanceMeters.coerceIn(0.0, total)
        }
        var accumulated = 0.0
        for (i in 0 until pts.size - 1) {
            val a = pts[i].toGeo()
            val b = pts[i + 1].toGeo()
            val segLen = Geo.distanceMeters(a, b)
            if (accumulated + segLen >= d) {
                val ratio = if (segLen <= 0.0) 0.0 else ((d - accumulated) / segLen).coerceIn(0.0, 1.0)
                return Geo.interpolate(a, b, ratio)
            }
            accumulated += segLen
        }
        return pts.last().toGeo()
    }

    companion object {
        const val DEFAULT_LOOP_RADIUS_METERS = 200.0

        fun loopAround(
            name: String,
            center: GeoPoint,
            radiusMeters: Double = DEFAULT_LOOP_RADIUS_METERS,
            vertices: Int = 64,
            id: String = defaultId(),
        ): Track = Track(
            id = id,
            name = name,
            points = Geo.loopAround(center, radiusMeters, vertices).map { TrackPoint.of(it) },
            loop = true,
            createdAt = System.currentTimeMillis(),
        )

        private val idCounter = java.util.concurrent.atomic.AtomicLong(0)

        /**
         * 生成唯一 id。
         * 只用 currentTimeMillis 会在同一毫秒内重复，所以加上一个自增计数器。
         */
        fun defaultId(): String =
            System.currentTimeMillis().toString(36) + "-" +
                idCounter.incrementAndGet().toString(36)
    }
}
