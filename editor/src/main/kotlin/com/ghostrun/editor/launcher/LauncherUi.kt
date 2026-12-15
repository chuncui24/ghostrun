package com.ghostrun.editor.launcher

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.ghostrun.core.io.BackupCodec
import com.ghostrun.editor.backup.EditorBackupStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import kotlinx.coroutines.delay

// 与编辑器前端同一套暗色 token（editor/frontend/index.html 的 :root）。
private val Bg = Color(0xFF12141A)
private val Panel = Color(0xFF1B1E26)
private val Field = Color(0xFF232732)
private val PanelBorder = Color(0xFF2E3342)
private val TextPrimary = Color(0xFFE6E9F0)
private val Muted = Color(0xFF8B93A7)
private val Accent = Color(0xFF4F8CFF)
private val Good = Color(0xFF2ECC71)
private val Warn = Color(0xFFF1C40F)
private val Bad = Color(0xFFE74C3C)

private val CaptionHeight = 44.dp
private val WindowWidth = 420.dp
// OOBE 五页需要 640 高；主界面沿用同一窗口高度，避免完成引导时再改窗口尺寸。
private val WindowHeight = 640.dp
private val ContentPadding = 20.dp
private val WindowCorner = 12.dp

/**
 * 应用内显示大小不能把窗口撑出屏幕：按当前系统密度把屏幕可用区折成逻辑像素，
 * 取设置值与「窗口完整放得下」的上限中较小者。150% 缩放的 1080p 笔记本上，
 * 1.15× / 1.30× 会被收敛到约 1.0×，但不会出现底部按钮在屏幕外。
 */
private fun effectiveUiScale(settingsScale: Float, systemDensity: Float): Float {
    val scale = DisplayScale.clamp(settingsScale)
    if (systemDensity <= 0f) return scale
    return runCatching {
        val screen = java.awt.Toolkit.getDefaultToolkit().screenSize
        val maxW = screen.width / systemDensity * 0.92f
        val maxH = screen.height / systemDensity * 0.92f
        minOf(scale, maxW / WindowWidth.value, maxH / WindowHeight.value)
            .coerceIn(DisplayScale.MIN, DisplayScale.MAX)
    }.getOrDefault(scale)
}

/** Win11 Mica：透明窗口 + DWM 系统背景；非 Windows / 用户显式关闭时退回不透明暗色。 */
private val MicaEnabled = System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true) &&
    System.getProperty("ghostrun.launcher.mica", "1") != "0"

/**
 * 桌面端版本号由构建注入（`-Pghostrun.editor.version` → classpath 里的
 * `ghostrun-editor-version.properties`），窗口标题、托盘、OOBE、/api/info 和备份里的
 * appVersion 都读这一处，不再和发版线各写各的。
 */
internal val LAUNCHER_VERSION: String by lazy {
    runCatching {
        LauncherVisibility::class.java
            .getResourceAsStream("/ghostrun-editor-version.properties")
            ?.use { Properties().apply { load(it) }.getProperty("version") }
            ?.takeIf { it.isNotBlank() }
    }.getOrNull() ?: "dev"
}

/**
 * 窗口显隐：设置里打开「关窗收进托盘」后点 X 才隐藏、托盘菜单「显示启动器」/ 第二次启动唤起，都要跨 application 作用域共享。
 */
class LauncherVisibility {
    var visible by mutableStateOf(true)
    private var showSignal by mutableStateOf(0)

    /** 从托盘/第二次启动唤起：确保可见，并请求窗口前置（已经可见时也要抬到最前）。 */
    fun show() {
        visible = true
        showSignal++
    }

    internal val signal: Int get() = showSignal
}

