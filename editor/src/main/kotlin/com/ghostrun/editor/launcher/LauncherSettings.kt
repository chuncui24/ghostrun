package com.ghostrun.editor.launcher

import com.ghostrun.editor.sync.SyncServer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * 启动器可调项：端口、开机自启、关闭行为、高德 Key。
 *
 * 端口是「起始端口」，被占时仍会自动往后找空闲端口（[LauncherBackend.findFreePort]）。
 * [syncPort] 是手机配对用的局域网端口，和主 API / 前端分开监听（PR-C1）。
 */
data class LauncherSettings(
    val apiPort: Int = LauncherBackend.DEFAULT_API_PORT,
    val webPort: Int = LauncherBackend.DEFAULT_WEB_PORT,
    val syncPort: Int = SyncServer.DEFAULT_PORT,
    val autoStart: Boolean = false,
    /** 默认关：点 ✕ 直接退出；想常驻托盘的用户自己在设置里打开。 */
    val closeToTray: Boolean = false,
    /** 高德 Web 端（JS API）Key；为空时回退 local.properties 里的 AMAP_WEB_KEY。 */
    val amapKey: String = "",
    /** 高德安全密钥；为空时回退 local.properties 里的 AMAP_WEB_SECURITY_CODE。 */
    val amapSecurityJsCode: String = "",
    /** 界面语言：system / zh / en。启动器、托盘、OOBE 与编辑器前端共用这一个值。 */
    val language: String = "system",
    /** 应用内显示大小（density）：只影响启动器自身，不改 Windows 系统缩放。 */
    val uiScale: Float = DisplayScale.DEFAULT,
    /** 应用内字体大小（fontScale）：在系统字号之上再乘一层。 */
    val fontScale: Float = DisplayScale.DEFAULT,
    /** 首次启动引导是否已完成；false 时 Launcher 先展示五页 OOBE。 */
    val oobeDone: Boolean = false,
) {
    /** 夹到可用范围，并保证三个端口互不相等。 */
    fun normalized(): LauncherSettings {
        val api = apiPort.takeIf { it in PORT_RANGE } ?: LauncherBackend.DEFAULT_API_PORT
        var web = webPort.takeIf { it in PORT_RANGE } ?: LauncherBackend.DEFAULT_WEB_PORT
        if (web == api) web = if (api >= PORT_RANGE.last) api - 1 else api + 1
        var sync = syncPort.takeIf { it in PORT_RANGE } ?: SyncServer.DEFAULT_PORT
        while (sync == api || sync == web) {
            sync = if (sync >= PORT_RANGE.last) sync - 1 else sync + 1
        }
        val lang = language.takeIf { it == "system" || it == "zh" || it == "en" } ?: "system"
        return copy(
            apiPort = api,
            webPort = web,
            syncPort = sync,
            language = lang,
            uiScale = DisplayScale.clamp(uiScale),
            fontScale = DisplayScale.clamp(fontScale),
        )
    }

    private companion object {
        val PORT_RANGE = 1024..65535
    }
}

/** 读写平台配置目录里的 `launcher.properties`（Windows `%APPDATA%\GhostRun`，Linux `$XDG_CONFIG_HOME/GhostRun`）。 */
object LauncherSettingsStore {

