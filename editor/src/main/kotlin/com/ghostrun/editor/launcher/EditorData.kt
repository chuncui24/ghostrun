package com.ghostrun.editor.launcher

import java.io.File

/**
 * 编辑器的用户数据目录（路线库）。
 *
 * 安装版把数据放到用户目录，和安装目录解耦：覆盖安装、升级、卸载都不会动用户的路线。
 * - Windows：`%LOCALAPPDATA%\GhostRun\data`
 * - Linux：`$XDG_DATA_HOME/GhostRun/data`（缺省 `~/.local/share/GhostRun/data`）
 *
 * 开发模式（Linux 下没有 `jpackage.app-path`，或 Windows 没有 `LOCALAPPDATA`）沿用
 * `home/editor/data`，不改变本地调试习惯。
 *
 * 首次从安装目录切到用户目录时，把随包的示例路线（editor/data/tracks）补进去，
 * 只补不覆盖，已有同名文件以用户的为准。
 */
object EditorData {

    fun resolve(home: File, log: (String) -> Unit = {}): File {
        val userDir = userDataDir()
        if (userDir == null) {
            val devDir = File(home, "editor/data").apply { mkdirs() }
            log("data      = ${devDir.absolutePath}（开发目录）")
            return devDir
        }

        userDir.mkdirs()
        val userTracks = File(userDir, "tracks").apply { mkdirs() }

        val bundledTracks = File(home, "editor/data/tracks")
        var migrated = 0
        if (bundledTracks.isDirectory) {
            bundledTracks.listFiles { f -> f.isFile && f.extension == "json" }?.forEach { src ->
                val dst = File(userTracks, src.name)
                if (!dst.exists() && runCatching { src.copyTo(dst) }.isSuccess) migrated++
            }
        }

        log(
            "data      = ${userDir.absolutePath}" +
                if (migrated > 0) "（已补入 $migrated 条示例路线）" else "",
        )
        return userDir
    }

    /** 安装版的用户数据目录；开发态返回 null，调用方回退到仓库内的 editor/data。 */
    private fun userDataDir(): File? {
        val isWindows = System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)
        if (isWindows) {
            val localAppData = System.getenv("LOCALAPPDATA")
            if (!localAppData.isNullOrBlank()) return File(localAppData, "GhostRun/data")
            // 安装版（jpackage）在 LOCALAPPDATA 缺失的会话里（计划任务 / 服务态）
            // 绝不能回退到安装目录：卸载时 [UninstallDelete] 会把 {app}\app\editor\data
            // 整个删掉，用户的路线会跟着没。退到用户主目录下的等价位置。
            if (System.getProperty("jpackage.app-path").isNullOrBlank()) return null
            return File(System.getProperty("user.home"), "AppData/Local/GhostRun/data")
        }

        // Linux 只有 jpackage 安装版才写用户目录；gradlew runLauncher 仍用仓库内数据。
        if (System.getProperty("jpackage.app-path").isNullOrBlank()) return null
        val xdgData = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
        val base = xdgData?.let { File(it) } ?: File(System.getProperty("user.home"), ".local/share")
        return File(base, "GhostRun/data")
    }
}
