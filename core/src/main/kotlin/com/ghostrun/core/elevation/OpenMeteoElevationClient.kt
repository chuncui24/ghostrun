package com.ghostrun.core.elevation

import com.ghostrun.core.geo.GeoPoint
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 免 Key 的 Open-Meteo Elevation API 客户端。
 *
 * - 纯 JVM：`HttpURLConnection` + `org.json`，core 模块可直接跑单测；
 *   app 侧 exclude 掉 `org.json:json`，用 Android 平台自带的同名类。
 * - 单次请求最多 [MAX_COORDINATES_PER_REQUEST] 个坐标，超了自动分批，
 *   按原顺序拼回一整条海拔序列。
 * - **任何异常（网络、超时、HTTP 非 200、JSON 畸形、数组长度对不上、值为 null）
 *   都返回 null，绝不抛给上层** —— 上层据此回退到 `baseAltitudeMeters` 平海拔。
 * - 不需要任何 Key / 密钥；带可识别 User-Agent 方便对方排查滥用。
 */
object OpenMeteoElevationClient {

    /** Open-Meteo 单次请求的坐标上限。 */
    const val MAX_COORDINATES_PER_REQUEST: Int = 100

    /** 连接 / 读取超时，毫秒。离线时最多卡这么久就回退平海拔。 */
    const val TIMEOUT_MILLIS: Int = 8_000

    private const val ENDPOINT = "https://api.open-meteo.com/v1/elevation"
    private const val USER_AGENT = "GhostRun/1.0 (elevation-profile; open-meteo; no-key)"

    /**
     * 拉取一串坐标的海拔（米），顺序与入参一致。
     *
     * @return 失败（任何原因）时返回 null；空入参也返回 null（没有可查的坐标）。
     */
    fun fetchElevations(points: List<GeoPoint>): List<Double>? = fetchElevations(points, ::httpGet)

    /**
     * 拉取海拔并直接建成 [ElevationProfile]。
     *
     * @return 失败时返回 null，上层继续用平海拔。
     */
    fun fetchProfile(points: List<GeoPoint>): ElevationProfile? {
        val elevations = fetchElevations(points) ?: return null
        return ElevationProfile.of(elevations)
    }

    /**
     * 可注入请求实现的版本，仅供单测使用（避免真联网）。
     *
     * [request] 返回响应体；返回 null 表示这次请求失败（HTTP 非 200 等）。
     */
    internal fun fetchElevations(points: List<GeoPoint>, request: (String) -> String?): List<Double>? {
        if (points.isEmpty()) return null
        // 坐标里有 NaN / Infinity 时 URL 会带上 "NaN"，直接判定失败，不去打扰服务端
        if (points.any { !it.lat.isFinite() || !it.lng.isFinite() }) return null
        return try {
            val elevations = ArrayList<Double>(points.size)
            for (chunk in points.chunked(MAX_COORDINATES_PER_REQUEST)) {
                val body = request(buildRequestUrl(chunk)) ?: return null
                val values = parseElevations(body, chunk.size) ?: return null
                elevations.addAll(values)
            }
            if (elevations.size == points.size) elevations else null
        } catch (t: Throwable) {
            null
        }
    }

    /** 拼一次请求的 URL：坐标用逗号分隔，固定 6 位小数（约 0.1 m），强制 Locale.US。 */
    internal fun buildRequestUrl(chunk: List<GeoPoint>): String {
        val latitudes = chunk.joinToString(",") { formatCoordinate(it.lat) }
        val longitudes = chunk.joinToString(",") { formatCoordinate(it.lng) }
        return "$ENDPOINT?latitude=$latitudes&longitude=$longitudes"
    }

    /**
     * 解析 `{"elevation":[...]}`。
     *
     * 缺字段、长度与请求坐标数不一致、元素为 null / 非数字 / 非有限值，一律返回 null：
     * 剖面必须和采样点一一对应，错位比没有更糟。
     */
    internal fun parseElevations(body: String, expectedCount: Int): List<Double>? {
        if (expectedCount <= 0) return null
        return try {
            val array = JSONObject(body).optJSONArray("elevation") ?: return null
            if (array.length() != expectedCount) return null
            val out = ArrayList<Double>(expectedCount)
            for (i in 0 until expectedCount) {
                if (array.isNull(i)) return null
                val value = array.getDouble(i)
                if (!value.isFinite()) return null
                out.add(value)
            }
            out
        } catch (t: Throwable) {
            null
        }
    }

    /** 真联网：GET 一次，HTTP 200 才返回响应体，其余（含超时、异常）返回 null。 */
    private fun httpGet(url: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MILLIS
                readTimeout = TIMEOUT_MILLIS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection?.disconnect()
        }
    }

    private fun formatCoordinate(value: Double): String = String.format(Locale.US, "%.6f", value)
}
