package com.ghostrun.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/**
 * GhostRun 配色。
 *
 * 刻意只做一层薄封装：颜色本身不重要，
 * 重要的是 MainActivity 不再自己拼 isSystemInDark + darkColorScheme。
 */
@Composable
fun GhostRunTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
        typography = Typography().withGhostFont(),
        content = content,
    )
}
