package com.ghostrun.app.ui.import

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.ghostrun.app.ui.coui.CouiContentDialog
import com.ghostrun.app.ui.miuix.MiuixDialogActions
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 设置页里显示状态用，不把完整 Key / 安全密钥写进 UI。 */
internal fun amapKeyStatus(value: String): String = when {
    value.isBlank() -> "未配置"
    value.length <= 4 -> "已配置"
    else -> "已配置 · 尾号 ${value.takeLast(4)}"
}

internal fun amapSecurityStatus(value: String): String =
    if (value.isBlank()) "未配置" else "已配置"

/**
 * MIUIX 官方的双输入弹窗。
 *
 * 复用设置页的 GlassDialog 与 MiuixDialogActions，输入框用基础 TextField，
 * 不使用 Material3 OutlinedTextField，避免在 HyperOS 主题里出现方框 + 下划线的 Material 观感。
 */
@Composable
internal fun MiuixAmapKeyDialog(
    show: Boolean,
    initialKey: String,
    initialSecurityCode: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    val keyState = rememberTextFieldState(initialText = initialKey)
    val securityState = rememberTextFieldState(initialText = initialSecurityCode)
    LaunchedEffect(show) {
        if (show) {
            keyState.setTextAndPlaceCursorAtEnd(initialKey)
            securityState.setTextAndPlaceCursorAtEnd(initialSecurityCode)
        }
    }
    GlassDialog(
        show = show,
        title = "高德 Web Key",
        backdrop = null,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            MiuixText(
                text = "在高德控制台创建「Web 端（JS API）」应用，填入 Key 和安全密钥。保存后会自动做一次地理编码校验，并给出错误码对应的排查建议。",
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            TextField(
                state = keyState,
                label = "Web Key",
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                state = securityState,
                label = "securityJsCode",
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
            )
            MiuixDialogActions(
                confirmText = "保存并测试",
                confirmEnabled = keyState.text.isNotBlank() && securityState.text.isNotBlank(),
                onDismiss = onDismiss,
                onConfirm = { onSave(keyState.text.toString().trim(), securityState.text.toString().trim()) },
            )
        }
    }
}

/** COUI 官方 Dialog + 自定义内容；输入框沿用当前主题的 Material 配色。 */
@Composable
internal fun CouiAmapKeyDialog(
    show: Boolean,
    initialKey: String,
    initialSecurityCode: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var key by remember(show) { mutableStateOf(initialKey) }
    var securityCode by remember(show) { mutableStateOf(initialSecurityCode) }
    CouiContentDialog(
        visible = show,
        title = "高德 Web Key",
        confirmLabel = "保存并测试",
        confirmEnabled = key.isNotBlank() && securityCode.isNotBlank(),
        onConfirm = { onSave(key.trim(), securityCode.trim()) },
        onDismiss = onDismiss,
    ) {
        CouiText(
            text = "在高德控制台创建「Web 端（JS API）」应用，填入 Key 和安全密钥。保存后会自动做一次地理编码校验，并给出错误码对应的排查建议。",
            kind = CouiTextKind.ItemSummary,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("Web Key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = securityCode,
            onValueChange = { securityCode = it },
            label = { Text("securityJsCode") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

/** MD3E 原生 Material3 弹窗。 */
@Composable
internal fun M3eAmapKeyDialog(
    show: Boolean,
    initialKey: String,
    initialSecurityCode: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    if (!show) return
    var key by remember(show) { mutableStateOf(initialKey) }
    var securityCode by remember(show) { mutableStateOf(initialSecurityCode) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("高德 Web Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "在高德控制台创建「Web 端（JS API）」应用，填入 Key 和安全密钥。" +
                        "保存后会自动做一次地理编码校验，并给出错误码对应的排查建议。",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Web Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = securityCode,
                    onValueChange = { securityCode = it },
                    label = { Text("securityJsCode") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = key.isNotBlank() && securityCode.isNotBlank(),
                onClick = { onSave(key.trim(), securityCode.trim()) },
            ) { Text("保存并测试") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
