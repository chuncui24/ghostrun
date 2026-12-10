package com.ghostrun.app.ui.m3e

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.theme.animateGhostColors
import com.ghostrun.app.ui.theme.withGhostAmoled
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiDarkTheme

/**
 * MD3E（Material 3 Expressive）设计套件。
 *
 * 与 Miuix 那套完全独立：颜色、圆角、字号、控件结构都按 Material 3 表达性风格重做，
 * 不再复用 Miuix 的 Card/BasicComponent，也不再共用「设置页只有主题切换」的临时实现。
 *
 * 视觉基调（对齐用户给的参考风格）：
 * - 大圆角（卡片 24–28dp、按钮全圆角）、大字号状态标题、明显的色块分区；
 * - 页面背景用 surface，卡片用 surfaceContainer，主操作才用 primary；
 * - 每个分区前有小号分区标签（字母间距略大、次级色），层级靠「留白 + 色块」而不是描边。
 */

private val M3eLightColors = lightColorScheme(
    primary = Color(0xFF2C6A4B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB0F1CD),
    onPrimaryContainer = Color(0xFF002114),
    secondary = Color(0xFF506353),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E8D4),
    onSecondaryContainer = Color(0xFF0E1F13),
    tertiary = Color(0xFF3B6470),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBFE9F8),
    onTertiaryContainer = Color(0xFF001F27),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7FBF3),
    onBackground = Color(0xFF191D17),
    surface = Color(0xFFF7FBF3),
    onSurface = Color(0xFF191D17),
    surfaceVariant = Color(0xFFDCE5D9),
    onSurfaceVariant = Color(0xFF414941),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5ED),
    surfaceContainer = Color(0xFFEBEFE7),
    surfaceContainerHigh = Color(0xFFE5E9E1),
    surfaceContainerHighest = Color(0xFFDFE4DC),
    surfaceBright = Color(0xFFFBFEF7),
    surfaceDim = Color(0xFFD7DBD3),
    outline = Color(0xFF71796F),
    outlineVariant = Color(0xFFC1C9BD),
)

private val M3eDarkColors = darkColorScheme(
    primary = Color(0xFF95D5B2),
    onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF14523A),
    onPrimaryContainer = Color(0xFFB0F1CD),
    secondary = Color(0xFFB7CCB9),
    onSecondary = Color(0xFF233427),
    secondaryContainer = Color(0xFF394B3D),
    onSecondaryContainer = Color(0xFFD3E8D4),
    tertiary = Color(0xFFA3CDDB),
    onTertiary = Color(0xFF033541),
    tertiaryContainer = Color(0xFF224C58),
    onTertiaryContainer = Color(0xFFBFE9F8),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF101410),
    onBackground = Color(0xFFE1E4DC),
    surface = Color(0xFF101410),
    onSurface = Color(0xFFE1E4DC),
    surfaceVariant = Color(0xFF414941),
    onSurfaceVariant = Color(0xFFC1C9BD),
    surfaceContainerLowest = Color(0xFF0B0F0B),
    surfaceContainerLow = Color(0xFF191D18),
    surfaceContainer = Color(0xFF1D211C),
    surfaceContainerHigh = Color(0xFF272B26),
    surfaceContainerHighest = Color(0xFF323630),
    surfaceBright = Color(0xFF373C35),
    surfaceDim = Color(0xFF101410),
    outline = Color(0xFF8B938A),
    outlineVariant = Color(0xFF414941),
)

private val M3eShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * 同一套页面结构下的两种设计原语。
 *
 * - [MD3E]：Material 3 表达性（原有实现）；
 * - [COUI]：COUI-Kit / ColorOS 17（第三套界面，卡片、行、按钮、底栏换成 COUI 组件）。
 */
enum class M3eSkin { MD3E, COUI }

internal val LocalM3eSkin = staticCompositionLocalOf { M3eSkin.MD3E }

