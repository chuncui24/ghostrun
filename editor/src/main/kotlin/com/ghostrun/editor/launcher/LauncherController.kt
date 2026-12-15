package com.ghostrun.editor.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ghostrun.core.io.BackupCodec
import com.ghostrun.core.io.GhostRunBackup
import com.ghostrun.editor.backup.EditorBackupStore
import com.ghostrun.editor.server.EditorLogStore
import com.ghostrun.editor.sync.LanAddress
import com.ghostrun.editor.sync.SyncPairing
import com.ghostrun.editor.sync.SyncServer
import com.ghostrun.editor.sync.SyncTrackStore
import org.json.JSONObject
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Window
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

enum class LauncherPhase { Starting, Ready, Failed }

enum class LauncherScreen { Main, Settings, Sync }

/** 设置页「备份与恢复」弹出的模态内容。 */
sealed interface BackupDialog {
    /** 恢复前的预览：用户可以只恢复设置、或只恢复路线库。 */
    data class RestorePreview(
        val backup: GhostRunBackup,
        val fileName: String,
        val restoreSettings: Boolean = true,
        /** 默认不勾：只有完整且非空的路线库才预选，缺失/损坏永远不能勾。 */
        val restoreTracks: Boolean = false,
    ) : BackupDialog

    /** 重置 / 清除的二次确认。 */
    data class Confirm(val kind: BackupConfirmKind) : BackupDialog

    /** 读写失败等提示。 */
    data class Message(val title: String, val text: String) : BackupDialog
}

enum class BackupConfirmKind { ResetSettings, ClearAllData }

/**
 * 启动器的状态与动作。
 *
 * 状态用 Compose 的 `mutableStateOf`，所有写入都切回 EDT（[onEdt]），
 * 因为服务是在后台线程起的。
 */
class LauncherController {

    var phase by mutableStateOf(LauncherPhase.Starting)
        private set
    var webUrl by mutableStateOf("")
        private set
    var apiPort by mutableStateOf(0)
        private set
    var webPort by mutableStateOf(0)
        private set
    var keyConfigured by mutableStateOf(true)
        private set
    var portShifted by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var screen by mutableStateOf(LauncherScreen.Main)
    var showLogs by mutableStateOf(false)

    init {
        // 调试用：-Dghostrun.launcher.screen=settings|logs 可直接进入对应页面（沙箱里点不了按钮）
        when (System.getProperty("ghostrun.launcher.screen")) {
            "settings" -> screen = LauncherScreen.Settings
            "logs" -> showLogs = true
        }
    }

    /** 已生效的设置（端口跟真正 bind 的端口比对，用来提示「重启后生效」）。 */
    var settings by mutableStateOf(LauncherSettingsStore.load())
        private set

    /** 当前界面语言，直接由 [settings] 派生。 */
    private val lang: UiLang get() = UiLang.resolve(settings.language)

    /** 打开 / 复制用的编辑器地址：带上 `lang`，网页端据此选词典。 */
    val editorUrl: String
        get() {
            if (webUrl.isBlank()) return ""
            val sep = if ('?' in webUrl) "&" else "?"
            return webUrl.trimEnd('/') + sep + "lang=" + if (lang == UiLang.En) "en" else "zh"
        }

    /** 首次启动（或用户手动重置引导后）显示五页 OOBE；完成后才起本地服务。 */
    var showOobe by mutableStateOf(!settings.oobeDone)
        private set
    private var appliedPorts by mutableStateOf(0 to 0)

    /** 一次性提示（复制成功 / 打开浏览器失败等），UI 4 秒后自动清掉。 */
    var notice by mutableStateOf<String?>(null)
    var copied by mutableStateOf(false)

    val logs = mutableStateListOf<String>()

    /** 设置页「备份与恢复」的模态内容；null = 不显示。 */
    var backupDialog by mutableStateOf<BackupDialog?>(null)
        private set

    // ---------------- 手机连接（局域网配对，PR-C1） ----------------

    /** 给手机填的地址，例如 `192.168.1.7:8790`；同步服务没起来时为空。 */
    var syncAddress by mutableStateOf("")
        private set

    /** 当前有效的 6 位配对码；配对成功 / 过期 / 离开页面后置空。 */
    var syncPin by mutableStateOf("")
        private set

    /** 起服务失败的原因（端口被占、防火墙拒绝等），null = 正常。 */
    var syncError by mutableStateOf<String?>(null)
        private set

