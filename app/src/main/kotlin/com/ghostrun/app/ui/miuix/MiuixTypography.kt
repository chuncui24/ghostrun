package com.ghostrun.app.ui.miuix

import androidx.compose.ui.text.TextStyle
import com.ghostrun.app.ui.theme.GhostFonts
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.defaultTextStyles

/**
 * Miuix 的字阶默认跟系统字体走（小米设备上正好是 MiSans，其他设备会掉回 Roboto/Noto）。
 * 这里把库默认的 14 个角色原样接过来、只换 fontFamily，
 * 字号 / 行高 / 字重全部保持 Miuix 的设计值，避免「换字体顺带改排版」。
 */
internal val GhostMiuixTextStyles: TextStyles = defaultTextStyles().let { base ->
    TextStyles(
        main = base.main.withMiSans(),
        paragraph = base.paragraph.withMiSans(),
        body1 = base.body1.withMiSans(),
        body2 = base.body2.withMiSans(),
        button = base.button.withMiSans(),
        footnote1 = base.footnote1.withMiSans(),
        footnote2 = base.footnote2.withMiSans(),
        headline1 = base.headline1.withMiSans(),
        headline2 = base.headline2.withMiSans(),
        subtitle = base.subtitle.withMiSans(),
        title1 = base.title1.withMiSans(),
        title2 = base.title2.withMiSans(),
        title3 = base.title3.withMiSans(),
        title4 = base.title4.withMiSans(),
    )
}

private fun TextStyle.withMiSans(): TextStyle =
    copy(fontFamily = GhostFonts.MiSans)
