package com.ghostrun.app.ui.common

import kotlin.math.abs

/**
 * 应用内「显示大小 / 字体大小」的四档预设。
 *
 * 只做应用内缩放，不改系统 DPI：系统 DPI 需要 `WRITE_SECURE_SETTINGS` / root，
 * 会影响整机 UI 和其他 App，回滚也麻烦；这里通过根组合的 `LocalDensity`
 * 乘一个系数，只改 GhostRun 自己。
 *
 * 档位与 [com.ghostrun.app.data.SettingsStore] 的 `MIN_*` / `MAX_*` 对齐，
 * 两边改一处必须同步另一处。
 */
object DisplayScale {

    data class Preset(val value: Float, val label: String)

    /** 从小到大四档；默认取 [DEFAULT_INDEX]（标准）。 */
    val presets = listOf(
        Preset(0.85f, "小"),
        Preset(1.0f, "标准"),
        Preset(1.15f, "大"),
        Preset(1.30f, "特大"),
    )

    const val DEFAULT_INDEX = 1

    val defaultValue: Float get() = presets[DEFAULT_INDEX].value

    /** 当前值最接近的档位下标；旧版本存了非预设值时也能安全落到最近一档。 */
    fun indexOf(value: Float): Int =
        presets.indices.minByOrNull { abs(presets[it].value - value) } ?: DEFAULT_INDEX

    /** 按下标取值，越界自动钳到两端。 */
    fun valueAt(index: Int): Float = presets[index.coerceIn(0, presets.lastIndex)].value

    fun labelOf(value: Float): String = presets[indexOf(value)].label

    /** 「标准 1.0×」这种同时给档位名和系数的展示文案。 */
    fun display(value: Float): String = "${labelOf(value)} ${format(value)}"

    /** 系数文案：0.85× / 1.0× / 1.15× / 1.3×。 */
    fun format(value: Float): String = "${value}×"

    /** 下一档；已在最大档时保持不动。 */
    fun next(value: Float): Float = valueAt(indexOf(value) + 1)

    /** 上一档；已在最小档时保持不动。 */
    fun prev(value: Float): Float = valueAt(indexOf(value) - 1)

    /** 是否已经是最小 / 最大档，用于禁用 OOBE 的加减按钮。 */
    fun isMin(value: Float): Boolean = indexOf(value) == 0
    fun isMax(value: Float): Boolean = indexOf(value) == presets.lastIndex
}
