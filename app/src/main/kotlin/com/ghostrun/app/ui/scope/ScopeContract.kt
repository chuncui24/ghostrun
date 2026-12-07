package com.ghostrun.app.ui.scope

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.xposed.GhostRunModule
import com.ghostrun.app.xposed.ScopeTargets
import com.ghostrun.app.xposed.XposedManager

/** 预设目标 + 中文展示名（包名仍是唯一真源，展示名只在这一层）。 */
data class ScopePreset(val packageName: String, val label: String)

private val PRESET_LABELS = mapOf(
    GhostRunModule.TARGET_YUNZHI to "云职体育",
    "com.lptyu.tanke" to "步道乐跑",
    "com.keep.keep" to "Keep",
    "com.yuedong.sport" to "悦动圈",
    "com.codoon.gps" to "咕咚",
)

/** 与 `GhostRunModule.PRESET_TARGETS` 自动同步：后端新增预设，这里自动出现（没有中文名时显示包名）。 */
val ScopePresets: List<ScopePreset> = GhostRunModule.PRESET_TARGETS.map { pkg ->
    ScopePreset(pkg, PRESET_LABELS[pkg] ?: pkg)
}

fun scopeLabel(packageName: String): String =
    ScopePresets.firstOrNull { it.packageName == packageName }?.label ?: packageName

/** 校验用户手输的包名；返回错误文案，`null` 表示可以加入。 */
fun scopePackageError(packageName: String, existing: Set<String>): String? {
    val trimmed = packageName.trim()
    if (!ScopeTargets.isValidPackageName(trimmed)) return "包名格式不合法（示例：com.example.app）"
    if (trimmed in existing) return "这个包名已经在列表里了"
    return null
}

/**
 * 是否已安装（best effort）。
 *
 * Android 11+ 的包可见性会把没有在 `<queries>` 里声明的包过滤掉，
 * 所以「查不到」只能说明不可见，不能断言一定没装 —— 文案必须说清楚，别骗用户。
 */
fun scopeInstalledLabel(context: Context, packageName: String): String = try {
    context.packageManager.getPackageInfo(packageName, 0)
    "已安装"
} catch (_: Throwable) {
    "未检测到安装（可能未安装，或受 Android 11+ 包可见性限制）"
}

/**
 * 作用域编辑状态：两套主题的 selector 共用同一份读写与校验逻辑。
 *
 * 直接读写 [SettingsStore]（这是本页自己的持久化数据，不涉及运行时 Service），
 * 避免为一个设置区块把字段再穿一遍 `MainUiState` / `MainScreen` 的 15 个参数。
 */
class ScopeEditorState(
    val enabledPresets: Set<String>,
    val customTargets: Set<String>,
    val togglePreset: (String, Boolean) -> Unit,
    val addCustom: (String) -> Unit,
    val removeCustom: (String) -> Unit,
    val requestScope: () -> Unit,
) {
    /** 当前生效目标集合（供状态卡展示/申请使用）。 */
    val effectiveTargets: Set<String> get() = enabledPresets + customTargets
}

@Composable
fun rememberScopeEditorState(onChanged: () -> Unit = {}): ScopeEditorState {
    val context = LocalContext.current
    val store = remember(context) { SettingsStore(context) }

    // 从未配置时与后端回退语义保持一致：预设全部生效。
    // 用户第一次改动（勾选/取消/添加）才写 scopeConfigured=true，之后空集就是「一个都不注入」。
    var enabled by remember(store) {
        mutableStateOf(
            if (store.scopeConfigured) {
                store.enabledPresetScopeTargets
            } else {
                GhostRunModule.PRESET_TARGETS.toSet()
            },
        )
    }
    var custom by remember(store) { mutableStateOf(store.customScopeTargets) }

    fun persist() {
        store.enabledPresetScopeTargets = enabled
        store.customScopeTargets = custom
        store.scopeConfigured = true
    }

    return ScopeEditorState(
        enabledPresets = enabled,
        customTargets = custom,
        togglePreset = { pkg, on ->
            enabled = if (on) enabled + pkg else enabled - pkg
            persist()
            onChanged()
        },
        addCustom = { raw ->
            val pkg = raw.trim()
            if (scopePackageError(pkg, enabled + custom) == null) {
                custom = custom + pkg
                persist()
                onChanged()
            }
        },
        removeCustom = { pkg ->
            custom = custom - pkg
            persist()
            onChanged()
        },
        requestScope = {
            val targets = enabled + custom
            if (targets.isEmpty()) {
                toastOnMain(context, "至少选择一个目标 App 再申请")
            } else {
                XposedManager.requestScope(targets.toList()) { ok, message ->
                    toastOnMain(
                        context,
                        if (ok) "作用域已生效（${targets.size} 个目标）" else (message ?: "作用域申请未通过"),
                    )
                    if (ok) Handler(Looper.getMainLooper()).post { onChanged() }
                }
            }
        },
    )
}

/** XposedManager 的回调可能来自 Binder 线程，Toast 必须回主线程。 */
internal fun toastOnMain(context: Context, text: String) {
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}
