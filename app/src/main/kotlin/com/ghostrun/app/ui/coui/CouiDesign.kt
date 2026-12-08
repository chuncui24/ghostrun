package com.ghostrun.app.ui.coui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import com.itos.coui.icons.CouiIcons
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonColors
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.InputDialog
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.effect.CouiShadowDefaults
import com.itos.coui.effect.CouiShadowOutline
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.effect.couiShadow
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Footer
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.theme.LocalCouiDarkTheme
import com.ghostrun.app.ui.theme.withGhostFont
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.LargeTopAppBar
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import com.itos.coui.layout.Scaffold

/**
 * COUI（ColorOS 17 / COUI-Kit）设计层。
 *
 * 这里只做三件事：
 * 1. 把 COUI-Kit 的官方 `Group` / `Item` / `Divider` / `Dialog` / `BottomSheet`
 *    接进 GhostRun 的业务回调；
 * 2. 提供三套皮肤共用的语义状态色；
 * 3. 提供地图页这类「无 Scaffold」页面所需的 COUI 浮层容器。
 *
 * **不再在这里自制造卡片、行、按钮和弹窗**——那些一律走库里的官方组件，
 * 保证圆角、留白、按压反馈、轮廓光和深浅色都与 ColorOS 17 一致。
 */

internal val CouiDark = androidx.compose.runtime.staticCompositionLocalOf { false }

/** COUI 语义状态色：和 Miuix、MD3E 保持同一套色相，避免同一状态三套颜色。 */
internal object CouiStatus {
    val success = Color(0xFF2E9E5B)
    val warning = Color(0xFFF2A33A)
    val error = Color(0xFFE5484D)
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
        surface = c.surface,
        onSurface = c.onSurface,
        surfaceVariant = c.container,
        onSurfaceVariant = c.onSurfaceVariant,
        surfaceContainerLowest = c.background,
        surfaceContainerLow = c.surface,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.container,
        surfaceContainerHighest = c.container,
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
        surface = c.surface,
        onSurface = c.onSurface,
        surfaceVariant = c.container,
        onSurfaceVariant = c.onSurfaceVariant,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = c.surface,
        surfaceContainer = c.surface,
        surfaceContainerHigh = c.container,
        surfaceContainerHighest = c.container,
        outline = c.onSurfaceVariant,
        outlineVariant = c.outlineVariant,
    )
}

/**
 * COUI 主题壳 + 窗口背景源。
 *
 * `ProvideCouiMenuBackdrop` 是 Menu / Dialog / BottomSheet 启用 COUI 模糊材质的**前提**，
 * 必须挂在整棵 COUI 树的根部；只在 COUI 皮肤下挂，不影响 Miuix / MD3E。
 */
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
            ) {
                ProvideCouiMenuBackdrop { windowSource ->
                    Box(Modifier.fillMaxSize().then(windowSource)) {
                        content()
                    }
                }
            }
        }
    }
}

/** 行尾箭头：COUI 官方 `Next` 图标，16dp 细箭头。 */
@Composable
internal fun CouiChevron() {
    Icon(
        imageVector = CouiIcons.Filled.Next,
        contentDescription = null,
        tint = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.size(16.dp),
    )
}

/** 行尾当前值：14sp、次级文字色，右对齐。 */
@Composable
internal fun CouiItemValue(text: String, color: Color = CouiTheme.colorScheme.onSurfaceVariant) {
    CouiText(
        text = text,
        kind = CouiTextKind.ItemValue,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 开关行：官方 `Item` + `Switch`，整行可点、可拖动、带 COUI 按压反馈。 */
@Composable
internal fun CouiSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingDescription: String? = null,
) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val interactive = enabled && !loading
    Item(
        modifier = modifier
            .couiButtonFeedback(CouiTheme.isDark, source, interactive, list = true)
            .toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                enabled = interactive,
                role = Role.Switch,
            ) { target ->
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                onCheckedChange(target)
            },
        title = {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) CouiTheme.colorScheme.onSurface else CouiTheme.colorScheme.onSurfaceVariant,
            )
        },
        summary = summary?.let {
            {
                CouiText(
                    text = it,
                    kind = CouiTextKind.ItemSummary,
                    color = if (enabled) CouiTheme.colorScheme.onSurfaceVariant
                    else CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                )
            }
        },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                onDragCheckedChange = onCheckedChange,
                interactionSource = source,
                enabled = interactive,
                loading = loading,
                loadingDescription = loadingDescription,
            )
        },
    )
}

