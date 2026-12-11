package com.ghostrun.editor.launcher

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberWindowState
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Log1
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.icon.symbol.Power
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.toImageVector
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.delay

// 与启动器窗口共用同一套暗色 token（LauncherUi.kt 的 Bg/Panel/...）。
private val MenuCard = Color(0xF51B1E26)
private val MenuBorder = Color(0x33FFFFFF)
private val MenuText = Color(0xFFE6E9F0)
private val MenuMuted = Color(0xFF8B93A7)
private val MenuAccent = Color(0xFF4F8CFF)
private val MenuGood = Color(0xFF2ECC71)
private val MenuWarn = Color(0xFFF1C40F)
private val MenuBad = Color(0xFFE74C3C)
private val MenuField = Color(0xFF232732)

/** 菜单窗口尺寸。所有行高固定，改条目时同步改这里，避免最后一行被裁。 */
private val MENU_WIDTH = 300.dp
private val MENU_HEIGHT = 356.dp
private val MENU_SHAPE = RoundedCornerShape(18.dp)

/**
 * 自绘托盘右键菜单。
 *
 * **为什么不用 Compose 的 `Tray`**：它在 Windows 上最终落到 AWT `PopupMenu` / `MenuItem`，
 * 菜单由系统绘制、强制使用 `lfMenuFont`（默认 Segoe UI），应用既改不了字体也改不了配色。
 * 用户用第三方工具把系统字体替换成 MiSans 后，AWT 的 "Segoe UI" 字体没有中文 cmap
 * （实测 `Font("Segoe UI").canDisplay('打') == false`），整张菜单会变成豆腐块。
 *
 * 这里只用 AWT [TrayIcon] 负责托盘图标和鼠标事件，菜单本体交给 Compose + Skia 自绘：
 * 字体、圆角、hover、键盘导航和状态展示都和启动器窗口一致。
 */
@Composable
fun ApplicationScope.GhostRunTray(
    controller: LauncherController,
    visibility: LauncherVisibility,
    icon: Painter,
) {
    val state = remember { TrayMenuState() }
    val supported = remember { isTraySupported }

    DisposableEffect(Unit) {
        if (!supported) return@DisposableEffect onDispose {}

        val tray = TrayIcon(loadTrayImage(), tr(UiLang.resolve(controller.settings.language), "GhostRun 路线编辑器", "GhostRun Route Editor")).apply {
            isImageAutoSize = true
        }
        val listener = object : MouseAdapter() {
            override fun mouseReleased(e: MouseEvent) {
                if (e.isPopupTrigger || e.button == MouseEvent.BUTTON3) {
                    val point = MouseInfo.getPointerInfo()?.location ?: e.locationOnScreen
                    controller.copied = false
                    state.open(point)
                }
            }

            override fun mouseClicked(e: MouseEvent) {
                // 左键单击唤起启动器；双击不重复处理（菜单里有「打开编辑器」）。
                if (e.button == MouseEvent.BUTTON1 && e.clickCount == 1) visibility.show()
            }
        }
        tray.addMouseListener(listener)

        try {
            SystemTray.getSystemTray().add(tray)
        } catch (t: Throwable) {
            println("托盘图标不可用：${t.message ?: t.javaClass.simpleName}")
        }

        onDispose {
            runCatching { SystemTray.getSystemTray().remove(tray) }
        }
    }

    // 调试/截图用：-Dghostrun.launcher.trayMenu=open 启动时直接在右下角弹菜单。
    LaunchedEffect(Unit) {
        if (System.getProperty("ghostrun.launcher.trayMenu") == "open") {
            delay(500)
            val gc = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
            val bounds = gc.bounds
            state.open(
                Point(
                    bounds.x + bounds.width - insets.right - 20,
                    bounds.y + bounds.height - insets.bottom - 20,
                ),
            )
        }
    }

    if (state.visible) {
        TrayMenuWindow(
            controller = controller,
            state = state,
            icon = icon,
            onDismiss = state::close,
        )
    }
}

