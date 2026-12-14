package com.ghostrun.app.data

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * 路线「贴路」：把手工描的点吸附到真实道路（OSRM，免 Key）。
 *
 * 为什么需要：手动点出来的路线是折线，跑起来会穿楼、穿河。这里把路线抽稀成
 * 一串**沿里程等距**的途经点，交给 OSRM 的 `/route` 接口按真实路网重新连一次，
 * 返回的 `overview=full` 几何就是沿路的折线（几百个点）。
 *
 * 取点密度是贴路质量的决定因素（issue: 贴路后路线被改写、里程从 10.3km 涨到 18.5km）：
 * 原来的做法是把整条路线压成 23 个点，平均 450m 才有一个途经点，OSRM 在这两点之间
 * **按最短路**重新选路，路口一多就会绕出去、甚至反向兜回来，整条路线被改写。
 * 现在按 [TARGET_STEP_METERS] 取点（10km 级别约 200 个），相邻途经点之间没有
 * 抄近路的空间，几何自然贴着原路线走。OSRM 单次请求有坐标数上限，所以按
 * [MAX_COORDS_PER_REQUEST] 分批请求、相邻批次共用 1 个点，再把几何首尾拼起来。
 *
 * 兜底与守卫：
 * - 首选 FOSSGIS 的 `routed-foot`（`foot` 画像，跑步/步行最贴合操场外的道路）；
 * - 失败再退 OSRM 官方 demo 的 `driving`（覆盖更广，但会绕单行线）；
 * - 结果长度必须落在原路线的 [MIN_LENGTH_RATIO]~[MAX_LENGTH_RATIO] 之间，
 *   超出即视为「路网不认这条路线」，宁可原样不动也不把用户的路线改坏。
 *
 * 坐标：OSRM 返回 `[lon, lat]` 的 WGS-84，与仓库路线的存储/注入坐标一致，
 * 不需要 `CoordTransform`（AGENTS.md §3.1）。
 */
object RoadSnapper {

    private const val TAG = "GhostRunRoadSnap"

    /** 单次请求的坐标数上限：OSRM demo 对 `/route` 的坐标数量有硬限制。 */
    private const val MAX_COORDS_PER_REQUEST = 100

    /** 抽稀后的途经点上限：10km 级别约 2 次请求。 */
    private const val MAX_POINTS = 200

    /** 目标间距（米）：越密越贴原线，越稀越容易被 OSRM「抄近路」改写。 */
    private const val TARGET_STEP_METERS = 50.0

    private const val TIMEOUT_MS = 10_000

    /** 批次之间的间隔：FOSSGIS 是公益服务，连发请求容易被限流。 */
    private const val BATCH_PAUSE_MS = 200L

    /**
     * 贴路结果与原路线的长度比容忍区间。
     *
     * 贴路只应把折线吸附到路网，不应该显著改变里程：超出这个区间说明路网绕行严重
     * （跨河/跨快速路无就近通道、画到了没有路的地方），此时保留原路线比改坏更安全。
     */
    private const val MIN_LENGTH_RATIO = 0.75
    private const val MAX_LENGTH_RATIO = 1.35

    private val ENDPOINTS = listOf(
        "https://routing.openstreetmap.de/routed-foot/route/v1/foot/",
        "https://router.project-osrm.org/route/v1/driving/",
    )