/**
 * 启动器窗口：420×520 固定、不可缩放；关窗直接退出，只有设置里打开「关窗收进托盘」才收进托盘。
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
    val baseDensity = LocalDensity.current
    val uiScale = effectiveUiScale(controller.settings.uiScale, baseDensity.density)
    val fontScale = DisplayScale.clamp(controller.settings.fontScale)
    val contentDensity = remember(baseDensity, uiScale, fontScale) {
        if (uiScale == 1f && fontScale == 1f) {
            baseDensity
        } else {
            Density(baseDensity.density * uiScale, baseDensity.fontScale * fontScale)
        }
    }
    val windowState = rememberWindowState(
        size = DpSize(WindowWidth * uiScale, WindowHeight * uiScale),
        position = WindowPosition(Alignment.Center),
    )
    val lang = UiLang.resolve(controller.settings.language)

    LaunchedEffect(Unit) {
        controller.bind(
            onQuit = onQuit,
            onShowWindow = { visibility.show() },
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
        title = tr(lang, "GhostRun 路线编辑器", "GhostRun Route Editor"),
        icon = icon,
        decoration = WindowDecoration.Undecorated(),
        resizable = false,
        transparent = MicaEnabled,
    ) {
        var micaActive by remember { mutableStateOf(false) }
        // Compose Desktop 在 Windows 高 DPI 下把逻辑尺寸当成物理像素，150% 时 420×640
        // 只显示左上角；应用内显示大小还要按 uiScale 同比放大窗口，否则 420dp 版式会挤。
        LaunchedEffect(window, baseDensity.density, uiScale) {
            if (baseDensity.density > 1.05f) delay(350)
            // AWT 的 setSize 走逻辑像素：150% 下 420×640 落成 630×960 物理像素。
            // uiScale 已按屏幕可用区收敛，这里直接乘，不会再超出屏幕。
            window.setSize(
                (WindowWidth.value * uiScale).toInt(),
                (WindowHeight.value * uiScale).toInt(),
            )
            val screen = java.awt.Toolkit.getDefaultToolkit().screenSize
            window.setLocation(
                ((screen.width - window.width) / 2).coerceAtLeast(0),
                ((screen.height - window.height) / 2).coerceAtLeast(0),
            )
        }
        // Win11 21H2+ 给无边框窗口加系统圆角 / Mica；窗口刚创建时 HWND 可能还没准备好，重试几次。
        LaunchedEffect(window) {
            repeat(5) {
                withFrameNanos { }
                if (!micaActive) micaActive = window.applyWindows11Mica()
                if (!micaActive) window.applyWindows11RoundedCorners()
                delay(180)
            }
        }
        LaunchedEffect(visibility.signal) {
            if (visibility.signal > 0) {
                window.toFront()
                window.requestFocus()
            }
        }
        MiuixTheme(
            colors = darkColorScheme(
                primary = Accent,
                primaryVariant = Color(0xFF3B70D8),
                onPrimary = Color.White,
                background = Bg,
                onBackground = TextPrimary,
                onBackgroundVariant = Muted,
                surface = Panel,
                onSurface = TextPrimary,
                surfaceVariant = Field,
                onSurfaceSecondary = TextPrimary,
                onSurfaceVariantSummary = Muted,
                onSurfaceVariantActions = Muted,
                surfaceContainer = Panel,
                onSurfaceContainer = TextPrimary,
                surfaceContainerHigh = Field,
                onSurfaceContainerHigh = TextPrimary,
                outline = PanelBorder,
                dividerLine = PanelBorder,
                error = Bad,
                onError = Color.White,
            ),
        ) {
            CompositionLocalProvider(
                LocalUiLang provides lang,
                LocalDensity provides contentDensity,
            ) {
                LauncherContent(
                    controller = controller,
                    icon = icon,
                    window = window,
                    mica = micaActive,
                    onMinimize = { windowState.isMinimized = true },
                    onClose = close,
                )
            }
        }
    }
}

@Composable
private fun FrameWindowScope.LauncherContent(
    controller: LauncherController,
    icon: Painter,
    window: java.awt.Window,
    mica: Boolean,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
) {
    if (controller.showOobe) {
        OobeScreen(
            icon = icon,
            initial = controller.settings,
            onFinish = controller::completeOobe,
        )
        return
    }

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
    LaunchedEffect(controller.syncCopied) {
        if (controller.syncCopied) {
            delay(1800)
            controller.syncCopied = false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(WindowCorner))
            .background(if (mica) Bg.copy(alpha = 0.72f) else MiuixTheme.colorScheme.background)
            .border(1.dp, PanelBorder.copy(alpha = if (mica) 0.45f else 0.8f), RoundedCornerShape(WindowCorner)),
    ) {
        Column(Modifier.fillMaxSize()) {
            CaptionBar(icon = icon, window = window, onMinimize = onMinimize, onClose = onClose)
            HorizontalDivider(thickness = 1.dp, color = MiuixTheme.colorScheme.dividerLine)

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = ContentPadding),
            ) {
                when (controller.screen) {
                    LauncherScreen.Main -> MainScreen(controller, icon)
                    LauncherScreen.Settings -> SettingsScreen(controller, window)
                    LauncherScreen.Sync -> SyncScreen(controller)
                }
            }
        }

        // 备份与恢复的模态层盖住整个窗口（含标题栏），避免点到后面的设置项。
        controller.backupDialog?.let { dialog ->
            BackupDialogOverlay(dialog, controller, Modifier.fillMaxSize())
        }
    }
}

// ---------------- 标题栏 ----------------

@Composable
private fun FrameWindowScope.CaptionBar(
    icon: Painter,
    window: java.awt.Window,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(CaptionHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WindowDraggableArea(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .padding(start = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(painter = icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = t("GhostRun 路线编辑器", "GhostRun Route Editor"),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "v$LAUNCHER_VERSION",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 11.sp,
                )
            }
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
        hovered -> Color(0xFF262A34)
        else -> Color.Transparent
    }
    val fg = if (kind == CaptionKind.Close && hovered) Color.White else MiuixTheme.colorScheme.onSurfaceVariantSummary

    Box(
        modifier = Modifier
            .size(48.dp, CaptionHeight)
            .background(background)
            .hoverable(interaction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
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
// ---------------- 主界面 ----------------

@Composable
private fun ColumnScope.MainScreen(controller: LauncherController, icon: Painter) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 16.dp, bottom = 16.dp)
            .weight(1f),
    ) {
        if (controller.showLogs) {
            LogPanel(controller.logs, Modifier.weight(1f).fillMaxWidth())
        } else {
            // 手机连接放在首页最上面：已配对设备可以直接一键同步，不用再进设置。
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                PhonePairingCard(controller)

                Spacer(Modifier.height(12.dp))
                ServiceCard(controller, icon)

                if (controller.phase == LauncherPhase.Ready && !controller.keyConfigured) {
                    Spacer(Modifier.height(12.dp))
                    KeyWarningCard(onClick = controller::openSettings)
                }

                controller.notice?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = MiuixTheme.colorScheme.primary, fontSize = 12.sp, lineHeight = 16.sp)
                }

                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = if (controller.phase == LauncherPhase.Failed) controller::restart else controller::openEditor,
            enabled = controller.phase != LauncherPhase.Starting,
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            minHeight = 48.dp,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(
                text = when (controller.phase) {
                    LauncherPhase.Starting -> t("正在启动…", "Starting…")
                    LauncherPhase.Ready -> t("打开编辑器", "Open editor")
                    LauncherPhase.Failed -> t("重试", "Retry")
                },
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 三栏等宽，保证「设置」严格落在窗口正中，而不是被两边文案长度带偏。
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                LinkButton(
                    text = if (controller.showLogs) t("收起日志", "Hide logs") else t("查看日志", "View logs"),
                    onClick = { controller.showLogs = !controller.showLogs },
                )
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                LinkButton(text = t("设置", "Settings"), onClick = controller::openSettings)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                LinkButton(
                    text = if (controller.phase == LauncherPhase.Failed) t("重启服务", "Restart service") else t("退出", "Quit"),
                    onClick = if (controller.phase == LauncherPhase.Failed) controller::restart else controller::quit,
                )
            }
        }
    }
}

/** 服务卡片：Miuix 里信息都收进圆角卡片，标题 + 副标题在左，动作在右。 */
@Composable
private fun ServiceCard(controller: LauncherController, icon: Painter) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp),
        colors = CardDefaults.defaultColors(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painter = icon, contentDescription = null, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = t("本地服务", "Local service"),
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 22.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = t("编辑器与 API 跑在这台电脑上", "Editor and API run on this computer"),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(thickness = 1.dp, color = MiuixTheme.colorScheme.dividerLine)
        Spacer(Modifier.height(12.dp))

        StatusLine(controller)

        Spacer(Modifier.height(6.dp))

        if (controller.phase == LauncherPhase.Ready && controller.webUrl.isNotBlank()) {
            Text(
                text = controller.webUrl.removePrefix("http://").removeSuffix("/"),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(2.dp))
        }

        Text(
            text = secondaryLine(controller),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun StatusLine(controller: LauncherController) {
    val dotColor = when (controller.phase) {
        LauncherPhase.Starting -> Warn
        LauncherPhase.Ready -> Good
        LauncherPhase.Failed -> Bad
    }
    val statusText = when (controller.phase) {
        LauncherPhase.Starting -> t("正在启动服务…", "Starting service…")
        LauncherPhase.Ready -> t("服务运行中", "Service running")
        LauncherPhase.Failed -> t("启动失败", "Failed to start")
    }

    Row(
        modifier = Modifier.fillMaxWidth().height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(8.dp))
        Text(
            text = statusText,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.weight(1f))
        if (controller.phase == LauncherPhase.Ready && controller.webUrl.isNotBlank()) {
            LinkButton(
                text = if (controller.copied) t("已复制", "Copied") else t("复制链接", "Copy link"),
                onClick = controller::copyUrl,
            )
        }
    }
}

@Composable
private fun secondaryLine(controller: LauncherController): String {
    val lang = uiLang()
    return when (controller.phase) {
        LauncherPhase.Starting -> tr(lang, "正在准备本地服务…", "Preparing local service…")
        LauncherPhase.Ready -> buildString {
            append("API 127.0.0.1:${controller.apiPort}")
            if (controller.portShifted) append(tr(lang, " · 端口被占，已自动换端口", " · port busy, switched automatically"))
        }
        LauncherPhase.Failed -> controller.errorMessage ?: tr(lang, "未知错误", "Unknown error")
    }
}

/** 未配置 Key 的提示卡：仍是一张卡片，只是文字用警告色。 */
@Composable
private fun KeyWarningCard(onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = CardDefaults.defaultColors(color = Color(0xFF2A2417)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Warn))
            Spacer(Modifier.width(10.dp))
            Text(
                text = t("未配置高德 Key，地图不可用", "AMap key missing — map unavailable"),
                color = Warn,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = t("去设置 ›", "Open settings ›"),
                color = Warn,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * 首页的手机连接卡片：状态、已配对设备和常用同步动作直接露出，
 * 点卡片进入完整配对页（地址、配对码、解除配对、使用说明）。
 */
@Composable
private fun PhonePairingCard(controller: LauncherController) {
    val paired = controller.syncDevices.isNotEmpty()
    val statusText = when {
        controller.syncStarting -> t("正在启动…", "Starting…")
        controller.syncError != null -> t("连接失败", "Connection failed")
        paired -> t("已配对 ${controller.syncDevices.size} 台", "${controller.syncDevices.size} paired")
        else -> t("未配对", "Not paired")
    }
    val statusColor = when {
        controller.syncError != null -> Bad
        paired -> Good
        else -> Muted
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = controller::openSync),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp),
        colors = CardDefaults.defaultColors(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(18.dp)) {
                    val stroke = 1.6.dp.toPx()
                    drawRoundRect(
                        color = Accent,
                        topLeft = Offset(size.width * 0.27f, size.height * 0.05f),
                        size = Size(size.width * 0.46f, size.height * 0.9f),
                        cornerRadius = CornerRadius(2.5.dp.toPx()),
                        style = Stroke(stroke),
                    )
                    drawCircle(
                        color = Accent,
                        radius = 1.2.dp.toPx(),
                        center = Offset(size.width / 2f, size.height * 0.82f),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = t("手机连接", "Phone pairing"),
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (paired) {
                        controller.syncDevices.joinToString("、") { it.name }
                    } else {
                        t(
                            "同一 Wi-Fi 下，用 App 输入地址和配对码",
                            "On the same Wi-Fi, enter the address and code in the app",
                        )
                    },
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (paired) t("管理 ›", "Manage ›") else t("开始配对 ›", "Pair ›"),
                color = Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        if (paired) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = MiuixTheme.colorScheme.dividerLine)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = t("电脑地址", "PC address"),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 11.sp,
                    )
                    Text(
                        text = controller.syncAddress.ifBlank { "—" },
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                LinkButton(
                    text = if (controller.syncCopied) t("已复制", "Copied") else t("复制", "Copy"),
                    onClick = controller::copySyncAddress,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinkButton(
                    text = t("推送到手机", "Push to phone"),
                    onClick = { controller.requestPhoneSync("pull") },
                )
                Spacer(Modifier.width(4.dp))
                LinkButton(
                    text = t("从手机拉取", "Pull from phone"),
                    onClick = { controller.requestPhoneSync("push") },
                )
            }
            controller.syncCommandStatus?.let { status ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = status,
                    color = if (controller.syncCommandRunning) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }
    }
}

// ---------------- 设置页 ----------------

@Composable
private fun ColumnScope.SettingsScreen(controller: LauncherController, window: java.awt.Window) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 0.dp, bottom = 16.dp)
            .weight(1f),
    ) {
        // Miuix TopAppBar：标题居中，返回键贴左，端口提示贴右。
        Box(
            modifier = Modifier.fillMaxWidth().height(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = t("设置", "Settings"),
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
            )
            Box(Modifier.align(Alignment.CenterStart)) {
                BackButton(onClick = controller::closeSettings)
            }
            if (controller.portsDirty) {
                Text(
                    t("端口待生效", "Port pending"),
                    color = Warn,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
                )
            }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            SmallTitle(
                text = t("界面语言", "Language"),
                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                insideMargin = PaddingValues(start = 4.dp, top = 12.dp, bottom = 6.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(),
            ) {
                LanguageRow(
                    title = t("跟随系统", "Follow system"),
                    description = t("按系统显示语言自动选择", "Use the system display language"),
                    selected = controller.settings.language == "system",
                    onSelect = { controller.setLanguage("system") },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                LanguageRow(
                    title = "简体中文",
                    description = t("启动器与编辑器全部中文", "Chinese for the launcher and editor"),
                    selected = controller.settings.language == "zh",
                    onSelect = { controller.setLanguage("zh") },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                LanguageRow(
                    title = "English",
                    description = t("启动器与编辑器全部英文", "English for the launcher and editor"),
                    selected = controller.settings.language == "en",
                    onSelect = { controller.setLanguage("en") },
                )
            }

            SmallTitle(
                text = t("外观", "Appearance"),
                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(),
            ) {
                ScaleStepperRow(
                    label = t("显示大小", "Display size"),
                    value = controller.settings.uiScale,
                    onChange = controller::setUiScale,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                ScaleStepperRow(
                    label = t("字体大小", "Font size"),
                    value = controller.settings.fontScale,
                    onChange = controller::setFontScale,
                )
            }

            SmallTitle(
                text = t("服务端口", "Service ports"),
                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(),
            ) {
                SettingRow(label = t("API 端口", "API port")) {
                    PortField(controller.settings.apiPort, controller::updateApiPort)
                }
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                SettingRow(label = t("Web 端口", "Web port")) {
                    PortField(controller.settings.webPort, controller::updateWebPort)
                }
            }

            SmallTitle(
                text = t("启动与关闭", "Startup & closing"),
                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(),
            ) {
                SwitchRow(
                    title = t("开机自启", "Launch at startup"),
                    description = if (AutoStart.isSupported) {
                        t("登录系统后自动启动启动器", "Start the launcher after you sign in")
                    } else {
                        t("仅安装版可用，开发模式下不可开启", "Installed build only (unavailable in dev mode)")
                    },
                    checked = controller.settings.autoStart,
                    enabled = AutoStart.isSupported,
                    onCheckedChange = controller::setAutoStart,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                SwitchRow(
                    title = t("关窗收进托盘", "Close to tray"),
                    description = t("关闭窗口时收进托盘，而不是退出进程", "Hide to tray instead of quitting"),
                    checked = controller.settings.closeToTray,
                    enabled = isTraySupported,
                    onCheckedChange = controller::setCloseToTray,
                )
            }

            SmallTitle(
                text = t("高德地图", "AMap"),
                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(),
            ) {
                KeyField(
                    label = "Web Key",
                    value = controller.settings.amapKey,
                    placeholder = t("高德 Web端(JS API) Key", "AMap Web (JS API) key"),
                    onValue = controller::updateAmapKey,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                KeyField(
                    label = t("安全密钥", "Security code"),
                    value = controller.settings.amapSecurityJsCode,
                    placeholder = "securityJsCode",
                    onValue = controller::updateAmapSecurityJsCode,
                )
            }
            Text(
                text = t(
                    "在高德开放平台创建「Web端(JS API)」类型 Key，两项都填完保存后重启服务生效；地图必须联网。",
                    "Create a Web (JS API) key in the AMap console. Fill both fields, save, then restart the service. The map needs network access.",
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )

            SmallTitle(
                text = t("备份与恢复", "Backup & restore"),
                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(),
            ) {
                BackupRow(
                    title = t("导出备份", "Export backup"),
                    subtitle = t("将启动器设置和所有路线打包导出为备份文件", "Export launcher settings and routes as a backup file"),
                    onClick = { controller.exportBackup(window) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                BackupRow(
                    title = t("从备份恢复", "Restore from backup"),
                    subtitle = t("选择备份文件，挑选要恢复的内容", "Pick a backup file, then choose what to restore"),
                    onClick = { controller.chooseBackupToRestore(window) },
                )
            }
            Text(
                text = t(
                    "备份不包含高德 Key / 安全密钥；恢复后设置立即生效，路线库整包替换。",
                    "Backups exclude the AMap key and security code. Settings apply immediately; routes are replaced wholesale.",
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )

            SmallTitle(
                text = t("重置", "Reset"),
                textColor = MiuixTheme.colorScheme.primary,
                insideMargin = PaddingValues(start = 4.dp, top = 4.dp, bottom = 6.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(),
            ) {
                BackupRow(
                    title = t("重置设置", "Reset settings"),
                    subtitle = t("只恢复默认端口与启动项，路线库不动", "Restore default ports and startup options; keep routes"),
                    onClick = controller::askResetSettings,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 1.dp,
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                BackupRow(
                    title = t("清除全部本地数据", "Clear all local data"),
                    subtitle = t("设置、路线库与运行时高德配置都清除", "Remove settings, routes, and runtime AMap config"),
                    danger = true,
                    onClick = controller::askClearAllData,
                )
            }
            Text(
                text = t(
                    "重置保留路线库与高德 Key；清除不可撤销，建议先导出备份。",
                    "Reset keeps routes and the AMap key. Clearing cannot be undone — export a backup first.",
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )

            Spacer(Modifier.height(10.dp))
            Text(
                text = t(
                    "普通用户无需修改端口，保持默认即可（若端口冲突软件会自动切换）；开机自启仅在安装版可用。",
                    "Default ports work for most users (auto-shifts when busy). Launch at startup works in the installed build only.",
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            controller.notice?.let {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = it,
                    color = MiuixTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LinkButton(text = t("重启服务", "Restart service"), onClick = controller::restart)
            Spacer(Modifier.width(28.dp))
            LinkButton(
                text = t("查看日志", "View logs"),
                onClick = {
                    controller.showLogs = true
                    controller.closeSettings()
                },
            )
        }
    }
}

// ---------------- 手机连接（局域网配对） ----------------

/**
 * 手机连接（PR-C1）。
 *
 * 进来生成一张新 PIN；只要有已配对设备，服务在启动器起来后就会一直跑，
 * 离开页面只关闭配对窗口，已配对的手机照常同步，重启电脑也不用重配。
 * 页面只展示地址、一次性配对码和已配对设备名，不碰令牌本身。
 */
@Composable
private fun ColumnScope.SyncScreen(controller: LauncherController) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 0.dp, bottom = 16.dp)
            .weight(1f),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = t("手机连接", "Phone pairing"),
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
            )
            Box(Modifier.align(Alignment.CenterStart)) {
                BackButton(onClick = controller::closeSync)
            }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            when {
                controller.syncStarting -> {
                    SmallTitle(
                        text = t("状态", "Status"),
                        textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        insideMargin = PaddingValues(start = 4.dp, top = 12.dp, bottom = 6.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        insideMargin = PaddingValues(16.dp),
                        colors = CardDefaults.defaultColors(),
                    ) {
                        Text(
                            t("正在启动局域网服务…", "Starting the LAN service…"),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                        )
                    }
                }

                controller.syncError != null -> {
                    SmallTitle(
                        text = t("启动失败", "Failed to start"),
                        textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        insideMargin = PaddingValues(start = 4.dp, top = 12.dp, bottom = 6.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        insideMargin = PaddingValues(16.dp),
                        colors = CardDefaults.defaultColors(),
                    ) {
                        Text(
                            text = controller.syncError.orEmpty(),
                            color = MiuixTheme.colorScheme.error,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = t(
                                "常见原因：端口被占用、防火墙拦截、电脑没连局域网。",
                                "Common causes: port already in use, firewall blocked, or the PC has no LAN connection.",
                            ),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }

                else -> {
                    controller.syncWarning?.let { warn ->
                        Text(
                            text = warn,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                            color = MiuixTheme.colorScheme.error,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    SmallTitle(
                        text = t("电脑地址", "PC address"),
                        textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        insideMargin = PaddingValues(start = 4.dp, top = 12.dp, bottom = 6.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        insideMargin = PaddingValues(0.dp),
                        colors = CardDefaults.defaultColors(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = controller.syncAddress.ifBlank { "—" },
                                    color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = t(
                                        "手机和电脑要在同一个 Wi-Fi",
                                        "Phone and PC must be on the same Wi-Fi",
                                    ),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                            LinkButton(
                                text = if (controller.syncCopied) t("已复制", "Copied") else t("复制", "Copy"),
                                onClick = controller::copySyncAddress,
                            )
                        }
                    }

                    SmallTitle(
                        text = t("配对码", "Pairing code"),
                        textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        insideMargin = PaddingValues(16.dp),
                        colors = CardDefaults.defaultColors(),
                    ) {
                        var remainingSec by remember(controller.syncPin) {
                            mutableStateOf(controller.syncPinRemainingSec())
                        }
                        LaunchedEffect(controller.syncPin) {
                            while (controller.syncPin.isNotBlank()) {
                                val left = controller.syncPinRemainingSec()
                                remainingSec = left
                                // 过期后 controller.syncPin 不会自己清空：这里必须自己收口，
                                // 否则协程每秒空转，界面上还挂着一个已经失效的配对码
                                if (left <= 0) break
                                delay(1000)
                            }
                            remainingSec = 0
                        }
                        Text(
                            text = if (remainingSec > 0 && controller.syncPin.isNotBlank()) controller.syncPin else "—",
                            color = MiuixTheme.colorScheme.primary,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (remainingSec > 0) {
                                t(
                                    "剩余 %02d:%02d · 输错 3 次自动失效".format(remainingSec / 60, remainingSec % 60),
                                    "%02d:%02d left · 3 wrong tries invalidate it".format(remainingSec / 60, remainingSec % 60),
                                )
                            } else {
                                t(
                                    "配对码已失效，点「刷新配对码」重新生成",
                                    "Code expired — tap “New code” to generate another",
                                )
                            },
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        LinkButton(
                            text = t("刷新配对码", "New code"),
                            onClick = controller::refreshSyncPin,
                        )
                    }

                    if (controller.syncDevices.isNotEmpty()) {
                        SmallTitle(
                            text = t("已配对设备", "Paired devices"),
                            textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
                        )
                        controller.syncDevices.forEach { device ->
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                cornerRadius = 18.dp,
                                insideMargin = PaddingValues(0.dp),
                                colors = CardDefaults.defaultColors(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            color = MiuixTheme.colorScheme.onSurface,
                                            fontSize = 15.sp,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = t(
                                                "配对于 ${formatSyncTime(device.pairedAt)}",
                                                "Paired at ${formatSyncTime(device.pairedAt)}",
                                            ),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    LinkButton(
                                        text = t("解除", "Remove"),
                                        onClick = { controller.revokeSyncDevice(device.id) },
                                    )
                                }
                            }
                        }

                        SmallTitle(
                            text = t("路线同步", "Track sync"),
                            textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            insideMargin = PaddingValues(16.dp),
                            colors = CardDefaults.defaultColors(),
                        ) {
                            Text(
                                text = t(
                                    "电脑上改完路线可以推给手机；手机上录的新路线也可以拉回电脑。手机需开着 GhostRun（前台）。",
                                    "Push edits from this PC to the phone, or pull new recordings back. Keep GhostRun open in the foreground on the phone.",
                                ),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LinkButton(
                                    text = t("推送到手机", "Push to phone"),
                                    onClick = { controller.requestPhoneSync("pull") },
                                )
                                Spacer(Modifier.width(4.dp))
                                LinkButton(
                                    text = t("从手机拉取", "Pull from phone"),
                                    onClick = { controller.requestPhoneSync("push") },
                                )
                            }
                            controller.syncCommandStatus?.let { status ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = status,
                                    color = if (controller.syncCommandRunning) {
                                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    } else {
                                        MiuixTheme.colorScheme.onSurface
                                    },
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                )
                            }
                        }
                    }

                    SmallTitle(
                        text = t("怎么用", "How it works"),
                        textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 6.dp),
                    )
                    Text(
                        text = t(
                            "1. 手机和电脑连同一个 Wi-Fi；校园网隔离客户端时，用手机开热点给电脑连。\n" +
                                "2. 手机 GhostRun「设置 → 与电脑连接」，填上面的地址和配对码。\n" +
                                "3. 配对成功后电脑会在后台保持服务，重启电脑也不用重新配对；只有上面「已配对设备」清空才会关端口。",
                            "1. Put the phone and PC on the same Wi-Fi; if the campus network isolates clients, use a phone hotspot.\n" +
                                "2. In GhostRun open Settings → Connect to PC and enter the address and code above.\n" +
                                "3. Once paired the PC keeps the service running in the background — no re-pairing after a restart. The port closes only when the paired list above is empty.",
                        ),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
    }
}

private fun formatSyncTime(ts: Long): String = runCatching {
    java.time.Instant.ofEpochMilli(ts)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
}.getOrDefault("—")

@Composable
private fun SettingRow(label: String, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        content()
    }
}

/**
 * 显示大小 / 字体大小的步进行：两个 32dp 圆钮 + 当前档位。
 *
 * 不用四枚并排胶囊：窗口只有 420dp，四枚胶囊本身就会把中间的值挤没；
 * 步进器在 0.85× 到 1.30× 之间都不会改变行高。
 */
@Composable
private fun ScaleStepperRow(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    SettingRow(label = label) {
        StepperButton(
            glyph = "−",
            enabled = !DisplayScale.isMin(value),
            onClick = { onChange(DisplayScale.prev(value)) },
        )
        Text(
            text = DisplayScale.display(value),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(78.dp),
        )
        StepperButton(
            glyph = "+",
            enabled = !DisplayScale.isMax(value),
            onClick = { onChange(DisplayScale.next(value)) },
        )
    }
}

@Composable
private fun StepperButton(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        text = glyph,
        onClick = onClick,
        enabled = enabled,
        minWidth = 32.dp,
        minHeight = 32.dp,
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(0.dp),
        colors = ButtonDefaults.textButtonColors(
            color = if (enabled) Accent.copy(alpha = 0.16f) else Color.Transparent,
            textColor = if (enabled) Accent else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
        ),
        textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

/** 语言单选项：左侧圆点，右侧标题 + 说明；和 OOBE 的语言页同一套视觉。 */
@Composable
private fun LanguageRow(
    title: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(1.dp, if (selected) Accent else PanelBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Accent))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

/** 端口输入框：Miuix 风格的填充式小方框，圆角 12、surfaceVariant 底色。 */
@Composable
private fun PortField(value: Int, onValue: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Box(
        modifier = Modifier
            .width(96.dp)
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant)
            .border(1.dp, MiuixTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterEnd,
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
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                textAlign = TextAlign.End,
            ),
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 文本输入行：标签在左，输入框占满剩余宽度；空值时显示占位文案。 */
@Composable
private fun KeyField(
    label: String,
    value: String,
    placeholder: String,
    onValue: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            modifier = Modifier.width(76.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant)
                .border(1.dp, MiuixTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValue,
                singleLine = true,
                textStyle = TextStyle(
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                ),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    val fg = MiuixTheme.colorScheme.onSurfaceVariantSummary
    IconButton(
        onClick = onClick,
        minWidth = 32.dp,
        minHeight = 32.dp,
        cornerRadius = 16.dp,
        backgroundColor = Color.Transparent,
    ) {
        Canvas(Modifier.size(16.dp)) {
            val stroke = 1.6.dp.toPx()
            drawLine(fg, Offset(size.width, 2f), Offset(4f, size.height / 2), strokeWidth = stroke)
            drawLine(fg, Offset(4f, size.height / 2), Offset(size.width, size.height - 2f), strokeWidth = stroke)
        }
    }
}

// ---------------- 备份与恢复 ----------------

/** 设置页里的可点击行：标题 + 副标题，右侧一个轻量的 ›。 */
@Composable
private fun BackupRow(
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (danger) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "›",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 18.sp,
        )
    }
}

@Composable
private fun BackupDialogOverlay(
    dialog: BackupDialog,
    controller: LauncherController,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            cornerRadius = 20.dp,
            insideMargin = PaddingValues(20.dp),
            colors = CardDefaults.defaultColors(),
        ) {
            when (dialog) {
                is BackupDialog.RestorePreview -> RestorePreviewContent(dialog, controller)
                is BackupDialog.Confirm -> ConfirmBackupContent(dialog.kind, controller)
                is BackupDialog.Message -> MessageContent(dialog, controller)
            }
        }
    }
}

@Composable
private fun ColumnScope.RestorePreviewContent(
    preview: BackupDialog.RestorePreview,
    controller: LauncherController,
) {
    Text(
        text = t("恢复备份", "Restore backup"),
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = 17.sp,
        fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = t("文件：${preview.fileName}", "File: ${preview.fileName}"),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    )
    Text(
        text = t("导出时间：", "Exported: ") + formatBackupTime(preview.backup.createdAt, uiLang()) +
            if (preview.backup.appVersion.isBlank()) "" else " · v${preview.backup.appVersion}",
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    )
    Text(
        text = t("内容：", "Contents: ") + t(
            "${preview.backup.library.tracks.size} 条路线",
            "${preview.backup.library.tracks.size} routes",
        ) + " · " + t(
            "${EditorBackupStore.desktopSettingCount(preview.backup)} 项桌面设置",
            "${EditorBackupStore.desktopSettingCount(preview.backup)} desktop settings",
        ),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    )

    val libraryProblem = BackupCodec.validateLibraryForRestore(preview.backup)
    val libraryWillBeCleared = libraryProblem == null && preview.backup.library.tracks.isEmpty()
    Spacer(Modifier.height(12.dp))
    SwitchRow(
        title = t("设置", "Settings"),
        description = t("端口、开机自启、关窗收进托盘", "Ports, launch at startup, close to tray"),
        checked = preview.restoreSettings,
        enabled = true,
        onCheckedChange = controller::setRestoreSettings,
    )
    SwitchRow(
        title = t("路线库", "Routes"),
        description = when {
            libraryProblem != null -> libraryProblem
            libraryWillBeCleared -> t(
                "备份路线库为空：勾选会用空库清空本机全部路线",
                "Backup routes are empty: selecting this will clear all local routes",
            )
            else -> t("整体替换本机 tracks 目录里的路线", "Replace every route in the local tracks folder")
        },
        checked = preview.restoreTracks,
        enabled = libraryProblem == null,
        onCheckedChange = controller::setRestoreTracks,
    )

    Spacer(Modifier.height(14.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DialogCancelButton(onClick = controller::closeBackupDialog)
        Spacer(Modifier.width(10.dp))
        Button(
            onClick = controller::applyRestore,
            enabled = preview.restoreSettings || preview.restoreTracks,
            cornerRadius = 12.dp,
            minHeight = 40.dp,
            insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(t("恢复", "Restore"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ColumnScope.ConfirmBackupContent(kind: BackupConfirmKind, controller: LauncherController) {
    val clear = kind == BackupConfirmKind.ClearAllData
    Text(
        text = if (clear) t("清除全部本地数据？", "Clear all local data?") else t("重置设置？", "Reset settings?"),
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = 17.sp,
        fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = if (clear) {
            t(
                "设置、路线库与运行时高德配置都会删除，且无法撤销。建议先导出备份。",
                "Settings, routes, and runtime AMap config will be deleted permanently. Export a backup first.",
            )
        } else {
            t(
                "端口与启动项恢复默认；路线库与高德 Key 保留。",
                "Ports and startup options return to defaults; routes and the AMap key are kept.",
            )
        },
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )

    Spacer(Modifier.height(16.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DialogCancelButton(onClick = controller::closeBackupDialog)
        Spacer(Modifier.width(10.dp))
        if (clear) {
            TextButton(
                text = t("清除", "Clear"),
                onClick = controller::confirmClearAllData,
                minWidth = 0.dp,
                minHeight = 40.dp,
                cornerRadius = 12.dp,
                insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                colors = ButtonDefaults.textButtonColors(
                    color = Bad.copy(alpha = 0.14f),
                    textColor = Bad,
                ),
                textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            )
        } else {
            Button(
                onClick = controller::confirmResetSettings,
                cornerRadius = 12.dp,
                minHeight = 40.dp,
                insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(t("重置", "Reset"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ColumnScope.MessageContent(dialog: BackupDialog.Message, controller: LauncherController) {
    Text(
        text = dialog.title,
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = 17.sp,
        fontWeight = FontWeight.Medium,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = dialog.text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    )
    Spacer(Modifier.height(16.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Button(
            onClick = controller::closeBackupDialog,
            cornerRadius = 12.dp,
            minHeight = 40.dp,
            insideMargin = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(t("知道了", "Got it"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun DialogCancelButton(onClick: () -> Unit) {
    TextButton(
        text = t("取消", "Cancel"),
        onClick = onClick,
        minWidth = 0.dp,
        minHeight = 40.dp,
        cornerRadius = 12.dp,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        colors = ButtonDefaults.textButtonColors(
            color = Color.Transparent,
            textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        ),
        textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    )
}

private fun formatBackupTime(createdAt: Long, lang: UiLang): String =
    if (createdAt <= 0L) {
        tr(lang, "未知", "Unknown")
    } else {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(createdAt))
    }

// ---------------- 共用小件 ----------------

/** Miuix 文字按钮：默认 40dp 高，这里压到 36dp 并清掉灰底。 */
@Composable
private fun LinkButton(text: String, onClick: () -> Unit) {
    TextButton(
        text = text,
        onClick = onClick,
        minWidth = 0.dp,
        minHeight = 36.dp,
        cornerRadius = 10.dp,
        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors = ButtonDefaults.textButtonColors(color = Color.Transparent, textColor = Accent),
        textStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
private fun LogPanel(logs: List<String>, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(logs.size) { scroll.scrollTo(scroll.maxValue) }
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .padding(16.dp)
            .verticalScroll(scroll),
    ) {
        Text(
            text = t("运行日志", "Runtime log"),
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(10.dp))
        logs.takeLast(80).forEach { line ->
            Text(
                text = line,
                // 日志里多是路径：用系统 UI 字体（MiSans）比 Consolas 小号更好读，
                // 行高放宽到 18，颜色提到 80% 白。
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 11.5.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Default,
            )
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
