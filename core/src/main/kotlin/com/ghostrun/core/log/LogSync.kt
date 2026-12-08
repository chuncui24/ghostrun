package com.ghostrun.core.log

import com.ghostrun.core.net.RemoteFile
import com.ghostrun.core.net.SocketWebDavTransport
import com.ghostrun.core.net.WebDavClient
import com.ghostrun.core.net.WebDavConfig
import com.ghostrun.core.net.WebDavResult
import com.ghostrun.core.net.WebDavTransport
import java.io.File

/**
 * 一次「归档 + 上传」的结果。
 *
 * @param archiveName 归档文件名（失败时也可能有：本地已经打好了包）。
 */
data class SyncResult(
    val ok: Boolean,
    val message: String,
    val archiveName: String = "",
    val bytes: Long = 0L,
)

/**
 * 「模拟日志归档 + WebDAV 同步」的编排层（阻塞；调用方放 IO 线程）。
 *
 * 流程：收集 [SimLog] 当前与轮转文件 + [extraFiles]（例如 logcat 快照）→ 打 zip → 上传到远端目录。
 * 参考 NexioSchedule 的 `WebDavManager`：先确保目录、目录失败不致命、失败原因原样回传给 UI。
 */
class LogSync(
    private val config: WebDavConfig,
    private val logDir: File,
    private val archiveDir: File,
    private val transport: WebDavTransport = SocketWebDavTransport,
    /** 额外要一起归档的文件（例如 logcat 快照）。 */
    private val extraFiles: () -> List<File> = { emptyList() },
    /** 写进 manifest.txt 的键值对。 */
    private val manifest: () -> Map<String, String> = { emptyMap() },
    retryDelayMs: Long = 1_000L,
) {

    private val client = WebDavClient(config, transport, retryDelayMs)

    /** 只做本地归档，不上传。 */
    fun archive(stamp: String): File {
        val files = (SimLog.files() + extraFiles()).filter { it.isFile }
        require(files.isNotEmpty()) { "本地没有可归档的日志" }
        return LogArchiver.archive(files, archiveDir, stamp, manifest())
    }

    fun archiveAndUpload(stamp: String): SyncResult {
        if (!config.isConfigured) return SyncResult(false, "请先填写服务器地址、用户名与密码")
        return try {
            val files = (SimLog.files() + extraFiles()).filter { it.isFile }
            if (files.isEmpty()) return SyncResult(false, "本地没有可归档的日志")
            val zip = LogArchiver.archive(files, archiveDir, stamp, manifest())
            when (val result = client.upload(zip.name, zip.readBytes(), contentType = "application/zip")) {
                is WebDavResult.Ok -> SyncResult(true, result.message, zip.name, zip.length())
                is WebDavResult.Fail -> SyncResult(false, result.message, zip.name, zip.length())
            }
        } catch (e: Exception) {
            SyncResult(false, "归档或上传异常: ${e.message}")
        }
    }

    fun testConnection(): WebDavResult = client.testConnection()

    fun listRemote(): Result<List<RemoteFile>> = client.list()

    fun deleteRemote(name: String): WebDavResult = client.delete(name)
}
