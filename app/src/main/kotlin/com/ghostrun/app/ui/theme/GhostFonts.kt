package com.ghostrun.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import com.ghostrun.app.R

/**
 * MiSans：小米 HyperOS 的系统字体，MIUIX 的观感有一半来自这套字形。
 *
 * 只打包一份可变字体（`res/font/misans_vf.ttf`，wght 150–700），
 * 通过 [FontVariation.weight] 为不同字重复用同一文件；避免把 10 个静态字重
 * 逐个塞进 APK（那会多出 70MB 左右）。字体本身遵循 MiSans 字体许可，
 * 见 `assets/licenses/MiSans.txt`。
 */
object GhostFonts {
    val MiSans: FontFamily = FontFamily(
        Font(
            resId = R.font.misans_vf,
            weight = FontWeight.Thin,
            variationSettings = FontVariation.Settings(FontVariation.weight(150)),
        ),
        Font(
            resId = R.font.misans_vf,
            weight = FontWeight.Light,
            variationSettings = FontVariation.Settings(FontVariation.weight(300)),
        ),
        Font(
            resId = R.font.misans_vf,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400)),
        ),
        Font(
            resId = R.font.misans_vf,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        ),
        Font(
            resId = R.font.misans_vf,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600)),
        ),
        Font(
            resId = R.font.misans_vf,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
    )
}

/** 把一个 [TextStyle] 换成 MiSans，字号 / 行高 / 字重全部保留。 */
internal fun TextStyle.withGhostFont(family: FontFamily = GhostFonts.MiSans): TextStyle =
    copy(fontFamily = family)

/**
 * 整套 Material 字阶换字体。
 *
 * 注意：M3E 页面大量使用 `LocalTextStyle.current.merge(token)`，
 * `bodyLarge` 是这条链的底；所以这里必须把 15 个角色全部换掉，
 * 否则对话框、按钮等使用显式 `MaterialTheme.typography` 的组件会漏回 Roboto。
 */
internal fun Typography.withGhostFont(family: FontFamily = GhostFonts.MiSans): Typography =
    Typography(
        displayLarge = displayLarge.withGhostFont(family),
        displayMedium = displayMedium.withGhostFont(family),
        displaySmall = displaySmall.withGhostFont(family),
        headlineLarge = headlineLarge.withGhostFont(family),
        headlineMedium = headlineMedium.withGhostFont(family),
        headlineSmall = headlineSmall.withGhostFont(family),
        titleLarge = titleLarge.withGhostFont(family),
        titleMedium = titleMedium.withGhostFont(family),
        titleSmall = titleSmall.withGhostFont(family),
        bodyLarge = bodyLarge.withGhostFont(family),
        bodyMedium = bodyMedium.withGhostFont(family),
        bodySmall = bodySmall.withGhostFont(family),
        labelLarge = labelLarge.withGhostFont(family),
        labelMedium = labelMedium.withGhostFont(family),
        labelSmall = labelSmall.withGhostFont(family),
    )
