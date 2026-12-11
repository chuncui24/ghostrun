package com.ghostrun.app.ui.scope

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.xposed.PresetTargets
import com.ghostrun.app.xposed.ScopeProcessController
import com.ghostrun.app.xposed.ScopeTargets
import kotlinx.coroutines.launch

/** 一个作用域目标在 UI 层需要的最小信息。 */
data class ScopeProcessTarget(
    val packageName: String,
    val label: String,
    /** 有 launcher activity、能被 `getLaunchIntentForPackage` 解析到。 */
    val launchable: Boolean,
)

/**
 * 首页「作用域进程」与模拟页「打开目标应用」共用的动作集合（issue #33）。
 *
 * 不把这两个动作塞进 MainViewModel：它们只依赖 Context + SettingsStore，
 * 不参与模拟状态机；而 MainViewModel 已经背着路线库 / 配置 / 权限一堆状态，
 * 再加 stop/launch scope 会让三套主题都要多穿一层回调。
 * 这里和 [rememberScopeEditorState] 一样，属于「作用域」这一块的 UI 侧轻状态。
 */
class ScopeProcessActions(
    val targets: List<ScopeProcessTarget>,
    /** 首选启动目标：云职体育在生效集合里就用它，否则取第一个可启动目标。 */
    val primary: ScopeProcessTarget?,
    val busy: Boolean,
    val forceStopAll: () -> Unit,
    val launchPrimary: () -> Unit,
) {
    val targetCount: Int get() = targets.size
    val launchableCount: Int get() = targets.count { it.launchable }
}

@Composable
fun rememberScopeProcessActions(): ScopeProcessActions {
    val context = LocalContext.current
    val store = remember(context) { SettingsStore(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    // 每次组合重算：作用域设置从二级页返回后，首页重新组合即可看到新目标。
    // 只读 SharedPreferences + 最多几次 PackageManager 查询，成本很低。
    val targets = ScopeTargets.effective(store)
        .map { pkg ->
            ScopeProcessTarget(
                packageName = pkg,
                label = scopeAppLabel(context, pkg),
                launchable = hasLaunchIntent(context, pkg),
            )
        }
        // 可启动的排前面：列表只用来展示数量/主目标，顺序稳定更好读。
        .sortedWith(compareByDescending<ScopeProcessTarget> { it.launchable }.thenBy { it.packageName })

    val primary = targets.firstOrNull {
        it.packageName == PresetTargets.TARGET_YUNZHI && it.launchable
    } ?: targets.firstOrNull { it.launchable }

    fun forceStopAll() {
        if (busy) return
        // 用当前设置重新取一次，避免页面停留期间用户改过作用域、这里还用旧列表。
        val fresh = ScopeTargets.effective(store)
        if (fresh.isEmpty()) {
            Toast.makeText(context, "未选择目标应用，请先在「设置 → 目标应用管理」里勾选", Toast.LENGTH_LONG).show()
            return
        }
        busy = true
        scope.launch {
            val report = ScopeProcessController.forceStop(context, fresh)
            busy = false
            Toast.makeText(context, report.summary(), Toast.LENGTH_LONG).show()
        }
    }

    fun launchPrimary() {
        if (busy) return
        val pkg = primary?.packageName
        if (pkg == null) {
            Toast.makeText(context, "作用域里没有可启动的目标", Toast.LENGTH_LONG).show()
            return
        }
        busy = true
        scope.launch {
            val report = ScopeProcessController.launch(context, listOf(pkg))
            busy = false
            Toast.makeText(context, report.summary(), Toast.LENGTH_LONG).show()
        }
    }

    return ScopeProcessActions(
        targets = targets,
        primary = primary,
        busy = busy,
        forceStopAll = { forceStopAll() },
        launchPrimary = { launchPrimary() },
    )
}

/** 与 [scopeLabel] 同源：预设用中文名，自定义包名用应用名，最后才退回包名。 */
private fun scopeAppLabel(context: Context, packageName: String): String {
    val preset = scopeLabel(packageName)
    if (preset != packageName) return preset
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)
}

/**
 * 是否有可启动的 launcher activity。
 *
 * Android 11+ 的包可见性会过滤没声明的包；manifest 已用 `<queries><intent MAIN/LAUNCHER>`
 * 放开「所有带桌面入口的应用」，所以自定义目标只要能从桌面打开，这里就能查到。
 */
private fun hasLaunchIntent(context: Context, packageName: String): Boolean =
    runCatching { context.packageManager.getLaunchIntentForPackage(packageName) != null }
        .getOrDefault(false)
