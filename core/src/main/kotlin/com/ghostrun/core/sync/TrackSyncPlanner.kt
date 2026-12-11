package com.ghostrun.core.sync

/**
 * 同步时一条路线的元数据：两端只交换这些，真正的内容按需单独取。
 *
 * `hash` 由 [TrackFingerprint] 计算，两端算法一致才能比较。
 */
data class SyncTrackMeta(
    val id: String,
    val name: String,
    val hash: String,
    val pointCount: Int,
)

enum class TrackSyncDirection { PULL, PUSH }

data class TrackSyncAction(
    val direction: TrackSyncDirection,
    val id: String,
    val name: String,
    /** 远端当前指纹；推之前要带上它做乐观锁，[TrackSyncDirection.PUSH] 才有值。 */
    val remoteHash: String?,
    /** 本地当前指纹；拉之前用来记录同步基线。 */
    val localHash: String?,
)

/**
 * 一次同步的计划。
 *
 * [conflicts] 是「两端都改过、且改的不是同一个基线」的路线 id——这类不做自动合并，
 * 留给用户决定，同步本身继续处理其它路线。
 */
data class TrackSyncPlan(
    val pulls: List<TrackSyncAction>,
    val pushes: List<TrackSyncAction>,
    val conflicts: List<String>,
    /** 两端一致、无需传输的条数（含「一端删了但另一端没改」的情况）。 */
    val unchanged: Int,
    /** 两端已经一致、可以刷新同步基线的 id → hash。 */
    val synced: Map<String, String>,
) {
    val transferCount: Int get() = pulls.size + pushes.size
    val isEmpty: Boolean get() = transferCount == 0 && conflicts.isEmpty()
}

/**
 * 路线库双向同步的纯决策函数（PR-C2）。
 *
 * 输入只有三份元数据：本地、远端、上次同步成功的基线 [lastSynced]（id → 当时的 hash）。
 * 三条规则覆盖全部组合：
 *
 * | 本地 | 远端 | 判定 |
 * |---|---|---|
 * | 变了 | 没变（等于基线） | PUSH |
 * | 没变（等于基线） | 变了 | PULL |
 * | 都变了且不相等 | — | 冲突，不动 |
 * | 只有一端有，且从未同步 | — | 有的一端推给另一端 |
 *
 * 删除在 C2 不传播：一端删掉、另一端没改时保持现状（`unchanged`），
 * 避免「手机清空数据」被误当成「删掉电脑上所有路线」。删除语义留给 C3。
 *
 * 例外：[pushMissingRemote] 为 `true`（手机端用户明确选择「推送到电脑」）时，
 * 电脑上缺失的本地路线一律重新推送，不再尊重电脑端的删除；双向同步（`BOTH`）保持 `false`，
 * 删除仍然不传播。
 */
object TrackSyncPlanner {

    fun plan(
        local: List<SyncTrackMeta>,
        remote: List<SyncTrackMeta>,
        lastSynced: Map<String, String>,
        pushMissingRemote: Boolean = false,
    ): TrackSyncPlan {
        val localById = local.associateBy { it.id }
        val remoteById = remote.associateBy { it.id }
        val pulls = ArrayList<TrackSyncAction>()
        val pushes = ArrayList<TrackSyncAction>()
        val conflicts = ArrayList<String>()
        val synced = LinkedHashMap<String, String>()
        var unchanged = 0

        val ids = (localById.keys + remoteById.keys).sorted()
        for (id in ids) {
            val l = localById[id]
            val r = remoteById[id]
            val base = lastSynced[id]
            when {
                l != null && r != null -> when {
                    l.hash == r.hash -> {
                        unchanged++
                        synced[id] = l.hash
                    }
                    // 本地没动 → 远端改过，拉下来
                    base == l.hash -> pulls += TrackSyncAction(
                        TrackSyncDirection.PULL, id, r.name, remoteHash = r.hash, localHash = l.hash,
                    )
                    // 远端没动 → 本地改过，推上去
                    base == r.hash -> pushes += TrackSyncAction(
                        TrackSyncDirection.PUSH, id, l.name, remoteHash = r.hash, localHash = l.hash,
                    )
                    else -> conflicts += id
                }

                l != null -> when {
                    // 用户明确选择「推送到电脑」时，电脑上缺失的本地路线一律重新推送
                    pushMissingRemote -> pushes += TrackSyncAction(
                        TrackSyncDirection.PUSH, id, l.name, remoteHash = null, localHash = l.hash,
                    )
                    // 远端没有、也从没同步过：本地新录的路线，推给电脑
                    base == null -> pushes += TrackSyncAction(
                        TrackSyncDirection.PUSH, id, l.name, remoteHash = null, localHash = l.hash,
                    )
                    // 电脑删了、本地没改：尊重删除
                    base == l.hash -> unchanged++
                    else -> conflicts += id
                }

                r != null -> when {
                    base == null -> pulls += TrackSyncAction(
                        TrackSyncDirection.PULL, id, r.name, remoteHash = r.hash, localHash = null,
                    )
                    // 本地删了、电脑没改：C2 不传播删除
                    base == r.hash -> unchanged++
                    else -> conflicts += id
                }
            }
        }
        return TrackSyncPlan(pulls, pushes, conflicts, unchanged, synced)
    }
}
