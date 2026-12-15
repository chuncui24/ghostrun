package com.ghostrun.editor.backup

import com.ghostrun.core.io.BackupCodec
import com.ghostrun.core.io.BackupSettings
import com.ghostrun.core.io.GhostRunBackup
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.editor.launcher.LauncherSettings
import com.ghostrun.editor.launcher.LauncherSettingsStore
import com.ghostrun.editor.map.AmapWebConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 桌面端（启动器 + 路线编辑器）的备份与恢复。
 *
 * 备份范围与 Android 端保持同一份 JSON 结构（[GhostRunBackup]，schema=1），但桌面端
 * 只有两类用户数据：
 * - [LauncherSettingsStore] 的 `launcher.properties`：端口、开机自启、关窗收进托盘；
 * - 数据目录下的 `tracks` 子目录（每条路线一个 JSON）：完整路线库。
 *
 * 刻意不包含高德 Web Key / securityJsCode（`launcher.properties` 与 `data/amap.properties`
 * 里各存一份）。凭证属于本机环境配置，写进可分享的备份文件会泄露，恢复时也不该被别人的
 * 备份覆盖；因此 [createBackup] 不写、[restore] 不覆盖、[resetSettings] 不清除。
 *
 * 与 Android 的 `BackupStore` 一样，恢复前由 UI 让用户挑选「设置」「路线库」两项内容。
 */
