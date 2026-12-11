package com.ghostrun.app.xposed

import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.ghostrun.core.sim.GnssSynthesis
import com.ghostrun.core.sim.NmeaGenerator
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * #75：目标 App 的 GNSS 信号与 NMEA 补全。
 *
 * 现象：云职运动（com.yunzhi.tiyu）在模拟定位时「GNSS 信号」为空，关掉模拟就正常。
 *
 * 根因（Android 定位栈）：
 * - `LocationManager.addTestProvider("gps")` 会把真正的 GNSS Provider 从 `mProviderMap` 顶掉；
 *   目标 App 拿到的位置改由 MockProvider 提供，但 `GnssStatus` 回调来自
 *   `GnssStatusProvider` → GNSS HAL，只有真实引擎在跑才有卫星状态。
 *   引擎没有真实定位请求后停止上报，App 的卫星数/信号条就变成 0。
 * - `Location.extras` 里的 satellites/hdop 只有少数 App 会读；主流 SDK 走
 *   `registerGnssStatusCallback` 或 `addNmeaListener`，两者都拿不到数据。
 *
 * 修复：只在被 LSPosed 作用域覆盖的目标进程里，按 GhostRun 当前模拟帧合成：
 * 1. `GnssStatus`（卫星数/方位/高度角/信噪比/参与解算），1Hz 回调；
 * 2. NMEA（GGA/RMC/GSA/GSV），与 GnssStatus 同一片星空；
 * 3. `Location.isMock()` 返回 false，避免 App 因为 mock 标记直接丢弃这次定位。
 *
 * 不做的事：不碰系统全局 GNSS，不影响未作用域的 App；模拟停止即恢复真实回调。
 */
internal object GnssStatusHook {

    private const val TAG = "GhostRunGnss"

    fun install(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        installGnssStatusHooks(hookFn)
        installNmeaHooks(hookFn)
        installMockFlagHooks(hookFn)
        GnssHub.ensureTicker()
    }

