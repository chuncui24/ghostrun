package com.ghostrun.app.xposed

import android.location.Location
import android.util.Log
import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.GeoPoint
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

/**
 * 国内三大定位 SDK（高德 / 百度 / 腾讯）及 GMS Fused 反射接管。
 *
 * 目标进程未集成对应 SDK 时静默跳过；模拟运行期间把定位回调里的坐标
 * 按 SDK 约定坐标系（高德/腾讯 = GCJ-02，百度 = BD-09，GMS = WGS-84）改写。
 */
internal object VendorSdkHooks {

    private const val TAG = "GhostRunVendorSdk"

    fun install(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        var count = 0
        count += hookAmapLocation(hookFn)
        count += hookBaiduLocation(hookFn)
        count += hookTencentLocation(hookFn)
        count += hookGmsFused(hookFn)
        Log.i(TAG, "vendor SDK hooks installed: $count")
    }

    private fun hookAmapLocation(hookFn: (Method, String, XposedInterface.Hooker) -> Unit): Int {
        val clazz = runCatching { Class.forName("com.amap.api.location.AMapLocation") }.getOrNull() ?: return 0
        return hookLatLngAccessors(clazz, "vendor.amap", hookFn) { wgs ->
            CoordTransform.wgs84ToGcj02(wgs)
        }
    }

    private fun hookBaiduLocation(hookFn: (Method, String, XposedInterface.Hooker) -> Unit): Int {
        val clazz = runCatching { Class.forName("com.baidu.location.BDLocation") }.getOrNull() ?: return 0
        return hookLatLngAccessors(clazz, "vendor.baidu", hookFn) { wgs ->
            CoordTransform.wgs84ToBd09(wgs)
        }
    }

    private fun hookTencentLocation(hookFn: (Method, String, XposedInterface.Hooker) -> Unit): Int {
        var count = 0
        val names = listOf(
            "com.tencent.map.geolocation.TencentLocation",
            "com.tencent.map.geolocation.sapp.TencentLocation",
        )
        for (name in names) {
            val clazz = runCatching { Class.forName(name) }.getOrNull() ?: continue
            count += hookLatLngAccessors(clazz, "vendor.tencent", hookFn) { wgs ->
                CoordTransform.wgs84ToGcj02(wgs)
            }
        }
        return count
    }

    private fun hookGmsFused(hookFn: (Method, String, XposedInterface.Hooker) -> Unit): Int {
        val clazz = runCatching { Class.forName("com.google.android.gms.location.LocationResult") }.getOrNull()
            ?: return 0
        var count = 0
        for (method in clazz.declaredMethods) {
            if (method.name != "getLastLocation" && method.name != "getLocations") continue
            runCatching {
                hookFn(method, "vendor.gms.${method.name}", object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val res = chain.proceed() ?: return null
                        if (!LocationInjectionHook.directInjectionEnabled || !SensorHub.isSpoofActive) return res
                        when (res) {
                            is Location -> LocationInjectionHook.rewriteLocation(res)
                            is List<*> -> res.filterIsInstance<Location>().forEach {
                                LocationInjectionHook.rewriteLocation(it)
                            }
                        }
                        return res
                    }
                })
                count++
            }
        }
        return count
    }

    private fun hookLatLngAccessors(
        clazz: Class<*>,
        prefix: String,
        hookFn: (Method, String, XposedInterface.Hooker) -> Unit,
        transform: (GeoPoint) -> GeoPoint,
    ): Int {
        var count = 0
        for (method in clazz.declaredMethods) {
            if (method.parameterTypes.isNotEmpty()) continue
            val isLat = method.name == "getLatitude"
            val isLng = method.name == "getLongitude"
            if (!isLat && !isLng) continue
            runCatching {
                hookFn(method, "$prefix.${method.name}", object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        if (!LocationInjectionHook.directInjectionEnabled || !SensorHub.isSpoofActive) {
                            return chain.proceed()
                        }
                        val coords = LocationInjectionHook.currentWgs84() ?: return chain.proceed()
                        val mapped = transform(GeoPoint(coords[0], coords[1]))
                        return if (isLat) mapped.lat else mapped.lng
                    }
                })
                count++
            }
        }
        return count
    }
}
