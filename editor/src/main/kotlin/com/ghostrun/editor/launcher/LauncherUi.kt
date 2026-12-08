package com.ghostrun.editor.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberWindowState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.window.MiuixCaptionBar
import top.yukonga.miuix.kmp.window.MiuixWindow
import top.yukonga.miuix.kmp.window.MiuixWindowProperties
import top.yukonga.miuix.kmp.window.WindowDraggableArea

// 与编辑器前端同一套暗色 token（editor/frontend/index.html 的 :root）。
private val Bg = Color(0xFF12141A)
private val Panel = Color(0xFF1B1E26)
private val TextPrimary = Color(0xFFE6E9F0)
private val Muted = Color(0xFF8B93A7)
private val Accent = Color(0xFF4F8CFF)
private val Good = Color(0xFF2ECC71)
private val Warn = Color(0xFFF1C40F)
private val Bad = Color(0xFFE74C3C)

private val CaptionHeight = 32.dp
private val WindowWidth = 360.dp
private val WindowHeight = 240.dp

/** 标题栏右侧的版本小字。app 版本号变了记得同步这里。 */
private const val VERSION = "0.6.0"

/**
 * 窗口显隐：点 X 收进托盘、托盘菜单「显示启动器」/ 第二次启动唤起，都要跨 application 作用域共享。
 */
class LauncherVisibility {
    var visible by mutableStateOf(true)
}

