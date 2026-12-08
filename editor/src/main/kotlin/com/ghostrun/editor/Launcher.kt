package com.ghostrun.editor

import com.ghostrun.editor.map.AmapWebConfig
import com.ghostrun.editor.server.EditorApiHandler
import com.ghostrun.editor.server.EditorApiServer
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch

/**
 * 通用启动器（VentoyPlugson 式）：起本地 HTTP（API + 静态前端）→ 拉起系统默认浏览器。
 *
 * 与 [HttpMode] 的区别：
 * - 端口自适应：8787/8788 被占用时自动找空闲端口，不写死；
 * - 把实际 API 端口写进 frontend/config.js；
 * - 用 java.awt.Desktop 自动打开浏览器，headless / 失败时降级为仅打印 URL；
 * - 资源目录定位支持 `-Dghostrun.home=...`（jpackage app-image 用），回退到项目根。
 *
 * 这是 PR2 的入口，打包 exe 时 mainClass 指向它（LauncherKt）。
 */
fun main() {
    val home = resolveHome()
    val frontendDir = File(home, "editor/frontend")
    val dataDir = File(home, "editor/data").apply { mkdirs() }

    println("=== GhostRun 编辑器 ===")
    println("home      = ${home.absolutePath}")
    println("frontend  = ${frontendDir.absolutePath} exists=${frontendDir.exists()}")
    println("data      = ${dataDir.absolutePath}")

    if (!frontendDir.exists()) {
        System.err.println("ERROR: 找不到前端目录 ${frontendDir.absolutePath}")
        System.err.println("      请确保在项目根目录运行，或用 -Dghostrun.home 指定根目录。")
        return
    }

    // 读高德 Key（运行时配置优先）
    val cfg = AmapWebConfig.resolve(home, dataDir)
    println("amap key  = ${if (cfg.isComplete()) "***${cfg.key.takeLast(4)}" else "(未配置)"}")
    if (!cfg.isComplete()) {
        println("警告：未配置 AMAP_WEB_KEY / AMAP_WEB_SECURITY_CODE，地图将不可用")
    }

    // ---- 业务 API：端口自适应（8787 起找空闲）----
    val apiPort = findFreePort(8787)
    val apiServer = EditorApiServer(port = apiPort, handler = EditorApiHandler(dataDir))
    apiServer.start()
    val apiBase = "http://127.0.0.1:$apiPort/api"
    println("API       = $apiBase")

    // ---- 静态前端：端口自适应（8788 起找空闲）----
    val webPort = findFreePort(8788, avoid = apiPort)
    val webServer = HttpServer.create(InetSocketAddress("127.0.0.1", webPort), 0)
    webServer.createContext("/") { exchange ->
        serveStatic(exchange, frontendDir, AmapWebConfig.resolve(home, dataDir))
    }
    webServer.start()
    val webUrl = "http://127.0.0.1:$webPort/"
    println("前端      = $webUrl")

    // 写引导文件：前端据此找到 API 实际端口
    val bootstrap = File(frontendDir, "config.js")
    bootstrap.writeText(
        "// 由启动器生成，不要手动编辑\n" +
            "window.__ghostrunApiBase = '$apiBase';\n",
        Charsets.UTF_8,
    )

    openBrowser(webUrl)

    println()
    println("打开浏览器访问 $webUrl（如未自动打开，请手动复制）")
    println("按 Ctrl+C 退出")

    val latch = CountDownLatch(1)
    Runtime.getRuntime().addShutdownHook(Thread {
        println("\n正在关闭…")
        try { apiServer.close() } catch (_: Throwable) {}
        try { webServer.stop(0) } catch (_: Throwable) {}
        latch.countDown()
    })
    latch.await()
}

/** 定位资源根目录：优先 -Dghostrun.home，其次从工作目录向上找含 editor/frontend 的根。 */
private fun resolveHome(): File {
    System.getProperty("ghostrun.home")?.takeIf { it.isNotBlank() }?.let { return File(it).absoluteFile }

    // 从当前工作目录逐级向上找含 editor/frontend 的项目根
    var dir: File? = File(".").absoluteFile
    while (dir != null) {
        if (File(dir, "editor/frontend").isDirectory) return dir
        dir = dir.parentFile
    }
    // 回退：沿用 HttpMode 的旧语义（工作目录的父目录）
    return File(".").absoluteFile.parentFile ?: File(".")
}

/** 从 [preferred] 起找一个可绑定的本地端口；找到返回，找不到抛异常。 */
private fun findFreePort(preferred: Int, avoid: Int = -1): Int {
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
    // 全被占则交给系统分配
    ServerSocket(0).use { return it.localPort }
}

/** 用系统默认浏览器打开 [url]；headless / 不支持 / 失败时降级为仅打印。 */
private fun openBrowser(url: String) {
    try {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            println("(headless 环境，跳过自动打开浏览器)")
            return
        }
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
            println("已在默认浏览器打开")
        } else {
            println("(当前环境不支持自动打开浏览器，请手动访问 $url)")
        }
    } catch (t: Throwable) {
        println("(自动打开浏览器失败：${t.message ?: t.javaClass.simpleName}，请手动访问 $url)")
    }
}

/** 静态文件服务：index.html 注入高德 Key。 */
private fun serveStatic(exchange: HttpExchange, dir: File, cfg: AmapWebConfig) {
    var path = exchange.requestURI.path
    if (path == "/" || path.isEmpty()) path = "/index.html"
    if (path.contains("..")) {
        exchange.sendResponseHeaders(400, -1); exchange.close(); return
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
