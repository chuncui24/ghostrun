package com.ghostrun.app.xposed

import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.function.Consumer

/**
 * Xposed 目标进程直注定位（摆脱开发者选项 TestProvider 的可选增强通道）。
 *
 * 当 `directInjectionEnabled` 为 true 且 `SensorHub.isRunning` 时：
 * - `getLastKnownLocation`：直接返回合成的干净 `Location`（无 mock 标记）；
 * - `getCurrentLocation` / `requestLocationUpdates` / `requestSingleUpdate`：
 *   包装回调，把回调里的 `Location` 原位改写为当前模拟帧（WGS-84），并记录到 [LocationRestore]；
 * - 停止模拟时自动调用 [LocationRestore.restoreAll] 回滚缓存对象。
 */
internal object LocationInjectionHook {

    private const val TAG = "GhostRunLocInject"

    @Volatile
    var directInjectionEnabled: Boolean = true

    fun install(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        var count = 0
        for (method in LocationManager::class.java.declaredMethods) {
            when (method.name) {
                "getLastKnownLocation" -> {
                    if (method.parameterTypes.isEmpty()) continue
                    runCatching {
                        hookFn(method, idFor(method), object : XposedInterface.Hooker {
                            override fun intercept(chain: XposedInterface.Chain): Any? {
                                val res = chain.proceed() as? Location
                                if (!isActive()) {
                                    LocationRestore.restoreAll()
                                    return res
                                }
                                val provider = chain.args.getOrNull(0) as? String ?: LocationManager.GPS_PROVIDER
                                return if (res != null) {
                                    rewriteLocation(res)
                                    res
                                } else {
                                    buildCleanLocation(provider)
                                }
                            }
                        })
                        count++
                    }
                }
                "getCurrentLocation" -> {
                    val consumerIdx = method.parameterTypes.indexOfFirst { it == Consumer::class.java }
                    if (consumerIdx < 0) continue
                    runCatching {
                        hookFn(method, idFor(method), object : XposedInterface.Hooker {
                            override fun intercept(chain: XposedInterface.Chain): Any? {
                                if (!isActive()) {
                                    LocationRestore.restoreAll()
                                    return chain.proceed()
                                }
                                @Suppress("UNCHECKED_CAST")
                                val orig = chain.args[consumerIdx] as? Consumer<Location?> ?: return chain.proceed()
                                val wrapped = Consumer<Location?> { loc ->
                                    if (isActive()) {
                                        val out = loc?.also { rewriteLocation(it) }
                                            ?: buildCleanLocation(LocationManager.FUSED_PROVIDER)
                                        orig.accept(out)
                                    } else {
                                        LocationRestore.restoreAll()
                                        orig.accept(loc)
                                    }
                                }
                                val newArgs = chain.args.toTypedArray()
                                newArgs[consumerIdx] = wrapped
                                return chain.proceed(newArgs)
                            }
                        })
                        count++
                    }
                }
                "requestLocationUpdates", "requestSingleUpdate" -> {
                    val listenerIdx = method.parameterTypes.indexOfFirst { it == LocationListener::class.java }
                    if (listenerIdx < 0) continue
                    runCatching {
                        hookFn(method, idFor(method), object : XposedInterface.Hooker {
                            override fun intercept(chain: XposedInterface.Chain): Any? {
                                val orig = chain.args[listenerIdx] as? LocationListener ?: return chain.proceed()
                                if (orig is ListenerProxy) return chain.proceed()
                                val proxy = ListenerProxy(orig)
                                val newArgs = chain.args.toTypedArray()
                                newArgs[listenerIdx] = proxy
                                return chain.proceed(newArgs)
                            }
                        })
                        count++
                    }
                }
            }
        }
        Log.i(TAG, "location injection hooks installed: $count")
    }

    private fun isActive(): Boolean = directInjectionEnabled && SensorHub.isRunning

    internal fun currentWgs84(): DoubleArray? {
        val lat = java.lang.Double.longBitsToDouble(SensorHub.currentLatBits)
        val lng = java.lang.Double.longBitsToDouble(SensorHub.currentLngBits)
        if (!lat.isFinite() || !lng.isFinite() || (lat == 0.0 && lng == 0.0)) return null
        return doubleArrayOf(lat, lng)
    }

    internal fun rewriteLocation(loc: Location) {
        val coords = currentWgs84() ?: return
        LocationRestore.recordAndRewrite(
            loc = loc,
            lat = coords[0],
            lng = coords[1],
            alt = SensorHub.currentAltitude.toDouble(),
            bearing = SensorHub.currentBearing,
            speed = SensorHub.currentSpeed,
            accuracy = SensorHub.currentAccuracy.coerceAtLeast(1f),
        )
        loc.time = System.currentTimeMillis()
        loc.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    private fun buildCleanLocation(provider: String): Location? {
        val coords = currentWgs84() ?: return null
        return Location(provider).apply {
            latitude = coords[0]
            longitude = coords[1]
            altitude = SensorHub.currentAltitude.toDouble()
            bearing = SensorHub.currentBearing
            speed = SensorHub.currentSpeed
            accuracy = SensorHub.currentAccuracy.coerceAtLeast(1f)
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    Location::class.java.getMethod("setMock", Boolean::class.javaPrimitiveType)
                        .invoke(this, false)
                }
            }
        }
    }

    private class ListenerProxy(private val orig: LocationListener) : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (isActive()) {
                rewriteLocation(location)
            } else {
                LocationRestore.restoreAll()
            }
            orig.onLocationChanged(location)
        }

        override fun onLocationChanged(locations: MutableList<Location>) {
            if (isActive()) {
                for (loc in locations) rewriteLocation(loc)
            } else {
                LocationRestore.restoreAll()
            }
            orig.onLocationChanged(locations)
        }

        override fun onFlushComplete(requestCode: Int) {
            orig.onFlushComplete(requestCode)
        }

        override fun onProviderEnabled(provider: String) {
            orig.onProviderEnabled(provider)
        }

        override fun onProviderDisabled(provider: String) {
            orig.onProviderDisabled(provider)
        }
    }

    private fun idFor(method: Method): String =
        "loc.inject#" + method.name + "(" + method.parameterTypes.joinToString(",") { it.name } + ")"
}
