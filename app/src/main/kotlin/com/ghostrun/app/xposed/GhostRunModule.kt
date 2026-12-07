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
import android.os.SystemClock
import android.util.Log
import com.ghostrun.core.sim.HeartRateHistoryBuffer
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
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
            Log.i(TAG, "Target package ready, installing sensor & Health Connect hooks: $packageName")
            installSensorHooks()
            try {
                installWifiHooks()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to install wifi hooks", t)
            }
            HealthConnectHeartRateHook.install { method, hooker ->
                hook(method).intercept(hooker)
            }
            // 立即唤醒 SensorHub 工作线程以尽早打通跨进程 IPC 链路
            SensorHub.startWorkerIfNeeded()
        }
    }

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
                    hook(method).intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            val originalListener = chain.args.getOrNull(0) as? SensorEventListener
                            val sensor = chain.args.getOrNull(1) as? Sensor

                            // 防重复代理：已是代理实例直接透传
                            if (originalListener is GhostRunSensorProxy) {
                                return chain.proceed()
                            }

                            if (originalListener != null && sensor != null && isMotionSensor(sensor)) {
                                Log.i(TAG, "Intercepted registerListener for motion sensor: type=" + sensor.type + ", name=" + sensor.name)
                                val proxy = SensorHub.getOrCreateProxy(originalListener, sensor)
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
                    hook(method).intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            val originalListener = chain.args.getOrNull(0) as? SensorEventListener
                            if (originalListener is GhostRunSensorProxy) {
                                return chain.proceed()
                            }
                            if (originalListener != null) {
                                val proxy = SensorHub.removeProxy(originalListener)
                                if (proxy != null) {
                                    val newArgs = chain.args.toTypedArray()
                                    newArgs[0] = proxy
                                    return chain.proceed(newArgs)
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
                            hook(method).intercept(object : XposedInterface.Hooker {
                                override fun intercept(chain: XposedInterface.Chain): Any? {
                                    if (SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
                                    return false
                                }
                            })
                            count++
                        }
                        "getWifiState" -> {
                            hook(method).intercept(object : XposedInterface.Hooker {
                                override fun intercept(chain: XposedInterface.Chain): Any? {
                                    if (SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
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
                    hook(method).intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            if (SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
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
                    hook(method).intercept(object : XposedInterface.Hooker {
                        override fun intercept(chain: XposedInterface.Chain): Any? {
                            if (SensorHub.currentWifiBlockMode != "HOOK_TARGET") return chain.proceed()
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
                Uri.parse("content://com.ghostrun.app.step_provider"),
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

        /** 用户指定的核心目标包名：云职体育 / 云智体育 */
        const val TARGET_YUNZHI = "com.yunzhi.tiyu"

        /** 预设常见运动打卡应用列表 */
        val PRESET_TARGETS = listOf(
            TARGET_YUNZHI,
            "com.lptyu.tanke",      // 步道乐跑
            "com.keep.keep",        // Keep
            "com.yuedong.sport",    // 悦动圈
            "com.codoon.gps",       // 咕咚
        )

        fun isMotionSensor(sensor: Sensor): Boolean {
            return sensor.type == Sensor.TYPE_STEP_COUNTER ||
                   sensor.type == Sensor.TYPE_STEP_DETECTOR ||
                   sensor.type == Sensor.TYPE_ACCELEROMETER ||
                   sensor.type == Sensor.TYPE_LINEAR_ACCELERATION ||
                   sensor.type == Sensor.TYPE_HEART_RATE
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
        if (SensorHub.isRunning) {
            when (event.sensor.type) {
                Sensor.TYPE_STEP_COUNTER -> {
                    val liveSteps = SensorHub.currentSteps
                    if (liveSteps > 0L) {
                        event.values[0] = liveSteps.toFloat()
                    }
                }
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
            }
        }
        original.onSensorChanged(event)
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
    private val proxies = ConcurrentHashMap<SensorEventListener, GhostRunSensorProxy>()

    @Volatile var isRunning: Boolean = false
    @Volatile var currentSteps: Long = 0L
    @Volatile var currentCadence: Float = 172f
    @Volatile var currentSpeed: Float = 2.8f
    @Volatile var currentHeartRateBpm: Int = 0
    @Volatile var currentHeartRateStrategy: String = "SMART_PROTECT"
    @Volatile var currentHeartRateProfile: String = "STANDARD"
    @Volatile var currentWifiBlockMode: String = "OFF"

    private val heartRateHistory = HeartRateHistoryBuffer()

    private var workerStarted = false
    private var lastSyncTime = 0L
    private var lastStepDetectorTime = 0L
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
        return proxies.computeIfAbsent(original) {
            GhostRunSensorProxy(original, sensor)
        }
    }

    fun removeProxy(original: SensorEventListener): GhostRunSensorProxy? {
        return proxies.remove(original)
    }

    fun startWorkerIfNeeded() {
        if (workerStarted) return
        synchronized(this) {
            if (workerStarted) return
            workerStarted = true

            Thread({
                Log.i(TAG, "SensorHub background worker thread started")
                while (true) {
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

                        Thread.sleep(25L)
                    } catch (_: InterruptedException) {
                        break
                    } catch (t: Throwable) {
                        Log.w(TAG, "SensorHub worker error: " + t.message)
                        try { Thread.sleep(500L) } catch (_: Throwable) {}
                    }
                }
            }, "GhostRun-SensorHub").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun syncWithGhostRun() {
        val context = getApplicationContext() ?: return

        // 1. 首选通道：StepProvider ContentProvider —— 直接读 GhostRun 的 prefs，实时且
        //    不依赖 WRITE_SECURE_SETTINGS。即使全局串因缺权限而冻结，也能拿到正确步频。
        try {
            val uri = Uri.parse("content://com.ghostrun.app.step_provider")
            val bundle = context.contentResolver.call(uri, "get_sim_state", null, null)
            if (bundle != null && bundle.containsKey("running")) {
                applySyncedState(
                    running = bundle.getBoolean("running", false),
                    steps = bundle.getLong("steps", 0L),
                    cadence = bundle.getFloat("cadence", 172f),
                    speed = bundle.getFloat("speed", 2.8f),
                    heartRate = bundle.getInt("heart_rate", 0),
                    hrStrategy = bundle.getString("hr_strategy", "SMART_PROTECT") ?: "SMART_PROTECT",
                    hrProfile = bundle.getString("hr_profile", "STANDARD") ?: "STANDARD",
                    sourceLabel = "StepProvider",
                    wifiBlock = bundle.getString("wifi_block", "OFF") ?: "OFF",
                )
                return
            }
        } catch (_: Throwable) {
            // GhostRun 进程被杀 / Provider 不可用，回退到 Settings.Global
        }

        // 2. 备选通道：Settings.Global（需要 App 持有 WRITE_SECURE_SETTINGS；权限缺失时可能陈旧）
        try {
            val stateStr = android.provider.Settings.Global.getString(
                context.contentResolver,
                "ghostrun_sim_state"
            )
            if (!stateStr.isNullOrBlank()) {
                val parts = stateStr.split(",")
                if (parts.size >= 4) {
                    applySyncedState(
                        running = (parts[3] == "1"),
                        steps = parts[0].toLongOrNull() ?: 0L,
                        cadence = parts[1].toFloatOrNull() ?: 172f,
                        speed = parts[2].toFloatOrNull() ?: 2.8f,
                        heartRate = parts.getOrNull(4)?.toIntOrNull() ?: 0,
                        hrStrategy = parts.getOrNull(5)?.takeIf { it.isNotBlank() } ?: "SMART_PROTECT",
                        hrProfile = parts.getOrNull(6)?.takeIf { it.isNotBlank() } ?: "STANDARD",
                        sourceLabel = "Settings.Global",
                        wifiBlock = null,
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "syncWithGhostRun fallback Settings.Global failed: " + t.message)
        }
    }

    private fun applySyncedState(
        running: Boolean,
        steps: Long,
        cadence: Float,
        speed: Float,
        heartRate: Int,
        hrStrategy: String,
        hrProfile: String,
        sourceLabel: String,
        wifiBlock: String? = null,
    ) {
        if (wifiBlock != null) currentWifiBlockMode = wifiBlock
        val changed = isRunning != running ||
            currentSteps != steps ||
            currentHeartRateBpm != heartRate ||
            currentHeartRateStrategy != hrStrategy ||
            currentHeartRateProfile != hrProfile

        isRunning = running
        currentSteps = steps
        currentCadence = cadence.coerceIn(60f, 260f)
        currentSpeed = speed
        currentHeartRateBpm = heartRate
        currentHeartRateStrategy = hrStrategy
        currentHeartRateProfile = hrProfile

        if (running && heartRate in 35..220) {
            heartRateHistory.record(System.currentTimeMillis(), heartRate)
        }

        if (changed) {
            Log.i(
                TAG,
                "Synced via " + sourceLabel + ": running=" + running + ", steps=" + steps + ", cadence=" + cadence + ", hr=" + heartRate + ", hrStrategy=" + hrStrategy + ", hrProfile=" + hrProfile
            )
        }
    }

    private fun dispatchSyntheticEvents(nowUptime: Long) {
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val timeSec = SystemClock.elapsedRealtime() / 1000.0
        val freq = (currentCadence / 60.0).coerceIn(1.0, 4.5)
        val phase = 2.0 * Math.PI * freq * timeSec

        // 步频周期 (ms) = 60000 / cadence
        val stepIntervalMs = (60000.0 / freq / 60.0).toLong().coerceIn(200L, 1000L)
        val shouldEmitStepDetector = (nowUptime - lastStepDetectorTime >= stepIntervalMs)
        if (shouldEmitStepDetector) {
            lastStepDetectorTime = nowUptime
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
        val stepCounterValues = floatArrayOf(currentSteps.toFloat())

        for (proxy in proxies.values) {
            try {
                when (proxy.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        val event = SensorEventFactory.create(proxy.sensor, accelValues, nowNanos)
                        if (event != null) proxy.original.onSensorChanged(event)
                    }
                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        val event = SensorEventFactory.create(proxy.sensor, linearAccelValues, nowNanos)
                        if (event != null) proxy.original.onSensorChanged(event)
                    }
                    Sensor.TYPE_STEP_DETECTOR -> {
                        if (shouldEmitStepDetector) {
                            val event = SensorEventFactory.create(proxy.sensor, stepDetectorValues, nowNanos)
                            if (event != null) proxy.original.onSensorChanged(event)
                        }
                    }
                    Sensor.TYPE_STEP_COUNTER -> {
                        if (shouldEmitStepCounter) {
                            val event = SensorEventFactory.create(proxy.sensor, stepCounterValues, nowNanos)
                            if (event != null) proxy.original.onSensorChanged(event)
                        }
                    }
                    Sensor.TYPE_HEART_RATE -> {
                        if (shouldEmitHeartRate) {
                            val hrValues = floatArrayOf(currentHeartRateBpm.toFloat())
                            val event = SensorEventFactory.create(proxy.sensor, hrValues, nowNanos)
                            if (event != null) {
                                proxy.original.onSensorChanged(event)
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

    private fun getApplicationContext(): Context? {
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
