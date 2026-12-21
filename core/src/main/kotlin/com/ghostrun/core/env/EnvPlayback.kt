package com.ghostrun.core.env

import com.ghostrun.core.route.Track

/**
 * 环境锚点采集节流策略（录制时用）：
 * 约每 100 m（80–150 m 区间取中值）或 30 s 采一个锚点，首点立即采。
 */
object EnvSamplingPolicy {
    const val MIN_DISTANCE_METERS = 100.0
    const val MIN_INTERVAL_MS = 30_000L

    fun shouldCapture(
        distanceSinceLastAnchorMeters: Double?,
        elapsedSinceLastAnchorMs: Long?,
    ): Boolean {
        if (distanceSinceLastAnchorMeters == null || elapsedSinceLastAnchorMs == null) return true
        return distanceSinceLastAnchorMeters >= MIN_DISTANCE_METERS ||
            elapsedSinceLastAnchorMs >= MIN_INTERVAL_MS
    }
}

/**
 * 按路线位置解析当前应回放的 Wi-Fi / 基站快照（纯算法，可单测）。
 *
 * 规则（issue #161 评论约定）：
 * 1. **有前后锚点 A → B**：
 *    - 共有的 AP / 小区：按路程比例线性插值 RSSI / dBm，并叠加非周期微小随机扰动；
 *    - 只在单侧出现的 AP / 小区：随离开锚点距离逐步衰减，低于可用阈值
 *      （Wi-Fi `< -92 dBm`、基站 `< -115 dBm`）自然淡出，对侧反向渐入；
 * 2. **整条路线无锚点**：返回 null，调用方回退 `BLIND`（绝不凭空编造 BSSID / CellIdentity）；
 * 3. 开环路线在首个锚点之前 / 末个锚点之后：按单侧渐入 / 渐出处理。
 */
object EnvPlayback {

    const val WIFI_MIN_RSSI = -92
    const val CELL_MIN_DBM = -115
    /** 单侧锚点信号随距离衰减速率，dB/m。 */
    const val FADE_DB_PER_METER = 0.5
    /** 共有 AP / 小区的最大随机扰动幅度，dB。 */
    const val JITTER_DB = 1.5

    fun hasAnchors(track: Track): Boolean =
        track.points.any { it.env != null && !it.env.isEmpty() }

    fun anchorCount(track: Track): Int =
        track.points.count { it.env != null && !it.env.isEmpty() }

