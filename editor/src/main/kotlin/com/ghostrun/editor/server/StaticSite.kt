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

    /**
     * [cfgProvider] 每个请求实时调用：网页端「保存并重载」写入新 Key 后，
     * 刷新页面必须立刻拿到新值。传静态 cfg 的话刷新永远还是启动时的旧值。
     */
    fun serve(exchange: HttpExchange, dir: File, cfg: AmapWebConfig, runtimeConfig: File? = null) {
        serve(exchange, dir, { cfg }, runtimeConfig)
    }

    fun serve(
        exchange: HttpExchange,
        dir: File,
        cfgProvider: () -> AmapWebConfig,
        runtimeConfig: File? = null,
    ) {
        if (!LoopbackHttpGuard.isAllowedHost(exchange.requestHeaders.getFirst("Host"))) {
            sendText(exchange, 403, "403 Forbidden")
            return
        }

        exchange.responseHeaders.add("X-Content-Type-Options", "nosniff")
        exchange.responseHeaders.add("X-Frame-Options", "DENY")
        exchange.responseHeaders.add("Referrer-Policy", "strict-origin-when-cross-origin")

        var path = exchange.requestURI.path ?: "/"
        if (path == "/" || path.isEmpty()) path = "/index.html"
        if (path.contains("..") || path.contains('\\')) {
            sendText(exchange, 400, "400 Bad Request")
            return
        }

        val isRuntimeConfig = path == "/config.js"
        if (isRuntimeConfig) {
            val fetchSite = exchange.requestHeaders.getFirst("Sec-Fetch-Site")?.trim()
            if (fetchSite != null && !fetchSite.equals("same-origin", ignoreCase = true)) {
                sendText(exchange, 403, "403 Forbidden")
                return
            }
            val referer = exchange.requestHeaders.getFirst("Referer")?.trim()
            if (!LoopbackHttpGuard.isSameOriginOrLoopbackReferer(referer)) {
                sendText(exchange, 403, "403 Forbidden")
                return
            }
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.responseHeaders.add("Cross-Origin-Resource-Policy", "same-origin")
        }

        val f = if (isRuntimeConfig && runtimeConfig != null && runtimeConfig.isFile) {
            runtimeConfig
        } else {
            val candidate = File(dir, path.trimStart('/'))
            val canonicalRoot = dir.canonicalFile.toPath()
            val canonicalFile = runCatching { candidate.canonicalFile.toPath() }.getOrNull()
            if (canonicalFile == null || !canonicalFile.startsWith(canonicalRoot)) {
                sendText(exchange, 403, "403 Forbidden")
                return
            }
            candidate
        }
        if (!f.exists() || !f.isFile) {
            sendText(exchange, 404, "404 Not Found")
            return
        }

        val bytes = if (f.name == "index.html") {
            val cfg = cfgProvider()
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

    private fun sendText(exchange: HttpExchange, status: Int, text: String) {
        val body = text.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
        exchange.sendResponseHeaders(status, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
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
