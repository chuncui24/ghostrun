package com.ghostrun.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import com.ghostrun.app.MainActivity
import com.ghostrun.app.R
import com.ghostrun.app.data.ElevationProfileCache
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.util.WifiRootController
import com.ghostrun.app.xposed.XposedManager
import com.ghostrun.core.elevation.ElevationProfile
import com.ghostrun.core.env.EnvPlayback
import com.ghostrun.core.env.EnvSpoofMode
import com.ghostrun.core.env.EnvWire
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.elevation.ElevationSampler
import com.ghostrun.core.elevation.OpenMeteoElevationClient
import com.ghostrun.core.route.Track
import androidx.core.content.ContextCompat
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SimulationConfig
import com.ghostrun.core.sim.GnssState
import com.ghostrun.core.sim.SimStateProtocol
import com.ghostrun.core.sim.SimStateSnapshot
import java.util.Locale
import kotlin.math.roundToInt
import com.ghostrun.core.sim.SimFrame
import com.ghostrun.core.sim.SpeedProfile
import com.ghostrun.core.sim.TrackSimulator

/**
 * 模拟定位前台服务。
 *
 * 设计要点（对应原工具的三个痛点）：
 *
 * 1. **状态落盘**：进程被回收后 `START_STICKY` 会重启服务，
 *    如果 intent 为 null 就注入默认坐标，轨迹会瞬间跳到济南。
 *    这里把进度写进 SharedPreferences，重启后从上次位置继续；
 *    没有有效路线时**拒绝注入**，而不是注入默认点。
 *
 * 2. **独立 HandlerThread**：引擎跑在自己的线程上，
 *    界面销毁不影响模拟继续跑（原工具跑在 Activity 的主线程 Handler 上）。
 *
 * 3. **GNSS 噪声**：卫星数/HDOP/精度按 `GnssNoise` 模型抖动，
 *    不是写死的常量。
 */
class MockLocationService : Service() {

    private lateinit var locationManager: LocationManager
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var settingsStore: com.ghostrun.app.data.SettingsStore
    private lateinit var handlerThread: HandlerThread
    private lateinit var handler: Handler
    private var wakeLock: PowerManager.WakeLock? = null

    /** Test Provider 注册管理（必须先 register 才能 inject）。 */
    private var providerManager: com.ghostrun.app.location.TestProviderManager? = null

    /** 真实跑步步频追踪（LINKED 模式，ACTIVITY_RECOGNITION + 步数传感器）。 */
    private var cadenceTracker: com.ghostrun.app.location.SensorCadenceTracker? = null

    /**
     * 路线是否自然跑完。
     *
     * 跑完后 `onDestroy()` 必须走「只释放资源、不清零进度」的分支：
     * `shutdownInternal()` 里的 `stopLoop(resetProgress = true)` 会把里程/步数清零，
     * 用户跑完一条路线后看到的却是 0。
     */
    @Volatile
    private var finishedNaturally = false

    // 下面这些字段同时被主线程（onStartCommand / onDestroy）和 HandlerThread（tick）读写，
    // 不加 @Volatile 时跨线程可见性没有保证：主线程刚停掉循环，tick 可能还在按旧值注入。
    /** 路线模拟器（null = 没有可跑的路线）。 */
    @Volatile
    private var simulator: TrackSimulator? = null

    @Volatile
    private var config: SimulationConfig = SimulationConfig()
    /** 通知样式：实况通知 / 小米超级岛二选一（设置页「通知」）。 */
    @Volatile
    private var notificationStyle: NotificationStyle = NotificationStyle.LIVE_UPDATE
    @Volatile
    private var latestHeartRateBpm: Int = 0
    @Volatile
    private var running = false
    @Volatile
    private var paused = false
    @Volatile
    private var startedByUser = false
    /** WiFi 反检测策略：SYSTEM_OFF 时由 WifiRootController 关闭/恢复整机 WiFi。 */
    @Volatile
    private var wifiBlockMode = WifiBlockMode.OFF
    /** 仅在缺 WRITE_SECURE_SETTINGS 时警告一次，避免每秒刷日志。 */
    private var warnedNoSecureSettings = false
    /** 最近一次已应用的 WiFi 策略，避免每次 UPDATE_CONFIG 重复 su。 */
    @Volatile
    private var appliedWifiMode: WifiBlockMode? = null
    /** 联动遥测日志节流。 */
    @Volatile
    private var lastLinkTelemetryAt = 0L
    /** 上一帧的真实时间戳（elapsedRealtime），用于算真实 dt；0 表示还没跑过。 */
    @Volatile
    private var lastTickAt = 0L
    /** Settings.Global 跨进程串的写入节流。 */
    @Volatile
    private var lastGlobalWriteAt = 0L
    /** 记录本次进程是否曾向 Settings.Global 写入过非空模拟态，便于切换至 RemotePreferences 时清残留。 */
    private var wroteGlobalState = false
    /** Android 16+ 实况通知（Live Updates）是否可用：系统支持且用户没关。 */
    private var liveUpdateSupported = false
    /** 实况通知进度刷新节流，避免 1Hz 通知刷新把 SystemUI 打满。 */
    @Volatile
    private var lastNotificationUpdateAt = 0L
    /** 小米超级岛（HyperOS 3）是否可用：只在开机探测一次，反射不便宜。 */
    private var islandSupported = false
    /** 岛的刷新节流：比实况通知更慢，避免岛在状态栏反复重排。 */
    @Volatile
    private var lastIslandUpdateAt = 0L

    // ---- 实时帧快照（#75）----
    // Xposed 模块在目标进程里需要和注入 Location 同一帧的坐标/航向/卫星状态，
    // 才能同时伪造 GnssStatus / NMEA / 罗盘，避免「地图上在跑、罗盘朝别处」。
    @Volatile
    private var latestPoint: GeoPoint? = null
    @Volatile
    private var latestGnss: GnssState = GnssState.STATIONARY
    @Volatile
    private var latestBearingDeg: Double = 0.0
    @Volatile
    private var latestSpeedMps: Double = 0.0

    /** 已成功套用真实海拔剖面的路线 id；同一条路线不重复请求。 */
    @Volatile
    private var elevationAppliedTrackId: String? = null

    /** 正在拉取海拔剖面的路线 id；避免同一条路线并发重复请求。 */
    @Volatile
    private var elevationInFlightTrackId: String? = null

    /**
     * 主线程 Handler：引擎线程要弹 Toast / stopSelf 时用它投递回主线程。
     */
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * 后台拉一次真实地形海拔剖面（免 Key 的 Open-Meteo），成功后套到 [target] 上。
     *
     * - 联网与解析都在独立线程做，绝不阻塞引擎线程与启动流程；
     * - 任何失败（离线 / 超时 / 响应畸形）都只写日志，模拟器继续用
     *   `SimulationConfig.baseAltitudeMeters` 平海拔，行为不回归；
     * - 拉回来时若模拟器已被换掉或路线已变，直接丢弃这份剖面，
     *   避免把旧路线的海拔套到新路线上（AGENTS.md §3.4：闭环轨迹只认一个真源）；
     * - 只在用户启动/续跑模拟时触发，不做轮询。
     */
    private fun requestElevationProfile(track: Track, target: TrackSimulator) {
        if (!track.isUsable()) return
        if (elevationAppliedTrackId == track.id || elevationInFlightTrackId == track.id) return
        elevationInFlightTrackId = track.id
        val trackId = track.id
        Thread({
            val samples = ElevationSampler.sampleTrack(track)
            val cacheKey = ElevationProfileCache.fingerprint(samples)
            var fromCache = false
            var profile: ElevationProfile? = null
            // 1. 先看本地缓存：同一条几何（指纹一致）直接复用上次成功拉到的剖面，
            //    离线 / Open-Meteo 不可达时也有真实爬升，而不是退回平海拔。
            val cached = ElevationProfileCache.load(applicationContext, cacheKey)
            if (cached != null) {
                profile = ElevationProfile.of(cached)
                fromCache = profile != null
            }
            // 2. 没有缓存才联网；失败只写日志，继续用平海拔。
            var fetched: List<Double>? = null
            if (profile == null) {
                fetched = try {
                    OpenMeteoElevationClient.fetchElevations(samples)
                } catch (t: Throwable) {
                    android.util.Log.w(TAG, "elevation fetch failed", t)
                    null
                }
                profile = fetched?.let { ElevationProfile.of(it) }
            }
            val fetchedSamples = fetched
            postToEngine {
                elevationInFlightTrackId = null
                val sim = simulator
                val resolved = profile
                if (resolved == null) {
                    android.util.Log.w(TAG, "elevation unavailable, keep flat altitude")
                    return@postToEngine
                }
                if (sim !== target || sim.track.id != trackId) {
                    android.util.Log.i(TAG, "elevation profile dropped: simulator or track changed")
                    return@postToEngine
                }
                sim.setElevationProfile(resolved)
                elevationAppliedTrackId = trackId
                if (!fromCache && fetchedSamples != null) {
                    ElevationProfileCache.save(applicationContext, cacheKey, fetchedSamples)
                }
                android.util.Log.i(
                    TAG,
                    "elevation profile applied: ${resolved.sampleCount} samples" +
                        if (fromCache) " (offline cache)" else "",
                )
            }
        }, "GhostRunElevation").apply { isDaemon = true }.start()
    }