/** MD3E 主题壳：浅色/深色由外部决定，不跟随 Miuix 的 ThemeController。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun M3eTheme(
    dark: Boolean,
    monet: Boolean = false,
    keyColor: Int = 0,
    paletteStyle: String = "TonalSpot",
    colorSpec: String = "SPEC_2025",
    amoled: Boolean = false,
    skin: M3eSkin = M3eSkin.MD3E,
    content: @Composable () -> Unit,
) {
    if (skin == M3eSkin.COUI) {
        // COUI 自带 ColorOS 色板，不接 Monet：壁纸取色会把强调色改成蓝紫，
        // 和 COUI 的白卡/黑色底不搭。
        CouiTheme(darkTheme = dark) {
            val scheme = couiMaterialScheme(dark, CouiTheme.colorScheme)
            CompositionLocalProvider(
                LocalM3eDark provides dark,
                LocalM3eSkin provides M3eSkin.COUI,
                LocalCouiDarkTheme provides dark,
            ) {
                MaterialTheme(
                    colorScheme = scheme,
                    shapes = M3eShapes,
                    typography = M3eTypography,
                    content = content,
                )
            }
        }
        return
    }
    // 与 SukiSU Nova 相同的取色优先级：选了主题色就用主题色；
    // 没选但开了 Monet 就跟随壁纸；两者都没有时才回退到设计默认绿色。
    val generated = monet || keyColor != 0
    val colorScheme = if (generated) {
        val style = com.ghostrun.app.ui.theme.paletteStyleOf(paletteStyle)
        val spec = com.ghostrun.app.ui.theme.colorSpecOf(colorSpec)
        val seed = if (keyColor != 0) {
            Color(keyColor)
        } else {
            null
        }
        com.ghostrun.app.ui.theme.rememberGhostColorScheme(
            seedColor = seed,
            isDark = dark,
            isAmoled = amoled,
            paletteStyle = style,
            colorSpec = spec,
        ).withGhostAmoled(amoled).animateGhostColors()
    } else {
        when {
            amoled && dark -> M3eDarkColors.withGhostAmoled(true)
            dark -> M3eDarkColors
            else -> M3eLightColors
        }
    }
    // 状态色 token 要按「用户实际选的明暗」取值，而不是系统深色模式：
    // 用户手动锁定浅色时系统可能正好是深色，跟着 isSystemInDarkTheme() 会取错一套色。
    CompositionLocalProvider(LocalM3eDark provides dark) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = M3eShapes,
            typography = M3eTypography,
            content = content,
        )
    }
}

/**
 * COUI 色板 → Material 3 ColorScheme。
 *
 * 页面/卡片/文字直接用 COUI 的原生值；容器色用强调色的低透明度叠色，
 * 这样首页状态卡、主按钮在浅色和深色下都还是 ColorOS 的蓝白调。
 */
private fun couiMaterialScheme(dark: Boolean, c: CouiColorScheme) = if (dark) {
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
        tertiaryContainer = Color(0xFFFFB74D).copy(alpha = 0.24f),
        onTertiaryContainer = c.onSurface,
        error = Color(0xFFFF6B6B),
        onError = Color.Black,
        errorContainer = Color(0xFFFF6B6B).copy(alpha = 0.24f),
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
        tertiaryContainer = Color(0xFFFFB74D).copy(alpha = 0.20f),
        onTertiaryContainer = c.onSurface,
        error = Color(0xFFD93036),
        onError = Color.White,
        errorContainer = Color(0xFFD93036).copy(alpha = 0.14f),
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

/**
 * MD3E 开关：SukiSU Nova 的 ExpressiveSwitch —— 滑块里带对勾/叉号，
 * 比 Material 默认的无内容滑块更容易一眼读出状态。
 */
@Composable
internal fun M3eSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    androidx.compose.material3.Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            Icon(
                imageVector = if (checked) {
                    Icons.Filled.Check
                } else {
                    Icons.Filled.Close
                },
                contentDescription = null,
                modifier = Modifier.size(androidx.compose.material3.SwitchDefaults.IconSize),
            )
        },
    )
}

/**
 * MD3E 分段卡片组：对齐 SukiSU Nova 的 SegmentedColumn。
 *
 * 整组里每一行都是独立 Surface：最外两行 24dp 外圆角，中间行 6dp 内圆角，
 * 行间 2dp 缝。视觉上是一摞「胶囊卡片」，而不是一张大卡 + 分隔线。
 */
@Composable
internal fun M3eSegmentedGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** 分段组里的一行；[index] / [count] 决定外圆角落在哪一端。 */
@Composable
internal fun M3eSegment(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val outer = 24.dp
    val inner = 6.dp
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            topStart = top,
            topEnd = top,
            bottomStart = bottom,
            bottomEnd = bottom,
        ),
        color = MaterialTheme.colorScheme.surfaceBright,
    ) {
        Column(content = content)
    }
}

