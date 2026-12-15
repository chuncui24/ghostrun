package com.ghostrun.editor.sync

import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.sync.SyncTrackMeta
import com.ghostrun.core.sync.TrackFingerprint
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 手机同步用的路线库读写（PR-C2）。
 *
 * 数据面与编辑器共用同一个 `dataDir/tracks` 目录（一条路线一个 JSON 文件）。
 * 不维护跨请求的长生命周期索引（编辑器也会直接动这些文件，索引容易失效），
 * 但按 id 读取时先按「文件名 = 净化后的 id」直接定位单条文件：
 * 这正是 [allocateFile] 与编辑器落盘的命名规则。只有命中不了（同名冲突加了后缀、
 * 或文件被外部改名）才退回全目录扫描，避免全量拉取时每条路线都重新解码整个库（O(N²)）。
 *
 * 写入带乐观锁：手机 push 时带上「我看到的远端指纹」[baseHash]，
 * 与磁盘当前内容不一致就返回 [WriteResult.Conflict]，由手机重新规划，避免静默覆盖
 * 电脑上刚改过的路线。
 */
class SyncTrackStore(private val dataDir: File) {

    private val tracksDir: File get() = File(dataDir, "tracks")

    private val lock = Any()

    sealed interface WriteResult {
        data class Ok(val hash: String) : WriteResult
        data class Conflict(val currentHash: String) : WriteResult
        data class Invalid(val message: String) : WriteResult
    }

    private data class Entry(val file: File, val track: Track)

    /** 列表只回元数据：手机据此判断该拉、该推还是冲突，不传点序列。 */
    fun list(): List<SyncTrackMeta> = synchronized(lock) {
        readAll().map { (_, track) ->
            SyncTrackMeta(
                id = track.id,
                name = track.name,
                hash = TrackFingerprint.of(track),
                pointCount = track.points.size,
            )
        }.sortedWith(compareBy({ it.name }, { it.id }))
    }

    fun read(id: String): Track? = synchronized(lock) {
        findEntry(id)?.track
    }

    fun write(id: String, track: Track, baseHash: String?): WriteResult = synchronized(lock) {
        if (track.id != id) return SyncTrackStore.WriteResult.Invalid("路线 id 与路径不一致")
        if (track.points.size > MAX_POINTS) {
            return SyncTrackStore.WriteResult.Invalid("路线点数过多（${track.points.size}，上限 $MAX_POINTS）")
        }
        if (track.name.length > MAX_NAME_LENGTH) {
            return SyncTrackStore.WriteResult.Invalid("路线名过长（上限 $MAX_NAME_LENGTH 字符）")
        }

        val existing = findEntry(id)
        val currentHash = existing?.let { TrackFingerprint.of(it.track) }
        if (currentHash != null) {
            if (baseHash.isNullOrBlank()) {
                // 首次同步（手机那边没有基线）但电脑端已存在同 id 的路线：
                // 内容不同就不能静默覆盖——那是把用户在电脑上改过的东西直接抹掉。
                // 报冲突让手机重新规划，而不是赌「手机的一定更新」。
                if (currentHash != TrackFingerprint.of(track)) {
                    return SyncTrackStore.WriteResult.Conflict(currentHash)
                }
            } else if (currentHash != baseHash) {
                return SyncTrackStore.WriteResult.Conflict(currentHash)
            }
        } else if (!baseHash.isNullOrBlank()) {
            // 手机以为电脑上有这条、实际已经没了：同样按冲突处理，让它重新规划
            return SyncTrackStore.WriteResult.Conflict(currentHash = "")
        }

        // 只列举文件名即可，不需要为「分配新文件名」解码整个库。
        val usedNames = tracksDir.listFiles()
            ?.map { it.name }
            ?.toSet()
            .orEmpty()
        val target = existing?.file ?: allocateFile(id, usedNames)
        val hash = TrackFingerprint.of(track)
        return try {
            writeAtomically(track, target)
            SyncTrackStore.WriteResult.Ok(hash)
        } catch (t: Throwable) {
            SyncTrackStore.WriteResult.Invalid("写盘失败：${t.message ?: t.javaClass.simpleName}")
        }
    }

    /** 按 id 找一条路线：先按文件命名规则直接定位，失败再退回全目录扫描。 */
    private fun findEntry(id: String): Entry? {
        val direct = File(tracksDir, "${sanitizeFileName(id)}.json")
        if (direct.isFile) {
            val track = runCatching { TrackJsonCodec.decodeFile(direct) }.getOrNull()
            if (track?.id == id) return Entry(direct, track)
        }
        return readAll().firstOrNull { it.track.id == id }
    }

    private fun readAll(): List<Entry> {
        val files = tracksDir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }
            ?: return emptyList()
        val out = ArrayList<Entry>(files.size)
        val seen = HashSet<String>(files.size)
        for (file in files.sortedBy { it.name }) {
            val track = runCatching { TrackJsonCodec.decodeFile(file) }.getOrNull() ?: continue
            // 同一 id 出现在多个文件里时只认排序最前的那份，与编辑器列表行为一致
            if (seen.add(track.id)) out += Entry(file, track)
        }
        return out
    }

    /** 文件名规则与 [com.ghostrun.editor.backup.EditorBackupStore] 的落盘逻辑保持一致。 */
    private fun allocateFile(id: String, usedNames: Set<String>): File {
        val base = sanitizeFileName(id)
        var name = base
        var suffix = 2
        while ("$name.json" in usedNames) {
            name = "$base-$suffix"
            suffix++
        }
        tracksDir.mkdirs()
        return File(tracksDir, "$name.json")
    }

    private fun sanitizeFileName(id: String): String =
        id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64).ifBlank { "track" }

    /** 先写临时文件再替换：中途崩掉也不会留下半截 JSON 让编辑器读不出来。 */
    private fun writeAtomically(track: Track, target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        TrackJsonCodec.encodeToFile(track, tmp)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Throwable) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val MAX_POINTS = 200_000
        const val MAX_NAME_LENGTH = 120
    }
}
