package com.ghostrun.app.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonColors
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiDarkTheme
import com.ghostrun.app.ui.theme.withGhostFont

/**
 * COUI（ColorOS 17 / COUI-Kit）独立主题的设计层。
 *
 * 这一层只放「COUI 自己的一套」原子组件：色板、页面留白、分组卡片、列表行、
 * 胶囊按钮、滑条、开关、对话框。COUI 的首页 / 路径 / 设置 / 编辑 / 模拟 / 录制
 * 全部从这一层搭出来，不再经过任何 `M3e*` 组件或 `M3eSkin` 分支。
 */

internal val CouiDark = androidx.compose.runtime.staticCompositionLocalOf { false }

/** COUI 语义状态色：和 Miuix、MD3E 保持同一套色相，避免同一状态三套颜色。 */
internal object CouiStatus {
    val success = Color(0xFF2E9E5B)
    val warning = Color(0xFFF2A33A)
    val error = Color(0xFFE5484D)
}

/** COUI 文字样式。ColorOS 用的是系统字体，字号跨度比 Material 更大。 */
internal object CouiType {
    val pageTitle = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
    val hero = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val itemTitle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    val itemSummary = TextStyle(fontSize = 13.sp, lineHeight = 19.sp)
    val groupTitle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
    val value = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
    val button = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)
    val navLabel = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

/** COUI 页面留白与形状。 */
internal object CouiDimen {
    val pagePadding = 16.dp
    val cardRadius = 24.dp
    val cardGap = 12.dp
    val sectionGap = 22.dp
    val rowPaddingH = 18.dp
    val rowPaddingV = 14.dp
    val buttonHeight = 44.dp
}

/** ColorOS 色板 → Material 3 ColorScheme：只给 Material 图标/滑条/开关兜底，页面不靠它取色。 */
private fun couiMaterialScheme(dark: Boolean, c: com.itos.coui.theme.CouiColorScheme) = if (dark) {
    darkColorScheme(
        primary = c.accent,
        onPrimary = c.onAccent,
        primaryContainer = c.accent.copy(alpha = 0.24f),
        onPrimaryContainer = c.onSurface,
        secondary = c.accent,
        onSecondary = c.onAccent,
        secondaryContainer = c.container,
        onSecondaryContainer = c.onSurface,
        tertiary = c.accent,
        onTertiary = c.onAccent,
        tertiaryContainer = CouiStatus.warning.copy(alpha = 0.24f),
        onTertiaryContainer = c.onSurface,
        error = CouiStatus.error,
        onError = Color.White,
        errorContainer = CouiStatus.error.copy(alpha = 0.24f),
        onErrorContainer = c.onSurface,
        background = c.background,
        onBackground = c.onSurface,
        surface = c.background,
        onSurface = c.onSurface,
        surfaceVariant = c.container,
        onSurfaceVariant = c.onSurfaceVariant,
        surfaceContainerLowest = c.background,
        surfaceContainerLow = c.card,
        surfaceContainer = c.card,
        surfaceContainerHigh = c.card,
        surfaceContainerHighest = c.onSurface.copy(alpha = 0.10f),
        outline = c.onSurfaceVariant,
        outlineVariant = c.outlineVariant,
    )
} else {
    lightColorScheme(
        primary = c.accent,
        onPrimary = c.onAccent,
        primaryContainer = c.accent.copy(alpha = 0.14f),
        onPrimaryContainer = c.onSurface,
        secondary = c.accent,
        onSecondary = c.onAccent,
        secondaryContainer = c.container,
        onSecondaryContainer = c.onSurface,
        tertiary = c.accent,
        onTertiary = c.onAccent,
        tertiaryContainer = CouiStatus.warning.copy(alpha = 0.20f),
        onTertiaryContainer = c.onSurface,
        error = CouiStatus.error,
        onError = Color.White,
        errorContainer = CouiStatus.error.copy(alpha = 0.14f),
        onErrorContainer = c.onSurface,
        background = c.background,
        onBackground = c.onSurface,
        surface = c.background,
        onSurface = c.onSurface,
        surfaceVariant = c.container,
        onSurfaceVariant = c.onSurfaceVariant,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = c.card,
        surfaceContainer = c.card,
        surfaceContainerHigh = c.card,
        surfaceContainerHighest = c.onSurface.copy(alpha = 0.06f),
        outline = c.onSurfaceVariant,
        outlineVariant = c.outlineVariant,
    )
}

