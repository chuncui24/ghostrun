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
    var keyConfigured by mutableStateOf(true)
        private set
    var portShifted by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var showLogs by mutableStateOf(false)

    val logs = mutableStateListOf<String>()

    private var services: LauncherServices? = null
    private var started = false
    private var onQuit: (() -> Unit)? = null
    private var onShowWindow: (() -> Unit)? = null

    /** 由 UI 注入：退出应用 / 把窗口唤到前台。 */
    fun bind(onQuit: () -> Unit, onShowWindow: () -> Unit) {
        this.onQuit = onQuit
        this.onShowWindow = onShowWindow
    }

    /** 起服务（后台线程），成功后自动拉起浏览器。 */
    fun start() {
        if (started) return
        started = true
        onEdt {
            phase = LauncherPhase.Starting
            errorMessage = null
        }
        thread(isDaemon = true, name = "ghostrun-launcher-start") { startInternal() }
    }

    /** 重启：先停服务再起（端口被占 / 起失败时用）。 */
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
        try {
            val s = LauncherBackend.start { log(it) }
            services = s
            onEdt {
                webUrl = s.webUrl
                apiPort = s.apiPort
                keyConfigured = s.keyConfigured
                portShifted = s.webPort != LauncherBackend.PREFERRED_WEB_PORT
                phase = LauncherPhase.Ready
                errorMessage = null
            }
            if (LauncherBackend.openBrowser(s.webUrl)) {
                log("已在默认浏览器打开")
            } else {
                log("未能自动打开浏览器，请手动访问 ${s.webUrl}")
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
            log("服务尚未就绪")
            return
        }
        log(if (LauncherBackend.openBrowser(webUrl)) "已在默认浏览器打开" else "打开浏览器失败，请手动访问 $webUrl")
    }

    fun copyUrl() {
        if (webUrl.isBlank()) return
        log(if (LauncherBackend.copyToClipboard(webUrl)) "已复制 $webUrl" else "复制失败")
    }

    /** 打开高德 Key 申请说明（用浏览器）。 */
    fun openKeyHelp() {
        if (!LauncherBackend.openBrowser("https://lbs.amap.com/")) {
            log("打开高德控制台失败，请手动访问 https://lbs.amap.com/")
        }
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
