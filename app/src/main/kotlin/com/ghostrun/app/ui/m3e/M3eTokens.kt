package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.theme.withGhostFont

/**
 * MD3E 设计 token（档 A：只做集中化）。
 *
 * 这里的所有数值都是从 m3e 各屏**现有硬编码 1:1 搬过来**的，不改任何一个数字，
 * 目的是让「同一个值只写一次」：以后调字号 / 间距 / 圆角只改这个文件，
 * 不会因为漏改某处而出现两套不一致的排版。
 *
 * - [M3eStatus]：语义状态色（light / dark 双值），按 [M3eTheme] 提供的暗色标记取值；
 * - [M3eType]：字号 / 字重 / 行高 / 字距；
 * - [M3eSpace]：间距（padding / spacedBy / Spacer）；
 * - [M3eRadius]：圆角（[M3eShapes] 的 8/12/18/24/30dp 仍由 Material 的 Shapes 负责，未搬进来）。
 *
 * 间距 token 用「原值命名」（`d20` = 20dp）：m3e 现有间距不是一个规整的 4dp 栅格，
 * 同一个数值往往同时充当页面留白、卡片内边距、按钮内边距，语义命名反而会误导，
 * 用原值命名可以一眼核对「数值没变」。
 */

/** 由 [M3eTheme] 提供的暗色标记；没被 M3eTheme 包住时回退到系统深色模式。 */
internal val LocalM3eDark = compositionLocalOf<Boolean?> { null }

@Composable
private fun m3eIsDark(): Boolean = LocalM3eDark.current ?: isSystemInDarkTheme()

/** 语义状态色：与 Miuix 那套保持同一套色相，避免两套 UI 的语义色不一致。 */
object M3eStatus {
    val success: Color
        @Composable get() = if (m3eIsDark()) Color(0xFF30D158) else Color(0xFF34C759)

    val warning: Color
        @Composable get() = if (m3eIsDark()) Color(0xFFFF9F0A) else Color(0xFFFFB020)

    val error: Color
        @Composable get() = if (m3eIsDark()) Color(0xFFFF6961) else Color(0xFFFF453A)

    val neutral: Color
        @Composable get() = if (m3eIsDark()) Color(0xFF98989D) else Color(0xFF8E8E93)
}

/** 字体 token：每个条目对应 m3e 里一种既有的「字号 + 字重（+ 行高 / 字距）」组合。 */
object M3eType {
    /** 36sp Bold，字距 -1sp：双色大标题（[M3eLargeHeader] 主标题与强调色）。 */
    val display = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)

    /** 34sp Bold，字距 -0.5sp：首页状态大卡标题。 */
    val hero = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)

    /** 24sp Bold：设置子页标题。 */
    val title = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold)

    /** 22sp Bold：关于页应用名。 */
    val titleSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold)

    /** 18sp SemiBold：路线卡片名。 */
    val subtitle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

    /**
     * 18sp Bold：地图页悬浮面板标题（路线模拟 / 路径录制）。
     *
     * 与 [subtitle] 同字号但更重：面板标题压在地图上，需要比列表里的路线名更稳。
     */
    val panelTitle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold)

    /** 16sp Medium：列表行标题 / 滑条行标题。 */
    val rowTitle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium)

    /** 15sp Medium：单选对话框里的选项标题。 */
    val optionTitle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)

    /** 15sp SemiBold：药丸按钮文字。 */
    val button = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)

    /** 14sp：正文（大标题副标题、单选行尾随值）。 */
    val body = TextStyle(fontSize = 14.sp)

    /** 14sp SemiBold：滑条当前值。 */
    val bodyEmphasis = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

    /** 14sp，行高 20sp：首页状态大卡描述。 */
    val heroBody = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)

    /** 13sp Medium，字距 0.6sp：分区标签。 */
    val label = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp)

    /** 13sp SemiBold：底栏选中项文字。 */
    val navLabel = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

    /** 13sp SemiBold：连接式操作按钮组里的「图标 + 文字」。 */
    val action = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

    /** 13sp：次级正文（路线长度 / 点数、版本号、文字按钮）。 */
    val bodySmall = TextStyle(fontSize = 13.sp)

    /** 13sp，行高 18sp：列表行副标题。 */
    val rowSubtitle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)

    /** 13sp，行高 19sp：关于页简介段落。 */
    val bodySmallLoose = TextStyle(fontSize = 13.sp, lineHeight = 19.sp)

    /** 12sp：脚注（自检通过数、列表提示、构建时间）。 */
    val caption = TextStyle(fontSize = 12.sp)

    /** 12sp，行高 17sp：滑条提示、单选选项副标题。 */
    val captionLoose = TextStyle(fontSize = 12.sp, lineHeight = 17.sp)

    /** 11sp：地图页悬浮面板里的数据标签与提示（比 [caption] 再小一档）。 */
    val captionSmall = TextStyle(fontSize = 11.sp)

    /** 11sp Medium：速度曲线右上角的当前速度读数。 */
    val captionSmallEmphasis = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