    /**
     * @param distanceMeters 沿路线已行进距离（闭环会自动取模）；也可传 `loopIndex` 对应的总距离。
     * @param jitterSeed 扰动种子（通常传当前时间桶或固定常量，便于测试也便于运行期缓慢变化）。
     * @return 当前应回放的快照；路线没有锚点时返回 null。
     */
    fun resolve(track: Track, distanceMeters: Double, jitterSeed: Long = 0L): EnvAnchor? {
        val pts = track.simulationPoints()
        if (pts.size < 1) return null
        val total = track.lengthMeters()

        // 累积每个点的里程（与 Track.lengthMeters 使用同一套点序列）
        val anchors = ArrayList<PositionedAnchor>()
        var acc = 0.0
        for (i in pts.indices) {
            if (i > 0) acc += com.ghostrun.core.geo.Geo.distanceMeters(pts[i - 1].toGeo(), pts[i].toGeo())
            val env = pts[i].env
            if (env != null && !env.isEmpty()) {
                anchors.add(PositionedAnchor(acc, env))
            }
        }
        if (anchors.isEmpty()) return null
        anchors.sortBy { it.distance }

        val d = if (total <= 0.0) {
            0.0
        } else if (track.loop) {
            val rem = distanceMeters % total
            if (rem < 0.0) rem + total else rem
        } else {
            distanceMeters.coerceIn(0.0, total)
        }

        var base = anchors.distinctBy { (it.distance * 100.0).toLong() }
        if (track.loop && total > 0.0) {
            // 闭环首点会被 simulationPoints 追加到末尾，若末尾只是首点同一份锚点的副本，
            // 先去掉这个重复，否则会把「同一个锚点」误当成前后两个不同锚点做线性插值。
            val head = base.firstOrNull { it.distance <= 0.5 }
            if (head != null) {
                base = base.filterNot { it.distance >= total - 0.5 && it.env == head.env }
            }
            if (base.size == 1) {
                // 全程只有一个锚点：按到锚点的圆周距离衰减，跑远后自然淡出。
                val only = base[0]
                val raw = kotlin.math.abs(d - only.distance)
                val circ = minOf(raw, (total - raw).coerceAtLeast(0.0))
                if (circ <= 1e-6) return only.env
                return fadeFrom(only.env, circ, jitterSeed, d)
            }
            // 多个锚点：按圈长前后各复制一份，0 点附近也能落在「末锚点 → 首锚点」这一段上。
            anchors.clear()
            for (a in base) {
                anchors.add(PositionedAnchor(a.distance - total, a.env))
                anchors.add(a)
                anchors.add(PositionedAnchor(a.distance + total, a.env))
            }
            anchors.sortBy { it.distance }
        } else if (base !== anchors) {
            anchors.clear()
            anchors.addAll(base)
        }

        var prev: PositionedAnchor? = null
        var next: PositionedAnchor? = null
        for (a in anchors) {
            if (a.distance <= d + 1e-6) prev = a
            if (a.distance > d + 1e-6) {
                next = a
                break
            }
        }
        if (prev == null && next == null) return anchors.first().env

        return resolveBetween(prev, next, d, jitterSeed)
    }

    private data class PositionedAnchor(val distance: Double, val env: EnvAnchor)

    private fun resolveBetween(
        prev: PositionedAnchor?,
        next: PositionedAnchor?,
        d: Double,
        seed: Long,
    ): EnvAnchor {
        val a = prev?.env
        val b = next?.env

        // 只在锚点处（或单侧极端）时直接返回最近锚点的规范化结果，避免无意义抖动
        if (a != null && b == null) {
            val distFromA = (d - prev.distance).coerceAtLeast(0.0)
            if (distFromA <= 1e-6) return a
            return fadeFrom(prev.env, distFromA, seed, d)
        }
        if (a == null && b != null) {
            val distToB = (next.distance - d).coerceAtLeast(0.0)
            if (distToB <= 1e-6) return b
            return fadeInTo(b, distToB, seed, d)
        }
        if (a == null && b == null) return EnvAnchor.EMPTY
        val anchorA = a!!
        val anchorB = b!!
        val span = (next.distance - prev.distance)
        val t = if (span <= 1e-6) 0.0 else ((d - prev.distance) / span).coerceIn(0.0, 1.0)

        val outWifis = HashMap<String, EnvWifiAp>()
        val aWifi = anchorA.wifis.associateBy { it.bssid.uppercase() }
        val bWifi = anchorB.wifis.associateBy { it.bssid.uppercase() }
        for ((key, wa) in aWifi) {
            val wb = bWifi[key]
            if (wb != null) {
                val rssi = lerp(wa.rssi, wb.rssi, t) + jitter(key, d, seed)
                if (rssi >= WIFI_MIN_RSSI) {
                    outWifis[key] = wb.copy(
                        ssid = if (t < 0.5) wa.ssid else wb.ssid,
                        bssid = wb.bssid,
                        frequency = if (t < 0.5) wa.frequency else wb.frequency,
                        rssi = rssi.toInt(),
                    )
                }
            } else {
                val rssi = wa.rssi - FADE_DB_PER_METER * (d - prev.distance) + jitter(key, d, seed)
                if (rssi >= WIFI_MIN_RSSI) {
                    outWifis[key] = wa.copy(rssi = rssi.toInt())
                }
            }
        }
        for ((key, wb) in bWifi) {
            if (key in aWifi) continue
            val rssi = wb.rssi - FADE_DB_PER_METER * (next.distance - d) + jitter(key, d, seed)
            if (rssi >= WIFI_MIN_RSSI) {
                outWifis[key] = wb.copy(rssi = rssi.toInt())
            }
        }

        val outCells = HashMap<String, EnvCell>()
        val aCells = anchorA.cells.associateBy { it.matchKey() }
        val bCells = anchorB.cells.associateBy { it.matchKey() }
        for ((key, ca) in aCells) {
            val cb = bCells[key]
            if (cb != null) {
                val dbm = lerp(ca.dbm, cb.dbm, t) + jitter(key, d, seed)
                if (dbm >= CELL_MIN_DBM) {
                    outCells[key] = cb.copy(
                        registered = ca.registered || cb.registered,
                        dbm = dbm.toInt(),
                    )
                }
            } else {
                val dbm = ca.dbm - FADE_DB_PER_METER * (d - prev.distance) + jitter(key, d, seed)
                if (dbm >= CELL_MIN_DBM) {
                    outCells[key] = ca.copy(dbm = dbm.toInt())
                }
            }
        }
        for ((key, cb) in bCells) {
            if (key in aCells) continue
            val dbm = cb.dbm - FADE_DB_PER_METER * (next.distance - d) + jitter(key, d, seed)
            if (dbm >= CELL_MIN_DBM) {
                outCells[key] = cb.copy(dbm = dbm.toInt())
            }
        }

        return EnvAnchor(
            capturedAtMillis = if (t < 0.5) anchorA.capturedAtMillis else anchorB.capturedAtMillis,
            wifis = outWifis.values.toList(),
            cells = outCells.values.toList(),
        ).normalized()
    }

