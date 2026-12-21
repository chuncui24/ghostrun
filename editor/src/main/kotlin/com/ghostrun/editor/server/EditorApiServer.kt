package com.ghostrun.editor.server

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.Closeable
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

/**
 * 本地 HTTP 服务，给 Tauri 前端提供数据。
 *
 * 为什么用 HTTP 而不是 stdio 管道：
 * - 前端代码用标准 fetch，换壳（Tauri/Electron/浏览器）都不用改
 * - 调试方便，curl 就能测
 * - 以后想换 stdio，只改前端一个 base URL
 *
 * 只监听 127.0.0.1，不暴露到局域网。
 */
class EditorApiServer(
    private val host: String = "127.0.0.1",
    private val port: Int = 8787,
    private val handler: ApiHandler,
    /** 写操作令牌；null = 不校验（仅本地调试/测试用）。 */
    private val token: String? = null,
) : Closeable {

    private var server: HttpServer? = null

    /** 请求处理线程池；close() 里必须一起关，否则每次重启泄漏 4 条非守护线程。 */
    private var executor: java.util.concurrent.ExecutorService? = null

    /** 启动，返回实际监听的 URL。 */
    fun start(): String {
        val s = HttpServer.create(InetSocketAddress(host, port), 0)
        // 用固定线程池，避免每次请求新建线程。必须显式 daemon：默认线程是非守护的，
        // close() 忘了关就会让 JVM 退不出去（每次重启泄漏 4 条）。
        s.executor = Executors.newFixedThreadPool(4) { runnable ->
            Thread(runnable, "ghostrun-editor-api").apply { isDaemon = true }
        }.also { executor = it }

        s.createContext("/api/") { exchange -> dispatch(exchange) }
        s.createContext("/") { exchange ->
            if (!LoopbackHttpGuard.isAllowedHost(exchange.requestHeaders.getFirst("Host"))) {
                respond(exchange, 403, """{"error":"host not allowed"}""")
                exchange.close()
                return@createContext
            }
            // 未匹配的路径返回 404。path 必须走 jsonEscape：requestURI.path 是解码后的，
            // 含 " / \ / 换行 时直接拼进 JSON 会产出非法 JSON 甚至注入字段。
            respond(
                exchange,
                404,
                """{"error":"not found","path":${jsonEscape(exchange.requestURI.path)}}""",
            )
            exchange.close()
        }

        s.start()
        server = s
        val actual = s.address.port
        return "http://$host:$actual/"
    }

    private fun dispatch(exchange: HttpExchange) {
        try {
            if (!LoopbackHttpGuard.isAllowedHost(exchange.requestHeaders.getFirst("Host"))) {
                respond(exchange, 403, """{"error":"host not allowed"}""")
                return
            }

            val origin = exchange.requestHeaders.getFirst("Origin")
            if (!LoopbackHttpGuard.isAllowedOrigin(origin)) {
                respond(exchange, 403, """{"error":"origin not allowed"}""")
                return
            }
            // CORS：只回显被允许的 Origin，并带 Vary: Origin 防止缓存串味。
            if (origin != null) {
                exchange.responseHeaders.add("Access-Control-Allow-Origin", origin)
                exchange.responseHeaders.add("Vary", "Origin")
            }
            exchange.responseHeaders.add("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
            // 前端每个请求都带 X-GhostRun-Token，跨端口取 API 时浏览器会先发预检；
            // 这里不放行这个头，预检就会失败、前端所有请求都变成 Failed to fetch。
            exchange.responseHeaders.add("Access-Control-Allow-Headers", "Content-Type, X-GhostRun-Token")

            if (exchange.requestMethod.equals("OPTIONS", ignoreCase = true)) {
                exchange.responseHeaders.add("X-Content-Type-Options", "nosniff")
                exchange.responseHeaders.add("Cache-Control", "no-store")
                exchange.sendResponseHeaders(204, -1)
                exchange.close()
                return
            }

            val apiPath = exchange.requestURI.path.removePrefix("/api/")
            val apiQuery = exchange.requestURI.rawQuery
            val path = if (apiQuery.isNullOrBlank()) apiPath else "$apiPath?$apiQuery"
            val method = exchange.requestMethod.uppercase()

            // 除 /api/health 外，所有 API（含 GET 读取与导出）均校验一次性令牌，
            // 避免同源外页面、本地其它进程或跨站请求直接读取路线库/配置。
            val isHealthProbe = method == "GET" && path == "health"
            if (token != null && !isHealthProbe) {
                // 常量时间比较：普通 != 会随匹配前缀长度提前返回，
                // 本机其它进程可以靠响应时间逐字节试探令牌。
                val given = exchange.requestHeaders.getFirst(TOKEN_HEADER)
                if (given == null || !java.security.MessageDigest.isEqual(
                        given.toByteArray(StandardCharsets.UTF_8),
                        token.toByteArray(StandardCharsets.UTF_8),
                    )
                ) {
                    respond(exchange, 403, """{"error":"invalid token"}""")
                    return
                }
            }

            val body = readBodyLimited(exchange.requestBody, MAX_BODY_BYTES)

            val result = handler.handle(method, path, body)
            respond(exchange, result.status, result.body, result.headers)
        } catch (_: BodyTooLargeException) {
            respond(exchange, 413, """{"error":"request body too large"}""")
        } catch (t: Throwable) {
            val msg = t.message ?: t.javaClass.simpleName
            respond(exchange, 500, """{"error":${jsonEscape(msg)}}""")
        } finally {
            exchange.close()
        }
    }

    private fun respond(exchange: HttpExchange, status: Int, body: String) {
        respond(exchange, status, body, emptyMap())
    }

    /** 带自定义响应头的版本：下载类接口用它设置 Content-Type / Content-Disposition。 */
    private fun respond(exchange: HttpExchange, status: Int, body: String, headers: Map<String, String>) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val hasContentType = headers.keys.any { it.equals("Content-Type", ignoreCase = true) }
        if (!hasContentType) {
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        }
        exchange.responseHeaders.add("X-Content-Type-Options", "nosniff")
        exchange.responseHeaders.add("Cache-Control", "no-store")
        for ((k, v) in headers) exchange.responseHeaders.add(k, v)
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    override fun close() {
        try {
            // stop(0) 会立刻掐断在途请求：正在落盘的保存被中断，叠加非原子写就可能
            // 留下半截 JSON（读侧会把它当成「路线不存在」）。给 1 秒让在途请求收尾。
            server?.stop(1)
        } catch (_: Throwable) {
        }
        server = null
        runCatching { executor?.shutdownNow() }
        executor = null
    }

    /** 有上限地读请求体：readBytes() 无上限，本机进程一个超大 POST 就能把内存打满。 */
    private fun readBodyLimited(input: java.io.InputStream, limit: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw BodyTooLargeException()
            out.write(buf, 0, n)
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private class BodyTooLargeException : RuntimeException()

    companion object {
        const val TOKEN_HEADER = "X-GhostRun-Token"

        /**
         * 单请求体上限 16MiB。
         *
         * 前端宣称支持 10MB GPX/TCX 导入（app.js 的 IMPORT_MAX_BYTES），但导入走
         * JSON 封装（{fileName, content}），XML 里的引号 / 反斜杠 / 控制字符都要转义，
         * 实际请求体通常比原文件大 1.1~1.5 倍。原先 8MiB 的上限会让 8~10MB 的
         * 合法文件直接被 413 拒掉，与前端提示自相矛盾。
         */
        private const val MAX_BODY_BYTES = 16 * 1024 * 1024

        fun jsonEscape(s: String): String {
            val sb = StringBuilder(s.length + 8)
            sb.append('"')
            for (c in s) {
                when (c) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    '<' -> sb.append("\\u003c")
                    '>' -> sb.append("\\u003e")
                    '&' -> sb.append("\\u0026")
                    else -> if (c.code < 0x20) sb.append("\\u%04x".format(c.code)) else sb.append(c)
                }
            }
            sb.append('"')
            return sb.toString()
        }
    }
}

/** 一次请求的处理结果。headers 用于下载类接口（Content-Type / Content-Disposition）。 */
data class ApiResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
) {
    companion object {
        fun ok(body: String) = ApiResponse(200, body)
        fun created(body: String) = ApiResponse(201, body)

        /** 作为文件下载返回：设置 Content-Type 与 attachment 文件名。 */
        fun download(body: String, fileName: String, contentType: String = "application/json; charset=utf-8") =
            ApiResponse(
                status = 200,
                body = body,
                headers = mapOf(
                    "Content-Type" to contentType,
                    "Content-Disposition" to "attachment; filename=\"$fileName\"",
                ),
            )
        fun badRequest(msg: String) = ApiResponse(400, """{"error":${EditorApiServer.jsonEscape(msg)}}""")
        fun notFound(msg: String) = ApiResponse(404, """{"error":${EditorApiServer.jsonEscape(msg)}}""")
        fun error(msg: String) = ApiResponse(500, """{"error":${EditorApiServer.jsonEscape(msg)}}""")
    }
}

/** 业务处理器接口，方便测试时替换。 */
fun interface ApiHandler {
    fun handle(method: String, path: String, body: String): ApiResponse
}
