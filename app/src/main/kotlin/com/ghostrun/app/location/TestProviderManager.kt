package com.ghostrun.app.location

import android.location.LocationManager
import android.os.SystemClock
import android.util.Log

/**
 * 模拟位置 Provider 的注册与注销管理。
 *
 * 为什么需要这个类：
 * `LocationManager.setTestProviderLocation()` 要求 Provider **先被注册**，
 * 否则抛 `IllegalArgumentException: Provider gps doesn't exist`。
 * 原工具只调了 set，没调 add，真机上第一次注入就崩。
 *
 * 标准流程（Android 官方推荐）：
 * 1. `addTestProvider()`   — 注册（幂等，已存在会抛异常，先 remove 再 add）
 * 2. `setTestProviderEnabled(true)` — 启用
 * 3. `setTestProviderLocation()`    — 注入坐标（循环调用）
 * 4. `setTestProviderEnabled(false)` + `removeTestProvider()` — 注销
 *
 * 关键约束：
 * - 必须在**主线程以外**调用（本类由 Service 的 HandlerThread 调用）
 * - 需要 `ACCESS_MOCK_LOCATION` 权限（开发者选项里选中本 App）
 * - Android 12+ 用 `ProviderProperties`，之前用 `Criteria`
 */
class TestProviderManager(private val locationManager: LocationManager) {

    private var gpsRegistered = false
    private var networkRegistered = false

    /** 是否成功注册了 GPS provider。 */
    val isGpsReady: Boolean get() = gpsRegistered

    /**
     * 注册模拟 Provider。
     *
     * 幂等：重复调用不会重复注册。
     * 任一 provider 失败不影响另一个（有些设备不支持 network 模拟）。
     *
     * @return true 表示至少 GPS provider 注册成功
     */
    fun register(): Boolean {
        gpsRegistered = registerProvider(LocationManager.GPS_PROVIDER, isGps = true)
        networkRegistered = registerProvider(LocationManager.NETWORK_PROVIDER, isGps = false)
        Log.i(TAG, "register: gps=$gpsRegistered network=$networkRegistered")
        return gpsRegistered
    }

    /**
     * 注销模拟 Provider。
     *
     * 必须在服务销毁时调用，否则 Provider 会残留，
     * 下次启动时 `addTestProvider` 会因已存在而失败。
     */
    fun unregister() {
        unregisterProvider(LocationManager.GPS_PROVIDER)
        unregisterProvider(LocationManager.NETWORK_PROVIDER)
        gpsRegistered = false
        networkRegistered = false
        Log.i(TAG, "unregistered")
    }

    /**
     * 注销并返回「是否真的移除了残留」。
     *
     * 与 [unregister] 的区别只在返回值：公开 API 没有「这是不是一个 mock provider」
     * 的查询接口（`ProviderProperties` 只有 power/accuracy/requirement 等字段），
     * 唯一可靠的判定就是 try-remove 是否抛异常：
     *   - 存在 test provider → `removeTestProvider` 成功返回
     *   - 不存在 → 抛 `IllegalArgumentException("Provider <name> unknown")`
     *
     * 用于「清理残留后要不要提示用户」这类场景：无残留时清理是空操作，不该弹提示。
     */
    fun unregisterAndReport(): Boolean {
        val removedGps = unregisterProviderReporting(LocationManager.GPS_PROVIDER)
        val removedNetwork = unregisterProviderReporting(LocationManager.NETWORK_PROVIDER)
        gpsRegistered = false
        networkRegistered = false
        val removed = removedGps || removedNetwork
        Log.i(TAG, "unregistered (gpsRemoved=$removedGps networkRemoved=$removedNetwork)")
        return removed
    }

    private fun registerProvider(name: String, isGps: Boolean): Boolean {
        return try {
            // 先清理可能残留的旧注册（上次崩溃没清理干净）
            try {
                locationManager.removeTestProvider(name)
            } catch (_: Throwable) {
                // 不存在，忽略
            }

            // minSdk 31，只需要 ProviderProperties 这一套
            addProviderS(name, isGps)

            if (!locationManager.isProviderEnabled(name)) {
                locationManager.setTestProviderEnabled(name, true)
            }
            true
        } catch (se: SecurityException) {
            Log.e(TAG, "register $name denied (mock location permission not granted)", se)
            false
        } catch (t: Throwable) {
            Log.e(TAG, "register $name failed", t)
            false
        }
    }

