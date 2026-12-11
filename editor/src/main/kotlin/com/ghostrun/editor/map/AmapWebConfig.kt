package com.ghostrun.editor.map

import java.io.File

/**
 * 高德 Web 地图配置。
 *
 * 优先读 `dataDir/amap.properties`（设置页运行时导入，覆盖旧值），
 * 没有时回退到项目根 `local.properties`。这样开源用户不必重新构建编辑器。
 *
 * Web Key 与 securityJsCode 在高德控制台「Web 端 (JS API)」类型下申请；
 * JS API 2.0 必须联网且强制要求 securityJsCode。
 */
data class AmapWebConfig(
    val key: String,
    val securityJsCode: String,
) {
    /** 只有字母数字（外加高德 Key 里常见的 - _）才允许拼进 HTML/JS。 */
    private fun String.safeToken(): String =
        if (matches(Regex("^[A-Za-z0-9_-]{8,64}$"))) this else ""

    /** 注入 index.html 用的安全值；非法字符一律清空，避免把引号/标签拼进页面。 */
    val safeKey: String get() = key.safeToken()
    val safeSecurityJsCode: String get() = securityJsCode.safeToken()

    /** 是否配置完整。缺任何一个都用不了地图。 */
    fun isComplete(): Boolean = safeKey.isNotEmpty() && safeSecurityJsCode.isNotEmpty()

    companion object {
        /** 高德 JS API 加载地址。 */
        const val LOADER_URL = "https://webapi.amap.com/loader.js"

        private const val RUNTIME_FILE = "amap.properties"

        /** 运行时配置文件（在 dataDir 下，不污染仓库）。 */
        fun runtimeFile(dataDir: File): File = File(dataDir, RUNTIME_FILE)

        /** 先读运行时配置，再回退 local.properties。 */
        fun resolve(home: File, dataDir: File): AmapWebConfig {
            val runtime = fromProperties(runtimeFile(dataDir))
            if (runtime.isComplete()) return runtime
            return fromLocalProperties(home)
        }

        /**
         * 统一解析，三个来源按优先级取第一个「配置完整」的：
         *
         * 1. `dataDir/amap.properties` —— 网页端「保存并重载」写入的运行时值
         * 2. 启动器设置页（`launcher.properties`）
         * 3. 项目根 `local.properties` —— 本地开发的默认值
         *
         * 以前这三条路径各读各的：LauncherBackend 不读运行时文件、EditorApiHandler
         * 不读启动器设置。结果是网页端导入的 Key 永远不生效，而启动器里填的 Key
         * 又让网页端一直红字报「未配置」。
         */
        fun resolveAll(
            home: File,
            dataDir: File,
            launcherKey: String = "",
            launcherSecurityJsCode: String = "",
        ): AmapWebConfig {
            val runtime = fromProperties(runtimeFile(dataDir))
            if (runtime.isComplete()) return runtime
            val fromLauncher = AmapWebConfig(launcherKey.trim(), launcherSecurityJsCode.trim())
            if (fromLauncher.isComplete()) return fromLauncher
            return fromLocalProperties(home)
        }

        /** 从 local.properties 读取。 */
        fun fromLocalProperties(rootDir: File): AmapWebConfig =
            fromProperties(File(rootDir, "local.properties"))

        private fun fromProperties(f: File): AmapWebConfig {
            if (!f.exists()) return AmapWebConfig("", "")
            val props = mutableMapOf<String, String>()
            f.readLines(Charsets.ISO_8859_1).forEach { line ->
                val t = line.trim()
                if (t.isEmpty() || t.startsWith("#")) return@forEach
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

        /** 保存运行时配置；空值也允许保存，用来清除错误 Key。 */
        fun save(dataDir: File, key: String, securityJsCode: String): AmapWebConfig {
            val cleanKey = key.trim()
            val cleanSec = securityJsCode.trim()
            val f = runtimeFile(dataDir)
            f.parentFile?.mkdirs()
            f.writeText(
                "# GhostRun 编辑器运行时高德配置，由设置页写入\n" +
                    "AMAP_WEB_KEY=$cleanKey\n" +
                    "AMAP_WEB_SECURITY_CODE=$cleanSec\n",
                Charsets.ISO_8859_1,
            )
            return AmapWebConfig(cleanKey, cleanSec)
        }
    }
}