    /** 离开单侧锚点：按距离衰减并最终低于阈值被剔除。 */
    private fun fadeFrom(anchor: EnvAnchor, distFromAnchor: Double, seed: Long, d: Double): EnvAnchor {
        val wifis = anchor.wifis.mapNotNull { w ->
            val rssi = w.rssi - FADE_DB_PER_METER * distFromAnchor + jitter(w.bssid.uppercase(), d, seed)
            if (rssi >= WIFI_MIN_RSSI) w.copy(rssi = rssi.toInt()) else null
        }
        val cells = anchor.cells.mapNotNull { c ->
            val dbm = c.dbm - FADE_DB_PER_METER * distFromAnchor + jitter(c.matchKey(), d, seed)
            if (dbm >= CELL_MIN_DBM) c.copy(dbm = dbm.toInt()) else null
        }
        return EnvAnchor(anchor.capturedAtMillis, wifis, cells).normalized()
    }

    /** 接近单侧锚点（对侧新出现的 AP / 小区反向渐入）。 */
    private fun fadeInTo(anchor: EnvAnchor, distToAnchor: Double, seed: Long, d: Double): EnvAnchor =
        fadeFrom(anchor, distToAnchor, seed, d)

    private fun lerp(a: Int, b: Int, t: Double): Double = a + (b - a) * t

    /**
     * 非周期微小扰动：用 64 位混合哈希代替固定 `sin()` 波形，
     * 对同一 key、同一距离段稳定，换距离段/种子后无规律跳变。
     */
    internal fun jitter(key: String, distance: Double, seed: Long): Double {
        val bucket = (distance / 5.0).toLong()
        var h = seed xor (key.hashCode().toLong() * -0x61c8864680b583ebL) xor (bucket * -0x340d631b7bdddcdbL)
        h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
        h = (h xor (h ushr 27)) * -0x6b2fb644ecceee15L
        h = h xor (h ushr 31)
        val unit = ((h ushr 11).toDouble() / (1L shl 53).toDouble()) // [0, 1)
        return (unit * 2.0 - 1.0) * JITTER_DB
    }
}