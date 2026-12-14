package com.ghostrun.app.data

import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.sync.SyncTrackMeta
import com.ghostrun.core.sync.TrackFingerprint
import com.ghostrun.core.sync.TrackSyncPlanner

/** 一次路线同步的结果，直接拿去渲染一行提示。 */
data class TrackSyncOutcome(
    val pulled: Int = 0,
    val pushed: Int = 0,
    val conflicts: List<String> = emptyList(),
    val failures: List<String> = emptyList(),
    /** 本次实际上传的手机日志行数（仅 `UPLOAD_LOGS` 模式）。 */
    val uploadedLogs: Int = 0,
    /** 失败原因是「连不上电脑」而不是电脑返回的业务错误。 */
    val offline: Boolean = false,
    val localCount: Int = 0,
    val unchanged: Int = 0,
) {
    val ok: Boolean get() = failures.isEmpty()

    fun summary(mode: TrackSyncMode = TrackSyncMode.BOTH): String = buildString {
        if (failures.isNotEmpty() && pulled == 0 && pushed == 0 && uploadedLogs == 0 && conflicts.isEmpty()) {
            append("同步失败：").append(failures.first())
            if (failures.size > 1) append("（另有 ${failures.size - 1} 条）")
            return@buildString
        }
        append(
            when (mode) {
                TrackSyncMode.PULL -> "手机拉取 $pulled 条"
                TrackSyncMode.PUSH -> when {
                    pushed == 0 && conflicts.isEmpty() && failures.isEmpty() && localCount == 0 ->
                        "手机上还没有路线可推送"
                    pushed == 0 && conflicts.isEmpty() && failures.isEmpty() ->
                        "电脑上已是最新，无需推送（$unchanged 条两端一致）"
                    else -> "手机推送 $pushed 条"
                }
                TrackSyncMode.UPLOAD_LOGS -> "已上传运行日志（$uploadedLogs 行）"
                TrackSyncMode.BOTH -> "同步完成：拉取 $pulled 条、推送 $pushed 条"
            },
        )
        if (conflicts.isNotEmpty()) {
            append("；").append(conflicts.size).append(" 条两端都改过，已跳过：")
                .append(conflicts.take(3).joinToString("、"))
            if (conflicts.size > 3) append(" 等")
        }
        if (failures.isNotEmpty()) {
            append("；").append(failures.size).append(" 条失败：").append(failures.first())
        }
    }
}

/** 同步方向（手机视角）：电脑端发命令时用它决定只推、只拉还是双向。 */
enum class TrackSyncMode(val wire: String) {
    BOTH("both"),
    PUSH("push"),
    PULL("pull"),
    UPLOAD_LOGS("upload_logs"),
    ;

    companion object {
        fun fromWire(value: String): TrackSyncMode =
            entries.firstOrNull { it.wire == value } ?: BOTH
    }
}

/**
 * 路线库的跨线程互斥锁。
 *
 * 不只串行化多个 `run()`：`MainViewModel.saveLibraryState()` 在 persistExecutor 上
 * 写 `tracks_json` 时也必须拿同一把锁，否则「同步读库 → 用户改路线 → 同步把旧快照
 * 写回」会静默丢掉用户的修改。
 */
internal val SYNC_LOCK = Any()

/**
 * 手机侧的路线库同步执行器（PR-C2）。
 *
 * 决策在 [TrackSyncPlanner] 里（纯函数、有单测），这里只负责「按计划发请求、写回本地」：
 * - 拉取：`GET /api/sync/tracks/{id}`，解码后替换本地同 id 路线；
 * - 推送：`PUT /api/sync/tracks/{id}`，带上上次同步基线做乐观锁，409 就记为冲突；
 * - 基线：每成功一条就更新 `id → 指纹`，下次同步靠它区分「谁改的」。
 *
 * [mode] 支持单向：电脑点「推送到手机」时手机只 PULL，点「从手机拉取」时只 PUSH；
 * 手机设置页的手动同步是 BOTH。
 *
 * 删除不传播（C2 约定）：本地删掉、电脑没改时什么都不做，避免把手机清库当成批量删除。
 */
