package com.ghostrun.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle

/**
 * GhostRun UI 字体入口：随系统默认字体走（`FontFamily.Default`）。
 *
 * 在 HyperOS / MIUI 设备上系统默认字体即为 MiSans；其他设备上自然回退系统默认字体，
 * 不随源码仓库和 APK 额外捆绑专有字体二进制文件。
 */
object GhostFonts {
    val MiSans: FontFamily = FontFamily.Default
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
