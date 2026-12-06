package com.ghostrun.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.location.MockLocationPermission
import com.ghostrun.app.service.MockLocationService
import com.ghostrun.app.service.RouteRecordingService
import com.ghostrun.app.ui.theme.GhostRunTheme
import com.ghostrun.app.ui.m3e.MainScreen as M3eMainScreen
import com.ghostrun.app.ui.miuix.MainScreen as MiuixMainScreen
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.SimulationConfig

/**
 * 主界面宿主 Activity。
 *
 * 职责边界（HANDOFF round3 第 4.4 节）：
 *  - Activity 只做权限、Service 启停、SharedPreferences 读写、路线状态持有；
 *  - 所有 UI 都是无状态 Composable，数据通过参数传下去；
 *  - 路线编辑逻辑（加点/清空/闭环）在本类的私有方法里，不散落到各个 composable。
 */
class MainActivity : ComponentActivity() {

    private var permissionState by mutableStateOf(false)
    private var mockPermissionState by mutableStateOf(false)
    /** 多路线库：全部路线 + 当前选中 id。 */
    private var tracksState by mutableStateOf<List<Track>>(emptyList())
    private var activeTrackIdState by mutableStateOf<String?>(null)

    /** 当前选中路线；id 失效回退首条；空库给一个安全的空路线。 */
    private val activeTrack: Track
        get() = tracksState.firstOrNull { it.id == activeTrackIdState }
            ?: tracksState.firstOrNull()
            ?: Track("", "未命名路线", emptyList(), false, 0L)
    private var configState by mutableStateOf(SimulationConfig())
    private var runningState by mutableStateOf(false)
    private var pausedState by mutableStateOf(false)
    private var distanceState by mutableStateOf(0.0)
    private var stepsState by mutableStateOf(0L)
    private var cadenceState by mutableStateOf(0.0)
    private var loopIndexState by mutableStateOf(0)
    private var heartRateState by mutableStateOf(0)
    private var heartRateStrategyState by mutableStateOf(HeartRateStrategy.SMART_PROTECT)
    private var lastEnabledMaxSpeedState by mutableStateOf(SettingsStore.DEFAULT_MAX_SPEED_MPS)
    private var themeModeState by mutableStateOf(AppThemeMode.SYSTEM)
    private var uiThemeState by mutableStateOf(AppUiTheme.MIUIX)
    private var monetState by mutableStateOf(true)
    private var useSatelliteMapState by mutableStateOf(false)
    private var wifiBlockModeState by mutableStateOf(WifiBlockMode.OFF)

    private lateinit var settings: SettingsStore

    /** 配置落盘/推送的节流（滑条每帧回调，不能每帧落盘 + 起前台服务）。 */
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingConfigPersist: Runnable? = null
    private var lastConfigPersistAt = 0L

    /** Service 的进度落在同一份 SharedPreferences 里，UI 定时读它刷新里程/步数。 */
    private val progressPrefs: android.content.SharedPreferences by lazy {
        getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            permissionState = result.values.all { it }
        }

