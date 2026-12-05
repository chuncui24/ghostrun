package com.ghostrun.editor.map

/**
 * 高德 Web 地图配置。
 *
 * 从 local.properties 读，编辑器启动时注入到 WebView 的 JS 里。
 * Web Key 和安全密钥在高德控制台「Web端(JS API)」类型下申请。
 *
 * 注意：高德 JS API **必须联网**，且 v2.0 起强制要求 securityJsCode，
 * 没有它地图会白屏。这是官方安全策略，绕不过。
 */
data class AmapWebConfig(
    val key: String,
    val securityJsCode: String,
) {
    /** 是否配置完整。缺任何一个都用不了地图。 */
    fun isComplete(): Boolean = key.isNotBlank() && securityJsCode.isNotBlank()

    companion object {
        /** 高德 JS API 加载地址。 */
        const val LOADER_URL = "https://webapi.amap.com/loader.js"

        /** 从 local.properties 读取。 */
        fun fromLocalProperties(rootDir: java.io.File): AmapWebConfig {
            val f = java.io.File(rootDir, "local.properties")
            if (!f.exists()) return AmapWebConfig("", "")
            val props = mutableMapOf<String, String>()
            f.readLines(Charsets.ISO_8859_1).forEach { line ->
                val t = line.trim()
                val eq = t.indexOf('=')
                if (eq > 0) {
                    props[t.substring(0, eq).trim()] = t.substring(eq + 1).trim()
                }
            }
            return AmapWebConfig(
                key = props["AMAP_WEB_KEY"] ?: "",
                securityJsCode = props["AMAP_WEB_SECURITY_CODE"] ?: "",
            )
        }
    }
}
