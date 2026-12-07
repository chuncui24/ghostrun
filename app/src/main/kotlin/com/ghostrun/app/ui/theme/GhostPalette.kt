package com.ghostrun.app.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant

/**
 * Material You 取色管线（对齐 SukiSU Nova 的 MD3E / Miuix 主题设置）。
 *
 * 能力：
 * - 种子色：主题色 > Monet 壁纸色 > 设计默认色；
 * - 配色风格：material-color-utilities 的 Scheme*（TonalSpot / Vibrant / Expressive …）；
 * - 色彩标准：[ColorSpec.SpecVersion]（SPEC_2021 / SPEC_2025）；
 * - AMOLED：纯黑背景与表面（由 materialkolor 的 isAmoled 处理）。
 */

/** 主题色选项：与 SukiSU Nova 的设置页一一对应（名称 + ARGB）。 */
data class GhostKeyColor(val label: String, val argb: Int)

val ghostKeyColorOptions: List<GhostKeyColor> = listOf(
    GhostKeyColor("红", 0xFFF44336.toInt()),
    GhostKeyColor("粉", 0xFFE91E63.toInt()),
    GhostKeyColor("紫", 0xFF9C27B0.toInt()),
    GhostKeyColor("深紫", 0xFF673AB7.toInt()),
    GhostKeyColor("靛蓝", 0xFF3F51B5.toInt()),
    GhostKeyColor("蓝", 0xFF2196F3.toInt()),
    GhostKeyColor("青", 0xFF00BCD4.toInt()),
    GhostKeyColor("蓝绿", 0xFF009688.toInt()),
    GhostKeyColor("绿", 0xFF4FAF50.toInt()),
    GhostKeyColor("黄", 0xFFFFEB3B.toInt()),
    GhostKeyColor("琥珀", 0xFFFFC107.toInt()),
    GhostKeyColor("橙", 0xFFFF9800.toInt()),
    GhostKeyColor("棕", 0xFF795548.toInt()),
    GhostKeyColor("蓝灰", 0xFF607D8F.toInt()),
    GhostKeyColor("樱粉", 0xFFFF9CA8.toInt()),
)

/** 旧版 Android（< 12）没有系统动态色，Monet 打开时用这个种子。 */
val GhostFallbackSeedColor = Color(0xFFFF9CA8)

/** 设计默认种子：未开 Monet、未选主题色时 MD3E 的绿色基调。 */
val GhostDesignSeedColor = Color(0xFF2C6A4B)

/** 配色风格：名称与 SukiSU Nova / materialkolor 的 PaletteStyle 对齐，历史偏好可原样读回。 */
enum class GhostPaletteStyle {
    TonalSpot,
    Neutral,
    Vibrant,
    Expressive,
    Rainbow,
    FruitSalad,
    Monochrome,
    Fidelity,
    Content,
}

/** 设置页下拉可直接用这个顺序（与 SukiSU 的 PaletteStyle.entries 一致）。 */
val ghostPaletteStyles: List<GhostPaletteStyle> = GhostPaletteStyle.entries

val ghostColorSpecs: List<ColorSpec.SpecVersion> = ColorSpec.SpecVersion.entries

fun paletteStyleOf(name: String?): GhostPaletteStyle =
    runCatching { GhostPaletteStyle.valueOf(name ?: "") }.getOrDefault(GhostPaletteStyle.TonalSpot)

fun colorSpecOf(name: String?): ColorSpec.SpecVersion =
    runCatching { ColorSpec.SpecVersion.valueOf(name ?: "") }
        .getOrDefault(ColorSpec.SpecVersion.SPEC_2025)

/**
 * SPEC_2025 只支持 TonalSpot / Neutral / Vibrant / Expressive；其它风格回退到 2021，
 * 与 SukiSU Nova 的 `effectiveFor` 保持同一口径（避免选出诡异配色）。
 */
fun ColorSpec.SpecVersion.effectiveForGhost(style: GhostPaletteStyle): ColorSpec.SpecVersion =
    if (this == ColorSpec.SpecVersion.SPEC_2025 && style !in setOf(
            GhostPaletteStyle.TonalSpot,
            GhostPaletteStyle.Neutral,
            GhostPaletteStyle.Vibrant,
            GhostPaletteStyle.Expressive,
        )
    ) {
        ColorSpec.SpecVersion.SPEC_2021
    } else {
        this
    }

