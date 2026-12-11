package com.ghostrun.app.ui.scope

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.ui.m3e.M3eCard
import com.ghostrun.app.ui.m3e.M3eDivider
import com.ghostrun.app.ui.m3e.M3eInputDialog
import com.ghostrun.app.ui.m3e.M3ePillButton
import com.ghostrun.app.ui.m3e.M3eRow
import com.ghostrun.app.ui.m3e.M3eSpace
import com.ghostrun.app.ui.m3e.M3eType
import com.ghostrun.app.xposed.XposedManager

/**
 * MD3E / COUI 版作用域选择器（#41）。
 *
 * 与 Miuix 版共用 [ScopeEditorState]；这里只用 MD3 原语重排一遍，
 * 不复制业务判断（校验、落盘、申请都走同一份 lambda）。
 */
@Composable
internal fun M3eScopeSelector(
    editor: ScopeEditorState,
    showRequestButton: Boolean = true,
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    val activeScope by XposedManager.activeScopeList.collectAsState()
    val connected by XposedManager.serviceConnected.collectAsState()

    // 进入本页时主动拉一次实际作用域，避免显示上一次的陈旧结果（服务已连接时才有意义）。
    LaunchedEffect(connected) {
        if (connected) XposedManager.refreshScope()
    }

    val targets = editor.effectiveTargets
    val covered = targets.filter { it in activeScope }
    val uncovered = targets - activeScope.toSet()

    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d12)) {
        M3eCard {
            M3eRow(
                title = "常用运动 App",
                subtitle = "勾选需要模拟步数和心率的运动 App；还没配置过时默认全部生效",
            )
            ScopePresets.forEach { preset ->
                M3eDivider()
                M3eRow(
                    title = preset.label,
                    subtitle = preset.packageName,
                    onClick = {
                        editor.togglePreset(preset.packageName, preset.packageName !in editor.enabledPresets)
                    },
                    trailing = {
                        Switch(
                            checked = preset.packageName in editor.enabledPresets,
                            onCheckedChange = { on -> editor.togglePreset(preset.packageName, on) },
                        )
                    },
                )
            }
        }

        M3eCard {
            M3eRow(
                title = "自定义包名",
                subtitle = "预设之外的运动 App，手动填写包名即可",
            )
            M3eDivider()
            if (editor.customTargets.isEmpty()) {
                M3eRow(title = "还没有自定义目标", subtitle = "点下方「添加自定义包名」补充")
            }
            editor.customTargets.sorted().forEach { pkg ->
                M3eDivider()
                M3eRow(
                    title = pkg,
                    subtitle = scopeInstalledLabel(context, pkg) +
                        if (pkg in activeScope) " · 已在作用域内" else "",
                    trailing = {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "删除 $pkg",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { editor.removeCustom(pkg) }
                                .padding(M3eSpace.d4),                        )
                    },
                )
            }
            M3eDivider()
            M3eRow(
                title = "添加自定义包名",
                subtitle = "输入正确包名后自动保存（部分系统会限制检测是否已安装）",
                onClick = { showAddDialog = true },
                trailing = {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
            )
        }

        M3eCard {
            M3eRow(
                title = "LSPosed 服务",
                subtitle = if (connected) {
                    XposedManager.getFrameworkInfo()
                } else {
                    "未连接：先在 LSPosed 里启用本模块，再回来申请作用域"
                },
                trailing = {
                    Text(
                        text = if (connected) "已连接" else "未连接",
                        color = if (connected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = LocalTextStyle.current.merge(M3eType.bodySmall),
                    )
                },
            )
            M3eDivider()
            M3eRow(
                title = "已生效的应用（${activeScope.size}）",
                subtitle = if (activeScope.isEmpty()) {
                    "暂无已生效的应用；点下方按钮后请在通知栏点「同意」"
                } else {
                    activeScope.joinToString("\n")
                },
            )
            M3eDivider()
            M3eRow(
                title = "覆盖情况",
                subtitle = when {
                    targets.isEmpty() -> "当前没有勾选任何应用，步频与心率模拟不会生效"
                    covered.isEmpty() -> "所选应用（${targets.size} 个）尚未生效，需要点下方按钮重新申请"
                    uncovered.isEmpty() -> "全部 ${targets.size} 个目标已覆盖"
                    else -> "已覆盖 ${covered.size}/${targets.size}；未覆盖：${uncovered.joinToString("、")}"
                },
            )
        }

        if (showRequestButton) {
            M3ePillButton(
                text = "向 LSPosed 申请生效",
                onClick = editor.requestScope,
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                enabled = connected,
            )
        }

        Text(
            text = "点击申请后 LSPosed 会在通知栏弹出确认，点「同意」即可；同时需确保已在 LSPosed 管理器里开启了本模块。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.caption),
            modifier = Modifier.padding(horizontal = M3eSpace.d4),
        )
    }

    if (showAddDialog) {
        M3eInputDialog(
            title = "添加自定义包名",
            initialValue = "",
            label = "包名",
            confirmLabel = "添加",
            onConfirm = { raw ->
                showAddDialog = false
                val error = scopePackageError(raw, editor.enabledPresets + editor.customTargets)
                if (error != null) {
                    toastOnMain(context, error)
                } else {
                    val pkg = raw.trim()
                    editor.addCustom(pkg)
                    toastOnMain(context, "已添加 $pkg（${scopeInstalledLabel(context, pkg)}）")
                }
            },
            onDismiss = { showAddDialog = false },
        )
    }
}
