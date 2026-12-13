package com.ghostrun.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.ghostrun.app.data.SettingsStore

/**
 * 低性能模式（省电）全局开关。
 *
 * 关掉渲染层面的重效果，不改模拟精度、注入频率与数据：
 * - Miuix 实时毛玻璃 / 玻璃弹窗的背景采样（[glassEffectsEnabled]）；
 * - 宿主窗口刷新率上限 30Hz：地图拖动、转场、曲线动画统一降帧，长距离模拟更省电；
 * - 地图页顶部渐变压暗与玻璃面板退化为纯色面（不再画渐变 shader）。
 *
 * 开关落盘在 [SettingsStore]，App 启动时载入；[set] 会顺带把窗口刷新率应用上，
 * 不需要用户重启 App。
 *
 * 用全局对象而不是 CompositionLocal：毛玻璃的开关点分散在多个页面与
 * `rememberLayerBackdrop` 的采样层里，逐层透传参数会污染大量页面签名。
 */
object PerformanceMode {

    @Volatile
    var enabled: Boolean = false
        private set

    fun load(context: Context) {
        enabled = SettingsStore(context).lowPerformance
    }

    fun set(context: Context, value: Boolean) {
        enabled = value
        SettingsStore(context).lowPerformance = value
        applyWindowRate(context)
    }

    /**
     * 把当前模式应用到宿主窗口刷新率。
     *
     * `preferredRefreshRate = 0f` 表示「不偏好」，交还系统默认；
     * 30Hz 是低性能模式的目标上限（部分屏幕只有 60/90/120，系统会取最接近的档位）。
     * Activity 找不到（如 Application 上下文）时静默跳过。
     */
    fun applyWindowRate(context: Context) {
        val activity = context.findActivity() ?: return
        try {
            val attrs = activity.window.attributes
            attrs.preferredRefreshRate = if (enabled) 30f else 0f
            activity.window.attributes = attrs
        } catch (_: Throwable) {
            // 个别 ROM 对刷新率有自定义限制，设置失败不影响其它低性能项。
        }
    }

    /** 顺着 ContextWrapper 链找 Activity（Compose 里拿到的常是包装过的 Context）。 */
    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