    private fun installGnssStatusHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in LocationManager::class.java.declaredMethods) {
                when (method.name) {
                    "registerGnssStatusCallback" -> {
                        val callbackIndex = gnssCallbackIndex(method) ?: continue
                        hookFn(method, stableHookId(method), object : XposedInterface.Hooker {
                            override fun intercept(chain: XposedInterface.Chain): Any? {
                                val callback = chain.args.getOrNull(callbackIndex) as? GnssStatus.Callback
                                    ?: return chain.proceed()
                                // 不同重载把 Executor/Handler 放在 0 或 1；按类型取，避免把回调误当调度器。
                                val executor = chain.args.firstOrNull { it is Executor } as? Executor
                                val handler = chain.args.firstOrNull { it is Handler } as? Handler
                                val proxy = GnssHub.registerCallback(callback, executor, handler)
                                val newArgs = chain.args.toTypedArray()
                                newArgs[callbackIndex] = proxy
                                return chain.proceed(newArgs)
                            }
                        })
                        count++
                    }
                    "unregisterGnssStatusCallback" -> {
                        hookFn(method, stableHookId(method), object : XposedInterface.Hooker {
                            override fun intercept(chain: XposedInterface.Chain): Any? {
                                val callback = chain.args.getOrNull(0) as? GnssStatus.Callback
                                    ?: return chain.proceed()
                                val proxy = GnssHub.proxyFor(callback) ?: return chain.proceed()
                                GnssHub.unregisterCallback(callback)
                                val newArgs = chain.args.toTypedArray()
                                newArgs[0] = proxy
                                return chain.proceed(newArgs)
                            }
                        })
                        count++
                    }
                }
            }
            Log.i(TAG, "GnssStatus callback hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install GnssStatus hooks failed", t)
        }
    }

    private fun installNmeaHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in LocationManager::class.java.declaredMethods) {
                when (method.name) {
                    "addNmeaListener" -> {
                        val listenerIndex = nmeaListenerIndex(method) ?: continue
                        hookFn(method, stableHookId(method), object : XposedInterface.Hooker {
                            override fun intercept(chain: XposedInterface.Chain): Any? {
                                val listener = chain.args.getOrNull(listenerIndex) as? OnNmeaMessageListener
                                    ?: return chain.proceed()
                                val executor = chain.args.firstOrNull { it is Executor } as? Executor
                                val handler = chain.args.firstOrNull { it is Handler } as? Handler
                                val proxy = GnssHub.registerNmea(listener, executor, handler)
                                val newArgs = chain.args.toTypedArray()
                                newArgs[listenerIndex] = proxy
                                return chain.proceed(newArgs)
                            }
                        })
                        count++
                    }
                    "removeNmeaListener" -> {
                        hookFn(method, stableHookId(method), object : XposedInterface.Hooker {
                            override fun intercept(chain: XposedInterface.Chain): Any? {
                                val listener = chain.args.getOrNull(0) as? OnNmeaMessageListener
                                    ?: return chain.proceed()
                                val proxy = GnssHub.nmeaProxyFor(listener) ?: return chain.proceed()
                                GnssHub.removeNmea(listener)
                                val newArgs = chain.args.toTypedArray()
                                newArgs[0] = proxy
                                return chain.proceed(newArgs)
                            }
                        })
                        count++
                    }
                }
            }
            Log.i(TAG, "NMEA listener hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install NMEA hooks failed", t)
        }
    }

    /**
     * `Location.isMock()` / `isFromMockProvider()`：TestProvider 注入的位置在系统里带 mock 标记。
     * 目标 App 只要读到 true 就可能直接判定「这次定位不可信」，界面上的 GNSS 信号也会被清空。
     * 只在模拟运行期间返回 false，其余时间完全透传。
     */
    private fun installMockFlagHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in Location::class.java.declaredMethods) {
                if (method.parameterTypes.isNotEmpty()) continue
                if (method.name != "isMock" && method.name != "isFromMockProvider") continue
                hookFn(method, stableHookId(method), object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        // 模拟期间只要还在注入，就不能让 App 看到 mock 标记；
                        // 不用卫星数做前置条件，避免首批帧（卫星数还是 0）把标记漏出去。
                        if (SensorHub.isRunning) return false
                        return chain.proceed()
                    }
                })
                count++
            }
            Log.i(TAG, "Location mock-flag hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install Location mock-flag hooks failed", t)
        }
    }

    private fun gnssCallbackIndex(method: Method): Int? {
        val params = method.parameterTypes
        return when {
            params.size == 1 && params[0] == GnssStatus.Callback::class.java -> 0
            params.size == 2 && params[0] == GnssStatus.Callback::class.java -> 0
            params.size == 2 && params[0] == Executor::class.java && params[1] == GnssStatus.Callback::class.java -> 1
            else -> null
        }
    }

    private fun nmeaListenerIndex(method: Method): Int? {
        val params = method.parameterTypes
        return when {
            params.size == 1 && params[0] == OnNmeaMessageListener::class.java -> 0
            params.size == 2 && params[0] == OnNmeaMessageListener::class.java -> 0
            params.size == 2 && params[0] == Executor::class.java && params[1] == OnNmeaMessageListener::class.java -> 1
            else -> null
        }
    }

    private fun stableHookId(method: Method): String =
        "location." + method.name + "(" + method.parameterTypes.joinToString(",") { it.name } + ")"
}

/** GnssStatus.Callback 的代理：真实回调正常透传，模拟运行期间改成合成状态。 */
internal class GnssCallbackProxy(
    val original: GnssStatus.Callback,
    private val executor: Executor?,
    private val handler: Handler?,
) : GnssStatus.Callback() {

    /** 本轮模拟是否已经给 App 发过 onStarted/onFirstFix。 */
    @Volatile var startedSent: Boolean = false

    override fun onStarted() {
        // 模拟期间真实 GNSS 的启动回调一律压掉，由 1Hz 合成器统一发 onStarted/onFirstFix。
        if (!GnssHub.shouldSpoof()) original.onStarted()
    }

    override fun onStopped() {
        if (!GnssHub.shouldSpoof()) original.onStopped()
    }

    override fun onFirstFix(ttffMillis: Int) {
        if (!GnssHub.shouldSpoof()) original.onFirstFix(ttffMillis)
    }

    override fun onSatelliteStatusChanged(status: GnssStatus) {
        if (!GnssHub.shouldSpoof()) {
            original.onSatelliteStatusChanged(status)
            return
        }
        val synthetic = GnssHub.syntheticStatus()
        if (synthetic != null) {
            original.onSatelliteStatusChanged(synthetic)
        } else {
            original.onSatelliteStatusChanged(status)
        }
    }

    fun deliver(block: () -> Unit) {
        try {
            when {
                executor != null -> executor.execute(block)
                handler != null -> handler.post(block)
                else -> GnssHub.mainHandler.post(block)
            }
        } catch (t: Throwable) {
            Log.w("GhostRunGnss", "deliver callback failed: " + t.message)
        }
    }
}