/**
 * 交给 `MaterialTheme` 的字体表：让 Material 内置组件（对话框标题/正文、按钮、输入框）
 * 也跟着走 m3e 的字阶，而不是继续用库默认字号。
 *
 * 两条刻意的约束，都是为了「只统一字阶，不动排版」：
 *
 * 1. **不映射 `bodyLarge`。** `MaterialTheme` 会把 `LocalTextStyle` 设成
 *    `typography.bodyLarge`，而 m3e 各屏的 `Text` 一律是
 *    `LocalTextStyle.current.merge(token)` —— 也就是说 `bodyLarge` 是**所有页面文字的底**。
 *    把它换成 token 会连带改掉每一处文字从库里继承来的行高（库默认 24sp）与字距
 *    （库默认 0.5sp）：36sp 大标题的行高被放开、13sp 列表行变矮，正是不允许的「布局跳变」。
 *    保持库默认，页面文字的渲染就与改动前完全一致。
 *
 * 2. **映射的角色都用「库默认 + token 覆盖」合成**（`default.merge(token)`）：
 *    token 只覆盖它显式声明的字号 / 字重 / 字距，库默认的行高与字距原样保留。
 *    这样对话框标题仍是 24sp + 32sp 行高、对话框正文仍是 14sp + 20sp 行高，
 *    只是字重跟着 m3e 走（例如按钮从 Medium 变 SemiBold），不会撑坏对话框排版。
 */
private val MaterialDefaultTypography = Typography()

internal val M3eTypography = Typography(
    headlineSmall = MaterialDefaultTypography.headlineSmall.merge(M3eType.title),
    titleLarge = MaterialDefaultTypography.titleLarge.merge(M3eType.titleSmall),
    titleMedium = MaterialDefaultTypography.titleMedium.merge(M3eType.rowTitle),
    titleSmall = MaterialDefaultTypography.titleSmall.merge(M3eType.bodyEmphasis),
    bodyMedium = MaterialDefaultTypography.bodyMedium.merge(M3eType.body),
    bodySmall = MaterialDefaultTypography.bodySmall.merge(M3eType.caption),
    labelLarge = MaterialDefaultTypography.labelLarge.merge(M3eType.bodyEmphasis),
    labelMedium = MaterialDefaultTypography.labelMedium.merge(M3eType.caption),
).withGhostFont()

/** 间距 token：`dN` 就是 N.dp，数值与改动前完全一致。 */
object M3eSpace {
    /** 2dp：状态大卡内部的微调间隔、对话框选项的标题/副标题间隔。 */
    val d2 = 2.dp

    /** 3dp：行内标题与副标题之间。 */
    val d3 = 3.dp

    /** 4dp：分区标签缩进、大标题与副标题之间、文字按钮的图标间隔。 */
    val d4 = 4.dp

    /** 6dp：行内小间隔（图标与文字、药丸之间、底栏图标与文字）。 */
    val d6 = 6.dp

    /** 8dp：卡片内堆叠间隔、大标题尾随按钮间隔。 */
    val d8 = 8.dp

    /** 10dp：页面元素之间的常规间隔、底栏内容水平内边距。 */
    val d10 = 10.dp

    /** 12dp：权限引导页内边距、设置子页顶部留白、底栏与系统导航栏的额外间距。 */
    val d12 = 12.dp

    /** 14dp：列表行垂直内边距、图标与文字块间隔。 */
    val d14 = 14.dp

    /** 16dp：一级页顶部留白。 */
    val d16 = 16.dp

    /** 18dp：列表行 / 卡片内容的水平内边距、分隔线左右留白。 */
    val d18 = 18.dp

    /** 20dp：页面水平内边距、药丸按钮默认水平内边距、关于页卡片内边距。 */
    val d20 = 20.dp

    /** 22dp：首页状态大卡内边距。 */
    val d22 = 22.dp

    /** 24dp：页面底部留白、底栏左右留白。 */
    val d24 = 24.dp

    /** 96dp：滚动内容末尾给悬浮底栏让出的空白。 */
    val d96 = 96.dp
}

/** 圆角 token（[M3eShapes] 的 8/12/18/24/30dp 不在这里，保持 Material Shapes 原样）。 */
object M3eRadius {
    /** 24dp：卡片圆角。 */
    val card = 24.dp

    /** 28dp：首页状态大卡、对话框、地图悬浮面板圆角。 */
    val hero = 28.dp

    /** 12dp：地图页的图层 / 参数切换 chip 圆角。 */
    val chip = 12.dp
}
