package com.ghostrun.app.ui.coui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.app.ui.scope.ScopeEditorState
import com.ghostrun.app.ui.scope.ScopePresets
import com.ghostrun.app.ui.scope.scopeInstalledLabel
import com.ghostrun.app.ui.scope.scopePackageError
import com.ghostrun.app.xposed.XposedManager
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/**
 * COUI 版注入作用域选择器。
 *
 * 业务完全复用 [ScopeEditorState]；这里只负责 COUI 的呈现：
 * 预设目标用官方 `Switch` 行，自定义包名用 `Item` 行，申请入口是一枚 COUI 胶囊按钮。
 */
@Composable
internal fun CouiScopeSelector(
    editor: ScopeEditorState,
    modifier: Modifier = Modifier,
    showRequestButton: Boolean = true,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activeScope by XposedManager.activeScopeList.collectAsState()
    val connected by XposedManager.serviceConnected.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }

    LaunchedEffect(connected) {
        if (connected) XposedManager.refreshScope()
    }

    val targets = editor.effectiveTargets
    val covered = targets.count { it in activeScope }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Group(title = "预设运动 App") {
            ScopePresets.forEachIndexed { index, preset ->
                if (index > 0) Divider(startIndent = 16.dp, endIndent = 16.dp)
                CouiSwitchRow(
                    title = preset.label,
                    summary = preset.packageName,
                    checked = preset.packageName in editor.enabledPresets,
                    onCheckedChange = { on ->
                        editor.togglePreset(preset.packageName, on)
                    },
                )
            }
        }

        Group(
            title = "自定义包名",
            footer = if (editor.customTargets.isEmpty()) {
                "没有自定义目标。只在预设列表里找不到目标 App 时才需要添加。"
            } else {
                null
            },
            headerActions = {
                CouiIconButton(
                    icon = CouiIcons.Filled.Add,
                    contentDescription = "添加自定义目标",
                    onClick = { showAddDialog = true },
                    tint = CouiTheme.colorScheme.accent,
                )
            },
        ) {
            if (editor.customTargets.isEmpty()) {
                Item(
                    title = { CouiText(text = "未添加自定义目标", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        CouiText(
                            text = "点分组标题右侧的「+」添加包名。",
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            } else {
                editor.customTargets.sorted().forEachIndexed { index, pkg ->
                    if (index > 0) Divider(startIndent = 16.dp, endIndent = 16.dp)
                    Item(
                        title = {
                            CouiText(
                                text = pkg,
                                kind = CouiTextKind.ItemTitle,
                                maxLines = 1,
                            )
                        },
                        summary = {
                            CouiText(
                                text = scopeInstalledLabel(context, pkg),
                                kind = CouiTextKind.ItemSummary,
                                color = CouiTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailing = {
                            CouiIconButton(
                                icon = CouiIcons.Filled.Delete,
                                contentDescription = "移除 $pkg",
                                onClick = { editor.removeCustom(pkg) },
                                tint = CouiStatus.error,
                            )
                        },
                    )
                }
            }
        }

        if (targets.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = if (covered == targets.size) CouiStatus.success else CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                CouiText(
                    text = if (connected) {
                        "已覆盖 $covered / ${targets.size} 个目标"
                    } else {
                        "LSPosed 未连接；基础模拟不依赖它，可跳过"
                    },
                    kind = CouiTextKind.GroupFooter,
                    color = if (covered == targets.size) CouiStatus.success else CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (showRequestButton) {
            CouiPrimaryButton(
                text = "申请作用域",
                onClick = editor.requestScope,
                enabled = targets.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp),
            )
        }
    }

    CouiInputDialog(
        visible = showAddDialog,
        title = "添加自定义目标",
        placeholder = "com.example.app",
        initialValue = "",
        confirmLabel = "添加",
        confirmEnabled = { value ->
            value.isNotBlank() && scopePackageError(value, targets) == null
        },
        onConfirm = { value ->
            editor.addCustom(value)
            showAddDialog = false
        },
        onDismiss = { showAddDialog = false },
    )
}