/** OnNmeaMessageListener 的代理：真实 NMEA 在模拟期间丢弃，改发合成语句。 */
internal class NmeaListenerProxy(
    val original: OnNmeaMessageListener,
    private val executor: Executor?,
    private val handler: Handler?,
) : OnNmeaMessageListener {

    override fun onNmeaMessage(message: String?, timestamp: Long) {
        if (!GnssHub.shouldSpoof()) {
            original.onNmeaMessage(message, timestamp)
        }
    }

    fun deliver(block: () -> Unit) {
        try {
            when {
                executor != null -> executor.execute(block)
                handler != null -> handler.post(block)
                else -> GnssHub.mainHandler.post(block)
            }
        } catch (t: Throwable) {
            Log.w("GhostRunGnss", "deliver nmea failed: " + t.message)
        }
    }
}

/** 进程内 GNSS 合成中枢：1Hz 把 GnssStatus / NMEA 推给所有已注册的目标 App 回调。 */
internal object GnssHub {

    private const val TAG = "GhostRunGnssHub"

    val mainHandler: Handler = Handler(Looper.getMainLooper())

    private val callbacks = ConcurrentHashMap<GnssStatus.Callback, GnssCallbackProxy>()
    private val nmeaListeners = ConcurrentHashMap<OnNmeaMessageListener, NmeaListenerProxy>()

    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "GhostRun-Gnss").apply { isDaemon = true }
    }

    @Volatile private var tickerStarted = false
    @Volatile private var spoofingActive = false

    /** 合成状态每秒只构建一次，所有回调共享；构建失败后 30s 内不反复刷日志。 */
    @Volatile private var cachedStatus: GnssStatus? = null
    @Volatile private var cachedStatusAt: Long = 0L
    @Volatile private var builderFailed = false
    private var lastBuilderWarnAt = 0L

    fun shouldSpoof(): Boolean = SensorHub.isRunning && SensorHub.currentSatellites > 0 && SensorHub.currentFixed

    fun registerCallback(
        original: GnssStatus.Callback,
        executor: Executor?,
        handler: Handler?,
    ): GnssStatus.Callback {
        callbacks[original]?.let { return it }
        val proxy = GnssCallbackProxy(original, executor, handler)
        callbacks[original] = proxy
        return proxy
    }

    fun proxyFor(original: GnssStatus.Callback): GnssStatus.Callback? = callbacks[original]

    fun unregisterCallback(original: GnssStatus.Callback) {
        callbacks.remove(original)
    }

    fun registerNmea(
        original: OnNmeaMessageListener,
        executor: Executor?,
        handler: Handler?,
    ): OnNmeaMessageListener {
        nmeaListeners[original]?.let { return it }
        val proxy = NmeaListenerProxy(original, executor, handler)
        nmeaListeners[original] = proxy
        return proxy
    }

    fun nmeaProxyFor(original: OnNmeaMessageListener): OnNmeaMessageListener? = nmeaListeners[original]

    fun removeNmea(original: OnNmeaMessageListener) {
        nmeaListeners.remove(original)
    }

    fun ensureTicker() {
        if (tickerStarted) return
        tickerStarted = true
        try {
            scheduler.scheduleAtFixedRate({ tick() }, 1_000L, 1_000L, TimeUnit.MILLISECONDS)
            Log.i(TAG, "GNSS synthetic ticker started")
        } catch (t: Throwable) {
            Log.e(TAG, "start GNSS ticker failed", t)
        }
    }

    private fun tick() {
        try {
            if (!shouldSpoof()) {
                if (spoofingActive) {
                    // 模拟刚停：给 App 一个 onStopped，避免它还挂着「SSE 正在运行」的旧状态。
                    // 真实 GNSS 恢复后系统会重新下发 onStarted。
                    spoofingActive = false
                    for (proxy in callbacks.values) {
                        proxy.startedSent = false
                        proxy.deliver { proxy.original.onStopped() }
                    }
                }
                return
            }
            spoofingActive = true
            val status = syntheticStatus() ?: return

            for (proxy in callbacks.values) {
                proxy.deliver {
                    if (!proxy.startedSent) {
                        proxy.startedSent = true
                        proxy.original.onStarted()
                        proxy.original.onFirstFix(FIRST_FIX_TTFF_MS)
                    }
                    proxy.original.onSatelliteStatusChanged(status)
                }
            }

            // NMEA 的时间戳必须取同一个 UTC 毫秒值：
            // - OnNmeaMessageListener.onNmeaMessage 的 timestamp 按文档是 UTC 毫秒，
            //   以前传 elapsedRealtimeNanos()（开机纳秒），数值放大百万倍且与语句内的
            //   $GPGGA/$GPRMC 时间冲突，SDK 会直接丢弃或触发风控。
            val nowMs = System.currentTimeMillis()
            val messages = syntheticNmea(nowMs) ?: return
            for (proxy in nmeaListeners.values) {
                proxy.deliver {
                    for (message in messages) {
                        proxy.original.onNmeaMessage(message, nowMs)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "GNSS tick failed: " + t.message)
        }
    }

    /** 用当前模拟帧构造一片和轨迹同向的星空，翻译成 GnssStatus。 */
    fun syntheticStatus(): GnssStatus? {
        val now = SystemClock.elapsedRealtime()
        cachedStatus?.let { if (now - cachedStatusAt < STATUS_CACHE_MS) return it }
        if (builderFailed) return null

        val satellites = GnssSynthesis.satellites(
            count = SensorHub.currentSatellites,
            signalQuality = SensorHub.currentSignalQuality,
            bearingDeg = SensorHub.currentBearing.toDouble(),
            elapsedSeconds = now / 1000.0,
            seed = GNSS_SEED,
        )
        if (satellites.isEmpty()) return null

        return try {
            val builder = GnssStatus.Builder()
            for (sat in satellites) {
                // 12 参重载（API 30+）：星座类型, svid, cn0, 高度角, 方位角,
                // 有星历, 有历书, 参与解算, 有载波频率, 载波频率(Hz), 有基带 cn0, 基带 cn0
                //
                // 注意：这个重载是「星座在前、svid 在后」，且星历/历书的布尔顺序也是
                // hasEphemeris 在前。两个 int 与两个 boolean 类型完全相同，写反了编译器
                // 不会报错，只会让目标 App 拿到语义错误的 GnssStatus（见下方自检）。
                builder.addSatellite(
                    sat.constellationType,
                    sat.svid,
                    sat.cn0DbHz,
                    sat.elevationDeg,
                    sat.azimuthDeg,
                    sat.hasEphemerisData,
                    sat.hasAlmanacData,
                    sat.usedInFix,
                    true,
                    sat.carrierFrequencyHz,
                    false,
                    0f,
                )
            }
            val status = builder.build()
            // 自检：逐颗比对回读值，参数顺序写错时能立刻在日志里暴露（只报日志，不抛异常）。
            for (index in satellites.indices) {
                val sat = satellites[index]
                if (status.getConstellationType(index) != sat.constellationType ||
                    status.getSvid(index) != sat.svid
                ) {
                    if (now - lastBuilderWarnAt > 30_000L) {
                        lastBuilderWarnAt = now
                        Log.w(
                            TAG,
                            "synthetic GnssStatus mismatch: expect (type=" + sat.constellationType +
                                ", svid=" + sat.svid + "), got (type=" +
                                status.getConstellationType(index) + ", svid=" +
                                status.getSvid(index) + ")",
                        )
                    }
                    break
                }
            }
            cachedStatus = status
            cachedStatusAt = now
            status
        } catch (t: Throwable) {
            builderFailed = true
            if (now - lastBuilderWarnAt > 30_000L) {
                lastBuilderWarnAt = now
                Log.w(TAG, "build GnssStatus failed, fallback to real callback: " + t.message)
            }
            null
        }
    }

    /**
     * 与 GnssStatus 同一片星空的 NMEA；没有有效帧时返回 null。
     *
     * @param timeMillis 语句内 UTC 时间与回调 timestamp 共用的同一个毫秒值，
     *   由调用方传入以保证两处严格一致。
     */
    fun syntheticNmea(timeMillis: Long = System.currentTimeMillis()): List<String>? {
        if (SensorHub.currentSatellites <= 0) return null
        val sats = GnssSynthesis.satellites(
            count = SensorHub.currentSatellites,
            signalQuality = SensorHub.currentSignalQuality,
            bearingDeg = SensorHub.currentBearing.toDouble(),
            elapsedSeconds = SystemClock.elapsedRealtime() / 1000.0,
            seed = GNSS_SEED,
        )
        if (sats.isEmpty()) return null
        val lat = java.lang.Double.longBitsToDouble(SensorHub.currentLatBits)
        val lng = java.lang.Double.longBitsToDouble(SensorHub.currentLngBits)
        return NmeaGenerator.messages(
            latitude = lat,
            longitude = lng,
            altitudeMeters = SensorHub.currentAltitude.toDouble(),
            satellites = SensorHub.currentSatellites,
            hdop = SensorHub.currentHdop.toDouble(),
            signalQuality = SensorHub.currentSignalQuality,
            speedMps = SensorHub.currentSpeed.toDouble(),
            bearingDeg = SensorHub.currentBearing.toDouble(),
            timeMillis = timeMillis,
            sats = sats,
        )
    }

    private const val STATUS_CACHE_MS = 900L
    private const val FIRST_FIX_TTFF_MS = 1_200
    private const val GNSS_SEED = 20261208L
}
