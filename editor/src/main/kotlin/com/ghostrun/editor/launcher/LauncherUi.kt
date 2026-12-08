package com.ghostrun.editor.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberWindowState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import java.awt.Point
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// 与编辑器前端同一套暗色 token（editor/frontend/index.html 的 :root）。
private val Bg = Color(0xFF12141A)
private val Panel = Color(0xFF1B1E26)
private val PanelBorder = Color(0xFF2E3342)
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
 * 窗口显隐：设置里打开「关窗收进托盘」后点 X 才隐藏、托盘菜单「显示启动器」/ 第二次启动唤起，都要跨 application 作用域共享。
 */
class LauncherVisibility {
    var visible by mutableStateOf(true)
}

/**
 * 启动器窗口：360×240 固定、不可缩放；关窗默认直接退出，只有设置里打开「关窗收进托盘」才收进托盘。
 *
 * 这里用原生 Compose `Window` + 自绘标题栏，而不是 miuix 的窗口装饰：
 * miuix 会无条件把 skiko 层设成 transparent（分层窗口），在 Windows 上曾导致
 * 整个客户区收不到鼠标事件 —— 点按钮、点提示条全都没有反应。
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

    val close: () -> Unit = {
        if (controller.settings.closeToTray && isTraySupported) {
            visibility.visible = false
        } else {
            controller.quit()
        }
    }

    Window(
        onCloseRequest = close,
        state = windowState,
        visible = visibility.visible,
        title = "GhostRun 路线编辑器",
        icon = icon,
        decoration = WindowDecoration.Undecorated(),
        resizable = false,
        transparent = false,
    ) {
        MiuixTheme(colors = darkColorScheme(primary = Accent)) {
            LauncherContent(
                controller = controller,
                icon = icon,
                window = window,
                onMinimize = { windowState.isMinimized = true },
                onClose = close,
            )
        }
    }
}

@Composable
private fun LauncherContent(
    controller: LauncherController,
    icon: Painter,
    window: java.awt.Window,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
) {
    // 提示 4 秒自动消失；复制成功 1.8 秒后恢复「复制」
    LaunchedEffect(controller.notice) {
        if (controller.notice != null) {
            delay(4000)
            controller.notice = null
        }
    }
    LaunchedEffect(controller.copied) {
        if (controller.copied) {
            delay(1800)
            controller.copied = false
        }
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        CaptionBar(icon = icon, window = window, onMinimize = onMinimize, onClose = onClose)

        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
        ) {
            when (controller.screen) {
                LauncherScreen.Main -> MainScreen(controller)
                LauncherScreen.Settings -> SettingsScreen(controller)
            }
        }
    }
}

// ---------------- 标题栏 ----------------

@Composable
private fun CaptionBar(
    icon: Painter,
    window: java.awt.Window,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(CaptionHeight).background(Panel),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .windowDrag(window)
                .padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painter = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("GhostRun 路线编辑器", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(6.dp))
            Text("v$VERSION", color = Muted, fontSize = 11.sp)
        }
        CaptionButton(kind = CaptionKind.Minimize, onClick = onMinimize)
        CaptionButton(kind = CaptionKind.Close, onClick = onClose)
    }
}

private enum class CaptionKind { Minimize, Close }

@Composable
private fun CaptionButton(kind: CaptionKind, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = when {
        kind == CaptionKind.Close && hovered -> Color(0xFFE81123)
        hovered -> Color(0xFF2A2F3C)
        else -> Color.Transparent
    }
    val fg = if (kind == CaptionKind.Close && hovered) Color.White else Muted

    Box(
        modifier = Modifier
            .size(44.dp, CaptionHeight)
            .background(background)
            .hoverable(interaction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(11.dp)) {
            val stroke = 1.4.dp.toPx()
            if (kind == CaptionKind.Minimize) {
                drawLine(fg, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = stroke)
            } else {
                drawLine(fg, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = stroke)
                drawLine(fg, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = stroke)
            }
        }
    }
}

/** 按住标题栏拖动窗口（原生 Compose 无边框窗口需要自己实现）。 */
private fun Modifier.windowDrag(window: java.awt.Window): Modifier = pointerInput(window) {
    detectDragGestures { change, drag ->
        change.consume()
        window.location = Point(window.x + drag.x.roundToInt(), window.y + drag.y.roundToInt())
    }
}

// ---------------- 主界面 ----------------

@Composable
private fun ColumnScope.MainScreen(controller: LauncherController) {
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
            controller.notice?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = Accent, fontSize = 11.sp)
            }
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
        LinkButton(text = "设置", onClick = controller::openSettings)
        LinkButton(
            text = if (controller.phase == LauncherPhase.Failed) "重启服务" else "退出",
            onClick = if (controller.phase == LauncherPhase.Failed) controller::restart else controller::quit,
        )
    }
}

// ---------------- 设置页 ----------------

@Composable
private fun ColumnScope.SettingsScreen(controller: LauncherController) {
    Row(
        modifier = Modifier.fillMaxWidth().height(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LinkButton(text = "‹ 返回", onClick = controller::closeSettings)
        Spacer(Modifier.width(4.dp))
        Text("设置", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        if (controller.portsDirty) {
            Text("端口待生效", color = Warn, fontSize = 11.sp)
        }
    }

    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
    ) {
        SettingRow("API 端口") { PortField(controller.settings.apiPort, controller::updateApiPort) }
        SettingRow("Web 端口") { PortField(controller.settings.webPort, controller::updateWebPort) }
        SettingRow("开机自启") {
            Switch(
                checked = controller.settings.autoStart,
                onCheckedChange = if (AutoStart.isSupported) controller::setAutoStart else null,
                enabled = AutoStart.isSupported,
            )
        }
        SettingRow("关窗收进托盘") {
            Switch(
                checked = controller.settings.closeToTray,
                onCheckedChange = controller::setCloseToTray,
                enabled = isTraySupported,
            )
        }
        Text(
            "端口被占用时自动往后找空闲端口；开机自启需安装版。",
            color = Muted,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
        controller.notice?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = Accent, fontSize = 11.sp)
        }
    }

    Spacer(Modifier.height(2.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LinkButton(text = "重启服务", onClick = controller::restart)
        LinkButton(text = "查看日志", onClick = { controller.showLogs = true })
    }
}

@Composable
private fun SettingRow(label: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TextPrimary, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        content()
    }
}

 /** 紧凑端口输入框：Miuix TextField 太高，24dp 的窗口塞不下。 */
@Composable
private fun PortField(value: Int, onValue: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Box(
        modifier = Modifier
            .width(64.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Bg)
            .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(5)
                text = digits
                digits.toIntOrNull()?.takeIf { it in 1024..65535 }?.let(onValue)
            },
            singleLine = true,
            textStyle = TextStyle(
                color = TextPrimary,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
            ),
            cursorBrush = SolidColor(Accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------- 共用小件 ----------------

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
            LinkButton(
                text = if (controller.copied) "已复制" else "复制",
                onClick = controller::copyUrl,
            )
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

/** 托盘 / 窗口图标：资源里的手机端图标，读不到时退回自绘。 */
fun launcherIconPainter(): Painter {
    iconFromResources()?.let { return BitmapPainter(it) }
    val size = 64
    val bitmap = ImageBitmap(size, size)
    val canvas = androidx.compose.ui.graphics.Canvas(bitmap)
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

private fun iconFromResources(): ImageBitmap? = runCatching {
    val bytes = LauncherVisibility::class.java
        .getResourceAsStream("/icon/ghostrun-256.png")
        ?.use { it.readBytes() }
        ?: return null
    org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()