private class TrayMenuState {
    var visible by mutableStateOf(false)
        private set
    var anchor by mutableStateOf(Point(0, 0))
        private set

    fun open(point: Point) {
        anchor = point
        visible = true
    }

    fun close() {
        visible = false
    }
}

private enum class TrayMenuItem { OpenEditor, ShowLauncher, CopyUrl, Settings, Logs, Quit }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TrayMenuWindow(
    controller: LauncherController,
    state: TrayMenuState,
    icon: Painter,
    onDismiss: () -> Unit,
) {
    val anchor = state.anchor
    var selected by remember { mutableStateOf(-1) }
    val windowState: WindowState = rememberWindowState(
        size = DpSize(MENU_WIDTH, MENU_HEIGHT),
        position = WindowPosition(Alignment.TopStart),
    )

    Window(
        onCloseRequest = onDismiss,
        state = windowState,
        visible = true,
        title = tr(UiLang.resolve(controller.settings.language), "GhostRun 菜单", "GhostRun menu"),
        icon = icon,
        decoration = WindowDecoration.Undecorated(),
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
        focusable = true,
        onPreviewKeyEvent = { event ->
            if (event.type != KeyEventType.KeyDown) {
                false
            } else {
                when (event.key) {
                    Key.Escape -> {
                        onDismiss()
                        true
                    }
                    Key.DirectionUp -> {
                        selected = if (selected <= 0) TrayMenuItem.entries.lastIndex else selected - 1
                        true
                    }
                    Key.DirectionDown -> {
                        selected = if (selected >= TrayMenuItem.entries.lastIndex) 0 else selected + 1
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        if (selected in TrayMenuItem.entries.indices) {
                            runMenuItem(
                                TrayMenuItem.entries[selected],
                                controller = controller,
                                onDismiss = onDismiss,
                            )
                        }
                        true
                    }
                    else -> false
                }
            }
        },
    ) {
        // MENU_WIDTH / MENU_HEIGHT 是 dp，menuPosition 要的是像素尺寸；算出来的 point 也是
        // 像素，交给 WindowPosition 时要换回 dp。两处都漏了换算的话，高分屏上右键菜单会明显漂移。
        // density 必须在 @Composable 上下文里读，LaunchedEffect 里不行。
        val density = LocalDensity.current.density

        // 先按固定尺寸算出托盘上方位置，再交给 WindowState 应用，避免窗口先闪到 (0,0)。
        LaunchedEffect(anchor) {
            val size = java.awt.Dimension(
                (MENU_WIDTH.value * density).toInt(),
                (MENU_HEIGHT.value * density).toInt(),
            )
            val point = menuPosition(window, anchor, size)
            windowState.position = WindowPosition((point.x / density).dp, (point.y / density).dp)
            withFrameNanos { }
            window.toFront()
            window.requestFocus()
        }

        DisposableEffect(window) {
            val listener = object : WindowAdapter() {
                override fun windowLostFocus(e: WindowEvent) {
                    onDismiss()
                }
            }
            window.addWindowFocusListener(listener)
            onDispose { window.removeWindowFocusListener(listener) }
        }

        TrayMenuContent(
            controller = controller,
            icon = icon,
            selected = selected,
            onHover = { selected = it },
            onAction = { item ->
                runMenuItem(item, controller = controller, onDismiss = onDismiss)
            },
            onDismiss = onDismiss,
        )
    }
}

private fun runMenuItem(
    item: TrayMenuItem,
    controller: LauncherController,
    onDismiss: () -> Unit,
) {
    when (item) {
        TrayMenuItem.OpenEditor -> {
            onDismiss()
            controller.openEditor()
        }
        TrayMenuItem.ShowLauncher -> {
            onDismiss()
            controller.showLauncher()
        }
        TrayMenuItem.CopyUrl -> {
            controller.copyUrl()
            // 复制成功时保留菜单 900ms 显示「已复制」，失败则直接收起。
            if (!controller.copied) onDismiss()
        }
        TrayMenuItem.Settings -> {
            onDismiss()
            controller.openSettings()
            controller.showLauncher()
        }
        TrayMenuItem.Logs -> {
            onDismiss()
            controller.showLogs = true
            controller.closeSettings()
            controller.showLauncher()
        }
        TrayMenuItem.Quit -> {
            onDismiss()
            controller.quit()
        }
    }
}

