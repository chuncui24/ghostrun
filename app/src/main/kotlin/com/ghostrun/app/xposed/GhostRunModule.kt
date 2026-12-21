package com.ghostrun.app.xposed

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import com.ghostrun.core.sim.CompassMath
import com.ghostrun.core.sim.HeartRateHistoryBuffer
import com.ghostrun.core.sim.SimStateProtocol
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin

/**
 * GhostRun 现代 Xposed 模块入口（API 102）。
 *
 * 框架在目标进程（如 com.yunzhi.tiyu）被 hook 启动时实例化此类。
 * 全面拦截 SensorManager，向目标应用平滑注入步数 (TYPE_STEP_COUNTER)、
 * 步检 (TYPE_STEP_DETECTOR)、人体步频加速度 (TYPE_ACCELEROMETER) 及线性加速度 (TYPE_LINEAR_ACCELERATION)。
 */
class GhostRunModule : XposedModule() {

    /** 已经安装过 hook 的目标包名；热重载时用于在新代里重建同一套 hook。 */
    private var hookTargetPackage: String? = null

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        Log.i(TAG, "Module generation loaded: process=${param.processName}, api=${apiVersion}")
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        val packageName = param.packageName
        Log.i(TAG, "GhostRunModule loaded in package: $packageName")
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val packageName = param.packageName
        // #29：生效作用域由「预设勾选 + 用户自定义」组成，运行期向 GhostRun 的
        // StepProvider 查询；查不到（Provider 不可用 / 未配置）时回退编译期预设，
        // 保证升级或跨进程失败时不会静默失效。
        val effectiveTargets = queryEffectiveTargets()
        if (packageName in effectiveTargets) {
            hookTargetPackage = packageName
            Log.i(TAG, "Target package ready, installing sensor, wifi & Health Connect hooks: $packageName")
            SensorHub.attachRemotePreferences(
                runCatching { getRemotePreferences(SimStateProtocol.REMOTE_PREFS_GROUP) }.getOrNull(),
            )
            installAllHooks()
            // 立即唤醒 SensorHub 工作线程以尽早打通跨进程 IPC 链路
            SensorHub.startWorkerIfNeeded()
        }
    }

    /**
     * API 102 热重载第一步：旧代码退场。
     *
     * 必须停掉模块自有线程、清掉系统/应用类里持有的模块对象（SensorManager 里的代理监听器），
     * 并把需要跨代传递的状态换成 classloader-neutral 的对象（框架/应用对象 + 基本类型）。
     */
    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        Log.i(TAG, "onHotReloading: package=$hookTargetPackage")
        return try {
            // GnssHub 必须与 SensorHub 一并收尾：只清 SensorHub 的话，
            // 每次热重载都会泄漏一条 GhostRun-Gnss 调度线程，且旧代理继续挂在
            // LocationManager 上与新代叠加回调。
            val gnssState = runCatching { GnssHub.snapshotForHotReload() }.getOrNull()
            // 定位监听代理没法跨代注销：旧代退场前先降级为透传，
            // 避免旧代继续用旧坐标改写回调、和新代叠加。
            runCatching { LocationInjectionHook.prepareForHotReload() }
            val savedState = SensorHub.snapshotForHotReload(hookTargetPackage)
            param.setSavedInstanceState(arrayListOf<Any?>(savedState, gnssState))
            Log.i(TAG, "onHotReloading accepted, savedState prepared")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "onHotReloading rejected", t)
            false
        }
    }

    /**
     * API 102 热重载第二步：新代码接管。
     *
     * 框架不会自动重放 onPackageReady，所以这里必须显式重建 hook、恢复 SensorHub 状态，
     * 并把旧代还回来的注册描述重新挂到 SensorManager 上。
     */
    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        val oldHooks = param.oldHookHandles
        Log.i(
            TAG,
            "onHotReloaded: oldHooks=${oldHooks.size}, process=${param.processName}, " +
                "savedState=${param.savedInstanceState != null}, extras=${param.extras?.keySet()}",
        )
        oldHooks.forEach { handle ->
            try {
                handle.unhook()
            } catch (t: Throwable) {
                Log.w(TAG, "unhook old hook failed: ${t.message}")
            }
        }

        val packageName = SensorHub.packageFromSavedState(param.savedInstanceState)
        if (packageName != null) {
            hookTargetPackage = packageName
            SensorHub.attachRemotePreferences(
                runCatching { getRemotePreferences(SimStateProtocol.REMOTE_PREFS_GROUP) }.getOrNull(),
            )
            // 新代接管：允许重新排一次延迟补装（旧代的 delayed 任务不会进新代）。
            LateArmHooks.reset()
            installAllHooks()
        }
        SensorHub.restoreAfterHotReload(param.savedInstanceState, startWorker = true)
        // GnssHub 与 SensorHub 一并恢复：旧代已把原始回调还回 LocationManager，
        // 这里必须重新包上新代代理，否则热重载后模拟卫星状态静默失效。
        runCatching { GnssHub.restoreAfterHotReload(SensorHub.unwrapGnssState(param.savedInstanceState)) }
            .onFailure { Log.w(TAG, "restore GnssHub failed: ${it.message}") }
        Log.i(TAG, "onHotReloaded completed: package=$packageName")
    }

    private fun installAllHooks() {
        installSensorHooks()
        try {
            installWifiHooks()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install wifi hooks", t)
        }
        HealthConnectHeartRateHook.install { method, hookId, hooker ->
            hook(method).setId(hookId).intercept(hooker)
        }
        // #75：TestProvider 顶掉真实 GNSS 后，目标 App 的 GnssStatus / NMEA / 罗盘全靠这里补。
        try {
            GnssStatusHook.install { method, hookId, hooker ->
                hook(method).setId(hookId).intercept(hooker)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install GNSS/NMEA hooks", t)
        }
        try {
            CompassHook.install { method, hookId, hooker ->
                hook(method).setId(hookId).intercept(hooker)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install compass hook", t)
        }
        // 阶段 1 隐蔽性补漏：锁定定位源（WiFi 扫描 / 基站 / BLE / 原始 GNSS）+ 抹除 Mock 痕迹。
        try {
            StealthHooks.install { method, hookId, hooker ->
                try {
                    hook(method).setId(hookId).intercept(hooker)
                } catch (t: Throwable) {
                    // 记录缺失入口，安装结束后由 HookReport 汇总成一行日志。
                    HookReport.recordFailure(hookId)
                    throw t
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install stealth hooks", t)
        }
        try {
            LocationInjectionHook.install { method, hookId, hooker ->
                hook(method).setId(hookId).intercept(hooker)
            }
            VendorSdkHooks.install { method, hookId, hooker ->
                hook(method).setId(hookId).intercept(hooker)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install direct location / vendor SDK hooks", t)
        }
        // 加固壳延迟补装：真实 DEX / 地图 SDK 在 attachBaseContext 之后才解壳，
        // 1.5s / 5s / 15s / 45s 各重装一次（hook id 稳定，框架原子替换，不会叠加）。
        // LateArmHooks 内部有 armed 标志，重装回调再次进入本方法不会递归排任务。
        LateArmHooks.arm { installAllHooks() }
        HookReport.logSummary(TAG)
    }

    /** 稳定 hook id：方法名 + 参数类型。新代以同 id 注册时由框架原子替换旧 hook。 */
    private fun hookIdFor(prefix: String, method: Method): String =
        prefix + "#" + method.name + "(" + method.parameterTypes.joinToString(",") { it.name } + ")"

    private fun installSensorHooks() {
        try {
            val sensorManagerClass = SensorManager::class.java
            var hookCount = 0

            // 1. Hook 所有 registerListener 重载
            for (method in sensorManagerClass.declaredMethods) {
                if (method.name == "registerListener" &&
                    method.parameterTypes.isNotEmpty() &&
                    method.parameterTypes[0] == SensorEventListener::class.java
                ) {
                    hook(method).setId(hookIdFor("sensor.register", method)).intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            val originalListener = chain.args.getOrNull(0) as? SensorEventListener
                            val sensor = chain.args.getOrNull(1) as? Sensor

                            // 热重载还原原始监听器时直接透传，不能再套一层代理
                            if (SensorHub.isHotReloadPassThrough) {
                                return chain.proceed()
                            }

                            // 防重复代理：已是代理实例直接透传
                            if (originalListener is GhostRunSensorProxy) {
                                return chain.proceed()
                            }

                            if (originalListener != null && sensor != null && isMotionSensor(sensor)) {
                                Log.i(TAG, "Intercepted registerListener for motion sensor: type=" + sensor.type + ", name=" + sensor.name)
                                val proxy = SensorHub.getOrCreateProxy(originalListener, sensor)
                                SensorHub.recordRegistration(
                                    manager = chain.thisObject as? SensorManager,
                                    original = originalListener,
                                    sensor = sensor,
                                    args = chain.args,
                                )
                                val newArgs = chain.args.toTypedArray()
                                newArgs[0] = proxy
                                return chain.proceed(newArgs)
                            }
                            return chain.proceed()
                        }
                    })
                    hookCount++
                }
            }

            // 2. Hook 所有 unregisterListener 重载
            for (method in sensorManagerClass.declaredMethods) {
                if (method.name == "unregisterListener" &&
                    method.parameterTypes.isNotEmpty() &&
                    method.parameterTypes[0] == SensorEventListener::class.java
                ) {
                    hook(method).setId(hookIdFor("sensor.unregister", method)).intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            if (SensorHub.isHotReloadPassThrough) {
                                return chain.proceed()
                            }
                            val originalListener = chain.args.getOrNull(0) as? SensorEventListener
                            if (originalListener is GhostRunSensorProxy) {
                                return chain.proceed()
                            }
                            if (originalListener != null) {
                                val sensorArg = chain.args.getOrNull(1) as? Sensor
                                if (sensorArg != null) {
                                    // unregisterListener(listener, sensor)：只摘掉这一个传感器的代理。
                                    // 以前按 listener 摘，会把同一 listener 上其它传感器的代理一起误删。
                                    val proxy = SensorHub.removeProxy(originalListener, sensorArg)
                                    if (proxy != null) {
                                        SensorHub.removeRegistration(originalListener, sensorArg)
                                        val newArgs = chain.args.toTypedArray()
                                        newArgs[0] = proxy
                                        return chain.proceed(newArgs)
                                    }
                                } else {
                                    // unregisterListener(listener)：该 listener 名下的传感器全部注销。
                                    val removed = SensorHub.removeAllProxies(originalListener)
                                    if (removed.isNotEmpty()) {
                                        SensorHub.removeAllRegistrations(originalListener)
                                        // chain.proceed 只能带走一个代理，其余的由我们自己摘掉。
                                        // 传进去的 removed[i] 是 GhostRunSensorProxy，
                                        // 会命中上面的「已是代理」分支直接透传，不会递归套代理。
                                        val manager = chain.thisObject as? SensorManager
                                        for (i in 0 until removed.size - 1) {
                                            runCatching { manager?.unregisterListener(removed[i]) }
                                        }
                                        val newArgs = chain.args.toTypedArray()
                                        newArgs[0] = removed.last()
                                        return chain.proceed(newArgs)
                                    }
                                }
                            }
                            return chain.proceed()
                        }
                    })
                    hookCount++
                }
            }

            Log.i(TAG, "SensorManager hooks installed successfully, hooked " + hookCount + " methods")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install sensor hooks", t)
        }
    }

    /**
     * WiFi 反检测钩子（HOOK_TARGET 策略）：只在目标进程内伪装“WiFi 已断开”，
     * 不碰系统真实 WiFi 状态。每类独立 try/catch，一类失败不影响其它类；
     * 每个方法单独 try/catch，单个方法 hook 失败不拖累同类其它方法。
     */
    private fun installWifiHooks() {
        // 1. WifiManager：isWifiEnabled() -> false，getWifiState() -> WIFI_STATE_DISABLED
        try {
            val clazz = WifiManager::class.java
            var count = 0
            for (method in clazz.declaredMethods) {
                if (method.parameterTypes.isNotEmpty()) continue
                try {
                    when (method.name) {
                        "isWifiEnabled" -> {
                            hook(method).setId("wifi.WifiManager." + method.name).intercept(object : XposedInterface.Hooker {
                                override fun intercept(chain: XposedInterface.Chain): Any? {
                                    // 必须同时判运行态：currentWifiBlockMode 是跨进程同步来的陈旧值，
                                    // 模拟停止 / 用户撤销授权后若不判 isCompassActive，
                                    // 目标 App 会一直被谎报「WiFi 已断开」。
                                    if (!SensorHub.isCompassActive || SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
                                    return false
                                }
                            })
                            count++
                        }
                        "getWifiState" -> {
                            hook(method).setId("wifi.WifiManager." + method.name).intercept(object : XposedInterface.Hooker {
                                override fun intercept(chain: XposedInterface.Chain): Any? {
                                    // 必须同时判运行态：currentWifiBlockMode 是跨进程同步来的陈旧值，
                                    // 模拟停止 / 用户撤销授权后若不判 isCompassActive，
                                    // 目标 App 会一直被谎报「WiFi 已断开」。
                                    if (!SensorHub.isCompassActive || SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
                                    return WifiManager.WIFI_STATE_DISABLED
                                }
                            })
                            count++
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "hook WifiManager." + method.name + " failed: " + t.message)
                }
            }
            Log.i(TAG, "WifiManager wifi hooks installed: " + count)
        } catch (t: Throwable) {
            Log.e(TAG, "install WifiManager wifi hooks failed", t)
        }

        // 2. WifiInfo：SSID/BSSID/NetworkId/Rssi/LinkSpeed/Frequency 全部伪装成“没连 WiFi”
        try {
            val clazz = WifiInfo::class.java
            val fakeByName = mapOf<String, Any?>(
                "getSSID" to "<unknown ssid>",
                "getBSSID" to null,
                "getNetworkId" to -1,
                "getRssi" to -127,
                "getLinkSpeed" to -1,
                "getFrequency" to 0,
            )
            var count = 0
            for (method in clazz.declaredMethods) {
                if (method.parameterTypes.isNotEmpty()) continue
                if (!fakeByName.containsKey(method.name)) continue
                val fake = fakeByName[method.name]
                try {
                    hook(method).setId("wifi.WifiInfo." + method.name).intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            // 必须同时判运行态：currentWifiBlockMode 是跨进程同步来的陈旧值，
                                    // 模拟停止 / 用户撤销授权后若不判 isCompassActive，
                                    // 目标 App 会一直被谎报「WiFi 已断开」。
                                    if (!SensorHub.isCompassActive || SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
                            return fake
                        }
                    })
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook WifiInfo." + method.name + " failed: " + t.message)
                }
            }
            Log.i(TAG, "WifiInfo wifi hooks installed: " + count)
        } catch (t: Throwable) {
            Log.e(TAG, "install WifiInfo wifi hooks failed", t)
        }

        // 3. NetworkCapabilities：hasTransport(TRANSPORT_WIFI) -> false，其它 transport 透传
        try {
            val clazz = NetworkCapabilities::class.java
            var count = 0
            for (method in clazz.declaredMethods) {
                if (method.name != "hasTransport" || method.parameterTypes.size != 1) continue
                try {
                    hook(method).setId("wifi.NetworkCapabilities.hasTransport").intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            // 必须同时判运行态：currentWifiBlockMode 是跨进程同步来的陈旧值，
                                    // 模拟停止 / 用户撤销授权后若不判 isCompassActive，
                                    // 目标 App 会一直被谎报「WiFi 已断开」。
                                    if (!SensorHub.isCompassActive || SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
                            if (chain.args.getOrNull(0) == NetworkCapabilities.TRANSPORT_WIFI) return false
                            return chain.proceed()
                        }
                    })
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook NetworkCapabilities.hasTransport failed: " + t.message)
                }
            }
            Log.i(TAG, "NetworkCapabilities wifi hooks installed: " + count)
        } catch (t: Throwable) {
            Log.e(TAG, "install NetworkCapabilities wifi hooks failed", t)
        }
    }

    /**
     * 查询生效作用域目标（#29）。
     *
     * 走 StepProvider 的 `get_scope_targets`：GhostRun 把「预设勾选 + 自定义」算好下发。
     *
     * **回退策略**：只有真的拿不到结果（Provider 不可用 / GhostRun 进程没起来 / 被限制 /
     * 调用方未放行 / 异常）才返回编译期 [PRESET_TARGETS]，保证预设包名仍然 hook，不会整体静默失效。
     *
     * **空列表是合法结果**：用户在 UI 里显式取消全部勾选时，Provider 回传的是空列表，
     * 表示「一个目标都不注入」，不能当成失败再回退预设（那会让「取消全选」变成「全选」）。
     */
    private fun queryEffectiveTargets(): Set<String> {
        return try {
            // 复用 SensorHub 的 Context 获取方式（反射 ActivityThread.currentApplication）。
            // 拿不到就回退预设，不影响 hook 安装。
            val context = resolveAppContext() ?: return PRESET_TARGETS.toSet()
            val bundle = context.contentResolver.call(
                Uri.parse("content://" + com.ghostrun.app.BuildConfig.APPLICATION_ID + ".step_provider"),
                com.ghostrun.app.provider.StepProvider.METHOD_GET_SCOPE_TARGETS,
                null,
                null,
            ) ?: return PRESET_TARGETS.toSet()
            val targets = bundle.getStringArrayList("targets")
            if (targets == null) {
                // 没有 targets 键 = Provider 没处理这次调用（被拒绝 / 旧版本），回退预设。
                Log.i(TAG, "scope targets missing from provider, fallback to presets")
                PRESET_TARGETS.toSet()
            } else {
                Log.i(TAG, "scope targets from provider: " + targets)
                targets.toSet()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "query scope targets failed, fallback to presets: " + t.message)
            PRESET_TARGETS.toSet()
        }
    }

    /** 拿到目标进程的 Application Context（反射 ActivityThread.currentApplication）。 */
    private fun resolveAppContext(): android.content.Context? {
        return try {
            val clazz = Class.forName("android.app.ActivityThread")
            clazz.getMethod("currentApplication").invoke(null) as? android.content.Context
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val TAG = "GhostRunXposed"

        /** 用户指定的核心目标包名：云职体育 / 云智体育（真源在 [PresetTargets]，app 侧不能直接读本类） */
        const val TARGET_YUNZHI = PresetTargets.TARGET_YUNZHI

        /** 预设常见运动打卡应用列表（转发 [PresetTargets.PRESET_TARGETS]） */
        val PRESET_TARGETS = PresetTargets.PRESET_TARGETS

        fun isMotionSensor(sensor: Sensor): Boolean {
            return sensor.type == Sensor.TYPE_STEP_COUNTER ||
                   sensor.type == Sensor.TYPE_STEP_DETECTOR ||
                   sensor.type == Sensor.TYPE_ACCELEROMETER ||
                   sensor.type == Sensor.TYPE_LINEAR_ACCELERATION ||
                   sensor.type == Sensor.TYPE_HEART_RATE ||
                   // #75：罗盘三套数据源。必须在注册时就换成代理，模拟中途开跑才能立刻改写，
                   // 否则 App 早已注册原始 listener，只能拿到真实航向。
                   sensor.type == Sensor.TYPE_ROTATION_VECTOR ||
                   sensor.type == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR ||
                   sensor.type == Sensor.TYPE_ORIENTATION ||
                   sensor.type == Sensor.TYPE_MAGNETIC_FIELD
        }
    }
}

