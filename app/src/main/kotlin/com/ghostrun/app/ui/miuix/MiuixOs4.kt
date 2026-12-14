package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 是否允许实时毛玻璃效果：系统支持 + 用户没开低性能模式。
 *
 * 低性能模式只关渲染效果，不影响功能。
 */
internal fun glassEffectsEnabled(): Boolean =
    !com.ghostrun.app.ui.PerformanceMode.enabled && isRuntimeShaderSupported()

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
    minHeight: Dp = GlassDialogButtonDefaults.MinHeight,
    minWidth: Dp = GlassDialogButtonDefaults.MinWidth,
    onMap: Boolean = false,
    textStyle: TextStyle? = null,
) {
    // 地图上的按钮：GlassDialogButton 本体只有很淡的半透明填充，直接叠在浅色地图上
    // 几乎看不见（实机反馈「底下按钮变透明」）。这里补一层不透明 surface 胶囊 + 细边 + 阴影，
    // 玻璃层仍保留按压/材质，只是底下有实色兜底。
    // 圆角对齐 Miuix `ButtonDefaults.cornerRadius = 16dp`（此前 26dp 会把 36~40dp 高的按钮
    // 压成 Material 大胶囊，用户实机反馈「不像 Miuix」）。
    val shape = RoundedCornerShape(GhostShapes.control)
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
        // 宽度不足时 Text 会被裁成半个字（实机反馈「保存」两个字只剩笔画），
        // 用 minWidth 兜住按钮自身的最小宽度，而不是让文字去挤。
        modifier = if (minWidth > 0.dp) surfaced.widthIn(min = minWidth) else surfaced,
        enabled = enabled,
        role = role,
        cornerRadius = GlassDialogButtonDefaults.CornerRadius,
        minHeight = minHeight,
        insideMargin = GlassDialogButtonDefaults.InsideMargin,
    ) {
        Text(
            text = text,
            style = textStyle ?: MiuixTheme.textStyles.button,
            softWrap = false,
            maxLines = 1,
            // 兜底：极端字号/超长文案下宁可省略号，也不要像 Clip 那样把最后一个字切掉一半。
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
 * 全屏地图页顶部的 OS4 渐变遮罩。
 *
 * 地图是原生 View，Compose 的 layerBackdrop 采样不到它的像素，不能直接做
 * progressive blur；这里用同款 surface 渐变压暗 + 顶栏玻璃面板兜底，
 * 视觉上和列表页的 OS4 顶部渐变模糊一致，同时保证标题可读。
 */
@Composable
internal fun MiuixMapTopScrim(
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    topAlpha: Float = 0.78f,
) {
    val surface = MiuixTheme.colorScheme.surface
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(
                // 低性能模式只该关掉实时模糊，压盖仍然要「向下渐隐」。
                // 早先这里退化成 0.96 alpha 的整块纯色：实机上就是 180dp 的均匀色块，
                // 下边界是一条硬切边，把地图顶部整段吃掉（反馈「开低性能模式后顶部糊成一块」）。
                // 现在低性能分支走两段式渐变——和四段一样是一次带 shader 的矩形填充，
                // 成本差异可以忽略，省掉的应该是实时模糊采样，而不是渐隐本身。
                Modifier.background(
                    if (com.ghostrun.app.ui.PerformanceMode.enabled) {
                        Brush.verticalGradient(
                            0f to surface.copy(alpha = topAlpha),
                            1f to Color.Transparent,
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to surface.copy(alpha = topAlpha),
                            0.40f to surface.copy(alpha = topAlpha * 0.52f),
                            0.72f to surface.copy(alpha = topAlpha * 0.18f),
                            1f to Color.Transparent,
                        )
                    },
                ),
            ),
    )
}

/**
 * OS4 顶栏渐变模糊带（2026-12-07 第九轮）。
 *
 * 用 [Backdrop] 采样「顶栏以下的内容」，`progressiveTextureBlur` 从顶部满强度向底部渐隐，
 * 上面再压一层 surface 渐变，就是 HyperOS 4 / Miuix `GlassTopAppBar` 的
 * progressive blur 视觉；区别是这条带子**不依赖滚动状态判定**，页面一滚动内容钻进带子就被糊住。
 *
 * 为什么不用 `GlassTopAppBar(progressiveBlur = true)`：
 * 它内部的带子只在 `isContentScrolled && 大标题折叠进度 > 0` 时才出现，
 * 而列表页的滚动状态走的是外部 `ScrollState`，`expandable = false` 的二级页更是永远判不到，
 * 实机表现为「下滑了但顶部还是平的」。
 *
 * [backdrop] 为 null（无 AGSL / 原生地图页）时退化成同色 surface 渐变遮罩，保证标题可读。
 *
 * **高度必须等于顶栏自身高度**（不要再 `+ 26.dp` 之类的外扩）：带子底部就是正文起始线，
 * 首屏静止时带子下面没有任何内容，只有页面往上滚时才糊到东西；带子一旦比栏高，
 * 静止时就会糊住第一段正文（权限引导页实机反馈）。
 */
@Composable
internal fun MiuixOs4TopBlurBand(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp,
    blurRadius: Float = 26f,
) {
    val surface = MiuixTheme.colorScheme.surface
    if (backdrop == null || !glassEffectsEnabled()) {
        MiuixMapTopScrim(
            modifier = modifier,
            height = height,
            topAlpha = 0.72f,
        )
        return
    }
    // 强模糊在顶部（标题后面），到带子底部过渡成完全透明，和 OS4 的「渐隐」一致。
    val gradient = remember { ProgressiveBlur.Top.copy(startFraction = 0.52f, curve = 0.62f) }
    val scrimBrush = remember(surface) {
        Brush.verticalGradient(
            0f to surface.copy(alpha = 0.58f),
            0.32f to surface.copy(alpha = 0.44f),
            0.62f to surface.copy(alpha = 0.22f),
            0.85f to surface.copy(alpha = 0.06f),
            1f to Color.Transparent,
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            // drawBackdrop 为了让 blurRadius 的边缘不失真，会把采样层向外扩一圈（padding = 模糊半径），
            // 画出来的模糊结果也会溢出节点边界：不裁的话 26dp 的模糊会糊到带子下面 26dp 的正文，
            // 首屏第一段文字就变成「半透明糊字」（实机反馈「渐变挡住文字了」）。
            // clipToBounds 必须在 progressiveTextureBlur 之前，才能裁住它的绘制结果。
            .clipToBounds()
            .progressiveTextureBlur(
                backdrop = backdrop,
                shape = RectangleShape,
                gradient = gradient,
                blurRadius = blurRadius,
            )
            // drawWithContent 保证遮罩画在模糊层之上、但仍在页面内容之前（这条带子是独立节点）。
            .drawWithContent {
                drawContent()
                drawRect(brush = scrimBrush)
            },
    )
}

/**
 * OS4 胶囊内图标按钮。
 *
 * 和 [MiuixOs4Pill] 共用同一套高度、圆角、描边与容器色，用于撤销/删除这种
 * 只有图标的动作；不要再用裸 `IconButton`，否则会和旁边的胶囊按钮不是一套语言。
 */
@Composable
internal fun MiuixOs4IconPill(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = true,
    size: Dp = 40.dp,
) {
    val shape = RoundedCornerShape(GhostShapes.control)
    val container = if (active) {
        MiuixTheme.colorScheme.surfaceContainer
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val content = if (active) {
        MiuixTheme.colorScheme.onSurface
    } else {
        // 次级图标也别用 onSurfaceVariantSummary：它和 surfaceContainerHigh 的对比度太接近，
        // 地图玻璃上一眼看上去像「图标没画出来」（撤销/清空实机反馈）。
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.9f)
    }
    val disabledContent = MiuixTheme.colorScheme.disabledOnSecondaryVariant
    Button(
        onClick = onClick,
        modifier = modifier
            .size(size)
            .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f), shape),
        enabled = enabled,
        cornerRadius = GhostShapes.control,
        minWidth = size,
        minHeight = size,
        colors = ButtonDefaults.buttonColors(
            color = container,
            disabledColor = MiuixTheme.colorScheme.disabledSecondaryVariant,
            contentColor = content,
            disabledContentColor = disabledContent,
        ),
        insideMargin = PaddingValues(0.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) content else disabledContent,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * OS4 顶栏胶囊控件（底图切换 / 跟随定位 / 保存）。
 *
 * 之前直接套 Miuix `Button` / `GlassDialogButton`：前者在 44dp 行高里被 `insideMargin` 挤压，
 * 三个字只剩两个半；后者没有最小宽度，两个字的「保存」被裁成半个字。
 * 这里统一成：40dp 高、最小宽度、图标 + 14sp/20sp 行高的单行文字，
 * 文字永不换行、不省略号，宽度不够时先把按钮撑宽。
 *
 * 选中态**只能用不透明色**（[secondaryContainer] 这类 tonal 色）：早期用
 * `primary.copy(alpha = 0.14f)` 半透明底，`squircleSurface` 下面的阴影会透出来，
 * 浅色面板上会变成一块发灰的脏色，「跟随」实机就是这么变难看的。
 *
 * [primary] = true 时用主题色实心（等同 GlassDialogButtonRole.Primary），否则用 surfaceContainer 胶囊。
 */
@Composable
internal fun MiuixOs4Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    active: Boolean = true,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    minWidth: Dp = 0.dp,
    // 胶囊左右内边距：默认 16dp。窄屏上并排 5 枚两字胶囊时，16dp 会把文字挤到只剩
    // 半个字（实机反馈「加密 / 圆角」贴边），这类密集行显式传 10dp 换回呼吸空间。
    horizontalPadding: Dp = 16.dp,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val container = containerColor ?: when {
        primary -> MiuixTheme.colorScheme.primary
        active -> MiuixTheme.colorScheme.surfaceContainer
        else -> MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val content = contentColor ?: when {
        primary -> MiuixTheme.colorScheme.onPrimary
        active -> MiuixTheme.colorScheme.onSurface
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val shape = RoundedCornerShape(GhostShapes.control)
    val disabledContainer = if (primary) {
        MiuixTheme.colorScheme.disabledPrimaryButton
    } else {
        MiuixTheme.colorScheme.disabledSecondaryVariant
    }
    val disabledContent = if (primary) {
        MiuixTheme.colorScheme.disabledOnPrimaryButton
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }
    Button(
        onClick = onClick,
        modifier = modifier
            .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f), shape),
        enabled = enabled,
        cornerRadius = GhostShapes.control,
        minWidth = minWidth,
        minHeight = height,
        colors = ButtonDefaults.buttonColors(
            color = container,
            disabledColor = disabledContainer,
            contentColor = content,
            disabledContentColor = disabledContent,
        ),
        insideMargin = PaddingValues(horizontal = horizontalPadding),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = text,
                color = content,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                softWrap = false,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.padding(start = if (icon != null) 6.dp else 0.dp),
            )
        }
    }
}

