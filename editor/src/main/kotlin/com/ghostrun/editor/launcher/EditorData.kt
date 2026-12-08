package com.ghostrun.editor.launcher

import java.io.File

/**
 * 编辑器的用户数据目录（路线库）。
 *
 * 安装版把数据放到 `%LOCALAPPDATA%\GhostRun\data`，和安装目录解耦：
 * 覆盖安装、升级、卸载都不会动用户的路线。开发模式（没有 LOCALAPPDATA）沿用
 * `home/editor/data`，不改变本地调试习惯。
 *
 * 首次从安装目录切到用户目录时，把随包的示例路线（editor/data/tracks）补进去，
 * 只补不覆盖，已有同名文件以用户的为准。
 */
object EditorData {

    fun resolve(home: File, log: (String) -> Unit = {}): File {
        val localAppData = System.getenv("LOCALAPPDATA")
        if (localAppData.isNullOrBlank()) {
            val devDir = File(home, "editor/data").apply { mkdirs() }
            log("data      = ${devDir.absolutePath}（开发目录）")
            return devDir
        }

        val userDir = File(localAppData, "GhostRun/data").apply { mkdirs() }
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
}
