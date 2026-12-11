package com.ghostrun.editor.server

import java.net.URI

/**
 * 本地 HTTP 回环请求守卫（防 DNS Rebinding、跨站窃取与非法 Origin）。
 */
object LoopbackHttpGuard {

    private val ALLOWED_ORIGINS_HOSTS = setOf(
        "127.0.0.1",
        "localhost",
        "::1",
        "[::1]",
        "tauri.localhost",
    )

    private val IPV6_LOOPBACK_HOST_REGEX = Regex("^\\[::1\\](?::(\\d{1,5}))?$")
    private val IPV4_OR_LOCALHOST_REGEX = Regex("^(127\\.0\\.0\\.1|localhost)(?::(\\d{1,5}))?$")

    /**
     * 校验 HTTP `Host` 请求头是否严格指向本地回环地址（可选合法端口）。
     * 拒绝任何外部域名、空白/路径/userinfo 注入，以防 DNS Rebinding 攻击。
     */
    fun isAllowedHost(hostHeader: String?): Boolean {
        val raw = hostHeader?.trim()?.lowercase() ?: return false
        if (raw.isEmpty()) return false
        if (raw.any { it.isWhitespace() } || '/' in raw || '@' in raw || '\\' in raw || '?' in raw || '#' in raw) {
            return false
        }

        val v6Match = IPV6_LOOPBACK_HOST_REGEX.matchEntire(raw)
        if (v6Match != null) {
            val portStr = v6Match.groupValues[1]
            return portStr.isEmpty() || isValidPort(portStr)
        }

        val v4Match = IPV4_OR_LOCALHOST_REGEX.matchEntire(raw) ?: return false
        val portStr = v4Match.groupValues[2]
        return portStr.isEmpty() || isValidPort(portStr)
    }

    /**
     * 校验浏览器 `Origin` 请求头是否属于本地回环或 Tauri 壳。
     * 无 `Origin` 头（非浏览器客户端 / 同源部分导航）返回 true；`"null"` 源一律拒绝。
     */
    fun isAllowedOrigin(origin: String?): Boolean {
        if (origin == null) return true
        val trimmed = origin.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return false

        val uri = parseUri(trimmed) ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme !in setOf("http", "https", "tauri")) return false
        if (uri.userInfo != null) return false
        if (!uri.rawPath.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null) return false

        val host = uri.host?.lowercase() ?: return false
        if (host !in ALLOWED_ORIGINS_HOSTS) return false
        return uri.port == -1 || uri.port in 1..65535
    }

    /**
     * 校验 `/config.js` 的 `Referer`（若存在）是否来自本地回环或 Tauri 壳。
     */
    fun isSameOriginOrLoopbackReferer(referer: String?): Boolean {
        if (referer == null) return true
        val trimmed = referer.trim()
        if (trimmed.isEmpty()) return false

        val uri = parseUri(trimmed) ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme !in setOf("http", "https", "tauri")) return false
        if (uri.userInfo != null) return false

        val host = uri.host?.lowercase() ?: return false
        return host in ALLOWED_ORIGINS_HOSTS
    }

    private fun parseUri(raw: String): URI? = try {
        URI(raw)
    } catch (_: Throwable) {
        null
    }

    private fun isValidPort(portStr: String): Boolean {
        val port = portStr.toIntOrNull() ?: return false
        return port in 1..65535
    }
}