@Composable
private fun TrayMenuContent(
    controller: LauncherController,
    icon: Painter,
    selected: Int,
    onHover: (Int) -> Unit,
    onAction: (TrayMenuItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val lang = UiLang.resolve(controller.settings.language)
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    LaunchedEffect(controller.copied) {
        if (controller.copied) {
            delay(900)
            onDismiss()
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "trayMenu",
    )

    Box(
        Modifier
            .fillMaxSize()
            .padding(12.dp)
            .graphicsLayer {
                alpha = progress
                scaleX = 0.96f + 0.04f * progress
                scaleY = 0.96f + 0.04f * progress
                transformOrigin = TransformOrigin(1f, 1f)
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .shadow(18.dp, MENU_SHAPE, clip = false)
                .clip(MENU_SHAPE)
                .background(MenuCard)
                .border(1.dp, MenuBorder, MENU_SHAPE),
        ) {
            MenuHeader(controller = controller, icon = icon)
            MenuDivider()
            TrayMenuButton(
                index = 0,
                item = TrayMenuItem.OpenEditor,
                label = tr(lang, "打开编辑器", "Open editor"),
                icon = MiuixIcons.Symbol.OpenWithOtherApp.toImageVector(),
                hint = "Enter",
                primary = true,
                selected = selected == 0,
                onHover = onHover,
                onAction = onAction,
            )
            TrayMenuButton(
                index = 1,
                item = TrayMenuItem.ShowLauncher,
                label = tr(lang, "显示启动器", "Show launcher"),
                icon = MiuixIcons.Symbol.HomeScreen.toImageVector(),
                selected = selected == 1,
                onHover = onHover,
                onAction = onAction,
            )
            TrayMenuButton(
                index = 2,
                item = TrayMenuItem.CopyUrl,
                label = tr(lang, "复制访问地址", "Copy address"),
                icon = MiuixIcons.Symbol.Copy.toImageVector(),
                hint = if (controller.copied) tr(lang, "已复制", "Copied") else null,
                hintColor = MenuAccent,
                selected = selected == 2,
                onHover = onHover,
                onAction = onAction,
            )
            MenuDivider()
            TrayMenuButton(
                index = 3,
                item = TrayMenuItem.Settings,
                label = tr(lang, "设置", "Settings"),
                icon = MiuixIcons.Symbol.Settings.toImageVector(),
                selected = selected == 3,
                onHover = onHover,
                onAction = onAction,
            )
            TrayMenuButton(
                index = 4,
                item = TrayMenuItem.Logs,
                label = tr(lang, "查看日志", "View logs"),
                icon = MiuixIcons.Symbol.Log1.toImageVector(),
                selected = selected == 4,
                onHover = onHover,
                onAction = onAction,
            )
            MenuDivider()
            TrayMenuButton(
                index = 5,
                item = TrayMenuItem.Quit,
                label = tr(lang, "退出", "Quit"),
                icon = MiuixIcons.Symbol.Power.toImageVector(),
                danger = true,
                selected = selected == 5,
                onHover = onHover,
                onAction = onAction,
            )
        }
    }
}

@Composable
private fun MenuHeader(controller: LauncherController, icon: Painter) {
    val lang = UiLang.resolve(controller.settings.language)
    val statusColor = when (controller.phase) {
        LauncherPhase.Starting -> MenuWarn
        LauncherPhase.Ready -> MenuGood
        LauncherPhase.Failed -> MenuBad
    }
    val status = when (controller.phase) {
        LauncherPhase.Starting -> tr(lang, "正在启动服务", "Starting service")
        LauncherPhase.Ready -> tr(lang, "服务运行中", "Service running")
        LauncherPhase.Failed -> tr(lang, "启动失败", "Failed to start")
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MenuField),
        ) {
            Image(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tr(lang, "GhostRun 路线编辑器", "GhostRun Route Editor"),
                    color = MenuText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "v$LAUNCHER_VERSION",
                    color = MenuMuted.copy(alpha = 0.65f),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = status,
                    color = MenuMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                )
                if (controller.phase == LauncherPhase.Ready) {
                    Text(
                        text = " · 127.0.0.1:${controller.webPort}",
                        color = MenuMuted.copy(alpha = 0.8f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp),
        thickness = 1.dp,
        color = MenuBorder.copy(alpha = 0.5f),
    )
}

@Composable
private fun TrayMenuButton(
    index: Int,
    item: TrayMenuItem,
    label: String,
    icon: ImageVector,
    hint: String? = null,
    hintColor: Color = MenuMuted,
    primary: Boolean = false,
    danger: Boolean = false,
    selected: Boolean,
    onHover: (Int) -> Unit,
    onAction: (TrayMenuItem) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val highlighted = hovered || selected

    val background = when {
        danger && highlighted -> MenuBad.copy(alpha = 0.14f)
        primary -> if (highlighted) MenuAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.045f)
        highlighted -> Color.White.copy(alpha = 0.06f)
        else -> Color.Transparent
    }
    val textColor = if (danger && highlighted) MenuBad else MenuText
    val iconColor = when {
        danger -> if (highlighted) MenuBad else MenuBad.copy(alpha = 0.72f)
        primary -> MenuAccent
        else -> MenuMuted
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(background)
                .hoverable(interaction)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                ) {
                    onHover(index)
                    onAction(item)
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                color = textColor,
                fontSize = 13.sp,
                fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            hint?.let {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = it,
                        color = hintColor,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

/** 把菜单放到托盘图标上方：默认右对齐、留 10px 间隙；任务栏在顶部/左侧时自动翻到下方/右侧。 */
private fun menuPosition(window: java.awt.Window, anchor: Point, size: java.awt.Dimension): Point {
    // 托盘可能在副屏：以锚点所在屏幕为准，而不是窗口当前(0,0)所在的屏幕。
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val gc = environment.screenDevices
        .map { it.defaultConfiguration }
        .firstOrNull { it.bounds.contains(anchor) }
        ?: window.graphicsConfiguration
        ?: environment.defaultScreenDevice.defaultConfiguration
    val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
    val bounds = gc.bounds
    val work = Rectangle(
        bounds.x + insets.left,
        bounds.y + insets.top,
        bounds.width - insets.left - insets.right,
        bounds.height - insets.top - insets.bottom,
    )
    val gap = 10
    var x = anchor.x - size.width + 24
    var y = anchor.y - size.height - gap
    if (y < work.y + gap) y = anchor.y + gap

    val maxX = (work.x + work.width - size.width - gap).coerceAtLeast(work.x + gap)
    val maxY = (work.y + work.height - size.height - gap).coerceAtLeast(work.y + gap)
    x = x.coerceIn(work.x + gap, maxX)
    y = y.coerceIn(work.y + gap, maxY)
    return Point(x, y)
}

/** 托盘图片：优先用安装包里同一张 256px 图标，缩到 32px 让 Windows 自己按 DPI 选尺寸。 */
private fun loadTrayImage(): java.awt.Image {
    val source = runCatching {
        TrayMenuState::class.java.getResourceAsStream("/icon/ghostrun-256.png")
            ?.use { ImageIO.read(ByteArrayInputStream(it.readBytes())) }
    }.getOrNull()
    val size = 32
    val target = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = target.createGraphics()
    try {
        if (source != null) {
            g.setRenderingHint(
                java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC,
            )
            g.drawImage(source, 0, 0, size, size, null)
        } else {
            g.color = java.awt.Color(0x4F8CFF)
            g.fillRoundRect(0, 0, size, size, 8, 8)
        }
    } finally {
        g.dispose()
    }
    return target
}
