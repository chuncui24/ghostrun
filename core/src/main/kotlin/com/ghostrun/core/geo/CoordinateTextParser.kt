package com.ghostrun.core.geo

import java.net.URLDecoder
import java.util.Locale

/**
 * 从剪贴板文本里解析坐标或地图链接。
 *
 * 支持的常见形态：
 * - 纯坐标：`117.0277,36.6676`（经度在前，国内地图习惯）或 `36.6676,117.0277`（纬度在前）
 * - `geo:36.6676,117.0277`（WGS-84，纬度在前）
 * - `amapuri://...lat=36.66&lon=117.02`（GCJ-02）
 * - `baidumap://...location=36.66,117.02`（BD-09）
 * - `qqmap://...coord=36.66,117.02`（GCJ-02）
 * - 任意 URL 查询串：`?lat=..&lng=..` / `?lat=..&lon=..` / `?纬度=..&经度=..`
 *
 * 输出一律 WGS-84（与存储 / 注入一致，AGENTS.md §3.1），并附带一句来源说明。
 */
object CoordinateTextParser {

    data class Parsed(
        val point: GeoPoint,
        /** 给用户看的来源说明，例如「来自高德链接（GCJ-02 → WGS-84）」。 */
        val note: String,
    )

    private val LAT_KEY = Regex("(?i)(?:^|[?&;,\\s])(?:lat|latitude|wlat|纬度)=([-+]?[0-9]+(?:\\.[0-9]+)?)")
    private val LNG_KEY = Regex("(?i)(?:^|[?&;,\\s])(?:lng|lon|long|longitude|wlng|经度)=([-+]?[0-9]+(?:\\.[0-9]+)?)")
    private val LOCATION_PAIR = Regex("(?i)(?:location|coord|center|position)=([-+]?[0-9]+(?:\\.[0-9]+)?)[,，]([-+]?[0-9]+(?:\\.[0-9]+)?)")
    private val GEO_PAIR = Regex("(?i)geo:([-+]?[0-9]+(?:\\.[0-9]+)?)[,，]([-+]?[0-9]+(?:\\.[0-9]+)?)")
    private val PLAIN_PAIR = Regex("([-+]?[0-9]{1,3}(?:\\.[0-9]+)?)\\s*[,，]\\s*([-+]?[0-9]{1,3}(?:\\.[0-9]+)?)")

    fun parse(text: String): Parsed? {
        val raw = text.trim()
        if (raw.isEmpty()) return null
        // URL 里的逗号常被编码成 %2C；+ 号按 URL 语义还原成空格。
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        val lower = decoded.lowercase(Locale.US)

        val source = when {
            lower.contains("baidumap://") || lower.contains("map.baidu.com") -> Source.BD09
            lower.contains("amapuri://") || lower.contains("amap.com") || lower.contains("高德") -> Source.GCJ02
            lower.contains("qqmap://") || lower.contains("map.qq.com") -> Source.GCJ02
            lower.contains("geo:") -> Source.WGS84
            else -> Source.PLAIN
        }

        // 1) 明确的 lat/lng 键值（顺序可信）。
        val latMatch = LAT_KEY.find(decoded)
        val lngMatch = LNG_KEY.find(decoded)
        if (latMatch != null && lngMatch != null) {
            val lat = latMatch.groupValues[1].toDoubleOrNull() ?: return null
            val lng = lngMatch.groupValues[1].toDoubleOrNull() ?: return null
            return build(lat, lng, source)
        }

        // 2) 成对参数：location / coord / center / position（多数为 lat,lng，但高德 position=lng,lat）。
        LOCATION_PAIR.find(decoded)?.let { m ->
            val a = m.groupValues[1].toDoubleOrNull() ?: return null
            val b = m.groupValues[2].toDoubleOrNull() ?: return null
            val resolvedSource = if (source == Source.PLAIN) Source.GCJ02 else source
            return if (kotlin.math.abs(a) > 90.0 && kotlin.math.abs(b) <= 90.0) {
                build(lat = b, lng = a, source = resolvedSource, noteSuffix = "（经度在前，已按 lng,lat 解析）")
            } else {
                build(lat = a, lng = b, source = resolvedSource)
            }
        }

        // 3) geo:lat,lng（WGS-84，纬度在前）。
        GEO_PAIR.find(decoded)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull() ?: return null
            val lng = m.groupValues[2].toDoubleOrNull() ?: return null
            return build(lat, lng, Source.WGS84)
        }

        // 4) 纯数字对：第一项 >90 一定是经度；否则按「纬度,经度」处理（与搜索框原行为一致）。
        PLAIN_PAIR.find(decoded)?.let { m ->
            val a = m.groupValues[1].toDoubleOrNull() ?: return null
            val b = m.groupValues[2].toDoubleOrNull() ?: return null
            return if (kotlin.math.abs(a) > 90.0 && kotlin.math.abs(b) <= 90.0) {
                build(lat = b, lng = a, source = source, noteSuffix = "（经度在前，已按 lng,lat 解析）")
            } else {
                build(lat = a, lng = b, source = source)
            }
        }
        return null
    }

    private fun build(
        lat: Double,
        lng: Double,
        source: Source,
        noteSuffix: String = "",
    ): Parsed? {
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        val point = when (source) {
            Source.WGS84 -> GeoPoint(lat, lng)
            Source.GCJ02 -> CoordTransform.gcj02ToWgs84(GeoPoint(lat, lng))
            Source.BD09 -> CoordTransform.bd09ToWgs84(GeoPoint(lat, lng))
            Source.PLAIN -> GeoPoint(lat, lng)
        }
        val note = when (source) {
            Source.WGS84 -> "坐标已解析（WGS-84）"
            Source.GCJ02 -> "来自高德/腾讯系链接（GCJ-02 已转 WGS-84）"
            Source.BD09 -> "来自百度系链接（BD-09 已转 WGS-84）"
            Source.PLAIN -> "坐标已解析"
        } + noteSuffix
        return Parsed(point, note)
    }

    private enum class Source { WGS84, GCJ02, BD09, PLAIN }
}
