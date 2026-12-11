package com.ghostrun.editor.launcher

import com.ghostrun.editor.map.AmapWebConfig
import com.ghostrun.editor.server.EditorApiHandler
import com.ghostrun.editor.server.EditorApiServer
import com.ghostrun.editor.server.LocalToken
import com.ghostrun.editor.server.StaticSite
import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * 起本地服务后的句柄：API（8787 起）+ 静态前端（8788 起）。
 *
 * 服务与 UI 在同一进程里，[close] 之后端口才释放。
 */
class LauncherServices(
    val home: File,
    val webUrl: String,
    val apiBase: String,
    val apiPort: Int,
    val webPort: Int,
    val keyConfigured: Boolean,
    private val apiServer: EditorApiServer,
    private val webServer: HttpServer,
) : AutoCloseable {
    override fun close() {
        runCatching { apiServer.close() }
        // 同 EditorApiServer：给在途请求 1 秒收尾，别把正在写的文件掐断
        runCatching { webServer.stop(1) }
    }
}

/**
 * 启动器的后端：定位资源、起服务、写 config.js、拉浏览器。
 *
 * 从原 `Launcher.kt` 抽出来，让 UI（Compose）和无桌面回退（纯控制台）共用同一套逻辑。
 * 只监听 127.0.0.1，不触发防火墙弹窗。
 */
sealed interface OpenResult {
    data object Ok : OpenResult
    data class Failed(val reason: String) : OpenResult
}

object LauncherBackend {

    const val DEFAULT_API_PORT = 8787
    const val DEFAULT_WEB_PORT = 8788

    /** 起服务；失败抛异常，调用方负责展示。 */
    fun start(
        log: (String) -> Unit,
        settings: LauncherSettings = LauncherSettings(),
        onRequestPhoneLogs: (() -> Boolean)? = null,
    ): LauncherServices {
        val home = resolveHome()
        val frontendDir = File(home, "editor/frontend")

        val lang = UiLang.resolve(settings.language)
        log("home      = ${home.absolutePath}")
        log("frontend  = ${frontendDir.absolutePath}")
        if (!frontendDir.exists()) {
            throw IllegalStateException(tr(lang, "找不到前端目录 ${frontendDir.absolutePath}（可用 -Dghostrun.home 指定根目录）", "Frontend folder not found: ${frontendDir.absolutePath} (set -Dghostrun.home)") )
        }

        // 安装版数据在系统用户目录（Windows %LOCALAPPDATA%\GhostRun\data，Linux ~/.local/share/GhostRun/data），升级/卸载不碰用户路线
        val dataDir = EditorData.resolve(home, log)

        // 每次请求实时解析：网页端「保存并重载」写入新 Key 后，刷新页面必须立刻生效。
        // StaticSite 与 /api/config 共用这一个解析器，两边永远同源。
        val resolveAmap = {
            AmapWebConfig.resolveAll(
                home = home,
                dataDir = dataDir,
                launcherKey = settings.amapKey,
                launcherSecurityJsCode = settings.amapSecurityJsCode,
            )
        }
        val cfg = resolveAmap()
        val keyConfigured = cfg.isComplete()
        log("amap key  = " + if (keyConfigured) "***${cfg.key.takeLast(4)}" else tr(lang, "(未配置)", "(not set)"))
        if (!keyConfigured) {
            log(tr(lang, "警告：未配置 AMAP_WEB_KEY / AMAP_WEB_SECURITY_CODE，地图将不可用", "Warning: AMAP_WEB_KEY / AMAP_WEB_SECURITY_CODE not set — the map will be unavailable"))
        }

        val apiPort = findFreePort(settings.apiPort)
        // 一次性令牌：前端放在 config.js 里带回来，本机其它进程没有就读不到/改不了。
        val token = LocalToken.random()
        val apiServer = EditorApiServer(
            port = apiPort,
            handler = EditorApiHandler(
                dataDir = dataDir,
                amapResolver = resolveAmap,
                onRequestPhoneLogs = onRequestPhoneLogs,
            ),
            token = token,
        )
        var webServer: HttpServer? = null
        try {
            apiServer.start()
            val apiBase = "http://127.0.0.1:$apiPort/api"
            log("API       = $apiBase")

            // 引导文件放 dataDir：安装目录（Program Files）普通用户只读，
            // 以前写进 frontend/config.js 在安装态会静默失败、端口更新不生效。
            // 写失败必须让启动失败：前端拿不到端口和令牌，所有写操作都会 403，
            // 用户只会看到「保存失败」却查不出原因。
            val configFile = File(dataDir, "config.js")
            configFile.parentFile?.mkdirs()
            configFile.writeText(
                "// 由启动器生成，不要手动编辑\n" +
                    "window.__ghostrunApiBase = '$apiBase';\n" +
                    "window.__ghostrunToken = '$token';\n",
                Charsets.UTF_8,
            )

            val webPort = findFreePort(settings.webPort, avoid = apiPort)
            val srv = HttpServer.create(InetSocketAddress("127.0.0.1", webPort), 0)
            webServer = srv
            srv.createContext("/") { exchange -> StaticSite.serve(exchange, frontendDir, resolveAmap, configFile) }
            srv.start()
            val webUrl = "http://127.0.0.1:$webPort/"
            log(tr(lang, "前端      = $webUrl", "Frontend  = $webUrl"))

            return LauncherServices(
                home = home,
                webUrl = webUrl,
                apiBase = apiBase,
                apiPort = apiPort,
                webPort = webPort,
                keyConfigured = keyConfigured,
                apiServer = apiServer,
                webServer = srv,
            )
        } catch (t: Throwable) {
            // 中途失败要把已经起来的服务收掉：否则端口/线程泄漏，
            // 用户点「重启」时旧服务还在占用端口并继续写同一份数据目录。
            runCatching { apiServer.close() }
            runCatching { webServer?.stop(0) }
            throw t
        }
    }

