package com.ghostrun.editor

import androidx.compose.runtime.remember
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import com.ghostrun.editor.launcher.LauncherBackend
import com.ghostrun.editor.launcher.LauncherController
import com.ghostrun.editor.launcher.LauncherVisibility
import com.ghostrun.editor.launcher.LauncherWindow
import com.ghostrun.editor.launcher.OpenResult
import com.ghostrun.editor.launcher.SingleInstance
import com.ghostrun.editor.launcher.launcherIconPainter
import java.awt.GraphicsEnvironment
import java.util.concurrent.CountDownLatch

/**
 * 通用启动器：起本地 HTTP（API + 静态前端）→ 拉起系统默认浏览器。
 *
 * - 有桌面：开一个 360×240 的 Compose Desktop 窗口（自绘标题栏，Miuix 控件）+ 托盘常驻；
 * - 无桌面（CI / headless）：退回纯控制台行为，打印 URL 后阻塞。
 *
 * 端口自适应（8787/8788 被占用时自动找空闲端口，不写死）；实际 API 端口写进 frontend/config.js。
 * 资源目录定位支持 `-Dghostrun.home=...`（jpackage app-image 用），回退到项目根。
 *
 * 打包 exe 时 mainClass 指向它（LauncherKt）。
 */
fun main() {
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

        // 托盘必须挂在 application 作用域里（Tray 是 ApplicationScope 的扩展）
        if (isTraySupported) {
            Tray(
                icon = icon,
                tooltip = "GhostRun 路线编辑器",
                menu = {
                    Item("打开编辑器", onClick = controller::openEditor)
                    Item("显示启动器", onClick = { visibility.visible = true })
                    Item("复制地址", onClick = controller::copyUrl)
                    Separator()
                    Item("退出", onClick = controller::quit)
                },
            )
        }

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

    when (val r = LauncherBackend.openBrowser(services.webUrl)) {
        OpenResult.Ok -> println("已在默认浏览器打开 ${services.webUrl}")
        is OpenResult.Failed -> println("未能自动打开浏览器（${r.reason}），请手动访问 ${services.webUrl}")
    }
    Runtime.getRuntime().addShutdownHook(Thread { runCatching { services.close() } })

    println()
    println("打开浏览器访问 ${services.webUrl}（如未自动打开，请手动复制）")
    println("按 Ctrl+C 退出")
    CountDownLatch(1).await()
}