/** 主题色色板：整行圆点，0 = 「自动」（主题色不指定，走壁纸 / 设计默认）。 */
@Composable
internal fun M3eColorSwatchRow(
    selectedColor: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = M3eSpace.d16, vertical = M3eSpace.d12),
        horizontalArrangement = Arrangement.spacedBy(M3eSpace.d12),
    ) {
        M3eColorSwatch(
            color = null,
            selected = selectedColor == 0,
            label = "自动",
            onClick = { onSelect(0) },
        )
        com.ghostrun.app.ui.theme.ghostKeyColorOptions.forEach { option ->
            M3eColorSwatch(
                color = Color(option.argb),
                selected = selectedColor == option.argb,
                label = option.label,
                onClick = { onSelect(option.argb) },
            )
        }
    }
}

@Composable
private fun M3eColorSwatch(
    color: Color?,
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (color == null || color.luminance() > 0.55f) Color.Black else Color.White
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.border(2.dp, scheme.onSurface, CircleShape)
                } else {
                    Modifier.border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), CircleShape)
                },
            )
            .padding(3.dp)
            .clip(CircleShape)
            .then(
                if (color == null) {
                    Modifier.background(
                        Brush.sweepGradient(
                            listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.primary),
                        ),
                    )
                } else {
                    Modifier.background(color)
                },
            )
            .clickable(onClick = onClick),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 主题模式：四段连体按钮（跟随系统 / 浅色 / 深色 / AMOLED）。 */
@Composable
internal fun M3eThemeModeButtons(
    mode: com.ghostrun.app.data.AppThemeMode,
    onModeChange: (com.ghostrun.app.data.AppThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modes = listOf(
        com.ghostrun.app.data.AppThemeMode.SYSTEM to Icons.Filled.SettingsBrightness,
        com.ghostrun.app.data.AppThemeMode.LIGHT to Icons.Filled.LightMode,
        com.ghostrun.app.data.AppThemeMode.DARK to Icons.Filled.DarkMode,
        com.ghostrun.app.data.AppThemeMode.AMOLED to Icons.Filled.Contrast,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        modes.forEachIndexed { index, (item, icon) ->
            val outer = 24.dp
            val inner = 6.dp
            val top = if (index == 0) outer else inner
            val bottom = if (index == modes.lastIndex) outer else inner
            val shape = RoundedCornerShape(
                topStart = top,
                topEnd = top,
                bottomStart = bottom,
                bottomEnd = bottom,
            )
            val selected = mode == item
            Surface(
                onClick = { onModeChange(item) },
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                shape = shape,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            ) {
                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = item.name,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

/** 主题预览卡：标题 + 当前模式/风格 + 一排色板，对应 SukiSU 的 compact preview。 */
@Composable
internal fun M3eThemePreviewCard(
    modeLabel: String,
    styleLabel: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(M3eRadius.card),
        color = scheme.surfaceBright,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = M3eSpace.d18, vertical = M3eSpace.d16),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d14),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.primaryContainer),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Palette,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = modeLabel,
                    color = scheme.onSurface,
                    style = LocalTextStyle.current.merge(M3eType.rowTitle),
                )
                Text(
                    text = styleLabel,
                    color = scheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.bodySmall),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    scheme.primary,
                    scheme.secondary,
                    scheme.tertiary,
                    scheme.primaryContainer,
                ).forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
        }
    }
}

/** 分区标签：卡片组的标题，小号 + 次级色 + 略宽字距。 */
@Composable
internal fun M3eSectionLabel(text: String, modifier: Modifier = Modifier) {
    if (LocalM3eSkin.current == M3eSkin.COUI) {
        // COUI GroupTitle：12sp、距屏幕左缘 32dp（页面外层已留 20dp，这里补 12dp）。
        CouiText(
            text = text,
            kind = CouiTextKind.GroupTitle,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(start = 12.dp, top = 22.dp, bottom = 6.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
        )
        return
    }
    Text(
        text = text,
        modifier = modifier.padding(start = M3eSpace.d4, top = M3eSpace.d8, bottom = M3eSpace.d2),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(M3eType.label),
    )
}

/** 基础卡片：24dp 圆角、surfaceContainer 底色、无描边。 */
@Composable
internal fun M3eCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(M3eRadius.card)
    if (LocalM3eSkin.current == M3eSkin.COUI) {
        // COUI 的分组卡片是 24dp 圆角 + 纯色卡面；页面外层已有 20dp 边距，
        // 这里不再套 Group（否则左右会叠成 36dp）。
        val cardColor = if (color == MaterialTheme.colorScheme.surfaceContainer) {
            CouiTheme.colorScheme.card
        } else {
            color
        }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(shape)
                .background(cardColor)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            content = content,
        )
        return
    }
    if (onClick == null) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = color),
        ) {
            Column(content = content)
        }
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = color),
            onClick = onClick,
        ) {
            Column(content = content)
        }
    }
}