/**
 * 传感器事件代理类：拦截并替换目标应用的监听器，
 * 在手机静止时由后台线程主动下发步数与步频震荡波。
 */
internal class GhostRunSensorProxy(
    val original: SensorEventListener,
    val sensor: Sensor,
) : SensorEventListener {

    override fun onSensorChanged(event: SensorEvent) {
        // 计步器基线必须在任何分支之前更新：真实硬件事件即使在模拟期间也要先记下
        // 开机累计值，否则停模拟后基线丢失，步数会瞬间暴跳。
        if (event.sensor.type == Sensor.TYPE_STEP_COUNTER && event.values.isNotEmpty()) {
            event.values[0] = SensorHub.resolveStepCounterFromHardware(
                event.values[0].toLong(),
            ).toFloat()
        }
        if (SensorHub.isRunning || SensorHub.isCompassActive) {
            when (event.sensor.type) {
                Sensor.TYPE_STEP_DETECTOR -> {
                    event.values[0] = 1.0f
                }
                Sensor.TYPE_HEART_RATE -> {
                    if (SensorHub.currentHeartRateStrategy != "DISABLED" &&
                        SensorHub.currentHeartRateBpm > 0
                    ) {
                        event.values[0] = SensorHub.currentHeartRateBpm.toFloat()
                    }
                }
                Sensor.TYPE_ROTATION_VECTOR,
                Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> rewriteRotationVector(event)
                Sensor.TYPE_ORIENTATION -> {
                    if (SensorHub.isCompassActive && event.values.isNotEmpty()) {
                        // TYPE_ORIENTATION 传感器事件的 azimuth 本身就是角度（0..360），
                        // 与 SensorHub.currentBearing 同量纲，不需要再转弧度
                        // （只有 SensorManager.getOrientation 出口才是弧度，见 CompassHook）。
                        val bearing = SensorHub.currentBearing
                        // 异常值兜底：偶发 NaN/Infinity 不能写进事件，否则目标 App 的罗盘会直接崩。
                        if (bearing.isFinite()) event.values[0] = bearing
                    }
                }
                Sensor.TYPE_MAGNETIC_FIELD -> rewriteMagneticField(event)
            }
        }
        original.onSensorChanged(event)
    }

    /**
     * 把旋转矢量四元数整体转到模拟航向，俯仰/横滚保持不变。
     *
     * 部分设备 / 部分 App 只读前 3 个分量，此时把 q 翻转到 w ≥ 0（q 与 -q 是同一姿态），
     * 让 App 自己补出来的 scalar 和我们算的一致。
     */
    private fun rewriteRotationVector(event: SensorEvent) {
        val v = event.values
        if (v.size < 3 || !SensorHub.isCompassActive) return
        // 异常值兜底：硬件偶发 NaN/Infinity 时不参与旋转，避免把 NaN 传给目标 App。
        if (!v[0].isFinite() || !v[1].isFinite() || !v[2].isFinite()) return
        val bearing = SensorHub.currentBearing
        if (!bearing.isFinite()) return
        val x = v[0]
        val y = v[1]
        val z = v[2]
        val w = if (v.size >= 4) v[3] else CompassMath.scalarFromTruncated(x, y, z)
        val rotated = CompassMath.rotateRotationVector(
            x, y, z, w, bearing.toDouble(),
        ) ?: return
        if (v.size >= 4) {
            v[0] = rotated[0]
            v[1] = rotated[1]
            v[2] = rotated[2]
            v[3] = rotated[3]
        } else if (rotated[3] >= 0f) {
            v[0] = rotated[0]
            v[1] = rotated[1]
            v[2] = rotated[2]
        } else {
            // 只保留 3 个分量时，等价姿态取 w ≥ 0，避免 App 补出错误的符号
            v[0] = -rotated[0]
            v[1] = -rotated[1]
            v[2] = -rotated[2]
        }
    }

    /** 磁场水平分量绕 Z 轴旋转，使磁罗盘（atan2(-x, y)）指向模拟航向。 */
    private fun rewriteMagneticField(event: SensorEvent) {
        val v = event.values
        if (v.size < 2 || !SensorHub.isCompassActive) return
        if (!v[0].isFinite() || !v[1].isFinite()) return
        val bearing = SensorHub.currentBearing
        if (!bearing.isFinite()) return
        val rotated = CompassMath.rotateMagneticField(
            v[0], v[1], bearing.toDouble(),
        )
        v[0] = rotated[0]
        v[1] = rotated[1]
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        original.onAccuracyChanged(sensor, accuracy)
    }
}

