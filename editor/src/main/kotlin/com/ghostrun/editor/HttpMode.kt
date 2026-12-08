package com.ghostrun.editor

import com.ghostrun.editor.map.AmapWebConfig
import com.ghostrun.editor.server.EditorApiHandler
import com.ghostrun.editor.server.EditorApiServer
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

/**
 * 纯 HTTP 模式的编辑器入口。
 *
 * 一个进程里同时跑：
 * - 业务 API 服务（127.0.0.1:8787/api）
 * - 静态文件服务（127.0.0.1:8787/，服务 frontend/ 目录）
 *
 * 启动后打开 http://127.0.0.1:8787/ 就能看到完整界面。
 * 这是验证前后端分离架构的最短路径，不依赖 Tauri。
 */
fun main() {
    val rootDir = File(".").absoluteFile.parentFile ?: File(".")
    val frontendDir = File(rootDir, "editor/frontend")
    val dataDir = File(rootDir, "editor/data").apply { mkdirs() }

    println("=== GhostRun 编辑器 (HTTP 模式) ===")
    println("root      = ${rootDir.absolutePath}")
    println("frontend  = ${frontendDir.absolutePath} exists=${frontendDir.exists()}")
    println("data      = ${dataDir.absolutePath}")

    // 读高德 Key（运行时配置优先），注入到 index.html
    val cfg = AmapWebConfig.resolve(rootDir, dataDir)
    println("amap key  = ${if (cfg.isComplete()) "***${cfg.key.takeLast(4)}" else "(未配置)"}")
    if (!cfg.isComplete()) {
        println("警告：未配置 AMAP_WEB_KEY / AMAP_WEB_SECURITY_CODE，地图将不可用")
    }

    // ---- 业务 API ----
    val apiServer = EditorApiServer(port = 8787, handler = EditorApiHandler(dataDir))
    val apiUrl = apiServer.start()
    println("API       = ${apiUrl}api")

    // ---- 静态文件（8788，避开 API 的 8787）----
    val webServer = HttpServer.create(InetSocketAddress("127.0.0.1", 8788), 0)
    webServer.createContext("/") { exchange ->
        serveStatic(exchange, frontendDir, AmapWebConfig.resolve(rootDir, dataDir))
    }
    webServer.start()
    val webUrl = "http://127.0.0.1:8788/"
    println("前端      = $webUrl")
    println()
    println("打开浏览器访问 $webUrl")

    // 前端需要知道 API 地址，通过一个引导文件传递
    val bootstrap = File(frontendDir, "config.js")
    bootstrap.writeText(
        "// 由启动器生成，不要手动编辑\n" +
            "window.__ghostrunApiBase = 'http://127.0.0.1:8787/api';\n",
        Charsets.UTF_8,
    )
    println("已生成 ${bootstrap.absolutePath}")

    println()
    println("按 Ctrl+C 退出")

    // 保持进程存活
    val latch = java.util.concurrent.CountDownLatch(1)
    Runtime.getRuntime().addShutdownHook(Thread {
        println("\n正在关闭…")
        apiServer.close()
        webServer.stop(0)
        latch.countDown()
    })
    latch.await()
}

/** 静态文件服务：index.html 会注入高德 Key。 */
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
        // 注入 Key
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
