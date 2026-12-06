package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 当前页面内容的 OS4 玻璃采样源，只给页面外的 `GlassNavigationBar` 使用。
 *
 * 页面内部的 GlassDialog / GlassIconButton / GlassDropdownPreference **不能**复用这份 backdrop：
 * 它们本身就在 `layerBackdrop` 的采样范围里，再采样同一份内容会形成自采样递归，
 * RenderThread 在 `MiBackgroundBlurBlend` 里直接栈溢出。页面内玻璃控件统一传 `backdrop = null`。
 */
internal val LocalMiuixBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Miuix OS4 按钮：统一走 `miuix-glass` 的 GlassDialogButton，
 * 普通操作用半透明 tonal 底、主操作用主题色、删除用 destructive 文字色。
 *
 * 之前各页面直接用 Miuix `Button`（16dp 圆角实心），在浅色卡片上看起来仍像 Material
 * 的方块按钮；OS4 的玻璃按钮高度、内边距、按压反馈都由 GlassDialogButton 自己算。
 */
@Composable
internal fun MiuixOs4Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
    minHeight: Dp = 44.dp,
) {
    GlassDialogButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        role = role,
        minHeight = minHeight,
        insideMargin = PaddingValues(horizontal = 10.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.button,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** OS4 弹窗底部横向按钮：取消（tonal）+ 确认（主色 / 删除色），不再用文字按钮和分隔线。 */
@Composable
internal fun MiuixOs4DialogActions(
    dismissText: String? = "取消",
    confirmText: String = "确定",
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (dismissText != null) {
            MiuixOs4Button(
                text = dismissText,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Normal,
                minHeight = 50.dp,
            )
        }
        MiuixOs4Button(
            text = confirmText,
            onClick = onConfirm,
            modifier = Modifier.weight(1f),
            enabled = confirmEnabled,
            role = if (destructive) GlassDialogButtonRole.Destructive else GlassDialogButtonRole.Primary,
            minHeight = 50.dp,
        )
    }
}

/** OS4 弹窗竖排按钮组：三个及以上动作时使用，第一个为主操作。 */
@Composable
internal fun MiuixOs4DialogActionStack(
    actions: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        actions.forEachIndexed { index, (label, action) ->
            MiuixOs4Button(
                text = label,
                onClick = action,
                modifier = Modifier.fillMaxWidth(),
                role = if (index == 0) GlassDialogButtonRole.Primary else GlassDialogButtonRole.Normal,
                minHeight = 50.dp,
            )
        }
    }
}

/**
 * 页面内的 OS4 玻璃面板。
 *
 * `GlassCard` 本身只画一层很淡的 translucent fill，直接放在地图上几乎看不见；
 * 页面内又不能再复用 `LocalMiuixBackdrop`（会自采样递归）。这里在官方 `GlassCard`
 * 外补一层主题色半透明渐变 + 1dp 高光边 + 阴影，既保留 GlassCard 的内容语义，
 * 又能在全屏地图上形成可读的“磨砂玻璃”层。
 */
@Composable
internal fun MiuixGlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 23.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val surface = MiuixTheme.colorScheme.surface
    GlassCard(
        modifier = modifier
            .shadow(10.dp, shape, clip = false)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        surface.copy(alpha = 0.92f),
                        surface.copy(alpha = 0.78f),
                    ),
                ),
                shape = shape,
            )
            .border(
                width = 1.dp,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                shape = shape,
            ),
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(0.dp),
        colors = GlassCardDefaults.colors(color = Color.Transparent),
        content = content,
    )
}

