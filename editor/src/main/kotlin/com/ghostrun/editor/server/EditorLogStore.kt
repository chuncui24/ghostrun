package com.ghostrun.editor.server

import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * 编辑器端日志读取与手机端上报日志归档。
 *
 * - **桌面端日志**：只读读取 [desktopLogFile]（由 `LauncherCrashLog` 维护，也可在测试中替换）。
 * - **手机端日志**：由局域网同步通道 `POST /api/sync/logs` 写入 `dataDir/phone-logs/<id>.json`，
 *   只保留最近 [MAX_PHONE_LOGS] 份，防止长时间运行撑爆磁盘。
 */
class EditorLogStore(private val dataDir: File) {

    private val phoneLogsDir = File(dataDir, "phone-logs")
    private val lock = Any()

    data class DesktopLogSnapshot(
        val available: Boolean,
        val fileName: String,
        val path: String,
        val sizeBytes: Long,
        val updatedAt: Long,
        val totalLines: Int,
        val truncated: Boolean,
        val lines: List<String>,
    )

    data class PhoneLogMeta(
        val id: String,
        val deviceId: String,
        val deviceName: String,
        val appVersion: String,
        val capturedAt: Long,
        val savedAt: Long,
        val lineCount: Int,
        val sizeBytes: Int,
    )

    data class PhoneLogEntry(
        val meta: PhoneLogMeta,
        val content: String,
    )

    /** 读取桌面端日志尾部（最多 [maxLines] 行，且总字节不超过 [MAX_TAIL_BYTES]）。 */
    fun readDesktopTail(desktopLogFile: File?, maxLines: Int = DEFAULT_TAIL_LINES): DesktopLogSnapshot {
        if (desktopLogFile == null || !desktopLogFile.isFile) {
            return DesktopLogSnapshot(
                available = false,
                fileName = desktopLogFile?.name ?: "launcher.log",
                path = desktopLogFile?.absolutePath ?: "",
                sizeBytes = 0L,
                updatedAt = 0L,
                totalLines = 0,
                truncated = false,
                lines = emptyList(),
            )
        }
        val clampedLines = maxLines.coerceIn(1, MAX_TAIL_LINES)
        val raw = runCatching { desktopLogFile.readText(Charsets.UTF_8) }.getOrDefault("")
        val allLines = if (raw.isEmpty()) emptyList() else raw.lines()
        val tail = if (allLines.size > clampedLines) {
            allLines.subList(allLines.size - clampedLines, allLines.size)
        } else {
            allLines
        }
        val bounded = trimTailByBytes(tail, MAX_TAIL_BYTES)
        return DesktopLogSnapshot(
            available = true,
            fileName = desktopLogFile.name,
            path = desktopLogFile.absolutePath,
            sizeBytes = desktopLogFile.length(),
            updatedAt = desktopLogFile.lastModified(),
            totalLines = allLines.size,
            truncated = allLines.size > bounded.size,
            lines = bounded,
        )
    }

    /** 读取桌面端完整日志文本供下载导出。 */
    fun readDesktopFull(desktopLogFile: File?): String? {
        if (desktopLogFile == null || !desktopLogFile.isFile) return null
        return runCatching { desktopLogFile.readText(Charsets.UTF_8) }.getOrNull()
    }

    /** 保存一份手机端上传的日志，返回生成的元数据。 */
    fun savePhoneLog(
        deviceId: String,
        deviceName: String,
        appVersion: String,
        capturedAt: Long,
        content: String,
    ): PhoneLogMeta {
        val trimmed = content.trimEnd()
        require(trimmed.isNotEmpty()) { "log content is empty" }
        val boundedContent = if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_PHONE_LOG_BYTES) {
            truncateUtf8Tail(trimmed, MAX_PHONE_LOG_BYTES)
        } else {
            trimmed
        }
        val now = System.currentTimeMillis()
        val id = "${STAMP_FMT.format(Instant.ofEpochMilli(now))}_${UUID.randomUUID().toString().take(6)}"
        val lineCount = boundedContent.lines().size
        val sizeBytes = boundedContent.toByteArray(Charsets.UTF_8).size
        val meta = PhoneLogMeta(
            id = id,
            deviceId = deviceId,
            deviceName = deviceName.ifBlank { deviceId },
            appVersion = appVersion.ifBlank { "unknown" },
            capturedAt = if (capturedAt > 0L) capturedAt else now,
            savedAt = now,
            lineCount = lineCount,
            sizeBytes = sizeBytes,
        )
        val obj = JSONObject()
            .put("id", meta.id)
            .put("deviceId", meta.deviceId)
            .put("deviceName", meta.deviceName)
            .put("appVersion", meta.appVersion)
            .put("capturedAt", meta.capturedAt)
            .put("savedAt", meta.savedAt)
            .put("lineCount", meta.lineCount)
            .put("sizeBytes", meta.sizeBytes)
            .put("content", boundedContent)

