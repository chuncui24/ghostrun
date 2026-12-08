package com.ghostrun.core.net

import java.io.IOException
import java.util.Base64

/**
 * WebDAV 连接配置。
 *
 * [remotePath] 是相对 [serverUrl] 的目录；空串表示直接放服务器根目录。
 */
data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remotePath: String = DEFAULT_REMOTE_PATH,
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    companion object {
        const val DEFAULT_REMOTE_PATH = "GhostRun/logs"
    }
}

/** 远端目录里的一个文件。 */
data class RemoteFile(
    val name: String,
    val size: Long,
    val lastModified: String,
)

/** 一次 WebDAV 操作的结果：成功带一句可展示的说明，失败带原因。 */
sealed class WebDavResult {
    data class Ok(val message: String) : WebDavResult()
    data class Fail(val message: String) : WebDavResult()
}

/** 传输层抽象：默认走 [HttpLite]，测试里换成假实现或本地 HTTP 服务。 */
fun interface WebDavTransport {
    fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
    ): HttpLiteResponse
}

object SocketWebDavTransport : WebDavTransport {
    override fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
    ): HttpLiteResponse = HttpLite.request(method, url, headers, body)
}

/**
 * WebDAV 客户端（阻塞；调用方负责放到 IO 线程）。
 *
 * 做法对齐 NexioSchedule 的 `WebDavManager`（core/.../data/backup/ScheduleBackup.kt）：
 * - 集合地址**必须补尾斜杠**，否则服务端 301 会把 `PROPFIND` 降级成 `GET`，列表解析成空；
 * - `PROPFIND` 显式声明 prop，避免部分 NAS 直接 400；
 * - 响应体必须是 multistatus，HTML 目录页说明请求被重定向成了 GET；
 * - `MKCOL` 不递归，父目录缺失会 409，所以逐级建目录；405 视为「已存在」；
 * - 目录建不出来**不算致命**：部分网盘禁 MKCOL 但允许 PUT，照样写一次再判成败。
 */
