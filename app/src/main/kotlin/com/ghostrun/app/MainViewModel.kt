package com.ghostrun.app

import android.Manifest
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.ConfigPersistThrottle
import com.ghostrun.app.data.EnvSnapshotStore
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.LibraryWriteCoordinator
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.SyncClient
import com.ghostrun.app.data.SyncResult
import com.ghostrun.app.data.SyncStore
import com.ghostrun.app.data.TrackSyncEngine
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.location.MockLocationPermission
import com.ghostrun.app.service.MockLocationService
import com.ghostrun.app.service.RouteRecordingService
import com.ghostrun.app.ui.settings.LocalNetworkPermission
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.TrackPresets
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.SimulationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主界面状态与业务动作的唯一持有者（issue #24）。
 *
 * 从 `MainActivity` 搬出来的东西：
 * - 19 个 `by mutableStateOf` 字段 → 一个 [MainUiState] + [MutableStateFlow]；
 * - 路线库读写、模拟启停、录制启停、设置落盘 → 本类的方法；
 * - Service 进度/定位/录制状态的 collect → `viewModelScope`（原来在 composition 里）。
 *
 * 刻意**没有**搬进来的：
 * - 权限申请（需要 Activity result launcher）与「跳到开发者选项」（需要 startActivity），
 *   仍由 Activity 发起，结果回传给 [onPermissionResult] / [onActivityRecognitionResult]。
 * - 配置落盘的 200ms 节流逻辑保持原样：滑条每帧回调不能每帧写盘 + 起服务。
 */
class MainViewModel(application: Application) : AndroidViewModel(application), MainUiActions {

    private val settings = SettingsStore(application)

    /** 手机端配对信息（PR-C2）：电脑主动发起同步时，前台长轮询它的命令。 */
    private val syncStore = SyncStore(application)
    private var syncCommandJob: Job? = null

    private val _uiState = MutableStateFlow(
        MainUiState(
            config = settings.toSimulationConfig(),
            heartRateStrategy = settings.heartRateStrategy,
            lastEnabledMaxSpeedMps = settings.lastEnabledMaxSpeedMps,
            themeMode = settings.themeMode,
            uiTheme = settings.uiTheme,
            uiScale = settings.uiScale,
            fontScale = settings.fontScale,
            monetEnabled = settings.monetEnabled,
            themeKeyColor = settings.themeKeyColor,
            themePaletteStyle = settings.themePaletteStyle,
            themeColorSpec = settings.themeColorSpec,
            useSatelliteMap = settings.useSatelliteMap,
            wifiBlockMode = settings.wifiBlockMode,
            hideInRecents = settings.hideInRecents,
            notificationStyle = settings.notificationStyle,
            // 首次启动（或升级到本版本后第一次启动）主动弹一次引导，完成即落盘（issue #30）。
            showOobe = !settings.oobeCompleted,
        ),
    )
    val uiState = _uiState.asStateFlow()

    private val activityPermissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val activityPermissionRequest = activityPermissionRequests.asSharedFlow()

    /** 配置落盘/推送的节流（滑条每帧回调，不能每帧落盘 + 起前台服务）。 */
    private val mainHandler = Handler(Looper.getMainLooper())
    private val configPersistThrottle = ConfigPersistThrottle<SimulationConfig>(
        intervalMs = CONFIG_PERSIST_INTERVAL_MS,
        now = { SystemClock.elapsedRealtime() },
        postDelayed = { task, delay -> mainHandler.postDelayed(task, delay) },
        removeCallbacks = { task -> mainHandler.removeCallbacks(task) },
        persist = { cfg -> persistAndPushConfig(cfg) },
    )