    /**
     * Android 12+ 注册。
     *
     * 用 `ProviderProperties`，常量必须是字面量——
     * Lint 的 WrongConstant 检查无法追踪 Kotlin 里的条件表达式。
     */
    private fun addProviderS(name: String, isGps: Boolean) {
        if (isGps) {
            locationManager.addTestProvider(
                name,
                /* requiresNetwork = */ false,
                /* requiresSatellite = */ true,
                /* requiresCell = */ false,
                /* hasMonetaryCost = */ false,
                /* supportsAltitude = */ true,
                /* supportsSpeed = */ true,
                /* supportsBearing = */ true,
                android.location.provider.ProviderProperties.POWER_USAGE_HIGH,
                android.location.provider.ProviderProperties.ACCURACY_FINE,
            )
        } else {
            locationManager.addTestProvider(
                name,
                /* requiresNetwork = */ true,
                /* requiresSatellite = */ false,
                /* requiresCell = */ true,
                /* hasMonetaryCost = */ false,
                /* supportsAltitude = */ true,
                /* supportsSpeed = */ true,
                /* supportsBearing = */ true,
                android.location.provider.ProviderProperties.POWER_USAGE_LOW,
                android.location.provider.ProviderProperties.ACCURACY_COARSE,
            )
        }
    }

    private fun unregisterProvider(name: String) {
        try {
            if (locationManager.isProviderEnabled(name)) {
                locationManager.setTestProviderEnabled(name, false)
            }
            locationManager.removeTestProvider(name)
        } catch (_: Throwable) {
            // 已经不存在，忽略
        }
    }

    /** 同 [unregisterProvider]，但返回「这次调用是否真的移除了 provider」。 */
    private fun unregisterProviderReporting(name: String): Boolean {
        return try {
            if (locationManager.isProviderEnabled(name)) {
                locationManager.setTestProviderEnabled(name, false)
            }
            locationManager.removeTestProvider(name)
            true
        } catch (_: Throwable) {
            // provider 本来就不存在：removeTestProvider 抛 IllegalArgumentException
            false
        }
    }

    /**
     * 构造一个注入用的 Location。
     *
     * 坐标必须是 **WGS-84**（GPS 原始坐标系），
     * 因为 TestProvider 接收的就是 WGS-84。
     * 高德地图显示的是 GCJ-02，展示时才转换。
     *
     * @param provider `LocationManager.GPS_PROVIDER` 或 `NETWORK_PROVIDER`
     * @param lat WGS-84 纬度
     * @param lng WGS-84 经度
     * @param alt 海拔（米）
     * @param bearing 航向（度，0=正北）
     * @param speed 速度（m/s）
     * @param accuracy 精度（米）
     * @param satellites 可见卫星数（写入 extras，部分 App 会读）
     * @param hdop 水平精度因子（写入 extras）
     * @param signalQuality 信号质量 0~3（写入 extras）
     */
    fun buildLocation(
        provider: String,
        lat: Double,
        lng: Double,
        alt: Double,
        bearing: Float,
        speed: Float,
        accuracy: Float,
        satellites: Int,
        hdop: Float,
        signalQuality: Int,
    ): android.location.Location {
        return android.location.Location(provider).apply {
            latitude = lat
            longitude = lng
            altitude = alt
            this.bearing = bearing
            this.speed = speed
            this.accuracy = accuracy
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            extras = android.os.Bundle().apply {
                putInt("satellites", satellites)
                putFloat("hdop", hdop)
                putInt("signalQuality", signalQuality)
                putString("source", provider)
                // 之前这里写死 putBoolean("mock", true)：等于自己把「这是模拟坐标」
                // 明牌写进 extras。目标 App 读一个字段就能 100% 判定，
                // 本项目自己的 RouteRecordingService 也是靠这个字段过滤 mock 的。
                // 现在不再写入，由系统按正常 TestProvider 语义处理。
            }
        }
    }

    /** 注入一帧坐标到指定 provider。 */
    fun inject(provider: String, location: android.location.Location): Boolean {
        return try {
            locationManager.setTestProviderLocation(provider, location)
            true
        } catch (se: SecurityException) {
            Log.e(TAG, "inject $provider denied", se)
            false
        } catch (t: Throwable) {
            Log.e(TAG, "inject $provider failed", t)
            false
        }
    }

    companion object {
        private const val TAG = "TestProviderManager"
    }
}
