package com.ghostrun.app.ui.miuix

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.amap.api.services.geocoder.GeocodeAddress
import com.amap.api.services.geocoder.GeocodeQuery
import com.amap.api.services.geocoder.GeocodeResult
import com.amap.api.services.geocoder.GeocodeSearch
import com.amap.api.services.geocoder.RegeocodeResult
import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.GeoPoint

/**
 * 地理编码与模糊地点搜索辅助类。
 * 支持用户输入地名关键字或经纬度坐标，定位到目标区域。
 *
 * 两个约束：
 * 1. **回调一定在主线程**。高德的 `OnGeocodeSearchListener` 在它自己的线程上回调，
 *    调用方（编辑页）直接在回调里写 Compose 的 `mutableStateOf`，属于跨线程写快照状态。
 * 2. **复用同一个 GeocodeSearch 实例**。之前每次搜索都 new 一个，监听器也各挂一份。
 */
object LocationSearchHelper {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var geocodeSearch: GeocodeSearch? = null
    private var boundContext: Context? = null
    private var pendingCallback: ((GeoPoint?, String?) -> Unit)? = null

    fun search(context: Context, queryStr: String, onResult: (GeoPoint?, String?) -> Unit) {
        val trimmed = queryStr.trim()
        if (trimmed.isEmpty()) return

        // 1. 优先解析经纬度格式，如 "39.9087, 116.3975" 或 "39.9087 116.3975"
        val coordParts = trimmed.split(Regex("[,，\\s]+"))
        if (coordParts.size == 2) {
            val lat = coordParts[0].toDoubleOrNull()
            val lng = coordParts[1].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                mainHandler.post { onResult(GeoPoint(lat, lng), "定位到坐标 ($lat, $lng)") }
                return
            }
        }

        // 2. 高德地理编码搜索地名
        val app = context.applicationContext
        try {
            if (geocodeSearch == null || boundContext !== app) {
                geocodeSearch = GeocodeSearch(app).apply {
                    setOnGeocodeSearchListener(object : GeocodeSearch.OnGeocodeSearchListener {
                        override fun onGeocodeSearched(result: GeocodeResult?, rCode: Int) {
                            val cb = pendingCallback ?: return
                            pendingCallback = null
                            if (rCode == 1000 && result?.geocodeAddressList?.isNotEmpty() == true) {
                                val address: GeocodeAddress = result.geocodeAddressList[0]
                                val latLon = address.latLonPoint
                                val wgs = CoordTransform.gcj02ToWgs84(
                                    GeoPoint(latLon.latitude, latLon.longitude),
                                )
                                val note = address.formatAddress ?: ""
                                mainHandler.post { cb(wgs, note) }
                            } else {
                                mainHandler.post { cb(null, "未找到相关地点 (错误码 $rCode)") }
                            }
                        }

                        override fun onRegeocodeSearched(result: RegeocodeResult?, rCode: Int) {}
                    })
                }
                boundContext = app
            }
            pendingCallback = onResult
            geocodeSearch!!.getFromLocationNameAsyn(GeocodeQuery(trimmed, ""))
        } catch (t: Throwable) {
            pendingCallback = null
            mainHandler.post { onResult(null, "搜索失败: ${t.message}") }
        }
    }
}
