package com.ghostrun.app.log

import android.content.Context
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.core.log.LogSync
import com.ghostrun.core.log.SimLog
import com.ghostrun.core.net.RemoteFile
import com.ghostrun.core.net.WebDavConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「日志与 WebDAV」页的 UI 状态。
 *
 * 三套界面（Miuix / MD3E / COUI）读同一份，行为只在 [LogSyncController] 里有一份。
 */
data class LogSyncUiState(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remotePath: String = WebDavConfig.DEFAULT_REMOTE_PATH,
    val autoUpload: Boolean = false,
    /** 测试连接 / 上传进行中；期间按钮置灰。 */
    val busy: Boolean = false,
    /** 最近一次操作结果；空串表示还没操作过。 */
    val message: String = "",
    val messageIsError: Boolean = false,
    /** 最近一次成功上传的时间戳（0 = 从未）。 */
    val lastSyncAt: Long = 0L,
    val localFiles: Int = 0,
    val localBytes: Long = 0L,
    val remoteFiles: List<RemoteFile> = emptyList(),
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
}

/**
 * 日志归档 + WebDAV 上传的唯一入口。
 *
 * 为什么是单例而不是塞进 [com.ghostrun.app.MainViewModel]：
 * 三套设置页都要用，而设置页的 [com.ghostrun.app.ui.settings.SettingsState] 是从主界面状态派生的；
 * 把一块和模拟/路线完全无关的「日志同步」塞进去会让 MainUiState、三个 MainScreen、
 * MainActivity 的参数列表一起变胖。这里自己持有 StateFlow，界面直接 collect。
 *
 * 所有网络与文件操作都在 IO 协程里跑（core 里的 WebDAV 客户端是阻塞实现）。
 */