    /** 真实跑步联动所需的「身体活动」权限，单独申请避免覆盖 permissionState。 */
    private val activityRecognitionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && configState.pacingMode == PacingMode.LINKED) {
                startSimulation()
            }
        }

    /**
     * Service 状态广播接收器。
     *
     * Service 目前只在启动/停止/完成时发一次广播，不是每帧都发
     * （每帧发广播会把主线程打满）。实时里程/步数在 1.4 接上之后再补。
     */
    private val serviceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_SIM_STATE) return
            runningState = intent.getBooleanExtra(EXTRA_RUNNING, false)
            pausedState = intent.getBooleanExtra(EXTRA_PAUSED, false)
            distanceState = intent.getDoubleExtra(EXTRA_DISTANCE, 0.0)
            stepsState = intent.getLongExtra(EXTRA_STEPS, 0L)
            cadenceState = intent.getDoubleExtra(EXTRA_CADENCE, 0.0)
            loopIndexState = intent.getIntExtra(EXTRA_LOOP_INDEX, 0)
            heartRateState = intent.getIntExtra(EXTRA_HEART_RATE, 0)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        settings = SettingsStore(this)
        configState = settings.toSimulationConfig()
        heartRateStrategyState = settings.heartRateStrategy
        lastEnabledMaxSpeedState = settings.lastEnabledMaxSpeedMps
        themeModeState = settings.themeMode
        uiThemeState = settings.uiTheme
        monetState = settings.monetEnabled
        useSatelliteMapState = settings.useSatelliteMap
        wifiBlockModeState = settings.wifiBlockMode
        syncProgressFromPrefs()
        loadTrackLibrary()
        permissionState = hasAllPermissions()
        mockPermissionState = checkMockPermission()

        // #26：清理上次被划卡/强杀后残留的 TestProvider。
        // 判定在后台线程里做：只有 MockLocationService 确实不在运行时才清，
        // 墓碑重建 / 模拟运行中切回都不会误伤（见 LocationLeakGuard 的说明）。
        com.ghostrun.app.location.LocationLeakGuard.clearStaleIfServiceDead(this)

        setContent {
            // 进度只有一条通道：Service 每次 tick / 状态变化推一个 SimProgress 快照。
            // 之前是「SharedPreferences 每秒轮询 + currentLocation + speedHistory」三条，
            // 三者都会各自触发整棵 UI 树重组，而且轮询每秒在主线程读 6 个 key。
            val progress by MockLocationService.progress.collectAsState()
            LaunchedEffect(progress) {
                runningState = progress.running
                pausedState = progress.paused
                distanceState = progress.distanceMeters
                stepsState = progress.stepCount
                cadenceState = progress.cadenceSpm
                loopIndexState = progress.loopIndex
                heartRateState = progress.heartRateBpm
            }

            val currentSimPoint by MockLocationService.currentLocation.collectAsState()
            val speedHistory by MockLocationService.speedHistory.collectAsState()
            val recordingState by RouteRecordingService.state.collectAsState()
            val gpsProviderEnabled by RouteRecordingService.gpsProviderEnabled.collectAsState()
            val effectiveLocation = currentSimPoint ?: if (runningState || pausedState || distanceState > 0.0) {
                activeTrack.pointAtDistance(distanceState)
            } else {
                null
            }

            GhostRunTheme {
                // 单 App 双主题：偏好落在 SettingsStore，切换后立即按当前分支渲染整套 UI。
                // 两套 MainScreen 参数保持一致，新增的主题参数只在设置页使用。
                when (uiThemeState) {
                    AppUiTheme.MIUIX -> MiuixMainScreen(
                        permissionGranted = permissionState,
                        onRequestPermission = { requestPermissions() },
                        track = activeTrack,
                        tracks = tracksState,
                        activeTrackId = activeTrackIdState,
                        config = configState,
                        running = runningState,
                        paused = pausedState,
                        distanceMeters = distanceState,
                        stepCount = stepsState,
                        cadenceSpm = cadenceState,
                        loopIndex = loopIndexState,
                        heartRateBpm = heartRateState,
                        speedHistory = speedHistory,
                        heartRateStrategy = heartRateStrategyState,
                        lastEnabledMaxSpeedMps = lastEnabledMaxSpeedState,
                        themeMode = themeModeState,
                        uiTheme = uiThemeState,
                        monetEnabled = monetState,
                        useSatelliteMap = useSatelliteMapState,
                        wifiBlockMode = wifiBlockModeState,
                        recordingState = recordingState,
                        gpsProviderEnabled = gpsProviderEnabled,
                        mockPermission = mockPermissionState,
                        currentLocation = effectiveLocation,
                        onTrackPointAdd = ::addTrackPoint,
                        onTrackClear = ::clearTrack,
                        onTrackToggleLoop = ::toggleLoop,
                        onTrackLoadSample = ::loadSampleTrack,
                        onTrackReplace = ::replaceTrack,
                        onSelectTrack = ::selectTrack,
                        onRenameTrack = ::renameTrack,
                        onDeleteTrack = ::deleteTrack,
                        onCreateTrack = ::createTrack,
                        onTrackPointDelete = ::deleteTrackPoint,
                        onConfigChange = ::updateConfig,
                        onHeartRateStrategyChange = ::updateHeartRateStrategy,
                        onThemeModeChange = ::updateThemeMode,
                        onUiThemeChange = ::updateUiTheme,
                        onMonetChange = ::updateMonet,
                        onUseSatelliteMapChange = ::updateUseSatelliteMap,
                        onWifiBlockModeChange = ::updateWifiBlockMode,
                        onStart = ::startSimulation,
                        onPause = ::pauseSimulation,
                        onResume = ::resumeSimulation,
                        onStop = ::stopSimulation,
                        onPrepareRecording = ::prepareRouteRecording,
                        onStartRecording = ::startRouteRecording,
                        onPauseRecording = ::pauseRouteRecording,
                        onResumeRecording = ::resumeRouteRecording,
                        onResetRecording = ::resetRouteRecording,
                        onStopRecording = ::stopRouteRecording,
                        onSaveRecordedTrack = ::saveRecordedTrack,
                        onRequestMockPermission = ::openMockSettings,
                    )

                    AppUiTheme.MD3E -> M3eMainScreen(
                        permissionGranted = permissionState,
                        onRequestPermission = { requestPermissions() },
                        track = activeTrack,
                        tracks = tracksState,
                        activeTrackId = activeTrackIdState,
                        config = configState,
                        running = runningState,
                        paused = pausedState,
                        distanceMeters = distanceState,
                        stepCount = stepsState,
                        cadenceSpm = cadenceState,
                        loopIndex = loopIndexState,
                        heartRateBpm = heartRateState,
                        speedHistory = speedHistory,
                        heartRateStrategy = heartRateStrategyState,
                        lastEnabledMaxSpeedMps = lastEnabledMaxSpeedState,
                        themeMode = themeModeState,
                        uiTheme = uiThemeState,
                        monetEnabled = monetState,
                        useSatelliteMap = useSatelliteMapState,
                        wifiBlockMode = wifiBlockModeState,
                        recordingState = recordingState,
                        gpsProviderEnabled = gpsProviderEnabled,
                        mockPermission = mockPermissionState,
                        currentLocation = effectiveLocation,
                        onTrackPointAdd = ::addTrackPoint,
                        onTrackClear = ::clearTrack,
                        onTrackToggleLoop = ::toggleLoop,
                        onTrackLoadSample = ::loadSampleTrack,
                        onTrackReplace = ::replaceTrack,
                        onSelectTrack = ::selectTrack,
                        onRenameTrack = ::renameTrack,
                        onDeleteTrack = ::deleteTrack,
                        onCreateTrack = ::createTrack,
                        onTrackPointDelete = ::deleteTrackPoint,
                        onConfigChange = ::updateConfig,
                        onHeartRateStrategyChange = ::updateHeartRateStrategy,
                        onThemeModeChange = ::updateThemeMode,
                        onUiThemeChange = ::updateUiTheme,
                        onMonetChange = ::updateMonet,
                        onUseSatelliteMapChange = ::updateUseSatelliteMap,
                        onWifiBlockModeChange = ::updateWifiBlockMode,
                        onStart = ::startSimulation,
                        onPause = ::pauseSimulation,
                        onResume = ::resumeSimulation,
                        onStop = ::stopSimulation,
                        onPrepareRecording = ::prepareRouteRecording,
                        onStartRecording = ::startRouteRecording,
                        onPauseRecording = ::pauseRouteRecording,
                        onResumeRecording = ::resumeRouteRecording,
                        onResetRecording = ::resetRouteRecording,
                        onStopRecording = ::stopRouteRecording,
                        onSaveRecordedTrack = ::saveRecordedTrack,
                        onRequestMockPermission = ::openMockSettings,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            serviceReceiver,
            IntentFilter(ACTION_SIM_STATE),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onResume() {
        super.onResume()
        // 从设置页回来后重新检查权限，并同步后台服务最新进度
        permissionState = hasAllPermissions()
        mockPermissionState = checkMockPermission()
        syncProgressFromPrefs()
    }

    override fun onStop() {
        flushPendingConfig()
        unregisterReceiver(serviceReceiver)
        super.onStop()
    }

    // ---------- 路线编辑 ----------

    /** 把当前路线库整体落盘：tracks_json + active_track_id（同时刷新 track_json 兼容）。 */
    private fun saveLibraryState() {
        val lib = TrackLibrary(tracksState, activeTrackIdState).normalized()
        tracksState = lib.tracks
        activeTrackIdState = lib.activeTrackId
        settings.tracksJson = TrackJsonCodec.encodeLibrary(lib)
        settings.activeTrackId = lib.activeTrackId
        lib.activeTrack?.let { settings.trackJson = TrackJsonCodec.encode(it) }
    }

    /** 首次启动加载路线库；旧版单条 track_json 自动迁移。 */
    private fun loadTrackLibrary() {
        val libJson = settings.tracksJson
        var lib: TrackLibrary? = null
        if (!libJson.isNullOrBlank()) {
            lib = runCatching { TrackJsonCodec.decodeLibrary(libJson) }.getOrNull()
        }
        if (lib == null || lib.tracks.isEmpty()) {
            val single = settings.trackJson
            if (!single.isNullOrBlank()) {
                val legacy = runCatching { TrackJsonCodec.decode(single) }.getOrNull()
                if (legacy != null && (legacy.isUsable() || legacy.points.isNotEmpty())) {
                    lib = TrackLibrary(listOf(legacy), legacy.id)
                }
            }
        }
        if (lib != null && lib.tracks.isNotEmpty()) {
            tracksState = lib.tracks
            activeTrackIdState = lib.activeTrackId
            // 旧数据首次迁移：原本没有 tracks_json 则补写落盘
            if (libJson.isNullOrBlank()) saveLibraryState()
        }
    }

    /** 对当前选中路线做变换并落盘；无选中则不操作。 */
    private fun updateActiveTrack(transform: (Track) -> Track) {
        val id = activeTrackIdState ?: return
        if (tracksState.none { it.id == id }) return
        tracksState = tracksState.map { if (it.id == id) transform(it) else it }
        saveLibraryState()
    }

    private fun createTrack() {
        val t = Track(
            id = Track.defaultId(),
            name = "新路线",
            points = emptyList(),
            loop = false,
            createdAt = System.currentTimeMillis(),
        )
        val lib = TrackLibrary(tracksState, activeTrackIdState).add(t, select = true).normalized()
        tracksState = lib.tracks
        activeTrackIdState = lib.activeTrackId
        saveLibraryState()
    }

    private fun selectTrack(id: String) {
        if (tracksState.none { it.id == id }) return
        activeTrackIdState = id
        saveLibraryState()
    }

    private fun renameTrack(id: String, name: String) {
        tracksState = TrackLibrary(tracksState, activeTrackIdState).rename(id, name).tracks
        saveLibraryState()
    }

    private fun deleteTrack(id: String) {
        val lib = TrackLibrary(tracksState, activeTrackIdState).remove(id)
        tracksState = lib.tracks
        activeTrackIdState = lib.activeTrackId
        saveLibraryState()
    }

    /**
     * 加一个点。
     *
     * 坐标来自画布的反投影，已经是 WGS-84，直接塞进 TrackPoint，不要再转一次。
     */
    private fun addTrackPoint(point: GeoPoint) {
        updateActiveTrack {
            it.copy(points = it.points + TrackPoint(point.lat, point.lng, point.alt))
        }
    }

    private fun clearTrack() {
        updateActiveTrack { it.copy(points = emptyList(), loop = false) }
    }

    private fun toggleLoop(loop: Boolean) {
        updateActiveTrack { it.copy(loop = loop) }
    }

    private fun deleteTrackPoint(index: Int) {
        updateActiveTrack { track ->
            if (index !in track.points.indices) track
            else track.copy(points = track.points.filterIndexed { i, _ -> i != index })
        }
    }

    private fun replaceTrack(newTrack: Track) {
        updateActiveTrack { it.copy(points = newTrack.points, loop = newTrack.loop) }
    }

    private fun loadSampleTrack(center: GeoPoint) {
        val sample = Track.loopAround(
            name = "示例跑道",
            center = center,
            radiusMeters = 200.0,
            vertices = 64,
        )
        updateActiveTrack { it.copy(points = sample.points, loop = sample.loop, name = sample.name) }
    }

    // ---------- 模拟启停 ----------

    /**
     * 启动模拟。
     *
     * 两道闸门（HANDOFF round3 第 2.1 节）：
     *  1. track.isUsable() 为 false 直接 return，绝不把空路线交给 Service；
     *  2. 模拟位置权限没给也 return，Service 侧 register() 会失败，白启动一次。
     *
     * 传给 Service 的坐标必须是 WGS-84，TrackJsonCodec.encode 写的就是 WGS-84，
     * 不要在这里做任何坐标系转换。
     */
    private fun syncProgressFromPrefs() {
        runningState = progressPrefs.getBoolean(SettingsStore.KEY_RUNNING, runningState)
        pausedState = !runningState && progressPrefs.getBoolean(SettingsStore.KEY_PAUSED, pausedState)
        distanceState = progressPrefs.getFloat(SettingsStore.KEY_DISTANCE, 0f).toDouble()
        stepsState = progressPrefs.getLong(SettingsStore.KEY_STEPS, 0L)
        cadenceState = progressPrefs.getFloat(SettingsStore.KEY_CADENCE, 0f).toDouble()
        heartRateState = if (runningState) {
            progressPrefs.getInt(SettingsStore.KEY_HEART_RATE, 0)
        } else {
            0
        }
    }

    private fun Intent.putSimulationConfigExtras(cfg: SimulationConfig) {
        putExtra(MockLocationService.EXTRA_SPEED, cfg.targetSpeedMps)
        putExtra(MockLocationService.EXTRA_CADENCE, cfg.baseCadenceSpm)
        putExtra(MockLocationService.EXTRA_STRIDE, cfg.strideMeters)
        putExtra(MockLocationService.EXTRA_PACING_MODE, cfg.pacingMode.name)
        putExtra(MockLocationService.EXTRA_MAX_SPEED, cfg.maxSpeedMps)
        putExtra(MockLocationService.EXTRA_LOOPS, cfg.loopCount)
        putExtra(MockLocationService.EXTRA_GNSS_JITTER, cfg.gnssSatelliteJitterRatio)
        putExtra(MockLocationService.EXTRA_PATH_JITTER, cfg.pathJitterMeters)
        putExtra(MockLocationService.EXTRA_ALT_JITTER, cfg.altitudeJitterMeters)
        putExtra(MockLocationService.EXTRA_HR_PROFILE, cfg.heartRateProfile.name)
        putExtra(MockLocationService.EXTRA_HR_JITTER_SCALE, cfg.heartRateJitterScale)
        putExtra(MockLocationService.EXTRA_PATH_JITTER_SIDE, cfg.pathJitterSide.name)
        putExtra(MockLocationService.EXTRA_LINK_RATIO, cfg.linkRatio)
        putExtra(MockLocationService.EXTRA_LINK_IDLE_TIMEOUT_SEC, cfg.linkIdleTimeoutSec)
        putExtra(MockLocationService.EXTRA_LINK_FALLBACK, cfg.linkFallbackToConfig)
        putExtra(MockLocationService.EXTRA_WIFI_BLOCK_MODE, wifiBlockModeState.name)
    }

    private fun startSimulation() {
        val track = activeTrack
        if (!track.isUsable()) return
        if (!checkMockPermission()) return
        flushPendingConfig()
        if (configState.pacingMode == PacingMode.LINKED && !hasActivityRecognition()) {
            Toast.makeText(this, "真实跑步联动需要『身体活动』权限，请授权后重试", Toast.LENGTH_LONG).show()
            activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            return
        }
        if (RouteRecordingService.isServiceActive.value) {
            stopRouteRecording()
        }

        val intent = Intent(this, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_START
            putExtra(
                MockLocationService.EXTRA_TRACK_JSON,
                TrackJsonCodec.encode(track),
            )
            putSimulationConfigExtras(configState)
        }
        startForegroundService(intent)
        runningState = true
        pausedState = false
    }

    private fun pauseSimulation() {
        if (!runningState) return
        val intent = Intent(this, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_PAUSE
        }
        startService(intent)
        runningState = false
        pausedState = true
    }

    private fun resumeSimulation() {
        if (runningState || !pausedState) return
        val intent = Intent(this, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_RESUME
        }
        startForegroundService(intent)
        runningState = true
        pausedState = false
    }

    private fun stopSimulation() {
        val intent = Intent(this, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_STOP
        }
        startService(intent)
        runningState = false
        pausedState = false
        distanceState = 0.0
        stepsState = 0L
        cadenceState = 0.0
        loopIndexState = 0
        heartRateState = 0
    }

    // ---------- 路径录制 ----------

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun prepareRouteRecording() {
        if (!hasLocationPermission()) return
        if (runningState || pausedState) {
            stopSimulation()
        }
        val intent = Intent(this, RouteRecordingService::class.java).apply {
            action = RouteRecordingService.ACTION_PREPARE
        }
        startForegroundService(intent)
    }

    private fun startRouteRecording() {
        if (!hasLocationPermission()) return
        if (runningState || pausedState) {
            stopSimulation()
        }
        val intent = Intent(this, RouteRecordingService::class.java).apply {
            action = RouteRecordingService.ACTION_START
        }
        startForegroundService(intent)
    }

    private fun pauseRouteRecording() {
        val intent = Intent(this, RouteRecordingService::class.java).apply {
            action = RouteRecordingService.ACTION_PAUSE
        }
        startService(intent)
    }

    private fun resumeRouteRecording() {
        if (!hasLocationPermission()) return
        if (runningState || pausedState) {
            stopSimulation()
        }
        val intent = Intent(this, RouteRecordingService::class.java).apply {
            action = RouteRecordingService.ACTION_RESUME
        }
        startForegroundService(intent)
    }

    private fun resetRouteRecording() {
        val intent = Intent(this, RouteRecordingService::class.java).apply {
            action = RouteRecordingService.ACTION_RESET
        }
        startService(intent)
    }

    private fun stopRouteRecording() {
        if (RouteRecordingService.isServiceActive.value) {
            val intent = Intent(this, RouteRecordingService::class.java).apply {
                action = RouteRecordingService.ACTION_STOP
            }
            startService(intent)
        }
    }

    private fun saveRecordedTrack(recorded: Track) {
        // 追加到路线库并选中，不再覆盖旧路线
        val lib = TrackLibrary(tracksState, activeTrackIdState).add(recorded, select = true).normalized()
        tracksState = lib.tracks
        activeTrackIdState = lib.activeTrackId
        saveLibraryState()
        stopRouteRecording()
    }

    /**
     * 设置页改动 → 写 SharedPreferences + 更新内存里的 config。
     *
     * Service 下次 ACTION_START 会从同一份 key 读，
     * 所以这里必须落盘，不能只改内存。
     */
    private fun updateConfig(newConfig: SimulationConfig) {
        // 内存态立刻更新（UI 跟手），落盘与推给 Service 做节流 + 尾部补发：
        // 滑条 onValueChange 是每帧回调的，直接同步落盘会产生每帧 16 次写 + 一次前台服务 IPC。
        configState = newConfig
        scheduleConfigPersist(newConfig)
    }

    private fun scheduleConfigPersist(cfg: SimulationConfig) {
        val now = SystemClock.elapsedRealtime()
        pendingConfigPersist?.let { mainHandler.removeCallbacks(it) }
        if (now - lastConfigPersistAt >= CONFIG_PERSIST_INTERVAL_MS) {
            lastConfigPersistAt = now
            persistAndPushConfig(cfg)
        } else {
            val r = Runnable {
                lastConfigPersistAt = SystemClock.elapsedRealtime()
                persistAndPushConfig(cfg)
            }
            pendingConfigPersist = r
            mainHandler.postDelayed(r, CONFIG_PERSIST_INTERVAL_MS)
        }
    }

    private fun persistAndPushConfig(cfg: SimulationConfig) {
        settings.writeSimulationConfig(cfg)
        lastEnabledMaxSpeedState = settings.lastEnabledMaxSpeedMps
        if (runningState || pausedState) {
            val intent = Intent(this, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_UPDATE_CONFIG
                putSimulationConfigExtras(cfg)
            }
            ContextCompat.startForegroundService(this, intent)
        }
    }

    /** 把还挂在节流队列里的最后一次配置立刻落盘/推送，避免丢最终值。 */
    private fun flushPendingConfig() {
        val pending = pendingConfigPersist ?: return
        pendingConfigPersist = null
        mainHandler.removeCallbacks(pending)
        pending.run()
    }

    /**
     * 设置页改 WiFi 反检测策略：落盘 + 推给运行中的 Service（本任务 Service 只存字段）。
     */
    private fun updateWifiBlockMode(mode: WifiBlockMode) {
        wifiBlockModeState = mode
        settings.wifiBlockMode = mode
        if (runningState || pausedState) {
            val intent = Intent(this, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_UPDATE_CONFIG
                putSimulationConfigExtras(configState)
            }
            ContextCompat.startForegroundService(this, intent)
        }
    }

    private fun updateHeartRateStrategy(strategy: HeartRateStrategy) {
        heartRateStrategyState = strategy
        settings.heartRateStrategy = strategy
        if (runningState) {
            val intent = Intent(this, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_UPDATE_CONFIG
                putSimulationConfigExtras(configState)
            }
            ContextCompat.startForegroundService(this, intent)
        }
    }

    private fun updateThemeMode(mode: AppThemeMode) {
        themeModeState = mode
        settings.themeMode = mode
    }

    private fun updateUiTheme(theme: AppUiTheme) {
        uiThemeState = theme
        settings.uiTheme = theme
    }

    private fun updateMonet(enabled: Boolean) {
        monetState = enabled
        settings.monetEnabled = enabled
    }

    private fun updateUseSatelliteMap(satellite: Boolean) {
        useSatelliteMapState = satellite
        settings.useSatelliteMap = satellite
    }

    // ---------- 权限 ----------

    private fun hasAllPermissions(): Boolean {
        return requiredPermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissions() {
        permissionLauncher.launch(requiredPermissions())
    }

    private fun requiredPermissions(): Array<String> = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.POST_NOTIFICATIONS,
        Manifest.permission.ACTIVITY_RECOGNITION,
    )

    /**
     * 模拟位置权限。
     *
     * 拿不到就返回 false，`startSimulation()` 会直接 return，
     * 不会白启动一次 Service（Service 侧 register() 失败也只是记日志）。
     */
    private fun checkMockPermission(): Boolean {
        return MockLocationPermission.isGranted(this)
    }

    private fun hasActivityRecognition(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * 跳到开发者选项，让用户把 GhostRun 设为模拟位置应用。
     *
     * 这是原项目「必须手动选模拟位置 App」的痛点，
     * 系统限制绕不过去，只能把引导做顺滑。
     */
    private fun openMockSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (t: Throwable) {
            // 个别 ROM 没有这个入口，退回应用详情页
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + packageName),
                    ),
                )
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        /** 滑条拖动时配置落盘/推送的最小间隔。 */
        private const val CONFIG_PERSIST_INTERVAL_MS = 200L

        /**
         * Service → UI 的状态广播 action。
         *
         * 和 MockLocationService 里的同名常量必须一致，改一处必须同步改另一处。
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
