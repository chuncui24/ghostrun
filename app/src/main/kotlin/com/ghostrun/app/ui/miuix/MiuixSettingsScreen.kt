package com.ghostrun.app.ui.miuix

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.ui.PerformanceMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.home.ColorOsSettings
import com.ghostrun.app.service.LiveUpdate
import com.ghostrun.app.ui.common.DisplayScale
import com.ghostrun.app.ui.settings.PairingState
import com.ghostrun.app.ui.settings.rememberPairingGate
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.app.ui.import.MiuixAmapKeyDialog
import com.ghostrun.app.ui.import.amapKeyStatus
import com.ghostrun.app.ui.import.amapSecurityStatus
import com.ghostrun.app.ui.map.AmapRuntimeConfig
import com.ghostrun.app.ui.theme.ghostColorSpecs
import com.ghostrun.app.ui.theme.ghostKeyColorOptions
import com.ghostrun.app.ui.theme.ghostPaletteStyles
import com.ghostrun.app.ui.scope.MiuixScopeSelector
import com.ghostrun.app.ui.scope.rememberScopeEditorState
import com.ghostrun.core.sim.HeartRateProfile
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.BasicComponent
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.width

/**
 * Miuix 设置页：主页只列分类卡片，点击分类进入全屏子页（非 Tab、非折叠）。
 *
 * - stage 0 = 设置主页（标题 + 分类卡片列表）
 * - stage 1..5 = 分类子页（返回箭头 + 分类标题 + 该分类原分组内容）
 * - stage 6 = 关于（应用名称、版本、说明与相关入口）
 * - stage 7 = 注入作用域（LSPosed 预设勾选 + 自定义包名，#41）
 * - stage 8 = 应用隐身（最近任务里隐藏本应用）
 * - stage 9 = 通知（实况通知 / 小米超级岛二选一）
 * - stage 10 = 地图与高德 Key（Web Key / securityJsCode 配置，不显示完整 Key）
 * - stage 11 = 备份与恢复（导出 / 恢复 / 重置设置 / 清除全部本地数据）
 * - stage 12 = 与电脑连接（局域网配对，PR-C1）
 * - stage 13 = 注入与自动化（Xposed 直注 + 外部广播控制）
 * - stage 14 = 性能与悬浮球（低性能模式 + 悬浮控制球）
 * - 分类：1 配速、2 心率、3 GNSS 仿真噪声、4 反检测、5 外观、6 关于、7 注入作用域、8 应用隐身、9 通知、10 地图与高德 Key、11 备份与恢复
 *
 * stage 由 MainScreen 持有：系统手势返回与子页左上角按钮都通过
 * onStageChange(0) 退回设置主页，避免手势返回绕过子页层级直接跳首页。
 */
@Composable
internal fun MiuixSettingsScreen(
    state: SettingsState,
    actions: SettingsActions,
    stage: Int,
    onStageChange: (Int) -> Unit,
    onOpenAbout: () -> Unit = {},
    scrollConnection: NestedScrollConnection? = null,
    homeScrollState: ScrollState = rememberScrollState(),
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 24.dp,
    categoryRowModifier: (Int) -> Modifier = { Modifier },
    aboutRowModifier: Modifier = Modifier,
) {
    val config = state.config
    val heartRateStrategy = state.heartRateStrategy
    val lastEnabledMaxSpeedMps = state.lastEnabledMaxSpeedMps
    val themeMode = state.themeMode
    val uiTheme = state.uiTheme
    val monetEnabled = state.monetEnabled
    val wifiBlockMode = state.wifiBlockMode

    when (stage) {
        1 -> SettingsSubPage(topPadding = topPadding) {
            PacingSection(
                config = config,
                lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
                onConfigChange = actions.onConfigChange,
            )
        }

        2 -> SettingsSubPage(topPadding = topPadding) {
            HeartRateSection(
                config = config,
                heartRateStrategy = heartRateStrategy,
                onConfigChange = actions.onConfigChange,
                onHeartRateStrategyChange = actions.onHeartRateStrategyChange,
            )
        }

        3 -> SettingsSubPage(topPadding = topPadding) {
            GnssSection(config = config, onConfigChange = actions.onConfigChange)
        }

        4 -> SettingsSubPage(topPadding = topPadding) {
            AntiDetectionSection(
                wifiBlockMode = wifiBlockMode,
                onWifiBlockModeChange = actions.onWifiBlockModeChange,
            )
        }

        5 -> SettingsSubPage(topPadding = topPadding) {
            AppearanceSection(
                themeMode = themeMode,
                uiTheme = uiTheme,
                uiScale = state.uiScale,
                fontScale = state.fontScale,
                monetEnabled = monetEnabled,
                keyColor = state.themeKeyColor,
                paletteStyle = state.themePaletteStyle,
                colorSpec = state.themeColorSpec,
                onThemeModeChange = actions.onThemeModeChange,
                onUiThemeChange = actions.onUiThemeChange,
                onUiScaleChange = actions.onUiScaleChange,
                onFontScaleChange = actions.onFontScaleChange,
                onMonetChange = actions.onMonetChange,
                onKeyColorChange = actions.onThemeKeyColorChange,
                onPaletteStyleChange = actions.onThemePaletteStyleChange,
                onColorSpecChange = actions.onThemeColorSpecChange,
            )
        }

        6 -> SettingsSubPage(topPadding = topPadding) {
            AboutScreen()
        }

        // 作用域页同样要走 topPadding：漏掉它内容会从顶栏下方 4dp 开始画，
        // 一滚动就钻到「注入作用域」标题底下（实机反馈「顶部被遮挡，下拉才看得到」）。
        7 -> SettingsSubPage(topPadding = topPadding) {
            MiuixScopeSelector(rememberScopeEditorState())
        }

        8 -> SettingsSubPage(topPadding = topPadding) {
            StealthSection(
                hideInRecents = state.hideInRecents,
                onHideInRecentsChange = actions.onHideInRecentsChange,
            )
        }

        13 -> SettingsSubPage(topPadding = topPadding) {
            InjectionSection()
        }

        14 -> SettingsSubPage(topPadding = topPadding) {
            PerformanceSection()
        }

        9 -> SettingsSubPage(topPadding = topPadding) {
            NotificationSection(
                notificationStyle = state.notificationStyle,
                onNotificationStyleChange = actions.onNotificationStyleChange,
            )
        }

        10 -> SettingsSubPage(topPadding = topPadding) {
            AmapKeySection()
        }

        11 -> SettingsSubPage(topPadding = topPadding) {
            MiuixBackupSection(actions = actions)
        }

        12 -> SettingsSubPage(topPadding = topPadding) {
            SyncSection(onLibraryChanged = actions.onReloadFromPreferences)
        }

        else -> SettingsHome(
            onOpenCategory = onStageChange,
            onOpenAbout = onOpenAbout,
            onOpenOobe = actions.onOpenOobe,
            scrollConnection = scrollConnection,
            scrollState = homeScrollState,
            topPadding = topPadding,
            bottomPadding = bottomPadding,
            categoryRowModifier = categoryRowModifier,
            aboutRowModifier = aboutRowModifier,
        )
    }
}

