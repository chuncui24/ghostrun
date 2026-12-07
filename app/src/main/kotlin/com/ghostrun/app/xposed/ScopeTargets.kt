package com.ghostrun.app.xposed

import android.content.Context
import com.ghostrun.app.data.SettingsStore

/**
 * LSPosed 注入作用域目标集合（#29：预设 + 自定义可扩展）。
 *
 * 设计要点（为什么不是简单的 listOf）：
 * - **预设可勾选**：`GhostRunModule.PRESET_TARGETS` 只是候选，用户可以在 UI 里挑要生效哪些。
 * - **自定义可补充**：用户能填任意包名，不框死预设列表。
 * - **未配置即回退预设**：用户还没在 UI 里选过时，行为与改动前完全一致
 *   （`PRESET_TARGETS` 全部生效），避免升级后 hook 突然全失效。
 *
 * 读取链路（模块跑在目标进程，读不到 GhostRun 的 SharedPreferences）：
 * `GhostRunModule` → `StepProvider.METHOD_GET_SCOPE_TARGETS` → 本类的 [effective]。
 */
object ScopeTargets {

    /**
     * 计算生效目标集合。
     *
     * @param store 调用方的 SettingsStore
     * @return 生效包名集合；用户从未配置时返回编译期预设全集
     */
    fun effective(context: Context?, store: SettingsStore): Set<String> {
        val presets = store.enabledPresetScopeTargets
        val customs = store.customScopeTargets
        // 两者都空 = 用户还没配置过 → 回退到编译期预设，保持改动前的行为
        if (presets.isEmpty() && customs.isEmpty()) {
            return GhostRunModule.PRESET_TARGETS.toSet()
        }
        return presets + customs
    }

    /** 包名格式是否合法（`a.b.c` 形式，至少两段，每段字母数字下划线）。 */
    fun isValidPackageName(name: String): Boolean {
        if (name.isBlank() || !name.contains('.')) return false
        return name.split('.').all { segment ->
            segment.isNotEmpty() && segment.all { it.isLetterOrDigit() || it == '_' }
        }
    }
}