/**
 * 进程内传感器事件分发中枢。
 * 定时从 GhostRun StepProvider 拉取最新步数和步频，并主动驱动事件。
 */
internal object SensorHub {
    private const val TAG = "GhostRunXposedHub"

    /**
     * 以 (listener 引用, sensor) 为复合键。
     *
     * 以前只用 listener 做键：目标 App 经常用同一个 listener 注册加速度 + 计步 + 心率
     * 多个传感器，此时后注册的传感器会拿到「第一个传感器的代理」，
     * 结果是步数/心率完全不发，且 unregister 时互相误删。
     */
    private class ListenerSensorKey(
        val listener: SensorEventListener,
        val sensor: Sensor,
    ) {
        // listener 必须按引用比（不能用 equals）：App 可能自己重写 equals。
        override fun equals(other: Any?): Boolean =
            other is ListenerSensorKey && listener === other.listener && sensor == other.sensor

        override fun hashCode(): Int =
            31 * System.identityHashCode(listener) + sensor.hashCode()
    }

    private val proxies = ConcurrentHashMap<ListenerSensorKey, GhostRunSensorProxy>()
    private val registrations = ConcurrentHashMap<ListenerSensorKey, SensorRegistration>()

    /**
     * 热重载还原原始监听器期间为 true：registerListener 的 hook 直接透传，
     * 避免把刚还原的原始监听器又包成代理。
     */
    @Volatile var isHotReloadPassThrough: Boolean = false
        private set