class WebDavClient(
    val config: WebDavConfig,
    private val transport: WebDavTransport = SocketWebDavTransport,
    /** MKCOL 重试退避基数（毫秒）；测试里传 0 免得真等。 */
    private val retryDelayMs: Long = 1_000L,
) {

    /** 远端目录的完整 URL（逐段百分号编码，中文目录名可用）。 */
    fun dirUrl(): String = resolveWebDavDirUrl(config.serverUrl, config.remotePath)

    private fun fileUrl(name: String): String = dirUrl().trimEnd('/') + "/" + encodePathSegment(name)

    private fun authHeaders(extra: Map<String, String> = emptyMap()): Map<String, String> =
        mapOf("Authorization" to basicAuthHeader(config.username, config.password)) + extra

    private fun propfind(url: String, depth: String): HttpLiteResponse = transport.request(
        method = "PROPFIND",
        url = collectionUrl(url),
        headers = authHeaders(mapOf("Depth" to depth)),
        body = PROPFIND_BODY.toByteArray(Charsets.UTF_8),
    )

    // ── 连接测试 ────────────────────────────────────────────────────────────

    /** 探测远端目录本身；路径填错时立刻报错，而不是等到上传时。 */
    fun testConnection(): WebDavResult {
        if (!config.isConfigured) return WebDavResult.Fail("请先填写服务器地址、用户名与密码")
        return try {
            val dir = dirUrl()
            val response = propfind(dir, depth = "0")
            when {
                response.isSuccessful && !isDavMultistatus(response.text) ->
                    WebDavResult.Fail("服务器返回的不是 WebDAV 响应，请确认地址指向 WebDAV 目录")
                response.isSuccessful -> WebDavResult.Ok("连接成功")
                response.code == 401 -> WebDavResult.Fail("认证失败，请检查用户名和密码")
                response.code == 403 -> WebDavResult.Fail("无访问权限，请检查账号权限或远端路径")
                // 路径留空（= 直接放根目录）时两者是同一个 URL，没必要再探一次
                response.code == 404 && collectionUrl(dir) == collectionUrl(config.serverUrl) ->
                    WebDavResult.Ok("连接成功（目录将自动创建）")
                response.code == 404 -> {
                    // 再探根目录，区分「路径未建」与「地址错误」
                    val root = propfind(config.serverUrl, depth = "0")
                    when {
                        root.isSuccessful || root.code == 404 || root.code == 405 ->
                            WebDavResult.Ok("连接成功（目录将自动创建）")
                        root.code == 401 -> WebDavResult.Fail("认证失败，请检查用户名和密码")
                        else -> WebDavResult.Fail("服务器返回: ${root.code}")
                    }
                }
                else -> WebDavResult.Fail("服务器返回: ${response.code}")
            }
        } catch (e: Exception) {
            WebDavResult.Fail("连接失败: ${e.message}")
        }
    }

    // ── 目录 ───────────────────────────────────────────────────────────────

    private fun dirExists(url: String): Boolean = propfind(url, depth = "0").isSuccessful

    /** @return 是否成功；405 = 已存在（WebDAV 规范要求 MKCOL 对已存在资源返回 405）。 */
    private fun mkcol(url: String, retries: Int = 2): Boolean {
        var lastCode = -1
        for (attempt in 0..retries) {
            if (attempt > 0 && retryDelayMs > 0) Thread.sleep(retryDelayMs * attempt)
            val response = transport.request(
                method = "MKCOL",
                // 集合地址带尾斜杠，避免服务端 301 后把 MKCOL 改写成别的请求
                url = collectionUrl(url),
                headers = authHeaders(),
                body = null,
            )
            if (response.isSuccessful || response.code == 405) return true
            lastCode = response.code
        }
        lastMkcolCode = lastCode
        return false
    }

    /** 最近一次 MKCOL 失败的状态码（诊断用，成功路径不写）。 */
    var lastMkcolCode: Int = -1
        private set

    /**
     * 逐级确保远端目录存在。
     * @return 是否存在；false 非致命，调用方仍应尝试写入。
     */
    fun ensureRemoteDir(): Boolean {
        for (url in remoteUrlChain()) {
            if (dirExists(url)) continue
            if (mkcol(url)) continue
            return false
        }
        return true
    }

    /** [WebDavConfig.serverUrl] 及其下每一级子目录的 URL，由浅到深。 */
    private fun remoteUrlChain(): List<String> {
        val base = config.serverUrl.trim().trimEnd('/')
        val segments = normalizeRemotePath(config.remotePath).split('/').filter { it.isNotEmpty() }
        val chain = ArrayList<String>(segments.size + 1)
        var current = base
        chain.add(current)
        for (segment in segments) {
            current = "$current/${encodePathSegment(segment)}"
            chain.add(current)
        }
        return chain
    }

    // ── 上传 / 列表 / 删除 ─────────────────────────────────────────────────

    fun upload(
        name: String,
        bytes: ByteArray,
        contentType: String = "application/octet-stream",
    ): WebDavResult {
        if (!config.isConfigured) return WebDavResult.Fail("请先填写服务器地址、用户名与密码")
        return try {
            // 目录建不出来不算致命：部分网盘禁 MKCOL 但允许直接 PUT。
            val dirReady = ensureRemoteDir()
            val response = transport.request(
                method = "PUT",
                url = fileUrl(name),
                headers = authHeaders(mapOf("Content-Type" to contentType)),
                body = bytes,
            )
            if (response.isSuccessful) {
                WebDavResult.Ok("已上传 $name（${bytes.size} 字节）")
            } else {
                WebDavResult.Fail(
                    "上传失败: ${response.code}" +
                        if (dirReady) "" else "，请确认远端路径存在且有写入权限",
                )
            }
        } catch (e: Exception) {
            WebDavResult.Fail("上传异常: ${e.message}")
        }
    }

    /** 列出远端目录里的文件；失败保留原因，供 UI 区分「空目录」与「请求/认证失败」。 */
    fun list(): Result<List<RemoteFile>> = try {
        val response = propfind(dirUrl(), depth = "1")
        when {
            !response.isSuccessful -> Result.failure(IOException("服务器返回: ${response.code}"))
            !isDavMultistatus(response.text) ->
                Result.failure(IOException("服务器返回的不是 WebDAV 响应，请确认地址指向 WebDAV 目录"))
            else -> Result.success(parseMultistatus(response.text))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** 删除远端文件；404 视为已删除。 */
    fun delete(name: String): WebDavResult = try {
        val response = transport.request("DELETE", fileUrl(name), authHeaders(), null)
        when {
            response.isSuccessful || response.code == 404 -> WebDavResult.Ok("已删除 $name")
            else -> WebDavResult.Fail("删除失败: ${response.code}")
        }
    } catch (e: Exception) {
        WebDavResult.Fail("删除异常: ${e.message}")
    }

    companion object {
        /** 标准 PROPFIND 请求体：显式声明 prop，避免部分 NAS 返回 400。 */
        private val PROPFIND_BODY = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:displayname/>
                <d:resourcetype/>
                <d:getcontentlength/>
                <d:getlastmodified/>
              </d:prop>
            </d:propfind>
        """.trimIndent()

        private val RESPONSE_REGEX = Regex(
            """<(?:[A-Za-z_][\w.-]*:)?response\b[^>]*>(.*?)</(?:[A-Za-z_][\w.-]*:)?response\s*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )

        /** 提取 `<...:href>` 文本：命名空间前缀不限于 d，多种前缀都出现过。 */
        private val HREF_REGEX = Regex(
            """<(?:[A-Za-z_][\w.-]*:)?href\b[^>]*>\s*([^<]+?)\s*</(?:[A-Za-z_][\w.-]*:)?href\s*>""",
            RegexOption.IGNORE_CASE,
        )

        private val CONTENT_LENGTH_REGEX = Regex(
            """<(?:[A-Za-z_][\w.-]*:)?getcontentlength\b[^>]*>\s*([^<]*?)\s*</""",
            RegexOption.IGNORE_CASE,
        )

        private val LAST_MODIFIED_REGEX = Regex(
            """<(?:[A-Za-z_][\w.-]*:)?getlastmodified\b[^>]*>\s*([^<]*?)\s*</""",
            RegexOption.IGNORE_CASE,
        )

        /** PROPFIND 的响应体必须是 multistatus（HTML 目录页说明请求被重定向成了 GET）。 */
        internal fun isDavMultistatus(body: String): Boolean =
            body.isBlank() || body.contains("multistatus", ignoreCase = true)

        /** 解析 multistatus：只收文件（href 不以 `/` 结尾），集合自身跳过。 */
        internal fun parseMultistatus(body: String): List<RemoteFile> {
            val files = mutableListOf<RemoteFile>()
            for (match in RESPONSE_REGEX.findAll(body)) {
                val block = match.groupValues[1]
                val href = HREF_REGEX.find(block)?.groupValues?.get(1) ?: continue
                val rawName = href.substringBefore('?').substringAfterLast('/')
                // 集合自身：href 以 / 结尾，末段为空
                if (rawName.isEmpty()) continue
                val name = percentDecode(rawName)
                val size = CONTENT_LENGTH_REGEX.find(block)?.groupValues?.get(1)?.trim()?.toLongOrNull() ?: 0L
                val modified = LAST_MODIFIED_REGEX.find(block)?.groupValues?.get(1)?.trim().orEmpty()
                files.add(RemoteFile(name, size, modified))
            }
            return files
        }
    }
}

// ── 纯函数：URL / 认证 ─────────────────────────────────────────────────────

/** Basic 认证头：`Basic ` + base64("user:pass")。 */
fun basicAuthHeader(username: String, password: String): String =
    "Basic " + Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))

