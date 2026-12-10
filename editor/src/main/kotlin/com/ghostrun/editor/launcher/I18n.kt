package com.ghostrun.editor.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/**
 * 桌面端界面语言。
 *
 * `LauncherSettings.language` 是唯一来源（system / zh / en）：
 * - 启动器窗口、设置页、托盘菜单、OOBE 都读它；
 * - 打开 editor 时把它透传给前端（`?lang=en`），网页端用自己的词典。
 */
enum class UiLang {
    Zh,
    En;

    /** 把设置里的 system/zh/en 解析成实际语言；system 跟系统显示语言。 */
    companion object {
        fun resolve(setting: String): UiLang = when (setting) {
            "zh" -> Zh
            "en" -> En
            else -> systemUiLang()
        }
    }
}

/** 系统语言：中文环境用中文，其余一律英文（桌面端没有第三种语言）。 */
fun systemUiLang(): UiLang =
    if (Locale.getDefault().language.lowercase().startsWith("zh")) UiLang.Zh else UiLang.En

/** 双语文案：`tr(lang, "中文", "English")`。 */
fun tr(lang: UiLang, zh: String, en: String): String = if (lang == UiLang.En) en else zh

internal val LocalUiLang = staticCompositionLocalOf { UiLang.Zh }

/** 组合内取当前语言。 */
@Composable
internal fun uiLang(): UiLang = LocalUiLang.current

/** 组合内双语文案。 */
@Composable
internal fun t(zh: String, en: String): String = tr(LocalUiLang.current, zh, en)
