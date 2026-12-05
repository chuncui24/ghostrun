package com.ghostrun.editor.map

import com.sun.net.httpserver.HttpServer
import java.io.Closeable
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

/**
 * 本地 HTTP 服务器，用来服务地图页面。
 *
 * 为什么需要它：JavaFX WebView 的 `loadContent()` 加载的是内存页面，
 * WebKit 出于安全考虑**不允许这种页面加载外部 `<script src>`**，
 * 导致高德 loader.js 根本不执行（AMap 全局对象永远是 undefined）。
 *
 * 用真实的 `http://127.0.0.1:port/` URL 就没有这个限制。
 * 端口用 0 让系统分配，避免冲突。
 */
class MapHttpServer(private val html: String) : Closeable {

    private var server: HttpServer? = null

    /** 启动服务，返回页面 URL。 */
    fun start(): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { exchange ->
            val bytes = html.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        s.start()
        server = s
        val port = s.address.port
        return "http://127.0.0.1:$port/"
    }

    override fun close() {
        try {
            server?.stop(0)
        } catch (_: Throwable) {
        }
        server = null
    }
}
