package com.ghostrun.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.ghostrun.app.MainActivity
import com.ghostrun.app.R
import com.ghostrun.app.data.EnvSnapshotStore
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.location.TestProviderManager
import com.ghostrun.app.xposed.XposedManager
import com.ghostrun.core.env.EnvSamplingPolicy
import com.ghostrun.core.env.EnvWire
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordedLocationSample
import com.ghostrun.core.route.SampleDecision
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.TrackRecorder
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimStateProtocol
import com.ghostrun.core.sim.SimStateSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 真实路径录制前台服务。
 *
 * 关键约束：
 * 1. **禁止位置注入**：启动/准备录制前立即停止 [MockLocationService] 并注销 TestProvider，
 *    同时通过 [isServiceActive] 阻止模拟服务在录制期间启动或注入任何测试坐标；
 * 2. **只采集真实 WGS-84 GPS**：仅订阅 [LocationManager.GPS_PROVIDER]，并过滤 isMock 坐标；
 * 3. **息屏保活**：独立前台服务 + PARTIAL_WAKE_LOCK，手机息屏放兜里也能稳定记录轨迹。
 */
class RouteRecordingService : Service() {

    private lateinit var locationManager: LocationManager
    private lateinit var handlerThread: HandlerThread
    private lateinit var handler: Handler
    private var wakeLock: PowerManager.WakeLock? = null
    private val recorder = TrackRecorder()
    // 下面三个字段同时被主线程（onStartCommand / onDestroy）和 HandlerThread 读写，
    // 不加 @Volatile 时跨线程可见性没有保证。
    @Volatile
    private var listeningGps = false
    @Volatile
    private var lastNotificationAt = 0L
    /** Android 16+ 实况通知（Live Updates）是否可用。 */
    private var liveUpdateSupported = false
    /** 上次发快照时的点数，用来避免每个 GPS 点都拷一遍整份列表。 */
    @Volatile
    private var lastPublishedPointCount = -1
    private lateinit var settingsStore: SettingsStore
    /** 当前通知样式：实况通知 / 小米超级岛二选一，录制期间跟随设置。 */
    private var notificationStyle = NotificationStyle.LIVE_UPDATE

    /** #161：上次环境锚点采样的时间与位置（100 m / 30 s 节流）。 */
    private var lastEnvCaptureAtMs = 0L
    private var lastEnvAnchorGeo: GeoPoint? = null

    /**
     * 收尾是否已执行过。
     *
     * `ACTION_STOP` 与 `onDestroy()` 都会调 [shutdownRecording]，而收尾里的
     * `ensureNoMockInjection()` 会 stopService(MockLocationService) 并把
     * `KEY_RUNNING` 复位成 false——用户「停止录制后立刻开始模拟」时，
     * 迟到的 `onDestroy()` 会把刚起的模拟服务强杀，UI 却显示运行中。
     */
    @Volatile
    private var shutDown = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {
            _gpsProviderEnabled.value = isGpsEnabled()
            if (provider == LocationManager.GPS_PROVIDER) {
                startGpsUpdates()
            }
            refreshGpsNotification()
        }