    /**
     * 把对 simulator / providerManager / cadenceTracker 的读写串行到引擎线程。
     *
     * 这些对象都不是线程安全的，而 tick 跑在 handlerThread、命令处理跑在主线程，
     * 两边并发读写会破坏随机源与进度状态。已在引擎线程上时直接执行，避免多余投递。
     */
    private fun postToEngine(block: () -> Unit) {
        if (!::handler.isInitialized ||
            android.os.Looper.myLooper() == handlerThread.looper
        ) {
            block()
        } else {
            handler.post(block)
        }
    }

    /**
     * 同步在引擎线程执行，用于 onDestroy / onTaskRemoved 的收尾。
     *
     * 必须等收尾跑完再让 Service 真正销毁，否则 tick 可能还在用已经 unregister 的
     * provider 注入坐标。带超时：引擎线程卡住时宁可跳过收尾也不能 ANR。
     */
    private fun runOnEngineBlocking(timeoutMs: Long = 1_000L, block: () -> Unit) {
        if (!::handler.isInitialized || !handlerThread.isAlive ||
            android.os.Looper.myLooper() == handlerThread.looper
        ) {
            block()
            return
        }
        val latch = java.util.concurrent.CountDownLatch(1)
        val posted = handler.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        if (posted) {
            runCatching {
                latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // 上次若异常退出没来得及恢复 WiFi，这里先自愈，再谈后续策略
        WifiRootController.restoreIfLeftover(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        settingsStore = com.ghostrun.app.data.SettingsStore(this)

        handlerThread = HandlerThread("GhostRunMockLocation", Process.THREAD_PRIORITY_FOREGROUND)
        handlerThread.start()
        handler = Handler(handlerThread.looper)

        // Provider 注册与进度恢复都丢到引擎线程：addTestProvider 是 Binder 调用，
        // 在主线程上系统繁忙时会卡住甚至 ANR。
        // handler 是 FIFO，onCreate 投递的块一定先于后续 onStartCommand 投递的块执行，
        // 所以命令处理时 providerManager 一定已经就绪。
        postToEngine {
            // 注册模拟 Provider（仅在非路径录制状态下注册，录制期间严禁注入）
            val pm = com.ghostrun.app.location.TestProviderManager(locationManager)
            providerManager = pm
            if (!RouteRecordingService.isServiceActive.value) {
                // 进程级兜底：register() 内部先 removeTestProvider 再 add（§3.5），
                // 即使上次崩溃/被杀残留了 provider，本次启动也会一并清掉。
                val registered = pm.register()
                if (registered) {
                    showProviderToast("模拟定位已就绪（gps + network）")
                } else {
                    android.util.Log.e(TAG, "failed to register test provider — mock location permission not granted?")
                    // 报忧：注册失败用户必须知道，否则会以为在跑但实际没注入
                    showProviderToast("模拟位置权限未授予，无法注入定位")
                }
            } else {
                // 录制态下不注册，但要显式清掉可能残留的旧 provider，避免无人收尾
                try {
                    pm.unregister()
                } catch (_: Throwable) {
                }
            }
            restoreOrLoadConfig()
        }

        createNotificationChannel()
        liveUpdateSupported = LiveUpdate.isSupported(this)
        islandSupported = HyperIsland.isSupported()
        notificationStyle = settingsStore.notificationStyle
        if (islandSupported) {
            // 只查协议版本；canShowFocus 是 ContentProvider 调用，别在主线程碰。
            android.util.Log.i(TAG, "hyper island supported: protocol=${HyperIsland.focusProtocol(this)}")
        }
        startForeground(NOTIFICATION_ID, buildNotification("准备中"))

        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 全部命令处理都丢到引擎线程，与 tick 串行（simulator / providerManager 都不是
        // 线程安全的）。intent 必须在主线程先拷贝一份：post 之后原 Intent 对象可能被复用。
        if (intent == null) {
            // intent 为 null 说明是被系统重新拉起（非用户主动启动）。
            // 绝不能因 sticky 复活去 register 一个「该停止」的 provider，也不注入默认坐标（§3.3）。
            postToEngine { resumeAfterSystemRestart() }
            // 统一返回 STICKY：真正「没得续跑」的分支会在引擎线程里 stopSelf()，
            // stopSelf 优先于 STICKY，不会被系统反复拉起。
            return START_STICKY
        }

        val intentCopy = Intent(intent)
        postToEngine { handleAction(intentCopy) }
        return START_NOT_STICKY
    }

    /** 命令处理本体，只在引擎线程上执行。 */
    private fun handleAction(intent: Intent) {
        when (intent.action) {
            ACTION_UPDATE_CONFIG -> {
                val prevProfileEnabled = config.speedProfileEnabled
                config = readConfigFromIntent(intent, config)
                readWifiBlockMode(intent)
                applyWifiPolicy()
                simulator?.let { sim ->
                    if (config.speedProfileEnabled != prevProfileEnabled) {
                        val trackJson = prefs.getString(SettingsStore.KEY_SIM_TRACK_JSON, null)
                        val track = trackJson?.let { runCatching { com.ghostrun.core.io.TrackJsonCodec.decode(it) }.getOrNull() }
                        sim.setSpeedProfile(
                            if (config.speedProfileEnabled && track != null && track.isUsable()) {
                                SpeedProfile.forTrack(track, config.loopCount, config.speedProfileCompensate)
                            } else {
                                null
                            },
                        )
                    }
                    sim.updateConfig(config)
                }
                // 运行中切配速模式必须同步启停传感器：否则切到 LINKED 不生效、
                // 切走时传感器继续监听（后台耗电）。
                if (!syncCadenceTracker()) {
                    stopLoop(resetProgress = false)
                    stopSelf()
                    return
                }
                lastGlobalWriteAt = 0L
                saveProgress()
                publishProgress()
                broadcastState()
                // 设置页改了通知样式时立刻换卡片；其余配置更新不动通知，避免滑条拖动时反复重发。
                if (refreshNotificationStyle()) syncNotificationMode()
            }

            ACTION_START -> {
                // 阶段 1：开始模拟前，把还在跑旧代模块的目标进程静默热重载一次。
                // 冷却 / 退避 / 永久跳过都在 XposedManager 里，不会卡住启动。
                com.ghostrun.app.xposed.XposedManager.autoHotReloadIfNeeded("sim-start")
                if (RouteRecordingService.isServiceActive.value) {
                    android.util.Log.w(TAG, "refuse ACTION_START: route recording is active")
                    stopLoop(resetProgress = false)
                    stopSelf()
                    return
                }
                if (providerManager?.isGpsReady != true) {
                    providerManager?.register()
                }
                val trackJson = intent.getStringExtra(EXTRA_TRACK_JSON)
                if (trackJson.isNullOrBlank()) {
                    // 没有路线就拒绝启动，绝不能注入默认坐标
                    stopSelf()
                    return
                }

                try {
                    val track = com.ghostrun.core.io.TrackJsonCodec.decode(trackJson)
                    if (!track.isUsable()) {
                        stopSelf()
                        return
                    }
                    config = readConfigFromIntent(intent, settingsStore.toSimulationConfig())
                    // 路线自带参数（PR-A）：逐项覆盖全局，缺失/非法项回退全局。
                    // 只在启动时套用；运行中的 ACTION_UPDATE_CONFIG 仍以用户滑条为准。
                    track.profile?.let { profile -> config = profile.applyTo(config) }
                    readWifiBlockMode(intent)
                    applyWifiPolicy()
                    // 新一轮开始：上一轮的「自然跑完」状态作废，onDestroy 恢复成完整收尾。
                    finishedNaturally = false
                    paused = false
                    _speedHistory.value = emptyList()
                    simulator = TrackSimulator(track, config)
                    // 弯道减速 + 起停加减速：系数同时作用于速度与步频，保持配速/步频自洽。
                    simulator?.setSpeedProfile(
                        if (config.speedProfileEnabled) {
                            SpeedProfile.forTrack(track, config.loopCount, config.speedProfileCompensate)
                        } else {
                            null
                        },
                    )
                    // LINKED：把真实步频传感器接到模拟器上（startLoop 之前）
                    if (!syncCadenceTracker()) {
                        stopLoop(resetProgress = false)
                        stopSelf()
                        return
                    }
                    latestHeartRateBpm = simulator?.currentHeartRateBpm ?: 0
                    // 真实地形海拔：后台拉一次 Open-Meteo 剖面，成功才套到模拟器上；
                    // 失败或离线继续用平海拔，不阻塞启动（AGENTS.md §3.3：绝不编造坐标）。
                    simulator?.let { requestElevationProfile(track, it) }
                    startedByUser = true
                    prefs.edit()
                        // 必须用运行态独立键：KEY_TRACK_JSON 是路线库的「当前路线」，
                        // 模拟中用户切换路线会把这里存的续跑路线覆盖掉，
                        // 进程被杀后就会跑在另一条路线上。
                        .putString(SettingsStore.KEY_SIM_TRACK_JSON, trackJson)
                        .putBoolean(KEY_RUNNING, true)
                        .putBoolean(KEY_PAUSED, false)
                        .apply()
                    saveProgress()
                    startLoop()
                    broadcastState()
                    FloatingBallService.startIfEnabled(this@MockLocationService)
                } catch (t: Throwable) {
                    android.util.Log.e(TAG, "failed to start simulation", t)
                    stopSelf()
                    return
                }
            }

            ACTION_PAUSE -> {
                pauseLoop()
            }

            ACTION_RESUME -> {
                if (RouteRecordingService.isServiceActive.value) {
                    android.util.Log.w(TAG, "refuse ACTION_RESUME: route recording is active")
                    stopLoop(resetProgress = false)
                    stopSelf()
                    return
                }
                if (providerManager?.isGpsReady != true) {
                    providerManager?.register()
                }
                // 续跑前同样作废「自然跑完」标记：否则本次停止会漏掉进度复位。
                finishedNaturally = false
                resumeLoop()
                FloatingBallService.startIfEnabled(this@MockLocationService)
            }

            ACTION_STOP -> {
                // 统一收尾：停引擎 + unregister(gps+network) + 落盘复位 + 停 WiFi 策略
                shutdownInternal()
                stopSelf()
                return
            }
        }
    }

    /**
     * 划卡（从最近任务移除）时被调用。
     *
     * 这是「进程被杀 → onDestroy 不执行 → provider 残留」的主要补漏点：
     * 必须在这里主动停引擎、unregister TestProvider、复位落盘状态并 stopSelf。
     * （manifest 已声明 android:stopWithTask="true" 保证此回调可靠触发。）
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        android.util.Log.i(TAG, "onTaskRemoved: shutting down and unregistering test providers")
        // 收尾必须与 tick 串行：主线程直接改 simulator / providerManager 会和正在跑的
        // tick 撞车，表现为用已 unregister 的 provider 继续注入。
        runOnEngineBlocking { shutdownInternal() }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    /**
     * 系统重启服务（START_STICKY，intent 为 null）后的续跑。
     *
     * 之前只 `restoreOrLoadConfig()` 就 return：通知常驻、WakeLock 持有、
     * TestProvider 已注册，但循环没起来，等于「看着在跑其实没注入」，
     * 而 prefs 里的 KEY_RUNNING 仍是 true，UI 会一直显示「运行中」。
     *
     * 这里按落盘状态决定：能续跑就续跑，不能续跑就直接收摊，
     * 不留一个空转的前台服务。收摊前先清掉可能残留的 TestProvider（§3.6）。
     */
    private fun resumeAfterSystemRestart(): Int {
        restoreOrLoadConfig()
        val wasRunning = prefs.getBoolean(KEY_RUNNING, false)
        val wasPaused = prefs.getBoolean(KEY_PAUSED, false)
        val sim = simulator
        if (sim == null || (!wasRunning && !wasPaused)) {
            // 上次已停止或没有有效路线：绝不能留下 mock provider（§3.3 不注入默认坐标）
            android.util.Log.i(TAG, "system restart: nothing to resume; unregister leftovers and stop")
            releaseProvider()
            stopSelf()
            return START_NOT_STICKY
        }
        if (RouteRecordingService.isServiceActive.value) {
            android.util.Log.w(TAG, "system restart: route recording is active, stopping")
            releaseProvider()
            stopSelf()
            return START_NOT_STICKY
        }
        if (wasRunning) {
            android.util.Log.i(TAG, "system restart: resuming simulation loop")
            // 进程被杀后 cadenceTracker 已经没了：LINKED 模式下必须重新接上传感器，
            // 否则续跑会静默退回「按配置步频」而不是跟随真实跑步。
            if (!syncCadenceTracker()) {
                android.util.Log.w(TAG, "system restart: linked sensor unavailable, stopping")
                releaseProvider()
                stopSelf()
                return START_NOT_STICKY
            }
            running = false
            paused = false
            lastTickAt = 0L
            startLoop()
        } else {
            android.util.Log.i(TAG, "system restart: restoring paused state")
            paused = true
            updateNotification("已暂停")
        }
        publishProgress()
        return START_STICKY
    }

    /**
     * 幂等收尾：停引擎、注销 gps+network 两套 TestProvider、复位 running/paused 落盘、
     * 还原 WiFi 策略。ACTION_STOP / onTaskRemoved / onDestroy 共用，避免任何路径漏注销。
     * 不引入任何默认坐标（AGENTS §3.3）。
     */
    private fun shutdownInternal() {
        // 停引擎并落盘复位 running/paused=false、清零里程/步数/心率/秒数（§3.6）
        try {
            stopLoop(resetProgress = true)
        } catch (_: Throwable) {
        }
        // 停真实步频追踪
        try {
            cadenceTracker?.stop()
        } catch (_: Throwable) {
        }
        cadenceTracker = null
        // 用户主动停止（ACTION_STOP / 退出模拟页）：注销成功要告知用户真实 GPS 已恢复
        val hadProvider = providerManager?.isGpsReady == true
        releaseProvider()
        if (hadProvider) {
            showProviderToast("模拟定位已注销，真实 GPS 已恢复")
        }
        // 停止后本机位置自检：延迟复查系统是否还在收到模拟 fix（只写日志，不打扰用户）。
        try {
            com.ghostrun.app.location.LocationLeakGuard.verifyAfterStop(this)
        } catch (_: Throwable) {
        }
        // 还原 WiFi 策略，避免用户被留在断网状态
        try {
            WifiRootController.restore(this)
        } catch (_: Throwable) {
        }
        appliedWifiMode = null
        try {
            settingsStore.linkStatus = "OFF"
        } catch (_: Throwable) {
        }
        // 模拟结束：悬浮控制球不再有意义，和 provider 一起收掉。
        try {
            FloatingBallService.stop(this)
        } catch (_: Throwable) {
        }
    }

    /**
     * 弹一条 mock provider 状态提示，让用户明确知道注册/注销是否成功。
     *
     * 为什么需要：
     * - 注册失败（模拟位置权限没开）以前只写日志，用户看到「开始模拟」生效了却不知道
     *   实际根本没注入，属于**静默失效**。
     * - 注销成功也要告知，否则用户不确定真实 GPS 是否恢复（#26 的核心痛点）。
     *
     * 现在 onCreate 的注册与命令处理都在引擎线程上执行，Toast 必须投回主线程。
     */
    private fun showProviderToast(message: String) {
        mainHandler.post {
            try {
                android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                android.util.Log.w(TAG, "show provider toast failed", t)
            }
        }
    }

    /** 注销 gps+network 两套 TestProvider（可重复调用，§3.5/§3.6）。 */
    private fun releaseProvider() {
        try {
            providerManager?.unregister()
        } catch (_: Throwable) {
        }
        providerManager = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runOnEngineBlocking {
            if (!finishedNaturally) {
                // 统一收尾（幂等）：停引擎 + unregister(gps+network) + 落盘复位 + 还原 WiFi
                shutdownInternal()
            } else {
                // 自然跑完：进度快照必须保留（shutdownInternal 的 stopLoop(resetProgress=true)
                // 会把里程/步数清零），这里只兜底确保资源全部交还。
                releaseProvider()
                try {
                    cadenceTracker?.stop()
                } catch (_: Throwable) {
                }
                cadenceTracker = null
                try {
                    WifiRootController.restore(this)
                } catch (_: Throwable) {
                }
                appliedWifiMode = null
            }
        }
        // 服务没了，岛也不该继续挂在前台（cancel 对不存在的通知是 no-op）
        cancelIslandIfAlone()
        // 自然跑完 / 异常销毁也要收掉悬浮球（幂等）。
        FloatingBallService.stop(this)
        releaseWakeLock()
        handlerThread.quitSafely()
        super.onDestroy()
    }

    // ---------- 模拟循环 ----------

    private fun readConfigFromIntent(intent: Intent, base: SimulationConfig): SimulationConfig {
        val speed = intent.getDoubleExtra(EXTRA_SPEED, base.targetSpeedMps).coerceAtLeast(0.1)
        val cadence = intent.getDoubleExtra(EXTRA_CADENCE, base.baseCadenceSpm).coerceAtLeast(1.0)
        val stride = intent.getDoubleExtra(EXTRA_STRIDE, base.strideMeters).coerceAtLeast(0.1)
        val modeName = intent.getStringExtra(EXTRA_PACING_MODE)
        val pacingMode = if (modeName != null) {
            runCatching { com.ghostrun.core.sim.PacingMode.valueOf(modeName) }.getOrDefault(base.pacingMode)
        } else {
            base.pacingMode
        }
        // Intent 是外部输入，maxSpeed 没有任何钳制：越界值会让 SimulationConfig 的
        // require 抛异常（0 或 0.1..12 之外），整个 ACTION_START 直接崩。
        val rawMaxSpeed = intent.getDoubleExtra(EXTRA_MAX_SPEED, base.maxSpeedMps)
        val maxSpeed = if (rawMaxSpeed.isFinite() && (rawMaxSpeed == 0.0 || rawMaxSpeed in 0.1..12.0)) {
            rawMaxSpeed
        } else {
            base.maxSpeedMps
        }
        val loops = intent.getIntExtra(EXTRA_LOOPS, base.loopCount).coerceAtLeast(1)
        val gnssJitter = intent.getDoubleExtra(EXTRA_GNSS_JITTER, base.gnssSatelliteJitterRatio).coerceIn(0.0, 1.0)
        val pathJitter = intent.getDoubleExtra(EXTRA_PATH_JITTER, base.pathJitterMeters).coerceAtLeast(0.0)
        val altJitter = intent.getDoubleExtra(EXTRA_ALT_JITTER, base.altitudeJitterMeters).coerceAtLeast(0.0)
        val pathJitterSideName = intent.getStringExtra(EXTRA_PATH_JITTER_SIDE)
        val pathJitterSide = if (pathJitterSideName != null) {
            runCatching { PathJitterSide.valueOf(pathJitterSideName) }.getOrDefault(base.pathJitterSide)
        } else {
            base.pathJitterSide
        }
        val hrProfileName = intent.getStringExtra(EXTRA_HR_PROFILE)
        val hrProfile = if (hrProfileName != null) {
            runCatching { com.ghostrun.core.sim.HeartRateProfile.valueOf(hrProfileName) }.getOrDefault(base.heartRateProfile)
        } else {
            settingsStore.heartRateProfile
        }
        val hrJitterScale = intent.getDoubleExtra(EXTRA_HR_JITTER_SCALE, base.heartRateJitterScale).coerceIn(0.0, 2.0)

        return base.copy(
            pacingMode = pacingMode,
            targetSpeedMps = speed,
            baseCadenceSpm = cadence,
            strideMeters = stride,
            maxSpeedMps = maxSpeed,
            loopCount = loops,
            gnssSatelliteJitterRatio = gnssJitter,
            pathJitterMeters = pathJitter,
            pathJitterSide = pathJitterSide,
            altitudeJitterMeters = altJitter,
            heartRateProfile = hrProfile,
            heartRateJitterScale = hrJitterScale,
            linkRatio = intent.getDoubleExtra(EXTRA_LINK_RATIO, base.linkRatio)
                .takeIf { it.isFinite() }?.coerceIn(0.5, 3.0) ?: base.linkRatio,
            linkIdleTimeoutSec = intent.getDoubleExtra(EXTRA_LINK_IDLE_TIMEOUT_SEC, base.linkIdleTimeoutSec)
                .takeIf { it.isFinite() }?.coerceIn(1.0, 10.0) ?: base.linkIdleTimeoutSec,
            linkFallbackToConfig = intent.getBooleanExtra(EXTRA_LINK_FALLBACK, base.linkFallbackToConfig),
            speedProfileEnabled = intent.getBooleanExtra(EXTRA_SPEED_PROFILE_ENABLED, base.speedProfileEnabled),
            speedProfileCompensate = intent.getBooleanExtra(EXTRA_SPEED_PROFILE_COMPENSATE, base.speedProfileCompensate),
        )
    }

    /**
     * 解析 ACTION_START / ACTION_UPDATE_CONFIG 携带的 WiFi 反检测策略。
     *
     * 缺省或非法值保持当前字段不变；本任务只存字段，不执行任何 WiFi 动作。
     */
    private fun readWifiBlockMode(intent: Intent) {
        val raw = intent.getStringExtra(EXTRA_WIFI_BLOCK_MODE) ?: return
        wifiBlockMode = runCatching { WifiBlockMode.valueOf(raw) }.getOrDefault(wifiBlockMode)
    }

    /**
     * 按当前策略执行 WiFi 动作：SYSTEM_OFF 关整机 WiFi，其余恢复原状。
     * 全部 try/catch，失败只记日志，不影响模拟主流程。
     */
    private fun applyWifiPolicy() {
        // 仅当策略变化时才执行，避免 UPDATE_CONFIG 连发导致反复 su。
        if (appliedWifiMode == wifiBlockMode) return
        appliedWifiMode = wifiBlockMode
        try {
            if (wifiBlockMode == WifiBlockMode.SYSTEM_OFF) {
                // 异步执行（su 要等 root 授权弹窗），结果只写日志
                WifiRootController.disable(this)
                android.util.Log.i(TAG, "applyWifiPolicy SYSTEM_OFF disable requested")
            } else {
                WifiRootController.restore(this)
                android.util.Log.i(TAG, "applyWifiPolicy " + wifiBlockMode + " -> restore")
            }
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "applyWifiPolicy failed", t)
        }
    }

    private fun startLoop() {
        if (running) return
        running = true
        paused = false
        lastTickAt = 0L
        lastNotificationUpdateAt = 0L
        lastIslandUpdateAt = 0L
        liveUpdateSupported = LiveUpdate.isSupported(this)
        updateNotification(runningText())
        pushIsland()
        // 递增代次：之前排队的 tick 全部作废，只留这一条链
        tickToken++
        postTick(tickToken, 0L)
        publishEnvState(force = true)
        publishProgress()
    }

    private fun pauseLoop() {
        if (!running) return
        running = false
        paused = true
        lastTickAt = 0L
        latestSpeedMps = 0.0
        tickToken++
        handler.removeCallbacksAndMessages(null)
        lastGlobalWriteAt = 0L
        saveProgress()
        publishEnvState(force = true)
        prefs.edit()
            .putBoolean(KEY_RUNNING, false)
            .putBoolean(KEY_PAUSED, true)
            // 暂停期间没有注入，实时速度必须归零：留旧值会让模块以为还在移动。
            .putFloat(SettingsStore.KEY_LIVE_SPEED, 0f)
            .apply()
        liveUpdateSupported = LiveUpdate.isSupported(this)
        updateNotification(pausedText())
        pushIsland()
        publishProgress()
        broadcastState()
    }

    private fun resumeLoop() {
        if (running) return
        if (simulator == null) {
            restoreOrLoadConfig()
        }
        if (simulator == null) return
        paused = false
        prefs.edit()
            .putBoolean(KEY_RUNNING, true)
            .putBoolean(KEY_PAUSED, false)
            .apply()
        startLoop()
        broadcastState()
    }

    private fun stopLoop(resetProgress: Boolean = false, reason: String = "已停止") {
        val wasActive = running || paused
        running = false
        paused = false
        startedByUser = false
        latestHeartRateBpm = 0
        lastTickAt = 0L
        _currentLocation.value = null
        clearFrameState()
        tickToken++
        handler.removeCallbacksAndMessages(null)
        if (resetProgress) {
            simulator = null
            _speedHistory.value = emptyList()
            prefs.edit()
                .putFloat(KEY_DISTANCE, 0f)
                .putLong(KEY_STEPS, 0L)
                .putFloat(SettingsStore.KEY_LIVE_CADENCE, 0f)
                .putFloat(SettingsStore.KEY_SIM_DISTANCE_IN_LOOP, 0f)
                .putInt(SettingsStore.KEY_SIM_LOOP_INDEX, 0)
                .putLong(KEY_ELAPSED_MS, 0L)
                .putInt(KEY_HEART_RATE, 0)
                .putFloat(KEY_HR_CORE, 0f)
                .putFloat(KEY_HR_DRIFT, 0f)
                .putFloat(KEY_HR_ACTIVE_SEC, 0f)
                .putBoolean(KEY_RUNNING, false)
                .putBoolean(KEY_PAUSED, false)
                .apply()
            publishCrossProcessState(SimStateSnapshot(), force = true)
            clearLegacyGlobalState()
        } else {
            lastGlobalWriteAt = 0L
            saveProgress()
            prefs.edit()
                .putBoolean(KEY_RUNNING, false)
                .putBoolean(KEY_PAUSED, false)
                .apply()
        }
        updateNotification(reason)
        cancelIslandIfAlone()
        publishProgress()
        if (wasActive || resetProgress) broadcastState()
    }

    /**
     * 把当前进度推给 UI 的单一通道。
     *
     * UI 之前有三条刷新路径（SharedPreferences 每秒轮询 + currentLocation +
     * speedHistory 两个 StateFlow），这里把「里程/步数/步频/圈数/心率/运行态」
     * 合成一个快照，UI 只需订阅这一条。
     */
    private fun publishProgress() {
        val sim = simulator
        _progress.value = SimProgress(
            running = running,
            paused = paused,
            distanceMeters = sim?.currentTotalDistance ?: 0.0,
            stepCount = sim?.currentStepCount ?: 0L,
            cadenceSpm = sim?.currentCadence ?: 0.0,
            loopIndex = sim?.currentLoopIndex ?: 0,
            heartRateBpm = latestHeartRateBpm,
        )
    }

    /**
     * 把当前状态广播给 UI。
     *
     * 只在启动/停止/完成时调用，不每帧发——
     * 每帧发广播会把主线程打满。实时刷新等 Binder 接上再说。
     */
    private fun broadcastState() {
        val sim = simulator
        val intent = Intent(ACTION_SIM_STATE).apply {
            setPackage(packageName)
            putExtra(EXTRA_RUNNING, running)
            putExtra(EXTRA_PAUSED, paused)
            putExtra(EXTRA_DISTANCE, sim?.currentTotalDistance ?: 0.0)
            putExtra(EXTRA_STEPS, sim?.currentStepCount ?: 0L)
            putExtra(EXTRA_CADENCE, sim?.currentCadence ?: 0.0)
            putExtra(EXTRA_LOOP_INDEX, sim?.currentLoopIndex ?: 0)
            putExtra(EXTRA_HEART_RATE, latestHeartRateBpm)
        }
        sendBroadcast(intent)
    }

    /**
     * 模拟循环的「代次」：每次 startLoop / stopLoop / pauseLoop 递增。
     *
     * 以前 tick 是单例 Runnable，stopLoop 只能 removeCallbacks——正在执行的那一次
     * 拦不住，它跑完又会 postDelayed 自己；此时 startLoop 再 post 一条，
     * 就有两条 tick 链同时跑（注入频率翻倍、速度系统性偏快）。带上代次后，
     * 旧链的每一步都会因为代次不匹配而自行退出。
     */
    @Volatile
    private var tickToken = 0

    private fun postTick(token: Int, delayMs: Long) {
        handler.postDelayed({ tickBody(token) }, delayMs)
    }

    private fun tickBody(token: Int) {
        if (token != tickToken) return
        if (!running) return
        if (RouteRecordingService.isServiceActive.value) {
            android.util.Log.w(TAG, "route recording active, stopping mock tick loop")
            stopLoop(resetProgress = false)
            return
        }
        val sim = simulator ?: return

            // 用真实时间差推进：postDelayed 的累计漂移会让「标称 1s 一帧」
            // 实际变成 1.0x s，注入速度就系统性低于配置值。
            val now = SystemClock.elapsedRealtime()
            val dt = if (lastTickAt == 0L) config.tickMillis else (now - lastTickAt)
            lastTickAt = now
            val frame = sim.advance(dt.coerceIn(MIN_TICK_MS, MAX_TICK_MS))
            latestHeartRateBpm = frame.heartRateBpm
            latestPoint = frame.point
            latestGnss = frame.gnss
            latestBearingDeg = frame.bearingDeg
            latestSpeedMps = frame.speedMps
            _speedHistory.value = (_speedHistory.value + frame.speedMps).takeLast(MAX_SPEED_HISTORY_POINTS)
            if (!injectLocation(frame)) {
                // 注入链路已断（权限被撤销 / Provider 被系统回收）：统一收尾，
                // 否则通知栏还挂「模拟中」、UI 还在转，实际早已不注入（静默失效）。
                stopLoop(resetProgress = false, reason = "注入失败，已停止")
                return
            }
            publishFrameState(frame)
            publishEnvState()
            _currentLocation.value = frame.point
            publishProgress()

            // 实况通知 / ColorOS 流体云进度、里程每 3s 刷一次，并顺带感知用户中途开关权限。
            if (LiveUpdate.isApiSupported() &&
                notificationStyle == NotificationStyle.LIVE_UPDATE &&
                now - lastNotificationUpdateAt >= LIVE_UPDATE_INTERVAL_MS
            ) {
                lastNotificationUpdateAt = now
                val supportedNow = LiveUpdate.isSupported(this)
                val changed = supportedNow != liveUpdateSupported
                liveUpdateSupported = supportedNow
                if (supportedNow || changed) {
                    updateNotification(runningText())
                }
            }

            // 超级岛单独节流：岛在状态栏会重排整行，2s 一次比实况通知再慢一点。
            if (islandSupported && now - lastIslandUpdateAt >= ISLAND_UPDATE_INTERVAL_MS) {
                lastIslandUpdateAt = now
                pushIsland()
            }

            // 联动/速度遥测：每 ~2s 一条，便于 logfox 验证速度步频是否随强度变化
            val telemetryNow = SystemClock.elapsedRealtime()
            if (telemetryNow - lastLinkTelemetryAt >= 2000L) {
                lastLinkTelemetryAt = telemetryNow
                android.util.Log.i(
                    TAG,
                    String.format(
                        Locale.US,
                        "tick speed=%.2f cadence=%.1f steps=%d finished=%b linked=%b dt=%d",
                        frame.speedMps,
                        frame.cadenceSpm,
                        frame.stepCount,
                        frame.finished,
                        config.pacingMode == com.ghostrun.core.sim.PacingMode.LINKED,
                        dt,
                    ),
                )
            }

            if (frame.finished) {
                // 路线自然跑完：必须完整收尾。
                // 以前这里只 releaseProvider() 就 return，导致：
                //   - SYSTEM_OFF 策略下整机 WiFi 永久停在关闭状态（用户以为断网了）；
                //   - cadenceTracker 还在监听传感器、WakeLock 还在持有 → 后台永久耗电；
                //   - 服务不 stopSelf()，前台通知一直挂着。
                finishedNaturally = true
                running = false
                paused = false
                startedByUser = false
                lastTickAt = 0L
                latestSpeedMps = 0.0
                _currentLocation.value = null
                clearFrameState()

                // 停真实步频追踪
                try {
                    cadenceTracker?.stop()
                } catch (_: Throwable) {
                }
                cadenceTracker = null

                // 跑完必须交还定位：否则 mock provider 会继续挡着真实 GPS，
                // 直到用户手动「停止」。下次 ACTION_START 会按需重新 register。
                releaseProvider()

                // 还原 WiFi，避免用户被留在断网状态
                try {
                    WifiRootController.restore(this)
                } catch (_: Throwable) {
                }
                appliedWifiMode = null
                try {
                    settingsStore.linkStatus = "OFF"
                } catch (_: Throwable) {
                }

                updateNotification("已完成")
                cancelIslandIfAlone()
                lastGlobalWriteAt = 0L
                saveProgress()
                publishProgress()
                broadcastState()

                // 资源全部交还后结束服务：finishedNaturally 已置位，
                // onDestroy() 会走「只释放、不清零进度」分支，保住最终里程/步数。
                releaseWakeLock()
                try {
                    stopForeground(STOP_FOREGROUND_DETACH)
                } catch (_: Throwable) {
                }
                stopSelf()
                return
            }

            saveProgressThrottled()
            postTick(token, config.tickMillis)
    }

    /**
     * 把一帧坐标注入系统。
     *
     * 坐标必须是 WGS-84（GPS 原始坐标系），
     * 因为 `LocationManager` 的 TestProvider 接收的就是 WGS-84。
     * 高德地图显示的是 GCJ-02，展示时才转换。
     *
     * @return true = 本帧无需注入或注入成功；false = 注入链路已断（Provider 未注册 /
     *         权限被撤销），调用方必须停止循环，不能留着「看着在跑」的空壳。
     */
    private fun injectLocation(frame: SimFrame): Boolean {
        if (RouteRecordingService.isServiceActive.value) {
            android.util.Log.w(TAG, "route recording active, skip injectLocation")
            return true
        }
        val pm = providerManager ?: return false
        if (!pm.isGpsReady) {
            android.util.Log.w(TAG, "test provider not registered, skip injection")
            return false
        }

        val loc = pm.buildLocation(
            provider = LocationManager.GPS_PROVIDER,
            lat = frame.point.lat,
            lng = frame.point.lng,
            alt = frame.point.alt,
            bearing = frame.bearingDeg.toFloat(),
            speed = frame.speedMps.toFloat(),
            accuracy = frame.gnss.accuracyMeters.toFloat(),
            satellites = frame.gnss.satellites,
            hdop = frame.gnss.hdop.toFloat(),
            signalQuality = frame.gnss.signalQuality,
        )

        val ok = pm.inject(LocationManager.GPS_PROVIDER, loc)
        if (!ok) {
            // 注入失败通常是权限被撤销（开发者选项里改了模拟位置应用）
            android.util.Log.e(TAG, "injection failed, stopping simulation")
            return false
        }
        return true
    }

    // ---------- 配置与进度持久化 ----------

    /**
     * 把本帧的坐标/航向/GNSS 状态写进 SharedPreferences。
     *
     * #75：目标进程里的 LSPosed 模块通过 `StepProvider` 读这些键，用同一帧数据合成
     * `GnssStatus`、NMEA 和罗盘。写的是「WGS-84 原始值」，模块只负责格式化，不做坐标转换。
     *
     * 1Hz apply() 是内存写 + 异步落盘，不会成为负担；坐标用 long 位模式保存，
     * 避免 Float 精度损失（39°N 附近 Float 约 1m 误差，会让注入点与显示点对不上）。
     */
    private fun publishFrameState(frame: SimFrame) {
        try {
            prefs.edit()
                .putLong(SettingsStore.KEY_FRAME_LAT_BITS, java.lang.Double.doubleToRawLongBits(frame.point.lat))
                .putLong(SettingsStore.KEY_FRAME_LNG_BITS, java.lang.Double.doubleToRawLongBits(frame.point.lng))
                .putFloat(SettingsStore.KEY_FRAME_ALT, frame.point.alt.toFloat())
                .putFloat(SettingsStore.KEY_FRAME_BEARING, frame.bearingDeg.toFloat())
                .putInt(SettingsStore.KEY_FRAME_SATELLITES, frame.gnss.satellites)
                .putFloat(SettingsStore.KEY_FRAME_HDOP, frame.gnss.hdop.toFloat())
                .putFloat(SettingsStore.KEY_FRAME_ACCURACY, frame.gnss.accuracyMeters.toFloat())
                .putInt(SettingsStore.KEY_FRAME_SIGNAL_QUALITY, frame.gnss.signalQuality)
                .putBoolean(SettingsStore.KEY_FRAME_FIXED, frame.gnss.fixed)
                // 实时速度与实时步频走独立键：StepProvider 要的是「这一帧真实注入的值」，
                // 1Hz 同步且为乘过 SpeedProfile 后的 effectiveCadence，避免与速度/步数脱节或滞后 2s。
                .putFloat(SettingsStore.KEY_LIVE_SPEED, frame.speedMps.toFloat())
                .putFloat(SettingsStore.KEY_LIVE_CADENCE, frame.cadenceSpm.toFloat())
                .apply()
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "publish frame state failed", t)
        }
    }

    /**
     * #161：把「当前路线位置解析后的 Wi-Fi / 基站快照」下发给目标进程模块。
     *
     * 每帧（1Hz）按当前 [EnvSpoofMode] 写入 `KEY_ENV_WIRE`（StepProvider 读）
     * 与 RemotePreferences（备用通道）；PLAYBACK 但路线无锚点 / 解析为空时主动
     * 下发 BLIND，保持「无锚点不清空伪造，只回退致盲」。
     */
    private var lastEnvPublishAt = 0L

    private fun publishEnvState(force: Boolean = false) {
        try {
            val elapsed = SystemClock.elapsedRealtime()
            if (!force && lastEnvPublishAt != 0L && elapsed - lastEnvPublishAt < 1000L) return
            val mode = settingsStore.envSpoofMode
            val now = System.currentTimeMillis()
            val wire = when (mode) {
                EnvSpoofMode.OFF -> EnvWire.off(now)
                EnvSpoofMode.BLIND -> EnvWire.blind(now)
                EnvSpoofMode.PLAYBACK -> {
                    val sim = simulator
                    val snap = sim?.snapshot()
                    val resolved = if (sim != null && snap != null) {
                        // 2.5s 一换扰动种子：微小非周期抖动，又不至于每帧乱跳。
                        EnvPlayback.resolve(sim.track, snap.distanceInLoop, jitterSeed = now / 2500L)
                    } else {
                        null
                    }
                    if (resolved == null || resolved.isEmpty()) {
                        EnvWire.blind(now)
                    } else {
                        EnvWire(
                            mode = EnvSpoofMode.PLAYBACK,
                            updatedAtMs = now,
                            wifis = resolved.wifis,
                            cells = resolved.cells,
                        )
                    }
                }
            }
            val encoded = wire.encode()
            prefs.edit().putString(SettingsStore.KEY_ENV_WIRE, encoded).apply()
            XposedManager.writeRemoteEnvState(encoded)
            lastEnvPublishAt = elapsed
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "publish env state failed", t)
        }
    }