    /** 服务起来了但环境不完整（例如没有局域网地址）时的提示。 */
    var syncWarning by mutableStateOf<String?>(null)
        private set

    var syncStarting by mutableStateOf(false)
        private set

    /** 已配对设备（只展示名字与时间，令牌不出这个类）。 */
    var syncDevices by mutableStateOf<List<SyncPairing.Device>>(emptyList())
        private set

    var syncCopied by mutableStateOf(false)

    /** 电脑发起的同步：等待/结果文案，显示在「手机连接」页。 */
    var syncCommandStatus by mutableStateOf<String?>(null)
        private set

    var syncCommandRunning by mutableStateOf(false)
        private set

    private var syncCommandId: String? = null

    private var syncServer: SyncServer? = null

    /** 配对记录放在用户数据目录，跟着路线库走；卸载不删（和路线同规则）。 */
    private val syncPairing: SyncPairing by lazy {
        SyncPairing(
            File(EditorData.resolve(LauncherBackend.resolveHome(), ::log), "paired-devices.properties"),
        )
    }

    /** 数据目录按启动器同一套规则解析；到真正用到时才解析，避免启动期多一次磁盘探测。 */
    private val backupStore: EditorBackupStore by lazy {
        EditorBackupStore(
            dataDir = EditorData.resolve(LauncherBackend.resolveHome(), ::log),
            appVersion = LAUNCHER_VERSION,
        )
    }

    val portsDirty: Boolean
        get() = appliedPorts.first != 0 && (settings.apiPort != appliedPorts.first || settings.webPort != appliedPorts.second)

    private var services: LauncherServices? = null
    private var started = false
    private val restarting = java.util.concurrent.atomic.AtomicBoolean(false)
    private var onQuit: (() -> Unit)? = null
    private var onShowWindow: (() -> Unit)? = null

    /** 由 UI 注入：退出应用 / 把窗口唤到前台。 */
    fun bind(onQuit: () -> Unit, onShowWindow: () -> Unit) {
        this.onQuit = onQuit
        this.onShowWindow = onShowWindow
    }

    /** 起服务（后台线程）。只起本地服务，不自动打开浏览器。 */
    fun start() {
        if (showOobe) return
        if (started) return
        started = true
        onEdt {
            phase = LauncherPhase.Starting
            errorMessage = null
        }
        thread(isDaemon = true, name = "ghostrun-launcher-start") { startInternal() }
    }

    /**
     * OOBE 完成：把第 4/5 页的表单落盘，标记 oobeDone，收起引导并首次启动服务。
     * 端口若改过，服务直接用新端口 bind，不需要再重启一次。
     */
    fun completeOobe(next: LauncherSettings) {
        val before = settings
        val done = next.copy(oobeDone = true).normalized()
        // 落盘失败也要让用户继续用（下次启动会再弹一次引导），只是要提示
        persistOrRevert(before, done)
        showOobe = false
        syncAutoStart(before)
        start()
    }

    /** 重启：先停服务再起（端口被占 / 改完端口时用）。 */
    fun restart() {
        // 连点两次会起两个启动线程：两个 API 服务同时跑，只有一个被记进 services，
        // 另一个泄漏（端口不释放）并继续写同一份数据目录。
        if (!restarting.compareAndSet(false, true)) return
        started = true
        onEdt {
            phase = LauncherPhase.Starting
            errorMessage = null
            webUrl = ""
        }
        thread(isDaemon = true, name = "ghostrun-launcher-restart") {
            try {
                runCatching { services?.close() }
                services = null
                startInternal()
            } finally {
                restarting.set(false)
            }
        }
    }

    private fun startInternal() {
        val snapshot = settings
        try {
            val s = LauncherBackend.start(
                log = { log(it) },
                settings = snapshot,
                onRequestPhoneLogs = { requestPhoneLogsFromWeb() },
            )
            services = s
            // 启动成功：把启动日志从系统临时目录切回编辑器自己的 logs 目录。
            runCatching { LauncherCrashLog.promoteToLogDir(LauncherBackend.resolveHome()) }
            onEdt {
                webUrl = s.webUrl
                apiPort = s.apiPort
                webPort = s.webPort
                appliedPorts = snapshot.apiPort to snapshot.webPort
                keyConfigured = s.keyConfigured
                portShifted = s.webPort != snapshot.webPort
                phase = LauncherPhase.Ready
                errorMessage = null
            }
            // 有配对记录就顺带把手机同步端口架起来（失败只记日志，不影响编辑器本身）
            resumeSyncForPairedDevices()
        } catch (t: Throwable) {
            val msg = t.message ?: t.javaClass.simpleName
            log(tr(lang, "启动失败：$msg", "Start failed: $msg"))
            onEdt {
                phase = LauncherPhase.Failed
                errorMessage = msg
            }
        }
    }