/**
 * 列表行：左侧图标（可选）+ 标题/副标题 + 右侧尾随内容。
 *
 * MD3 的行高与左右留白：16dp 水平、14dp 垂直，最小 56dp。
 */
@Composable
internal fun M3eRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    if (LocalM3eSkin.current == M3eSkin.COUI) {
        val accent = CouiTheme.colorScheme.accent
        val iconVector = icon
        CouiItem(
            modifier = modifier,
            icon = leading ?: iconVector?.let {
                {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(accent.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = it,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            },
            title = {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = CouiTheme.colorScheme.onSurface,
                )
            },
            summary = subtitle?.takeIf { it.isNotBlank() }?.let {
                {
                    CouiText(
                        text = it,
                        kind = CouiTextKind.ItemSummary,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            trailing = {
                // COUI Item 的 trailing 不是 RowScope：在外层自建 Row 后再把原来的
                // RowScope 内容放进去，避免调用方的 Modifier.weight 等扩展失效。
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(M3eSpace.d6),
                ) {
                    trailing?.invoke(this)
                }
            },
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        )
        return
    }
    // SukiSU Nova 的 MD3E 列表按下时缩到 0.97（MediumBouncy 弹簧），
    // 比纯 ripple 更有「表达性」；没有 onClick 的行不参与。
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "M3eRowPressScale",
    )
    val base = modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                )
            } else {
                Modifier
            },
        )
        .heightIn(min = 56.dp)
        .padding(horizontal = M3eSpace.d18, vertical = M3eSpace.d14)
    Row(
        modifier = base,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(M3eSpace.d14),
    ) {
        if (leading != null) {
            leading()
        } else if (icon != null) {
            // SukiSU Nova 的 MD3E 列表：36dp 圆角方块（12dp），secondaryContainer 底色，
            // 比 Material 默认的圆形图标容器更「表达性」。
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(M3eSpace.d3),
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = LocalTextStyle.current.merge(M3eType.rowTitle),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.rowSubtitle),
                )
            }
        }
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d6),
                content = trailing,
            )
        }
    }
}

/** 卡片内分隔线：左右留 18dp，与行文字对齐。 */
@Composable
internal fun M3eDivider() {
    if (LocalM3eSkin.current == M3eSkin.COUI) {
        CouiDivider(startIndent = 18.dp, endIndent = 18.dp)
        return
    }
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = M3eSpace.d18),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

/** 药丸按钮：MD3 表达性的全圆角按钮，主操作用 primary，次操作用 tonal。 */
@Composable
internal fun M3ePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    horizontalPadding: Dp = M3eSpace.d20,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    if (LocalM3eSkin.current == M3eSkin.COUI) {
        // COUI 胶囊按钮：主操作用 Primary（强调色实心），次操作用 Secondary（浅填色）。
        // 不能用原先的 Material Surface：ColorOS 的按钮高度/圆角/按压态都由组件自己管。
        CouiButton(
            modifier = modifier,
            text = text,
            onClick = onClick,
            enabled = enabled,
            style = if (primary) CouiButtonStyle.Primary else CouiButtonStyle.Secondary,
        )
        return
    }
    val container = containerColor ?: when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHighest
        primary -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentTint = contentColor ?: when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        primary -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    // 不能用 Surface + fillMaxSize：Surface 在 Row 的非加权子项里拿到的 maxWidth 是整行宽，
    // 内容 fillMaxSize 会把尾随区撑满，左侧 weight(1f) 的文字列被压成 1 个字宽
    // （实机：权限引导的「定位权限 / ACCESS_FINE_LOCATION…」竖排成一根线，按钮拉满整卡）。
    // 用 Box 自绘：宽度跟随内容（或调用方给的 weight），高度固定 48dp，内容始终居中。
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentTint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = text,
                color = contentTint,
                style = LocalTextStyle.current.merge(M3eType.button),
            )
        }
    }
}

