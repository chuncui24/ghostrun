package com.ghostrun.app.data

/**
 * 配置落盘的节流器（修复排查报告第 6 项「设置退后台回滚」）。
 *
 * 滑条每帧都会回调 [onValueChanged]，不能每帧写盘 + 重启前台服务，所以做节流：
 * 距上次落盘超过 [intervalMs] 就立即写，否则延迟到窗口末尾补一次。切后台 /
 * 起服务前用 [flush] 把还挂着的最后一次值立刻落盘，避免丢最终值。
 *
 * 旧实现（散落在 MainViewModel 里）的 bug：延迟任务执行后没有清掉持有它的字段，
 * 立即写入分支也没清。于是出现
 * ```
 * 写 A → 排 B → B 延迟执行（字段仍指向 B）→ 立即写 C → 切后台 flush 又把 B 跑一次
 * ```
 * 最后一次落盘是过期的 B，把 C 回滚掉。
 *
 * 本类把三条路径统一到 [clearPending]：提交新值、立即写入、延迟任务执行、flush、
 * cancel 都会清空待办引用。因此任何时刻待办最多一个、且一定是最新值；已被取消
 * 的延迟任务即便因队列竞态残留一次回调，也会因 `pendingTask !== this` 被丢弃。
 *
 * 与 Android 解耦（泛型 + 注入时钟/调度），便于用可控时钟写时序回归测试。
 *
 * @param intervalMs 节流窗口
 * @param now 单调时钟（毫秒），生产传 `SystemClock.elapsedRealtime()`
 * @param postDelayed 延迟投递，生产传 `handler::postDelayed`
 * @param removeCallbacks 撤销投递，生产传 `handler::removeCallbacks`
 * @param persist 真正落盘（+ 推给 Service）
 */
class ConfigPersistThrottle<T>(
    private val intervalMs: Long,
    private val now: () -> Long,
    private val postDelayed: (Runnable, Long) -> Unit,
    private val removeCallbacks: (Runnable) -> Unit,
    private val persist: (T) -> Unit,
) {
    private var pendingTask: Runnable? = null
    private var pendingValue: T? = null
    private var lastPersistAt = 0L

    /** 配置变化：窗口内合并成一次延迟写入，窗口外立即写入。 */
    @Synchronized
    fun onValueChanged(value: T) {
        cancelPending()
        val elapsed = now() - lastPersistAt
        if (elapsed >= intervalMs) {
            lastPersistAt = now()
            persist(value)
            return
        }
        val task = object : Runnable {
            override fun run() {
                // 只执行仍是「当前待办」的任务。若它已被后续提交取消/替换，
                // 即使队列里残留一次回调（removeCallbacks 竞态）也必须丢弃。
                if (pendingTask !== this) return
                clearPending()
                lastPersistAt = now()
                persist(value)
            }
        }
        pendingTask = task
        pendingValue = value
        postDelayed(task, intervalMs)
    }

    /** 把还挂着的最后一次配置立刻落盘；没有待办时不写。 */
    @Synchronized
    fun flush() {
        val value = pendingValue ?: return
        cancelPending()
        lastPersistAt = now()
        persist(value)
    }

    /** 丢弃待办（ViewModel 销毁时调用），避免销毁后回调写盘。 */
    @Synchronized
    fun cancel() {
        cancelPending()
    }

    private fun cancelPending() {
        pendingTask?.let { removeCallbacks(it) }
        clearPending()
    }

    private fun clearPending() {
        pendingTask = null
        pendingValue = null
    }
}