    fun openEditor() {
        if (webUrl.isBlank()) {
            notice = tr(lang, "服务还没起来，稍等一下", "Service is still starting, one moment")
            return
        }
        when (val r = LauncherBackend.openBrowser(editorUrl, lang)) {
            is OpenResult.Ok -> {
                log(tr(lang, "已在默认浏览器打开", "Opened in the default browser"))
                notice = null
            }
            is OpenResult.Failed -> {
                log(tr(lang, "打开浏览器失败：${r.reason}", "Failed to open browser: ${r.reason}"))
                notice = tr(lang, "打开失败：${r.reason}", "Failed to open: ${r.reason}")
            }
        }
    }

    fun copyUrl() {
        if (webUrl.isBlank()) {
            notice = tr(lang, "服务还没起来，没有可复制的地址", "Service not ready — nothing to copy")
            return
        }
        if (LauncherBackend.copyToClipboard(editorUrl)) {
            log(tr(lang, "已复制 $editorUrl", "Copied $editorUrl"))
            copied = true
            notice = null
        } else {
            log(tr(lang, "复制失败（剪贴板不可用）", "Copy failed (clipboard unavailable)"))
            notice = tr(lang, "复制失败，可直接手输 $webUrl", "Copy failed — type $webUrl manually")
        }
    }

    /** 打开高德 Key 申请说明（用浏览器）。 */
    fun openKeyHelp() {
        when (val r = LauncherBackend.openBrowser("https://lbs.amap.com/", lang)) {
            is OpenResult.Ok -> notice = null
            is OpenResult.Failed -> {
                log(tr(lang, "打开高德控制台失败：${r.reason}", "Failed to open AMap console: ${r.reason}"))
                notice = tr(lang, "打开失败：${r.reason}", "Failed to open: ${r.reason}")
            }
        }
    }

    // ---------------- 设置 ----------------

    fun openSettings() {
        screen = LauncherScreen.Settings
        showLogs = false
    }

    fun closeSettings() {
        screen = LauncherScreen.Main
    }

    // ---------------- 手机连接（LAN 配对） ----------------

    /**
     * 打开配对面板：确保局域网服务在跑，并生成一张新 PIN。
     *
     * 服务本身不再随页面开关：只要本机存在已配对设备，启动器一起来就把端口架上，
     * 否则「手机显示已配对、电脑重启后却连不上」——配对记录还在，服务却没了。
     */
    fun openSync() {
        screen = LauncherScreen.Sync
        showLogs = false
        if (syncServer != null) {
            refreshSyncPin()
            return
        }
        startSyncServer(openPin = true)
    }