    /** 定位资源根目录：优先 -Dghostrun.home，其次从工作目录向上找含 editor/frontend 的根。 */
    fun resolveHome(): File {
        System.getProperty("ghostrun.home")?.takeIf { it.isNotBlank() }?.let { return File(it).absoluteFile }

        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "editor/frontend").isDirectory) return dir
            dir = dir.parentFile
        }
        return File(".").absoluteFile.parentFile ?: File(".")
    }

    /** 从 [preferred] 起找一个可绑定的本地端口；找不到就交给系统分配。 */
    fun findFreePort(preferred: Int, avoid: Int = -1): Int {
        for (port in preferred until preferred + 100) {
            if (port == avoid) continue
            try {
                ServerSocket().use { s ->
                    s.reuseAddress = true
                    s.bind(InetSocketAddress("127.0.0.1", port))
                }
                return port
            } catch (_: Exception) {
                // 端口被占，试下一个
            }
        }
        ServerSocket(0).use { return it.localPort }
    }

    /** 用系统默认浏览器打开 [url]；失败时带上原因，方便在启动器里直接显示。 */
    fun openBrowser(url: String, lang: UiLang = UiLang.Zh): OpenResult {
        if (url.isBlank()) return OpenResult.Failed(tr(lang, "地址为空", "Empty URL"))
        val errors = mutableListOf<String>()

        // 1) AWT Desktop（跨平台首选）
        try {
            if (GraphicsEnvironment.isHeadless()) {
                errors += tr(lang, "headless 环境", "headless environment")
            } else if (!Desktop.isDesktopSupported()) {
                errors += tr(lang, "Desktop API 不可用", "Desktop API unavailable")
            } else if (!Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                errors += tr(lang, "系统不支持 BROWSE", "BROWSE action unsupported")
            } else {
                Desktop.getDesktop().browse(URI(url))
                return OpenResult.Ok
            }
        } catch (t: Throwable) {
            errors += "Desktop.browse: ${t.message ?: t.javaClass.simpleName}"
        }

        // 2) 直接调系统命令兜底：某些 jpackage/AWT 组合下 Desktop 会静默失败
        try {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            val cmd = when {
                os.contains("win") -> listOf("rundll32.exe", "url.dll,FileProtocolHandler", url)
                os.contains("mac") -> listOf("open", url)
                else -> listOf("xdg-open", url)
            }
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val finished = p.waitFor(900, TimeUnit.MILLISECONDS)
            if (!finished || p.exitValue() == 0) return OpenResult.Ok
            errors += tr(lang, "系统命令退出码 ${p.exitValue()}", "system command exit code ${p.exitValue()}")
        } catch (t: Throwable) {
            errors += "系统命令: ${t.message ?: t.javaClass.simpleName}"
        }

        return OpenResult.Failed(errors.joinToString("；"))
    }

    /** 复制到系统剪贴板；AWT 不可用时在 Windows 上退化到 clip.exe。 */
    fun copyToClipboard(text: String): Boolean {
        if (text.isBlank()) return false
        try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            return true
        } catch (_: Throwable) {
            // 某些会话（无剪贴板访问权）会抛 IllegalStateException，走下面的兜底
        }
        return try {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            if (!os.contains("win")) return false
            val p = ProcessBuilder("clip.exe").redirectErrorStream(true).start()
            // clip.exe 按控制台代码页读 stdin：中文 Windows 是 GBK，直接写 UTF-8 会乱码。
            val charset = runCatching {
                java.nio.charset.Charset.forName(System.getProperty("native.encoding") ?: "GBK")
            }.getOrDefault(Charsets.UTF_8)
            p.outputStream.use { it.write(text.toByteArray(charset)) }
            val finished = p.waitFor(1500, TimeUnit.MILLISECONDS)
            if (!finished) {
                p.destroyForcibly()
                false
            } else {
                val code = runCatching { p.exitValue() }.getOrDefault(-1)
                runCatching { p.inputStream.bufferedReader().use { it.readText() } }
                code == 0
            }
        } catch (_: Throwable) {
            false
        }
    }
}
