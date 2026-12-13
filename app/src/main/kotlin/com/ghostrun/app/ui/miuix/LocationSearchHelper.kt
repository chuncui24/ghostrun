package com.ghostrun.app.ui.miuix

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.ghostrun.app.ui.map.MapPlaceResult
import com.ghostrun.app.ui.map.MapSearchBus
import com.ghostrun.app.ui.map.PhotonGeocoder
import com.ghostrun.core.geo.CoordinateTextParser
import com.ghostrun.core.geo.GeoPoint
import java.util.concurrent.Executors

/**
 * 地理编码辅助类。
 *
 * 主路径仍然是高德 JS API（`AMap.Geocoder` / `AMap.PlaceSearch`），与地图共用同一个 Web Key；
 * 但地图没打开、Key 失效或引擎报错时，不再只回一句「地图未就绪」，
 * 而是回落 [PhotonGeocoder]（OSM 系免 Key 服务）拿一条兜底结果。
 * 这样地址搜索在**断 Key / 地图页未打开**时依然可用，只是国内 POI 覆盖不如高德。
 */
object LocationSearchHelper {

    private const val TAG = "GhostRunSearch"

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Photon 是阻塞网络请求，统一丢到单线程执行器，避免占用主线程 / 并发打爆服务。 */
    private val fallbackExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GhostRunPhotonSearch").apply { isDaemon = true }
    }

    @Suppress("UNUSED_PARAMETER")
    fun search(context: Context, queryStr: String, onResult: (GeoPoint?, String?) -> Unit) {
        val trimmed = queryStr.trim()
        if (trimmed.isEmpty()) return

        // 优先解析坐标 / 地图链接（支持 geo:、高德、百度、腾讯链接与 lng,lat 反序）。
        CoordinateTextParser.parse(trimmed)?.let { parsed ->
            mainHandler.post { onResult(parsed.point, parsed.note) }
            return
        }

        if (MapSearchBus.search(trimmed) { point, note ->
                if (point != null) {
                    mainHandler.post { onResult(point, note) }
                } else {
                    // 高德引擎失败（Key 失效 / 超时 / 地图已销毁）→ Photon 兜底一条。
                    searchPhotonPoint(trimmed, note, onResult)
                }
            }
        ) {
            return
        }

        searchPhotonPoint(trimmed, null, onResult)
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

        // 坐标 / 地图链接优先：直接回一条结果，不再走高德地理编码。
        CoordinateTextParser.parse(trimmed)?.let { parsed ->
            mainHandler.post {
                onResult(
                    listOf(
                        MapPlaceResult(
                            name = "坐标 (${fmt(parsed.point.lat)}, ${fmt(parsed.point.lng)})",
                            address = parsed.note,
                            point = parsed.point,
                        ),
                    ),
                    null,
                )
            }
            return
        }

        if (MapSearchBus.searchPlaces(trimmed) { results, error ->
                // 高德没结果 / 引擎报错时再问一次 Photon；两边都没结果才回空列表。
                if (results.isNullOrEmpty()) {
                    searchPhotonPlaces(trimmed, error, onResult)
                } else {
                    mainHandler.post { onResult(results, error) }
                }
            }
        ) {
            return
        }

        // 地图还没注册 PlaceSearch（没打开过地图页）时同样走 Photon。
        searchPhotonPlaces(trimmed, null, onResult)
    }

    /** Photon 单点兜底：取第一条结果；失败时把高德原始错误透传出去。 */
    private fun searchPhotonPoint(
        query: String,
        busError: String?,
        onResult: (GeoPoint?, String?) -> Unit,
    ) {
        fallbackExecutor.execute {
            val places = runCatching { PhotonGeocoder.searchPlaces(query) }
                .onFailure { Log.w(TAG, "photon search failed: ${it.message}") }
                .getOrNull()
            mainHandler.post {
                val first = places?.firstOrNull()
                when {
                    first != null -> onResult(first.point, first.name)
                    places == null -> onResult(null, busError ?: "搜索失败，请检查网络后重试")
                    else -> onResult(null, "没有找到匹配的地点")
                }
            }
        }
    }

    /** Photon 多点兜底：高德失败或空结果时使用，返回 WGS-84 坐标。 */
    private fun searchPhotonPlaces(
        query: String,
        busError: String?,
        onResult: (List<MapPlaceResult>?, String?) -> Unit,
    ) {
        fallbackExecutor.execute {
            val places = runCatching { PhotonGeocoder.searchPlaces(query) }
                .onFailure { Log.w(TAG, "photon searchPlaces failed: ${it.message}") }
                .getOrNull()
            mainHandler.post {
                when {
                    places == null -> onResult(null, busError ?: "搜索失败，请检查网络后重试")
                    places.isEmpty() -> onResult(emptyList(), null)
                    else -> onResult(
                        places.map {
                            MapPlaceResult(name = it.name, address = it.address, point = it.point)
                        },
                        null,
                    )
                }
            }
        }
    }

    private fun fmt(value: Double): String =
        String.format(java.util.Locale.US, "%.6f", value)
}