        override fun onProviderDisabled(provider: String) {
            _gpsProviderEnabled.value = isGpsEnabled()
            refreshGpsNotification()
        }
    }

    private val elapsedTicker = object : Runnable {
        override fun run() {
            if (!isServiceActive.value) return
            publishState()
            if (recorder.snapshot().phase == RecordingPhase.RECORDING) {
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        handlerThread = HandlerThread("GhostRunRouteRecord", Process.THREAD_PRIORITY_FOREGROUND)
        handlerThread.start()
        handler = Handler(handlerThread.looper)

        createNotificationChannel()
        settingsStore = SettingsStore(this)
        notificationStyle = settingsStore.notificationStyle
        liveUpdateSupported = LiveUpdate.isSupported(this)
        startForeground(NOTIFICATION_ID, buildNotification("准备录制（已关闭位置注入）"))
        acquireWakeLock()

        // 新一轮录制：作废上一轮的收尾标记，否则本次收尾会被当成「已收尾」直接跳过。
        shutDown = false
        _isServiceActive.value = true
        ensureNoMockInjection()
        _gpsProviderEnabled.value = isGpsEnabled()
        startGpsUpdates()
        publishState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_PREPARE -> {
                shutDown = false
                _isServiceActive.value = true
                ensureNoMockInjection()
                _gpsProviderEnabled.value = isGpsEnabled()
                startGpsUpdates()
                publishState()
                updateNotification("等待开始录制 · 仅真实定位")
            }

            ACTION_START -> {
                shutDown = false
                _isServiceActive.value = true
                ensureNoMockInjection()
                _gpsProviderEnabled.value = isGpsEnabled()
                startGpsUpdates()
                if (!_gpsProviderEnabled.value) {
                    publishState()
                    updateNotification("位置服务未开启 · 无法开始录制")
                    return START_NOT_STICKY
                }
                // 已在录制 / 暂停中再收到 START：TrackRecorder.start() 会无条件清空已录点，
                // 等于把用户刚录的轨迹直接丢掉。重复指令直接忽略。
                val phase = recorder.snapshot().phase
                if (phase != RecordingPhase.IDLE) {
                    Log.w(TAG, "ACTION_START ignored: recorder is $phase")
                    publishState()
                    return START_NOT_STICKY
                }
                recorder.start()
                lastEnvCaptureAtMs = 0L
                lastEnvAnchorGeo = null
                lastPublishedPointCount = -1
                publishState()
                handler.removeCallbacks(elapsedTicker)
                handler.postDelayed(elapsedTicker, 1000L)
                updateNotification("正在录制真实路径 · 0 m")
            }

            ACTION_PAUSE -> {
                recorder.pause()
                handler.removeCallbacks(elapsedTicker)
                publishState()
                updateNotification("录制已暂停")
            }

            ACTION_RESUME -> {
                ensureNoMockInjection()
                _gpsProviderEnabled.value = isGpsEnabled()
                startGpsUpdates()
                if (!_gpsProviderEnabled.value) {
                    publishState()
                    updateNotification("位置服务未开启 · 无法继续录制")
                    return START_NOT_STICKY
                }
                recorder.resume()
                publishState()
                handler.removeCallbacks(elapsedTicker)
                handler.postDelayed(elapsedTicker, 1000L)
                updateNotification("继续录制真实路径")
            }

            ACTION_RESET -> {
                recorder.stop()
                handler.removeCallbacks(elapsedTicker)
                val currentLoc = recorder.snapshot().currentLocation
                val currentAcc = recorder.snapshot().lastAccuracyMeters
                recorder.reset()
                lastEnvCaptureAtMs = 0L
                lastEnvAnchorGeo = null
                lastPublishedPointCount = -1
                if (currentLoc != null) {
                    recorder.onSample(
                        RecordedLocationSample(
                            lat = currentLoc.lat,
                            lng = currentLoc.lng,
                            alt = currentLoc.alt,
                            accuracyMeters = currentAcc,
                            isMock = false,
                        ),
                    )
                }
                publishState()
                updateNotification("准备录制（已关闭位置注入）")
            }

            ACTION_STOP -> {
                // 通知栏 / 超级岛的「停止」= 停止采集，但轨迹保留在 recorder 里等界面保存，
                // 不能在用户点保存前 reset 掉（P1-15）。
                recorder.stop()
                shutdownRecording(preservePending = true)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_DISCARD -> {
                // 用户明确放弃/离开录制页：才真正清空。
                shutdownRecording()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        shutdownRecording()
        releaseWakeLock()
        handlerThread.quitSafely()
        super.onDestroy()
    }

    /**
     * 录制收尾。必须幂等：`ACTION_STOP` 与 `onDestroy()` 都会走到这里，
     * 第二次执行会把用户随后启动的模拟服务强杀。
     */
    @Synchronized
    private fun shutdownRecording(preservePending: Boolean = false) {
        if (shutDown) return
        shutDown = true

        handler.removeCallbacks(elapsedTicker)
        stopGpsUpdates()
        if (preservePending) {
            if (recorder.snapshot().phase == RecordingPhase.RECORDING ||
                recorder.snapshot().phase == RecordingPhase.PAUSED
            ) {
                recorder.stop()
            }
        } else {
            recorder.reset()
        }
        lastPublishedPointCount = -1
        _isServiceActive.value = false
        publishState()
        HyperIsland.cancel(this)
        // 收尾：确保模拟服务停止、TestProvider 注销，并把 running/paused 落盘复位
        ensureNoMockInjection()
        resetSimPersistedFlags()
    }

    /**
     * 录制结束后复位模拟状态落盘，避免 UI / 系统里残留 running=true、旧里程等模拟数据。
     */
    private fun resetSimPersistedFlags() {
        try {
            getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(SettingsStore.KEY_RUNNING, false)
                .putBoolean(SettingsStore.KEY_PAUSED, false)
                .putFloat(SettingsStore.KEY_DISTANCE, 0f)
                .putLong(SettingsStore.KEY_STEPS, 0L)
                .remove(SettingsStore.KEY_ENV_WIRE)
                .apply()
        } catch (_: Throwable) {
        }
        val emptyEncoded = SimStateProtocol.encode(SimStateSnapshot())
        XposedManager.writeRemoteSimState(emptyEncoded)
        XposedManager.writeRemoteEnvState(EnvWire.off().encode())
        try {
            // 必须走 SimStateProtocol 编码：以前这里写死 7 字段旧串，
            // latBits/lngBits 会变成 (0,0)、其余尾部字段全部回默认值。
            // 与 RemotePreferences 通道共用同一个 emptyEncoded，保持两条通道一致；
            // 复位语义是 running=false，模块据此停止合成，updatedAtMs 取 0 不影响结果。
            android.provider.Settings.Global.putString(
                contentResolver,
                SimStateProtocol.GLOBAL_KEY,
                emptyEncoded,
            )
        } catch (_: Throwable) {
        }
    }

    /**
     * 强制停止任何模拟定位并移除 TestProvider，确保录制期间不会注入任何模拟坐标。
     */
    private fun ensureNoMockInjection() {
        try {
            stopService(Intent(this, MockLocationService::class.java))
        } catch (t: Throwable) {
            Log.w(TAG, "stop MockLocationService failed", t)
        }
        // unregister 是 LocationManager 的 Binder 调用，不在主线程上执行。
        // 注意：这里只清残留 provider，MockLocationService 自己收尾时还会再注销一次，
        // 放后台执行不会丢收尾——服务已 stopService，它自己的 onDestroy 会兜住。
        handler.post {
            try {
                TestProviderManager(locationManager).unregister()
            } catch (t: Throwable) {
                Log.w(TAG, "unregister TestProvider failed", t)
            }
        }
    }

    private fun isGpsEnabled(): Boolean {
        return try {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        } catch (_: Throwable) {
            false
        }
    }

    /** GPS 总开关变化后刷新通知和超级岛文案（不重新注册监听器）。 */
    private fun refreshGpsNotification() {
        if (!isServiceActive.value) return
        publishState()
        val phase = _state.value.phase
        val text = when (phase) {
            RecordingPhase.IDLE -> if (_gpsProviderEnabled.value) "等待开始录制 · 仅真实定位" else "位置服务未开启 · 无法开始录制"
            RecordingPhase.RECORDING -> "正在录制真实路径 · ${formatDistance(_state.value.totalDistanceMeters)}"
            RecordingPhase.PAUSED -> "录制已暂停"
            RecordingPhase.STOPPED -> "录制已停止 · 待保存"
        }
        updateNotification(text)
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startGpsUpdates() {
        if (listeningGps) return
        if (!hasLocationPermission()) {
            Log.w(TAG, "missing ACCESS_FINE_LOCATION, cannot listen GPS")
            return
        }
        try {
            // 即使 GPS 总开关当前是关的也要注册监听器：requestLocationUpdates 对
            // 「已关闭的 provider」不会失败，但只有注册过才能在用户重新打开定位时
            // 收到 onProviderEnabled 回调。以前在这里提前 return，用户从快捷设置里
            // 打开 GPS 后页面一直停在「系统 GPS 未开启」、开始按钮永远不可点。
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                0f,
                locationListener,
                handlerThread.looper,
            )
            listeningGps = true

            // 若已有较新的真实历史 GPS 点，先刷新地图蓝点预览（不会计入未开始的轨迹）
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { last ->
                if (System.currentTimeMillis() - last.time <= 5 * 60 * 1000L) {
                    handleLocation(last)
                }
            }
        } catch (se: SecurityException) {
            Log.e(TAG, "GPS requestLocationUpdates denied", se)
        } catch (t: Throwable) {
            Log.e(TAG, "GPS requestLocationUpdates failed", t)
        }
    }

    private fun stopGpsUpdates() {
        if (!listeningGps) return
        try {
            locationManager.removeUpdates(locationListener)
        } catch (_: Throwable) {
        }
        listeningGps = false
    }

    private fun handleLocation(location: Location) {
        val isMock = isLocationMock(location)
        val sample = RecordedLocationSample(
            lat = location.latitude,
            lng = location.longitude,
            alt = if (location.hasAltitude()) location.altitude else 0.0,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else null,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else null,
            timestampMs = if (location.time > 0L) location.time else System.currentTimeMillis(),
            isMock = isMock,
        )
        val decision = recorder.onSample(sample)
        if (decision == SampleDecision.ACCEPTED) {
            maybeCaptureEnvAnchor(location.latitude, location.longitude)
        }
        // snapshot() 会把整份点列表拷出来（长距离录制时是几千个对象）。
        // 只有点数真的变了才重发快照；其余情况交给 1Hz 的 elapsedTicker。
        val count = recorder.pointCount()
        if (count != lastPublishedPointCount) {
            lastPublishedPointCount = count
            val snap = publishState()
            if (snap.phase == RecordingPhase.RECORDING) {
                val now = System.currentTimeMillis()
                if (now - lastNotificationAt >= 2000L) {
                    lastNotificationAt = now
                    updateNotification(
                        String.format(
                            Locale.US,
                            "正在录制 · %.0f m · %d 点",
                            snap.totalDistanceMeters,
                            snap.points.size,
                        ),
                    )
                }
            }
        } else if (_state.value.phase != RecordingPhase.RECORDING) {
            // 准备 / 暂停阶段点数不变，但当前位置、精度、GPS 就绪状态需要跟着刷新，
            // 否则第一次低精度点被拒后，界面会一直停在「搜星定位中」，暂停时蓝点也不动。
            // 录制阶段由 elapsedTicker 每秒兜底，不需要在这里重复发布。
            publishState()
        }
    }

    /**
     * #161：按 100 m / 30 s 节流采集当前周边 Wi-Fi / 基站环境锚点，并挂到刚采纳的航点上。
     * 只在录音设置开启「录制时采集环境锚点」且拿到定位权限时执行；采集失败不更新节流状态，下一个点重试。
     */
    private fun maybeCaptureEnvAnchor(lat: Double, lng: Double) {
        if (!settingsStore.envCaptureEnabled) return
        val now = System.currentTimeMillis()
        val current = GeoPoint(lat, lng)
        val distance = lastEnvAnchorGeo?.let { Geo.distanceMeters(it, current) }
        val elapsed = if (lastEnvCaptureAtMs > 0L) now - lastEnvCaptureAtMs else null
        if (!EnvSamplingPolicy.shouldCapture(distance, elapsed)) return
        val anchor = EnvSnapshotStore.captureCurrentEnvironment(this) ?: return
        if (recorder.attachEnvToLastPoint(anchor)) {
            lastEnvCaptureAtMs = now
            lastEnvAnchorGeo = current
        }
    }

    private fun isLocationMock(location: Location): Boolean {
        val systemMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            location.isMock
        } else {
            @Suppress("DEPRECATION")
            location.isFromMockProvider
        }
        val extraMock = location.extras?.getBoolean("mock", false) == true
        return systemMock || extraMock
    }

    private fun publishState(): TrackRecorderState {
        val snap = recorder.snapshot()
        _state.value = snap
        return snap
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "路径录制",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "真实路径录制状态"
            }
            nm.createNotificationChannel(channel)

            val liveChannel = NotificationChannel(
                LIVE_CHANNEL_ID,
                "路径录制 · 实况与流体云",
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

    private fun recordingShortCriticalText(phase: RecordingPhase): String {
        if (phase == RecordingPhase.PAUSED) return "已暂停"
        val meters = _state.value.totalDistanceMeters
        return if (meters >= 1.0) formatDistance(meters) else "录制中"
    }

    private fun contentsIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
        return PendingIntent.getActivity(
            this,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceAction(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, RouteRecordingService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * 前台通知。录制中用实况通知（ColorOS 16+ 自动渲染为流体云）展示「录制中」的持续活动，
     * 并给出暂停/继续、停止两个操作；其他阶段退回普通常驻通知。
     */
    private fun buildNotification(text: String, promote: Boolean = false): Notification {
        val phase = _state.value.phase
        val activePhase = phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED
        val live = promote && liveUpdateSupported &&
            notificationStyle == NotificationStyle.LIVE_UPDATE &&
            LiveUpdate.isApiSupported() &&
            activePhase

        val builder = NotificationCompat.Builder(this, activeChannelId())
            .setContentTitle("GhostRun 路径录制")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentIntent(contentsIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)

        if (live) {
            val style = NotificationCompat.ProgressStyle()
                .setStyledByProgress(false)
                .setProgressIndeterminate(true)
                .setProgressTrackerIcon(IconCompat.createWithResource(this, R.drawable.ic_stat_record))
            builder
                .setStyle(style)
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(LiveUpdate.shortText(recordingShortCriticalText(phase)))
        }

        if (promote && activePhase) {
            val isPaused = phase == RecordingPhase.PAUSED
            builder.addAction(
                NotificationCompat.Action.Builder(
                    IconCompat.createWithResource(
                        this,
                        if (isPaused) R.drawable.ic_stat_play else R.drawable.ic_stat_pause,
                    ),
                    if (isPaused) "继续" else "暂停",
                    serviceAction(
                        if (isPaused) ACTION_RESUME else ACTION_PAUSE,
                        REQ_TOGGLE,
                    ),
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

    private fun updateNotification(text: String) {
        notificationStyle = settingsStore.notificationStyle
        liveUpdateSupported = LiveUpdate.isSupported(this)
        val nm = getSystemService(NotificationManager::class.java)
        val phase = _state.value.phase
        nm.notify(
            NOTIFICATION_ID,
            buildNotification(
                text,
                promote = phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED,
            ),
        )
        syncIsland(phase, text)
    }

    /** 选了超级岛时把录制状态也推上岛；选实况通知（或还没开始录）就撤岛。 */
    private fun syncIsland(phase: RecordingPhase, shadeText: String) {
        if (notificationStyle != NotificationStyle.HYPER_ISLAND) {
            HyperIsland.cancel(this)
            return
        }
        // GPS 总开关关闭时根本不发可点的超级岛：它之前只按 phase 判 startable，
        // 会让超级岛的「开始」在页面按钮已禁用时仍能拉起 recorder（P1-16）。
        if (phase == RecordingPhase.IDLE && !_gpsProviderEnabled.value) {
            HyperIsland.cancel(this)
            return
        }
        val snap = _state.value
        val paused = phase == RecordingPhase.PAUSED
        val preparing = phase == RecordingPhase.IDLE
        val state = when (phase) {
            RecordingPhase.PAUSED -> "已暂停"
            RecordingPhase.IDLE -> "准备中"
            RecordingPhase.STOPPED -> "待保存"
            else -> "录制中"
        }
        val distance = formatDistance(snap.totalDistanceMeters)
        val detail = if (preparing) {
            // 必须读真实状态而不是匹配文案：通知文案本身就含「已关闭位置注入」，
            // contains("关闭位置") 恒为 true，导致 GPS 明明开着也报「位置服务未开启」。
            if (!_gpsProviderEnabled.value) "位置服务未开启" else "搜星定位中·仅真实定位"
        } else {
            "${snap.points.size}点·${formatElapsed(snap.activeElapsedMillis)}"
        }
        HyperIsland.updateRecording(
            context = this,
            title = "$state·$distance",
            content = detail,
            capsuleTitle = if (preparing) "路径录制" else state,
            capsuleContent = if (preparing) "准备中" else distance,
            aodTitle = state,
            paused = paused,
            shadeText = shadeText,
            startable = preparing && _gpsProviderEnabled.value,
        )
    }

    private fun formatDistance(meters: Double): String =
        if (meters < 1000.0) {
            "${meters.roundToInt()}m"
        } else {
            String.format(Locale.US, "%.2fkm", meters / 1000.0)
        }

    private fun formatElapsed(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GhostRun:Record").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "wake lock failed", t)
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
        private val _state = MutableStateFlow(TrackRecorderState())
        val state: StateFlow<TrackRecorderState> = _state

        private val _isServiceActive = MutableStateFlow(false)
        val isServiceActive: StateFlow<Boolean> = _isServiceActive

        private val _gpsProviderEnabled = MutableStateFlow(true)
        val gpsProviderEnabled: StateFlow<Boolean> = _gpsProviderEnabled

        private const val TAG = "GhostRunRecord"
        private const val CHANNEL_ID = "ghostrun_record"
        private const val LIVE_CHANNEL_ID = "ghostrun_record_live"
        private const val NOTIFICATION_ID = 2

        /** Android 16（API 36）起支持进度型实况通知。 */
        /** 通知操作按钮的 PendingIntent requestCode。 */
        private const val REQ_TOGGLE = 21
        private const val REQ_STOP = 22

        const val ACTION_PREPARE = "com.ghostrun.app.RECORD_PREPARE"
        const val ACTION_START = "com.ghostrun.app.RECORD_START"
        const val ACTION_PAUSE = "com.ghostrun.app.RECORD_PAUSE"
        const val ACTION_RESUME = "com.ghostrun.app.RECORD_RESUME"
        const val ACTION_RESET = "com.ghostrun.app.RECORD_RESET"
        const val ACTION_STOP = "com.ghostrun.app.RECORD_STOP"
        const val ACTION_DISCARD = "com.ghostrun.app.RECORD_DISCARD"
    }
}