    /**
     * 起同步服务。
     *
     * [openPin] = true 时顺手生成新 PIN（用户主动进页面）；启动时自动恢复只架端口不生成 PIN，
     * 避免没人看着的时候出现一个可用的配对码。
     */
    private fun startSyncServer(openPin: Boolean) {
        if (syncServer != null || syncStarting) return
        syncStarting = true
        syncError = null
        val port = settings.syncPort
        thread(isDaemon = true, name = "ghostrun-sync-start") {
            runCatching {
                val dataDir = EditorData.resolve(LauncherBackend.resolveHome(), ::log)
                val server = SyncServer(
                    preferredPort = port,
                    pairing = syncPairing,
                    deviceName = launcherHostName(),
                    version = LAUNCHER_VERSION,
                    tracks = SyncTrackStore(dataDir),
                    logs = EditorLogStore(dataDir),
                    stateProvider = ::syncStateSnapshot,
                    onPaired = { device ->
                        onEdt {
                            syncPin = ""
                            syncDevices = syncPairing.devices()
                            log(tr(lang, "手机配对成功：${device.name}", "Phone paired: ${device.name}"))
                        }
                    },
                    onCommandResult = { id, summary ->
                        onEdt {
                            if (id == syncCommandId) {
                                syncCommandRunning = false
                                syncCommandStatus = tr(
                                    lang,
                                    "手机回报：$summary",
                                    "Phone reported: $summary",
                                )
                            }
                        }
                    },
                    log = ::log,
                )
                val bound = server.start()
                server to bound
            }.onSuccess { (server, bound) ->
                val address = LanAddress.preferred()?.address
                onEdt {
                    syncServer = server
                    syncStarting = false
                    syncAddress = "${address ?: "127.0.0.1"}:$bound"
                    if (openPin) syncPin = syncPairing.openPairing()
                    syncDevices = syncPairing.devices()
                    syncError = null
                    syncWarning = if (address == null) {
                        tr(
                            lang,
                            "没找到局域网 IPv4 地址，请确认电脑已连 Wi-Fi 或网线",
                            "No LAN IPv4 address found — connect the PC to Wi-Fi or Ethernet",
                        )
                    } else {
                        null
                    }
                    val msg = if (openPin) {
                        tr(lang, "手机连接已开启：$syncAddress", "Phone pairing opened at $syncAddress")
                    } else {
                        tr(
                            lang,
                            "已恢复手机同步服务：$syncAddress（${syncDevices.size} 台已配对）",
                            "Phone sync resumed at $syncAddress (${syncDevices.size} paired)",
                        )
                    }
                    log(msg)
                }
            }.onFailure { t ->
                val msg = t.message ?: t.javaClass.simpleName
                onEdt {
                    syncStarting = false
                    syncError = msg
                    syncWarning = null
                    log(tr(lang, "手机连接启动失败：$msg", "Failed to start phone pairing: $msg"))
                }
            }
        }
    }

    /**
     * 启动时恢复同步服务：有配对记录就提前把端口架上。
     *
     * 没有配对记录时什么都不做，保持「没配过对就不暴露端口」。
     */
    private fun resumeSyncForPairedDevices() {
        val devices = runCatching { syncPairing.devices() }.getOrDefault(emptyList())
        if (devices.isEmpty()) return
        onEdt { syncDevices = devices }
        startSyncServer(openPin = false)
    }

    fun closeSync() {
        // 有配对设备时服务继续跑：手机不需要因为电脑上关了个页面就重新配对。
        screen = LauncherScreen.Main
        syncPairing.closePairing()
        syncPin = ""
        // 但一台都不剩时没必要继续让 8790 监听 0.0.0.0：
        // revokeSyncDevice 在 Sync 页撤销最后一台时不会停（见那里的条件），
        // 不在这里补上的话撤销完返回主界面，端口会一直开着。
        if (syncDevices.isEmpty()) stopSyncServer()
    }

    /** 重新生成 PIN（旧的立即失效）。 */
    fun refreshSyncPin() {
        syncPin = runCatching { syncPairing.openPairing() }.getOrDefault("")
        log(tr(lang, "已刷新配对码", "Pairing code refreshed"))
    }

    /** 当前 PIN 还剩几秒；0 = 已过期或没有配对窗口。 */
    fun syncPinRemainingSec(): Int = (syncPairing.remainingMs() / 1000L).toInt()

    fun copySyncAddress() {
        if (syncAddress.isBlank()) {
            notice = tr(lang, "地址还没准备好", "Address is not ready yet")
            return
        }
        if (LauncherBackend.copyToClipboard(syncAddress)) {
            syncCopied = true
            notice = null
        } else {
            notice = tr(lang, "复制失败，请手动输入", "Copy failed — type it manually")
        }
    }

    fun revokeSyncDevice(id: String) {
        syncPairing.revoke(id)
        syncDevices = syncPairing.devices()
        log(tr(lang, "已解除一台设备的配对", "Unpaired one device"))
        // 最后一台也解除后，没必要继续占着 8790：下次配对时再起
        if (syncDevices.isEmpty() && screen != LauncherScreen.Sync) stopSyncServer()
    }

