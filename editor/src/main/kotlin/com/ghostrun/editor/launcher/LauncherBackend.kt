package com.ghostrun.editor.launcher

import com.ghostrun.editor.map.AmapWebConfig
import com.ghostrun.editor.server.EditorApiHandler
import com.ghostrun.editor.server.EditorApiServer
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URI
import java.nio.charset.StandardCharsets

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
        runCatching { webServer.stop(0) }
    }
}

/**
 * 启动器的后端：定位资源、起服务、写 config.js、拉浏览器。
 *
 * 从原 `Launcher.kt` 抽出来，让 UI（Compose）和无桌面回退（纯控制台）共用同一套逻辑。
 * 只监听 127.0.0.1，不触发防火墙弹窗。
 */
object LauncherBackend {

    const val PREFERRED_API_PORT = 8787
    const val PREFERRED_WEB_PORT = 8788

    /** 起服务；失败抛异常，调用方负责展示。 */
    fun start(log: (String) -> Unit): LauncherServices {
        val home = resolveHome()
        val frontendDir = File(home, "editor/frontend")
        val dataDir = File(home, "editor/data").apply { mkdirs() }

        log("home      = ${home.absolutePath}")
        log("frontend  = ${frontendDir.absolutePath}")
        if (!frontendDir.exists()) {
            throw IllegalStateException("找不到前端目录 ${frontendDir.absolutePath}（可用 -Dghostrun.home 指定根目录）")
        }

        val cfg = AmapWebConfig.fromLocalProperties(home)
        val keyConfigured = cfg.isComplete()
        log("amap key  = " + if (keyConfigured) "***${cfg.key.takeLast(4)}" else "(未配置)")
        if (!keyConfigured) {
            log("警告：未配置 AMAP_WEB_KEY / AMAP_WEB_SECURITY_CODE，地图将不可用")
        }

        val apiPort = findFreePort(PREFERRED_API_PORT)
        val apiServer = EditorApiServer(port = apiPort, handler = EditorApiHandler(dataDir))
        apiServer.start()
        val apiBase = "http://127.0.0.1:$apiPort/api"
        log("API       = $apiBase")

        val webPort = findFreePort(PREFERRED_WEB_PORT, avoid = apiPort)
        val webServer = HttpServer.create(InetSocketAddress("127.0.0.1", webPort), 0)
        webServer.createContext("/") { exchange -> serveStatic(exchange, frontendDir, cfg) }
        webServer.start()
        val webUrl = "http://127.0.0.1:$webPort/"
        log("前端      = $webUrl")

        // 写引导文件：前端据此找到 API 实际端口
        File(frontendDir, "config.js").writeText(
            "// 由启动器生成，不要手动编辑\n" +
                "window.__ghostrunApiBase = '$apiBase';\n",
            Charsets.UTF_8,
        )

        return LauncherServices(
            home = home,
            webUrl = webUrl,
            apiBase = apiBase,
            apiPort = apiPort,
            webPort = webPort,
            keyConfigured = keyConfigured,
            apiServer = apiServer,
            webServer = webServer,
        )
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

    /** 用系统默认浏览器打开 [url]；headless / 不支持 / 失败时返回 false。 */
    fun openBrowser(url: String): Boolean {
        if (url.isBlank()) return false
        return try {
            if (GraphicsEnvironment.isHeadless()) return false
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(url))
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    /** 复制到系统剪贴板；失败返回 false。 */
    fun copyToClipboard(text: String): Boolean {
        if (text.isBlank()) return false
        return try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** 静态文件服务：index.html 注入高德 Key。 */
    private fun serveStatic(exchange: HttpExchange, dir: File, cfg: AmapWebConfig) {
        var path = exchange.requestURI.path
        if (path == "/" || path.isEmpty()) path = "/index.html"
        if (path.contains("..")) {
            exchange.sendResponseHeaders(400, -1)
            exchange.close()
            return
        }

        val f = File(dir, path.trimStart('/'))
        if (!f.exists() || !f.isFile) {
            val body = "404 Not Found: $path".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
            exchange.sendResponseHeaders(404, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
            exchange.close()
            return
        }

        val bytes = if (f.name == "index.html") {
            f.readText(Charsets.UTF_8)
                .replace("__AMAP_KEY__", cfg.key)
                .replace("__AMAP_SEC__", cfg.securityJsCode)
                .toByteArray(StandardCharsets.UTF_8)
        } else {
            f.readBytes()
        }

        exchange.responseHeaders.add("Content-Type", contentType(f.name))
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
        exchange.close()
    }

    private fun contentType(name: String): String = when {
        name.endsWith(".html") -> "text/html; charset=utf-8"
        name.endsWith(".js") -> "application/javascript; charset=utf-8"
        name.endsWith(".css") -> "text/css; charset=utf-8"
        name.endsWith(".json") -> "application/json; charset=utf-8"
        name.endsWith(".png") -> "image/png"
        name.endsWith(".svg") -> "image/svg+xml"
        else -> "application/octet-stream"
    }
}
