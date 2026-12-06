package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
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
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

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
    onMap: Boolean = false,
) {
    // 地图上的按钮：GlassDialogButton 本体只有很淡的半透明填充，直接叠在浅色地图上
    // 几乎看不见（实机反馈「底下按钮变透明」）。这里补一层不透明 surface 胶囊 + 细边 + 阴影，
    // 玻璃层仍保留按压/材质，只是底下有实色兜底。
    val shape = RoundedCornerShape(26.dp)
    val surfaced = if (onMap) {
        modifier
            .shadow(8.dp, shape, clip = false)
            .background(MiuixTheme.colorScheme.surface, shape)
            .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f), shape)
    } else {
        modifier
    }
    GlassDialogButton(
        onClick = onClick,
        modifier = surfaced,
        enabled = enabled,
        role = role,
        // 组件默认圆角是 16dp（GlassDialogButtonDefaults 的 getter 是 internal，读不到）；
        // 地图上的按钮用 26dp 与表面层对齐。
        cornerRadius = if (onMap) 26.dp else 16.dp,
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

/**
 * 页面交互开关，对齐 Miuix Gallery「Appearance & Interaction」的默认值。
 *
 * Gallery 把它们做成开发者开关；GhostRun 统一按规范常开，先以 CompositionLocal 留出挂点：
 * 之后要做设置项时，只在根节点换 provide 值，不用改所有页面调用方。
 */
internal val LocalMiuixPageUserScroll = staticCompositionLocalOf { true }
internal val LocalMiuixScrollEndHaptic = staticCompositionLocalOf { true }

/**
 * 页面滚动容器统一的「滚动末端触感」。
 *
 * 对应 Miuix 的 `Modifier.scrollEndHaptic()`：列表惯性甩到顶/底边界时给一次系统触感，
 * 是 HyperOS 列表的标准反馈；开关关闭时退化成普通 Modifier。
 */
@Composable
internal fun Modifier.miuixScrollEndHaptic(): Modifier =
    if (LocalMiuixScrollEndHaptic.current) this.scrollEndHaptic() else this

/**
 * 页面纵向滚动容器：是否允许用户手指拖动由 [LocalMiuixPageUserScroll] 统一控制。
 *
 * 单独抽出来是为了让「页面用户滚动」不散落在每个页面里各写一份 `verticalScroll`。
 */
@Composable
internal fun Modifier.miuixPageVerticalScroll(state: ScrollState): Modifier =
    this.verticalScroll(state, enabled = LocalMiuixPageUserScroll.current)