/**
 * 地图与高德 Key：入口在设置主页，内容页只展示「是否已配置」和尾号，不显示完整 Key。
 */
@Composable
private fun AmapKeySection() {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    val key = AmapRuntimeConfig.key
    val securityCode = AmapRuntimeConfig.securityCode

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            BasicComponent(
                title = "Web Key",
                summary = amapKeyStatus(key),
            )
            BasicComponent(
                title = "安全密钥 securityJsCode",
                summary = amapSecurityStatus(securityCode),
            )
            BasicComponent(
                title = "导入 / 修改高德 Key",
                summary = "保存后地图会自动重新加载",
                onClick = { showDialog = true },
                endActions = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
        }
        Text(
            text = "手机端使用高德 JS API 2.0，必须同时配置 Web Key 和 securityJsCode。" +
                "如果控制台启用了域名白名单，需要允许 WebView 的虚拟源域名 appassets.androidplatform.net。",
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }

    if (showDialog) {
        MiuixAmapKeyDialog(
            show = true,
            initialKey = key,
            initialSecurityCode = securityCode,
            onDismiss = { showDialog = false },
            onSave = { newKey, newSecurityCode ->
                AmapRuntimeConfig.save(context, newKey, newSecurityCode)
                showDialog = false
            },
        )
    }
}

/**
 * 与电脑连接（PR-C1）：输入电脑地址 + 一次性配对码，换长期令牌。
 *
 * 只做配对与连通性测试；路线 / 参数同步在 PR-C2 接到这个通道上。
 */
@Composable
private fun SyncSection(onLibraryChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { PairingState(context) }
    val gate = rememberPairingGate(state, scope, onLibraryChanged)
    val addressState = rememberTextFieldState(initialText = state.address)
    val pinState = rememberTextFieldState(initialText = "")

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    text = "电脑地址",
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(8.dp))
                TextField(
                    state = addressState,
                    label = "192.168.1.7:8790",
                    useLabelAsPlaceholder = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "配对码",
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(8.dp))
                TextField(
                    state = pinState,
                    label = "电脑上显示的 6 位数字",
                    useLabelAsPlaceholder = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                MiuixOs4Button(
                    text = if (state.busy) "配对中…" else "配对",
                    onClick = {
                        state.address = addressState.text.toString()
                        state.pin = pinState.text.toString()
                        gate.pair()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy,
                    minHeight = 44.dp,
                )
            }
        }

        if (state.paired) {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = state.pairedStatusTitle,
                    summary = state.pairedStatusSummary,
                    onClick = { gate.test() },
                )
                BasicComponent(
                    title = if (state.testing) "正在测试连接…" else "测试连接",
                    summary = "确认电脑还在同一网络、令牌仍然有效",
                    onClick = { gate.test() },
                )
                BasicComponent(
                    title = if (state.syncingPush) "正在推送到电脑…" else "推送到电脑",
                    summary = state.pushSummary ?: "把手机上录的路线推到电脑",
                    onClick = { gate.push() },
                )
                BasicComponent(
                    title = if (state.syncingPull) "正在从电脑拉取…" else "从电脑拉取",
                    summary = state.pullSummary ?: "把电脑上改过的路线拉到手机",
                    onClick = { gate.pull() },
                )
                BasicComponent(
                    title = "断开配对",
                    summary = "只清手机上的令牌；电脑端可在「手机连接」里解除",
                    onClick = { state.unpair() },
                )
            }
        }

        state.message?.let { msg ->
            val success = msg.startsWith("配对成功") || msg.startsWith("连接正常")
            Text(
                text = msg,
                color = if (success) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }

        Text(
            text = "1. 电脑端启动器「设置 → 手机连接」，进入后生成地址和配对码。\n" +
                "2. 两端连同一个 Wi-Fi；校园网隔离客户端时，用手机开热点给电脑连。\n" +
                "3. 配对码 5 分钟有效、输错 3 次失效，过期在电脑上点「刷新配对码」。",
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }
}

