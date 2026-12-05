package com.ghostrun.core.route

/**
 * 多路线集合（不可变）。
 *
 * 取代原先 SettingsStore 里单条 `trackJson` 的承载方式：一个库持有任意多条
 * [Track]，外加一个当前选中路线 `activeTrackId`。所有增删改选都返回新实例，
 * 便于在 Compose 状态里做不可变更新，也方便 :core 侧写单测。
 *
 * 不变量：
 * - [activeTrackId] 尽量指向 [tracks] 中真实存在的 id；[normalized] 负责修复。
 * - 同一 id 在 [tracks] 中最多出现一次（[add] 遇到同 id 会替换）。
 */
data class TrackLibrary(
    val tracks: List<Track> = emptyList(),
    val activeTrackId: String? = null,
) {

    /** 当前选中路线；id 失效时回退首条，空库返回 null。 */
    val activeTrack: Track?
        get() = tracks.firstOrNull { it.id == activeTrackId } ?: tracks.firstOrNull()

    /** 修复 activeTrackId：指向不存在的 id 时回退到首条；空库保持 null。 */
    fun normalized(): TrackLibrary {
        if (tracks.isEmpty()) return copy(activeTrackId = null)
        if (tracks.any { it.id == activeTrackId }) return this
        return copy(activeTrackId = tracks.first().id)
    }

    /** 追加一条路线；同 id 视为替换。select=true 时同时选中它。 */
    fun add(track: Track, select: Boolean = true): TrackLibrary {
        val next = tracks.filterNot { it.id == track.id } + track
        return copy(
            tracks = next,
            activeTrackId = if (select) track.id else activeTrackId,
        )
    }

    /** 按 id 替换；不存在则追加。 */
    fun replace(track: Track): TrackLibrary =
        if (tracks.any { it.id == track.id }) {
            copy(tracks = tracks.map { if (it.id == track.id) track else it })
        } else {
            add(track)
        }

    /** 删除一条路线；若删的是当前选中项，回退到剩余首条（没有则 null）。 */
    fun remove(id: String): TrackLibrary {
        val next = tracks.filterNot { it.id == id }
        val newActive = if (activeTrackId != id) activeTrackId else next.firstOrNull()?.id
        return copy(tracks = next, activeTrackId = newActive).normalized()
    }

    /** 选中一条存在的路线；不存在则不变。 */
    fun select(id: String): TrackLibrary =
        if (tracks.any { it.id == id }) copy(activeTrackId = id) else this

    /** 重命名；name 去空白后为空则用「未命名路线」。 */
    fun rename(id: String, name: String): TrackLibrary {
        val safe = name.trim().ifBlank { "未命名路线" }
        return copy(tracks = tracks.map { if (it.id == id) it.copy(name = safe) else it })
    }
}