    /** 停止 / 完成模拟时清掉环境回放载荷，避免模块继续回放上一帧的 Wi-Fi / 基站。 */
    private fun clearEnvState() {
        lastEnvPublishAt = 0L
        try {
            prefs.edit().remove(SettingsStore.KEY_ENV_WIRE).apply()
        } catch (_: Throwable) {
        }
        runCatching { XposedManager.writeRemoteEnvState(EnvWire.off().encode()) }
    }

    /**
     * 清掉帧快照。停止/完成/暂停时必须清：否则模块会把上一帧坐标当成「当前定位」，
     * 出现「App 已停止模拟、目标 App 还显示旧卫星」的幽灵状态。
     */
    private fun clearFrameState() {
        latestPoint = null
        latestGnss = GnssState.STATIONARY
        latestBearingDeg = 0.0
        latestSpeedMps = 0.0
        clearEnvState()
        try {
            prefs.edit()
                .remove(SettingsStore.KEY_FRAME_LAT_BITS)
                .remove(SettingsStore.KEY_FRAME_LNG_BITS)
                .remove(SettingsStore.KEY_FRAME_ALT)
                .remove(SettingsStore.KEY_FRAME_BEARING)
                .remove(SettingsStore.KEY_FRAME_SATELLITES)
                .remove(SettingsStore.KEY_FRAME_HDOP)
                .remove(SettingsStore.KEY_FRAME_ACCURACY)
                .remove(SettingsStore.KEY_FRAME_SIGNAL_QUALITY)
                .remove(SettingsStore.KEY_FRAME_FIXED)
                .remove(SettingsStore.KEY_LIVE_SPEED)
                .remove(SettingsStore.KEY_LIVE_CADENCE)
                .apply()
        } catch (_: Throwable) {
        }
    }

