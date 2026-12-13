package com.ghostrun.app.data

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * 路线「贴路」：把手工描的点吸附到真实道路（OSRM，免 Key）。
 *
 * 为什么需要：手动点出来的路线是折线，跑起来会穿楼、穿河。这里把路线抽稀成
 * 不超过 [MAX_WAYPOINTS] 个途经点，交给 OSRM 的 `/route` 接口按真实路网重新连
 * 一次，返回的 `overview=full` 几何就是沿路的折线（几百个点）。
 *
 * 服务选择：
 * - 首选 FOSSGIS 的 `routed-foot`（`foot` 画像，跑步/步行最贴合操场外的道路）；
 * - 失败再退 OSRM 官方 demo 的 `driving`（覆盖更广，但会绕单行线）。
 * 两者都不需要 Key；调用只在用户主动点「贴路」时发生，不做后台预热。
 *
 * 坐标：OSRM 返回 `[lon, lat]` 的 WGS-84，与仓库路线的存储/注入坐标一致，
 * 不需要 `CoordTransform`（AGENTS.md §3.1）。
 */
object RoadSnapper {

    private const val TAG = "GhostRunRoadSnap"

    /** 途经点上限：OSRM demo 对坐标数量有限制，23 个足够表达一条几公里的路线。 */
    private const val MAX_WAYPOINTS = 23

    private const val TIMEOUT_MS = 10_000

    private val ENDPOINTS = listOf(
        "https://routing.openstreetmap.de/routed-foot/route/v1/foot/",
        "https://router.project-osrm.org/route/v1/driving/",
    )

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "GhostRunRoadSnap").apply { isDaemon = true }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 贴路结果：沿路几何 + 路网里程（米）。 */
    data class Snapped(val points: List<GeoPoint>, val distanceMeters: Double)

    /**
     * 异步贴路。
     *
     * @param onResult 成功回调 [Snapped]；失败回调 null + 可直接展示的错误文案。
     *   回调都在主线程。
     */
    fun snap(track: Track, onResult: (Snapped?, String?) -> Unit) {
        val waypoints = pickWaypoints(track)
        if (waypoints.size < 2) {
            mainHandler.post { onResult(null, "路线点太少，无法贴路") }
            return
        }
        executor.execute {
            var lastError = "道路服务不可用"
            for (base in ENDPOINTS) {
                try {
                    val body = httpGet(buildUrl(base, waypoints))
                    val parsed = parse(body)
                    if (parsed != null) {
                        mainHandler.post { onResult(parsed, null) }
                        return@execute
                    }
                    lastError = "道路服务没有返回可用路线"
                } catch (t: Throwable) {
                    lastError = t.message ?: t.javaClass.simpleName
                    Log.w(TAG, "snap failed: $base (${t.message})")
                }
            }
            mainHandler.post { onResult(null, "贴路失败：$lastError") }
        }
    }

    /**
     * 抽稀途经点：闭环路线带上首点（`simulationPoints()` 已闭合），
     * 点数超过上限时按等距抽样，首末点必保留。
     */
    fun pickWaypoints(track: Track): List<GeoPoint> {
        val points = track.simulationPoints().map { it.toGeo() }
        if (points.size <= MAX_WAYPOINTS) return points
        val step = (points.size - 1).toDouble() / (MAX_WAYPOINTS - 1).toDouble()
        val out = ArrayList<GeoPoint>(MAX_WAYPOINTS)
        for (i in 0 until MAX_WAYPOINTS) {
            val index = (i * step).roundToInt().coerceIn(0, points.lastIndex)
            val point = points[index]
            if (out.isEmpty() || out.last() != point) out.add(point)
        }
        return out
    }

    internal fun buildUrl(base: String, waypoints: List<GeoPoint>): String {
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
