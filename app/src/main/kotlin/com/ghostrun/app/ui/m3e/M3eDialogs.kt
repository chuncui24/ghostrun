package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/**
 * MD3E 对话框套件：确认 / 输入 / 单选列表。
 *
 * 三者共用同一套外壳（M3 `AlertDialog` + [M3eRadius.hero] 圆角 + 标题 SemiBold），
 * 保证 MD3E 侧所有弹层风格一致 —— 不再出现「删除确认是一个样子、重命名又是另一个样子」。
 * 状态色一律走 [M3eStatus] / `MaterialTheme.colorScheme`（危险操作用 `colorScheme.error`），
 * 字号与间距一律走 [M3eType] / [M3eSpace]。
 *
 * 这些对话框**只做 UI 层**：不持有业务状态、不自己决定「删不删 / 存不存」，
 * 一律把用户的选择通过回调交给调用方。调用方负责真正的业务动作与收尾
 * （例如录制页退出时的 `onStopRecording()`）。
 *
 * 需要第三个动作时（例如录制页放弃确认里的「去保存」），
 * 用 `extraActionLabel` + `onExtraAction`：它排在确认按钮左侧，与确认按钮同组。
 */

/**
 * 确认对话框：标题 + 说明文字 + [额外动作] + 取消 + 确认。
 *
 * @param destructive 确认按钮是否是危险操作（用 `colorScheme.error` 上色），例如删除路线、放弃退出。
 * @param confirmEnabled 确认按钮是否可点（例如点数不足 2 个时不能保存）。
 * @param extraActionLabel 第三动作文案；为 null 时不渲染该按钮。
 */
@Composable
internal fun M3eConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "取消",
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null,
    extraActionEnabled: Boolean = true,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(M3eRadius.hero),
        title = { Text(text = title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d12)) {
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.body),
                )
                if (extraContent != null) {
                    extraContent()
                }
            }
        },
        confirmButton = {
            Row {
                if (extraActionLabel != null && onExtraAction != null) {
                    TextButton(onClick = onExtraAction, enabled = extraActionEnabled) {
                        Text(extraActionLabel)
                    }
                }
                TextButton(onClick = onConfirm, enabled = confirmEnabled) {
                    Text(
                        text = confirmLabel,
                        color = if (destructive) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        },
    )
}

/**
 * 输入对话框：标题 + [摘要] + 输入框 + [额外内容] + [额外动作] + 取消 + 确认。
 *
 * 输入值只在对话框内部持有，点击确认/额外动作时把**当前值**交给回调；
 * 取消或点外部关闭时丢弃，不回调。
 *
 * @param summary 输入框上方的摘要文字（例如「已采集 120 个航点 · 3.2 km」）。
 * @param confirmEnabled 根据当前输入决定确认/额外动作是否可点（返回 false 时置灰）。
 * @param extraContent 输入框下方的额外控件（例如录制保存里的「闭环路线」开关行）。
 * @param extraActionLabel 第三动作文案；为 null 时不渲染该按钮。
 */
@Composable
internal fun M3eInputDialog(
    title: String,
    initialValue: String,
    label: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "取消",
    summary: String? = null,
    confirmEnabled: (String) -> Boolean = { true },
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
    extraActionLabel: String? = null,
    onExtraAction: ((String) -> Unit)? = null,
) {
    var value by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(M3eRadius.hero),
        title = { Text(text = title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d12)) {
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = LocalTextStyle.current.merge(M3eType.bodySmall),
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (extraContent != null) {
                    extraContent()
                }
            }
        },
        confirmButton = {
            Row {
                if (extraActionLabel != null && onExtraAction != null) {
                    TextButton(
                        onClick = { onExtraAction(value) },
                        enabled = confirmEnabled(value),
                    ) {
                        Text(extraActionLabel)
                    }
                }
                TextButton(
                    onClick = { onConfirm(value) },
                    enabled = confirmEnabled(value),
                ) {
                    Text(confirmLabel, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        },
    )
}

/**
 * 单选列表对话框：标题 + 可滚动的单选列表 + 取消。
 *
 * 选中即回调并关闭（不需要额外「确定」按钮）——与设置页原有的选择器行为一致。
 *
 * @param options `first` = 选项标题，`second` = 可选的副标题（为 null 或空白时不渲染）。
 * @param selectedIndex 当前选中项下标；不在范围内时全部未选中。
 */
@Composable
internal fun M3eSingleChoiceDialog(
    title: String,
    options: List<Pair<String, String?>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "取消",
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(M3eRadius.hero),
        title = { Text(text = title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                options.forEachIndexed { index, option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(vertical = M3eSpace.d6),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == selectedIndex,
                            onClick = { onSelect(index) },
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = M3eSpace.d6),
                            verticalArrangement = Arrangement.spacedBy(M3eSpace.d2),
                        ) {
                            Text(
                                text = option.first,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = LocalTextStyle.current.merge(M3eType.optionTitle),
                            )
                            if (!option.second.isNullOrBlank()) {
                                Text(
                                    text = option.second.orEmpty(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = LocalTextStyle.current.merge(M3eType.captionLoose),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        },
    )
}
