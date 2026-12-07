package com.ghostrun.app.ui.scope

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.miuix.MiuixInputDialog
import com.ghostrun.app.ui.miuix.MiuixOs4Button
import com.ghostrun.app.xposed.XposedManager
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix 版作用域选择器（#41）。
 *
 * 结构：预设勾选 → 自定义包名（添加/删除）→ LSPosed 实际作用域 → 申请按钮。
 * 与 OOBE 的 LSPOSED 步骤共用同一个 [ScopeEditorState]，两处改的是同一份落盘数据。
 */
@Composable
internal fun MiuixScopeSelector(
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "预设目标",
                    summary = "勾选要让 GhostRun 注入的运动 App；还没配置过时默认全部生效",
                )
                ScopePresets.forEach { preset ->
                    SwitchPreference(
                        title = preset.label,
                        summary = preset.packageName,
                        checked = preset.packageName in editor.enabledPresets,
                        onCheckedChange = { on -> editor.togglePreset(preset.packageName, on) },
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "自定义包名",
                    summary = "预设之外的运动 App，手动填写包名即可（如 com.example.run）",
                )
                if (editor.customTargets.isEmpty()) {
                    BasicComponent(
                        title = "还没有自定义目标",
                        summary = "点下方「添加自定义包名」补充",
                    )
                }
                editor.customTargets.sorted().forEach { pkg ->
                    BasicComponent(
                        title = pkg,
                        summary = scopeInstalledLabel(context, pkg) +
                            if (pkg in activeScope) " · 已在作用域内" else "",
                        endActions = {
                            IconButton(
                                onClick = { editor.removeCustom(pkg) },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "删除 $pkg",
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                    )
                }
                BasicComponent(
                    title = "添加自定义包名",
                    summary = "格式校验通过后会立即落盘；已安装检测受 Android 包可见性限制",
                    onClick = { showAddDialog = true },
                    endActions = {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "LSPosed 服务",
                    summary = if (connected) {
                        XposedManager.getFrameworkInfo()
                    } else {
                        "未连接：先在 LSPosed 里启用本模块，再回来申请作用域"
                    },
                    endActions = {
                        Text(
                            text = if (connected) "已连接" else "未连接",
                            color = if (connected) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                            fontSize = 13.sp,
                        )
                    },
                )
                BasicComponent(
                    title = "实际作用域（${activeScope.size}）",
                    summary = if (activeScope.isEmpty()) {
                        "还没有生效作用域；点下方按钮后在通知栏点「同意」"
                    } else {
                        activeScope.joinToString("\n")
                    },
                )
                BasicComponent(
                    title = "覆盖情况",
                    summary = when {
                        targets.isEmpty() -> "当前没有选择任何目标，注入全部关闭"
                        covered.isEmpty() -> "目标（${targets.size}）都不在实际作用域内，需要重新申请"
                        uncovered.isEmpty() -> "全部 ${targets.size} 个目标已覆盖"
                        else -> "已覆盖 ${covered.size}/${targets.size}；未覆盖：${uncovered.joinToString("、")}"
                    },
                )
            }
        }

        if (showRequestButton) {
            MiuixOs4Button(
                text = "申请作用域",
                onClick = editor.requestScope,
                modifier = Modifier.fillMaxWidth(),
                enabled = connected,
            )
        }

        Text(
            text = "申请后 LSPosed 会在通知栏弹出确认；同意只写入作用域，模块本身仍需在管理器里启用。",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    if (showAddDialog) {
        MiuixInputDialog(
            show = true,
            title = "添加自定义包名",
            label = "包名",
            initialValue = "",
            onDismissRequest = { showAddDialog = false },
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
        )
    }
}
