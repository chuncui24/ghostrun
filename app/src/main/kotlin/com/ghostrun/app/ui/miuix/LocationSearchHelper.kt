package com.ghostrun.app.ui.miuix

import android.content.Context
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
 */
object LocationSearchHelper {

    fun search(context: Context, queryStr: String, onResult: (GeoPoint?, String?) -> Unit) {
        val trimmed = queryStr.trim()
        if (trimmed.isEmpty()) return

        // 1. 优先解析经纬度格式，如 "39.9087, 116.3975" 或 "39.9087 116.3975"
        val coordParts = trimmed.split(Regex("[,，\\s]+"))
        if (coordParts.size == 2) {
            val lat = coordParts[0].toDoubleOrNull()
            val lng = coordParts[1].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                onResult(GeoPoint(lat, lng), "定位到坐标 ($lat, $lng)")
                return
            }
        }

        // 2. 高德地理编码搜索地名
        try {
            val geocoder = GeocodeSearch(context.applicationContext)
            geocoder.setOnGeocodeSearchListener(object : GeocodeSearch.OnGeocodeSearchListener {
                override fun onGeocodeSearched(result: GeocodeResult?, rCode: Int) {
                    if (rCode == 1000 && result?.geocodeAddressList?.isNotEmpty() == true) {
                        val address: GeocodeAddress = result.geocodeAddressList[0]
                        val latLon = address.latLonPoint
                        val wgs = CoordTransform.gcj02ToWgs84(GeoPoint(latLon.latitude, latLon.longitude))
                        onResult(wgs, address.formatAddress ?: trimmed)
                    } else {
                        onResult(null, "未找到相关地点 (错误码 $rCode)")
                    }
                }

                override fun onRegeocodeSearched(result: RegeocodeResult?, rCode: Int) {}
            })
            val query = GeocodeQuery(trimmed, "")
            geocoder.getFromLocationNameAsyn(query)
        } catch (t: Throwable) {
            onResult(null, "搜索失败: ${t.message}")
        }
    }
}