    /**
     * 电脑侧发起同步（PR-C2 反向触发）。
     *
     * 手机不是服务端，电脑连不进去；这里把命令排进 8790 的队列，
     * 手机前台长轮询取走后跑同一套 `TrackSyncEngine`，再把结果回报到这一页。
     *
     * [mode] 是手机视角：`pull` = 手机从电脑拉（电脑推送），
     * `push` = 手机推给电脑（电脑拉取），`both` = 双向。
     */
    fun requestPhoneSync(mode: String) {
        if (syncCommandRunning) return
        val server = syncServer
        if (server == null) {
            notice = tr(lang, "手机连接服务还没起，稍等一下", "Phone sync service is not running yet")
            return
        }
        if (syncDevices.isEmpty()) {
            notice = tr(lang, "还没有已配对的手机", "No paired phone yet")
            return
        }
        val id = server.requestSync(mode)
        syncCommandId = id
        syncCommandRunning = true
        syncCommandStatus = when (mode) {
            "pull" -> tr(
                lang,
                "已请求：等手机拉取电脑上的路线…",
                "Requested — waiting for the phone to pull from this PC…",
            )

            "push" -> tr(
                lang,
                "已请求：等手机把路线推上来…",
                "Requested — waiting for the phone to push its tracks…",
            )

            "upload_logs" -> tr(
                lang,
                "已请求：等手机上传运行日志…",
                "Requested — waiting for the phone to upload logs…",
            )

            else -> tr(
                lang,
                "已请求双向同步：等手机响应…",
                "Requested a two-way sync — waiting for the phone…",
            )
        }
        // 手机不在前台/不在同一网络时不会取命令，给一个明确的超时，而不是一直转圈
        thread(isDaemon = true, name = "ghostrun-sync-command-timeout") {
            Thread.sleep(SYNC_COMMAND_TIMEOUT_MS)
            onEdt {
                if (syncCommandId == id && syncCommandRunning) {
                    syncCommandRunning = false
                    syncCommandStatus = tr(
                        lang,
                        "手机没有响应：确认手机开着 GhostRun，且和电脑在同一个 Wi-Fi",
                        "No response — keep GhostRun open on the phone and on the same Wi-Fi",
                    )
                }
            }
        }
    }

    private fun stopSyncServer() {
        val s = syncServer
        syncServer = null
        if (s != null) {
            runCatching { s.close() }
            syncPairing.closePairing()
        }
        syncPin = ""
        syncAddress = ""
        syncStarting = false
        syncError = null
        syncWarning = null
        syncDevices = emptyList()
    }

    /** 供网页编辑器调用：向已配对手机下发一次日志上传指令。 */
    private fun requestPhoneLogsFromWeb(): Boolean {
        val server = syncServer ?: return false
        if (syncPairing.devices().isEmpty()) return false
        val id = server.requestSync("upload_logs")
        onEdt {
            syncCommandId = id
            syncCommandRunning = true
            syncCommandStatus = tr(
                lang,
                "已从网页端请求手机上传日志，等待手机响应…",
                "Requested phone log upload from web editor…",
            )
        }
        return true
    }

