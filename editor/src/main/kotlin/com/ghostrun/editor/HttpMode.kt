package com.ghostrun.editor

import com.ghostrun.editor.map.AmapWebConfig
import com.ghostrun.editor.server.EditorApiHandler
import com.ghostrun.editor.server.EditorApiServer
import com.ghostrun.editor.server.LocalToken
import com.ghostrun.editor.server.StaticSite
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress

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
    // 每次请求实时解析：网页端保存新 Key 后刷新必须立刻生效。
    val resolveAmap = { AmapWebConfig.resolve(rootDir, dataDir) }
    val cfg = resolveAmap()
    println("amap key  = ${if (cfg.isComplete()) "***${cfg.key.takeLast(4)}" else "(未配置)"}")
    if (!cfg.isComplete()) {
        println("警告：未配置 AMAP_WEB_KEY / AMAP_WEB_SECURITY_CODE，地图将不可用")
    }

    // ---- 业务 API ----
    val token = LocalToken.random()
    val apiServer = EditorApiServer(
        port = 8787,
        handler = EditorApiHandler(dataDir, resolveAmap),
        token = token,
    )
    val apiUrl = apiServer.start()
    println("API       = ${apiUrl}api")

    // 引导文件放 dataDir（安装目录可能只读），静态服务按 /config.js 优先取它。
    val configFile = File(dataDir, "config.js")
    runCatching {
        configFile.writeText(
            "// 由启动器生成，不要手动编辑\n" +
                "window.__ghostrunApiBase = 'http://127.0.0.1:8787/api';\n" +
                "window.__ghostrunToken = '$token';\n",
            Charsets.UTF_8,
        )
    }

    // ---- 静态文件（8788，避开 API 的 8787）----
    val webServer = HttpServer.create(InetSocketAddress("127.0.0.1", 8788), 0)
    webServer.createContext("/") { exchange ->
        StaticSite.serve(exchange, frontendDir, resolveAmap, configFile)
    }
    webServer.start()
    val webUrl = "http://127.0.0.1:8788/"
    println("前端      = $webUrl")
    println()
    println("打开浏览器访问 $webUrl")
    println("已生成 ${configFile.absolutePath}")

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