class TrackSyncEngine(
    private val settings: SettingsStore,
    private val sync: SyncStore,
) {

    fun run(mode: TrackSyncMode = TrackSyncMode.BOTH): TrackSyncOutcome = synchronized(SYNC_LOCK) {
        runLocked(mode)
    }

    private fun runLocked(mode: TrackSyncMode): TrackSyncOutcome {
        if (!sync.isPaired) return TrackSyncOutcome(failures = listOf("还没有配对，先在上面填地址和配对码"))

        val host = sync.host
        val port = sync.port
        val token = sync.token

        if (mode == TrackSyncMode.UPLOAD_LOGS) {
            val content = AppLogCollector.collect()
            return when (
                val res = SyncClient.uploadLogs(
                    host = host,
                    port = port,
                    token = token,
                    appVersion = com.ghostrun.app.BuildConfig.VERSION_NAME,
                    content = content,
                )
            ) {
                is SyncResult.Ok -> TrackSyncOutcome(uploadedLogs = res.value)
                is SyncResult.Err -> TrackSyncOutcome(failures = listOf(res.message), offline = res.offline)
            }
        }

        val endpoint = "$host:$port"

        var library = runCatching {
            TrackJsonCodec.decodeLibrary(settings.tracksJson.orEmpty())
        }.getOrElse { TrackLibrary() }.normalized()

        val localMeta = library.tracks.map {
            SyncTrackMeta(
                id = it.id,
                name = it.name,
                hash = TrackFingerprint.of(it),
                pointCount = it.points.size,
            )
        }

        val remote = when (val result = SyncClient.tracks(host, port, token)) {
            is SyncResult.Err -> return TrackSyncOutcome(
                failures = listOf(result.message),
                offline = result.offline,
            )
            is SyncResult.Ok -> result.value
        }
        if (remote.schema != SyncClient.SCHEMA_VERSION) {
            return TrackSyncOutcome(
                failures = listOf("电脑端路线库格式是 v${remote.schema}，手机只认 v${SyncClient.SCHEMA_VERSION}，请把两端都更新"),
            )
        }

        val lastSynced = sync.loadLastSynced(endpoint)
        val remoteMeta = remote.tracks.map {
            SyncTrackMeta(id = it.id, name = it.name, hash = it.hash, pointCount = it.pointCount)
        }
        val plan = TrackSyncPlanner.plan(
            localMeta,
            remoteMeta,
            lastSynced,
            pushMissingRemote = mode == TrackSyncMode.PUSH,
        )
        val baselines = lastSynced.toMutableMap()
        baselines.putAll(plan.synced)

        val failures = mutableListOf<String>()
        var pulled = 0
        var pushed = 0
        var offline = false
        val conflicts = plan.conflicts.toMutableList()

        if (mode != TrackSyncMode.PUSH) {
            for (action in plan.pulls) {
                when (val result = SyncClient.track(host, port, token, action.id)) {
                    is SyncResult.Err -> {
                        failures += "${action.name}：${result.message}"
                        offline = offline || result.offline
                    }
                    is SyncResult.Ok -> {
                        val track = runCatching { TrackJsonCodec.decode(result.value.json) }.getOrNull()
                        if (track == null || track.id != action.id) {
                            failures += "${action.name}：电脑端返回的路线解析失败"
                        } else {
                            library = library.replace(track)
                            baselines[track.id] = result.value.hash.ifBlank { TrackFingerprint.of(track) }
                            pulled++
                        }
                    }
                }
            }
        }

        if (mode != TrackSyncMode.PULL) {
            for (action in plan.pushes) {
                val track = library.tracks.firstOrNull { it.id == action.id } ?: continue
                val result = SyncClient.pushTrack(
                    host = host,
                    port = port,
                    token = token,
                    id = track.id,
                    baseHash = action.remoteHash,
                    trackJson = TrackJsonCodec.encode(track),
                )
                when (result) {
                    is PushTrackResult.Ok -> {
                        baselines[track.id] = result.hash.ifBlank { TrackFingerprint.of(track) }
                        pushed++
                    }

                    is PushTrackResult.Conflict -> conflicts += action.name
                    is PushTrackResult.Err -> {
                        failures += "${action.name}：${result.message}"
                        offline = offline || result.offline
                    }
                }
            }
        }

        // 只有真的拉到了路线才写回：只推送时本地库根本没变，写回等于用「同步开始时
        // 读到的旧快照」覆盖用户在这期间做的编辑。
        if (pulled > 0) {
            persist(library)
            // 整库刚被同步改写：递增 merge 世代，让此前捕获旧快照、仍在排队的用户保存
            // 任务在落盘前改为「合并进磁盘当前库」，避免抹掉这里新拉入的路线。
            LibraryWriteCoordinator.notePulledLocked()
        }
        // 基线即使这次没传输也要落盘：首次同步时「两端一致」的路线靠它建立基线
        sync.saveLastSynced(endpoint, baselines)

        return TrackSyncOutcome(
            pulled = pulled,
            pushed = pushed,
            conflicts = conflicts.distinct(),
            failures = failures,
            offline = offline,
            localCount = library.tracks.size,
            unchanged = plan.unchanged,
        )
    }

    /** 与 [com.ghostrun.app.MainViewModel.saveLibraryState] 同一套落盘规则（含旧字段兼容）。 */
    private fun persist(library: TrackLibrary) {
        val normalized = library.normalized()
        settings.tracksJson = TrackJsonCodec.encodeLibrary(normalized)
        settings.activeTrackId = normalized.activeTrackId
        settings.trackJson = normalized.activeTrack?.let { TrackJsonCodec.encode(it) }
    }
}