object LogSyncController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var store: SettingsStore? = null
    private var logDir: File? = null
    private var archiveDir: File? = null
    private var appContext: Context? = null

    private val _state = MutableStateFlow(LogSyncUiState())
    val state: StateFlow<LogSyncUiState> = _state.asStateFlow()

    /** 在 Application.onCreate 里调用一次。 */
    fun init(context: Context) {
        if (store != null) return
        val app = context.applicationContext
        appContext = app
        val store = SettingsStore(app)
        this.store = store
        val logs = File(app.filesDir, "logs")
        logDir = logs
        archiveDir = File(app.cacheDir, "log-archives")
        SimLog.init(logs)
        _state.value = LogSyncUiState(
            serverUrl = store.webDavUrl,
            username = store.webDavUsername,
            password = store.webDavPassword,
            remotePath = store.webDavRemotePath,
            autoUpload = store.webDavAutoUpload,
            message = store.webDavLastMessage,
            lastSyncAt = store.webDavLastSyncAt,
            localFiles = SimLog.files().size,
            localBytes = SimLog.totalBytes(),
        )
    }

    private fun config(): WebDavConfig {
        val store = store ?: return WebDavConfig()
        return WebDavConfig(
            serverUrl = store.webDavUrl,
            username = store.webDavUsername,
            password = store.webDavPassword,
            remotePath = store.webDavRemotePath,
        )
    }

    private fun sync(): LogSync? {
        val logs = logDir ?: return null
        val archives = archiveDir ?: return null
        val context = appContext ?: return null
        return LogSync(
            config = config(),
            logDir = logs,
            archiveDir = archives,
            extraFiles = { LogcatDump.capture(context, logs) },
            manifest = { manifest(context) },
        )
    }

    private fun manifest(context: Context): Map<String, String> = mapOf(
        "time" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()),
        "package" to context.packageName,
        "sdk" to android.os.Build.VERSION.SDK_INT.toString(),
        "device" to "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
        "abi" to (android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"),
    )

    // ── 配置 ───────────────────────────────────────────────────────────────

    fun setServerUrl(value: String) = updateConfig { it.copy(serverUrl = value.trim()) }

    fun setUsername(value: String) = updateConfig { it.copy(username = value.trim()) }

    fun setPassword(value: String) = updateConfig { it.copy(password = value) }

    fun setRemotePath(value: String) = updateConfig { it.copy(remotePath = value.trim()) }

    fun setAutoUpload(enabled: Boolean) {
        store?.webDavAutoUpload = enabled
        _state.update { it.copy(autoUpload = enabled) }
    }

    private fun updateConfig(transform: (LogSyncUiState) -> LogSyncUiState) {
        val store = store ?: return
        val next = transform(_state.value)
        store.webDavUrl = next.serverUrl
        store.webDavUsername = next.username
        store.webDavPassword = next.password
        store.webDavRemotePath = next.remotePath
        _state.value = next
    }

    // ── 动作 ───────────────────────────────────────────────────────────────

    fun testConnection() {
        val sync = sync() ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = "正在测试连接…", messageIsError = false) }
        scope.launch {
            val result = sync.testConnection()
            val text = when (result) {
                is com.ghostrun.core.net.WebDavResult.Ok -> result.message
                is com.ghostrun.core.net.WebDavResult.Fail -> result.message
            }
            val ok = result is com.ghostrun.core.net.WebDavResult.Ok
            publish(text, isError = !ok)
        }
    }

    fun uploadNow() {
        val sync = sync() ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = "正在归档并上传…", messageIsError = false) }
        scope.launch {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val result = sync.archiveAndUpload(stamp)
            if (result.ok) {
                store?.webDavLastSyncAt = System.currentTimeMillis()
            }
            publish(result.message, isError = !result.ok, lastSyncAt = if (result.ok) System.currentTimeMillis() else _state.value.lastSyncAt)
            if (result.ok) refreshRemoteInternal()
        }
    }

    fun refreshRemote() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        scope.launch { refreshRemoteInternal() }
    }

    private fun refreshRemoteInternal() {
        val sync = sync() ?: return
        val result = sync.listRemote()
        result.fold(
            onSuccess = { files ->
                _state.update { it.copy(busy = false, remoteFiles = files) }
            },
            onFailure = { error ->
                _state.update {
                    it.copy(busy = false, remoteFiles = emptyList(), message = "读取远端列表失败: ${error.message}", messageIsError = true)
                }
            },
        )
    }

    fun clearLocalLogs() {
        SimLog.clear()
        _state.update {
            it.copy(localFiles = 0, localBytes = 0L, message = "本地日志已清空", messageIsError = false)
        }
    }

    /** 模拟结束后调用：开了自动上传就归档上传一次（失败只记日志，不打扰用户）。 */
    fun onSimulationStopped() {
        if (_state.value.autoUpload && _state.value.isConfigured && !_state.value.busy) {
            uploadNow()
        }
    }

    private fun publish(text: String, isError: Boolean, lastSyncAt: Long = _state.value.lastSyncAt) {
        store?.webDavLastMessage = text
        _state.update {
            it.copy(
                busy = false,
                message = text,
                messageIsError = isError,
                lastSyncAt = lastSyncAt,
                localFiles = SimLog.files().size,
                localBytes = SimLog.totalBytes(),
            )
        }
    }
}

/**
 * 归档时顺手抓一份 logcat 快照。
 *
 * Android 4.1 起应用只能读自己的日志，所以这里拿到的是 GhostRun 自己的进程输出
 * （模拟服务、测试 Provider、Xposed 模块在宿主进程里的日志读不到，属预期）。
 */
object LogcatDump {

    private val TAGS = listOf(
        "GhostRun",
        "MockLocation",
        "TestProvider",
        "ghostrun_sim_state",
    )

    /** @return 抓到的快照文件；失败或没内容时返回空列表，绝不抛出。 */
    fun capture(context: Context, outDir: File): List<File> = try {
        val file = File(outDir, "logcat.txt")
        val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "-t", "4000"))
        val lines = process.inputStream.bufferedReader().use { reader ->
            reader.readLines().filter { line -> TAGS.any { tag -> line.contains(tag) } }
        }
        process.destroy()
        if (lines.isEmpty()) {
            emptyList()
        } else {
            file.writeText(lines.joinToString("\n"))
            listOf(file)
        }
    } catch (_: Throwable) {
        emptyList()
    }
}
