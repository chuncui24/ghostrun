package com.ghostrun.editor

import androidx.compose.runtime.remember
import androidx.compose.ui.window.application
import com.ghostrun.editor.launcher.GhostRunTray
import com.ghostrun.editor.launcher.LauncherBackend
import com.ghostrun.editor.launcher.LauncherController
import com.ghostrun.editor.launcher.LauncherCrashLog
import com.ghostrun.editor.launcher.LauncherVisibility
import com.ghostrun.editor.launcher.LauncherWindow
import com.ghostrun.editor.launcher.SingleInstance
import com.ghostrun.editor.launcher.launcherIconPainter
import java.awt.GraphicsEnvironment
import java.util.concurrent.CountDownLatch

/**
 * 通用启动器：起本地 HTTP（API + 静态前端），不自动打开浏览器；用户点「打开编辑器」再拉起默认浏览器。
 *
 * - 有桌面：开一个 420×500 的 Compose Desktop 窗口（自绘标题栏，Miuix 控件）+ 托盘常驻；
 * - 无桌面（CI / headless）：退回纯控制台行为，打印 URL 后阻塞。
 *
 * 端口自适应（8787/8788 被占用时自动找空闲端口，不写死）；实际 API 端口写进 frontend/config.js。
 * 资源目录定位支持 `-Dghostrun.home=...`（jpackage app-image 用），回退到项目根。
 *
 * 打包 exe 时 mainClass 指向它（LauncherKt）。
 */
fun main() {
    // 启动日志兜底：第一行就把 stderr/stdout tee 到文件（先落系统临时目录），
    // 任何打到标准流的崩溃堆栈（含 Compose 内部吞掉的）都会留痕；启动成功后再切到编辑器 logs 目录。
    LauncherCrashLog.bootstrap()
    LauncherCrashLog.install()
    LauncherCrashLog.launch("LauncherKt.main") {
        runLauncher()
    }
}

private fun runLauncher() {
    val controller = LauncherController()

    // 单实例：第二次双击只通知已有实例打开浏览器，不再起第二个服务
    if (!SingleInstance.acquire { command -> controller.handleIpc(command) }) {
        println("已有实例在运行，已通知它打开编辑器。")
        return
    }

    if (GraphicsEnvironment.isHeadless()) {
        runHeadless()
        return
    }

    application {
        val visibility = remember { LauncherVisibility() }
        val icon = remember { launcherIconPainter() }

        // 托盘常驻：图标交给 AWT，右键菜单由 Compose 自绘（见 launcher/TrayMenu.kt）。
        GhostRunTray(
            controller = controller,
            visibility = visibility,
            icon = icon,
        )

        LauncherWindow(
            controller = controller,
            visibility = visibility,
            icon = icon,
            onQuit = { exitApplication() },
        )
    }
}

/** 无桌面环境的回退：起服务 → 打印 URL → 阻塞到 Ctrl+C。 */
private fun runHeadless() {
    val services = try {
        LauncherBackend.start(log = { println(it) })
    } catch (t: Throwable) {
        System.err.println("启动失败：${t.message ?: t.javaClass.simpleName}")
        return
    }

    Runtime.getRuntime().addShutdownHook(Thread { runCatching { services.close() } })

    println()
    println("服务地址 ${services.webUrl}（不自动打开浏览器，需要时手动访问）")
    println("按 Ctrl+C 退出")
    CountDownLatch(1).await()
}
