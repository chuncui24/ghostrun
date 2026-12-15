package com.ghostrun.app.data

import com.ghostrun.core.route.TrackLibrary

/**
 * 路线库写盘的并发协调（修复「同步拉入的新路线被旧保存任务抹掉」）。
 *
 * 背景：用户编辑（`MainViewModel.saveLibraryState`）、跨端同步（`TrackSyncEngine`）、
 * 备份恢复 / 清除数据（`BackupStore`）三条路径都写同一份 `tracks_json`。它们虽然
 * 共用 [SYNC_LOCK]，但保存任务的整库快照是在**锁外**捕获、到锁内才写回的。于是有：
 *
 * ```
 * 用户改 A（快照 {A'} 排队但还没落盘）
 *   → 同步持锁读盘 {A}、拉入 B、写盘 {A,B}、记录 B 基线、释放锁
 *   → 保存任务拿锁，把过期的 {A'} 整库写回 —— B 消失
 *   → 下次同步：B 有基线且远端未改 → TrackSyncPlanner 判为「本地已删、不传播」→ 永不重拉
 * ```
 *
 * 方案：用两个单调递增的「世代」标记整库级变更，保存任务在**锁内**落盘前据此决策：
 * - [invalidateGeneration] 变化（备份恢复 / 清除数据）：旧快照完全作废，直接丢弃写入；
 * - [mergeGeneration] 变化（同步拉入了新路线）：旧快照已过期，改为「以当前磁盘库为底、
 *   按 id 覆盖快照里的路线」，既保住新拉入的路线，也不丢用户刚才的编辑；
 * - 都没变：快照仍有效，整库写回（保留删除、排序语义）。
 *
 * 两个计数器的 `++` 只在 [SYNC_LOCK] 内调用（写盘被串行化），`current()` 在锁外读取，
 * 用 `@Volatile` 保证可见性。决策与合并都是纯函数，便于单测覆盖竞态分支。
 */
internal object LibraryWriteCoordinator {

    data class Generations(val merge: Long, val invalidate: Long)

    enum class Decision {
        /** 世代未变：快照有效，整库写回。 */
        WRITE_SNAPSHOT,
        /** 同步期间发生过拉取：把快照按 id 合并进当前磁盘库。 */
        MERGE_INTO_DISK,
        /** 恢复 / 清空后：旧快照作废，本次写入丢弃。 */
        DROP,
    }

    @Volatile
    private var mergeGeneration: Long = 0L

    @Volatile
    private var invalidateGeneration: Long = 0L

    fun current(): Generations = Generations(mergeGeneration, invalidateGeneration)

    /** 同步成功拉入路线并落盘后调用（须持有 SYNC_LOCK）。 */
    fun notePulledLocked() {
        mergeGeneration++
    }

    /** 备份恢复 / 清除数据整库替换后调用（须持有 SYNC_LOCK）。 */
    fun noteReplacedLocked() {
        invalidateGeneration++
    }

    /** 纯函数：根据捕获时与落盘时的世代决定如何处理一份保存快照。 */
    fun decide(captured: Generations, current: Generations): Decision = when {
        captured.invalidate != current.invalidate -> Decision.DROP
        captured.merge != current.merge -> Decision.MERGE_INTO_DISK
        else -> Decision.WRITE_SNAPSHOT
    }

    /**
     * 以 [disk] 为底，只把用户本次真正动过的路线按 id 覆盖进去。
     *
     * 不能整份快照覆盖：[snapshot] 是用户在锁外捕获的整库副本，里面没改过的路线
     * 是同步发生前的旧版本。如果全量覆盖，就会出现「用户只改了 A，却把同步刚拉入的
     * 新版 B 写回旧 B」——下一次同步再把旧 B 当成手机本地修改反向推给电脑。
     *
     * - [changedIds]：会话/本次改动涉及、需要写回快照版本的路线 id（含新建）；
     * - [deletedIds]：本次删掉的路线 id，合并时一并去掉（删除同样是用户意图）。
     *
     * 磁盘上存在、快照里没有、也不在 [deletedIds] 里的路线（同步刚拉入的）得以保留。
     * 选中项以用户快照为准（快照里的 active id 在合并结果中存在时）。
     *
     * [preferredOrder] 是拖拽后的路线 id 顺序（仅当用户本轮改过顺序时传）。先按它
     * 重排仍在的路线，磁盘新拉入的路线按原顺序追加在后面：否则合并会把拖拽结果
     * 悄悄退回磁盘旧顺序。
     */
    fun merge(
        disk: TrackLibrary,
        snapshot: TrackLibrary,
        changedIds: Set<String>,
        deletedIds: Set<String> = emptySet(),
        preferredOrder: List<String> = emptyList(),
    ): TrackLibrary {
        var merged = disk
        for (id in deletedIds) merged = merged.remove(id)
        for (track in snapshot.tracks) {
            if (track.id in changedIds) merged = merged.replace(track)
        }
        if (preferredOrder.isNotEmpty()) {
            val byId = merged.tracks.associateBy { it.id }
            val ordered = preferredOrder.distinct().mapNotNull { byId[it] }
            val orderedIds = ordered.mapTo(HashSet()) { it.id }
            merged = merged.copy(tracks = ordered + merged.tracks.filterNot { it.id in orderedIds })
        }
        val active = snapshot.activeTrackId
            ?.takeIf { id -> merged.tracks.any { it.id == id } }
            ?: merged.activeTrackId
        return merged.copy(activeTrackId = active).normalized()
    }
}