/** 直接使用 material-color-utilities 6.x 生成 DynamicScheme（不经过 material-kolor 的旧包装）。 */
private fun ghostDynamicScheme(
    seed: Color,
    isDark: Boolean,
    style: GhostPaletteStyle,
    spec: ColorSpec.SpecVersion,
): DynamicScheme {
    val hct = Hct.fromInt(seed.toArgb())
    val platform = DynamicScheme.Platform.PHONE
    val contrast = 0.0
    return when (style) {
        GhostPaletteStyle.TonalSpot -> SchemeTonalSpot(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.Neutral -> SchemeNeutral(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.Vibrant -> SchemeVibrant(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.Expressive -> SchemeExpressive(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.Rainbow -> SchemeRainbow(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.FruitSalad -> SchemeFruitSalad(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.Monochrome -> SchemeMonochrome(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.Fidelity -> SchemeFidelity(hct, isDark, contrast, spec, platform)
        GhostPaletteStyle.Content -> SchemeContent(hct, isDark, contrast, spec, platform)
    }
}

/** DynamicScheme → Compose Material3 ColorScheme，补齐 fixed / surface 容器等全部角色。 */
private fun DynamicScheme.toGhostColorScheme(isDark: Boolean): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(primary),
        onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer),
        onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(inversePrimary),
        secondary = Color(secondary),
        onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer),
        onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary),
        onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer),
        onTertiaryContainer = Color(onTertiaryContainer),
        background = Color(background),
        onBackground = Color(onBackground),
        surface = Color(surface),
        onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant),
        onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(surfaceTint),
        inverseSurface = Color(inverseSurface),
        inverseOnSurface = Color(inverseOnSurface),
        error = Color(error),
        onError = Color(onError),
        errorContainer = Color(errorContainer),
        onErrorContainer = Color(onErrorContainer),
        outline = Color(outline),
        outlineVariant = Color(outlineVariant),
        scrim = Color(scrim),
        surfaceBright = Color(surfaceBright),
        surfaceDim = Color(surfaceDim),
        surfaceContainerLowest = Color(surfaceContainerLowest),
        surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainer = Color(surfaceContainer),
        surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest),
        primaryFixed = Color(primaryFixed),
        primaryFixedDim = Color(primaryFixedDim),
        onPrimaryFixed = Color(onPrimaryFixed),
        onPrimaryFixedVariant = Color(onPrimaryFixedVariant),
        secondaryFixed = Color(secondaryFixed),
        secondaryFixedDim = Color(secondaryFixedDim),
        onSecondaryFixed = Color(onSecondaryFixed),
        onSecondaryFixedVariant = Color(onSecondaryFixedVariant),
        tertiaryFixed = Color(tertiaryFixed),
        tertiaryFixedDim = Color(tertiaryFixedDim),
        onTertiaryFixed = Color(onTertiaryFixed),
        onTertiaryFixedVariant = Color(onTertiaryFixedVariant),
    )
}

/**
 * 由「主题色 / 壁纸色 / 设计默认」生成 Material 3 配色。
 *
 * @param seedColor 主题色；null 表示跟随壁纸（Monet），老系统用樱粉兜底。
 */
@Composable
fun rememberGhostColorScheme(
    seedColor: Color?,
    isDark: Boolean,
    isAmoled: Boolean,
    paletteStyle: GhostPaletteStyle,
    colorSpec: ColorSpec.SpecVersion,
): ColorScheme {
    val context = LocalContext.current
    val seed = seedColor ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
    } else {
        GhostFallbackSeedColor
    }
    return remember(seed, isDark, isAmoled, paletteStyle, colorSpec) {
        val effectiveSpec = colorSpec.effectiveForGhost(paletteStyle)
        val scheme = ghostDynamicScheme(seed, isDark, paletteStyle, effectiveSpec)
            .toGhostColorScheme(isDark)
        if (isAmoled) scheme.withGhostAmoled(true) else scheme
    }
}

/** materialkolor 的 AMOLED 兜底：老版本库不处理时也把页面/表面压成纯黑。 */
fun ColorScheme.withGhostAmoled(enabled: Boolean): ColorScheme {
    if (!enabled) return this
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceBright = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black,
        surfaceContainerHigh = Color.Black,
        surfaceContainerHighest = Color.Black,
    )
}

/**
 * 主题切换时把配色平滑过渡，而不是整屏「啪」地换色。
 * 只动画常用角色，够覆盖页面/卡片/按钮，又不会每帧重建 49 个对象。
 */
@Composable
fun ColorScheme.animateGhostColors(): ColorScheme {
    @Composable
    fun animate(color: Color): Color = animateColorAsState(
        targetValue = color,
        animationSpec = spring(),
        label = "ghost_theme_color",
    ).value

    return copy(
        primary = animate(primary),
        onPrimary = animate(onPrimary),
        primaryContainer = animate(primaryContainer),
        onPrimaryContainer = animate(onPrimaryContainer),
        secondary = animate(secondary),
        onSecondary = animate(onSecondary),
        secondaryContainer = animate(secondaryContainer),
        onSecondaryContainer = animate(onSecondaryContainer),
        tertiary = animate(tertiary),
        onTertiary = animate(onTertiary),
        tertiaryContainer = animate(tertiaryContainer),
        onTertiaryContainer = animate(onTertiaryContainer),
        background = animate(background),
        onBackground = animate(onBackground),
        surface = animate(surface),
        onSurface = animate(onSurface),
        surfaceVariant = animate(surfaceVariant),
        onSurfaceVariant = animate(onSurfaceVariant),
        surfaceContainer = animate(surfaceContainer),
        surfaceContainerHigh = animate(surfaceContainerHigh),
        surfaceContainerHighest = animate(surfaceContainerHighest),
        surfaceContainerLow = animate(surfaceContainerLow),
        surfaceContainerLowest = animate(surfaceContainerLowest),
        surfaceBright = animate(surfaceBright),
        surfaceDim = animate(surfaceDim),
        outline = animate(outline),
        outlineVariant = animate(outlineVariant),
        error = animate(error),
        onError = animate(onError),
    )
}

/** 当前实际是否为深色：AMOLED 当深色处理。 */
@Composable
fun ghostIsDarkTheme(mode: com.ghostrun.app.data.AppThemeMode): Boolean = when (mode) {
    com.ghostrun.app.data.AppThemeMode.LIGHT -> false
    com.ghostrun.app.data.AppThemeMode.DARK,
    com.ghostrun.app.data.AppThemeMode.AMOLED,
    -> true
    com.ghostrun.app.data.AppThemeMode.SYSTEM -> isSystemInDarkTheme()
}