    // 线程与主线程 Handler 都用 lazy：纯几何函数（取点/分批/长度守卫/解析）在
    // JVM 单测里可以脱离 Android 运行时直接调，不会在类初始化时碰 Looper。
    private val executor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "GhostRunRoadSnap").apply { isDaemon = true }
        }
    }

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /** 贴路结果：沿路几何 + 路网里程（米）。 */
    data class Snapped(val points: List<GeoPoint>, val distanceMeters: Double)

    /**
     * 异步贴路。
     *
     * @param onResult 成功回调 [Snapped]；失败回调 null + 可直接展示的错误文案
     *   （含「偏差过大已保留原路线」）。回调都在主线程。
     */
    fun snap(track: Track, onResult: (Snapped?, String?) -> Unit) {
        val trace = pickTrace(track)
        if (trace.size < 2) {
            mainHandler.post { onResult(null, "路线点太少，无法贴路") }
            return
        }
        val originalMeters = track.lengthMeters()
        executor.execute {
            var lastError: String? = null
            var rejected: String? = null
            for (base in ENDPOINTS) {
                val geometry = try {
                    requestRoute(base, trace)
                } catch (t: Throwable) {
                    lastError = t.message ?: t.javaClass.simpleName
                    Log.w(TAG, "snap failed: $base (${t.message})")
                    null
                }
                if (geometry == null) continue
                val snappedMeters = polylineLength(geometry)
                if (!lengthAcceptable(originalMeters, snappedMeters)) {
                    rejected = String.format(
                        Locale.US,
                        "贴路结果偏差过大（%.1f km → %.1f km），已保留原路线",
                        originalMeters / 1000.0,
                        snappedMeters / 1000.0,
                    )
                    Log.w(TAG, "snap rejected: $base ratio=${snappedMeters / originalMeters}")
                    continue
                }
                mainHandler.post { onResult(Snapped(geometry, snappedMeters), null) }
                return@execute
            }
            val reason = lastError ?: "道路服务没有返回可用路线"
            mainHandler.post { onResult(null, rejected ?: "贴路失败：$reason") }
        }
    }

    /**
     * 按里程等距取途经点：首末点必保留，间距不小于 [TARGET_STEP_METERS]，
     * 总数不超过 [MAX_POINTS]（超长路线按比例放大间距）。
     *
     * 闭环路线走 `simulationPoints()`（末尾已补回首点），贴路结果自然也是闭环。
     */
    fun pickTrace(track: Track): List<GeoPoint> {
        val points = track.simulationPoints().map { it.toGeo() }
        if (points.size <= 2) return points
        val total = polylineLength(points)
        if (total <= 0.0) return listOf(points.first(), points.last())

        // 路线短就按 50m 取；长到 50m 会超过 200 个点时，按实际长度摊开。
        val step = max(TARGET_STEP_METERS, total / (MAX_POINTS - 1))
        val out = ArrayList<GeoPoint>(min(MAX_POINTS, points.size))
        out.add(points.first())
        var travelled = 0.0
        var next = step
        for (i in 1 until points.size) {
            travelled += Geo.distanceMeters(points[i - 1], points[i])
            while (travelled >= next && out.size < MAX_POINTS - 1) {
                if (out.last() != points[i]) out.add(points[i])
                next += step
            }
        }
        if (out.last() != points.last()) out.add(points.last())
        return out
    }

    /** 把途经点按 [MAX_COORDS_PER_REQUEST] 分批；相邻批次共享 1 个点，几何才能接上。 */
    fun chunkTrace(points: List<GeoPoint>): List<List<GeoPoint>> {
        if (points.size <= MAX_COORDS_PER_REQUEST) return listOf(points)
        val out = ArrayList<List<GeoPoint>>()
        var start = 0
        while (start < points.lastIndex) {
            val end = min(start + MAX_COORDS_PER_REQUEST, points.size)
            out.add(points.subList(start, end))
            if (end == points.size) break
            start = end - 1
        }
        return out
    }

    /** 贴路结果是否可接受：长度比落在容忍区间内。原路线长度为 0 时不做限制。 */
    fun lengthAcceptable(originalMeters: Double, snappedMeters: Double): Boolean {
        if (originalMeters <= 0.0 || snappedMeters <= 0.0) return false
        val ratio = snappedMeters / originalMeters
        return ratio in MIN_LENGTH_RATIO..MAX_LENGTH_RATIO
    }

    /** 折线总长（米）。 */
    fun polylineLength(points: List<GeoPoint>): Double {
        var sum = 0.0
        for (i in 1 until points.size) sum += Geo.distanceMeters(points[i - 1], points[i])
        return sum
    }

    /** 分批请求并拼接几何；任一批失败即整体失败（不拿半条路线冒充结果）。 */
    private fun requestRoute(base: String, trace: List<GeoPoint>): List<GeoPoint>? {
        val chunks = chunkTrace(trace)
        val out = ArrayList<GeoPoint>()
        for ((index, chunk) in chunks.withIndex()) {
            if (index > 0) Thread.sleep(BATCH_PAUSE_MS)
            val parsed = parse(httpGet(buildUrl(base, chunk))) ?: return null
            for (point in parsed.points) {
                if (out.isEmpty() || out.last() != point) out.add(point)
            }
        }
        return if (out.size >= 2) out else null
    }

    fun buildUrl(base: String, waypoints: List<GeoPoint>): String {
        val coordinates = waypoints.joinToString(";") {
            String.format(Locale.US, "%.6f,%.6f", it.lng, it.lat)
        }
        return base + coordinates + "?overview=full&geometries=geojson&steps=false"
    }

    /** 解析 OSRM 响应；`code != Ok`、几何为空、坐标非有限值都返回 null。 */
    internal fun parse(body: String): Snapped? {
        return try {
            val root = JSONObject(body)
            if (root.optString("code") != "Ok") return null
            val routes = root.optJSONArray("routes") ?: return null
            if (routes.length() == 0) return null
            val route = routes.optJSONObject(0) ?: return null
            val coordinates = route.optJSONObject("geometry")?.optJSONArray("coordinates")
                ?: return null
            val out = ArrayList<GeoPoint>(coordinates.length())
            for (i in 0 until coordinates.length()) {
                val pair = coordinates.optJSONArray(i) ?: continue
                val lng = pair.optDouble(0, Double.NaN)
                val lat = pair.optDouble(1, Double.NaN)
                if (!lat.isFinite() || !lng.isFinite()) continue
                out.add(GeoPoint(lat, lng))
            }
            if (out.size < 2) null else Snapped(out, route.optDouble("distance", 0.0))
        } catch (t: Throwable) {
            Log.w(TAG, "parse failed: ${t.message}")
            null
        }
    }

    private fun httpGet(url: String): String {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "GhostRun/1.0 (road-snap; osrm; no-key)")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection?.disconnect()
        }
    }
}