/** 滑条行：标题 + 当前值 + 说明 + 官方 COUI Slider。 */
@Composable
internal fun CouiSliderRow(
    title: String,
    valueText: String,
    fraction: Double,
    onFractionChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CouiPageDefaults.rowPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) CouiTheme.colorScheme.onSurface else CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            CouiItemValue(valueText, CouiTheme.colorScheme.onSurfaceVariant)
        }
        if (summary != null) {
            CouiText(
                text = summary,
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(2.dp))
        Slider(
            value = fraction.toFloat().coerceIn(0f, 1f),
            onValueChange = { onFractionChange(it.toDouble()) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 选择行：点开 COUI 底部面板，选项用官方 `Item` + 勾选标记表达。
 * 面板标题、取消按钮、分组卡片全部由库提供，不再自造居中对齐的「单选弹窗」。
 */
@Composable
internal fun CouiPickerRow(
    title: String,
    selectedLabel: String,
    options: List<Pair<String, String>>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
) {
    val visible = remember { mutableStateOf(false) }
    val selectedIndex = options.indexOfFirst { it.first == selectedLabel }
    Item(
        modifier = modifier,
        onClick = { visible.value = true },
        title = { CouiText(text = title, kind = CouiTextKind.ItemTitle) },
        summary = summary?.let { { CouiText(text = it, kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) } },
        trailing = {
            CouiItemValue(selectedLabel)
            Spacer(Modifier.width(4.dp))
            CouiChevron()
        },
    )
    BottomSheet(
        visible = visible,
        titleContent = { CouiText(text = title, kind = CouiTextKind.SheetTitle) },
        leadingButton = CouiSheetButton(onClick = { visible.value = false }, label = "取消"),
        content = {
            options.forEachIndexed { index, (label, desc) ->
                Item(
                    onClick = {
                        visible.value = false
                        onSelect(index)
                    },
                    title = {
                        CouiText(
                            text = label,
                            kind = CouiTextKind.ItemTitle,
                            color = if (index == selectedIndex) CouiTheme.colorScheme.accent
                            else CouiTheme.colorScheme.onSurface,
                        )
                    },
                    summary = desc.takeIf { it.isNotBlank() }?.let {
                        { CouiText(text = it, kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) }
                    },
                    trailing = {
                        if (index == selectedIndex) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = CouiTheme.colorScheme.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
                if (index != options.lastIndex) Divider()
            }
        },
    )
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
        modifier = modifier.heightIn(min = 44.dp),
        text = text,
        onClick = onClick,
        enabled = enabled,
        style = CouiButtonStyle.Primary,
        colors = CouiButtonDefaults.primaryColors(),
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
        modifier = modifier.heightIn(min = 44.dp),
        text = text,
        onClick = onClick,
        enabled = enabled,
        style = CouiButtonStyle.Secondary,
        colors = CouiButtonDefaults.secondaryColors(),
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
        modifier = modifier.heightIn(min = 40.dp),
        text = text,
        onClick = onClick,
        enabled = enabled,
        style = CouiButtonStyle.Transparent,
        colors = colors,
    )
}

/** 圆形图标按钮：地图页和页头的紧凑操作。40dp 触控区，容器色底。 */
@Composable
internal fun CouiIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = CouiTheme.colorScheme.onSurface,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(CouiTheme.colorScheme.onSurface.copy(alpha = if (CouiDark.current) 0.10f else 0.06f))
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

/**
 * 地图浮层：COUI 的圆形大卡 + 官方投影。
 * 底色使用不透明的 `surface`，不再用深色模式下半透明的 `card`（那会让按钮看起来是透明的）。
 */
@Composable
internal fun CouiMapPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = CouiTheme.isDark
    val shape = CouiPageDefaults.shape
    val shadowModifier = if (Build.VERSION.SDK_INT >= 34) {
        Modifier.couiShadow(
            style = CouiShadowDefaults.menu(dark),
            outline = CouiShadowOutline.RoundRect,
            radius = 24.dp,
        )
    } else {
        Modifier.shadow(12.dp, shape)
    }
    Column(
        modifier = modifier
            .then(shadowModifier)
            .clip(shape)
            .background(CouiTheme.colorScheme.surface)
            .border(
                width = 0.6.dp,
                color = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.06f),
                shape = shape,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** 地图页顶部浮层：返回 + 标题/状态 + 尾部操作，和 COUI 顶栏同一套层级。 */
@Composable
internal fun CouiMapTopBar(
    title: String,
    subtitle: String,
    subtitleColor: Color,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    CouiMapPanel(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CouiIconButton(
                icon = CouiIcons.Filled.Back,
                contentDescription = "返回",
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f)) {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = CouiTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                CouiText(
                    text = subtitle,
                    kind = CouiTextKind.ItemSummary,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trailing?.invoke(this)
        }
    }
}

/**
 * 确认对话框：官方 `Dialog` + 默认 COUI 材质（API 33+ 有窗口源时自动模糊）。
 * 必须常驻调用，用 [visible] 控制显隐以保留退场动画。
 */
@Composable
internal fun CouiConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    val backdrop = rememberCouiWindowBackdrop()
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(CouiTheme.isDark)
    } else {
        null
    }
    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = title,
        message = message,
        dismissAction = CouiDialogAction("取消", onDismiss),
        confirmAction = CouiDialogAction(
            text = confirmLabel,
            onClick = onConfirm,
            style = if (destructive) CouiButtonStyle.Secondary else CouiButtonStyle.Primary,
            colors = if (destructive) {
                CouiButtonDefaults.secondaryColors().copy(content = CouiStatus.error)
            } else {
                null
            },
        ),
        material = material,
        backdrop = backdrop,
    )
}

/**
 * 内容对话框：官方 `Dialog` + 自定义 `ColumnScope` 内容。
 *
 * 用于导入确认这类带开关 / 多行摘要的弹窗，仍沿用 COUI 的弹窗材质与按钮；
 * [dismissLabel] 传 null 时只保留一个主按钮（如「知道了」）。
 * 必须常驻调用，用 [visible] 控制显隐以保留退场动画。
 */
@Composable
internal fun CouiContentDialog(
    visible: Boolean,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String? = "取消",
    confirmEnabled: Boolean = true,
    message: String? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val backdrop = rememberCouiWindowBackdrop()
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(CouiTheme.isDark)
    } else {
        null
    }
    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = title,
        message = message,
        dismissAction = dismissLabel?.let { CouiDialogAction(it, onDismiss) },
        confirmAction = CouiDialogAction(
            text = confirmLabel,
            onClick = onConfirm,
            enabled = confirmEnabled,
            style = CouiButtonStyle.Primary,
        ),
        material = material,
        backdrop = backdrop,
        content = content,
    )
}

