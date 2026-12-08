package com.ghostrun.core.log

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 日志归档：把若干日志文件 + 一份清单打成 zip。
 *
 * 归档名固定为 `ghostrun-logs-<stamp>.zip`；日志统一放在 `logs/` 下，清单是 `manifest.txt`。
 * 归档是「模拟日志归档」这一步的产物，随后交给 [LogSync] 上传到 WebDAV。
 */
object LogArchiver {

    const val MANIFEST_ENTRY = "manifest.txt"
    private const val LOG_DIR_PREFIX = "logs/"

    /**
     * @param sourceFiles 需要归档的日志文件；不存在的文件自动跳过。
     * @param outputDir 归档输出目录（不存在会自动建）。
     * @param stamp 归档名里的时间戳，例如 `20261208-150405`。
     * @param manifest 写入清单的键值对（设备信息、版本号等）。
     */
    fun archive(
        sourceFiles: List<File>,
        outputDir: File,
        stamp: String,
        manifest: Map<String, String> = emptyMap(),
    ): File {
        outputDir.mkdirs()
        val out = File(outputDir, "ghostrun-logs-$stamp.zip")
        ZipOutputStream(FileOutputStream(out)).use { zip ->
            for (file in sourceFiles.filter { it.isFile }) {
                zip.putNextEntry(ZipEntry(LOG_DIR_PREFIX + file.name))
                FileInputStream(file).use { it.copyTo(zip) }
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(buildManifest(manifest).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out
    }

    /** 归档里的条目名列表。 */
    fun entries(zipFile: File): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(FileInputStream(zipFile)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                names.add(entry.name)
                zip.closeEntry()
            }
        }
        return names
    }

    /** 读取归档里某个条目的文本内容；不存在返回 null。 */
    fun readEntry(zipFile: File, name: String): String? {
        ZipInputStream(FileInputStream(zipFile)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == name) {
                    return zip.readBytes().toString(Charsets.UTF_8)
                }
                zip.closeEntry()
            }
        }
        return null
    }

    private fun buildManifest(manifest: Map<String, String>): String = buildString {
        appendLine("# GhostRun 日志归档")
        for ((key, value) in manifest) {
            append(key).append('=').append(value.replace('\n', ' ')).append('\n')
        }
    }
}