/**
 * 归一化远端路径：去首尾斜杠、合并重复斜杠、剥掉误粘贴的完整 URL。
 * 空串是合法值（服务器根目录）。
 */
fun normalizeRemotePath(raw: String): String {
    var value = raw.trim()
    val lower = value.lowercase()
    for (scheme in arrayOf("https://", "http://")) {
        if (lower.startsWith(scheme)) {
            // 用户整段 WebDAV 地址粘进来了 → 只留路径部分
            value = value.substring(scheme.length).substringAfter('/', "")
            break
        }
    }
    return value.split('/').filter { it.isNotBlank() }.joinToString("/") { it.trim() }
}

/** 把服务器地址与远端路径拼成目录 URL：路径逐段百分号编码，中文目录名可用。 */
fun resolveWebDavDirUrl(serverUrl: String, remotePath: String): String {
    val base = serverUrl.trim().trimEnd('/')
    val segments = normalizeRemotePath(remotePath).split('/').filter { it.isNotEmpty() }
    if (segments.isEmpty()) return base
    return buildString {
        append(base)
        for (segment in segments) {
            append('/')
            append(encodePathSegment(segment))
        }
    }
}

private const val HEX_DIGITS = "0123456789ABCDEF"

/**
 * 对路径段做百分号编码，保留 RFC 3986 unreserved 字符。
 * 已是 `%XX` 的序列不二次编码。
 */
fun encodePathSegment(segment: String): String {
    val bytes = segment.toByteArray(Charsets.UTF_8)
    val out = StringBuilder(bytes.size)
    var i = 0
    while (i < bytes.size) {
        val b = bytes[i].toInt() and 0xFF
        val c = b.toChar()
        when {
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' ||
                c == '-' || c == '.' || c == '_' || c == '~' -> out.append(c)
            c == '%' && i + 2 < bytes.size &&
                isHexByte(bytes[i + 1]) && isHexByte(bytes[i + 2]) -> {
                out.append(c)
                    .append((bytes[i + 1].toInt() and 0xFF).toChar())
                    .append((bytes[i + 2].toInt() and 0xFF).toChar())
                i += 2
            }
            else -> out.append('%').append(HEX_DIGITS[b shr 4]).append(HEX_DIGITS[b and 0x0F])
        }
        i++
    }
    return out.toString()
}

private fun isHexByte(byte: Byte): Boolean {
    val v = byte.toInt() and 0xFF
    return v in '0'.code..'9'.code || v in 'A'.code..'F'.code || v in 'a'.code..'f'.code
}

private fun isHexChar(c: Char): Boolean =
    c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'

/** 百分号解码（UTF-8）；非法序列原样保留。 */
fun percentDecode(value: String): String {
    if ('%' !in value) return value
    val out = java.io.ByteArrayOutputStream(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '%' && i + 2 < value.length && isHexChar(value[i + 1]) && isHexChar(value[i + 2])) {
            val hi = Character.digit(value[i + 1], 16)
            val lo = Character.digit(value[i + 2], 16)
            out.write((hi shl 4) or lo)
            i += 3
        } else {
            out.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
    }
    return out.toString("UTF-8")
}

/** 集合 URL 补尾斜杠：否则 301 会被把 PROPFIND 降级成 GET，导致列表解析为空。 */
internal fun collectionUrl(url: String): String = if (url.endsWith("/")) url else "$url/"
