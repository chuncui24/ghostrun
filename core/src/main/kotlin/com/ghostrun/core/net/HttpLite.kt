package com.ghostrun.core.net

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.SSLSocketFactory

/**
 * 一次性读完的 HTTP 响应。
 *
 * @param headers 键统一转小写，取值用 [header]。
 */
class HttpLiteResponse(
    val code: Int,
    val reason: String,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    val isSuccessful: Boolean get() = code in 200..299

    /** 响应体按 UTF-8 解码。 */
    val text: String get() = body.toString(Charsets.UTF_8)

    fun header(name: String): String? = headers[name.lowercase()]

    override fun toString(): String = "HttpLiteResponse(code=$code, bytes=${body.size})"
}

/**
 * 极简 HTTP/1.1 客户端（阻塞），只为 WebDAV 存在。
 *
 * 为什么不用 `HttpURLConnection`：JDK 实现对方法名有白名单，`PROPFIND` / `MKCOL`
 * 会抛 `ProtocolException: Invalid HTTP method`；而 `:core` 是纯 JVM 模块、测试也跑在 JVM 上，
 * 不能只在 Android 上绕过去。这里直接走 Socket，方法名不受限，Android / JVM 行为一致，
 * 也不给 app 增加任何新依赖（app/build.gradle.kts 与 libs.versions.toml 是公共文件，不动）。
 *
 * 约束：
 * - 每次请求都带 `Connection: close`，读完响应即关闭连接（不做连接池，WebDAV 请求量很小）。
 * - 不发 `Accept-Encoding`，因此不需要解 gzip。
 * - 不自动跟随重定向：集合地址一律由调用方补尾斜杠（见 [WebDavClient]），
 *   3xx 直接当失败处理，避免 PROPFIND 被降级成 GET。
 */
object HttpLite {

    const val DEFAULT_CONNECT_TIMEOUT_MS = 10_000
    const val DEFAULT_READ_TIMEOUT_MS = 30_000

    /** 响应体上限：PROPFIND 目录列表可能很大，但也不该无上限读进内存。 */
    const val DEFAULT_MAX_BODY_BYTES = 8L * 1024 * 1024

    private const val CRLF = "\r\n"
    private const val MAX_LINE_BYTES = 16 * 1024

    fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        maxBodyBytes: Long = DEFAULT_MAX_BODY_BYTES,
    ): HttpLiteResponse {
        val uri = runCatching { URI(url) }.getOrElse { throw IOException("地址无法解析: $url") }
        val scheme = uri.scheme?.lowercase() ?: throw IOException("地址缺少协议（需要 http:// 或 https://）: $url")
        if (scheme != "http" && scheme != "https") throw IOException("不支持的协议: $scheme")
        val host = uri.host ?: throw IOException("地址缺少主机名: $url")
        val port = when {
            uri.port > 0 -> uri.port
            scheme == "https" -> 443
            else -> 80
        }
        val target = buildString {
            val path = uri.rawPath ?: ""
            append(if (path.isEmpty()) "/" else path)
            uri.rawQuery?.let { append('?').append(it) }
        }

        val raw = Socket()
        raw.connect(InetSocketAddress(host, port), connectTimeoutMs)
        raw.soTimeout = readTimeoutMs
        val socket: Socket = if (scheme == "https") {
            // getDefault() 的静态返回类型是 SocketFactory，叠 TLS 需要 SSLSocketFactory 的重载
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            factory.createSocket(raw, host, port, true).also { it.soTimeout = readTimeoutMs }
        } else {
            raw
        }

        socket.use { s ->
            val out = s.getOutputStream()
            val head = StringBuilder()
            head.append(method).append(' ').append(target).append(" HTTP/1.1").append(CRLF)
            head.append("Host: ").append(host)
            if (port != 80 && port != 443) head.append(':').append(port)
            head.append(CRLF)
            head.append("Connection: close").append(CRLF)
            head.append("Accept-Encoding: identity").append(CRLF)
            head.append("User-Agent: GhostRun-LogSync/1").append(CRLF)
            val lowered = headers.keys.map { it.lowercase() }.toSet()
            if (body != null && "content-length" !in lowered) {
                head.append("Content-Length: ").append(body.size).append(CRLF)
            }
            for ((key, value) in headers) {
                head.append(key).append(": ").append(value).append(CRLF)
            }
            head.append(CRLF)
            out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
            if (body != null && body.isNotEmpty()) out.write(body)
            out.flush()

            val input = BufferedInputStream(s.getInputStream())
            val statusLine = readLine(input) ?: throw IOException("服务器没有返回状态行")
            val parts = statusLine.split(' ', limit = 3)
            if (parts.size < 2 || !parts[0].startsWith("HTTP/")) {
                throw IOException("状态行无法解析: $statusLine")
            }
            val code = parts[1].toIntOrNull() ?: throw IOException("状态码无法解析: $statusLine")
            val reason = if (parts.size > 2) parts[2] else ""

            val responseHeaders = LinkedHashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx <= 0) continue
                responseHeaders[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }

            val bytes = when {
                code == 204 || code == 304 -> ByteArray(0)
                responseHeaders["transfer-encoding"]?.lowercase()?.contains("chunked") == true ->
                    readChunked(input, maxBodyBytes)
                else -> {
                    val length = responseHeaders["content-length"]?.trim()?.toLongOrNull()
                    if (length != null) {
                        if (length > maxBodyBytes) throw IOException("响应体超过上限: $length > $maxBodyBytes")
                        readExactly(input, length)
                    } else {
                        readUntilEof(input, maxBodyBytes)
                    }
                }
            }
            return HttpLiteResponse(code, reason, responseHeaders, bytes)
        }
    }

    /** 读一行（不含 CRLF）；流结束返回 null。 */
    private fun readLine(input: InputStream): String? {
        val buffer = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) return if (buffer.size() == 0) null else buffer.toString("ISO-8859-1")
            if (b == '\n'.code) {
                val text = buffer.toString("ISO-8859-1")
                return if (text.endsWith("\r")) text.dropLast(1) else text
            }
            buffer.write(b)
            if (buffer.size() > MAX_LINE_BYTES) throw IOException("响应头行过长")
        }
    }

    private fun readExactly(input: InputStream, length: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var remaining = length
        while (remaining > 0) {
            val want = minOf(buffer.size.toLong(), remaining).toInt()
            val n = input.read(buffer, 0, want)
            if (n == -1) throw IOException("响应体不完整：还差 $remaining 字节")
            out.write(buffer, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun readUntilEof(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n == -1) break
            out.write(buffer, 0, n)
            if (out.size() >= maxBytes) break
        }
        return out.toByteArray()
    }

    private fun readChunked(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readLine(input) ?: break
            val size = sizeLine.substringBefore(';').trim().toIntOrNull(16)
                ?: throw IOException("分块长度无法解析: $sizeLine")
            if (size == 0) {
                // 尾部头：读到空行为止
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                }
                break
            }
            out.write(readExactly(input, size.toLong()))
            readLine(input) // 块尾 CRLF
            if (out.size() >= maxBytes) break
        }
        return out.toByteArray()
    }
}