    @Volatile var isRunning: Boolean = false
    /** 模拟暂停：不再注入定位，但会话仍在，罗盘保持最后航向而不是跳回真实北。 */
    @Volatile var isPaused: Boolean = false
    @Volatile var currentSteps: Long = 0L
    @Volatile var currentCadence: Float = 172f
    @Volatile var currentSpeed: Float = 2.8f
    @Volatile var currentHeartRateBpm: Int = 0
    /** 当前模拟航向（0=正北，顺时针），罗盘与 NMEA RMC 共用。 */
    @Volatile var currentBearing: Float = 0f
    /** 当前帧的 GNSS 观测，用于合成 GnssStatus / NMEA。 */
    @Volatile var currentSatellites: Int = 0
    @Volatile var currentSignalQuality: Int = 0
    @Volatile var currentHdop: Float = 0f
    @Volatile var currentAccuracy: Float = 0f
    @Volatile var currentFixed: Boolean = false
    @Volatile var currentLatBits: Long = 0L
    @Volatile var currentLngBits: Long = 0L
    @Volatile var currentAltitude: Float = 0f

    /**
     * 伪装是否仍然生效：运行或暂停都算「会话还在」。
     *
     * 暂停只冻结进度；只按 [isRunning] 判定会在用户点暂停的瞬间把真实定位、
     * Wi-Fi / 基站环境、`Location.isMock()` 全部透给目标 App。
     */
    val isSpoofActive: Boolean get() = isRunning || isPaused

    /** 旧命名（罗盘、Wi-Fi 等入口的历史调用名）：语义与 [isSpoofActive] 相同。 */
    val isCompassActive: Boolean get() = isSpoofActive
    @Volatile var currentHeartRateStrategy: String = "SMART_PROTECT"
    @Volatile var currentHeartRateProfile: String = "STANDARD"
    @Volatile var currentWifiBlockMode: String = "OFF"

    private val heartRateHistory = HeartRateHistoryBuffer()

    // ---- TYPE_STEP_COUNTER 单调基线（P0-4）----
    // 计步器语义是「开机以来的累计步数」，只能单调不减。直接下发从 0 起步的模拟步数
    // 会有两个坑：开机走过路后模拟值 < 真实基线 → App 算出负增量，计步卡在 0；
    // 停止模拟后瞬间跳回真实累计值 → 步数暴跳。
    // 所以对外一律报「基线 + 本次模拟步数」，并用 lastReported 兜住单调性。
    private val stepLock = Any()
    private var hardwareBaseSteps: Long = 0L
    private var simSessionBaseSteps: Long = 0L
    private var lastReportedStepCounter: Long = 0L
    private var lastSyncedSimSteps: Long = 0L
    private var wasRunningForSteps: Boolean = false

    /** 收到真实硬件计步事件时更新基线，并保证对外上报值严格单调不减。 */
    fun resolveStepCounterFromHardware(rawHardwareSteps: Long): Long = synchronized(stepLock) {
        if (rawHardwareSteps > hardwareBaseSteps) {
            hardwareBaseSteps = rawHardwareSteps
        }
        val effective = if (isRunning && currentSteps > 0L) {
            maxOf(lastReportedStepCounter, simSessionBaseSteps + currentSteps)
        } else {
            maxOf(lastReportedStepCounter, rawHardwareSteps)
        }
        lastReportedStepCounter = effective
        effective
    }

    /** 后台主动合成计步事件时，返回「开机基线 + 本次模拟步数」的单调总值。 */
    fun currentMonotonicStepCounter(): Long = synchronized(stepLock) {
        val effective = maxOf(lastReportedStepCounter, simSessionBaseSteps + currentSteps)
        lastReportedStepCounter = effective
        effective
    }

    /** 新开一轮模拟时把会话基线锁在当前最高值上，避免步数回退。 */
    private fun onSimStepStateUpdated(running: Boolean, steps: Long) = synchronized(stepLock) {
        val startedNewSession = running && (!wasRunningForSteps || steps < lastSyncedSimSteps)
        if (startedNewSession) {
            simSessionBaseSteps = maxOf(hardwareBaseSteps, lastReportedStepCounter)
            nextStepDetectorDueUptime = 0L
        }
        wasRunningForSteps = running
        lastSyncedSimSteps = steps
    }

    @Volatile private var workerStarted = false
    @Volatile private var workerStopRequested = false
    @Volatile private var workerThread: Thread? = null
    @Volatile private var remotePrefs: android.content.SharedPreferences? = null
    private var lastSyncTime = 0L

    fun attachRemotePreferences(prefs: android.content.SharedPreferences?) {
        if (prefs != null) remotePrefs = prefs
    }
    /** 状态串多久没更新就认为 GhostRun 已经不在了（15s 容忍一次写入抖动）。 */
    private const val STALE_STATE_MS = 15_000L
    private var lastStaleWarnAt = 0L
    private var nextStepDetectorDueUptime = 0L
    private var lastStepCounterDispatched = -1L
    private var lastHeartRateDispatchTime = 0L
    private var lastLoggedHeartRateSensorBpm = -1

    fun resolveHeartRateAt(timestampMs: Long, fallbackBpm: Int): Int {
        return heartRateHistory.resolveBpmAt(timestampMs, fallbackBpm)
    }

    fun historySamplesInWindow(startMs: Long, endMs: Long): List<Int> {
        return heartRateHistory.samplesInWindow(startMs, endMs)
    }

    fun getOrCreateProxy(original: SensorEventListener, sensor: Sensor): GhostRunSensorProxy {
        startWorkerIfNeeded()
        return proxies.computeIfAbsent(ListenerSensorKey(original, sensor)) {
            GhostRunSensorProxy(original, sensor)
        }
    }

    /** 注销指定 listener 上的指定传感器代理（双参 unregisterListener）。 */
    fun removeProxy(original: SensorEventListener, sensor: Sensor): GhostRunSensorProxy? {
        return proxies.remove(ListenerSensorKey(original, sensor))
    }

