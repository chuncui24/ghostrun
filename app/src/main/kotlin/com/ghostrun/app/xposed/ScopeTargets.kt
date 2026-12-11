package com.ghostrun.app.xposed

import com.ghostrun.app.data.SettingsStore

/**
 * LSPosed 注入作用域目标集合（#29：预设 + 自定义可扩展）。
 *
 * 设计要点（为什么不是简单的 listOf）：
 * - **预设可勾选**：`PresetTargets.PRESET_TARGETS`（[GhostRunModule] 只转发）只是候选，用户可以在 UI 里挑要生效哪些。
 * - **自定义可补充**：用户能填任意包名，不框死预设列表。
 * - **未配置即回退预设**：用户还没在 UI 里保存过作用域时，行为与改动前完全一致
 *   （`PRESET_TARGETS` 全部生效），避免升级后 hook 突然全失效。
 * - **配置为空就是空**：用户显式取消全部勾选后，生效集合为空、一个都不注入。
 *   这里必须用 [SettingsStore.scopeConfigured] 区分「从未配置」和「配置为空」——
 *   只看集合是否为空的话，取消全部勾选会反而变成全选。
 *
 * 读取链路（模块跑在目标进程，读不到 GhostRun 的 SharedPreferences）：
 * `GhostRunModule` → `StepProvider.METHOD_GET_SCOPE_TARGETS` → 本类的 [effective]。
 */
object ScopeTargets {

    /**
     * 计算生效目标集合。
     *
     * @param store 调用方的 SettingsStore
     * @return 生效包名集合；用户从未配置时返回编译期预设全集，显式配置为空时返回空集
     */
    fun effective(store: SettingsStore): Set<String> {
        if (!store.scopeConfigured) {
            // 只读 PresetTargets：GhostRunModule 依赖 compileOnly 的 libxposed，
            // 从 App 进程碰它会 NoClassDefFoundError（OOBE 闪退的根因）。
            return PresetTargets.PRESET_TARGETS.toSet()
        }
        return store.enabledPresetScopeTargets + store.customScopeTargets
    }

    /**
     * 校验调用方是否有权读取实时模拟状态（`METHOD_GET_SIM_STATE`）。
     *
     * 仅允许本应用自身及当前已授权生效的 `effectiveTargets`；
     * 不再无条件放行未授权的预设包名。
     */
    fun isCallerAllowedForSimState(
        caller: String?,
        selfPackage: String,
        effectiveTargets: Set<String>,
    ): Boolean {
        if (caller.isNullOrBlank()) return false
        return caller == selfPackage || caller in effectiveTargets
    }

    /**
     * 校验调用方是否有权查询作用域列表（`METHOD_GET_SCOPE_TARGETS`）。
     *
     * 对已取消勾选的预设包名，仅允许其收到空列表（以区分「已显式关闭」与「Provider 不可用」），
     * 不向其返回其它生效包名。
     */
    fun isCallerAllowedForScopeQuery(
        caller: String?,
        selfPackage: String,
        effectiveTargets: Set<String>,
        presetTargets: Set<String> = PresetTargets.PRESET_TARGETS.toSet(),
    ): Boolean {
        if (caller.isNullOrBlank()) return false
        return caller == selfPackage || caller in effectiveTargets || caller in presetTargets
    }

    /**
     * 包名格式是否合法（`a.b.c` 形式，至少两段）。
     *
     * 按 Android 的包名规则校验：每段必须以字母开头，后续只能是字母 / 数字 / 下划线；
     * 段长 1..63，整体不超过 255。用户手输最常见的错误是「开头是数字」和「多打了一个点」。
     */
    fun isValidPackageName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.length !in 3..255 || !trimmed.contains('.')) return false
        return trimmed.split('.').all { segment ->
            segment.isNotEmpty() &&
                segment.length <= 63 &&
                segment.first().isLetter() &&
                segment.all { it.isLetterOrDigit() || it == '_' }
        }
    }
}