    private val isWindows = System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)

    fun file(): File {
        val dir = if (isWindows) {
            System.getenv("APPDATA")?.takeIf { it.isNotBlank() }?.let { File(it, "GhostRun") }
                ?: File(System.getProperty("user.home"), ".ghostrun")
        } else {
            val xdgConfig = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
            File(xdgConfig?.let { File(it) } ?: File(System.getProperty("user.home"), ".config"), "GhostRun")
        }
        dir.mkdirs()
        return File(dir, "launcher.properties")
    }

    fun load(): LauncherSettings = load(file())

    /** 从指定文件读取；备份 / 恢复 / 单测用，避免只能操作真实的平台配置目录。 */
    fun load(f: File): LauncherSettings {
        if (!f.isFile) return LauncherSettings()
        return try {
            val p = Properties()
            f.inputStream().use { p.load(it) }
            LauncherSettings(
                apiPort = p.getProperty("apiPort")?.toIntOrNull() ?: LauncherBackend.DEFAULT_API_PORT,
                webPort = p.getProperty("webPort")?.toIntOrNull() ?: LauncherBackend.DEFAULT_WEB_PORT,
                syncPort = p.getProperty("syncPort")?.toIntOrNull() ?: SyncServer.DEFAULT_PORT,
                autoStart = p.getProperty("autoStart")?.toBooleanStrictOrNull() ?: false,
                closeToTray = p.getProperty("closeToTray")?.toBooleanStrictOrNull() ?: false,
                amapKey = p.getProperty("amapKey").orEmpty(),
                amapSecurityJsCode = p.getProperty("amapSecurityJsCode").orEmpty(),
                language = p.getProperty("language") ?: "system",
                uiScale = p.getProperty("uiScale")?.toFloatOrNull() ?: DisplayScale.DEFAULT,
                fontScale = p.getProperty("fontScale")?.toFloatOrNull() ?: DisplayScale.DEFAULT,
                oobeDone = p.getProperty("oobeDone")?.toBooleanStrictOrNull() ?: false,
            ).normalized()
        } catch (_: Throwable) {
            LauncherSettings()
        }
    }

    fun save(settings: LauncherSettings): Boolean = save(file(), settings)

    /**
     * 写到指定文件；备份恢复与单测用。
     *
     * @return true = 已落盘；false = 写失败（磁盘满 / 权限 / 被占用）。
     *   以前失败被静默吞掉，UI 照样提示「已保存」，重启后设置凭空丢失。
     */
    fun save(f: File, settings: LauncherSettings): Boolean {
        return try {
            f.parentFile?.mkdirs()
            val p = Properties()
            p.setProperty("apiPort", settings.apiPort.toString())
            p.setProperty("webPort", settings.webPort.toString())
            p.setProperty("syncPort", settings.syncPort.toString())
            p.setProperty("autoStart", settings.autoStart.toString())
            p.setProperty("closeToTray", settings.closeToTray.toString())
            p.setProperty("amapKey", settings.amapKey)
            p.setProperty("amapSecurityJsCode", settings.amapSecurityJsCode)
            p.setProperty("language", settings.language)
            p.setProperty("uiScale", settings.uiScale.toString())
            p.setProperty("fontScale", settings.fontScale.toString())
            p.setProperty("oobeDone", settings.oobeDone.toString())
            // 先写临时文件再原子替换：写到一半崩溃 / 断电不会把配置和高德 Key 一起弄丢
            val tmp = File(f.absoluteFile.parentFile, f.name + ".tmp")
            tmp.outputStream().use { p.store(it, "GhostRun 启动器设置") }
            try {
                Files.move(
                    tmp.toPath(),
                    f.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Throwable) {
                // 个别文件系统不支持 ATOMIC_MOVE；退回普通替换，至少内容已经写完整
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            // 文件里是明文高德 Key 与安全密钥，POSIX 上收紧成 600（Windows 上会抛，忽略即可）
            runCatching {
                Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString("rw-------"))
            }
            true
        } catch (t: Throwable) {
            System.err.println("保存启动器设置失败（${f.absolutePath}）：${t.message ?: t.javaClass.simpleName}")
            false
        }
    }
}

/**
 * 开机自启：Windows 写 `HKCU\Software\Microsoft\Windows\CurrentVersion\Run`；
 * Linux 写 XDG autostart 的 `~/.config/autostart/ghostrun-editor.desktop`。
 *
 * 只有安装版（jpackage app-image）能拿到自己的启动器路径；`gradlew runLauncher`
 * 这种开发态拿不到，此时 UI 会把开关置灰。
 */
object AutoStart {

    private const val RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val VALUE_NAME = "GhostRunEditor"
    private const val LINUX_DESKTOP_NAME = "ghostrun-editor.desktop"

