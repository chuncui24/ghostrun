package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.basic.PopupPositionProvider

/**
 * Miuix 规范弹窗集合。
 *
 * 为什么统一走 [GlassDialog] 而不是 `androidx.compose.ui.window.Dialog`：
 * - `Dialog` 是系统窗口，遮罩是 Compose 默认的黑色半透明平铺，圆角/边距/进出动画全部要自己拼，
 *   拼出来就是「原生安卓弹窗」的样子（用户实测反馈过）；
 * - [GlassDialog] 是 Miuix OS4 玻璃弹窗：`windowDimming` 遮罩、跟随屏幕圆角的 squircle 面板、
 *   HyperOS 的玻璃进出场 + 预测返回，`DialogDefaults` 的 12/24dp 内外边距全部与系统一致。
 *
 * 结构也照 OS4：标题居中在上，内容在下，底部是横向玻璃按钮（取消 tonal / 确认主色），
 * 不再用旧版的「文字按钮 + 竖分隔线」。
 */
internal data class MiuixDialogOption(
    val title: String,
    val summary: String? = null,
)

/** 弹窗底部按钮行：OS4 玻璃按钮，左取消、右确认。 */
@Composable
internal fun MiuixDialogActions(
    dismissText: String? = "取消",
    confirmText: String = "确定",
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    MiuixOs4DialogActions(
        dismissText = dismissText,
        confirmText = confirmText,
        confirmEnabled = confirmEnabled,
        destructive = destructive,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

/**
 * 弹窗底部「竖排按钮组」：动作多于两个时用，全部使用 OS4 玻璃按钮。
 */
@Composable
internal fun MiuixDialogActionStack(
    actions: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
) {
    MiuixOs4DialogActionStack(actions = actions, modifier = modifier)
}

/**
 * 行内下拉选择（Miuix `Dropdown` 的交互）：点这一行，选项列表贴着该行弹出。
 *
 * 这是设置页单选的标准形态（视频里 TopAppBar Style / FloatingNavigationBar Style 就是它），
 * 比居中弹窗更贴近 MIUI 设置页；弹层用 [OverlayListPopup] + [ListPopupColumn]，
 * 宽度按最宽项自适应、上下自动翻转，行内组件仍是 [BasicComponent]。
 */
@Composable
internal fun MiuixDropdownRow(
    title: String,
    subtitle: String? = null,
    options: List<MiuixDialogOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = title,
            summary = subtitle,
            onClick = { expanded = true },
            endActions = {
                Text(
                    text = options.getOrNull(selectedIndex)?.title.orEmpty(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body1.fontSize,
                )
                // 文字和下拉箭头之间必须留间距，否则挤在一起（实机反馈过）。
                DropdownArrowEndAction(
                    actionColor = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    modifier = Modifier.padding(start = 8.dp),
                )
            },
        )
        OverlayListPopup(
            show = expanded,
            // 弹层右对齐到该行，和 MIUI 的下拉一致；不压暗背景。
            alignment = PopupPositionProvider.Align.End,
            enableWindowDim = false,
            onDismissRequest = { expanded = false },
        ) {
            ListPopupColumn {
                options.forEachIndexed { index, option ->
                    BasicComponent(
                        // 弹层里只放标题：单行、紧凑，和 MIUI 下拉一致。
                        // 详细说明留在该行的 subtitle 里，不在弹层里重复。
                        title = option.title,
                        // 选中项文字用主色（MIUI 下拉的选中态）。
                        titleColor = if (index == selectedIndex) {
                            BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.primary)
                        } else {
                            BasicComponentDefaults.titleColor()
                        },
                        onClick = {
                            expanded = false
                            onSelect(index)
                        },
                        endActions = {
                            if (index == selectedIndex) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * 二次确认弹窗：标题 + 正文 + 取消/确认。
 *
 * [destructive] 为 true 时确认按钮用错误色（删除类操作）。
 */
@Composable
internal fun MiuixConfirmDialog(
    show: Boolean,
    title: String,
    message: String,
    confirmText: String = "确定",
    dismissText: String = "取消",
    destructive: Boolean = false,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    GlassDialog(
        show = show,
        title = title,
        // 弹窗在页面 layerBackdrop 的采样范围内，不能再采样同一份内容，否则自采样递归。
        backdrop = null,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = message,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            MiuixDialogActions(
                dismissText = dismissText,
                confirmText = confirmText,
                destructive = destructive,
                onDismiss = onDismissRequest,
                onConfirm = onConfirm,
            )
        }
    }
}

/** 单行文本输入弹窗：标题 + 输入框 + 取消/确认。 */
@Composable
internal fun MiuixInputDialog(
    show: Boolean,
    title: String,
    label: String,
    initialValue: String,
    confirmText: String = "确定",
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val textState = rememberTextFieldState(initialText = initialValue)
    // 每次打开都用最新入参重置，避免沿用上一次的输入；关闭时不再重置，退场动画里不会闪成空框。
    LaunchedEffect(show) {
        if (show) textState.setTextAndPlaceCursorAtEnd(initialValue)
    }
    GlassDialog(
        show = show,
        title = title,
        // 弹窗在页面 layerBackdrop 的采样范围内，不能再采样同一份内容，否则自采样递归。
        backdrop = null,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 输入框必须用 Miuix 基础 TextField，而不是 GlassTextField：
            // 玻璃输入框在玻璃弹窗里是透明底，开启动态取色后整块输入区只剩一行文字，
            // 完全没有系统弹窗里「灰底圆角输入框」的层次（实机反馈）。
            // 基础 TextField 的默认 colors.backgroundColor 就是 secondaryContainer（浅灰/深灰），
            // 正是 HyperOS 弹窗输入框的规范底色。
            TextField(
                state = textState,
                label = label,
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp),
            )
            MiuixDialogActions(
                confirmText = confirmText,
                confirmEnabled = textState.text.isNotBlank(),
                onDismiss = onDismissRequest,
                onConfirm = { onConfirm(textState.text.toString()) },
            )
        }
    }
}
