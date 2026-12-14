package com.ghostrun.app.data

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 配置落盘节流的时序回归（排查报告第 6 项「设置退后台回滚」）。
 *
 * 用可控时钟 + 手动执行的任务队列复现并发时序，验证退后台 flush 不会把
 * 刚写进去的新值回滚成过期的旧值。
 */
class ConfigPersistThrottleTest {

    private class Harness {
        var now = 0L
        /** 待执行的延迟任务：(任务, 应触发时刻)。 */
        val queue = LinkedHashMap<Runnable, Long>()
        val persisted = mutableListOf<String>()

        fun throttle(interval: Long = 200L) = ConfigPersistThrottle<String>(
            intervalMs = interval,
            now = { now },
            postDelayed = { task, delay -> queue[task] = now + delay },
            removeCallbacks = { task -> queue.remove(task) },
            persist = { persisted.add(it) },
        )

        /** 执行所有到期的延迟任务；返回是否有任务被执行。 */
        fun runDue(): Boolean {
            var ran = false
            // 拷贝键，避免任务执行时修改队列导致并发修改异常
            for (task in queue.keys.toList()) {
                val dueAt = queue[task] ?: continue
                if (dueAt <= now) {
                    queue.remove(task)
                    task.run()
                    ran = true
                }
            }
            return ran
        }
    }

    @Test
    fun `flush after immediate write does not replay stale delayed value`() {
        // 精确复现报告的时序：最后一次落盘必须是 C，不能是 B。
        val h = Harness()
        val t = h.throttle()

        h.now = 1000L
        t.onValueChanged("A")          // 距上次足够久 → 立即写 A
        assertEquals(listOf("A"), h.persisted)

        h.now = 1050L
        t.onValueChanged("B")          // 窗口内 → 排延迟写 B
        assertEquals(listOf("A"), h.persisted) // 还没落盘
        assertEquals(1, h.queue.size)

        h.now = 1250L
        h.runDue()                     // 延迟任务执行 → 写 B
        assertEquals(listOf("A", "B"), h.persisted)

        h.now = 1800L
        t.onValueChanged("C")          // 距上次 550ms → 立即写 C
        assertEquals(listOf("A", "B", "C"), h.persisted)

        h.now = 2500L
        t.flush()                      // 旧实现此时会把已执行过的 B 再跑一次
        assertEquals(
            listOf("A", "B", "C"),
            h.persisted,
            "退后台 flush 不应把刚写入的 C 回滚成 B",
        )
    }

    @Test
    fun `flush writes pending latest value and clears it`() {
        val h = Harness()
        val t = h.throttle()

        h.now = 1000L
        t.onValueChanged("A")
        h.now = 1050L
        t.onValueChanged("B")          // 待办 B
        h.now = 1100L
        t.flush()                      // 立刻落盘 B
        assertEquals(listOf("A", "B"), h.persisted)

        // 再 flush 不应重复写入；原先排队的 B 也已从队列移除，即使残留执行也被丢弃
        t.flush()
        assertEquals(listOf("A", "B"), h.persisted)
        assertEquals(0, h.queue.size)
    }

    @Test
    fun `stale delayed task that fires after replacement is ignored`() {
        val h = Harness()
        val t = h.throttle()

        h.now = 1000L
        t.onValueChanged("A")
        h.now = 1050L
        t.onValueChanged("B")          // 排 B
        val staleTask = h.queue.keys.first()
        h.now = 1060L
        t.onValueChanged("C")          // 取消 B、排 C
        assertEquals(1, h.queue.size)

        h.now = 1300L
        staleTask.run()                // 已取消的 B 即便被强行触发也不写入
        assertEquals(listOf("A"), h.persisted)

        h.runDue()                     // C 正常落盘
        assertEquals(listOf("A", "C"), h.persisted)
    }

    @Test
    fun `rapid changes collapse to single trailing write`() {
        val h = Harness()
        val t = h.throttle()

        h.now = 1000L
        t.onValueChanged("A")          // 立即写 A
        h.now = 1050L
        t.onValueChanged("B")
        h.now = 1100L
        t.onValueChanged("C")
        h.now = 1150L
        t.onValueChanged("D")          // 只有最后一个待办 D
        assertEquals(1, h.queue.size)

        h.now = 1350L
        h.runDue()
        assertEquals(listOf("A", "D"), h.persisted)
    }
}