        synchronized(lock) {
            phoneLogsDir.mkdirs()
            val target = File(phoneLogsDir, "$id.json")
            target.writeText(obj.toString(), Charsets.UTF_8)
            pruneOldPhoneLogsLocked()
        }
        return meta
    }

    fun listPhoneLogs(): List<PhoneLogMeta> = synchronized(lock) {
        if (!phoneLogsDir.isDirectory) return emptyList()
        phoneLogsDir.listFiles { f -> f.isFile && f.extension == "json" }
            ?.mapNotNull { readPhoneLogEntry(it)?.meta }
            ?.sortedByDescending { it.savedAt }
            ?: emptyList()
    }

    fun getPhoneLog(id: String): PhoneLogEntry? = synchronized(lock) {
        val file = resolveSafePhoneLogFile(id) ?: return null
        if (!file.isFile) return null
        readPhoneLogEntry(file)
    }

    fun deletePhoneLog(id: String): Boolean = synchronized(lock) {
        val file = resolveSafePhoneLogFile(id) ?: return false
        file.isFile && file.delete()
    }

    fun clearPhoneLogs(): Int = synchronized(lock) {
        if (!phoneLogsDir.isDirectory) return 0
        var count = 0
        phoneLogsDir.listFiles { f -> f.isFile && f.extension == "json" }?.forEach {
            if (it.delete()) count++
        }
        count
    }

    private fun pruneOldPhoneLogsLocked() {
        val files = phoneLogsDir.listFiles { f -> f.isFile && f.extension == "json" }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        if (files.size <= MAX_PHONE_LOGS) return
        files.drop(MAX_PHONE_LOGS).forEach { runCatching { it.delete() } }
    }

    private fun resolveSafePhoneLogFile(id: String): File? {
        if (!SAFE_ID.matches(id)) return null
        return File(phoneLogsDir, "$id.json")
    }

    private fun readPhoneLogEntry(file: File): PhoneLogEntry? {
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val id = obj.optString("id", file.nameWithoutExtension)
            if (!SAFE_ID.matches(id)) return null
            val content = obj.optString("content", "")
            val meta = PhoneLogMeta(
                id = id,
                deviceId = obj.optString("deviceId", ""),
                deviceName = obj.optString("deviceName", ""),
                appVersion = obj.optString("appVersion", ""),
                capturedAt = obj.optLong("capturedAt", 0L),
                savedAt = obj.optLong("savedAt", file.lastModified()),
                lineCount = obj.optInt("lineCount", if (content.isEmpty()) 0 else content.lines().size),
                sizeBytes = obj.optInt("sizeBytes", content.toByteArray(Charsets.UTF_8).size),
            )
            PhoneLogEntry(meta = meta, content = content)
        } catch (_: Exception) {
            null
        }
    }

    private fun trimTailByBytes(lines: List<String>, maxBytes: Int): List<String> {
        var total = 0
        var start = lines.size
        while (start > 0) {
            val next = lines[start - 1].toByteArray(Charsets.UTF_8).size + 1
            if (total + next > maxBytes && start < lines.size) break
            total += next
            start--
        }
        return if (start == 0) lines else lines.subList(start, lines.size)
    }

    private fun truncateUtf8Tail(text: String, maxBytes: Int): String {
        val lines = text.lines()
        val kept = trimTailByBytes(lines, maxBytes)
        return kept.joinToString("\n")
    }

    companion object {
        const val DEFAULT_TAIL_LINES = 500
        const val MAX_TAIL_LINES = 2000
        const val MAX_TAIL_BYTES = 256 * 1024
        const val MAX_PHONE_LOG_BYTES = 1024 * 1024
        const val MAX_PHONE_LOGS = 10
        private val SAFE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        private val STAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneId.systemDefault())
    }
}
