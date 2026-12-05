package com.ghostrun.core.sim

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Health Connect 心率查询决策动作。
 */
enum class HeartRateInterceptionAction {
    /** 策略为 DISABLED，完全不干预。 */
    BYPASS,

    /** 模拟未运行或无有效模拟心率，透传原始结果。 */
    PASS_THROUGH_NOT_RUNNING,

    /** SMART_PROTECT 策略下原始返回为空，保持为空透传。 */
    PASS_THROUGH_EMPTY,

    /** 原地替换真实记录（保留原始 dataOrigin 与时间戳）。 */
    REWRITE_EXISTING,

    /** FORCE_INJECT 策略下原始返回为空，构造同源合成心率记录。 */
    INJECT_SYNTHETIC,
}

data class HeartRateAggregateStats(
    val avgBpm: Long,
    val minBpm: Long,
    val maxBpm: Long,
    val count: Long,
)

/**
 * 线程安全的模拟心率历史环形缓存。
 *
 * 目标应用查询历史时间窗口内的 Health Connect 心率样本时，按样本时间戳回溯
 * 对应时刻的模拟心率（支持线性插值），避免整段轨迹被填成同一个瞬间心率值。
 */
class HeartRateHistoryBuffer(
    private val maxWindowMillis: Long = 4 * 60 * 60 * 1000L,
    private val maxEntries: Int = 32_000,
) {
    data class Entry(val timestampMs: Long, val bpm: Int)

    private val lock = Any()
    private val entries = ArrayDeque<Entry>()

    fun record(timestampMs: Long, bpm: Int) {
        if (bpm !in 35..220) return
        synchronized(lock) {
            val last = entries.lastOrNull()
            if (last != null) {
                if (timestampMs < last.timestampMs) {
                    entries.clear()
                } else if (timestampMs == last.timestampMs) {
                    entries.removeLast()
                }
            }
            entries.addLast(Entry(timestampMs, bpm))

            val cutoff = timestampMs - maxWindowMillis
            while (entries.isNotEmpty() && entries.first().timestampMs < cutoff) {
                entries.removeFirst()
            }
            while (entries.size > maxEntries) {
                entries.removeFirst()
            }
        }
    }

    fun resolveBpmAt(
        timestampMs: Long,
        fallbackBpm: Int,
        maxLookupDistanceMs: Long = 10 * 60 * 1000L,
    ): Int {
        val safeFallback = fallbackBpm.coerceIn(35, 220)
        synchronized(lock) {
            if (entries.isEmpty()) return safeFallback

            val first = entries.first()
            if (timestampMs <= first.timestampMs) {
                return if (first.timestampMs - timestampMs <= maxLookupDistanceMs) {
                    first.bpm
                } else {
                    safeFallback
                }
            }

            val last = entries.last()
            if (timestampMs >= last.timestampMs) {
                return if (timestampMs - last.timestampMs <= maxLookupDistanceMs) {
                    last.bpm
                } else {
                    safeFallback
                }
            }

            var lo = 0
            var hi = entries.size - 1
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (entries[mid].timestampMs < timestampMs) {
                    lo = mid + 1
                } else {
                    hi = mid
                }
            }

            val right = entries[lo]
            if (right.timestampMs == timestampMs) return right.bpm
            val left = entries[lo - 1]
            if (timestampMs - left.timestampMs > maxLookupDistanceMs ||
                right.timestampMs - timestampMs > maxLookupDistanceMs
            ) {
                return safeFallback
            }

            val span = (right.timestampMs - left.timestampMs).coerceAtLeast(1L)
            val fraction = (timestampMs - left.timestampMs).toDouble() / span.toDouble()
            return (left.bpm + (right.bpm - left.bpm) * fraction).roundToInt().coerceIn(35, 220)
        }
    }

    fun samplesInWindow(startMs: Long, endMs: Long): List<Int> {
        if (endMs < startMs) return emptyList()
        synchronized(lock) {
            if (entries.isEmpty()) return emptyList()
            return entries.asSequence()
                .filter { it.timestampMs in startMs..endMs }
                .map { it.bpm }
                .toList()
        }
    }

    fun size(): Int = synchronized(lock) { entries.size }

    fun clear() {
        synchronized(lock) { entries.clear() }
    }
}

object HeartRateInterceptionPlanner {

    fun decideAction(
        strategyName: String,
        isRunning: Boolean,
        liveHeartRateBpm: Int,
        hasRealRecords: Boolean,
    ): HeartRateInterceptionAction {
        if (strategyName == "DISABLED") return HeartRateInterceptionAction.BYPASS
        if (!isRunning || liveHeartRateBpm <= 0) {
            return HeartRateInterceptionAction.PASS_THROUGH_NOT_RUNNING
        }
        if (hasRealRecords) return HeartRateInterceptionAction.REWRITE_EXISTING
        return if (strategyName == "FORCE_INJECT") {
            HeartRateInterceptionAction.INJECT_SYNTHETIC
        } else {
            HeartRateInterceptionAction.PASS_THROUGH_EMPTY
        }
    }

    fun synthesizeSampleTimestamps(
        startMs: Long,
        endMs: Long,
        intervalMs: Long = 5_000L,
        maxSamples: Int = 720,
    ): List<Long> {
        if (endMs <= startMs) return listOf(startMs)
        val safeMax = maxSamples.coerceAtLeast(2)
        val safeInterval = intervalMs.coerceAtLeast(1_000L)
        val span = endMs - startMs
        val step = maxOf(safeInterval, (span + safeMax - 2) / (safeMax - 1))

        val out = ArrayList<Long>()
        var t = startMs
        while (t < endMs && out.size < safeMax - 1) {
            out.add(t)
            t += step
        }
        if (out.isEmpty() || endMs - out.last() >= 1_000L || out.last() != endMs) {
            out.add(endMs)
        }
        return out
    }

    fun computeAggregateStats(bpms: List<Int>): HeartRateAggregateStats? {
        if (bpms.isEmpty()) return null
        val avg = bpms.average().roundToLong()
        val min = bpms.min().toLong()
        val max = bpms.max().toLong()
        return HeartRateAggregateStats(
            avgBpm = avg,
            minBpm = min,
            maxBpm = max,
            count = bpms.size.toLong(),
        )
    }
}