/**
 * 玻璃面板上的次级文字色。
 *
 * `onSurfaceVariantSummary` 是「低强调」色，原本给不透明卡片用；叠在半透明玻璃 + 地图上，
 * 实测对比度只有 2 左右（实机截图反馈「运行中 / 速度变化曲线看不清」）。
 * 玻璃没有固定底色可依赖，统一改用 onSurface 的 72%：深色主题得到灰白、浅色主题得到深灰，
 * 两种主题在面板提亮/压深后都能保持在 4.5:1 以上。
 */
@Composable
internal fun miuixGlassSecondary(): Color =
    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)

/**
 * 玻璃面板上的主题色文字（状态、数值、提示）。
 *
 * 主题色是为实心按钮 / 图标设计的：深色主题的 primary 是饱和蓝，落在中灰玻璃上对比度不足 2:1，
 * 小字几乎糊成一片。这里按 surface 明暗把主题色向 onSurface 混合 ——
 * 深色主题提亮、浅色主题压深，色相保持不变，只把明度拉到可读区间。
 */
@Composable
internal fun miuixGlassAccent(): Color {
    val primary = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val darkSurface = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    return lerp(primary, onSurface, if (darkSurface) 0.62f else 0.45f)
}

/**
 * 页面内的 OS4 玻璃面板。
 *
 * 地图页有个硬约束：底图是原生 View，Compose 的 layerBackdrop 采不到它的像素，
 * 所以这里**做不了真背景模糊**，只能靠「半透明玻璃底色 + 高光边 + 投影」表达材质。
 *
 * 为什么不用官方 `GlassCard`：它内部会再画一层自己的玻璃面（矩形、不跟大圆角走），
 * 在「没有 backdrop 可采样」的地图页上就退化成一块白方块 —— 实机截图上就是
 * 「圆角框里套一个白色的长方形」（连续两轮反馈）。
 * 这里改成等效的自绘玻璃：圆角裁切 + surface 渐变 + 1dp 发丝高光边 + 投影，
 * 地图只剩一层淡淡的明暗（有玻璃感），正文又不会被路名盖住。
 *
 * 不透明度（2026-12-08 第三十轮）：原 50%→40%（模糊分支）在夜间地图上会把面板混成中灰，
 * 白字掉到 3.5:1、主题色小字掉到 2:1 以下（截图圈出的正是这些字）。面板必须先有
 * 稳定的明暗面，文字颜色才有意义：模糊分支提到 72%→60%，无模糊分支 88%→78%，
 * 地图仍能透出来，但面板已经明确落在 surface 一侧。
 */