/** COUI 主题壳：不接 Monet，强调色固定走 ColorOS 的蓝。 */
@Composable
internal fun CouiScope(dark: Boolean, content: @Composable () -> Unit) {
    CouiTheme(darkTheme = dark) {
        CompositionLocalProvider(
            CouiDark provides dark,
            LocalCouiDarkTheme provides dark,
        ) {
            MaterialTheme(
                colorScheme = couiMaterialScheme(dark, CouiTheme.colorScheme),
                typography = Typography().withGhostFont(),
                content = content,
            )
        }
    }
}

/** COUI 大标题：ColorOS 的「设置」式页头，左侧大字号，右侧可选动作。 */
@Composable
internal fun CouiPageTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = CouiDimen.pagePadding + 4.dp, end = CouiDimen.pagePadding, top = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = CouiType.pageTitle,
                color = CouiTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

/** 分组卡片：分组标题 + 纯色圆角卡面 + 可选脚注，ColorOS 设置页的基本单元。 */
@Composable
internal fun CouiGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            CouiText(
                text = title,
                kind = CouiTextKind.GroupTitle,
                color = CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = CouiDimen.pagePadding + 16.dp,
                    end = CouiDimen.pagePadding + 16.dp,
                    top = CouiDimen.sectionGap,
                    bottom = 8.dp,
                ),
            )
        } else {
            Spacer(modifier = Modifier.height(CouiDimen.cardGap))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDimen.pagePadding)
                .clip(RoundedCornerShape(CouiDimen.cardRadius))
                .background(CouiTheme.colorScheme.card),
            content = content,
        )
        if (footer != null) {
            CouiText(
                text = footer,
                kind = CouiTextKind.GroupFooter,
                color = CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = CouiDimen.pagePadding + 16.dp,
                    end = CouiDimen.pagePadding + 16.dp,
                    top = 8.dp,
                ),
            )
        }
    }
}

/** 卡片内的一行：图标（可选）+ 标题/摘要 + 尾部插槽。 */
@Composable
internal fun CouiRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = CouiDimen.rowPaddingH, vertical = CouiDimen.rowPaddingV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CouiTheme.colorScheme.accent.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CouiTheme.colorScheme.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = CouiType.itemTitle,
                color = if (enabled) CouiTheme.colorScheme.onSurface else CouiTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary != null) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = summary,
                    style = CouiType.itemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke(this)
    }
}

/** 行分隔线：ColorOS 的缩进与标题文字对齐。 */
@Composable
internal fun CouiDivider(startIndent: Int = 18, endIndent: Int = 18) {
    // 发丝线：COUI 的 outlineVariant 本身偏深，直接 45% 叠在浅色卡上是「切卡片」的观感。
    // 改成 onSurface 极低透明度的细线，并且左右等距内缩 —— 只用来分隔，不抢视觉。
    val dark = CouiDark.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startIndent.dp, end = endIndent.dp)
            .height(1.dp)
            .background(CouiTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.14f else 0.07f)),
    )
}

/** 开关行：标题/摘要 + COUI Switch。 */
@Composable
internal fun CouiSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    CouiRow(
        title = title,
        summary = summary,
        modifier = modifier,
        enabled = enabled,
        onClick = { if (enabled) onCheckedChange(!checked) },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        },
    )
}

/** 滑条行：标题 + 当前值 + 0..1 滑条。 */
@Composable
internal fun CouiSliderRow(
    title: String,
    valueText: String,
    fraction: Double,
    onFractionChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CouiDimen.rowPaddingH, vertical = 12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = CouiType.itemTitle,
                color = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = CouiType.value,
                color = CouiTheme.colorScheme.accent,
            )
        }
        if (hint != null) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = hint,
                style = CouiType.caption,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = fraction.toFloat().coerceIn(0f, 1f),
            onValueChange = { onFractionChange(it.toDouble()) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 选择行：点开底部居中的单选项对话框。 */
@Composable
internal fun CouiPickerRow(
    title: String,
    selectedLabel: String,
    options: List<Pair<String, String>>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    CouiRow(
        title = title,
        summary = subtitle,
        modifier = modifier,
        onClick = { open = true },
        trailing = {
            Text(
                text = selectedLabel,
                style = CouiType.value,
                color = CouiTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp),
            )
        },
    )
    if (open) {
        CouiChoiceDialog(
            title = title,
            options = options,
            selectedIndex = options.indexOfFirst { it.first == selectedLabel },
            onSelect = { index ->
                open = false
                onSelect(index)
            },
            onDismiss = { open = false },
        )
    }
}

/** COUI 主按钮（强调色胶囊）。 */
@Composable
internal fun CouiPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        text = text,
        onClick = onClick,
        enabled = enabled,
        style = CouiButtonStyle.Primary,
        colors = CouiButtonDefaults.primaryColors(),
        modifier = modifier.heightIn(min = CouiDimen.buttonHeight),
    )
}