class EditorBackupStore(
    /** 编辑器用户数据目录（含 `tracks/`），即 [com.ghostrun.editor.launcher.EditorData] 的结果。 */
    private val dataDir: File,
    private val appVersion: String = "",
    /** 可注入的 `launcher.properties`，单测用；生产环境就是平台配置目录里的那份。 */
    private val settingsFile: File = LauncherSettingsStore.file(),
) {

    private val tracksDir: File get() = File(dataDir, "tracks")

    /** 采集当前桌面端全部可迁移数据（不含凭证与运行状态）。 */
    fun createBackup(): GhostRunBackup {
        val settings = LauncherSettingsStore.load(settingsFile)
        return GhostRunBackup(
            appVersion = appVersion,
            createdAt = System.currentTimeMillis(),
            settings = BackupSettings(
                ints = linkedMapOf(
                    "apiPort" to settings.apiPort,
                    "webPort" to settings.webPort,
                    // 以前漏了 syncPort 与 language：备份恢复后同步端口退回默认、
                    // 界面语言退回 system，用户会以为「设置没恢复」。
                    "syncPort" to settings.syncPort,
                ),
                booleans = linkedMapOf(
                    "autoStart" to settings.autoStart,
                    "closeToTray" to settings.closeToTray,
                ),
                strings = linkedMapOf(
                    "language" to settings.language,
                ),
            ),
            library = readLibraryStrict(),
        )
    }

    /** 导出到 [target]（UTF-8 / 缩进 2 空格），返回本次写入的快照供 UI 提示。 */
    fun exportBackup(target: File): GhostRunBackup {
        val backup = createBackup()
        val json = BackupCodec.encode(backup)
        // 导出前校验：否则会产出「能导出却读不回来」的备份 —— 读取端限制 16 MB、
        // 恢复端限制 4096 条（见 BackupCodec.validateForRestore）。用同一份编码结果
        // 计算字节数，既避免二次编码，也保证校验的就是真正要写盘的内容。
        val bytes = json.toByteArray(Charsets.UTF_8).size.toLong()
        BackupCodec.validateForRestore(backup, bytes)?.let {
            throw IllegalArgumentException(it)
        }
        target.parentFile?.mkdirs()
        target.writeBytes(json.toByteArray(Charsets.UTF_8))
        return backup
    }

    /**
     * 读取并解码备份文件。
     *
     * @throws IllegalArgumentException 文件不存在、超过 16 MB、不是 GhostRun 备份或 schema 过新。
     */
    fun readBackup(source: File): GhostRunBackup {
        require(source.isFile) { "文件不存在：${source.name}" }
        if (source.length() > MAX_BACKUP_BYTES) {
            throw IllegalArgumentException("备份文件超过 16 MB，可能不是 GhostRun 备份")
        }
        val backup = BackupCodec.decode(source.readText(Charsets.UTF_8))
        // 读回后整体校验（含条数）：在恢复预览阶段就拦下超限备份，
        // 而不是等用户勾好设置、开始恢复才在中途抛错。
        BackupCodec.validateForRestore(backup, source.length())?.let {
            throw IllegalArgumentException(it)
        }
        return backup
    }

    /** 按用户勾选恢复设置 / 路线库；未勾选的部分保持原样。 */
    fun restore(backup: GhostRunBackup, restoreSettings: Boolean, restoreTracks: Boolean) {
        // 先整体校验再写任何东西：以前是「先 applySettings 写设置，再 replaceLibrary
        // 校验条数」，若路线超限抛错，设置已被改、库却没换，留下不一致的半状态。
        BackupCodec.validateForRestore(backup, null)?.let {
            throw IllegalArgumentException(it)
        }
        if (restoreTracks) {
            BackupCodec.validateLibraryForRestore(backup)?.let {
                throw IllegalArgumentException(it)
            }
        }
        if (!restoreSettings && !restoreTracks) return

        // 路线库先写进暂存目录（不改动现有库），设置也先记住旧值；
        // 任何一步失败都整体回滚，避免出现「设置已生效、路线库还是旧的」这种半恢复状态。
        val staging = if (restoreTracks) prepareLibrary(backup.library) else null
        val previousSettings = if (restoreSettings) {
            runCatching { LauncherSettingsStore.load(settingsFile) }.getOrNull()
        } else {
            null
        }
        try {
            if (restoreSettings) applySettings(backup.settings)
            if (staging != null) commitLibrary(staging)
        } catch (t: Throwable) {
            if (previousSettings != null) {
                runCatching { LauncherSettingsStore.save(settingsFile, previousSettings) }
            }
            if (staging != null) runCatching { staging.deleteRecursively() }
            throw t
        }
    }

    /** 只恢复默认设置：路线库与高德凭证都不动。 */
    fun resetSettings() {
        val current = LauncherSettingsStore.load(settingsFile)
        val defaults = LauncherSettings()
            .copy(
                amapKey = current.amapKey,
                amapSecurityJsCode = current.amapSecurityJsCode,
                // 重置设置不该把人踢回 OOBE：引导已经走过一遍，
                // 再走一遍会让用户以为装了个新版本。与 Android 端保留 OOBE 状态的规则一致。
                oobeDone = current.oobeDone,
            )
            .normalized()
        if (!LauncherSettingsStore.save(settingsFile, defaults)) {
            throw IllegalStateException("写入启动器设置失败：${settingsFile.absolutePath}")
        }
    }

    /** 清除全部本地数据：启动器设置、路线库、运行时高德配置。 */
    fun clearAllData() {
        runCatching { settingsFile.delete() }
        tracksDir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        runCatching { AmapWebConfig.runtimeFile(dataDir).delete() }
        // 必须一起删掉局域网配对令牌：留着的话「清除全部本地数据」之后，
        // 之前配过对的手机仍然免密连通这台电脑，用户以为已经断开了。
        // 调用方（LauncherController）还需要停掉内存里的 syncServer，
        // 否则 8790 端口继续监听、已配对设备照常握手。
        runCatching { File(dataDir, PAIRED_DEVICES_FILE).delete() }
    }

    /** 读盘组装路线库（坏文件跳过，与 API 的列表逻辑一致）。 */
    fun readLibrary(): TrackLibrary {
        val tracks = tracksDir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }
            ?.sortedBy { it.name }
            ?.mapNotNull { runCatching { TrackJsonCodec.decodeFile(it) }.getOrNull() }
            .orEmpty()
        return TrackLibrary(tracks = tracks).normalized()
    }

    /**
     * 备份导出专用的严格读取：任何一条路线读不出来就中止。
     *
     * [readLibrary] 为编辑器的「坏文件不影响列表」而静默跳过坏路线；备份不能这样——
     * 否则用户拿到一份提示成功、实际少了几条路线的备份，恢复时才发现数据缺口。
     */
    private fun readLibraryStrict(): TrackLibrary {
        val files = tracksDir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }
            ?: emptyArray<File>()
        val tracks = ArrayList<Track>(files.size)
        val failed = ArrayList<String>()
        for (file in files.sortedBy { it.name }) {
            val track = runCatching { TrackJsonCodec.decodeFile(file) }.getOrNull()
            if (track == null) failed += file.name else tracks += track
        }
        if (failed.isNotEmpty()) {
            throw IllegalStateException(
                "有 ${failed.size} 条路线读取失败，已中止导出（避免备份缺数据）：" +
                    failed.take(3).joinToString("、") +
                    if (failed.size > 3) " 等" else "",
            )
        }
        return TrackLibrary(tracks = tracks).normalized()
    }

    // ---------------- 内部 ----------------

    private fun applySettings(settings: BackupSettings) {
        val current = LauncherSettingsStore.load(settingsFile)
        val next = current.copy(
            apiPort = settings.ints["apiPort"] ?: current.apiPort,
            webPort = settings.ints["webPort"] ?: current.webPort,
            syncPort = settings.ints["syncPort"] ?: current.syncPort,
            autoStart = settings.booleans["autoStart"] ?: current.autoStart,
            closeToTray = settings.booleans["closeToTray"] ?: current.closeToTray,
            language = settings.strings["language"] ?: current.language,
        ).normalized()
        if (!LauncherSettingsStore.save(settingsFile, next)) {
            throw IllegalStateException("写入启动器设置失败：${settingsFile.absolutePath}")
        }
    }

    /**
     * 把新库写进暂存目录，**不动现有路线库**。
     *
     * 以前是「先删旧 json，再逐个写新 json」：中途磁盘满 / 某条路线编码抛异常 / 进程被杀，
     * 旧库已经没了、新库只写了一半 —— 用户原有路线全部丢失且无法回滚。
     * 现在任何写文件失败都只删暂存目录，旧库原封不动。
     */
    private fun prepareLibrary(library: TrackLibrary): File {
        val tracks = library.tracks
        if (tracks.size > MAX_TRACKS) {
            throw IllegalArgumentException("备份里的路线过多（${tracks.size} 条，上限 $MAX_TRACKS）")
        }
        val parent = tracksDir.parentFile ?: throw IllegalStateException("数据目录不可用：$dataDir")
        parent.mkdirs()
        val staging = File(parent, "tracks.restore-${System.currentTimeMillis()}")
        staging.mkdirs()

        try {
            val used = mutableSetOf<String>()
            tracks.forEachIndexed { index, track ->
                val base = sanitizeFileName(track.id.ifBlank { "track-${index + 1}" })
                var name = base
                var suffix = 2
                // Windows 磁盘不区分大小写：RunA / runa 都是同一个文件（P1-12）。
                while (name.lowercase() in used || File(staging, "$name.json").exists()) {
                    name = "$base-$suffix"
                    suffix++
                }
                used += name.lowercase()
                TrackJsonCodec.encodeToFile(track, File(staging, "$name.json"))
            }
        } catch (t: Throwable) {
            runCatching { staging.deleteRecursively() }
            throw t
        }
        return staging
    }

    /** 把已写好的暂存目录换上去；旧目录先挪走，失败时挪回来。 */
    private fun commitLibrary(staging: File) {
        val parent = staging.parentFile ?: throw IllegalStateException("数据目录不可用：$dataDir")
        val previous = File(parent, "tracks.old-${System.currentTimeMillis()}")
        // 旧目录挪走 → 新目录上位 → 成功后才删旧目录；任何一步失败都回滚
        val hadOld = tracksDir.exists()
        if (hadOld && !tracksDir.renameTo(previous)) {
            throw IllegalStateException("无法移开现有路线库：${tracksDir.absolutePath}")
        }
        if (!staging.renameTo(tracksDir)) {
            if (hadOld) runCatching { previous.renameTo(tracksDir) }
            throw IllegalStateException("无法替换路线库：${tracksDir.absolutePath}")
        }
        runCatching { previous.deleteRecursively() }
    }

    /** 与 EditorApiHandler 的规则一致：只留字母数字与 . _ -，最多 64 字符。 */
    private fun sanitizeFileName(s: String): String =
        s.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64).ifBlank { "track" }

    companion object {
        // 与手机端共用的上限（定义在 core，避免两端各写一份漂移）。
        const val MAX_BACKUP_BYTES = BackupCodec.MAX_BACKUP_BYTES
        const val MAX_TRACKS = BackupCodec.MAX_TRACKS

        /** 局域网配对令牌文件（与 LauncherController 构造 SyncPairing 时用的同一路径）。 */
        private const val PAIRED_DEVICES_FILE = "paired-devices.properties"

        /** 与手机端同一个命名规则，方便两端备份文件放在同一个目录里。 */
        fun defaultBackupFileName(now: Date = Date()): String =
            "GhostRun-backup-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(now)}.json"

        /**
         * 这份备份里对桌面端真正生效的设置项数量。
         *
         * Android 备份也带 settings，但键名不同；预览时只数桌面端认识的 6 个键，
         * 避免出现「显示 20 项设置，恢复后什么都没变」。
         */
        fun desktopSettingCount(backup: GhostRunBackup): Int {
            var count = 0
            if (backup.settings.ints.containsKey("apiPort")) count++
            if (backup.settings.ints.containsKey("webPort")) count++
            if (backup.settings.ints.containsKey("syncPort")) count++
            if (backup.settings.booleans.containsKey("autoStart")) count++
            if (backup.settings.booleans.containsKey("closeToTray")) count++
            if (backup.settings.strings.containsKey("language")) count++
            return count
        }
    }
}