/** 设置主页的一级分组标题（模拟 / 隐蔽性 / 应用与数据 / 其他）。 */
@Composable
private fun SettingsGroupTitle(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

/**
 * 设置主页：分类卡片列表。
 *
 * 标题「设置」由 Scaffold 的 [TopAppBar] 负责（大标题随滚动折叠），页面里不再自己画标题。
 * 每一行都是 [BasicComponent]，行高、字号、按压反馈与系统设置页一致。
 */
@Composable
private fun SettingsHome(
    onOpenCategory: (Int) -> Unit,
    onOpenAbout: () -> Unit = {},
    onOpenOobe: () -> Unit = {},
    scrollConnection: NestedScrollConnection? = null,
    scrollState: ScrollState = rememberScrollState(),
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 24.dp,
    categoryRowModifier: (Int) -> Modifier = { Modifier },
    aboutRowModifier: Modifier = Modifier,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (scrollConnection != null) {
                    Modifier.nestedScroll(scrollConnection)
                } else {
                    Modifier
                },
            )
            .miuixScrollEndHaptic()
            .miuixPageVerticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .padding(top = topPadding + 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsGroupTitle("模拟")
        Card(modifier = Modifier.fillMaxWidth()) {
            SettingsCategoryRow(
                icon = Icons.Filled.Speed,
                title = "配速",
                subtitle = "安全限速、默认配速模式、步频步幅与圈数",
                modifier = categoryRowModifier(1),
                onClick = { onOpenCategory(1) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Favorite,
                title = "心率",
                subtitle = "体质预设、运动心率注入方式与自然波动",
                modifier = categoryRowModifier(2),
                onClick = { onOpenCategory(2) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.GpsFixed,
                title = "定位信号拟真",
                subtitle = "模拟卫星信号与轨迹轻微偏移，更接近真实户外跑步",
                modifier = categoryRowModifier(3),
                onClick = { onOpenCategory(3) },
            )
        }

        SettingsGroupTitle("隐蔽性")
        Card(modifier = Modifier.fillMaxWidth()) {
            SettingsCategoryRow(
                icon = Icons.Filled.Wifi,
                title = "反检测",
                subtitle = "WiFi 处理策略、Wi-Fi / 基站环境伪装与出口 IP 检查",
                modifier = categoryRowModifier(4),
                onClick = { onOpenCategory(4) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.VisibilityOff,
                title = "应用隐身",
                subtitle = "最近任务不显示",
                modifier = categoryRowModifier(8),
                onClick = { onOpenCategory(8) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Settings,
                title = "注入与自动化",
                subtitle = "Xposed 直注定位、ADB / Tasker 外部广播控制",
                modifier = categoryRowModifier(13),
                onClick = { onOpenCategory(13) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Speed,
                title = "性能与悬浮球",
                subtitle = "低性能模式、悬浮控制球",
                modifier = categoryRowModifier(14),
                onClick = { onOpenCategory(14) },
            )
        }

        SettingsGroupTitle("应用与数据")
        Card(modifier = Modifier.fillMaxWidth()) {
            SettingsCategoryRow(
                icon = Icons.Filled.Layers,
                title = "目标应用管理",
                subtitle = "选择要对哪些运动 App 生效及查看生效状态",
                modifier = categoryRowModifier(7),
                onClick = { onOpenCategory(7) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Notifications,
                title = "通知",
                subtitle = "实况通知 / ColorOS 流体云 / 小米超级岛",
                modifier = categoryRowModifier(9),
                onClick = { onOpenCategory(9) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Palette,
                title = "外观",
                subtitle = "界面风格、显示大小、主题色与配色",
                modifier = categoryRowModifier(5),
                onClick = { onOpenCategory(5) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Map,
                title = "地图与高德 Key",
                subtitle = "配置高德地图密钥（解决地图空白不显示问题）",
                modifier = categoryRowModifier(10),
                onClick = { onOpenCategory(10) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Devices,
                title = "与电脑连接",
                subtitle = "配对电脑端的路线编辑器，为路线同步做准备",
                modifier = categoryRowModifier(12),
                onClick = { onOpenCategory(12) },
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Backup,
                title = "备份与恢复",
                subtitle = "导出设置与路线库，或从备份文件恢复",
                modifier = categoryRowModifier(11),
                onClick = { onOpenCategory(11) },
            )
        }

        SettingsGroupTitle("其他")
        Card(modifier = Modifier.fillMaxWidth()) {
            SettingsCategoryRow(
                icon = Icons.Filled.RocketLaunch,
                title = "首次启动引导",
                subtitle = "重新查看权限、作用域与定位残留说明",
                onClick = onOpenOobe,
            )
            SettingsCategoryRow(
                icon = Icons.Filled.Info,
                title = "关于",
                subtitle = "应用名称、版本信息与相关入口",
                modifier = aboutRowModifier,
                onClick = onOpenAbout,
            )
        }
    }
}

/**
 * 关于页顶部 HyperOS 3/4 风格流动背景。
 *
 * 不用位图、不用着色器：四个大半径径向渐变光团在 Canvas 上缓慢做 Lissajous 漂移，
 * 18s 一个循环，每帧只重绘这一张卡；底部用 surface 渐变收口，和下面的 GlassCard 衔接。
 */
@Composable
private fun HyperOsAboutFlowHero() {
    val colorScheme = MiuixTheme.colorScheme
    val dark = colorScheme.background.luminance() < 0.5f
    val surface = colorScheme.surface
    val phase = rememberInfiniteTransition(label = "about-flow").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "about-flow-phase",
    )
    val textColor = if (dark) Color.White else colorScheme.onBackground
    val heroShape = RoundedCornerShape(28.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(336.dp)
            .shadow(16.dp, heroShape, clip = false)
            .clip(heroShape)
            .background(
                Brush.linearGradient(
                    colors = if (dark) {
                        listOf(Color(0xFF060D1C), Color(0xFF0A1730), Color(0xFF14102A))
                    } else {
                        listOf(Color(0xFFF1F6FF), Color(0xFFFFFFFF), Color(0xFFFFF4FA))
                    },
                ),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val t = phase.value * 2f * PI.toFloat()
            val baseAlpha = if (dark) 0.48f else 0.40f

            fun blob(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
                val center = Offset(cx * w, cy * h)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            color.copy(alpha = alpha),
                            color.copy(alpha = alpha * 0.45f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius * w,
                    ),
                    radius = radius * w,
                    center = center,
                )
            }

            blob(
                cx = 0.16f + 0.12f * sin(t),
                cy = 0.24f + 0.10f * cos(t * 1.3f),
                radius = 0.58f + 0.03f * sin(t * 0.9f),
                color = colorScheme.primary,
                alpha = baseAlpha,
            )
            blob(
                cx = 0.86f + 0.08f * cos(t * 0.8f + 1.2f),
                cy = 0.16f + 0.13f * sin(t * 0.9f),
                radius = 0.46f + 0.03f * cos(t * 0.7f),
                color = Color(0xFF35C9FF),
                alpha = baseAlpha * 0.72f,
            )
            blob(
                cx = 0.62f + 0.16f * sin(t * 0.7f + 2.4f),
                cy = 0.78f + 0.10f * cos(t * 0.8f + 0.5f),
                radius = 0.52f + 0.04f * sin(t * 0.6f),
                color = Color(0xFF8B6CFF),
                alpha = baseAlpha * 0.78f,
            )
            blob(
                cx = 0.08f + 0.10f * cos(t * 1.1f + 1.8f),
                cy = 0.84f + 0.08f * sin(t * 0.75f),
                radius = 0.40f + 0.02f * sin(t * 1.2f),
                color = Color(0xFFFF6FB5),
                alpha = baseAlpha * 0.62f,
            )
            // 顶角冷光，模拟 HyperOS 玻璃盖在流动层上的高光。
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (dark) 0.10f else 0.42f),
                        Color.Transparent,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w * 0.7f, h * 0.7f),
                ),
            )
        }

        // 底部收口到页面底色：流动层不能和下面的 GlassCard 之间出现硬边。
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(104.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            surface.copy(alpha = 0.55f),
                            surface.copy(alpha = 0.92f),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .shadow(12.dp, RoundedCornerShape(24.dp), clip = false)
                    .background(Color.White, RoundedCornerShape(24.dp))
                    .border(
                        width = 1.dp,
                        color = colorScheme.onSurface.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(24.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_directions_run),
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(64.dp),
                )
            }
            Text(
                text = "GhostRun",
                color = textColor,
                fontSize = 35.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 14.dp, bottom = 5.dp),
            )
            Text(
                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                color = textColor.copy(alpha = 0.66f),
                fontSize = 14.sp,
            )
        }
    }
}

/**
 * 关于页：HyperOS 3/4 形态。
 *
 * 顶部是 `HyperOsAboutFlowHero` 流动背景卡（App 图标 + 应用名 + 版本号，随页面滚动）；
 * 下面是 GlassCard + ArrowPreference 分组，而不是设置主页那种「图标 + 副标题 + 自绘 chevron」。
 */
@Composable
private fun AboutScreen() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    fun openAppInfo() {
        context.startActivity(
            Intent(
                AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.packageName),
            )
        )
    }

    HyperOsAboutFlowHero()

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        ArrowPreference(
            title = "项目源码",
            summary = "查看 GitHub 仓库、提交记录与更新",
            endActions = { AboutEndText("GitHub") },
            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun") },
        )
        ArrowPreference(
            title = "问题反馈",
            summary = "提交 Issue 或查看已知问题",
            endActions = { AboutEndText("Issues") },
            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun/issues") },
        )
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        ArrowPreference(
            title = "应用信息",
            summary = "在系统设置中查看权限与存储占用",
            onClick = { openAppInfo() },
        )
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        ArrowPreference(
            title = "开源许可",
            summary = "GhostRun 以 GPL-3.0 许可发布",
            endActions = { AboutEndText("GPL-3.0") },
            onClick = { uriHandler.openUri("https://www.gnu.org/licenses/gpl-3.0.html") },
        )
        ArrowPreference(
            title = "LSPosed 框架",
            summary = "运行环境注入所依赖的开源框架",
            endActions = { AboutEndText("GitHub") },
            onClick = { uriHandler.openUri("https://github.com/LSPosed/LSPosed") },
        )
    }
}

