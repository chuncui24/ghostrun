package com.ghostrun.app.ui.map

import com.ghostrun.core.geo.GeoPoint
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Photon（komoot）免 Key 地理编码兜底。
 *
 * 为什么需要：地址搜索一直依赖高德 JS API（`AMap.PlaceSearch` / `Geocoder`），
 * 一旦 Key 失效、配额用尽或地图页没打开，搜索就完全不可用。Photon 是基于
 * OpenStreetMap 的公开服务，无需 Key，用来在**高德引擎失败时**补一条结果，
 * 而不是替代高德（高德对国内 POI 的覆盖仍然更好）。
 *
 * 坐标约定：Photon 返回 GeoJSON 的 `[lon, lat]`，即 **WGS-84**，
 * 与仓库「存储/注入用 WGS-84」一致，不需要 `CoordTransform`。
 *
 * 任何失败（网络、超时、HTTP 非 2xx、JSON 畸形）都抛给调用方，
 * 由 [com.ghostrun.app.ui.miuix.LocationSearchHelper] 决定是回原错误还是提示网络问题。
 */
internal object PhotonGeocoder {

    private const val ENDPOINT = "https://photon.komoot.io/api/"
    private const val TIMEOUT_MS = 8_000
    private const val LIMIT = 6
    private const val USER_AGENT = "GhostRun/1.0 (place-search-fallback; photon; no-key)"

    /** 一条地理编码结果，`point` 为 WGS-84。 */
    data class Place(
        val name: String,
        val address: String,
        val point: GeoPoint,
    )

    /** 同步查询（必须在后台线程调用）。网络失败抛异常，查不到返回空列表。 */
    fun searchPlaces(query: String, limit: Int = LIMIT): List<Place> {
        val body = httpGet(buildUrl(query, limit))
        return parse(body, limit)
    }

    /** `?q=...&limit=6`，固定 Locale 无关的 URL 编码。 */
    internal fun buildUrl(query: String, limit: Int = LIMIT): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return "$ENDPOINT?q=$encoded&limit=$limit"
    }

    /**
     * 解析 Photon 的 GeoJSON。
     *
     * 只取 `Point` 几何；name 依次回退 name → street → city → district → country，
     * 都为空时给「未命名地点」，避免列表里出现空行。
     */
    internal fun parse(body: String, limit: Int = LIMIT): List<Place> {
        val root = JSONObject(body)
        val features = root.optJSONArray("features") ?: return emptyList()
        val out = ArrayList<Place>(minOf(features.length(), limit))
        for (i in 0 until features.length()) {
            if (out.size >= limit) break
            val feature = features.optJSONObject(i) ?: continue
            val coordinates = feature.optJSONObject("geometry")
                ?.optJSONArray("coordinates")
                ?: continue
            if (coordinates.length() < 2) continue
            val lng = coordinates.optDouble(0, Double.NaN)
            val lat = coordinates.optDouble(1, Double.NaN)
            if (!lat.isFinite() || !lng.isFinite()) continue

            val props = feature.optJSONObject("properties") ?: JSONObject()
            val name = sequenceOf("name", "street", "city", "district", "country")
                .map { props.optString(it).trim() }
                .firstOrNull { it.isNotEmpty() }
                ?: "未命名地点"
            val address = buildList {
                for (key in listOf("street", "district", "city", "county", "state", "country")) {
                    val value = props.optString(key).trim()
                    if (value.isNotEmpty() && !name.contains(value)) add(value)
                }
            }.joinToString(" ")
            out.add(Place(name, address, GeoPoint(lat, lng)))
        }
        return out
    }

    private fun httpGet(url: String): String {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection?.disconnect()
        }
    }
}