/**
 * 启动器窗口：360×240 固定（展开日志时临时加高）、不可缩放，关窗 = 收到托盘。
 *
 * 标题栏与窗口按钮交给 miuix-window（Windows 上走 DWM 命中测试，拖拽/贴边都正常）。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LauncherWindow(
    controller: LauncherController,
    visibility: LauncherVisibility,
    icon: Painter,
    onQuit: () -> Unit,
) {
    val windowState = rememberWindowState(
        size = DpSize(WindowWidth, WindowHeight),
        position = WindowPosition(Alignment.Center),
    )

    LaunchedEffect(Unit) {
        controller.bind(
            onQuit = onQuit,
            onShowWindow = { visibility.visible = true },
        )
        controller.start()
    }

    MiuixWindow(
        // 点 X 只收进托盘：服务跑在同一个进程里，杀窗口等于杀服务
        onCloseRequest = { if (isTraySupported) visibility.visible = false else controller.quit() },
        state = windowState,
        visible = visibility.visible,
        title = "GhostRun 路线编辑器",
        icon = icon,
        resizable = false,
        properties = MiuixWindowProperties.default(
            captionBarHeight = CaptionHeight,
            maximizeOrRestoreButtonEnabled = false,
            captionButtonIsDarkTheme = true,
            backgroundIsDarkTheme = true,
        ),
    ) {
        MiuixTheme(colors = darkColorScheme(primary = Accent)) {
            LauncherContent(controller)
        }
    }
}

@Composable
private fun LauncherContent(controller: LauncherController) {
    Column(Modifier.fillMaxSize().background(Bg)) {
        // 自绘标题栏：MiuixCaptionBar 负责给右侧窗口按钮留位，WindowDraggableArea 负责拖拽命中
        Box(Modifier.fillMaxWidth().height(CaptionHeight)) {
            MiuixCaptionBar { TitleRow() }
            WindowDraggableArea()
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
        ) {
            // 中段二选一：窗口固定 240dp，状态块和日志面板放不下同时显示
            if (controller.showLogs) {
                LogPanel(controller.logs, Modifier.weight(1f))
            } else {
                Column(Modifier.weight(1f)) {
                    if (controller.phase == LauncherPhase.Ready && !controller.keyConfigured) {
                        KeyWarningBanner(onClick = controller::openKeyHelp)
                        Spacer(Modifier.height(8.dp))
                    }
                    StatusRow(controller)
                    Spacer(Modifier.height(4.dp))
                    Text(secondaryLine(controller), color = Muted, fontSize = 11.sp)
                }
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = if (controller.phase == LauncherPhase.Failed) controller::restart else controller::openEditor,
                enabled = controller.phase != LauncherPhase.Starting,
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 8.dp,
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = when (controller.phase) {
                        LauncherPhase.Starting -> "正在启动…"
                        LauncherPhase.Ready -> "打开编辑器"
                        LauncherPhase.Failed -> "重试"
                    },
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinkButton(
                    text = if (controller.showLogs) "收起日志" else "查看日志",
                    onClick = { controller.showLogs = !controller.showLogs },
                )
                LinkButton(
                    text = if (controller.phase == LauncherPhase.Failed) "重启服务" else "退出",
                    onClick = if (controller.phase == LauncherPhase.Failed) controller::restart else controller::quit,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.TitleRow() {
    Row(
        modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(Accent))
        Spacer(Modifier.width(8.dp))
        Text("GhostRun 路线编辑器", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(6.dp))
        Text("v$VERSION", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun StatusRow(controller: LauncherController) {
    val dotColor = when (controller.phase) {
        LauncherPhase.Starting -> Warn
        LauncherPhase.Ready -> Good
        LauncherPhase.Failed -> Bad
    }
    val statusText = when (controller.phase) {
        LauncherPhase.Starting -> "正在启动服务…"
        LauncherPhase.Ready -> "服务运行中"
        LauncherPhase.Failed -> "启动失败"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(8.dp))
        Text(statusText, color = TextPrimary, fontSize = 13.sp)

        if (controller.phase == LauncherPhase.Ready && controller.webUrl.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = controller.webUrl.removeSuffix("/").removePrefix("http://"),
                color = Muted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.weight(1f))
            LinkButton(text = "复制", onClick = controller::copyUrl)
        }
    }
}

private fun secondaryLine(controller: LauncherController): String = when (controller.phase) {
    LauncherPhase.Starting -> "正在准备本地服务…"
    LauncherPhase.Ready -> buildString {
        append("API 127.0.0.1:${controller.apiPort}")
        if (controller.portShifted) append(" · 端口被占，已自动换端口")
    }
    LauncherPhase.Failed -> controller.errorMessage ?: "未知错误"
}

@Composable
private fun KeyWarningBanner(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x33F1C40F))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("未配置高德 Key，地图不可用", color = Warn, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("查看说明", color = Warn, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** 紧凑的文字按钮：Miuix TextButton 默认 40dp 高 + 灰底，240 高的窗口里放不下。 */
@Composable
private fun LinkButton(text: String, onClick: () -> Unit) {
    TextButton(
        text = text,
        onClick = onClick,
        minWidth = 0.dp,
        minHeight = 26.dp,
        cornerRadius = 6.dp,
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        colors = ButtonDefaults.textButtonColors(color = Color.Transparent, textColor = Accent),
        textStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
private fun LogPanel(logs: List<String>, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(logs.size) { scroll.scrollTo(scroll.maxValue) }
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Panel)
            .padding(8.dp)
            .verticalScroll(scroll),
    ) {
        logs.takeLast(60).forEach { line ->
            Text(line, color = Muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

/** 托盘 / 窗口图标：蓝底圆角方块 + 白色圆环与横线（近似 G）。 */
fun launcherIconPainter(): Painter {
    val size = 64
    val bitmap = ImageBitmap(size, size)
    val canvas = Canvas(bitmap)
    CanvasDrawScope().draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(size.toFloat(), size.toFloat()),
    ) {
        drawRoundRect(color = Accent, cornerRadius = CornerRadius(16f, 16f))
        drawCircle(color = Color.White, radius = 17f, center = Offset(32f, 32f), style = Stroke(width = 7f))
        drawLine(color = Color.White, start = Offset(32f, 32f), end = Offset(49f, 32f), strokeWidth = 7f)
    }
    return BitmapPainter(bitmap)
}