    /** 手机拉状态时返回的计数：C1 只回路线条数，路线/参数下发在 C2。 */
    private fun syncStateSnapshot(): JSONObject {
        val dataDir = EditorData.resolve(LauncherBackend.resolveHome(), ::log)
        val tracks = File(dataDir, "tracks")
            .listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }
            ?.size ?: 0
        return JSONObject()
            .put("revision", 0)
            .put("tracks", tracks)
            .put("preset", false)
    }

    private fun launcherHostName(): String {
        val env = System.getenv("COMPUTERNAME") ?: System.getenv("HOSTNAME")
        return env?.takeIf { it.isNotBlank() } ?: "GhostRun Editor"
    }

    fun updateApiPort(port: Int) {
        val before = settings
        val next = before.copy(apiPort = port).normalized()
        if (next == before) return
        if (!persistOrRevert(before, next)) return
        if (portsDirty) notice = tr(lang, "端口已保存，重启服务后生效", "Port saved — restart the service to apply")
    }

    fun updateWebPort(port: Int) {
        val before = settings
        val next = before.copy(webPort = port).normalized()
        if (next == before) return
        if (!persistOrRevert(before, next)) return
        if (portsDirty) notice = tr(lang, "端口已保存，重启服务后生效", "Port saved — restart the service to apply")
    }

    /** 切换界面语言：落盘后启动器立即重绘，编辑器下次打开时生效。 */
    fun setLanguage(value: String) {
        val before = settings
        val next = before.copy(language = value).normalized()
        if (next == before) return
        if (!persistOrRevert(before, next)) return
        notice = tr(lang, "语言已切换，打开编辑器时同步生效", "Language switched — applied when the editor opens")
    }

    /** 应用内显示大小：落盘后根组合重算 density，窗口按同一比例调整。 */
    fun setUiScale(value: Float) {
        val before = settings
        val next = before.copy(uiScale = DisplayScale.clamp(value))
        if (next == before) return
        persistOrRevert(before, next)
    }

    /** 应用内字体大小：只影响文字，不改控件与窗口尺寸。 */
    fun setFontScale(value: Float) {
        val before = settings
        val next = before.copy(fontScale = DisplayScale.clamp(value))
        if (next == before) return
        persistOrRevert(before, next)
    }

    fun setCloseToTray(value: Boolean) {        val before = settings
        val next = before.copy(closeToTray = value)
        if (next == before) return
        persistOrRevert(before, next)
    }

    fun setAutoStart(value: Boolean) {
        val before = settings
        val err = AutoStart.apply(value, lang)
        if (err != null) {
            log(tr(lang, "开机自启设置失败：$err", "Failed to update launch-at-startup: $err"))
            notice = err
            return
        }
        val next = before.copy(autoStart = value)
        if (!persistOrRevert(before, next)) return
        notice = if (value) {
            tr(lang, "已开启开机自启", "Launch at startup enabled")
        } else {
            tr(lang, "已关闭开机自启", "Launch at startup disabled")
        }
    }

    /** 高德 Web Key：即时落盘，重启服务后注入前端。 */
    fun updateAmapKey(value: String) {
        val before = settings
        val next = before.copy(amapKey = value)
        if (next == before) return
        if (!persistOrRevert(before, next)) return
        notice = tr(lang, "高德 Key 已保存，重启服务后生效", "AMap key saved — restart the service to apply")
    }

    /** 高德安全密钥（securityJsCode）：和 Key 一起用，缺一个地图都白屏。 */
    fun updateAmapSecurityJsCode(value: String) {
        val before = settings
        val next = before.copy(amapSecurityJsCode = value)
        if (next == before) return
        if (!persistOrRevert(before, next)) return
        notice = tr(lang, "安全密钥已保存，重启服务后生效", "Security code saved — restart the service to apply")
    }

    /**
     * 落盘；失败则把内存态退回原值并提示。
     *
     * 以前写盘失败被静默吞掉，UI 照样显示「已保存」，重启后设置凭空消失。
     */
    private fun persistOrRevert(before: LauncherSettings, next: LauncherSettings): Boolean {
        if (LauncherSettingsStore.save(next)) {
            settings = next
            return true
        }
        settings = before
        val msg = tr(
            lang,
            "设置保存失败（磁盘空间或权限问题），本次修改未生效",
            "Failed to save settings (disk or permission) — the change was not applied",
        )
        log(msg)
        notice = msg
        return false
    }

    // ---------------- 备份与恢复 ----------------

    /** 导出备份：弹保存对话框，写 JSON；内容含启动器设置与路线库。 */
    fun exportBackup(owner: Window?) {
        val target = chooseFile(owner, tr(lang, "导出备份", "Export backup"), FileDialog.SAVE) {
            EditorBackupStore.defaultBackupFileName()
        } ?: return
        // 写 JSON 要读整座路线库，大库会卡住界面线程；FileDialog 已经返回了，
        // 剩下纯粹是磁盘 I/O，丢给后台线程。
        thread(name = "ghostrun-backup-export") {
            runCatching { backupStore.exportBackup(target) }
                .onSuccess { backup ->
                    log(tr(lang, "已导出备份：${target.absolutePath}", "Backup exported: ${target.absolutePath}"))
                    notice = tr(
                        lang,
                        "备份已导出：${backup.library.tracks.size} 条路线 · ${backup.settings.size} 项设置",
                        "Backup exported: ${backup.library.tracks.size} routes · ${backup.settings.size} settings",
                    )
                }
                .onFailure {
                    log(tr(lang, "导出备份失败：${it.message ?: it.javaClass.simpleName}", "Export failed: ${it.message ?: it.javaClass.simpleName}"))
                    backupDialog = BackupDialog.Message(
                        tr(lang, "导出失败", "Export failed"),
                        it.message ?: tr(lang, "无法写入文件", "Cannot write the file"),
                    )
                }
        }
    }

    /** 选备份文件并解码，成功进入恢复预览。 */
    fun chooseBackupToRestore(owner: Window?) {
        val source = chooseFile(owner, tr(lang, "选择备份文件", "Choose a backup file"), FileDialog.LOAD) { null } ?: return
        // 解码要读整个文件并校验，丢给后台线程，别卡界面。
        thread(name = "ghostrun-backup-read") {
            runCatching { backupStore.readBackup(source) }
                .onSuccess { backup ->
                    // 只有完整且非空的路线库才默认勾选；合法空库要用户自己确认清空。
                    val preselectTracks = backup.libraryIntegrity.complete && backup.library.tracks.isNotEmpty()
                    backupDialog = BackupDialog.RestorePreview(
                        backup,
                        source.name,
                        restoreTracks = preselectTracks,
                    )
                }
                .onFailure {
                    log(tr(lang, "读取备份失败：${it.message ?: it.javaClass.simpleName}", "Read backup failed: ${it.message ?: it.javaClass.simpleName}"))
                    backupDialog = BackupDialog.Message(
                        tr(lang, "读取失败", "Read failed"),
                        it.message ?: tr(lang, "不是有效的备份文件", "Not a valid backup file"),
                    )
                }
        }
    }

    fun setRestoreSettings(value: Boolean) {
        val current = backupDialog as? BackupDialog.RestorePreview ?: return
        backupDialog = current.copy(restoreSettings = value)
    }

    fun setRestoreTracks(value: Boolean) {
        val current = backupDialog as? BackupDialog.RestorePreview ?: return
        if (value) {
            BackupCodec.validateLibraryForRestore(current.backup)?.let {
                notice = it
                return
            }
        }
        backupDialog = current.copy(restoreTracks = value)
    }

    /** 执行恢复；设置里的端口改动沿用启动器的「重启后生效」提示。 */
    fun applyRestore() {
        val preview = backupDialog as? BackupDialog.RestorePreview ?: return
        if (!preview.restoreSettings && !preview.restoreTracks) {
            backupDialog = null
            notice = tr(lang, "没有勾选要恢复的内容", "Nothing selected to restore")
            return
        }
        val before = settings
        runCatching { backupStore.restore(preview.backup, preview.restoreSettings, preview.restoreTracks) }
            .onSuccess {
                settings = LauncherSettingsStore.load()
                syncAutoStart(before)
                backupDialog = null
                notice = buildString {
                    append(tr(lang, "已恢复备份", "Backup restored"))
                    if (preview.restoreSettings && portsDirty) {
                        append(tr(lang, "，端口设置重启服务后生效", "; port changes apply after restarting the service"))
                    }
                }
                log(
                    tr(
                        lang,
                        "已恢复备份：设置=${preview.restoreSettings}，路线库=${preview.restoreTracks}",
                        "Backup restored: settings=${preview.restoreSettings}, routes=${preview.restoreTracks}",
                    ),
                )
            }
            .onFailure {
                log(tr(lang, "恢复备份失败：${it.message ?: it.javaClass.simpleName}", "Restore failed: ${it.message ?: it.javaClass.simpleName}"))
                backupDialog = BackupDialog.Message(
                    tr(lang, "恢复失败", "Restore failed"),
                    it.message ?: tr(lang, "写入设置失败", "Failed to write settings"),
                )
            }
    }

    fun askResetSettings() {
        backupDialog = BackupDialog.Confirm(BackupConfirmKind.ResetSettings)
    }

    fun askClearAllData() {
        backupDialog = BackupDialog.Confirm(BackupConfirmKind.ClearAllData)
    }

    /** 确认「重置设置」：只回默认端口 / 启动项，保留路线库与高德 Key。 */
    fun confirmResetSettings() {
        val before = settings
        runCatching { backupStore.resetSettings() }
            .onSuccess {
                settings = LauncherSettingsStore.load()
                syncAutoStart(before)
                backupDialog = null
                notice = tr(lang, "已重置设置，路线库与高德 Key 保留", "Settings reset — routes and the AMap key are kept")
                log(tr(lang, "已重置启动器设置", "Launcher settings reset"))
            }
            .onFailure {
                log(tr(lang, "重置设置失败：${it.message ?: it.javaClass.simpleName}", "Reset failed: ${it.message ?: it.javaClass.simpleName}"))
                backupDialog = BackupDialog.Message(
                    tr(lang, "重置失败", "Reset failed"),
                    it.message ?: tr(lang, "无法写入设置", "Cannot write settings"),
                )
            }
    }

    /** 确认「清除全部本地数据」：设置、路线库、运行时高德配置一起删除。 */
    fun confirmClearAllData() {
        val before = settings
        runCatching { backupStore.clearAllData() }
            .onSuccess {
                // 磁盘上的配对令牌已删，但内存里的 syncPairing 与正在跑的 syncServer 还留着：
                // 不停掉的话 8790 继续监听、已配对设备照常握手，等于没清。
                runCatching { syncPairing.revokeAll() }
                stopSyncServer()
                syncDevices = syncPairing.devices()
                settings = LauncherSettings().copy(oobeDone = true)
                syncAutoStart(before)
                backupDialog = null
                notice = tr(lang, "已清除全部本地数据", "All local data cleared")
                log(
                    tr(
                        lang,
                        "已清除全部本地数据（设置 / 路线库 / 运行时高德配置）",
                        "All local data cleared (settings / routes / runtime AMap config)",
                    ),
                )
            }
            .onFailure {
                log(tr(lang, "清除本地数据失败：${it.message ?: it.javaClass.simpleName}", "Clear failed: ${it.message ?: it.javaClass.simpleName}"))
                backupDialog = BackupDialog.Message(
                    tr(lang, "清除失败", "Clear failed"),
                    it.message ?: tr(lang, "有文件无法删除", "Some files could not be deleted"),
                )
            }
    }

    fun closeBackupDialog() {
        backupDialog = null
    }

    /**
     * 把开机自启开关同步到系统。
     *
     * 设置文件已经写完，系统侧失败时把内存与文件里的 autoStart 退回原值，
     * 避免 UI 显示「已开启」但注册表 / XDG autostart 里没有。
     */
    private fun syncAutoStart(before: LauncherSettings) {
        if (settings.autoStart == before.autoStart) return
        val err = AutoStart.apply(settings.autoStart, lang)
        if (err != null) {
            log(tr(lang, "开机自启同步失败：$err", "Launch-at-startup sync failed: $err"))
            settings = settings.copy(autoStart = before.autoStart)
            LauncherSettingsStore.save(settings)
            notice = err
        }
    }

    /** AWT 原生文件对话框（Windows / Linux 都用系统样式，不额外引入 Swing 依赖）。 */
    private fun chooseFile(owner: Window?, title: String, mode: Int, initialName: () -> String?): File? =
        runCatching {
            val dialog = FileDialog(owner as? Frame, title, mode)
            initialName()?.let { dialog.file = it }
            dialog.isVisible = true
            val name = dialog.file ?: return@runCatching null
            File(dialog.directory ?: "", name)
        }.getOrElse {
            log(tr(lang, "打开文件对话框失败：${it.message ?: it.javaClass.simpleName}", "File dialog failed: ${it.message ?: it.javaClass.simpleName}"))
            null
        }

    /** 把启动器窗口唤到前台（托盘左键 / 菜单「显示启动器」用）。 */
    fun showLauncher() {
        onShowWindow?.invoke()
    }

    /** 处理第二个实例发来的 IPC 指令。 */
    fun handleIpc(command: String) {
        when (command) {
            "open" -> {
                onEdt { onShowWindow?.invoke() }
                openEditor()
            }
            else -> log(tr(lang, "忽略未知指令：$command", "Ignoring unknown command: $command"))
        }
    }

    /** 退出：停服务 → 结束应用。 */
    fun quit() {
        stopSyncServer()
        val s = services
        services = null
        // 必须同步关服务：onQuit() 之后 JVM 可能立刻退出，
        // 用后台线程关等于「没关完就退」，在途的保存请求会被掐断。
        runCatching { s?.close() }
        onQuit?.invoke()
    }

    private fun log(message: String) {
        val line = "[${LocalTime.now().format(TIME)}] $message"
        println(line)
        onEdt {
            logs.add(line)
            if (logs.size > MAX_LOG_LINES) logs.removeAt(0)
        }
    }

    private fun onEdt(block: () -> Unit) {
        if (EventQueue.isDispatchThread()) block() else EventQueue.invokeLater(block)
    }

    private companion object {
        const val MAX_LOG_LINES = 200

        /** 手机前台长轮询最长 30 秒；给 60 秒兜底，留出一次同步本身的时间。 */
        const val SYNC_COMMAND_TIMEOUT_MS = 60_000L
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    }
}
