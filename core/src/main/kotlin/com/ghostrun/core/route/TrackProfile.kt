package com.ghostrun.core.route

import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SimulationConfig

/**
 * 路线级的模拟参数快照（编辑器 ↔ App 联动，docs/lan-sync-plan.md §3）。
 *
 * 这些参数原本只存在于 App 的全局设置里（`SettingsStore` 的 `KEY_LOOPS` / `KEY_PATH_JITTER` /
 * `KEY_GNSS_JITTER` / `KEY_ALT_JITTER` / `KEY_PATH_JITTER_SIDE`），不随路线走：从编辑器下发的
 * 路线，圈数/抖动带不过来。这里把它们挂到 [Track] 上。
 *
 * 设计要点：
 * - **字段全部可空**：逐项回退，不是「全有或全无」。`null` 表示该字段用全局设置。
 * - 旧 JSON 没有 `profile` 字段 → [Track.profile] 为 `null` → 行为与以前完全一致。
 * - **不改 `SimulationConfig`**：它仍是运行时配置，[TrackProfile] 只是路线自带的「建议值」，
 *   通过 [applyTo] 合并进去。
 *
 * 字段取值与 `SimulationConfig` 的约束对齐；越界或非有限值在 [applyTo] 里按「该字段无效」处理
 * （回退全局），不抛异常 —— 路线 JSON 可能来自编辑器或第三方工具，不能因为一个坏字段让整条路线用不了。
 */
data class TrackProfile(
    /** 圈数，>= 1。 */
    val loopCount: Int? = null,
    /** 轨迹横向抖动幅度，米，>= 0。 */
    val pathJitterMeters: Double? = null,
    /** 轨迹横向抖动方向。 */
    val pathJitterSide: PathJitterSide? = null,
    /** 海拔抖动幅度，米，>= 0。 */
    val altitudeJitterMeters: Double? = null,
    /** 卫星数抖动幅度，0~1。 */
    val gnssSatelliteJitterRatio: Double? = null,
) {
    /** 是否所有字段都为空（等价于「没有建议值」，与 `null` 的行为一致）。 */
    fun isEmpty(): Boolean =
        loopCount == null &&
            pathJitterMeters == null &&
            pathJitterSide == null &&
            altitudeJitterMeters == null &&
            gnssSatelliteJitterRatio == null

    /**
     * 把本 profile 合并进全局 [config]：**有值且合法的字段**覆盖全局，其余逐项保持全局。
     *
     * @return 合并后的配置；本 profile 没有有效的建议值时原样返回 [config]（同一个实例）。
     */
    fun applyTo(config: SimulationConfig): SimulationConfig {
        val nextLoopCount = loopCount?.takeIf { it >= 1 } ?: config.loopCount
        val nextPathJitter = pathJitterMeters?.takeIf { it.isJitterValid() } ?: config.pathJitterMeters
        val nextAltJitter = altitudeJitterMeters?.takeIf { it.isJitterValid() } ?: config.altitudeJitterMeters
        val nextGnssJitter = gnssSatelliteJitterRatio
            ?.takeIf { it.isFiniteValue() && it in 0.0..1.0 }
            ?: config.gnssSatelliteJitterRatio
        val nextSide = pathJitterSide ?: config.pathJitterSide

        if (
            nextLoopCount == config.loopCount &&
            nextPathJitter == config.pathJitterMeters &&
            nextAltJitter == config.altitudeJitterMeters &&
            nextGnssJitter == config.gnssSatelliteJitterRatio &&
            nextSide == config.pathJitterSide
        ) {
            return config
        }
        return config.copy(
            loopCount = nextLoopCount,
            pathJitterMeters = nextPathJitter,
            pathJitterSide = nextSide,
            altitudeJitterMeters = nextAltJitter,
            gnssSatelliteJitterRatio = nextGnssJitter,
        )
    }

    private fun Double.isFiniteValue(): Boolean = !isNaN() && !isInfinite()

    private fun Double.isJitterValid(): Boolean = isFiniteValue() && this >= 0.0
}