/** COUI 次按钮（容器色胶囊）。 */
@Composable
internal fun CouiSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        text = text,
        onClick = onClick,
        enabled = enabled,
        style = CouiButtonStyle.Secondary,
        colors = CouiButtonDefaults.secondaryColors(),
        modifier = modifier.heightIn(min = CouiDimen.buttonHeight),
    )
}

/** COUI 文字按钮（无底色）；[danger] 用状态红。 */
@Composable
internal fun CouiTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val colors: CouiButtonColors = CouiButtonDefaults.transparentColors().copy(
        content = if (danger) CouiStatus.error else CouiTheme.colorScheme.accent,
        disabledContent = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        surface = Color.Transparent,
        disabledSurface = Color.Transparent,
    )
    Button(
        text = text,
        onClick = onClick,
        enabled = enabled,
        style = CouiButtonStyle.Transparent,
        colors = colors,
        modifier = modifier.heightIn(min = CouiDimen.buttonHeight),
    )
}

/** 圆形图标按钮：地图页和页头的紧凑操作。 */
@Composable
internal fun CouiIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = CouiTheme.colorScheme.accent,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CouiTheme.colorScheme.container)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 小胶囊标签：状态/当前/图层切换。 */
@Composable
internal fun CouiChip(
    text: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val container = if (active) {
        CouiTheme.colorScheme.accent.copy(alpha = 0.14f)
    } else {
        CouiTheme.colorScheme.container
    }
    val content = if (active) CouiTheme.colorScheme.accent else CouiTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(container)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(text = text, style = CouiType.caption, color = content, maxLines = 1)
    }
}

/** COUI 对话框壳：白色大圆角面板 + 标题 + 内容 + 底部胶囊按钮。 */
@Composable
internal fun CouiDialogPanel(
    title: String,
    onDismissRequest: () -> Unit,
    message: String? = null,
    buttons: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(CouiTheme.colorScheme.card)
                .padding(horizontal = 24.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                color = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            if (message != null) {
                Text(
                    text = message,
                    style = CouiType.itemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            content()
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = buttons,
            )
        }
    }
}

/** 确认对话框。 */
@Composable
internal fun CouiConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    CouiDialogPanel(
        title = title,
        message = message,
        onDismissRequest = onDismiss,
        buttons = {
            CouiSecondaryButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            if (destructive) {
                CouiTextButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    danger = true,
                    modifier = Modifier.weight(1f),
                )
            } else {
                CouiPrimaryButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    )
}

/** 单行输入对话框：COUI 的填充式输入框（container 底色 + 14dp 圆角）。 */
@Composable
internal fun CouiInputDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: (String) -> Boolean = { it.isNotBlank() },
    extraActionLabel: String? = null,
    onExtraAction: (String) -> Unit = {},
    extraContent: @Composable ColumnScope.() -> Unit = {},
) {
    var value by remember { mutableStateOf(initialValue) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    CouiDialogPanel(
        title = title,
        onDismissRequest = onDismiss,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CouiTheme.colorScheme.container)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = label,
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                BasicTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    textStyle = CouiType.itemTitle.copy(color = CouiTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(CouiTheme.colorScheme.accent),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            keyboard?.hide()
                            if (confirmEnabled(value)) onConfirm(value.trim())
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    decorationBox = { inner ->
                        Box {
                            if (value.isEmpty()) {
                                Text(
                                    text = "请输入$label",
                                    style = CouiType.itemTitle,
                                    color = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            extraContent()
        },
        buttons = {
            CouiSecondaryButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            if (extraActionLabel != null) {
                CouiTextButton(
                    text = extraActionLabel,
                    onClick = { onExtraAction(value.trim()) },
                    enabled = confirmEnabled(value),
                    modifier = Modifier.weight(1f),
                )
            }
            CouiPrimaryButton(
                text = confirmLabel,
                onClick = { onConfirm(value.trim()) },
                enabled = confirmEnabled(value),
                modifier = Modifier.weight(1f),
            )
        },
    )
}

/** 单选对话框：标题 + 选项列表，点选即关。 */
@Composable
internal fun CouiChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(CouiTheme.colorScheme.card)
                .padding(vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                color = CouiTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            options.forEachIndexed { index, (label, desc) ->
                if (index > 0) CouiDivider(startIndent = 24)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(index) }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = CouiType.itemTitle,
                            color = CouiTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = desc,
                            style = CouiType.itemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (index == selectedIndex) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = CouiTheme.colorScheme.accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            CouiSecondaryButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            )
        }
    }
}
