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

    /** id -> 文件/路线索引。批量新增时不再每条重扫全库解码（P2-03）。 */
    private var index: MutableMap<String, Entry>? = null
    private var indexSignature: String = ""

    sealed interface WriteResult {
        data class Ok(val hash: String) : WriteResult
        data class Conflict(val currentHash: String) : WriteResult
        data class Invalid(val message: String) : WriteResult
    }

    private data class Entry(val file: File, val track: Track)

    /** 列表只回元数据：手机据此判断该拉、该推还是冲突，不传点序列。 */
    fun list(): List<SyncTrackMeta> = synchronized(lock) {
        ensureIndex().values.map { entry ->
            val track = entry.track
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

        val target = try {
            existing?.file ?: allocateFile(id)
        } catch (t: Throwable) {
            return SyncTrackStore.WriteResult.Invalid("分配路线文件失败：${t.message ?: t.javaClass.simpleName}")
        }
        val isNewFile = existing == null
        val hash = TrackFingerprint.of(track)
        return try {
            writeAtomically(track, target)
            index?.set(id, Entry(target, track))
            indexSignature = directorySignature()
            SyncTrackStore.WriteResult.Ok(hash)
        } catch (t: Throwable) {
            if (isNewFile) runCatching { target.delete() }
            SyncTrackStore.WriteResult.Invalid("写盘失败：${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun directorySignature(): String =
        tracksDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("json", ignoreCase = true) }
            ?.sortedBy { it.name }
            ?.joinToString("|") { "${it.name}:${it.length()}:${it.lastModified()}" }
            .orEmpty()

    /**
     * 取当前索引；目录列表的特征（文件名/大小/mtime）变了就整索引重建。
     * 编辑器会在本类之外直接改文件，不能永久相信旧缓存。
     */
    private fun ensureIndex(): MutableMap<String, Entry> {
        val signature = directorySignature()
        val cached = index
        if (cached != null && signature == indexSignature) return cached
        val fresh = LinkedHashMap<String, Entry>()
        val files = tracksDir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }
            ?: emptyArray<File>()
        for (file in files.sortedBy { it.name }) {
            val track = runCatching { TrackJsonCodec.decodeFile(file) }.getOrNull() ?: continue
            // 同一 id 出现在多个文件里时只认排序最前的那份，与编辑器列表行为一致
            if (!fresh.containsKey(track.id)) fresh[track.id] = Entry(file, track)
        }
        index = fresh
        indexSignature = signature
        return fresh
    }

    /** 按 id 找一条路线：走内存索引；不用为每条新路线重读整库。 */
    private fun findEntry(id: String): Entry? = ensureIndex()[id]

    /**
     * 文件名规则与 [com.ghostrun.editor.backup.EditorBackupStore] 的落盘逻辑保持一致。
     *
     * Windows 文件名不分大小写：只用区分大小写的 Set 会把 runa.json 写到 RunA.json 上。
     * 这里用 lowercase 比较，并落到 [Files.createFile] 的排他创建——真有并发抢同一名时
     * 只有一方成功，失败方继续加后缀，绝不覆盖原文件（P1-12）。
     */
    private fun allocateFile(id: String): File {
        tracksDir.mkdirs()
        val base = sanitizeFileName(id)
        val usedLower = tracksDir.listFiles()
            ?.filter { it.isFile }
            ?.mapTo(HashSet()) { it.name.lowercase() }
            ?: HashSet()
        var name = base
        var suffix = 2
        while (true) {
            val candidate = File(tracksDir, "$name.json")
            if (candidate.name.lowercase() !in usedLower) {
                try {
                    Files.createFile(candidate.toPath())
                    return candidate
                } catch (_: java.nio.file.FileAlreadyExistsException) {
                    // 并发创建的同名文件：继续试下一个后缀。
                } catch (t: Throwable) {
                    throw t
                }
            }
            name = "$base-$suffix"
            suffix++
        }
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
