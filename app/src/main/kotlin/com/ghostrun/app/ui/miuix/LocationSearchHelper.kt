package com.ghostrun.app.ui.miuix

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.ghostrun.app.ui.map.MapPlaceResult
import com.ghostrun.app.ui.map.MapSearchBus
import com.ghostrun.core.geo.GeoPoint

/**
 * 地理编码辅助类。
 *
 * 地图迁移到 WebView 后，地址搜索只走高德 JS API 的 `AMap.Geocoder`，
 * 与地图共用同一个 Web Key。没有地图页时给出明确提示，不再额外维护
 * 一套 Web 服务 Key。
 */
object LocationSearchHelper {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Suppress("UNUSED_PARAMETER")
    fun search(context: Context, queryStr: String, onResult: (GeoPoint?, String?) -> Unit) {
        val trimmed = queryStr.trim()
        if (trimmed.isEmpty()) return

        // 优先解析经纬度格式，如 "39.9087, 116.3975" 或 "39.9087 116.3975"
        val coordParts = trimmed.split(Regex("[,，\\s]+"))
        if (coordParts.size == 2) {
            val lat = coordParts[0].toDoubleOrNull()
            val lng = coordParts[1].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                mainHandler.post { onResult(GeoPoint(lat, lng), "定位到坐标 ($lat, $lng)") }
                return
            }
        }

        if (MapSearchBus.search(trimmed) { point, note ->
                mainHandler.post { onResult(point, note) }
            }
        ) {
            return
        }

        mainHandler.post {
            onResult(null, "地图未就绪，请先打开地图页再搜索")
        }
    }

    /** 地点搜索：返回多条结果，供各主题的搜索结果弹窗展示。 */
    @Suppress("UNUSED_PARAMETER")
    fun searchPlaces(
        context: Context,
        queryStr: String,
        onResult: (List<MapPlaceResult>?, String?) -> Unit,
    ) {
        val trimmed = queryStr.trim()
        if (trimmed.isEmpty()) return

        val coordParts = trimmed.split(Regex("[,，\\s]+"))
        if (coordParts.size == 2) {
            val lat = coordParts[0].toDoubleOrNull()
            val lng = coordParts[1].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                mainHandler.post {
                    onResult(
                        listOf(
                            MapPlaceResult(
                                name = "坐标 ($lat, $lng)",
                                address = "直接输入坐标",
                                point = GeoPoint(lat, lng),
                            ),
                        ),
                        null,
                    )
                }
                return
            }
        }

        if (MapSearchBus.searchPlaces(trimmed) { results, error ->
                mainHandler.post { onResult(results, error) }
            }
        ) {
            return
        }

        // 旧路径兜底：地图还没注册 PlaceSearch 时，至少保留单点地理编码。
        if (MapSearchBus.search(trimmed) { point, note ->
                mainHandler.post {
                    if (point != null) {
                        onResult(
                            listOf(
                                MapPlaceResult(
                                    name = note ?: "搜索结果",
                                    address = "",
                                    point = point,
                                ),
                            ),
                            null,
                        )
                    } else {
                        onResult(null, note)
                    }
                }
            }
        ) {
            return
        }

        mainHandler.post {
            onResult(null, "地图未就绪，请先打开地图页再搜索")
        }
    }
}
