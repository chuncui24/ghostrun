package com.ghostrun.app.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ghostrun.app.R

/**
 * 关于页的开发者信息。
 *
 * 头像不联网：两张图从 GitHub 公开头像（`avatars.githubusercontent.com/u/<id>`）
 * 取回后作为 drawable 打进 APK，离线、弱网都能立刻显示。
 * 主页地址来自仓库 CONTRIBUTORS.md，点击跳转 GitHub。
 */
internal data class GhostRunDeveloper(
    val displayName: String,
    val handle: String,
    val profileUrl: String,
    val avatarRes: Int,
)

internal val ghostRunDevelopers = listOf(
    GhostRunDeveloper(
        displayName = "ChunCui",
        handle = "chuncui24",
        profileUrl = "https://github.com/chuncui24",
        avatarRes = R.drawable.dev_chuncui,
    ),
    GhostRunDeveloper(
        displayName = "poorKA",
        handle = "mikabuka114514",
        profileUrl = "https://github.com/mikabuka114514",
        avatarRes = R.drawable.dev_poorka,
    ),
)

/** 圆形开发者头像：直接读本地 drawable，无网络请求，离线也不会退回占位图。 */
@Composable
internal fun DeveloperAvatar(
    developer: GhostRunDeveloper,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFFD8D8D8)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(developer.avatarRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