/**
 * 单行输入对话框：官方 `InputDialog`（下划线输入框 + 键盘避让 + 弹窗材质）。
 * 必须常驻调用，用 [visible] 控制显隐。
 */
@Composable
internal fun CouiInputDialog(
    visible: Boolean,
    title: String,
    placeholder: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: (String) -> Boolean = { it.isNotBlank() },
) {
    val backdrop = rememberCouiWindowBackdrop()
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(CouiTheme.isDark)
    } else {
        null
    }
    // 每次显隐切换重建草稿，避免上次取消后残留。
    val state = remember(visible, initialValue) { TextFieldState(initialValue) }
    InputDialog(
        visible = visible,
        state = state,
        title = title,
        placeholder = placeholder,
        onDismissRequest = onDismiss,
        dismissAction = CouiDialogAction("取消", onDismiss),
        confirmAction = CouiDialogAction(
            text = confirmLabel,
            onClick = { onConfirm(state.text.toString().trim()) },
            enabled = confirmEnabled(state.text.toString()),
            style = CouiButtonStyle.Primary,
        ),
        material = material,
        backdrop = backdrop,
    )
}

/** 底部面板通用壳：标题 + 取消/完成 + 内容。 */
@Composable
internal fun CouiActionSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    title: String,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    BottomSheet(
        visible = visible,
        titleContent = { CouiText(text = title, kind = CouiTextKind.SheetTitle) },
        leadingButton = CouiSheetButton(onClick = { visible.value = false }, label = "取消"),
        trailingButton = if (confirmLabel != null && onConfirm != null) {
            CouiSheetButton(
                onClick = {
                    onConfirm()
                },
                label = confirmLabel,
                enabled = confirmEnabled,
            )
        } else {
            null
        },
        content = content,
    )
}