@Composable
internal fun MiuixGlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = GhostShapes.mapOverlay,
    backdrop: Backdrop? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val surface = MiuixTheme.colorScheme.surface
    val blurEnabled = backdrop != null && glassEffectsEnabled()
    val solid = com.ghostrun.app.ui.PerformanceMode.enabled
    Box(
        modifier = modifier
            .shadow(12.dp, shape, clip = false)
            .clip(shape)
            .then(
                if (blurEnabled) {
                    Modifier.textureBlur(
                        backdrop = backdrop,
                        shape = shape,
                        blurRadius = 24f,
                        noiseCoefficient = 0.08f,
                    )
                } else {
                    Modifier
                },
            )
            .then(
                // 低性能模式：面板退化成纯色（无渐变），保证文字对比度同时省掉一层 shader。
                if (solid) {
                    Modifier.background(surface)
                } else {
                    Modifier.background(
                        brush = if (blurEnabled) {
                            Brush.verticalGradient(
                                colors = listOf(
                                    surface.copy(alpha = 0.72f),
                                    surface.copy(alpha = 0.60f),
                                ),
                            )
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    surface.copy(alpha = 0.88f),
                                    surface.copy(alpha = 0.78f),
                                ),
                            )
                        },
                    )
                },
            )
            .border(
                width = 1.dp,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                shape = shape,
            ),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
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

