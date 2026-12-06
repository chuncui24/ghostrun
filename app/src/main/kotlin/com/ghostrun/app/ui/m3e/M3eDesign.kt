package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
    outline = Color(0xFF8B938A),
    outlineVariant = Color(0xFF414941),
)

private val M3eShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

/** MD3E 主题壳：浅色/深色由外部决定，不跟随 Miuix 的 ThemeController。 */
@Composable
internal fun M3eTheme(
    dark: Boolean,
    monet: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        !monet -> if (dark) M3eDarkColors else M3eLightColors
        dark -> dynamicDarkColorScheme(context)
        else -> dynamicLightColorScheme(context)
    }
    // 状态色 token 要按「用户实际选的明暗」取值，而不是系统深色模式：
    // 用户手动锁定浅色时系统可能正好是深色，跟着 isSystemInDarkTheme() 会取错一套色。
    CompositionLocalProvider(LocalM3eDark provides dark) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = M3eShapes,
            typography = M3eTypography,
            content = content,
        )
    }
}

/** 分区标签：卡片组的标题，小号 + 次级色 + 略宽字距。 */
@Composable
internal fun M3eSectionLabel(text: String, modifier: Modifier = Modifier) {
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
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val base = modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickableRow(onClick) else Modifier)
        .heightIn(min = 56.dp)
        .padding(horizontal = M3eSpace.d18, vertical = M3eSpace.d14)
    Row(
        modifier = base,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(M3eSpace.d14),
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = CircleShape,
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

/** 行点击的水波纹（MD3 用有界 ripple，这里用默认 indication 的 clickable）。 */
private fun Modifier.clickableRow(onClick: () -> Unit): Modifier = clickable(onClick = onClick)

/** 卡片内分隔线：左右留 18dp，与行文字对齐。 */
@Composable
internal fun M3eDivider() {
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
    Surface(
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        color = container,
        onClick = onClick,
        enabled = enabled,
    ) {
        // Surface 的 content 会被撑满（propagateMinConstraints），
        // Row 必须 fillMaxSize + 居中对齐，否则文字会贴在左上角（实机反馈过）。
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = horizontalPadding),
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
) {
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
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(20.dp),
            )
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