    /** 当前完整状态快照，供 `Settings.Global` 跨进程串编码（旧格式字段前缀保持不变）。 */
    private fun currentSimState(): SimStateSnapshot {
        val snap = simulator?.snapshot()
        val point = latestPoint
        return SimStateSnapshot(
            steps = snap?.stepCount ?: 0L,
            cadenceSpm = snap?.cadenceSpm ?: 0.0,
            speedMps = if (running) latestSpeedMps else 0.0,
            running = running,
            paused = paused,
            heartRateBpm = latestHeartRateBpm,
            heartRateStrategy = settingsStore.heartRateStrategy.name,
            heartRateProfile = config.heartRateProfile.name,
            satellites = latestGnss.satellites,
            signalQuality = latestGnss.signalQuality,
            latBits = point?.let { java.lang.Double.doubleToRawLongBits(it.lat) } ?: 0L,
            lngBits = point?.let { java.lang.Double.doubleToRawLongBits(it.lng) } ?: 0L,
            altitudeMeters = point?.alt ?: 0.0,
            bearingDeg = latestBearingDeg,
            hdop = latestGnss.hdop,
            accuracyMeters = latestGnss.accuracyMeters,
            fixed = latestGnss.fixed,
            // 模块侧靠这个判定「状态是否还活着」：进程被杀后旧串不会再更新。
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * 按当前 [config] 的配速模式启停真实步频传感器。
     *
     * 必须在 ACTION_START / ACTION_UPDATE_CONFIG / 系统重启恢复三条路径都调用：
     * 以前只有 ACTION_START 会接传感器，运行中把配速模式切到 LINKED 时传感器不会启动、
     * 切走时也不会释放——用户看到「已开启联动」但步频完全不跟随真实跑步。
     *
     * @return false 表示需要停止模拟（传感器不可用且用户关闭了回退）。
     */
    private fun syncCadenceTracker(): Boolean {
        if (config.pacingMode != com.ghostrun.core.sim.PacingMode.LINKED) {
            // 切走 LINKED：必须停掉传感器并解除 provider，否则模拟器继续按真实步频跑。
            try {
                cadenceTracker?.stop()
            } catch (_: Throwable) {
            }
            cadenceTracker = null
            simulator?.setCadenceProvider(null)
            settingsStore.linkStatus = "OFF"
            return true
        }

        // 已经在跑且传感器可用：只重新接上 provider，不重建（避免重新注册监听器丢步数）。
        if (cadenceTracker?.sensorAvailable == true) {
            simulator?.setCadenceProvider { cadenceTracker?.currentCadenceSpm() }
            settingsStore.linkStatus = "ACTIVE"
            return true
        }

        try {
            cadenceTracker?.stop()
        } catch (_: Throwable) {
        }
        cadenceTracker = null

        val hasPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACTIVITY_RECOGNITION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            settingsStore.linkStatus = "NO_PERMISSION"
            android.util.Log.w(TAG, "linked: ACTIVITY_RECOGNITION not granted")
            simulator?.setCadenceProvider(null)
            return config.linkFallbackToConfig
        }

        val tr = com.ghostrun.app.location.SensorCadenceTracker(
            this,
            handlerThread.looper,
            config.linkIdleTimeoutSec,
        )
        return if (tr.start()) {
            cadenceTracker = tr
            simulator?.setCadenceProvider { cadenceTracker?.currentCadenceSpm() }
            settingsStore.linkStatus = "ACTIVE"
            android.util.Log.i(TAG, "linked: sensor active")
            true
        } else {
            settingsStore.linkStatus = "NO_SENSOR"
            android.util.Log.w(TAG, "linked: sensor unavailable")
            simulator?.setCadenceProvider(null)
            config.linkFallbackToConfig
        }
    }

    private fun restoreOrLoadConfig() {
        // 升级用户的老 prefs 里续跑路线/实时步频还在旧键上，先搬过来再读，否则会丢续跑路线。
        settingsStore.migrateRuntimeKeysIfNeeded()
        config = settingsStore.toSimulationConfig()

        // 进度恢复：如果上次有未完成的模拟，恢复它
        val trackJson = prefs.getString(SettingsStore.KEY_SIM_TRACK_JSON, null)
        val distance = prefs.getFloat(KEY_DISTANCE, 0f).toDouble()
        val steps = prefs.getLong(KEY_STEPS, 0L)
        if (!trackJson.isNullOrBlank() && distance > 0) {
            try {
                val track = com.ghostrun.core.io.TrackJsonCodec.decode(trackJson)
                if (track.isUsable()) {
                    // 续跑必须重放路线自带参数：ACTION_START 时套用过的 TrackProfile
                    // 只存在于内存里的 config，进程被杀后 config 会被全局设置重建。
                    // 不重放的话，续跑会退回用户全局配速，与被杀之前的行为不一致。
                    track.profile?.let { profile -> config = profile.applyTo(config) }
                    simulator = TrackSimulator(track, config)
                    simulator?.setSpeedProfile(
                        if (config.speedProfileEnabled) {
                            SpeedProfile.forTrack(track, config.loopCount, config.speedProfileCompensate)
                        } else {
                            null
                        },
                    )
                    // 恢复进度（含心率惯性状态）。
                    // distanceInLoop / loopIndex 必须一起恢复：以前漏了这两项，
                    // 重启后 totalDistance 还在、圈内位置却归零 → 注入点瞬移回路线起点。
                    simulator?.restore(
                        com.ghostrun.core.sim.SimSnapshot(
                            distanceInLoop = prefs.getFloat(SettingsStore.KEY_SIM_DISTANCE_IN_LOOP, 0f).toDouble(),
                            loopIndex = prefs.getInt(SettingsStore.KEY_SIM_LOOP_INDEX, 0),
                            totalDistanceMeters = distance,
                            stepCount = steps,
                            elapsedMillis = prefs.getLong(KEY_ELAPSED_MS, 0L),
                            cadenceSpm = prefs.getFloat(SettingsStore.KEY_LIVE_CADENCE, 0f).toDouble(),
                            heartRateCoreBpm = prefs.getFloat(KEY_HR_CORE, 0f).toDouble(),
                            heartRateDriftBpm = prefs.getFloat(KEY_HR_DRIFT, 0f).toDouble(),
                            heartRateActiveSeconds = prefs.getFloat(KEY_HR_ACTIVE_SEC, 0f).toDouble(),
                        ),
                    )
                    latestHeartRateBpm = simulator?.currentHeartRateBpm ?: 0
                    // 续跑同样补一次真实海拔；setElevationProfile 会按已恢复的圈内进度对齐基准，
                    // 所以必须放在 restore() 之后。
                    simulator?.let { requestElevationProfile(track, it) }
                }
            } catch (t: Throwable) {
                android.util.Log.w(TAG, "restore failed", t)
            }
        }
    }

    private var lastSaveAt = 0L

    private fun saveProgressThrottled() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSaveAt < SAVE_INTERVAL_MS) return
        lastSaveAt = now
        saveProgress()
    }

    private fun saveProgress() {
        val sim = simulator
        val snap = sim?.snapshot()
        if (snap != null) {
            prefs.edit()
                .putFloat(KEY_DISTANCE, snap.totalDistanceMeters.toFloat())
                .putLong(KEY_STEPS, snap.stepCount)
                // 实时步频走独立键：和用户配置的基准步频（SettingsStore.KEY_CADENCE）共用
                // 会把配置静默改写成实时值，正常停止时还会被写成 0。
                .putFloat(SettingsStore.KEY_LIVE_CADENCE, snap.cadenceSpm.toFloat())
                .putFloat(SettingsStore.KEY_SIM_DISTANCE_IN_LOOP, snap.distanceInLoop.toFloat())
                .putInt(SettingsStore.KEY_SIM_LOOP_INDEX, snap.loopIndex)
                // 模块靠这个判断状态是否还活着：服务被杀后 prefs 里的 running 会一直是 true
                .putLong(SettingsStore.KEY_SIM_UPDATED_AT, System.currentTimeMillis())
                .putLong(KEY_ELAPSED_MS, snap.elapsedMillis)
                .putInt(KEY_HEART_RATE, latestHeartRateBpm)
                .putFloat(KEY_HR_CORE, snap.heartRateCoreBpm.toFloat())
                .putFloat(KEY_HR_DRIFT, snap.heartRateDriftBpm.toFloat())
                .putFloat(KEY_HR_ACTIVE_SEC, snap.heartRateActiveSeconds.toFloat())
                // 绝不回写 KEY_SPEED / KEY_MAX_SPEED / KEY_LOOPS：这三个是**用户设置**键，
                // 而 config 可能已套用单条路线的 TrackProfile（ACTION_START 时
                // track.profile?.applyTo(config)）。回写会把路线自带参数持久化成
                // 用户的全局设置——跑完一条带 profile 的路线，用户的默认配速/限速/圈数
                // 就被静默篡改，而且再也改不回来（除非用户手动发现并改回去）。
                .putBoolean(KEY_RUNNING, running)
                .putBoolean(KEY_PAUSED, paused)
                .apply()
        }

        publishCrossProcessState(currentSimState(), force = (lastGlobalWriteAt == 0L))
    }

    /**
     * 向目标进程同步模拟状态：
     * 1. 优先写入 libxposed API 102 RemotePreferences（仅授权作用域可见，不暴露给系统其它应用）；
     * 2. 若本次通过 RemotePreferences 写成功且此前曾写过 Settings.Global，立即清除全局串残留；
     * 3. 仅当 XposedService 尚未绑定时，才按节流与 WRITE_SECURE_SETTINGS 回退写 Settings.Global（过渡期兜底）。
     */
    private fun publishCrossProcessState(snapshot: SimStateSnapshot, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && lastGlobalWriteAt != 0L && now - lastGlobalWriteAt < REMOTE_WRITE_INTERVAL_MS) return

        val encoded = SimStateProtocol.encode(snapshot)
        if (XposedManager.writeRemoteSimState(encoded)) {
            lastGlobalWriteAt = now
            if (wroteGlobalState) {
                clearLegacyGlobalState()
            }
            return
        }

        if (!force && lastGlobalWriteAt != 0L && now - lastGlobalWriteAt < GLOBAL_WRITE_INTERVAL_MS) return
        if (checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            lastGlobalWriteAt = now
            try {
                android.provider.Settings.Global.putString(
                    contentResolver,
                    SimStateProtocol.GLOBAL_KEY,
                    encoded,
                )
                wroteGlobalState = snapshot.running || snapshot.paused || snapshot.latBits != 0L || snapshot.lngBits != 0L
            } catch (t: Throwable) {
                android.util.Log.w(TAG, "write ghostrun_sim_state failed", t)
            }
        } else if (!warnedNoSecureSettings) {
            warnedNoSecureSettings = true
            android.util.Log.w(TAG, "skip ghostrun_sim_state: WRITE_SECURE_SETTINGS not granted")
        }
    }

    private fun clearLegacyGlobalState() {
        wroteGlobalState = false
        if (checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            android.provider.Settings.Global.putString(
                contentResolver,
                SimStateProtocol.GLOBAL_KEY,
                SimStateProtocol.encode(SimStateSnapshot()),
            )
        } catch (_: Throwable) {
        }
    }

    // ---------- 通知 ----------

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "模拟定位",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "模拟定位运行状态与进度"
            }
            nm.createNotificationChannel(channel)

            val liveChannel = NotificationChannel(
                LIVE_CHANNEL_ID,
                "模拟定位 · 实况与流体云",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Android 16+ 实况通知与 ColorOS 16+ 流体云实时状态（静音）"
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
            }
            nm.createNotificationChannel(liveChannel)
        }
    }

    private fun activeChannelId(): String =
        if (LiveUpdate.isApiSupported() && notificationStyle == NotificationStyle.LIVE_UPDATE) {
            LIVE_CHANNEL_ID
        } else {
            CHANNEL_ID
        }

    /**
     * 点通知回到「路径 → 模拟」。
     *
     * 之前只带一个裸 Intent，Activity 已有任务时会被拉到首页（默认 tab），
     * 用户以为「通知点进去没反应 / 回错页」。现在：
     * 1. 带 [MainActivity.EXTRA_OPEN_SIMULATE]，由 ViewModel 发一次打开模拟页事件；
     * 2. SINGLE_TOP + CLEAR_TOP，复用栈里的 MainActivity 并走 onNewIntent，不叠新实例；
     * 3. 固定 requestCode，避免每次 updateNotification 都新建 PendingIntent。
     */
    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_SIMULATE, true)
        }
        return PendingIntent.getActivity(
            this, REQ_OPEN_SIMULATE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceAction(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, MockLocationService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * 前台通知。
     *
     * Android 16+（API 36.0+）且系统允许时，运行/暂停态用 [NotificationCompat.ProgressStyle] 申请
     * 实况通知（ColorOS 16+ 会自动渲染为流体云胶囊与卡片）：
     * 锁屏与状态栏可以看到当前圈进度、里程，以及暂停/继续、停止两个操作。
     * 系统不支持（或用户在设置里关了）时退回普通 NotificationCompat 样式。
     */
    private fun buildNotification(text: String, promote: Boolean = false): Notification {
        val sim = simulator
        val live = promote && liveUpdateSupported && sim != null &&
            notificationStyle == NotificationStyle.LIVE_UPDATE &&
            LiveUpdate.isApiSupported()
        val progress = sim?.let {
            (it.progressInLoop * PROGRESS_MAX).roundToInt().coerceIn(0, PROGRESS_MAX)
        } ?: 0

        val builder = NotificationCompat.Builder(this, activeChannelId())
            .setContentTitle("GhostRun")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentIntent(contentIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)

        if (live) {
            val style = NotificationCompat.ProgressStyle()
                .setStyledByProgress(false)
                .setProgressIndeterminate(false)
                .setProgress(progress)
                .setProgressSegments(
                    listOf(NotificationCompat.ProgressStyle.Segment(PROGRESS_MAX)),
                )
                .setProgressTrackerIcon(IconCompat.createWithResource(this, R.drawable.ic_stat_run))
            builder
                .setStyle(style)
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(LiveUpdate.shortText(shortCriticalText()))
        }

        if (promote) {
            builder.addAction(
                NotificationCompat.Action.Builder(
                    IconCompat.createWithResource(
                        this,
                        if (paused) R.drawable.ic_stat_play else R.drawable.ic_stat_pause,
                    ),
                    if (paused) "继续" else "暂停",
                    serviceAction(if (paused) ACTION_RESUME else ACTION_PAUSE, REQ_TOGGLE),
                ).build(),
            )
            builder.addAction(
                NotificationCompat.Action.Builder(
                    IconCompat.createWithResource(this, R.drawable.ic_stat_stop),
                    "停止",
                    serviceAction(ACTION_STOP, REQ_STOP),
                ).build(),
            )
        }
        return builder.build()
    }

    private fun runningText(): String {
        val sim = simulator ?: return "模拟中"
        return String.format(
            Locale.US,
            "模拟中 · %.2f km · %d 步/分",
            sim.currentTotalDistance / 1000.0,
            sim.currentCadence.roundToInt(),
        )
    }

    private fun pausedText(): String {
        val sim = simulator ?: return "已暂停"
        return String.format(
            Locale.US,
            "已暂停 · %.2f km",
            sim.currentTotalDistance / 1000.0,
        )
    }

    /** 状态栏胶囊最多显示 7 个字符，这里只放最有辨识度的里程。 */
    private fun shortCriticalText(): String {
        if (paused) return "已暂停"
        val sim = simulator ?: return "模拟中"
        val meters = sim.currentTotalDistance
        return if (meters < 1000.0) {
            "${meters.roundToInt()}m"
        } else {
            String.format(Locale.US, "%.1fkm", meters / 1000.0)
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text, promote = running || paused))
    }

    /**
     * 把当前模拟进度推成一条小米超级岛通知。
     *
     * 岛和常驻通知是两条通知（不同 id）：系统支持 HyperOS 3 的岛时，这条会以
     * 「摘要态胶囊 / 展开卡片」出现；不支持时 [HyperIsland.update] 内部直接返回，
     * 不影响原有实况通知。
     */
    /**
     * 模拟服务退出时撤掉自己的岛。录制服务可能已接手同一张岛卡片（id 相同），
     * 此时不能撤，否则录制岛会被模拟服务的 onDestroy 顺手清掉。
     */
    private fun cancelIslandIfAlone() {
        if (!RouteRecordingService.isServiceActive.value) {
            HyperIsland.cancel(this)
        }
    }

    private fun pushIsland() {
        if (!islandSupported) return
        if (notificationStyle != NotificationStyle.HYPER_ISLAND) {
            // 选了实况通知：把上一轮留下的岛撤掉，避免两张卡片同时出现。
            cancelIslandIfAlone()
            return
        }
        val sim = simulator ?: return
        val distance = formatDistance(sim.currentTotalDistance)
        val cadence = sim.currentCadence.roundToInt()
        val stride = formatStride()
        val speed = formatSpeed(sim.currentCadence)
        HyperIsland.update(
            this,
            HyperIsland.Snapshot(
                // 正文与实况通知同层级：状态 · 里程 · 步幅；步频/速度放进底部两列。
                content = if (paused) {
                    "已暂停 · $distance · 步幅 $stride"
                } else {
                    "模拟中 · $distance · 步幅 $stride"
                },
                stateLabel = if (paused) "已暂停" else "模拟中",
                distanceLabel = distance,
                cadenceLabel = "${cadence}步/分",
                speedLabel = speed,
                strideLabel = stride,
                aodLabel = if (paused) "已暂停" else distance,
                paused = paused,
            ),
        )
    }

    /** 与服务里实时速度同一口径：[SimulationConfig.clampSpeed] 之后的 m/s。 */
    private fun currentSpeedMps(cadenceSpm: Double): Double {
        val linkedScale = if (config.pacingMode == com.ghostrun.core.sim.PacingMode.LINKED) {
            config.linkRatio
        } else {
            1.0
        }
        return config.clampSpeed(config.speedForCadence(cadenceSpm) * linkedScale)
    }

    private fun formatDistance(meters: Double): String =
        if (meters < 1000.0) {
            "${meters.roundToInt()}m"
        } else {
            String.format(Locale.US, "%.2fkm", meters / 1000.0)
        }

    // 步幅用厘米：卡片文字区只有 ~150dp，「步幅0.85m」放不下，85cm 能完整显示。
    private fun formatStride(): String = String.format(Locale.US, "%.0fcm", config.strideMeters * 100)

    private fun formatSpeed(cadenceSpm: Double): String =
        String.format(Locale.US, "%.1fkm/h", currentSpeedMps(cadenceSpm) * 3.6)

    /** 重新读一次设置里的通知样式；返回是否发生变化。 */
    private fun refreshNotificationStyle(): Boolean {
        val latest = settingsStore.notificationStyle
        if (latest == notificationStyle) return false
        notificationStyle = latest
        return true
    }

    /** 样式切换后立刻重发通知 / 撤岛，不必等下一次 tick。 */
    private fun syncNotificationMode() {
        liveUpdateSupported = LiveUpdate.isSupported(this)
        val text = when {
            running -> runningText()
            paused -> pausedText()
            else -> "准备中"
        }
        updateNotification(text)
        if (notificationStyle == NotificationStyle.HYPER_ISLAND && (running || paused)) {
            pushIsland()
        } else {
            // 切回实况通知后上一轮的岛还在系统里，这里立刻撤掉，不等下一次 tick。
            cancelIslandIfAlone()
        }
    }

    // ---------- 电源 ----------

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GhostRun:Mock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "wake lock failed", t)
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        }
        wakeLock = null
    }

    companion object {
        private val _currentLocation = kotlinx.coroutines.flow.MutableStateFlow<GeoPoint?>(null)
        val currentLocation: kotlinx.coroutines.flow.StateFlow<GeoPoint?> = _currentLocation

        private val _speedHistory = kotlinx.coroutines.flow.MutableStateFlow<List<Double>>(emptyList())
        val speedHistory: kotlinx.coroutines.flow.StateFlow<List<Double>> = _speedHistory

        private val _progress = kotlinx.coroutines.flow.MutableStateFlow(SimProgress())
        /** UI 订阅的唯一进度通道：里程/步数/步频/圈数/心率/运行态合成一个快照。 */
        val progress: kotlinx.coroutines.flow.StateFlow<SimProgress> = _progress

        private const val MAX_SPEED_HISTORY_POINTS = 60
        private const val TAG = "GhostRunMock"
        private const val CHANNEL_ID = "ghostrun_mock"
        private const val LIVE_CHANNEL_ID = "ghostrun_mock_live"
        private const val NOTIFICATION_ID = 1
        private const val PREFS_NAME = "ghostrun_mock"

        /** Android 16（API 36）起支持进度型实况通知。 */
        /** 实况通知进度刷新间隔。 */
        private const val LIVE_UPDATE_INTERVAL_MS = 3_000L
    private const val ISLAND_UPDATE_INTERVAL_MS = 2_000L
        /** ProgressStyle 的进度满值（系统固定 0..1000）。 */
        private const val PROGRESS_MAX = 1000
        /** 通知操作按钮的 PendingIntent requestCode。 */
        private const val REQ_TOGGLE = 11
        private const val REQ_STOP = 12
        /** 点通知正文回到模拟页。 */
        private const val REQ_OPEN_SIMULATE = 13

        /** 进度落盘间隔：2s 足够，1Hz 只会白白增加磁盘写。 */
        private const val SAVE_INTERVAL_MS = 2_000L
        /** RemotePreferences 跨进程写入间隔。 */
        private const val REMOTE_WRITE_INTERVAL_MS = 500L
        /** Settings.Global 跨进程串的写入间隔（system_server IPC）。 */
        private const val GLOBAL_WRITE_INTERVAL_MS = 2_000L
        /** 真实 dt 的夹取范围：防止息屏/卡顿后一帧跑出几十秒。 */
        private const val MIN_TICK_MS = 50L
        private const val MAX_TICK_MS = 5_000L

        const val ACTION_START = "com.ghostrun.app.START"
        const val ACTION_PAUSE = "com.ghostrun.app.PAUSE"
        const val ACTION_RESUME = "com.ghostrun.app.RESUME"
        const val ACTION_STOP = "com.ghostrun.app.STOP"
        const val ACTION_UPDATE_CONFIG = "com.ghostrun.app.UPDATE_CONFIG"

        const val EXTRA_TRACK_JSON = "track_json"
        const val EXTRA_SPEED = "speed"
        const val EXTRA_STRIDE = "stride"
        const val EXTRA_PACING_MODE = "pacing_mode"
        const val EXTRA_MAX_SPEED = "max_speed"
        const val EXTRA_LOOPS = "loops"
        const val EXTRA_GNSS_JITTER = "gnss_jitter"
        const val EXTRA_PATH_JITTER = "path_jitter"
        const val EXTRA_ALT_JITTER = "alt_jitter"
        const val EXTRA_HR_PROFILE = "hr_profile"
        const val EXTRA_HR_JITTER_SCALE = "hr_jitter_scale"
        const val EXTRA_WIFI_BLOCK_MODE = "wifi_block_mode"
        const val EXTRA_PATH_JITTER_SIDE = "path_jitter_side"
        const val EXTRA_LINK_RATIO = "link_ratio"
        const val EXTRA_LINK_IDLE_TIMEOUT_SEC = "link_idle_timeout_sec"
        const val EXTRA_LINK_FALLBACK = "link_fallback"
        const val EXTRA_SPEED_PROFILE_ENABLED = "speed_profile_enabled"
        const val EXTRA_SPEED_PROFILE_COMPENSATE = "speed_profile_compensate"

        private const val KEY_SPEED = "speed"
        private const val KEY_MAX_SPEED = "max_speed"
        private const val KEY_LOOPS = "loops"
        // 注意：续跑路线用 SettingsStore.KEY_SIM_TRACK_JSON，实时步频用
        // SettingsStore.KEY_LIVE_CADENCE —— 都不能再写回同名的用户设置键
        // （"track_json" / "cadence"），否则会覆盖路线库与基准步频。
        private const val KEY_DISTANCE = "distance"
        private const val KEY_STEPS = "steps"
        private const val KEY_RUNNING = "running"
        const val KEY_PAUSED = "paused"
        private const val KEY_HEART_RATE = "heart_rate"
        private const val KEY_ELAPSED_MS = "elapsed_ms"
        private const val KEY_HR_CORE = "hr_core"
        private const val KEY_HR_DRIFT = "hr_drift"
        private const val KEY_HR_ACTIVE_SEC = "hr_active_sec"

        /**
         * Service → UI 的状态广播 action。
         *
         * 和 MainActivity.ACTION_SIM_STATE 必须同值，改一处同步改另一处。
         */
        const val ACTION_SIM_STATE = "com.ghostrun.app.SIM_STATE"
        const val EXTRA_RUNNING = "running"
        const val EXTRA_PAUSED = "paused"
        const val EXTRA_DISTANCE = "distance"
        const val EXTRA_STEPS = "steps"
        const val EXTRA_CADENCE = "cadence"
        const val EXTRA_LOOP_INDEX = "loop_index"
        const val EXTRA_HEART_RATE = "heart_rate"
    }
}

/**
 * 模拟进度快照：UI 侧唯一需要订阅的运行期状态。
 *
 * 之前 UI 要同时读 SharedPreferences（每秒轮询）+ currentLocation + speedHistory
 * 三条通道，三者都会各自触发整棵 UI 树重组；合成一个快照后只剩一条。
 */
data class SimProgress(
    val running: Boolean = false,
    val paused: Boolean = false,
    val distanceMeters: Double = 0.0,
    val stepCount: Long = 0L,
    val cadenceSpm: Double = 0.0,
    val loopIndex: Int = 0,
    val heartRateBpm: Int = 0,
)
