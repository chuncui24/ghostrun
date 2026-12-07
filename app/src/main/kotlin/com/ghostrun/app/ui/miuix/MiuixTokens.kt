package com.ghostrun.app.ui.miuix

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Miuix 页面的语义状态色唯一来源。
 *
 * 页面里不要再写 `Color(0xFF34C759)` / `Color(0xFFFF453A)` 之类的裸色值；
 * 需要换主题或调整对比度时只改这里，首页自检、OOBE、录制、模拟会一起生效。
 */
internal object GhostStatusColors {
    val success = Color(0xFF34C759)
    val warning = Color(0xFFFFB020)
    val danger = Color(0xFFFF453A)
}

/**
 * Miuix 页面的圆角 token。
 *
 * 收敛后只保留三档：控件 16dp、大卡片 20dp、地图浮层 23dp。
 * 新的页面不要再自己写 14/18/22dp。
 */
internal object GhostShapes {
    val control = 16.dp
    val card = 20.dp
    val mapOverlay = 23.dp
}