@Composable
private fun AboutEndText(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
    )
}

/**
 * 分类子页外壳：只有内容本体。
 *
 * 返回键与分类标题都在 Scaffold 的 [SmallTopAppBar] 里（`onBack` = 退回设置主页），
 * 页面里再画一遍会出现两条标题，也会让「手势返回」和「点返回」出现两个视觉层级。
 */
@Composable
private fun SettingsSubPage(
    topPadding: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .miuixScrollEndHaptic()
            .miuixPageVerticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = topPadding + 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        content()
    }
}

/** 分类列表行：前置 icon + 标题 + 副说明 + 右侧 chevron，全部交给 [BasicComponent]。 */
@Composable
private fun SettingsCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        summary = subtitle,
        modifier = modifier,
        onClick = onClick,
        startAction = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        },
        endActions = {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

// ---------------------------------------------------------------------------
// 分类 1：配速
// ---------------------------------------------------------------------------

@Composable
private fun PacingSection(
    config: SimulationConfig,
    lastEnabledMaxSpeedMps: Float,
    onConfigChange: (SimulationConfig) -> Unit,
) {
    val speedLimitEnabled = config.hasMaxSpeed()
    val isInfiniteLoop = SettingsMath.isInfiniteLoop(config.loopCount)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            SettingsSwitchRow(
                title = "启用全局速度上限",
                subtitle = if (speedLimitEnabled) {
                    "开启后限制最高速度，防止跑太快触发异常检测"
                } else {
                    "已关闭限速，模拟页速度滑条最高可调至 ${fmt(SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS, 1, " m/s")}"
                },
                checked = speedLimitEnabled,
                onCheckedChange = { enabled ->
                    onConfigChange(
                        config.copy(maxSpeedMps = SettingsMath.maxSpeedForSwitch(enabled, lastEnabledMaxSpeedMps.toDouble())),
                    )
                },
            )

            if (speedLimitEnabled) {
                SettingsSliderItem(
                    label = "速度上限",
                    valueText = "${fmt(config.maxSpeedMps, 1, " m/s")} (${fmt(config.maxSpeedMps * 3.6, 1, " km/h")})",
                    fraction = SettingsMath.maxSpeedFraction(config.maxSpeedMps),
                    onFractionChange = { f ->
                        onConfigChange(config.copy(maxSpeedMps = SettingsMath.maxSpeedFromFraction(f)))
                    },
                )
            }


            SettingsPickerRow(
                title = "默认配速模式",
                selectedLabel = if (config.pacingMode == PacingMode.CADENCE) "步频优先" else "速度优先",
                subtitle = "计算规则：速度 = 步频 ÷ 60 × 步幅，当前约 ${fmt(config.speedForCadence(config.baseCadenceSpm), 2, " m/s")}",
                options = listOf(
                    "步频优先" to "按基准步频与步幅推导速度",
                    "速度优先" to "按目标速度反推所需步频",
                ),
                onSelect = { idx ->
                    val mode = if (idx == 0) PacingMode.CADENCE else PacingMode.SPEED
                    onConfigChange(config.copy(pacingMode = mode))
                },
            )


            SettingsSliderItem(
                label = "基准步频",
                valueText = "${config.baseCadenceSpm.roundToInt()} 步/分",
                fraction = SettingsMath.cadenceFraction(config.baseCadenceSpm),
                onFractionChange = { f ->
                    onConfigChange(config.copy(baseCadenceSpm = SettingsMath.cadenceFromFraction(f)))
                },
            )


            SettingsSliderItem(
                label = "默认步幅",
                valueText = fmt(config.strideMeters, 2, " m"),
                fraction = SettingsMath.strideFraction(config.strideMeters),
                onFractionChange = { f ->
                    onConfigChange(config.copy(strideMeters = SettingsMath.strideFromFraction(f)))
                },
            )


            SettingsSwitchRow(
                title = "无限跑模式",
                subtitle = "跑完当前路线后自动从起点继续，直到手动停止",
                checked = isInfiniteLoop,
                onCheckedChange = { infinite ->
                    onConfigChange(config.copy(loopCount = SettingsMath.loopCountForSwitch(infinite)))
                },
            )

            if (!isInfiniteLoop) {
                SettingsSliderItem(
                    label = "默认圈数",
                    valueText = "${config.loopCount} 圈",
                    fraction = SettingsMath.loopFraction(config.loopCount),
                    onFractionChange = { f ->
                        onConfigChange(config.copy(loopCount = SettingsMath.loopFromFraction(f)))
                    },
                )
            }

            SettingsSwitchRow(
                title = "弯道与起停减速",
                subtitle = "过弯按曲率自动减速并平滑起步/终点，关闭则全程严格按设定配速",
                checked = config.speedProfileEnabled,
                onCheckedChange = { enabled ->
                    onConfigChange(config.copy(speedProfileEnabled = enabled))
                },
            )

            if (config.speedProfileEnabled) {
                SettingsSwitchRow(
                    title = "直道均速补偿",
                    subtitle = "在直道略微提速，使多弯道路线全圈平均速度与步频接近设定值",
                    checked = config.speedProfileCompensate,
                    onCheckedChange = { comp ->
                        onConfigChange(config.copy(speedProfileCompensate = comp))
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 分类 2：心率
// ---------------------------------------------------------------------------

@Composable
private fun HeartRateSection(
    config: SimulationConfig,
    heartRateStrategy: HeartRateStrategy,
    onConfigChange: (SimulationConfig) -> Unit,
    onHeartRateStrategyChange: (HeartRateStrategy) -> Unit,
) {
    val hrParams = config.heartRateProfile.toParams(config.heartRateJitterScale)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            SettingsPickerRow(
                title = "体质预设",
                selectedLabel = if (config.heartRateProfile == HeartRateProfile.STANDARD) "一般体质" else "体质较差",
                subtitle = "静息心率 ${hrParams.restingHrBpm.roundToInt()} · 跑步稳态约 ${hrParams.baseSteadyHrBpm.roundToInt()} 次/分（自动模拟爬升、恢复与疲劳微升）",
                options = listOf(
                    "一般体质" to "健康青年/大学生，中等有氧基础",
                    "体质较差" to "静息心率偏高、恢复更慢、漂移更早",
                ),
                onSelect = { idx ->
                    val profile = if (idx == 0) HeartRateProfile.STANDARD else HeartRateProfile.LOW_FITNESS
                    onConfigChange(config.copy(heartRateProfile = profile))
                },
            )


            val strategySummary = when (heartRateStrategy) {
                HeartRateStrategy.SMART_PROTECT -> "仅当手环/手表写入静止心率时，自动替换为跑步心率（推荐）。"
                HeartRateStrategy.FORCE_INJECT -> "即使没有佩戴手表/手环，也直接提供模拟跑步心率。"
                HeartRateStrategy.DISABLED -> "不向其他应用注入心率，仅在 GhostRun 界面内预览。"
            }
            SettingsPickerRow(
                title = "运动心率注入方式",
                selectedLabel = when (heartRateStrategy) {
                    HeartRateStrategy.SMART_PROTECT -> "智能替换"
                    HeartRateStrategy.FORCE_INJECT -> "强制注入"
                    HeartRateStrategy.DISABLED -> "关闭"
                },
                subtitle = strategySummary,
                options = listOf(
                    "智能替换" to "仅当手环/手表写入静止心率时，自动替换为跑步心率（推荐）",
                    "强制注入" to "即使没有佩戴手表/手环，也直接提供模拟跑步心率",
                    "关闭" to "不向其他应用注入心率，仅在 GhostRun 界面内预览",
                ),
                onSelect = { idx ->
                    val next = when (idx) {
                        0 -> HeartRateStrategy.SMART_PROTECT
                        1 -> HeartRateStrategy.FORCE_INJECT
                        else -> HeartRateStrategy.DISABLED
                    }
                    onHeartRateStrategyChange(next)
                },
            )


            SettingsSliderItem(
                label = "心率自然波动幅度",
                valueText = if (config.heartRateJitterScale <= 0.01) "关闭 (0.0x)" else fmt(config.heartRateJitterScale, 2, "x"),
                fraction = SettingsMath.heartRateJitterFraction(config.heartRateJitterScale),
                hint = "让心率随呼吸自然上下起伏，避免像一条死直线（0 为平稳输出，1.0 为默认）",
                onFractionChange = { f ->
                    onConfigChange(
                        config.copy(heartRateJitterScale = SettingsMath.heartRateJitterFromFraction(f)),
                    )
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 分类 3：GNSS 仿真噪声
// ---------------------------------------------------------------------------

@Composable
private fun GnssSection(
    config: SimulationConfig,
    onConfigChange: (SimulationConfig) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            SettingsSliderItem(
                label = "卫星数抖动",
                valueText = "${(config.gnssSatelliteJitterRatio * 100).roundToInt()}%",
                fraction = SettingsMath.satelliteJitterFraction(config.gnssSatelliteJitterRatio),
                onFractionChange = { f ->
                    onConfigChange(
                        config.copy(gnssSatelliteJitterRatio = SettingsMath.satelliteJitterFromFraction(f)),
                    )
                },
            )

            SettingsSliderItem(
                label = "轨迹横向抖动",
                valueText = fmt(config.pathJitterMeters, 1, " m"),
                fraction = SettingsMath.pathJitterFraction(config.pathJitterMeters),
                onFractionChange = { f ->
                    onConfigChange(config.copy(pathJitterMeters = SettingsMath.pathJitterFromFraction(f)))
                },
            )

            SettingsPickerRow(
                title = "横向抖动方向",
                selectedLabel = when (config.pathJitterSide) {
                    PathJitterSide.SYMMETRIC -> "双向"
                    PathJitterSide.LEFT -> "偏左"
                    PathJitterSide.RIGHT -> "偏右"
                },
                subtitle = "录制点位于跑道边缘时，可让它只向一侧偏移以贴近跑道面",
                options = listOf(
                    "双向" to "向路径两侧等概率偏移",
                    "偏左" to "只向路径左侧偏移",
                    "偏右" to "只向路径右侧偏移",
                ),
                onSelect = { idx ->
                    val side = when (idx) {
                        0 -> PathJitterSide.SYMMETRIC
                        1 -> PathJitterSide.LEFT
                        else -> PathJitterSide.RIGHT
                    }
                    onConfigChange(config.copy(pathJitterSide = side))
                },
            )

            SettingsSliderItem(
                label = "海拔抖动",
                valueText = fmt(config.altitudeJitterMeters, 1, " m"),
                fraction = SettingsMath.altitudeJitterFraction(config.altitudeJitterMeters),
                onFractionChange = { f ->
                    onConfigChange(
                        config.copy(altitudeJitterMeters = SettingsMath.altitudeJitterFromFraction(f)),
                    )
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 分类 4：反检测（WiFi）
// ---------------------------------------------------------------------------

@Composable
private fun WifiSection(
    wifiBlockMode: WifiBlockMode,
    onWifiBlockModeChange: (WifiBlockMode) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            SettingsPickerRow(
                title = "模拟时 WiFi",
                selectedLabel = when (wifiBlockMode) {
                    WifiBlockMode.OFF -> "不处理"
                    WifiBlockMode.SYSTEM_OFF -> "系统关闭WiFi"
                    WifiBlockMode.HOOK_TARGET -> "仅对目标App隐藏"
                },
                subtitle = "部分运动 App 会检测是否连着 WiFi 来判断是否真在户外。系统关闭最稳（需 Root，会断整机 WiFi）；仅隐藏只对目标 App 伪装断开（实验功能）",
                options = listOf(
                    "不处理" to "保持系统 WiFi 原样，不做任何干预",
                    "系统关闭WiFi" to "需 root，影响整机，但最稳",
                    "仅对目标App隐藏" to "为目标App伪装 WiFi 断开（实验）",
                ),
                onSelect = { idx ->
                    onWifiBlockModeChange(
                        when (idx) {
                            0 -> WifiBlockMode.OFF
                            1 -> WifiBlockMode.SYSTEM_OFF
                            else -> WifiBlockMode.HOOK_TARGET
                        }
                    )
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 分类 9：通知
// ---------------------------------------------------------------------------

/**
 * 通知样式：实况通知 / 小米超级岛二选一。
 *
 * 两条通知不能同时开：实况通知由系统画卡片，超级岛走小米模板；同时发会出现两张岛卡片。
 * 这里只决定「发哪一张」，系统不支持时两边都会退回普通常驻通知。
 */
@Composable
private fun NotificationSection(
    notificationStyle: NotificationStyle,
    onNotificationStyleChange: (NotificationStyle) -> Unit,
) {
    val context = LocalContext.current
    val isColorOs = remember { ColorOsSettings.isColorOs() }
    var liveStatus by remember { mutableStateOf(LiveUpdate.status(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        liveStatus = LiveUpdate.status(context)
    }
    val statusText = when (liveStatus) {
        LiveUpdate.Status.GRANTED -> "已开启"
        LiveUpdate.Status.DENIED -> "去开启"
        LiveUpdate.Status.UNSUPPORTED -> "需 Android 16+"
    }
    val statusSummary = when (liveStatus) {
        LiveUpdate.Status.GRANTED -> if (isColorOs) {
            "系统已允许：模拟与录制时将自动以流体云胶囊与卡片展示"
        } else {
            "系统已允许：模拟与录制时将展示原生实况通知"
        }
        LiveUpdate.Status.DENIED -> if (isColorOs) {
            "请在系统通知设置中允许「流体云 / 实时活动」，否则仅显示普通通知"
        } else {
            "请在系统通知设置中允许「实时更新 / 实况通知」，否则仅显示普通通知"
        }
        LiveUpdate.Status.UNSUPPORTED -> "当前系统低于 Android 16（API 36），暂不支持原生实况与 ColorOS 16+ 开放流体云"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsPickerRow(
                title = "通知样式",
                selectedLabel = when (notificationStyle) {
                    NotificationStyle.LIVE_UPDATE -> "实况通知"
                    NotificationStyle.HYPER_ISLAND -> "小米超级岛"
                },
                subtitle = "二选一：同一时间只发一种岛卡片，避免两张卡片互相打架",
                options = listOf(
                    "实况通知" to "Android 16+ 原生实况卡片（适配 ColorOS 16+ 流体云 / 系统胶囊）",
                    "小米超级岛" to "HyperOS 3 焦点通知模板，可显示步频 / 步幅 / 速度 / 里程",
                ),
                onSelect = { idx ->
                    onNotificationStyleChange(
                        if (idx == 0) NotificationStyle.LIVE_UPDATE else NotificationStyle.HYPER_ISLAND,
                    )
                },
            )
            if (liveStatus != LiveUpdate.Status.UNSUPPORTED) {
                ArrowPreference(
                    title = if (isColorOs) "流体云 / 实况通知权限" else "实况通知权限",
                    summary = statusSummary,
                    endActions = { AboutEndText(statusText) },
                    onClick = { LiveUpdate.openSettings(context) },
                )
            } else {
                BasicComponent(
                    title = if (isColorOs) "流体云 / 实况通知权限" else "实况通知权限",
                    summary = statusSummary,
                    endActions = { AboutEndText(statusText) },
                )
            }
            BasicComponent(
                title = "说明",
                summary = "「实况通知」走 Android 16 原生 Live Updates 通道，ColorOS 16+ 会自动渲染为流体云胶囊与卡片；" +
                    "「小米超级岛」走 miui.focus.param 模板，指标更全，但需要 HyperOS 3+ 与焦点通知权限。" +
                    "系统不支持或未授权时都退回普通常驻通知，不影响模拟与计步。",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 分类 8：应用隐身
// ---------------------------------------------------------------------------

/**
 * 应用隐身：最近任务是否留卡片。
 *
 * 最近任务隐藏是 Activity 级的 `setExcludeFromRecents`（见 MainActivity），不需要额外权限；
 * 通知栏、前台服务、模拟定位与计步都不受影响。
 */
@Composable
private fun StealthSection(
    hideInRecents: Boolean,
    onHideInRecentsChange: (Boolean) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            SettingsSwitchRow(
                title = "最近任务不显示",
                subtitle = "多任务界面里看不到本应用；需要时从桌面图标重新打开",
                checked = hideInRecents,
                onCheckedChange = onHideInRecentsChange,
            )
            BasicComponent(
                title = "说明",
                summary = "只隐藏「最近任务」里的卡片：通知栏、模拟定位与计步都不受影响；" +
                    "部分 ROM 的最近任务缓存需 1~2 秒才刷新。",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 分类 4：反检测（WiFi / 基站 / 出口 IP）
// ---------------------------------------------------------------------------

@Composable
private fun AntiDetectionSection(
    wifiBlockMode: WifiBlockMode,
    onWifiBlockModeChange: (WifiBlockMode) -> Unit,
) {
    val context = LocalContext.current
    var envMode by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).envSpoofMode) }
    var envCaptureNote by remember { mutableStateOf("采集当前周边 Wi-Fi 与基站，供回放模式使用") }
    var ipNote by remember { mutableStateOf("点击手动检查当前公网 IP 所在城市") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WifiSection(wifiBlockMode = wifiBlockMode, onWifiBlockModeChange = onWifiBlockModeChange)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsPickerRow(
                    title = "Wi-Fi / 基站环境伪装",
                    selectedLabel = when (envMode) {
                        com.ghostrun.app.data.EnvSpoofMode.OFF -> "关闭"
                        com.ghostrun.app.data.EnvSpoofMode.BLIND -> "清空致盲"
                        com.ghostrun.app.data.EnvSpoofMode.PLAYBACK -> "真实快照回放"
                    },
                    subtitle = "目标 App 扫描周边 Wi-Fi / 基站时看到的内容：清空致盲不返回任何结果，" +
                        "快照回放用「一键采集」到的真实环境原样喂过去",
                    options = listOf(
                        "关闭" to "透传真实扫描结果",
                        "清空致盲" to "让目标 App 看不到任何周边 Wi-Fi / 基站",
                        "真实快照回放" to "把采集到的真实环境原样喂给目标 App",
                    ),
                    onSelect = { idx ->
                        val next = when (idx) {
                            0 -> com.ghostrun.app.data.EnvSpoofMode.OFF
                            1 -> com.ghostrun.app.data.EnvSpoofMode.BLIND
                            else -> com.ghostrun.app.data.EnvSpoofMode.PLAYBACK
                        }
                        envMode = next
                        com.ghostrun.app.data.SettingsStore(context).envSpoofMode = next
                    },
                )
                BasicComponent(
                    title = "一键采集当前环境",
                    summary = envCaptureNote,
                    onClick = {
                        val snap = com.ghostrun.app.data.EnvSnapshotStore.captureCurrentEnvironment(context)
                        envCaptureNote = if (snap == null) {
                            "采集失败：请先授予定位权限"
                        } else {
                            "已采集 Wi-Fi ${snap.wifis.size} 个、基站 ${snap.cells.size} 个"
                        }
                    },
                )
                BasicComponent(
                    title = "出口 IP 一致性检查",
                    summary = ipNote,
                    onClick = {
                        ipNote = "正在查询公网 IP…"
                        com.ghostrun.app.data.ExitIpChecker.check(null) { res, err ->
                            ipNote = if (res != null) {
                                "${res.ip} · ${res.city}" + (res.warning?.let { "（$it）" } ?: "")
                            } else {
                                err ?: "查询失败"
                            }
                        }
                    },
                )
            }
        }
        Text(
            text = "环境伪装由 Xposed 在目标进程内生效：清空致盲让扫描结果为空，" +
                "快照回放把采集到的周边 Wi-Fi / 基站原样喂给目标 App；" +
                "出口 IP 只做一致性检查，不改变网络出口。",
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 13：注入与自动化
// ---------------------------------------------------------------------------

@Composable
private fun InjectionSection() {
    val context = LocalContext.current
    var directLoc by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).directLocationInjection) }
    var extCtrl by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).externalControlEnabled) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsSwitchRow(
                    title = "Xposed 直注定位",
                    subtitle = "目标进程内直接接管定位与国内地图 SDK，降低对模拟位置权限的依赖",
                    checked = directLoc,
                    onCheckedChange = {
                        directLoc = it
                        com.ghostrun.app.data.SettingsStore(context).directLocationInjection = it
                    },
                )
                SettingsSwitchRow(
                    title = "外部广播控制",
                    subtitle = "允许通过 ADB / Tasker 广播启停模拟（默认关闭）",
                    checked = extCtrl,
                    onCheckedChange = {
                        extCtrl = it
                        com.ghostrun.app.data.SettingsStore(context).externalControlEnabled = it
                    },
                )
            }
        }
        Text(
            text = "Xposed 直注需要先在 LSPosed 里启用 GhostRun 模块并勾选目标应用；" +
                "外部广播控制面向 ADB / Tasker 自动化，默认关闭。",
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 14：性能与悬浮球
// ---------------------------------------------------------------------------

@Composable
private fun PerformanceSection() {
    val context = LocalContext.current
    var lowPerformance by remember { mutableStateOf(PerformanceMode.enabled) }
    var floatingBall by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).floatingBall) }
    val overlayGranted = AndroidSettings.canDrawOverlays(context)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsSwitchRow(
                    title = "低性能模式",
                    subtitle = "实时毛玻璃、地图 30Hz、纯色面板；老机与长距离更省电，不影响模拟精度",
                    checked = lowPerformance,
                    onCheckedChange = {
                        lowPerformance = it
                        PerformanceMode.set(context, it)
                    },
                )
                SettingsSwitchRow(
                    title = "悬浮控制球",
                    subtitle = if (overlayGranted) {
                        "模拟时停在其他 App 上也能暂停/停止；拖动可换位置，长按停止"
                    } else {
                        "需要「显示在其他应用上层」权限；打开开关后会跳到系统授权页"
                    },
                    checked = floatingBall,
                    onCheckedChange = { value ->
                        floatingBall = value
                        com.ghostrun.app.data.SettingsStore(context).floatingBall = value
                        if (value && !overlayGranted) {
                            com.ghostrun.app.service.FloatingBallService.requestOverlayPermission(context)
                        } else {
                            com.ghostrun.app.service.FloatingBallService.refresh(context)
                        }
                    },
                )
            }
        }
        Text(
            text = "低性能模式只影响界面渲染与地图刷新率，不影响模拟精度；" +
                "悬浮球需要「显示在其他应用上层」权限。",
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 5：外观
// ---------------------------------------------------------------------------

@Composable
private fun AppearanceSection(
    themeMode: AppThemeMode,
    uiTheme: AppUiTheme,
    uiScale: Float,
    fontScale: Float,
    monetEnabled: Boolean,
    keyColor: Int,
    paletteStyle: String,
    colorSpec: String,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onUiThemeChange: (AppUiTheme) -> Unit,
    onUiScaleChange: (Float) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onMonetChange: (Boolean) -> Unit,
    onKeyColorChange: (Int) -> Unit,
    onPaletteStyleChange: (String) -> Unit,
    onColorSpecChange: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            SettingsPickerRow(
                title = "界面风格",
                selectedLabel = when (uiTheme) {
                    AppUiTheme.MIUIX -> "Miuix"
                    AppUiTheme.MD3E -> "MD3E"
                    AppUiTheme.COUI -> "COUI"
                },
                subtitle = "切换后立即生效，偏好会保留到下次启动",
                options = listOf(
                    "Miuix" to "完整 Miuix 界面（默认）",
                    "MD3E" to "Material 3 表达性界面",
                    "COUI" to "ColorOS 17 风格界面（COUI-Kit）",
                ),
                onSelect = { idx ->
                    onUiThemeChange(
                        when (idx) {
                            0 -> AppUiTheme.MIUIX
                            1 -> AppUiTheme.MD3E
                            else -> AppUiTheme.COUI
                        },
                    )
                },
            )

            SettingsPickerRow(
                title = "显示大小",
                selectedLabel = DisplayScale.display(uiScale),
                subtitle = "应用内缩放，不改系统 DPI；小屏或系统字号偏大时调小一档",
                options = DisplayScale.presets.map { preset ->
                    DisplayScale.display(preset.value) to when (preset.label) {
                        "小" -> "0.85×：一屏放更多内容，适合小屏"
                        "标准" -> "1.0×：跟随系统默认"
                        "大" -> "1.15×：控件与文字整体放大"
                        else -> "1.30×：最大档，适合远看"
                    }
                },
                onSelect = { idx -> onUiScaleChange(DisplayScale.valueAt(idx)) },
            )

            SettingsPickerRow(
                title = "字体大小",
                selectedLabel = DisplayScale.display(fontScale),
                subtitle = "在显示大小与系统字号之上再调文字；只影响文字，不放大控件",
                options = DisplayScale.presets.map { preset ->
                    DisplayScale.display(preset.value) to "文字 ${preset.value}×"
                },
                onSelect = { idx -> onFontScaleChange(DisplayScale.valueAt(idx)) },
            )

            ThemeModeSection(
                themeMode = themeMode,
                monetEnabled = monetEnabled,
                keyColor = keyColor,
                paletteStyle = paletteStyle,
                colorSpec = colorSpec,
                onThemeModeChange = onThemeModeChange,
            )

            SettingsSwitchRow(
                title = "随壁纸自动换色",
                subtitle = "跟随系统壁纸颜色；关闭且未选主题色时使用 Miuix 官方色板",
                checked = monetEnabled,
                onCheckedChange = onMonetChange,
            )

            SettingsPickerRow(
                title = "主题色",
                selectedLabel = keyColorOptionLabel(keyColor),
                subtitle = "跟随壁纸，或指定一个种子色",
                options = keyColorOptions(),
                onSelect = { idx ->
                    onKeyColorChange(if (idx == 0) 0 else keyColorArgbAt(idx - 1))
                },
            )

            SettingsPickerRow(
                title = "配色风格",
                selectedLabel = paletteStyle,
                subtitle = "调色算法；SPEC_2025 只支持前四种",
                options = ghostPaletteStyles.map { it.name to paletteStyleSummary(it) },
                onSelect = { idx -> onPaletteStyleChange(ghostPaletteStyles[idx].name) },
            )

            SettingsPickerRow(
                title = "色彩标准",
                selectedLabel = colorSpec,
                subtitle = "Material 3 取色规范；2025 更细腻",
                options = ghostColorSpecs.map { spec ->
                    spec.name to if (spec.name.endsWith("2021")) "2021 规范：经典 Material 3 取色" else "2025 规范：更细腻的色调映射"
                },
                onSelect = { idx -> onColorSpecChange(ghostColorSpecs[idx].name) },
            )

            BasicComponent(
                title = "AMOLED 纯黑",
                summary = "Miuix 跟随官方 Dark 色板，不提供纯黑；需要纯黑请切到 MD3E 主题。",
            )

            BasicComponent(
                title = "日志云端备份（规划中）",
                summary = "后续将支持将运行日志自动备份到网盘（WebDAV）；当前版本暂未接入。",
            )
        }
    }
}

/**
 * 主题明暗选择：两张预览卡 + 「跟随系统」开关。
 *
 * 和 Miuix 官方 Gallery 的 Theme Settings 一致：用真实配色的缩略预览选浅色/深色，
 * 比下拉列表直观；跟随系统打开时两张卡置灰，明暗交给系统。
 */
@Composable
private fun ThemeModeSection(
    themeMode: AppThemeMode,
    monetEnabled: Boolean,
    keyColor: Int,
    paletteStyle: String,
    colorSpec: String,
    onThemeModeChange: (AppThemeMode) -> Unit,
) {
    val followSystem = themeMode == AppThemeMode.SYSTEM
    // Miuix 页面没有 AMOLED 预览卡：AMOLED 归到深色，实际仍用官方 Dark 色板。
    val manualMode = if (themeMode == AppThemeMode.DARK || themeMode == AppThemeMode.AMOLED) {
        AppThemeMode.DARK
    } else {
        AppThemeMode.LIGHT
    }

    // 预览必须用「Miuix 里面那套」真配色：没开取色时是 Miuix 官方 Light / Dark；
    // 开了 Monet 或选了主题色就换成 MonetLight / MonetDark，和实际选中后的页面一致。
    val paletteActive = monetEnabled || keyColor != 0
    val previewStyle = remember(paletteStyle) {
        runCatching { ThemePaletteStyle.valueOf(paletteStyle) }
            .getOrDefault(ThemePaletteStyle.TonalSpot)
    }
    val previewSpec = remember(colorSpec) {
        if (colorSpec.endsWith("2021")) ThemeColorSpec.Spec2021 else ThemeColorSpec.Spec2025
    }
    val lightMode = if (paletteActive) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
    val darkMode = if (paletteActive) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
    val previewKeyColor = if (keyColor != 0) Color(keyColor) else null
    val lightColors = remember(lightMode, previewKeyColor, previewStyle, previewSpec) {
        ThemeController(
            colorSchemeMode = lightMode,
            keyColor = previewKeyColor,
            paletteStyle = previewStyle,
            colorSpec = previewSpec,
        )
    }.currentColors()
    val darkColors = remember(darkMode, previewKeyColor, previewStyle, previewSpec) {
        ThemeController(
            colorSchemeMode = darkMode,
            keyColor = previewKeyColor,
            paletteStyle = previewStyle,
            colorSpec = previewSpec,
        )
    }.currentColors()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ThemePreviewCard(
            label = "浅色",
            colors = lightColors,
            selected = !followSystem && manualMode == AppThemeMode.LIGHT,
            enabled = !followSystem,
            modifier = Modifier.weight(1f),
            onClick = { onThemeModeChange(AppThemeMode.LIGHT) },
        )
        ThemePreviewCard(
            label = "深色",
            colors = darkColors,
            selected = !followSystem && manualMode == AppThemeMode.DARK,
            enabled = !followSystem,
            modifier = Modifier.weight(1f),
            onClick = { onThemeModeChange(AppThemeMode.DARK) },
        )
    }

    BasicComponent(
        title = "跟随系统",
        summary = "随系统深色模式自动切换",
        onClick = {
            onThemeModeChange(if (followSystem) manualMode else AppThemeMode.SYSTEM)
        },
        endActions = {
            Switch(
                checked = followSystem,
                onCheckedChange = { on ->
                    onThemeModeChange(if (on) AppThemeMode.SYSTEM else manualMode)
                },
            )
        },
    )
}

/** 单张主题预览卡：缩略页面 + 选中描边 + 底部文案。 */
@Composable
private fun ThemePreviewCard(
    label: String,
    colors: Colors,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(GhostShapes.card)
    // 直接用对应 Miuix 配色的层级色，浅色 / 深色预览不再写死 iOS 灰。
    val pageBg = colors.background
    val blockBg = colors.surfaceContainer
    val lineColor = colors.surfaceContainerHigh
    val accent = MiuixTheme.colorScheme.primary

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(shape)
                .background(pageBg)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) {
                        accent
                    } else {
                        MiuixTheme.colorScheme.outline.copy(alpha = 0.35f)
                    },
                    shape = shape,
                )
                .alpha(if (enabled) 1f else 0.55f)
                .clickable(enabled = enabled, onClick = onClick),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.onSurface.copy(alpha = 0.82f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(blockBg),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(24.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(blockBg),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(24.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(lineColor),
                    )
                }
            }
        }
        Text(
            text = label,
            color = if (selected) accent else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

// ---------------------------------------------------------------------------
// 通用控件
// ---------------------------------------------------------------------------

/**
 * 单选选择器行：使用 `miuix-glass` 的 [GlassDropdownPreference]，
 * 弹层由根 Scaffold 以 OS4 玻璃浮层渲染，和底栏 / 弹窗共用同一份 backdrop。
 */
@Composable
private fun SettingsPickerRow(
    title: String,
    selectedLabel: String,
    subtitle: String,
    options: List<Pair<String, String?>>,
    onSelect: (Int) -> Unit,
) {
    val items = options.map { it.first }
    if (items.isEmpty()) return
    val selectedIndex = options.indexOfFirst { it.first == selectedLabel }
        .let { if (it in items.indices) it else 0 }
    GlassDropdownPreference(
        items = items,
        selectedIndex = selectedIndex,
        title = title,
        summary = subtitle,
        // 下拉浮层位于页面 layerBackdrop 内，采样同一内容会递归；由玻璃材质自己绘制。
        backdrop = null,
        onSelectedIndexChange = onSelect,
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SwitchPreference(
        checked = checked,
        onCheckedChange = onCheckedChange,
        title = title,
        summary = subtitle,
    )
}

@Composable
private fun SettingsSliderItem(
    label: String,
    valueText: String,
    fraction: Double,
    hint: String? = null,
    onFractionChange: (Double) -> Unit,
) {
    SliderPreference(
        value = fraction.toFloat().coerceIn(0f, 1f),
        onValueChange = { onFractionChange(it.toDouble()) },
        title = label,
        summary = hint,
        valueText = valueText,
    )
}

// 主题设置的小工具：主题色下拉与配色风格说明。
private fun keyColorOptions(): List<Pair<String, String?>> =
    listOf("自动" to "跟随壁纸或使用官方默认色板") +
        ghostKeyColorOptions.map { it.label to "以这个颜色为种子重新生成整套色板" }

private fun keyColorOptionLabel(argb: Int): String =
    ghostKeyColorOptions.firstOrNull { it.argb == argb }?.label ?: "自动"

private fun keyColorArgbAt(index: Int): Int = ghostKeyColorOptions[index].argb

private fun paletteStyleSummary(style: com.ghostrun.app.ui.theme.GhostPaletteStyle): String = when (style) {
    com.ghostrun.app.ui.theme.GhostPaletteStyle.TonalSpot -> "默认：平静、低饱和的色调"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.Neutral -> "近乎黑白灰，只保留一点色相"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.Vibrant -> "强调色最鲜艳，高对比"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.Expressive -> "跳跃的玩色方案，源色相不会直接出现"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.Rainbow -> "彩虹式多彩，多种色相同时出现"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.FruitSalad -> "相邻色相组合的水果沙拉"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.Monochrome -> "纯黑白灰"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.Fidelity -> "高亮卡片底色跟随主色"
    com.ghostrun.app.ui.theme.GhostPaletteStyle.Content -> "按内容图片取色（无图片时退回源色）"
    else -> "Material You 扩展配色"
}

private fun fmt(value: Double, decimals: Int, suffix: String): String =
    String.format(Locale.US, "%.${decimals}f%s", value, suffix)
