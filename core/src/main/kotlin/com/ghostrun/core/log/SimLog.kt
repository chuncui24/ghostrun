package com.ghostrun.core.log

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 模拟日志落盘（追加写 + 轮转）。
 *
 * 定位：给「日志 WebDAV 上传」提供可归档的本地日志源。
 * 写文件失败**绝不影响主流程**——模拟定位比日志重要，所有异常都吞掉。
 *
 * - 当前文件固定叫 `simlog.log`，超过 [maxFileBytes] 轮转为 `simlog.1.log`、`simlog.2.log`…
 * - 只保留 [maxFiles] 个文件（含当前），更旧的直接删，避免占满 filesDir。
 * - 未 [init] 时所有写入静默丢弃（模块单独使用 / 单元测试场景）。
 */
object SimLog {

    const val DEFAULT_MAX_FILE_BYTES = 512L * 1024
    const val DEFAULT_MAX_FILES = 5

    private const val CURRENT_NAME = "simlog.log"
    private const val ROTATED_PREFIX = "simlog."
    private const val ROTATED_SUFFIX = ".log"

    private val lock = Any()

    @Volatile
    private var dir: File? = null

    @Volatile
    private var maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES

    @Volatile
    private var maxFiles: Int = DEFAULT_MAX_FILES

    /** [SimpleDateFormat] 不是线程安全的，全部写入都在 [lock] 里串行化。 */
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    fun init(
        directory: File,
        maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
        maxFiles: Int = DEFAULT_MAX_FILES,
    ) {
        synchronized(lock) {
            dir = directory
            this.maxFileBytes = maxFileBytes.coerceAtLeast(1024L)
            this.maxFiles = maxFiles.coerceAtLeast(1)
            runCatching { directory.mkdirs() }
        }
    }

    fun isInitialized(): Boolean = dir != null

    /** 复位（测试用）：之后写入重新静默丢弃。 */
    fun reset() {
        synchronized(lock) { dir = null }
    }

    fun i(tag: String, message: String) = write("I", tag, message, null)

    fun w(tag: String, message: String) = write("W", tag, message, null)

    fun e(tag: String, message: String, t: Throwable? = null) = write("E", tag, message, t)

    /** 结构化事件：`event=<名字>` + 键值对细节，便于归档后按事件检索。 */
    fun event(tag: String, event: String, detail: String = "") =
        write("I", tag, "event=$event" + if (detail.isBlank()) "" else " $detail", null)

    private fun write(level: String, tag: String, message: String, t: Throwable?) {
        val directory = dir ?: return
        synchronized(lock) {
            try {
                val current = File(directory, CURRENT_NAME)
                if (current.exists() && current.length() >= maxFileBytes) rotate(directory)
                val line = StringBuilder()
                line.append(stamp.format(Date()))
                    .append(' ').append(level).append('/').append(tag).append(' ')
                    .append(message)
                if (t != null) {
                    line.append('\n').append(t.stackTraceToString())
                }
                line.append('\n')
                current.appendText(line.toString())
            } catch (_: Throwable) {
                // 日志写不进去也不能让模拟定位崩掉
            }
        }
    }

    /** 当前 → .1，.1 → .2 … 超出 [maxFiles] 的删掉。调用方已持锁。 */
    private fun rotate(directory: File) {
        val oldest = File(directory, "$ROTATED_PREFIX${maxFiles - 1}$ROTATED_SUFFIX")
        runCatching { oldest.delete() }
        for (index in (maxFiles - 2) downTo 1) {
            val from = File(directory, "$ROTATED_PREFIX$index$ROTATED_SUFFIX")
            if (from.exists()) {
                runCatching { from.renameTo(File(directory, "$ROTATED_PREFIX${index + 1}$ROTATED_SUFFIX")) }
            }
        }
        if (maxFiles > 1) {
            runCatching { File(directory, CURRENT_NAME).renameTo(File(directory, "${ROTATED_PREFIX}1$ROTATED_SUFFIX")) }
        } else {
            runCatching { File(directory, CURRENT_NAME).delete() }
        }
    }

    /** 当前文件在前，轮转文件按序号升序（即由新到旧）。 */
    fun files(): List<File> {
        val directory = dir ?: return emptyList()
        val result = mutableListOf<File>()
        val current = File(directory, CURRENT_NAME)
        if (current.isFile) result.add(current)
        for (index in 1 until maxFiles) {
            val rotated = File(directory, "$ROTATED_PREFIX$index$ROTATED_SUFFIX")
            if (rotated.isFile) result.add(rotated)
        }
        return result
    }

    fun totalBytes(): Long = files().sumOf { it.length() }

    fun clear() {
        val directory = dir ?: return
        synchronized(lock) {
            runCatching {
                directory.listFiles()?.forEach { file ->
                    val isLog = file.isFile &&
                        (file.name == CURRENT_NAME || file.name.startsWith(ROTATED_PREFIX))
                    if (isLog) file.delete()
                }
            }
        }
    }
}
