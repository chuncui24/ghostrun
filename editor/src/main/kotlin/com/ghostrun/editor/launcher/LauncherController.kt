package com.ghostrun.editor.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.awt.EventQueue
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

enum class LauncherPhase { Starting, Ready, Failed }

enum class LauncherScreen { Main, Settings }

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
    private var appliedPorts by mutableStateOf(0 to 0)

    /** 一次性提示（复制成功 / 打开浏览器失败等），UI 4 秒后自动清掉。 */
    var notice by mutableStateOf<String?>(null)
    var copied by mutableStateOf(false)

    val logs = mutableStateListOf<String>()

    val portsDirty: Boolean
        get() = appliedPorts.first != 0 && (settings.apiPort != appliedPorts.first || settings.webPort != appliedPorts.second)

    private var services: LauncherServices? = null
    private var started = false
    private var onQuit: (() -> Unit)? = null
    private var onShowWindow: (() -> Unit)? = null

    /** 由 UI 注入：退出应用 / 把窗口唤到前台。 */
    fun bind(onQuit: () -> Unit, onShowWindow: () -> Unit) {
        this.onQuit = onQuit
        this.onShowWindow = onShowWindow
    }

    /** 起服务（后台线程）。只起本地服务，不自动打开浏览器。 */
    fun start() {
        if (started) return
        started = true
        onEdt {
            phase = LauncherPhase.Starting
            errorMessage = null
        }
        thread(isDaemon = true, name = "ghostrun-launcher-start") { startInternal() }
    }

    /** 重启：先停服务再起（端口被占 / 改完端口时用）。 */
    fun restart() {
        started = true
        onEdt {
            phase = LauncherPhase.Starting
            errorMessage = null
            webUrl = ""
        }
        thread(isDaemon = true, name = "ghostrun-launcher-restart") {
            runCatching { services?.close() }
            services = null
            startInternal()
        }
    }

    private fun startInternal() {
        val snapshot = settings
        try {
            val s = LauncherBackend.start({ log(it) }, snapshot)
            services = s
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
        } catch (t: Throwable) {
            val msg = t.message ?: t.javaClass.simpleName
            log("启动失败：$msg")
            onEdt {
                phase = LauncherPhase.Failed
                errorMessage = msg
            }
        }
    }

    fun openEditor() {
        if (webUrl.isBlank()) {
            notice = "服务还没起来，稍等一下"
            return
        }
        when (val r = LauncherBackend.openBrowser(webUrl)) {
            is OpenResult.Ok -> {
                log("已在默认浏览器打开")
                notice = null
            }
            is OpenResult.Failed -> {
                log("打开浏览器失败：${r.reason}")
                notice = "打开失败：${r.reason}"
            }
        }
    }

    fun copyUrl() {
        if (webUrl.isBlank()) {
            notice = "服务还没起来，没有可复制的地址"
            return
        }
        if (LauncherBackend.copyToClipboard(webUrl)) {
            log("已复制 $webUrl")
            copied = true
            notice = null
        } else {
            log("复制失败（剪贴板不可用）")
            notice = "复制失败，可直接手输 $webUrl"
        }
    }

    /** 打开高德 Key 申请说明（用浏览器）。 */
    fun openKeyHelp() {
        when (val r = LauncherBackend.openBrowser("https://lbs.amap.com/")) {
            is OpenResult.Ok -> notice = null
            is OpenResult.Failed -> {
                log("打开高德控制台失败：${r.reason}")
                notice = "打开失败：${r.reason}"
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

    fun updateApiPort(port: Int) {
        val next = settings.copy(apiPort = port).normalized()
        if (next == settings) return
        settings = next
        LauncherSettingsStore.save(next)
        if (portsDirty) notice = "端口已保存，重启服务后生效"
    }

    fun updateWebPort(port: Int) {
        val next = settings.copy(webPort = port).normalized()
        if (next == settings) return
        settings = next
        LauncherSettingsStore.save(next)
        if (portsDirty) notice = "端口已保存，重启服务后生效"
    }

    fun setCloseToTray(value: Boolean) {
        val next = settings.copy(closeToTray = value)
        settings = next
        LauncherSettingsStore.save(next)
    }

    fun setAutoStart(value: Boolean) {
        val err = AutoStart.apply(value)
        if (err != null) {
            log("开机自启设置失败：$err")
            notice = err
            return
        }
        val next = settings.copy(autoStart = value)
        settings = next
        LauncherSettingsStore.save(next)
        notice = if (value) "已开启开机自启" else "已关闭开机自启"
    }

    /** 高德 Web Key：即时落盘，重启服务后注入前端。 */
    fun updateAmapKey(value: String) {
        val next = settings.copy(amapKey = value)
        if (next == settings) return
        settings = next
        LauncherSettingsStore.save(next)
        notice = "高德 Key 已保存，重启服务后生效"
    }

    /** 高德安全密钥（securityJsCode）：和 Key 一起用，缺一个地图都白屏。 */
    fun updateAmapSecurityJsCode(value: String) {
        val next = settings.copy(amapSecurityJsCode = value)
        if (next == settings) return
        settings = next
        LauncherSettingsStore.save(next)
        notice = "安全密钥已保存，重启服务后生效"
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
            else -> log("忽略未知指令：$command")
        }
    }

    /** 退出：停服务 → 结束应用。 */
    fun quit() {
        val s = services
        services = null
        thread(isDaemon = true, name = "ghostrun-launcher-quit") {
            runCatching { s?.close() }
        }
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
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    }
}
