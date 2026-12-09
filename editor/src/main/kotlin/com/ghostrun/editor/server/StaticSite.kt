package com.ghostrun.editor.server

import com.ghostrun.editor.map.AmapWebConfig
import com.sun.net.httpserver.HttpExchange
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * 前端静态站点。GUI 启动器与纯 HTTP 模式共用这一份实现。
 *
 * 之前 LauncherBackend 与 HttpMode 各写了一份 serveStatic，改一处忘另一处
 * 就会行为漂移；这里收敛成一份。
 *
 * `config.js` 是启动器每次启动生成的运行期文件（API 端口 + 写操作令牌），
 * 安装目录可能只读，所以存在 dataDir，请求 /config.js 时优先从那里取。
 */
object StaticSite {

    fun serve(exchange: HttpExchange, dir: File, cfg: AmapWebConfig, runtimeConfig: File? = null) {
        var path = exchange.requestURI.path
        if (path == "/" || path.isEmpty()) path = "/index.html"
        if (path.contains("..")) {
            exchange.sendResponseHeaders(400, -1)
            exchange.close()
            return
        }

        val f = if (path == "/config.js" && runtimeConfig != null && runtimeConfig.isFile) {
            runtimeConfig
        } else {
            File(dir, path.trimStart('/'))
        }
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
                .replace("__AMAP_KEY__", cfg.safeKey)
                .replace("__AMAP_SEC__", cfg.safeSecurityJsCode)
                .toByteArray(StandardCharsets.UTF_8)
        } else {
            f.readBytes()
        }

        exchange.responseHeaders.add("Content-Type", contentType(f.name))
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
        exchange.close()
    }

    fun contentType(name: String): String = when {
        name.endsWith(".html") -> "text/html; charset=utf-8"
        name.endsWith(".js") -> "application/javascript; charset=utf-8"
        name.endsWith(".css") -> "text/css; charset=utf-8"
        name.endsWith(".json") -> "application/json; charset=utf-8"
        name.endsWith(".png") -> "image/png"
        name.endsWith(".svg") -> "image/svg+xml"
        else -> "application/octet-stream"
    }
}

/** 每次启动生成的一次性令牌：阻止本机其它进程直接改路线库。 */
object LocalToken {
    fun random(): String {
        val bytes = ByteArray(24)
        java.security.SecureRandom().nextBytes(bytes)
        return buildString { for (b in bytes) append("%02x".format(b)) }
    }
}