    /**
     * 路线库落盘用的单线程执行器。
     *
     * 单线程保证「后改的库不会被先发起的写盘任务覆盖」，daemon 保证进程退出不阻塞。
     */
    private val persistExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "ghostrun-library-persist").apply { isDaemon = true }
    }

    /**
     * 本次尚未落盘的改动涉及哪些路线（id）。
     *
     * 落盘是异步的：快照在锁外捕获，写入时磁盘可能已被同步改过。这时只能把「用户真改过的」
     * 路线写回磁盘，否则会把快照里没动过的路线旧版本覆盖掉同步刚拉入的新版本。
     * 由主线程标记、执行器线程消费，用并发集合保证两边都安全。
     *
     * 必须声明在 `init` 之前：`init` 里的旧数据迁移会调用 [saveLibraryState]。
     */
    private val dirtyTrackIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** 本次尚未落盘、已删除的路线 id；合并时必须一并删掉，避免被同步拉入的旧副本复活。 */
    private val deletedTrackIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * 当前内存路线库对应的加载世代：加载/重载时记录，保存快照必须用它而不是
     * 保存动作发生时的 current()。否则同步已写盘、界面还没刷新时捕获到的
     * 恰好是新世代，协调器会判成 WRITE_SNAPSHOT，把刚拉入的新路线整库覆盖掉。
     */
    @Volatile
    private var librarySnapshotGeneration: LibraryWriteCoordinator.Generations =
        LibraryWriteCoordinator.current()

    /** 拖拽排序后尚未落盘的完整 id 顺序；null = 本次快照没有改过顺序。 */
    @Volatile
    private var pendingTrackOrder: List<String>? = null

    /** Service 的进度落在同一份 SharedPreferences 里，冷启动时先读它补齐状态。 */
    private val progressPrefs: android.content.SharedPreferences by lazy {
        application.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Service 状态广播接收器。
     *
     * Service 目前只在启动/停止/完成时发一次广播，不是每帧都发
     * （每帧发广播会把主线程打满）。实时里程/步数走 `MockLocationService.progress`。
     */
    private val serviceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != MainActivity.ACTION_SIM_STATE) return
            _uiState.update {
                it.copy(
                    running = intent.getBooleanExtra(MainActivity.EXTRA_RUNNING, false),
                    paused = intent.getBooleanExtra(MainActivity.EXTRA_PAUSED, false),
                    distanceMeters = intent.getDoubleExtra(MainActivity.EXTRA_DISTANCE, 0.0),
                    stepCount = intent.getLongExtra(MainActivity.EXTRA_STEPS, 0L),
                    cadenceSpm = intent.getDoubleExtra(MainActivity.EXTRA_CADENCE, 0.0),
                    loopIndex = intent.getIntExtra(MainActivity.EXTRA_LOOP_INDEX, 0),
                    heartRateBpm = intent.getIntExtra(MainActivity.EXTRA_HEART_RATE, 0),
                )
            }
        }
    }

    init {
        loadTrackLibrary()
        syncProgressFromPrefs()
        refreshPermissions()

        val app = getApplication<Application>()
        // #161：旧版全局单点环境快照已废弃，启动时清掉遗留文件（含真实 BSSID / 基站标识）。
        runCatching { EnvSnapshotStore.deleteLegacySnapshot(app) }

        // 进度只有一条通道：Service 每次 tick / 状态变化推一个 SimProgress 快照。
        viewModelScope.launch {
            MockLocationService.progress.collect { progress ->
                _uiState.update {
                    it.copy(
                        running = progress.running,
                        paused = progress.paused,
                        distanceMeters = progress.distanceMeters,
                        stepCount = progress.stepCount,
                        cadenceSpm = progress.cadenceSpm,
                        loopIndex = progress.loopIndex,
                        heartRateBpm = progress.heartRateBpm,
                    )
                }
            }
        }
        viewModelScope.launch {
            MockLocationService.currentLocation.collect { point ->
                _uiState.update { it.copy(simPoint = point) }
            }
        }
        viewModelScope.launch {
            MockLocationService.speedHistory.collect { history ->
                _uiState.update { it.copy(speedHistory = history) }
            }
        }
        viewModelScope.launch {
            RouteRecordingService.state.collect { state ->
                _uiState.update { it.copy(recordingState = state) }
            }
        }
        viewModelScope.launch {
            RouteRecordingService.gpsProviderEnabled.collect { enabled ->
                _uiState.update { it.copy(gpsProviderEnabled = enabled) }
            }
        }

        ContextCompat.registerReceiver(
            app,
            serviceReceiver,
            IntentFilter(MainActivity.ACTION_SIM_STATE),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        startSyncCommandListener()
    }

    /**
     * 电脑主动同步：手机在前台时挂一条长轮询，电脑点「推送到手机 / 从手机拉取」后
     * 手机取到命令、跑同一套 [TrackSyncEngine]，再把结果回报给电脑。
     *
     * 只在 App 前台跑（[MainActivity.onResume] 启动、[MainActivity.onStop] 停），
     * 不做常驻后台服务：局域网同步是「人坐在电脑前」的场景，没必要为它常驻通知。
     */
    fun startSyncCommandListener() {
        // 切后台会取消监听，刷新也可能被跳过；回到前台先核对磁盘世代，
        // 内存快照落后就重新加载（P1-08）。
        if (librarySnapshotGeneration != LibraryWriteCoordinator.current()) reloadFromPreferences()
        if (syncCommandJob?.isActive == true) return
        syncCommandJob = viewModelScope.launch {
            val app = getApplication<Application>()
            while (isActive) {
                if (!syncStore.isPaired || LocalNetworkPermission.required(app)) {
                    delay(5_000)
                    continue
                }
                val command = withContext(Dispatchers.IO) {
                    // 用可取消版：切后台取消协程时能真正掐断那条最长 33 秒的阻塞 socket。
                    SyncClient.nextCommandCancellable(syncStore.host, syncStore.port, syncStore.token)
                }
                when (command) {
                    is SyncResult.Err -> delay(5_000)
                    is SyncResult.Ok -> {
                        val cmd = command.value ?: continue
                        val outcome = withContext(Dispatchers.IO) {
                            TrackSyncEngine(settings, syncStore).run(cmd.mode)
                        }
                        // 先刷新界面路线库，再回报结果：回报是网络请求，可能被切后台
                        // 取消，不能把刷新放在它后面（P1-08）。
                        if (outcome.pulled > 0 || outcome.pushed > 0) reloadFromPreferences()
                        withContext(Dispatchers.IO) {
                            SyncClient.reportCommand(
                                host = syncStore.host,
                                port = syncStore.port,
                                token = syncStore.token,
                                id = cmd.id,
                                mode = cmd.mode,
                                outcome = outcome,
                            )
                        }
                        // 401 说明配对已失效；慢一点重试，让设置页的提示先被看到
                        if (outcome.failures.any { it.contains("配对已失效") }) delay(30_000)
                    }
                }
            }
        }
    }

    fun stopSyncCommandListener() {
        syncCommandJob?.cancel()
        syncCommandJob = null
    }

    override fun onCleared() {
        stopSyncCommandListener()
        configPersistThrottle.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { getApplication<Application>().unregisterReceiver(serviceReceiver) }
        super.onCleared()
    }

    // ---------- 权限 ----------

    /**
     * 处理冷启动 / onNewIntent 收到的入口意图。
     *
     * 目前只有「点实况通知回到模拟页」：通知本身只带 extra，真正的页面切换
     * 交给主壳消费 [MainUiState.openSimulateTick]，ViewModel 不碰 UI 导航。
     */
    fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(MainActivity.EXTRA_OPEN_SIMULATE, false)) {
            // 同一个 Intent 会被 Activity 复用，消费后清掉，旋转重建不重复触发。
            intent.removeExtra(MainActivity.EXTRA_OPEN_SIMULATE)
            // OOBE 还没完成时通知不能把人从引导里拽去模拟页；先吞掉这次事件。
            // 否则 openSimulateTick 会一直挂在 uiState 里，等 OOBE 一结束、
            // 主壳第一次组合时立刻消费，表现为「点开始使用后莫名跳路线模拟」。
            if (_uiState.value.showOobe) return
            // 通知可能在服务刚起、进度还没同步时点进来：先补一次，主壳才能判断有无路线。
            syncProgressFromPrefs()
            _uiState.update { it.copy(openSimulateTick = it.openSimulateTick + 1) }
        }
    }

    /** Activity 回到前台时调用：系统设置里改了权限，界面要跟上。 */
    fun refreshPermissions() {
        val context = getApplication<Application>()
        // 只有定位是「必需权限」：通知、身体活动都可以拒绝，拒绝后各自功能降级，
        // 不能因此把整体权限判成未授予（route 录制页的可用性只取决于定位）。
        val granted = ESSENTIAL_PERMISSIONS.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        _uiState.update { it.copy(permissionGranted = granted) }
        // MockLocationPermission.isGranted 要读 Settings 里是否选了本应用，
        // 属于跨进程 Binder 调用，挪到 IO 线程，别卡主线程。
        viewModelScope.launch {
            val mockOk = withContext(Dispatchers.IO) { MockLocationPermission.isGranted(context) }
            _uiState.update { it.copy(mockPermission = mockOk) }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(permissionGranted = granted) }
        refreshPermissions()
    }

    fun onActivityRecognitionResult(granted: Boolean) {
        if (granted && _uiState.value.config.pacingMode == PacingMode.LINKED) {
            startSimulation()
        }
    }

    // ---------- 路线库 ----------

    /** 标记一条路线被用户改动（新建也算），供合并落盘时判定。 */
    private fun markTrackDirty(id: String) {
        deletedTrackIds.remove(id)
        dirtyTrackIds.add(id)
    }

    /**
     * 把当前路线库整体落盘：tracks_json + active_track_id（同时刷新 track_json 兼容）。
     *
     * 编码整份路线库是 O(全库点数)：加点/删点每次都要重编一遍，大库时在主线程上
     * 会卡界面甚至 ANR。内存态立即更新，落盘丢给单线程执行器（保序，避免后发的
     * 任务先完成、把旧快照写到 prefs 里）。
     */
    private fun saveLibraryState() {
        val state = _uiState.value
        val lib = TrackLibrary(state.tracks, state.activeTrackId).normalized()
        _uiState.update { it.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId) }
        // 捕获世代 + 本次改过的路线：快照是在锁外构造的，期间同步/恢复可能已经改写磁盘库。
        val captured = librarySnapshotGeneration
        val changed = dirtyTrackIds.toSet()
        val deleted = deletedTrackIds.toSet()
        val order = pendingTrackOrder
        persistExecutor.execute {
            // 必须拿同步用的同一把锁：否则「同步读库 → 用户改路线 → 同步写回旧快照」
            // 会静默丢掉用户刚做的编辑（两条链路各自持锁等于没锁）。
            synchronized(com.ghostrun.app.data.SYNC_LOCK) {
                when (LibraryWriteCoordinator.decide(captured, LibraryWriteCoordinator.current())) {
                    LibraryWriteCoordinator.Decision.DROP -> {
                        // 期间发生备份恢复/清除数据：这份旧快照会覆盖整库替换结果，直接丢弃。
                    }
                    LibraryWriteCoordinator.Decision.MERGE_INTO_DISK -> {
                        // 期间同步拉入了新路线：以磁盘当前库为底，只覆盖用户改过的路线，
                        // 既保住新路线，也不丢用户刚才的编辑。
                        val disk = runCatching {
                            TrackJsonCodec.decodeLibrary(settings.tracksJson.orEmpty())
                        }.getOrElse { TrackLibrary() }.normalized()
                        writeLibraryLocked(
                            LibraryWriteCoordinator.merge(
                                disk, lib, changed, deleted, preferredOrder = order.orEmpty(),
                            ),
                        )
                    }
                    LibraryWriteCoordinator.Decision.WRITE_SNAPSHOT -> {
                        writeLibraryLocked(lib)
                    }
                }
                // 本次快照已落盘（或被丢弃）：清掉对应标记；期间新产生的改动不在 captured 里，保留。
                dirtyTrackIds.removeAll(changed)
                deletedTrackIds.removeAll(deleted)
                if (order != null && pendingTrackOrder == order) pendingTrackOrder = null
            }
        }
    }

    /** 把一份路线库写盘；调用方须持有 SYNC_LOCK。含旧字段兼容处理。 */
    private fun writeLibraryLocked(lib: TrackLibrary) {
        val normalized = lib.normalized()
        settings.tracksJson = TrackJsonCodec.encodeLibrary(normalized)
        settings.activeTrackId = normalized.activeTrackId
        // 归一化后的库可能是空的（用户删掉最后一条）。这里必须同时清掉兼容字段，
        // 否则下次启动会走「空库 → 回退 track_json」的迁移分支，把已删路线复活。
        val active = normalized.activeTrack
        settings.trackJson = active?.let { TrackJsonCodec.encode(it) }
    }

    /** 首次启动加载路线库；旧版单条 track_json 自动迁移。 */
    private fun loadTrackLibrary() {
        librarySnapshotGeneration = LibraryWriteCoordinator.current()
        val libJson = settings.tracksJson
        var lib: TrackLibrary? = null
        if (!libJson.isNullOrBlank()) {
            lib = runCatching { TrackJsonCodec.decodeLibrary(libJson) }.getOrNull()
        }
        // 只在「没有 tracks_json」或「解析失败」时迁移旧单条格式；
        // 解析成功但库为空是合法的「用户删光了」，不能拿旧 track_json 顶回来。
        if (libJson.isNullOrBlank() || lib == null) {
            val single = settings.trackJson
            if (!single.isNullOrBlank()) {
                val legacy = runCatching { TrackJsonCodec.decode(single) }.getOrNull()
                if (legacy != null && (legacy.isUsable() || legacy.points.isNotEmpty())) {
                    lib = TrackLibrary(listOf(legacy), legacy.id)
                }
            }
        }
        if (lib != null && lib.tracks.isNotEmpty()) {
            _uiState.update { it.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId) }
            // 旧数据首次迁移：原本没有 tracks_json 则补写落盘
            if (libJson.isNullOrBlank()) saveLibraryState()
        }
    }

    /**
     * 备份恢复 / 重置设置 / 清除全部本地数据之后，重新从 SharedPreferences 读取全部状态。
     *
     * 与 [loadTrackLibrary] 的「增量补齐」不同：这里路线库是**整体替换**，
     * 允许恢复成空库（否则清除本地数据后旧路线还挂在 UI 上）。唯一例外是编辑会话：
     * 本会话改过、尚未保存的路线会盖回去，避免同步刷新把草稿冲掉。
     * 运行态（running / paused / 实时进度）不在这里重置：它属于 Service，
     * 由 Service 自己的进度通道回写，避免 UI 和服务状态短暂打架。
     */
    override fun reloadFromPreferences() {
        val s = settings
        _uiState.update {
            it.copy(
                config = s.toSimulationConfig(),
                heartRateStrategy = s.heartRateStrategy,
                lastEnabledMaxSpeedMps = s.lastEnabledMaxSpeedMps,
                themeMode = s.themeMode,
                uiTheme = s.uiTheme,
                uiScale = s.uiScale,
                fontScale = s.fontScale,
                monetEnabled = s.monetEnabled,
                themeKeyColor = s.themeKeyColor,
                themePaletteStyle = s.themePaletteStyle,
                themeColorSpec = s.themeColorSpec,
                useSatelliteMap = s.useSatelliteMap,
                wifiBlockMode = s.wifiBlockMode,
                hideInRecents = s.hideInRecents,
                notificationStyle = s.notificationStyle,
            )
        }
        val (lib, snapshotGeneration) = synchronized(com.ghostrun.app.data.SYNC_LOCK) {
            val loaded = runCatching {
                TrackJsonCodec.decodeLibrary(s.tracksJson.orEmpty())
            }.getOrElse { TrackLibrary() }.normalized()
            loaded to LibraryWriteCoordinator.current()
        }
        // 编辑会话期间发生同步刷新：把本会话改过（含新建）的路线盖回去，
        // 否则 reload 会整体替换路线库，正在编辑但尚未保存的草稿直接消失。
        val editing = routeEditSnapshot != null
        val editingIds = if (editing) routeEditDirtyIds.toSet() else emptySet()
        _uiState.update { current ->
            if (!editing) {
                current.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId)
            } else {
                var merged = lib
                for (id in editingIds) {
                    current.tracks.firstOrNull { it.id == id }?.let { merged = merged.replace(it) }
                }
                // 会话里刚删掉的路线不能因为这次刷新又冒出来（磁盘上可能还没删）。
                for (id in routeEditDeletedIds.keys) merged = merged.remove(id)
                // 编辑会话从进入页面起绑定目标 id：即使还没动过路线（editingIds 为空），
                // reload 也不能把 active 换成同步刚拉入的路线 B（P1-10）。
                val active = routeEditTargetId
                    ?.takeIf { id -> merged.tracks.any { it.id == id } }
                    ?: current.activeTrackId
                    ?.takeIf { id -> merged.tracks.any { it.id == id } }
                    ?: merged.activeTrackId
                current.copy(tracks = merged.tracks, activeTrackId = active)
            }
        }
        librarySnapshotGeneration = snapshotGeneration
    }

    /** 对当前选中路线做变换并落盘；无选中则不操作。 */
    private fun updateActiveTrack(transform: (Track) -> Track) {
        val state = _uiState.value
        val id = (if (routeEditSnapshot != null) routeEditTargetId else state.activeTrackId) ?: return
        if (state.tracks.none { it.id == id }) return
        _uiState.update { current ->
            current.copy(tracks = current.tracks.map { if (it.id == id) transform(it) else it })
        }
        markTrackDirty(id)
        if (routeEditSnapshot != null) routeEditDirtyIds.add(id)
        commitOrDeferLibrary()
    }

    // ---------- 路线编辑会话 ----------

    /** 进入编辑页时的路线库快照；null = 当前不在编辑会话里。 */
    private var routeEditSnapshot: List<Track>? = null
    private var routeEditSnapshotActiveId: String? = null
    private var routeEditTargetId: String? = null
    private var routeEditDirty = false

    /** 本次编辑会话真正动过的路线 id：取消时只回滚这些，不再整库回退。 */
    private val routeEditDirtyIds = mutableSetOf<String>()

    /** 本次编辑会话里删掉的路线 id → 在进入编辑页快照中的下标（取消时按原位置恢复）。 */
    private val routeEditDeletedIds = mutableMapOf<String, Int>()

    override fun beginRouteEdit() {
        val state = _uiState.value
        routeEditSnapshot = state.tracks
        routeEditSnapshotActiveId = state.activeTrackId
        routeEditTargetId = state.activeTrackId
        routeEditDirty = false
        routeEditDirtyIds.clear()
        routeEditDeletedIds.clear()
    }

    override fun endRouteEdit(commit: Boolean) {
        val dirty = routeEditDirty
        val editedIds = routeEditDirtyIds.toSet()
        val deletedInSession = routeEditDeletedIds.keys.toSet()
        routeEditSnapshot = null
        routeEditSnapshotActiveId = null
        routeEditTargetId = null
        routeEditDirty = false
        routeEditDirtyIds.clear()
        routeEditDeletedIds.clear()
        if (!commit) {
            // 取消 = 丢弃未提交草稿，不是把进入编辑页时的旧快照写回磁盘。
            // 编辑期间同步可能已把同一路线更新为新的已提交版本 A3；写回 A1 会覆盖它。
            // 只清本会话留下的脏标记，再重新读取磁盘上的当前已提交版本（P1-09）。
            for (id in editedIds + deletedInSession) {
                dirtyTrackIds.remove(id)
                deletedTrackIds.remove(id)
            }
            reloadFromPreferences()
            return
        }
        if (dirty) saveLibraryState()
    }

    /**
     * 编辑会话内只标脏、不写盘；会话外保持原来的「每次改动即落盘」。
     *
     * 走这条通道的都是编辑页自己的动作（加点、处理、贴路、载入示例、清空），
     * 用户没点「保存」之前不应该产生任何持久化副作用。
     */
    private fun commitOrDeferLibrary() {
        if (routeEditSnapshot != null) {
            routeEditDirty = true
        } else {
            saveLibraryState()
        }
    }

    override fun onCreateTrack() {
        val state = _uiState.value
        val track = Track(
            id = Track.defaultId(),
            name = "新路线",
            points = emptyList(),
            loop = false,
            createdAt = System.currentTimeMillis(),
        )
        val lib = TrackLibrary(state.tracks, state.activeTrackId).add(track, select = true).normalized()
        _uiState.update { it.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId) }
        markTrackDirty(track.id)
        if (routeEditSnapshot != null) routeEditDirtyIds.add(track.id)
        commitOrDeferLibrary()
    }

    override fun onSelectTrack(id: String) {
        if (_uiState.value.tracks.none { it.id == id }) return
        _uiState.update { it.copy(activeTrackId = id) }
        saveLibraryState()
    }

    override fun onRenameTrack(id: String, name: String) {
        _uiState.update { state ->
            state.copy(tracks = TrackLibrary(state.tracks, state.activeTrackId).rename(id, name).tracks)
        }
        markTrackDirty(id)
        if (routeEditSnapshot != null) {
            routeEditDirtyIds.add(id)
            routeEditDirty = true
        } else {
            saveLibraryState()
        }
    }

    override fun onDeleteTrack(id: String) {
        val state = _uiState.value
        // 记进入编辑页时的位置（快照下标）而不是当前下标：取消时要按原来的顺序插回去。
        val snapshotIndex = routeEditSnapshot?.indexOfFirst { it.id == id } ?: -1
        val lib = TrackLibrary(state.tracks, state.activeTrackId).remove(id)
        _uiState.update { it.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId) }
        // 删除要在合并落盘时保留：否则同步窗口内刚拉入的旧副本会把它「复活」。
        dirtyTrackIds.remove(id)
        deletedTrackIds.add(id)
        if (routeEditSnapshot != null) {
            // 编辑会话内删除同样只改内存：点「保存」才落盘，「取消」要能把它放回来。
            if (snapshotIndex >= 0) routeEditDeletedIds[id] = snapshotIndex
            routeEditDirty = true
            return
        }
        saveLibraryState()
    }

    /** 长按拖拽排序：只改顺序，选中项跟着 id 走，不改当前路线。 */
    override fun onMoveTrack(fromIndex: Int, toIndex: Int) {
        val state = _uiState.value
        val lib = TrackLibrary(state.tracks, state.activeTrackId).move(fromIndex, toIndex)
        if (lib.tracks == state.tracks) return
        _uiState.update { it.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId) }
        pendingTrackOrder = lib.tracks.map { it.id }
        saveLibraryState()
    }

    /**
     * 加一个点。
     *
     * 坐标来自画布的反投影，已经是 WGS-84，直接塞进 TrackPoint，不要再转一次。
     */
    override fun onTrackPointAdd(point: GeoPoint) {
        updateActiveTrack {
            it.copy(points = it.points + TrackPoint(point.lat, point.lng, point.alt))
        }
    }

    override fun onTrackClear() {
        updateActiveTrack { it.copy(points = emptyList(), loop = false) }
    }

    override fun onTrackToggleLoop(loop: Boolean) {
        updateActiveTrack { it.copy(loop = loop) }
    }

    override fun onTrackPointDelete(index: Int) {
        updateActiveTrack { track ->
            if (index !in track.points.indices) track
            else track.copy(points = track.points.filterIndexed { i, _ -> i != index })
        }
    }

    override fun onTrackReplace(track: Track) {
        // 撤销与「载入示例/生成跑道」共用这条通道：后两者会改 name，
        // 撤销时若只还原点集和闭环，名称会停在上一次载入的示例名上。
        updateActiveTrack {
            it.copy(points = track.points, loop = track.loop, name = track.name)
        }
    }

    override fun onTrackReplaceIfUnchanged(expected: Track, replacement: Track): Boolean {
        val state = _uiState.value
        val targetId = if (routeEditSnapshot != null) routeEditTargetId else state.activeTrackId
        val current = state.tracks.firstOrNull { it.id == targetId }
        if (current == null || current != expected || replacement.id != expected.id) return false
        _uiState.update { currentState ->
            currentState.copy(
                tracks = currentState.tracks.map {
                    if (it.id == expected.id) it.copy(points = replacement.points, loop = replacement.loop)
                    else it
                },
            )
        }
        markTrackDirty(expected.id)
        if (routeEditSnapshot != null) routeEditDirtyIds.add(expected.id)
        commitOrDeferLibrary()
        return true
    }

    override fun onTrackLoadSample(center: GeoPoint, laps: Int) {
        // 示例路线：标准 400m 田径场（单圈）/ 800m（同场地跑两圈）。
        // 几何在 core 的 TrackPresets 里，生成结果仍是普通 Track，走既有闭环真源，
        // 坐标一律 WGS-84（AGENTS.md §3.1 / §3.4）。
        val sample = if (laps > 1) {
            TrackPresets.standardTrack800m(center)
        } else {
            TrackPresets.standardTrack(center)
        }
        updateActiveTrack { it.copy(points = sample.points, loop = sample.loop, name = sample.name) }
    }

    override fun onSaveRecordedTrack(recorded: Track) {
        // 实际入库前再验一次：过期的保存弹窗可能只带来空轨迹。
        if (!recorded.isUsable()) return
        // 追加到路线库并选中，不再覆盖旧路线
        val state = _uiState.value
        val lib = TrackLibrary(state.tracks, state.activeTrackId).add(recorded, select = true).normalized()
        _uiState.update { it.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId) }
        markTrackDirty(recorded.id)
        saveLibraryState()
        discardRouteRecording()
    }

    /**
     * 导入 GPX / TCX（issue #72）：解析由 `core.io.TrackImport` 完成，这里只负责入库。
     *
     * 与录制结果一样追加为新路线并选中，不覆盖当前路线；文件名 / 文档名已在解析层
     * 作为路线名，带 profile 的导入也由这一层原样落盘（`TrackJsonCodec` 已支持 profile）。
     */
    override fun onImportTrack(track: Track) {
        val state = _uiState.value
        val lib = TrackLibrary(state.tracks, state.activeTrackId).add(track, select = true).normalized()
        _uiState.update { it.copy(tracks = lib.tracks, activeTrackId = lib.activeTrackId) }
        markTrackDirty(track.id)
        saveLibraryState()
    }

    // ---------- 模拟启停 ----------

    /** 冷启动/回前台时从 SharedPreferences 同步后台服务最新进度。 */
    fun syncProgressFromPrefs() {
        val state = _uiState.value
        val running = progressPrefs.getBoolean(SettingsStore.KEY_RUNNING, state.running)
        _uiState.update {
            it.copy(
                running = running,
                paused = !running && progressPrefs.getBoolean(SettingsStore.KEY_PAUSED, state.paused),
                distanceMeters = progressPrefs.getFloat(SettingsStore.KEY_DISTANCE, 0f).toDouble(),
                stepCount = progressPrefs.getLong(SettingsStore.KEY_STEPS, 0L),
                cadenceSpm = progressPrefs.getFloat(SettingsStore.KEY_LIVE_CADENCE, 0f).toDouble(),
                heartRateBpm = if (running) {
                    progressPrefs.getInt(SettingsStore.KEY_HEART_RATE, 0)
                } else {
                    0
                },
            )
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
        putExtra(MockLocationService.EXTRA_SPEED_PROFILE_ENABLED, cfg.speedProfileEnabled)
        putExtra(MockLocationService.EXTRA_SPEED_PROFILE_COMPENSATE, cfg.speedProfileCompensate)
        putExtra(MockLocationService.EXTRA_WIFI_BLOCK_MODE, _uiState.value.wifiBlockMode.name)
    }

    /**
     * 启动模拟。
     *
     * 两道闸门（HANDOFF round3 第 2.1 节）：
     *  1. track.isUsable() 为 false 直接 return，绝不把空路线交给 Service；
     *  2. 模拟位置权限没给也 return，Service 侧 register() 会失败，白启动一次。
     */
    override fun onStart() {
        startSimulation()
    }

    private fun startSimulation() {
        val context = getApplication<Application>()
        val state = _uiState.value
        val track = state.activeTrack
        if (!track.isUsable()) return
        if (!MockLocationPermission.isGranted(context)) return
        flushPendingConfig()
        if (state.config.pacingMode == PacingMode.LINKED && !hasActivityRecognition()) {
            Toast.makeText(context, "真实跑步联动需要『身体活动』权限，请授权后重试", Toast.LENGTH_LONG).show()
            activityPermissionRequests.tryEmit(Unit)
            return
        }
        if (RouteRecordingService.isServiceActive.value) {
            // 必须等录制真正退出再起模拟：两个服务共用同一套 TestProvider，
            // 谁后注册谁失败并 stopSelf()，而 UI 会先显示「运行中」。
            // 以前的写法在等待协程之外继续 startForegroundService，等于没等。
            viewModelScope.launch {
                discardRouteRecording()
                if (!awaitRecordingStopped()) {
                    Toast.makeText(context, "录制服务仍在退出，请稍后重试", Toast.LENGTH_LONG).show()
                    return@launch
                }
                startMockLocationService()
            }
            return
        }
        startMockLocationService()
    }

    /** 真正下发 ACTION_START；等待切换时也回到这里，配置与路线取最新状态。 */
    private fun startMockLocationService() {
        val context = getApplication<Application>()
        val state = _uiState.value
        val track = state.activeTrack
        if (!track.isUsable()) return
        if (!MockLocationPermission.isGranted(context)) return
        val intent = Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_START
            putExtra(MockLocationService.EXTRA_TRACK_JSON, TrackJsonCodec.encode(track))
            putSimulationConfigExtras(state.config)
        }
        context.startForegroundService(intent)
        _uiState.update { it.copy(running = true, paused = false) }
    }

    override fun onPause() {
        val state = _uiState.value
        if (!state.running) return
        val context = getApplication<Application>()
        context.startService(Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_PAUSE
        })
        _uiState.update { it.copy(running = false, paused = true) }
    }

    override fun onResume() {
        val state = _uiState.value
        if (state.running || !state.paused) return
        val context = getApplication<Application>()
        context.startForegroundService(Intent(context, MockLocationService::class.java).apply {
            action = MockLocationService.ACTION_RESUME
        })
        _uiState.update { it.copy(running = true, paused = false) }
    }

    override fun onStop() {
        val context = getApplication<Application>()
        val state = _uiState.value
        // 服务没在跑就别发 ACTION_STOP：startService 会把已经销毁的服务重新拉起来，
        // onCreate 又会注册 provider 并弹一条 Toast，与「已停止」的界面状态矛盾。
        if (state.running || state.paused ||
            com.ghostrun.app.location.LocationLeakGuard.isMockServiceRunning(context)
        ) {
            context.startService(Intent(context, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_STOP
            })
        }
        _uiState.update {
            it.copy(
                running = false,
                paused = false,
                distanceMeters = 0.0,
                stepCount = 0L,
                cadenceSpm = 0.0,
                loopIndex = 0,
                heartRateBpm = 0,
            )
        }
    }

    // ---------- 模拟 ↔ 录制互斥切换 ----------

    /**
     * 等录制服务真正退出（最多 [timeoutMs]）。
     *
     * `ACTION_STOP` 是异步的：立刻起 MockLocationService 时 `isServiceActive` 可能
     * 还是 true，新服务会直接拒绝启动并 `stopSelf()`，UI 却已经显示「运行中」。
     */
    private suspend fun awaitRecordingStopped(timeoutMs: Long = 1_000L): Boolean {
        if (!RouteRecordingService.isServiceActive.value) return true
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            RouteRecordingService.isServiceActive.first { active: Boolean -> !active }
        } != null
    }

    /** 等模拟服务真正停止（最多 [timeoutMs]），理由同 [awaitRecordingStopped]。 */
    private suspend fun awaitSimulationStopped(timeoutMs: Long = 1_000L): Boolean {
        val p = MockLocationService.progress.value
        if (!p.running && !p.paused) return true
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            MockLocationService.progress.first { p: com.ghostrun.app.service.SimProgress ->
                !p.running && !p.paused
            }
        } != null
    }

    // ---------- 路径录制 ----------

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasActivityRecognition(): Boolean =
        ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.ACTIVITY_RECOGNITION,
        ) == PackageManager.PERMISSION_GRANTED

    override fun onPrepareRecording() {
        startRecordingService(RouteRecordingService.ACTION_PREPARE)
    }

    override fun onStartRecording() {
        startRecordingService(RouteRecordingService.ACTION_START)
    }

    override fun onPauseRecording() {
        val context = getApplication<Application>()
        context.startService(Intent(context, RouteRecordingService::class.java).apply {
            action = RouteRecordingService.ACTION_PAUSE
        })
    }

    override fun onResumeRecording() {
        startRecordingService(RouteRecordingService.ACTION_RESUME)
    }

    /**
     * 起录制服务；模拟还活着时先停、等它真正退出再下发。
     *
     * 以前「等停止」的协程与 startForegroundService 并行执行：模拟的 TestProvider
     * 尚未注销时录制就会注册，可能被拒而界面已显示录制中。
     */
    private fun startRecordingService(serviceAction: String) {
        if (!hasLocationPermission()) return
        val context = getApplication<Application>()
        if (_uiState.value.running || _uiState.value.paused) {
            viewModelScope.launch {
                onStop()
                if (!awaitSimulationStopped()) {
                    Toast.makeText(context, "模拟服务仍在退出，请稍后重试", Toast.LENGTH_LONG).show()
                    return@launch
                }
                context.startForegroundService(Intent(context, RouteRecordingService::class.java).apply {
                    action = serviceAction
                })
            }
            return
        }
        context.startForegroundService(Intent(context, RouteRecordingService::class.java).apply {
            action = serviceAction
        })
    }

    override fun onResetRecording() {
        val context = getApplication<Application>()
        context.startService(Intent(context, RouteRecordingService::class.java).apply {
            action = RouteRecordingService.ACTION_RESET
        })
    }

    override fun onStopRecording() {
        discardRouteRecording()
    }

    /** 明确丢弃：退出录制页 / 放弃草稿时用，会清空录制器。 */
    private fun discardRouteRecording() {
        if (RouteRecordingService.isServiceActive.value ||
            RouteRecordingService.state.value.phase == RecordingPhase.STOPPED
        ) {
            val context = getApplication<Application>()
            context.startService(Intent(context, RouteRecordingService::class.java).apply {
                action = RouteRecordingService.ACTION_DISCARD
            })
        }
    }

    // ---------- 设置 ----------

    /**
     * 设置页改动 → 写 SharedPreferences + 更新内存里的 config。
     *
     * Service 下次 ACTION_START 会从同一份 key 读，所以这里必须落盘，不能只改内存。
     */
    override fun onConfigChange(config: SimulationConfig) {
        // 内存态立刻更新（UI 跟手），落盘与推给 Service 做节流 + 尾部补发。
        _uiState.update { it.copy(config = config) }
        configPersistThrottle.onValueChanged(config)
    }

    private fun persistAndPushConfig(cfg: SimulationConfig) {
        settings.writeSimulationConfig(cfg)
        _uiState.update { it.copy(lastEnabledMaxSpeedMps = settings.lastEnabledMaxSpeedMps) }
        val state = _uiState.value
        if (state.running || state.paused) {
            val context = getApplication<Application>()
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_UPDATE_CONFIG
                putSimulationConfigExtras(cfg)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    /** 把还挂在节流队列里的最后一次配置立刻落盘/推送，避免丢最终值。 */
    fun flushPendingConfig() {
        configPersistThrottle.flush()
    }

    /** 设置页改 WiFi 反检测策略：落盘 + 推给运行中的 Service。 */
    override fun onWifiBlockModeChange(mode: WifiBlockMode) {
        _uiState.update { it.copy(wifiBlockMode = mode) }
        settings.wifiBlockMode = mode
        val state = _uiState.value
        if (state.running || state.paused) {
            val context = getApplication<Application>()
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_UPDATE_CONFIG
                putSimulationConfigExtras(state.config)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    override fun onHeartRateStrategyChange(strategy: HeartRateStrategy) {
        _uiState.update { it.copy(heartRateStrategy = strategy) }
        settings.heartRateStrategy = strategy
        val state = _uiState.value
        if (state.running) {
            val context = getApplication<Application>()
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_UPDATE_CONFIG
                putSimulationConfigExtras(state.config)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    override fun onThemeModeChange(mode: AppThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        settings.themeMode = mode
    }

    override fun onUiThemeChange(theme: AppUiTheme) {
        _uiState.update { it.copy(uiTheme = theme) }
        settings.uiTheme = theme
    }

    override fun onUiScaleChange(scale: Float) {
        val clamped = scale.coerceIn(SettingsStore.MIN_UI_SCALE, SettingsStore.MAX_UI_SCALE)
        _uiState.update { it.copy(uiScale = clamped) }
        settings.uiScale = clamped
    }

    override fun onFontScaleChange(scale: Float) {
        val clamped = scale.coerceIn(SettingsStore.MIN_FONT_SCALE, SettingsStore.MAX_FONT_SCALE)
        _uiState.update { it.copy(fontScale = clamped) }
        settings.fontScale = clamped
    }

    override fun onMonetChange(enabled: Boolean) {
        _uiState.update { it.copy(monetEnabled = enabled) }
        settings.monetEnabled = enabled
    }

    override fun onThemeKeyColorChange(color: Int) {
        _uiState.update { it.copy(themeKeyColor = color) }
        settings.themeKeyColor = color
    }

    override fun onThemePaletteStyleChange(style: String) {
        _uiState.update { it.copy(themePaletteStyle = style) }
        settings.themePaletteStyle = style
    }

    override fun onThemeColorSpecChange(spec: String) {
        _uiState.update { it.copy(themeColorSpec = spec) }
        settings.themeColorSpec = spec
    }

    override fun onUseSatelliteMapChange(enabled: Boolean) {
        _uiState.update { it.copy(useSatelliteMap = enabled) }
        settings.useSatelliteMap = enabled
    }

    override fun onHideInRecentsChange(enabled: Boolean) {
        _uiState.update { it.copy(hideInRecents = enabled) }
        settings.hideInRecents = enabled
    }

    override fun onNotificationStyleChange(style: NotificationStyle) {
        _uiState.update { it.copy(notificationStyle = style) }
        settings.notificationStyle = style
        val state = _uiState.value
        if (state.running || state.paused) {
            // 运行中切换：立刻让 Service 重发通知 / 撤掉另一种卡片，不等下一次 tick。
            val context = getApplication<Application>()
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = MockLocationService.ACTION_UPDATE_CONFIG
                putSimulationConfigExtras(state.config)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    override fun onOpenOobe() {
        // 进 OOBE 前丢掉尚未消费的通知跳转，避免退出引导时补跳。
        _uiState.update { it.copy(showOobe = true, openSimulateTick = 0) }
    }

    override fun onFinishOobe() {
        settings.oobeCompleted = true
        // 兜底：OOBE 期间可能残留过 tick，主壳第一次组合不能拿旧事件导航。
        _uiState.update { it.copy(showOobe = false, openSimulateTick = 0) }
    }

    companion object {
        /** 滑条拖动时配置落盘/推送的最小间隔。 */
        private const val CONFIG_PERSIST_INTERVAL_MS = 200L

        private val ESSENTIAL_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    }
}