/** 大标题区：主标题（可双色）+ 副标题，MD3 表达性用很大的字重对比。 */
@Composable
internal fun M3eLargeHeader(
    title: String,
    subtitle: String? = null,
    accent: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    if (LocalM3eSkin.current == M3eSkin.COUI) {
        // ColorOS 大标题：系统 semibold、32sp，双色标题的强调段用主题蓝。
        // HomeTitle 原始 40sp 在 1080p 手机上会把「GhostRun」挤出屏幕，压到 32。
        val titleStyle = rememberCouiTextStyle(CouiTextKind.HomeTitle)
            .copy(fontSize = 32.sp, lineHeight = 40.sp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = title,
                        style = titleStyle.copy(color = CouiTheme.colorScheme.onSurface),
                    )
                    if (accent != null) {
                        BasicText(
                            text = accent,
                            style = titleStyle.copy(color = CouiTheme.colorScheme.accent),
                        )
                    }
                }
                if (trailing != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                        content = trailing,
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(M3eSpace.d4))
                CouiText(
                    text = subtitle,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = LocalTextStyle.current.merge(M3eType.display),
                )
                if (accent != null) {
                    Text(
                        text = accent,
                        color = MaterialTheme.colorScheme.primary,
                        style = LocalTextStyle.current.merge(M3eType.display),
                    )
                }
            }
            if (trailing != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                    content = trailing,
                )
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(M3eSpace.d4))
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.merge(M3eType.body),
            )
        }
    }
}

/** 圆形图标按钮：MD3 的 filled tonal 图标按钮。 */
@Composable
internal fun M3eIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = if (LocalM3eSkin.current == M3eSkin.COUI) {
        CouiTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    },
) {
    if (LocalM3eSkin.current == M3eSkin.COUI) {
        Box(
            modifier = modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(CouiTheme.colorScheme.container)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(20.dp),
            )
        }
        return
    }
    Surface(
        modifier = modifier.size(44.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = onClick,
        enabled = enabled,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 连接式操作按钮的语义层级。 */
internal enum class M3eActionEmphasis {
    /** 次级操作：secondaryContainer 底 + onSecondaryContainer 字（filled tonal）。 */
    Tonal,

    /** 主操作：primary 实心 + onPrimary 字。 */
    Filled,

    /** 危险操作：errorContainer 底 + onErrorContainer 字。 */
    Danger,
}

/** 连接式操作按钮组里的一项。 */
internal data class M3eActionButton(
    val label: String,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val emphasis: M3eActionEmphasis = M3eActionEmphasis.Tonal,
    val enabled: Boolean = true,
)

/**
 * 连接式操作按钮组（Material 3 Expressive Button Group）。
 *
 * 规范要点：
 * - 整组是一颗「分段胶囊」：段间只留 2dp 缝，首段左端 / 末段右端 24dp 整圆角，
 *   中间段与相接边只有 8dp 圆角 —— 既不是四个独立药丸，也不是一个整条；
 * - 用容器色分层，不用描边：次级 secondaryContainer、主操作 primary、危险 errorContainer；
 * - 每段固定 46dp 高、图标 16dp + 文字 13sp SemiBold，四段等宽，指压区覆盖整段。
 *
 * 之所以不用 Material 的 `ButtonGroup`：那是实验 API，且内部按钮自带最小宽度与
 * 溢出菜单，放进 24dp 圆角的路线卡片里会把「重命名」挤成省略号；
 * 这里按同一套表达性度量自绘，行为、按压态与 MD3 一致，尺寸完全可控。
 */
@Composable
internal fun M3eConnectedActions(
    actions: List<M3eActionButton>,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        actions.forEachIndexed { index, action ->
            val leading = index == 0
            val trailing = index == actions.lastIndex
            val shape = RoundedCornerShape(
                topStart = if (leading) 23.dp else 8.dp,
                bottomStart = if (leading) 23.dp else 8.dp,
                topEnd = if (trailing) 23.dp else 8.dp,
                bottomEnd = if (trailing) 23.dp else 8.dp,
            )
            val container = when {
                !action.enabled -> MaterialTheme.colorScheme.surfaceContainerHighest
                action.emphasis == M3eActionEmphasis.Filled -> MaterialTheme.colorScheme.primary
                action.emphasis == M3eActionEmphasis.Danger -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.secondaryContainer
            }
            val content = when {
                !action.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                action.emphasis == M3eActionEmphasis.Filled -> MaterialTheme.colorScheme.onPrimary
                action.emphasis == M3eActionEmphasis.Danger -> MaterialTheme.colorScheme.onErrorContainer
                else -> MaterialTheme.colorScheme.onSecondaryContainer
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(container)
                    .clickable(enabled = action.enabled, onClick = action.onClick)
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (action.icon != null) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(M3eSpace.d4))
                }
                Text(
                    text = action.label,
                    color = content,
                    style = LocalTextStyle.current.merge(M3eType.action),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 状态圆点：MD3 里用实心圆 + 语义色，不用描边。 */
@Composable
internal fun M3eDot(color: Color, size: Int = 8) {
    Box(
        modifier = Modifier
            .size((size + 12).dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size.dp)
                .background(color = color, shape = CircleShape),
        )
    }
}