/**
 * COUI 页面骨架：`Scaffold` + 官方 `TopAppBar` / `LargeTopAppBar`。
 * 顶栏的模糊、滚动渐变、状态栏安全区全部由库处理；正文只消费返回的 padding。
 */
@Composable
internal fun CouiPageScaffold(
    title: String,
    large: Boolean = false,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val largeScrollBehavior =
        if (large) CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior() else null
    Scaffold(
        modifier = if (largeScrollBehavior != null) {
            Modifier.nestedScroll(largeScrollBehavior.nestedScrollConnection)
        } else {
            Modifier
        },
        containerColor = CouiTheme.colorScheme.background,
        // 底部安全区由页面正文自己留白（浮动底栏），避免和外层导航栏占位叠加。
        windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (large) {
                    LargeTopAppBar(
                    expandedTitleStyle = TextStyle(
                        fontSize = 40.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    collapsedTitleStyle = TextStyle(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    title = {
                        BasicText(
                            text = title,
                            style = LocalCouiTextStyle.current,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (onBack != null) CouiTopBarBack(onBack)
                    },
                    actions = actions,
                    scrollBehavior = largeScrollBehavior,
                )
            } else {
                TopAppBar(
                    title = { CouiText(text = title, kind = CouiTextKind.TopBar) },
                    navigationIcon = {
                        if (onBack != null) CouiTopBarBack(onBack)
                    },
                    actions = actions,
                )
                }
            }
        },
        content = content,
    )
}

/** 顶栏返回按钮：API 34+ 用 COUI 顶栏按钮，低版本回退 40dp 圆形按钮。只能放在顶栏槽位。 */
@Composable
internal fun CouiTopBarBack(onBack: () -> Unit) {
    val icon = CouiIcons.Filled.Back
    if (Build.VERSION.SDK_INT >= 34) {
        TopAppBarButton(onClick = onBack) {
            Icon(
                imageVector = icon,
                contentDescription = "返回",
                tint = CouiTheme.colorScheme.onSurface,
            )
        }
    } else {
        CouiIconButton(icon = icon, contentDescription = "返回", onClick = onBack)
    }
}

/**
 * 顶栏动作按钮：同 [CouiTopBarBack] 的门槛策略。
 *
 * 只能放在 COUI [TopAppBar] / [LargeTopAppBar] 的 actions 或返回槽位。
 * API 34+ 内部是官方 `TopAppBarButton`，组合时要求存在顶栏 backdrop；
 * 放到卡片正文、分组头或 BottomSheet 会直接抛 `IllegalStateException`。
 * 正文动作请用 [CouiIconButton]。
 */
@Composable
internal fun CouiTopBarAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = CouiTheme.colorScheme.onSurface,
) {
    if (Build.VERSION.SDK_INT >= 34) {
        TopAppBarButton(onClick = onClick, enabled = enabled) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
            )
        }
    } else {
        CouiIconButton(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            enabled = enabled,
            tint = tint,
        )
    }
}

/**
 * 分段选择：API 34+ 用官方 `SegmentedControl`；31–33 回退为同语言的 COUI 胶囊按钮组。
 * 地图浮层里不要传 backdrop，避免在浮层内部自采样。
 */
@Composable
internal fun CouiSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    if (Build.VERSION.SDK_INT >= 34) {
        SegmentedControl(
            modifier = modifier,
            labels = labels,
            selectedIndex = selectedIndex,
            onSelected = onSelected,
            small = small,
            backdrop = null,
        )
    } else {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Button(
                    modifier = Modifier.weight(1f),
                    text = label,
                    onClick = { onSelected(index) },
                    style = if (selected) CouiButtonStyle.Primary else CouiButtonStyle.Secondary,
                    colors = if (selected) CouiButtonDefaults.primaryColors()
                    else CouiButtonDefaults.secondaryColors(),
                )
            }
        }
    }
}