    private val isWindows = System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)

    /** 当前进程对应的启动器路径；开发态返回 null。 */
    fun launcherExe(): String? {
        val appPath = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }
        if (appPath != null) return appPath
        if (!isWindows) return null
        val cmd = ProcessHandle.current().info().command().orElse(null) ?: return null
        if (!cmd.endsWith(".exe", ignoreCase = true)) return null
        val name = File(cmd).name.lowercase()
        if (name == "java.exe" || name == "javaw.exe" || name == "javac.exe") return null
        return cmd
    }

    val isSupported: Boolean get() = launcherExe() != null

    /** 应用开关；成功返回 null，失败返回原因（按 [lang] 出中英文）。 */
    fun apply(enabled: Boolean, lang: UiLang = UiLang.Zh): String? {
        val exe = launcherExe() ?: return tr(
            lang,
            "开发模式下不支持开机自启（安装版可用）",
            "Launch at startup needs the installed build (dev mode is not supported)",
        )
        return if (isWindows) applyWindows(enabled, exe, lang) else applyLinuxXdg(enabled, exe, lang)
    }

    private fun applyWindows(enabled: Boolean, exe: String, lang: UiLang): String? = runCatching {
        // /d 的值必须自带引号：安装目录 "GhostRun Editor" 带空格，无引号的值会被 Windows
        // 当成 C:\Program 去启动。实测直接传 "exe" 时引号会被命令行解析剥掉，所以传 \"exe\"。
        val quotedExe = "\\\"${exe.trim('"')}\\\""
        val cmd = if (enabled) {
            listOf("reg", "add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ", "/d", quotedExe, "/f")
        } else {
            listOf("reg", "delete", RUN_KEY, "/v", VALUE_NAME, "/f")
        }
        val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
        // 开关是在 UI 线程上点的：reg 卡住不能把界面一起拖死
        if (!p.waitFor(5, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return@runCatching tr(lang, "修改注册表超时", "Registry update timed out")
        }
        val out = p.inputStream.bufferedReader().use { it.readText() }
        val code = p.exitValue()
        // 关闭时如果本就没有这个值，reg 会返回 1：用 reg query 复核，不依赖本地化文案
        // （简体中文 Windows 输出的是「找不到」，旧代码匹配「无法找到」会误判为失败）。
        if (code == 0 || (!enabled && !valueExists())) null
        else out.trim().ifBlank { tr(lang, "reg 退出码 $code", "reg exit code $code") }
    }.getOrElse { it.message ?: it.javaClass.simpleName }

    /** 注册表值是否存在：reg query 退出码 0 = 存在，1 = 键或值不存在。 */
    private fun valueExists(): Boolean = runCatching {
        val p = ProcessBuilder("reg", "query", RUN_KEY, "/v", VALUE_NAME)
            .redirectErrorStream(true)
            .start()
        if (!p.waitFor(5, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return@runCatching false
        }
        p.inputStream.bufferedReader().use { it.readText() }
        p.exitValue() == 0
    }.getOrDefault(false)

    private fun applyLinuxXdg(enabled: Boolean, exe: String, lang: UiLang): String? = runCatching {
        val desktopFile = linuxDesktopFile()
        if (!enabled) {
            if (!desktopFile.exists() || desktopFile.delete()) null
            else tr(lang, "无法删除 ${desktopFile.absolutePath}", "Cannot delete ${desktopFile.absolutePath}")
        } else {
            desktopFile.parentFile?.mkdirs()
            val exec = exe.replace("\\", "\\\\").replace("\"", "\\\"")
            desktopFile.writeText(
                """
                [Desktop Entry]
                Type=Application
                Name=GhostRun Editor
                Comment=GhostRun 路线编辑器
                Exec="$exec"
                Terminal=false
                StartupNotify=false
                X-GNOME-Autostart-enabled=true
                """.trimIndent() + "\n",
                Charsets.UTF_8,
            )
            null
        }
    }.getOrElse { it.message ?: it.javaClass.simpleName }

    private fun linuxDesktopFile(): File {
        val xdgConfig = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
        val base = xdgConfig?.let { File(it) } ?: File(System.getProperty("user.home"), ".config")
        return File(base, "autostart/$LINUX_DESKTOP_NAME")
    }
}
