package com.ghostrun.editor.launcher

/**
 * 桌面端的应用内显示档位，与 Android 端 `DisplayScale` 同一组语义：
 *
 * - 显示大小：缩放 `density`，控件 / 间距 / 图标一起变，窗口按同一比例放大；
 * - 字体大小：只缩放 `fontScale`，控件尺寸不变。
 *
 * 桌面端不改系统 DPI，也不要求用户去改 Windows 缩放；窗口本身会跟随显示大小
 * 调整尺寸，所以 420×640 的基准版式在每一档下都还是 420×640 dp。
 */
internal object DisplayScale {
    data class Preset(val value: Float, val label: String)

    val presets = listOf(
        Preset(0.85f, "小"),
        Preset(1.0f, "标准"),
        Preset(1.15f, "大"),
        Preset(1.30f, "特大"),
    )

    const val DEFAULT: Float = 1.0f
    const val MIN: Float = 0.85f
    const val MAX: Float = 1.30f

    fun indexOf(value: Float): Int =
        presets.indexOfFirst { kotlin.math.abs(it.value - value) < 0.001f }.takeIf { it >= 0 } ?: 1

    fun valueAt(index: Int): Float = presets[index.coerceIn(0, presets.lastIndex)].value

    fun labelOf(value: Float): String = presets[indexOf(value)].label

    /** 形如「标准 1.0×」；设置行与 OOBE 共用，避免两处文案漂移。 */
    fun display(value: Float): String = "${labelOf(value)} ${format(value)}"

    fun format(value: Float): String = when {
        value == 1.0f -> "1.0×"
        value == 1.15f -> "1.15×"
        value == 1.30f -> "1.30×"
        value == 0.85f -> "0.85×"
        else -> String.format(java.util.Locale.US, "%.2f×", value)
    }

    fun next(value: Float): Float = valueAt((indexOf(value) + 1).coerceAtMost(presets.lastIndex))

    fun prev(value: Float): Float = valueAt((indexOf(value) - 1).coerceAtLeast(0))

    fun isMin(value: Float): Boolean = indexOf(value) <= 0

    fun isMax(value: Float): Boolean = indexOf(value) >= presets.lastIndex

    fun clamp(value: Float): Float =
        if (!value.isFinite()) DEFAULT else value.coerceIn(MIN, MAX)
}