    /** 注销该 listener 名下的全部传感器代理（单参 unregisterListener）。 */
    fun removeAllProxies(original: SensorEventListener): List<GhostRunSensorProxy> {
        val removed = mutableListOf<GhostRunSensorProxy>()
        val it = proxies.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key.listener === original) {
                removed += entry.value
                it.remove()
            }
        }
        return removed
    }

    fun removeRegistration(original: SensorEventListener, sensor: Sensor) {
        registrations.remove(ListenerSensorKey(original, sensor))
    }

    fun removeAllRegistrations(original: SensorEventListener) {
        registrations.keys.removeIf { it.listener === original }
    }

    /**
     * 记录一次 registerListener 调用，热重载时按同样的重载与参数把原始监听器还原。
     *
     * 存的是 SensorManager / Sensor / Handler / 原始 listener 这些框架或应用对象，
     * 不持有任何模块类实例，可以安全地跨代传递。
     */
    fun recordRegistration(
        manager: SensorManager?,
        original: SensorEventListener,
        sensor: Sensor,
        args: List<Any?>,
    ) {
        if (manager == null || isHotReloadPassThrough) return
        val samplingPeriodUs = (args.getOrNull(2) as? Number)?.toInt()
            ?: SensorManager.SENSOR_DELAY_NORMAL
        var maxReportLatencyUs = -1
        var handler: Handler? = null
        val kind = when {
            args.size >= 5 -> {
                maxReportLatencyUs = (args.getOrNull(3) as? Number)?.toInt() ?: -1
                handler = args.getOrNull(4) as? Handler
                3
            }
            args.size == 4 -> {
                val fourth = args.getOrNull(3)
                if (fourth is Handler) {
                    handler = fourth
                    1
                } else {
                    maxReportLatencyUs = (fourth as? Number)?.toInt() ?: -1
                    2
                }
            }
            else -> 0
        }
        registrations[ListenerSensorKey(original, sensor)] = SensorRegistration(
            manager = manager,
            original = original,
            sensor = sensor,
            samplingPeriodUs = samplingPeriodUs,
            maxReportLatencyUs = maxReportLatencyUs,
            handler = handler,
            kind = kind,
        )
    }

    /**
     * 旧代退场：把 SensorManager 里的代理监听器换回原始监听器，停掉自有线程，
     * 并把需要跨代传递的状态整理成 classloader-neutral 的 ArrayList。
     */
    fun snapshotForHotReload(packageName: String?): Any? {
        isHotReloadPassThrough = true
        val savedRegistrations = ArrayList<Any?>()
        for (reg in registrations.values) {
            try {
                proxies[ListenerSensorKey(reg.original, reg.sensor)]?.let { proxy ->
                    reg.manager.unregisterListener(proxy)
                }
                registerOriginal(reg)
            } catch (t: Throwable) {
                Log.w(TAG, "hot reload: restore original listener failed: " + t.message)
            }
            savedRegistrations.add(
                arrayOf(
                    reg.manager,
                    reg.original,
                    reg.sensor,
                    reg.samplingPeriodUs,
                    reg.maxReportLatencyUs,
                    reg.handler,
                    reg.kind,
                ),
            )
        }

        val meta = HashMap<String, Any?>()
        meta["package"] = packageName
        meta["running"] = isRunning
        meta["steps"] = currentSteps
        meta["cadence"] = currentCadence
        meta["speed"] = currentSpeed
        meta["heartRate"] = currentHeartRateBpm
        meta["hrStrategy"] = currentHeartRateStrategy
        meta["hrProfile"] = currentHeartRateProfile
        meta["wifiBlock"] = currentWifiBlockMode
        meta["paused"] = isPaused
        meta["bearing"] = currentBearing
        meta["satellites"] = currentSatellites
        meta["signalQuality"] = currentSignalQuality
        meta["hdop"] = currentHdop
        meta["accuracy"] = currentAccuracy
        meta["fixed"] = currentFixed
        meta["latBits"] = currentLatBits
        meta["lngBits"] = currentLngBits
        meta["altitude"] = currentAltitude
        // 计步基线跨代传递：漏掉会让热重载后步数回退到「从 0 起步」，
        // 目标 App 立刻算出负增量、计步卡 0。
        synchronized(stepLock) {
            meta["hwBaseSteps"] = hardwareBaseSteps
            meta["simBaseSteps"] = simSessionBaseSteps
            meta["lastReportedSteps"] = lastReportedStepCounter
        }

        registrations.clear()
        proxies.clear()
        stopWorker()
        isHotReloadPassThrough = false
        Log.i(TAG, "hot reload snapshot prepared: registrations=" + savedRegistrations.size)
        return arrayListOf<Any?>(meta, savedRegistrations)
    }

    /**
     * 取出 SensorHub 那一层状态。
     *
     * 热重载的 savedInstanceState 现在是 `[sensorState, gnssState]`
     * （GnssHub 也要跨代收尾），而 sensorState 本身又是 `[meta, registrations]`。
     * 这里按「首元素是不是 ArrayList」判断是否被包过一层，
     * 兼容升级前已经存下的旧形态。
     */
    private fun unwrapSensorState(state: Any?): ArrayList<*>? {
        val list = state as? ArrayList<*> ?: return null
        val first = list.getOrNull(0)
        return if (first is ArrayList<*>) first else list
    }

    /** 取出 GnssHub 那一层状态（未包装时为 null）。 */
    internal fun unwrapGnssState(state: Any?): Any? {
        val list = state as? ArrayList<*> ?: return null
        return if (list.getOrNull(0) is ArrayList<*>) list.getOrNull(1) else null
    }

    fun packageFromSavedState(state: Any?): String? {
        val meta = unwrapSensorState(state)?.getOrNull(0) as? Map<*, *> ?: return null
        return meta["package"] as? String
    }

    /**
     * 新代接管：恢复运行状态，并把旧代还原过的原始监听器重新换成新代代理。
     * 先移除原始监听器再注册代理，避免同一传感器出现双份回调。
     */
    fun restoreAfterHotReload(state: Any?, startWorker: Boolean) {
        try {
            // savedInstanceState 现在是 [sensorState, gnssState]，要先拆出 sensorState 那一层。
            val list = unwrapSensorState(state) ?: return
            val meta = list.getOrNull(0) as? Map<*, *> ?: return
            isRunning = meta["running"] as? Boolean ?: false
            currentSteps = (meta["steps"] as? Number)?.toLong() ?: 0L
            currentCadence = (meta["cadence"] as? Number)?.toFloat() ?: 172f
            currentSpeed = (meta["speed"] as? Number)?.toFloat() ?: 2.8f
            currentHeartRateBpm = (meta["heartRate"] as? Number)?.toInt() ?: 0
            currentHeartRateStrategy = meta["hrStrategy"] as? String ?: "SMART_PROTECT"
            currentHeartRateProfile = meta["hrProfile"] as? String ?: "STANDARD"
            currentWifiBlockMode = meta["wifiBlock"] as? String ?: "OFF"
            isPaused = meta["paused"] as? Boolean ?: false
            currentBearing = (meta["bearing"] as? Number)?.toFloat() ?: 0f
            currentSatellites = (meta["satellites"] as? Number)?.toInt() ?: 0
            currentSignalQuality = (meta["signalQuality"] as? Number)?.toInt() ?: 0
            currentHdop = (meta["hdop"] as? Number)?.toFloat() ?: 0f
            currentAccuracy = (meta["accuracy"] as? Number)?.toFloat() ?: 0f
            currentFixed = meta["fixed"] as? Boolean ?: false
            currentLatBits = (meta["latBits"] as? Number)?.toLong() ?: 0L
            currentLngBits = (meta["lngBits"] as? Number)?.toLong() ?: 0L
            currentAltitude = (meta["altitude"] as? Number)?.toFloat() ?: 0f
            synchronized(stepLock) {
                hardwareBaseSteps = (meta["hwBaseSteps"] as? Number)?.toLong() ?: 0L
                simSessionBaseSteps = (meta["simBaseSteps"] as? Number)?.toLong() ?: 0L
                lastReportedStepCounter = (meta["lastReportedSteps"] as? Number)?.toLong() ?: 0L
            }

            val savedRegistrations = list.getOrNull(1) as? List<*> ?: emptyList<Any?>()
            isHotReloadPassThrough = true
            try {
                for (item in savedRegistrations) {
                    val arr = item as? Array<*> ?: continue
                    val manager = arr.getOrNull(0) as? SensorManager ?: continue
                    val original = arr.getOrNull(1) as? SensorEventListener ?: continue
                    val sensor = arr.getOrNull(2) as? Sensor ?: continue
                    val samplingPeriodUs = (arr.getOrNull(3) as? Number)?.toInt()
                        ?: SensorManager.SENSOR_DELAY_NORMAL
                    val maxReportLatencyUs = (arr.getOrNull(4) as? Number)?.toInt() ?: -1
                    val handler = arr.getOrNull(5) as? Handler
                    val kind = (arr.getOrNull(6) as? Number)?.toInt() ?: 0
                    try {
                        // 只摘掉这一个传感器的原始注册，避免误伤同一 listener 上的其它传感器
                        manager.unregisterListener(original, sensor)
                        val proxy = getOrCreateProxy(original, sensor)
                        registerProxy(manager, proxy, sensor, samplingPeriodUs, maxReportLatencyUs, handler, kind)
                        registrations[ListenerSensorKey(original, sensor)] = SensorRegistration(
                            manager = manager,
                            original = original,
                            sensor = sensor,
                            samplingPeriodUs = samplingPeriodUs,
                            maxReportLatencyUs = maxReportLatencyUs,
                            handler = handler,
                            kind = kind,
                        )
                    } catch (t: Throwable) {
                        Log.w(TAG, "hot reload: re-register proxy failed: " + t.message)
                    }
                }
            } finally {
                isHotReloadPassThrough = false
            }
            if (startWorker && registrations.isNotEmpty()) {
                startWorkerIfNeeded()
            }
            Log.i(TAG, "hot reload restore done: registrations=" + registrations.size + ", running=" + isRunning)
        } catch (t: Throwable) {
            Log.e(TAG, "restoreAfterHotReload failed", t)
        }
    }

    @Suppress("DEPRECATION")
    private fun registerOriginal(reg: SensorRegistration) {
        val manager = reg.manager
        val listener = reg.original
        when (reg.kind) {
            1 -> reg.handler?.let { manager.registerListener(listener, reg.sensor, reg.samplingPeriodUs, it) }
                ?: manager.registerListener(listener, reg.sensor, reg.samplingPeriodUs)
            2 -> manager.registerListener(listener, reg.sensor, reg.samplingPeriodUs, reg.maxReportLatencyUs)
            3 -> reg.handler?.let {
                manager.registerListener(listener, reg.sensor, reg.samplingPeriodUs, reg.maxReportLatencyUs, it)
            } ?: manager.registerListener(listener, reg.sensor, reg.samplingPeriodUs)
            else -> manager.registerListener(listener, reg.sensor, reg.samplingPeriodUs)
        }
    }

    @Suppress("DEPRECATION")
    private fun registerProxy(
        manager: SensorManager,
        proxy: SensorEventListener,
        sensor: Sensor,
        samplingPeriodUs: Int,
        maxReportLatencyUs: Int,
        handler: Handler?,
        kind: Int,
    ) {
        when (kind) {
            1 -> handler?.let { manager.registerListener(proxy, sensor, samplingPeriodUs, it) }
                ?: manager.registerListener(proxy, sensor, samplingPeriodUs)
            2 -> manager.registerListener(proxy, sensor, samplingPeriodUs, maxReportLatencyUs)
            3 -> handler?.let {
                manager.registerListener(proxy, sensor, samplingPeriodUs, maxReportLatencyUs, it)
            } ?: manager.registerListener(proxy, sensor, samplingPeriodUs)
            else -> manager.registerListener(proxy, sensor, samplingPeriodUs)
        }
    }

    private data class SensorRegistration(
        val manager: SensorManager,
        val original: SensorEventListener,
        val sensor: Sensor,
        val samplingPeriodUs: Int,
        val maxReportLatencyUs: Int,
        val handler: Handler?,
        val kind: Int,
    )

    fun startWorkerIfNeeded() {
        if (workerStarted) return
        synchronized(this) {
            if (workerStarted) return
            workerStarted = true
            workerStopRequested = false

            val thread = Thread({
                Log.i(TAG, "SensorHub background worker thread started")
                while (!workerStopRequested) {
                    try {
                        val now = SystemClock.uptimeMillis()
                        // 1. 每 500ms 同步一次 GhostRun 主状态
                        if (now - lastSyncTime >= 500L) {
                            lastSyncTime = now
                            syncWithGhostRun()
                        }

                        // 2. 模拟运行时，以 40Hz (25ms) 高频分发合成运动事件
                        if (isRunning && proxies.isNotEmpty()) {
                            dispatchSyntheticEvents(now)
                        }

                        // 空闲时降到 4Hz：这个线程常驻在目标进程里，25ms 空转纯烧电。
                        Thread.sleep(if (isRunning && proxies.isNotEmpty()) 25L else 250L)
                    } catch (_: InterruptedException) {
                        break
                    } catch (t: Throwable) {
                        Log.w(TAG, "SensorHub worker error: " + t.message)
                        try { Thread.sleep(500L) } catch (_: Throwable) {}
                    }
                }
                Log.i(TAG, "SensorHub background worker thread stopped")
            // 线程名不能带项目特征：目标 App 扫 /proc/self/task/*/comm 时
            // "GhostRun-*" 一眼就暴露注入。改成系统里最常见的线程池命名。
            }, "pool-2-thread-1")
            thread.isDaemon = true
            workerThread = thread
            thread.start()
        }
    }

    /** 热重载前必须停掉模块自有线程；join 有上限，避免框架回调被卡死。 */
    private fun stopWorker() {
        workerStopRequested = true
        val thread = workerThread
        workerThread = null
        workerStarted = false
        if (thread != null) {
            try {
                thread.interrupt()
            } catch (_: Throwable) {
            }
            try {
                thread.join(1500L)
            } catch (_: Throwable) {
            }
        }
    }

    private fun syncWithGhostRun() {
        val context = getApplicationContext() ?: return

        // 1. 首选通道：StepProvider ContentProvider —— 直接读 GhostRun 的 prefs，实时且
        //    不依赖 WRITE_SECURE_SETTINGS。
        try {
            val uri = Uri.parse("content://" + com.ghostrun.app.BuildConfig.APPLICATION_ID + ".step_provider")
            val bundle = context.contentResolver.call(uri, "get_sim_state", null, null)
            if (bundle != null && bundle.getBoolean(com.ghostrun.app.provider.StepProvider.KEY_DENIED, false)) {
                // 用户已在作用域中显式取消授权：立即归零停止合成，禁止回退 RemotePreferences / Settings.Global。
                applySyncedState(
                    running = false,
                    paused = false,
                    steps = 0L,
                    cadence = 172f,
                    speed = 0f,
                    heartRate = 0,
                    hrStrategy = "SMART_PROTECT",
                    hrProfile = "STANDARD",
                    sourceLabel = "StepProvider(denied)",
                    // 必须显式归零：applySyncedState 的 wifiBlock 默认 null 表示「保持原值」，
                    // 授权被撤销后 HOOK_TARGET 会一直留在 currentWifiBlockMode 里。
                    wifiBlock = "OFF",
                )
                EnvPlaybackHooks.applyWire(null)
                return
            }
            if (bundle != null && bundle.containsKey("running")) {
                // 过期判定：GhostRun 进程活着但服务被杀时，prefs 里的 running 会一直是 true，
                // 不判过期就会一直「幽灵模拟」。0 = 旧版本没有该字段，维持旧行为。
                val updatedAt = bundle.getLong("updated_at", 0L)
                val ageMs = if (updatedAt > 0L) System.currentTimeMillis() - updatedAt else 0L
                val fresh = ageMs <= STALE_STATE_MS
                if (!fresh && System.currentTimeMillis() - lastStaleWarnAt > 10_000L) {
                    lastStaleWarnAt = System.currentTimeMillis()
                    Log.w(TAG, "StepProvider 状态已过期 ${ageMs}ms，按停止处理")
                }
                applySyncedState(
                    running = bundle.getBoolean("running", false) && fresh,
                    paused = bundle.getBoolean("paused", false) && fresh,
                    steps = bundle.getLong("steps", 0L),
                    cadence = bundle.getFloat("cadence", 172f),
                    speed = bundle.getFloat("speed", 2.8f),
                    heartRate = bundle.getInt("heart_rate", 0),
                    hrStrategy = bundle.getString("hr_strategy", "SMART_PROTECT") ?: "SMART_PROTECT",
                    hrProfile = bundle.getString("hr_profile", "STANDARD") ?: "STANDARD",
                    sourceLabel = "StepProvider",
                    // 状态过期时同样归零：模拟早已停了，不能继续伪装 WiFi 断开。
                    wifiBlock = if (fresh) bundle.getString("wifi_block", "OFF") ?: "OFF" else "OFF",
                    // #75：同一帧的定位/卫星状态，供 GnssStatus / NMEA / 罗盘合成
                    bearing = bundle.getFloat("frame_bearing", 0f),
                    satellites = bundle.getInt("satellites", 0),
                    signalQuality = bundle.getInt("signal_quality", 0),
                    hdop = bundle.getFloat("hdop", 0f),
                    accuracy = bundle.getFloat("accuracy", 0f),
                    fixed = bundle.getBoolean("fixed", false) && fresh,
                    latBits = bundle.getLong("frame_lat_bits", 0L),
                    lngBits = bundle.getLong("frame_lng_bits", 0L),
                    altitude = bundle.getFloat("frame_alt", 0f),
                )
                // #161：Wi-Fi / 基站环境回放载荷（服务已按路线位置解析完成）。
                EnvPlaybackHooks.applyWire(if (fresh) bundle.getString("env_wire", null) else null)
                return
            }
        } catch (_: Throwable) {
            // GhostRun 进程被杀 / Provider 不可用，继续尝试 RemotePreferences
        }

        // 2. 次选通道：libxposed API 102 RemotePreferences（仅作用域内目标进程可读，不经过系统全局设置）
        try {
            val remoteStr = remotePrefs?.getString(SimStateProtocol.REMOTE_STATE_KEY, null)
            val state = SimStateProtocol.decode(remoteStr)
            if (state != null) {
                applyDecodedState(state, sourceLabel = "RemotePreferences")
                // #161：环境回放载荷与模拟快照同通道，自带 updatedAtMs 过期判定。
                EnvPlaybackHooks.applyWire(remotePrefs?.getString(SimStateProtocol.REMOTE_ENV_KEY, null))
                return
            }
        } catch (t: Throwable) {
            Log.w(TAG, "syncWithGhostRun RemotePreferences failed: " + t.message)
        }

        // 3. 过渡期兜底通道：Settings.Global（无 XposedService 绑定且 Provider 不可用时启用）
        try {
            val stateStr = android.provider.Settings.Global.getString(
                context.contentResolver,
                SimStateProtocol.GLOBAL_KEY,
            )
            val state = SimStateProtocol.decode(stateStr)
            if (state != null) {
                applyDecodedState(state, sourceLabel = "Settings.Global")
                EnvPlaybackHooks.applyWire(null)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "syncWithGhostRun fallback Settings.Global failed: " + t.message)
        }
    }

    private fun applyDecodedState(
        state: com.ghostrun.core.sim.SimStateSnapshot,
        sourceLabel: String,
    ) {
        // 过期判定：GhostRun 被杀后持久化通道里的串会冻结在最后一帧，
        // 不做这个判定就会一直「幽灵模拟」。0 = 旧版无时间戳，维持旧行为。
        val ageMs = if (state.updatedAtMs > 0L) {
            System.currentTimeMillis() - state.updatedAtMs
        } else 0L
        val fresh = ageMs <= STALE_STATE_MS
        if (!fresh && System.currentTimeMillis() - lastStaleWarnAt > 10_000L) {
            lastStaleWarnAt = System.currentTimeMillis()
            Log.w(TAG, "$sourceLabel sim_state 已过期 ${ageMs}ms，按停止处理")
        }
        applySyncedState(
            running = state.running && fresh,
            paused = state.paused && fresh,
            steps = state.steps,
            cadence = state.cadenceSpm.toFloat(),
            speed = state.speedMps.toFloat(),
            heartRate = state.heartRateBpm,
            hrStrategy = state.heartRateStrategy,
            hrProfile = state.heartRateProfile,
            sourceLabel = sourceLabel,
            wifiBlock = null,
            bearing = state.bearingDeg.toFloat(),
            satellites = state.satellites,
            signalQuality = state.signalQuality,
            hdop = state.hdop.toFloat(),
            accuracy = state.accuracyMeters.toFloat(),
            fixed = state.fixed && fresh,
            latBits = state.latBits,
            lngBits = state.lngBits,
            altitude = state.altitudeMeters.toFloat(),
        )
    }

    private fun applySyncedState(
        running: Boolean,
        paused: Boolean,
        steps: Long,
        cadence: Float,
        speed: Float,
        heartRate: Int,
        hrStrategy: String,
        hrProfile: String,
        sourceLabel: String,
        wifiBlock: String? = null,
        bearing: Float = 0f,
        satellites: Int = 0,
        signalQuality: Int = 0,
        hdop: Float = 0f,
        accuracy: Float = 0f,
        fixed: Boolean = false,
        latBits: Long = 0L,
        lngBits: Long = 0L,
        altitude: Float = 0f,
    ) {
        if (wifiBlock != null) currentWifiBlockMode = wifiBlock
        val changed = isRunning != running ||
            isPaused != paused ||
            currentSteps != steps ||
            currentHeartRateBpm != heartRate ||
            currentHeartRateStrategy != hrStrategy ||
            currentHeartRateProfile != hrProfile

        // 必须在更新 isRunning / currentSteps 之前调用：会话基线要按「上一轮」的状态判定。
        onSimStepStateUpdated(running, steps)

        if (!running || paused) {
            nextStepDetectorDueUptime = 0L
        }
        isRunning = running
        isPaused = paused
        currentSteps = steps
        // 低于 20 spm 视为静止，归零而不是强夹到 60：否则 LINKED 模式下用户站着
        // 不动，模块仍按 60 spm 原地发假步。dispatchSyntheticEvents 用 20 作为
        // 运动判定阈值，两处必须一致。
        currentCadence = if (cadence < 20f) 0f else cadence.coerceIn(20f, 260f)
        currentSpeed = speed
        currentHeartRateBpm = heartRate
        currentHeartRateStrategy = hrStrategy
        currentHeartRateProfile = hrProfile
        currentBearing = normalizeBearing(bearing)
        currentSatellites = satellites.coerceIn(0, 32)
        currentSignalQuality = signalQuality.coerceIn(0, 3)
        currentHdop = hdop
        currentAccuracy = accuracy
        currentFixed = fixed
        currentLatBits = latBits
        currentLngBits = lngBits
        currentAltitude = altitude

        if (running && heartRate in 35..220) {
            heartRateHistory.record(System.currentTimeMillis(), heartRate)
        }

        if (changed) {
            Log.i(
                TAG,
                "Synced via " + sourceLabel + ": running=" + running + ", paused=" + paused +
                    ", steps=" + steps + ", cadence=" + cadence + ", hr=" + heartRate +
                    ", hrStrategy=" + hrStrategy + ", hrProfile=" + hrProfile +
                    ", sats=" + satellites + ", bearing=" + bearing,
            )
        }
    }

    private fun normalizeBearing(value: Float): Float {
        var d = value % 360f
        if (d < 0f) d += 360f
        return d
    }

    /**
     * 目标 App 的 listener 基本都在主线程注册，回调也应回到主线程；
     * 后台 worker 直接跨线程回调会让非线程安全的 App 出现竞态甚至崩溃。
     * 没有主 Looper（极少见的纯后台进程）时退回同步调用。
     */
    private fun deliverSensorEvent(listener: SensorEventListener, event: SensorEvent) {
        val handler = mainHandler
        if (handler == null || android.os.Looper.myLooper() === android.os.Looper.getMainLooper()) {
            try {
                listener.onSensorChanged(event)
            } catch (_: Throwable) {
            }
        } else {
            handler.post {
                try {
                    listener.onSensorChanged(event)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private val mainHandler: Handler? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        android.os.Looper.getMainLooper()?.let { Handler(it) }
    }

    private fun dispatchSyntheticEvents(nowUptime: Long) {
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val timeSec = SystemClock.elapsedRealtime() / 1000.0
        // 静止判定：LINKED 模式下真实步频为 0 表示用户停下来了。
        // 以前 cadence 被 coerceIn(60f, 260f) 强夹成 60 spm，站着不动也在原地
        // 继续发假步和摆动的加速度，目标 App 的「静止检测」会被骗过。
        val moving = currentCadence >= 20f
        val freq = if (moving) (currentCadence / 60.0).coerceIn(0.33, 4.5) else 0.0
        val phase = 2.0 * Math.PI * freq * timeSec

        // 步频周期 (ms) = 60000 / cadence；静止时不发步进事件。
        // 使用相位累加器（nextStepDetectorDueUptime += stepIntervalMs）消除 25ms 轮询丢余数导致的偏慢，
        // 并在长时间卡顿/后台冻结醒来时重锚定防暴发。
        val stepIntervalMs = if (moving) (1000.0 / freq).toLong().coerceIn(200L, 3000L) else Long.MAX_VALUE
        val shouldEmitStepDetector = if (!moving) {
            nextStepDetectorDueUptime = 0L
            false
        } else {
            if (nextStepDetectorDueUptime <= 0L) {
                nextStepDetectorDueUptime = nowUptime + stepIntervalMs
                false
            } else if (nowUptime >= nextStepDetectorDueUptime) {
                val lag = nowUptime - nextStepDetectorDueUptime
                nextStepDetectorDueUptime = if (lag > stepIntervalMs * 2L) {
                    nowUptime + stepIntervalMs
                } else {
                    nextStepDetectorDueUptime + stepIntervalMs
                }
                true
            } else {
                false
            }
        }

        val shouldEmitStepCounter = (currentSteps != lastStepCounterDispatched)
        val shouldEmitHeartRate = (currentHeartRateStrategy != "DISABLED" &&
            currentHeartRateBpm > 0 &&
            nowUptime - lastHeartRateDispatchTime >= 1000L)
        if (shouldEmitHeartRate) {
            lastHeartRateDispatchTime = nowUptime
        }

        val accelValues = floatArrayOf(
            (sin(phase * 0.5) * 1.6).toFloat(),
            (cos(phase) * 2.2).toFloat(),
            (9.8 + sin(phase) * 4.2).toFloat()
        )
        val linearAccelValues = floatArrayOf(
            (sin(phase * 0.5) * 1.6).toFloat(),
            (cos(phase) * 2.2).toFloat(),
            (sin(phase) * 4.2).toFloat()
        )
        val stepDetectorValues = floatArrayOf(1.0f)
        // 必须走单调基线：直接发 currentSteps（从 0 起步）会让开机走过路的 App
        // 算出负增量，计步卡在 0；停止模拟后又瞬间跳回真实累计值。
        val stepCounterValues = floatArrayOf(currentMonotonicStepCounter().toFloat())

        for (proxy in proxies.values) {
            try {
                when (proxy.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        // 静止时不发摆动的加速度，否则目标 App 的「静止检测」会被骗过。
                        if (moving) {
                            val event = SensorEventFactory.create(proxy.sensor, accelValues, nowNanos)
                            if (event != null) deliverSensorEvent(proxy.original, event)
                        }
                    }
                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        if (moving) {
                            val event = SensorEventFactory.create(proxy.sensor, linearAccelValues, nowNanos)
                            if (event != null) deliverSensorEvent(proxy.original, event)
                        }
                    }
                    Sensor.TYPE_STEP_DETECTOR -> {
                        if (shouldEmitStepDetector) {
                            val event = SensorEventFactory.create(proxy.sensor, stepDetectorValues, nowNanos)
                            if (event != null) deliverSensorEvent(proxy.original, event)
                        }
                    }
                    Sensor.TYPE_STEP_COUNTER -> {
                        if (shouldEmitStepCounter) {
                            val event = SensorEventFactory.create(proxy.sensor, stepCounterValues, nowNanos)
                            if (event != null) deliverSensorEvent(proxy.original, event)
                        }
                    }
                    Sensor.TYPE_HEART_RATE -> {
                        if (shouldEmitHeartRate) {
                            val hrValues = floatArrayOf(currentHeartRateBpm.toFloat())
                            val event = SensorEventFactory.create(proxy.sensor, hrValues, nowNanos)
                            if (event != null) {
                                deliverSensorEvent(proxy.original, event)
                                if (currentHeartRateBpm != lastLoggedHeartRateSensorBpm) {
                                    lastLoggedHeartRateSensorBpm = currentHeartRateBpm
                                    Log.i(TAG, "[Sensor] Dispatched TYPE_HEART_RATE: bpm=" + currentHeartRateBpm)
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        if (shouldEmitStepCounter) {
            lastStepCounterDispatched = currentSteps
        }
    }

    /**
     * 取当前进程的 Application Context。
     *
     * internal 而不是 private：[GnssHub] 热重载收尾时也要用（要把 LocationManager 里的
     * 代理换回原始回调），两处必须走同一套反射实现。
     */
    internal fun getApplicationContext(): Context? {
        return try {
            val clazz = Class.forName("android.app.ActivityThread")
            val method = clazz.getMethod("currentApplication")
            method.invoke(null) as? Context
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * 稳健的系统级 SensorEvent 反射构造工厂。
 * 适配全 Android 版本构造器签名 (4 参数、1 参数、0 参数)。
 */
internal object SensorEventFactory {
    private const val TAG = "GhostRunEventFactory"

    fun create(
        sensor: Sensor,
        values: FloatArray,
        timestamp: Long,
        accuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
    ): SensorEvent? {
        try {
            for (c in SensorEvent::class.java.declaredConstructors) {
                c.isAccessible = true
                val types = c.parameterTypes
                if (types.size == 4) {
                    return c.newInstance(sensor, accuracy, timestamp, values) as SensorEvent
                }
                if (types.size == 1 && (types[0] == Int::class.javaPrimitiveType || types[0] == java.lang.Integer::class.java)) {
                    val event = c.newInstance(values.size.coerceAtLeast(16)) as SensorEvent
                    event.sensor = sensor
                    event.accuracy = accuracy
                    event.timestamp = timestamp
                    System.arraycopy(values, 0, event.values, 0, minOf(values.size, event.values.size))
                    return event
                }
                if (types.isEmpty()) {
                    val event = c.newInstance() as SensorEvent
                    event.sensor = sensor
                    event.accuracy = accuracy
                    event.timestamp = timestamp
                    if (event.values != null) {
                        System.arraycopy(values, 0, event.values, 0, minOf(values.size, event.values.size))
                    }
                    return event
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "SensorEventFactory create failed", t)
        }
        return null
    }
}
