package com.ghostrun.app.ui.coui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.ui.PerformanceMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.R
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.NotificationStyle
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.home.ColorOsSettings
import com.ghostrun.app.service.LiveUpdate
import com.ghostrun.app.ui.scope.ScopePresets
import com.ghostrun.app.ui.scope.rememberScopeEditorState
import com.ghostrun.app.ui.scope.scopePackageError
import com.ghostrun.app.ui.scope.toastOnMain
import com.ghostrun.app.ui.settings.PairingState
import com.ghostrun.app.ui.settings.rememberPairingGate
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.app.ui.common.DeveloperAvatar
import com.ghostrun.app.ui.common.DisplayScale
import com.ghostrun.app.ui.common.GhostRunLegal
import com.ghostrun.app.ui.common.LegalBlock
import com.ghostrun.app.ui.common.LegalDocument
import com.ghostrun.app.ui.common.ghostRunDevelopers
import com.ghostrun.app.ui.common.UpdateCheckPhase
import com.ghostrun.app.ui.common.UpdateCheckState
import com.ghostrun.app.ui.common.rememberUpdateCheckState
import com.ghostrun.app.ui.common.updateCheckCopy
import com.ghostrun.app.ui.import.CouiAmapKeyDialog
import com.ghostrun.app.ui.import.amapKeyStatus
import com.ghostrun.app.ui.import.amapSecurityStatus
import com.ghostrun.app.ui.map.AmapRuntimeConfig
import com.ghostrun.app.xposed.XposedManager
import com.ghostrun.core.sim.HeartRateProfile
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * COUI 设置页：LargeTopAppBar 的「设置」+ 官方 Group / Item 分类列表。
 *
 * 一级页只有分类入口，具体开关在二级页；三级结构由 `TopAppBar` 的返回按钮承接，
 * 版式、卡片圆角、行高、按压反馈不再自己维护。
 */
internal const val COUI_SETTINGS_STAGE_PACING = 1
internal const val COUI_SETTINGS_STAGE_HEART_RATE = 2
internal const val COUI_SETTINGS_STAGE_GNSS = 3
internal const val COUI_SETTINGS_STAGE_WIFI = 4
internal const val COUI_SETTINGS_STAGE_APPEARANCE = 5
internal const val COUI_SETTINGS_STAGE_ABOUT = 6
internal const val COUI_SETTINGS_STAGE_SCOPE = 7
internal const val COUI_SETTINGS_STAGE_STEALTH = 8
internal const val COUI_SETTINGS_STAGE_NOTIFICATION = 9
internal const val COUI_SETTINGS_STAGE_AMAP = 10
internal const val COUI_SETTINGS_STAGE_BACKUP = 11
internal const val COUI_SETTINGS_STAGE_PAIRING = 16
internal const val COUI_SETTINGS_STAGE_INJECTION = 17
internal const val COUI_SETTINGS_STAGE_PERFORMANCE = 18

/**
 * 关于页的四份法律文档（12–15），顺序与 [com.ghostrun.app.ui.common.GhostRunLegal.documents] 一致。
 * 返回时回到「关于」而不是设置首页。
 */
internal const val COUI_SETTINGS_STAGE_LEGAL_TERMS = 12
internal const val COUI_SETTINGS_STAGE_LEGAL_DISCLAIMER = 13
internal const val COUI_SETTINGS_STAGE_LEGAL_PRIVACY = 14
internal const val COUI_SETTINGS_STAGE_LEGAL_LICENSE = 15
internal val COUI_LEGAL_DOC_STAGES = COUI_SETTINGS_STAGE_LEGAL_TERMS..COUI_SETTINGS_STAGE_LEGAL_LICENSE

@Composable
internal fun CouiSettingsScreen(
    state: SettingsState,
    actions: SettingsActions,
    stage: Int,
    onStageChange: (Int) -> Unit,
    scrollState: ScrollState = rememberScrollState(),
) {
    when (stage) {
        COUI_SETTINGS_STAGE_PACING -> CouiSettingsSubPage("配速", onBack = { onStageChange(0) }) {
            CouiPacingSection(state, actions)
        }

        COUI_SETTINGS_STAGE_HEART_RATE -> CouiSettingsSubPage("心率", onBack = { onStageChange(0) }) {
            CouiHeartRateSection(state, actions)
        }

        COUI_SETTINGS_STAGE_GNSS -> CouiSettingsSubPage("定位信号拟真", onBack = { onStageChange(0) }) {
            CouiGnssSection(state, actions)
        }

        COUI_SETTINGS_STAGE_WIFI -> CouiSettingsSubPage("反检测", onBack = { onStageChange(0) }) {
            CouiAntiDetectionSection(state, actions)
        }

        COUI_SETTINGS_STAGE_APPEARANCE -> CouiSettingsSubPage("外观", onBack = { onStageChange(0) }) {
            CouiAppearanceSection(state, actions)
        }

        COUI_SETTINGS_STAGE_ABOUT -> CouiSettingsSubPage(
            title = "关于",
            onBack = { onStageChange(0) },
            showFooterNote = false,
        ) {
            CouiAboutSection(onOpenDoc = { docId -> onStageChange(couiLegalStage(docId)) })
        }

        COUI_SETTINGS_STAGE_SCOPE -> CouiSettingsSubPage("目标应用管理", onBack = { onStageChange(0) }) {
            CouiScopeSection()
        }

        COUI_SETTINGS_STAGE_STEALTH -> CouiSettingsSubPage("应用隐身", onBack = { onStageChange(0) }) {
            CouiStealthSection(state, actions)
        }

        COUI_SETTINGS_STAGE_INJECTION -> CouiSettingsSubPage("注入与自动化", onBack = { onStageChange(0) }) {
            CouiInjectionSection()
        }

        COUI_SETTINGS_STAGE_PERFORMANCE -> CouiSettingsSubPage("性能与悬浮球", onBack = { onStageChange(0) }) {
            CouiPerformanceSection()
        }

        COUI_SETTINGS_STAGE_NOTIFICATION -> CouiSettingsSubPage("通知", onBack = { onStageChange(0) }) {
            CouiNotificationSection(state, actions)
        }

        COUI_SETTINGS_STAGE_AMAP -> CouiSettingsSubPage("地图与高德 Key", onBack = { onStageChange(0) }) {
            CouiAmapKeySection()
        }

        COUI_SETTINGS_STAGE_BACKUP -> CouiSettingsSubPage("备份与恢复", onBack = { onStageChange(0) }) {
            CouiBackupSection(actions)
        }

        COUI_SETTINGS_STAGE_PAIRING -> CouiSettingsSubPage("与电脑连接", onBack = { onStageChange(0) }) {
            CouiPairingSection(onLibraryChanged = actions.onReloadFromPreferences)
        }

        in COUI_LEGAL_DOC_STAGES -> {
            val doc = couiLegalDoc(stage)
            if (doc != null) {
                CouiSettingsSubPage(
                    title = doc.title,
                    onBack = { onStageChange(COUI_SETTINGS_STAGE_ABOUT) },
                    showFooterNote = false,
                ) {
                    CouiLegalDocContent(doc)
                }
            }
        }

        else -> CouiSettingsHome(actions, onStageChange, scrollState)
    }
}

// ---------------------------------------------------------------- 一级页

@Composable
private fun CouiSettingsHome(
    actions: SettingsActions,
    onStageChange: (Int) -> Unit,
    scrollState: ScrollState,
) {
    CouiPageScaffold(title = "设置", large = true) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .couiVerticalScroll(scrollState)
                .padding(bottom = 112.dp),
        ) {
            Group(title = "模拟") {
                CouiCategoryRow("配速", "安全限速、默认配速模式、步频步幅与圈数", Icons.Filled.Speed) {
                    onStageChange(COUI_SETTINGS_STAGE_PACING)
                }
                Divider()
                CouiCategoryRow("心率", "体质预设、运动心率注入方式与自然波动", Icons.Filled.Favorite) {
                    onStageChange(COUI_SETTINGS_STAGE_HEART_RATE)
                }
                Divider()
                CouiCategoryRow("定位信号拟真", "模拟卫星信号与轨迹轻微偏移，更接近真实户外跑步", Icons.Filled.GpsFixed) {
                    onStageChange(COUI_SETTINGS_STAGE_GNSS)
                }
            }

            Group(title = "隐蔽性") {
                CouiCategoryRow("反检测", "WiFi 处理策略、Wi-Fi / 基站环境伪装与出口 IP 检查", Icons.Filled.Wifi) {
                    onStageChange(COUI_SETTINGS_STAGE_WIFI)
                }
                Divider()
                CouiCategoryRow("应用隐身", "最近任务不显示、桌面图标伪装", Icons.Filled.VisibilityOff) {
                    onStageChange(COUI_SETTINGS_STAGE_STEALTH)
                }
                Divider()
                CouiCategoryRow("注入与自动化", "Xposed 直注定位、ADB / Tasker 外部广播控制", Icons.Filled.Extension) {
                    onStageChange(COUI_SETTINGS_STAGE_INJECTION)
                }
                Divider()
                CouiCategoryRow("性能与悬浮球", "低性能模式、悬浮控制球", Icons.Filled.Speed) {
                    onStageChange(COUI_SETTINGS_STAGE_PERFORMANCE)
                }
            }

            Group(title = "应用与数据") {
                CouiCategoryRow("目标应用管理", "选择要对哪些运动 App 生效及查看生效状态", Icons.Filled.Layers) {
                    onStageChange(COUI_SETTINGS_STAGE_SCOPE)
                }
                Divider()
                CouiCategoryRow("通知", "实况通知 / ColorOS 流体云 / 小米超级岛", Icons.Filled.Notifications) {
                    onStageChange(COUI_SETTINGS_STAGE_NOTIFICATION)
                }
                Divider()
                CouiCategoryRow("外观", "界面风格、显示大小、主题明暗配色", Icons.Filled.Palette) {
                    onStageChange(COUI_SETTINGS_STAGE_APPEARANCE)
                }
                Divider()
                CouiCategoryRow("地图与高德 Key", "Web JS API Key、安全密钥与域名白名单说明", Icons.Filled.Map) {
                    onStageChange(COUI_SETTINGS_STAGE_AMAP)
                }
                Divider()
                CouiCategoryRow("与电脑连接", "配对电脑端的路线编辑器，为路线同步做准备", Icons.Filled.Devices) {
                    onStageChange(COUI_SETTINGS_STAGE_PAIRING)
                }
                Divider()
                CouiCategoryRow("备份与恢复", "导出设置与路线库，或从备份文件恢复", Icons.Filled.Backup) {
                    onStageChange(COUI_SETTINGS_STAGE_BACKUP)
                }
            }

            Group(title = "其他") {
                Item(
                    icon = { CouiIcon(Icons.Filled.RocketLaunch) },
                    onClick = actions.onOpenOobe,
                    title = { CouiText(text = "首次启动引导", kind = CouiTextKind.ItemTitle) },
                    summary = { CouiText(text = "重新查看权限、作用域与定位残留说明", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
                    trailing = { CouiChevron() },
                )
                Divider()
                CouiCategoryRow("关于", "应用名称、版本信息与相关入口", Icons.Filled.Settings) {
                    onStageChange(COUI_SETTINGS_STAGE_ABOUT)
                }
            }

            CouiSettingsFooterNote()
        }
    }
}

// ------------------------------------------------------------------ 与电脑连接

@Composable
private fun CouiPairingSection(onLibraryChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { PairingState(context) }
    val gate = rememberPairingGate(state, scope, onLibraryChanged)
    var address by remember { mutableStateOf(state.address) }
    var pin by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("电脑地址") },
                placeholder = { Text("192.168.1.7:8790") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pin,
                onValueChange = { value -> pin = value.filter { it.isDigit() }.take(6) },
                label = { Text("配对码") },
                placeholder = { Text("6 位数字") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            CouiPrimaryButton(
                text = if (state.busy) "配对中…" else "配对",
                onClick = {
                    state.address = address
                    state.pin = pin
                    gate.pair()
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.busy,
            )
        }

        if (state.paired) {
            Group {
                Item(
                    onClick = { gate.test() },
                    title = { CouiText(text = state.pairedStatusTitle, kind = CouiTextKind.ItemTitle) },
                    summary = {
                        CouiText(
                            text = state.pairedStatusSummary,
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailing = { CouiChevron() },
                )
                Divider()
                Item(
                    onClick = { gate.test() },
                    title = {
                        CouiText(
                            text = if (state.testing) "正在测试连接…" else "测试连接",
                            kind = CouiTextKind.ItemTitle,
                        )
                    },
                    summary = {
                        CouiText(
                            text = "确认电脑在同一网络、令牌仍然有效",
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailing = { CouiChevron() },
                )
                Divider()
                Item(
                    onClick = { gate.push() },
                    title = {
                        CouiText(
                            text = if (state.syncingPush) "正在推送到电脑…" else "推送到电脑",
                            kind = CouiTextKind.ItemTitle,
                        )
                    },
                    summary = {
                        CouiText(
                            text = state.pushSummary ?: "把手机上录的路线推到电脑",
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailing = { CouiChevron() },
                )
                Divider()
                Item(
                    onClick = { gate.pull() },
                    title = {
                        CouiText(
                            text = if (state.syncingPull) "正在从电脑拉取…" else "从电脑拉取",
                            kind = CouiTextKind.ItemTitle,
                        )
                    },
                    summary = {
                        CouiText(
                            text = state.pullSummary ?: "把电脑上改过的路线拉到手机",
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailing = { CouiChevron() },
                )
                Divider()
                Item(
                    onClick = { state.unpair() },
                    title = { CouiText(text = "断开配对", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        CouiText(
                            text = "只清手机上的令牌；电脑端可另行解除",
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailing = { CouiChevron() },
                )
            }
        }

        state.message?.let { msg ->
            val success = msg.startsWith("配对成功") || msg.startsWith("连接正常")
            CouiText(
                text = msg,
                kind = CouiTextKind.ItemSummary,
                color = if (success) CouiTheme.colorScheme.accent else CouiStatus.error,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        CouiText(
            text = "1. 电脑端启动器「设置 → 手机连接」，进入后生成地址和配对码。\n" +
                "2. 两端连同一个 Wi-Fi；校园网隔离客户端时，用手机开热点给电脑连。\n" +
                "3. 配对码 5 分钟有效、输错 3 次失效，过期在电脑上刷新。",
            kind = CouiTextKind.ItemSummary,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

@Composable
private fun CouiCategoryRow(
    title: String,
    summary: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Item(
        icon = { CouiIcon(icon) },
        onClick = onClick,
        title = { CouiText(text = title, kind = CouiTextKind.ItemTitle) },
        summary = { CouiText(text = summary, kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
        trailing = { CouiChevron() },
    )
}

@Composable
private fun CouiIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = CouiTheme.colorScheme.accent,
        modifier = Modifier.size(CouiPageDefaults.iconSize),
    )
}

// ---------------------------------------------------------------- 二级页骨架

@Composable
private fun CouiSettingsSubPage(
    title: String,
    onBack: () -> Unit,
    showFooterNote: Boolean = true,
    content: @Composable () -> Unit,
) {
    CouiPageScaffold(title = title, onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .couiVerticalScroll(rememberScrollState())
                .padding(bottom = 112.dp),
        ) {
            content()
            if (showFooterNote) CouiSettingsFooterNote()
        }
    }
}

@Composable
private fun CouiSettingsFooterNote() {
    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 8.dp),
    ) {
        CouiText(
            text = "本页只做设置，不改变模拟状态；设置立即生效。",
            kind = CouiTextKind.GroupFooter,
            color = CouiTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------- 配速

@Composable
private fun CouiAmapKeySection() {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    val key = AmapRuntimeConfig.key
    val securityCode = AmapRuntimeConfig.securityCode

    Group {
        Item(
            title = { CouiText(text = "Web Key", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = amapKeyStatus(key), kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
        )
        Divider()
        Item(
            title = { CouiText(text = "安全密钥 securityJsCode", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = amapSecurityStatus(securityCode), kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
        )
        Divider()
        Item(
            onClick = { showDialog = true },
            title = { CouiText(text = "导入 / 修改高德 Key", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "保存后地图会自动重新加载", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = { CouiChevron() },
        )
    }

    CouiText(
        text = "手机端使用高德 JS API 2.0，必须同时配置 Web Key 和 securityJsCode。" +
            "如果控制台启用了域名白名单，需要允许 WebView 的虚拟源域名 appassets.androidplatform.net。",
        kind = CouiTextKind.GroupFooter,
        color = CouiTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp),
    )

    if (showDialog) {
        CouiAmapKeyDialog(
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

@Composable
private fun CouiPacingSection(state: SettingsState, actions: SettingsActions) {
    val config = state.config
    val speedLimitEnabled = config.hasMaxSpeed()
    val isInfiniteLoop = SettingsMath.isInfiniteLoop(config.loopCount)

    Group(footer = "速度 = 步频 / 60 × 步幅；限速同时约束滑条顶端与联动推进。") {
        CouiSwitchRow(
            title = "启用全局速度上限",
            summary = if (speedLimitEnabled) "开启后限制最高速度，防止跑太快被判异常。" else "当前不限速，最高可调至 10 m/s。",
            checked = speedLimitEnabled,
            onCheckedChange = { enabled ->
                actions.onConfigChange(
                    config.copy(
                        maxSpeedMps = SettingsMath.maxSpeedForSwitch(
                            enabled,
                            state.lastEnabledMaxSpeedMps.toDouble(),
                        ),
                    ),
                )
            },
        )
        if (speedLimitEnabled) {
            Divider()
            CouiSliderRow(
                title = "速度上限",
                valueText = "${fmt(config.maxSpeedMps, 1, " m/s")} (${fmt(config.maxSpeedMps * 3.6, 1, " km/h")})",
                fraction = SettingsMath.maxSpeedFraction(config.maxSpeedMps),
                onFractionChange = { f ->
                    actions.onConfigChange(config.copy(maxSpeedMps = SettingsMath.maxSpeedFromFraction(f)))
                },
            )
        }
        Divider()
        CouiPickerRow(
            title = "默认配速模式",
            selectedLabel = if (config.pacingMode == PacingMode.CADENCE) "步频优先" else "速度优先",
            summary = "当前推导 ${fmt(config.speedForCadence(config.baseCadenceSpm), 2, " m/s")}",
            options = listOf(
                "步频优先" to "按基准步频与步幅推导速度",
                "速度优先" to "按目标速度反推所需步频",
            ),
            onSelect = { idx ->
                actions.onConfigChange(
                    config.copy(pacingMode = if (idx == 0) PacingMode.CADENCE else PacingMode.SPEED),
                )
            },
        )
        Divider()
        CouiSliderRow(
            title = "基准步频",
            valueText = "${config.baseCadenceSpm.roundToInt()} 步/分",
            fraction = SettingsMath.cadenceFraction(config.baseCadenceSpm),
            onFractionChange = { f ->
                actions.onConfigChange(config.copy(baseCadenceSpm = SettingsMath.cadenceFromFraction(f)))
            },
        )
        Divider()
        CouiSliderRow(
            title = "默认步幅",
            valueText = fmt(config.strideMeters, 2, " m"),
            fraction = SettingsMath.strideFraction(config.strideMeters),
            onFractionChange = { f ->
                actions.onConfigChange(config.copy(strideMeters = SettingsMath.strideFromFraction(f)))
            },
        )
        Divider()
        CouiSwitchRow(
            title = "无限跑模式",
            summary = "跑完当前路线后自动从起点继续，直到手动停止",
            checked = isInfiniteLoop,
            onCheckedChange = { infinite ->
                actions.onConfigChange(config.copy(loopCount = SettingsMath.loopCountForSwitch(infinite)))
            },
        )
        if (!isInfiniteLoop) {
            Divider()
            CouiSliderRow(
                title = "默认圈数",
                valueText = "${config.loopCount} 圈",
                fraction = SettingsMath.loopFraction(config.loopCount),
                onFractionChange = { f ->
                    actions.onConfigChange(config.copy(loopCount = SettingsMath.loopFromFraction(f)))
                },
            )
        }
    }
}

// ---------------------------------------------------------------- 心率

@Composable
private fun CouiHeartRateSection(state: SettingsState, actions: SettingsActions) {
    val config = state.config
    val hrParams = config.heartRateProfile.toParams(config.heartRateJitterScale)

    Group {
        CouiPickerRow(
            title = "体质预设",
            selectedLabel = if (config.heartRateProfile == HeartRateProfile.STANDARD) "一般体质" else "体质较差",
            summary = "静息心率 ${hrParams.restingHrBpm.roundToInt()} · 跑步稳态约 ${hrParams.baseSteadyHrBpm.roundToInt()} 次/分（自动模拟爬升、恢复与疲劳波动）",
            options = listOf(
                "一般体质" to "健康青年/大学生，中等有氧基础",
                "体质较差" to "静息心率偏高、恢复更慢、漂移更早",
            ),
            onSelect = { idx ->
                actions.onConfigChange(
                    config.copy(
                        heartRateProfile = if (idx == 0) HeartRateProfile.STANDARD else HeartRateProfile.LOW_FITNESS,
                    ),
                )
            },
        )
        Divider()
        CouiPickerRow(
            title = "运动心率注入方式",
            selectedLabel = when (state.heartRateStrategy) {
                HeartRateStrategy.SMART_PROTECT -> "智能替换"
                HeartRateStrategy.FORCE_INJECT -> "强制注入"
                HeartRateStrategy.DISABLED -> "关闭"
            },
            summary = when (state.heartRateStrategy) {
                HeartRateStrategy.SMART_PROTECT -> "仅当手环/手表写入静止心率时，自动替换为跑步心率（推荐）"
                HeartRateStrategy.FORCE_INJECT -> "即使没有佩戴手表/手环，也直接提供模拟跑步心率"
                HeartRateStrategy.DISABLED -> "不向其他应用注入心率，仅在 GhostRun 界面内预览"
            },
            options = listOf(
                "智能替换" to "推荐；仅替换静息心率记录",
                "强制注入" to "无穿戴记录也提供跑步心率",
                "关闭" to "仅本地预览，不注入",
            ),
            onSelect = { idx ->
                actions.onHeartRateStrategyChange(
                    when (idx) {
                        0 -> HeartRateStrategy.SMART_PROTECT
                        1 -> HeartRateStrategy.FORCE_INJECT
                        else -> HeartRateStrategy.DISABLED
                    },
                )
            },
        )
        Divider()
        CouiSliderRow(
            title = "心率自然波动幅度",
            valueText = if (config.heartRateJitterScale <= 0.01) "关闭" else fmt(config.heartRateJitterScale, 2, "x"),
            summary = "让心率随呼吸自然上下起伏，避免像一条死直线（0 为平稳，1.0 为默认）",
            fraction = SettingsMath.heartRateJitterFraction(config.heartRateJitterScale),
            onFractionChange = { f ->
                actions.onConfigChange(
                    config.copy(heartRateJitterScale = SettingsMath.heartRateJitterFromFraction(f)),
                )
            },
        )
    }
}

// ---------------------------------------------------------------- GNSS

@Composable
private fun CouiGnssSection(state: SettingsState, actions: SettingsActions) {
    val config = state.config

    Group {
        CouiSliderRow(
            title = "卫星数抖动",
            valueText = "${(config.gnssSatelliteJitterRatio * 100).roundToInt()}%",
            fraction = SettingsMath.satelliteJitterFraction(config.gnssSatelliteJitterRatio),
            onFractionChange = { f ->
                actions.onConfigChange(
                    config.copy(gnssSatelliteJitterRatio = SettingsMath.satelliteJitterFromFraction(f)),
                )
            },
        )
        Divider()
        CouiSliderRow(
            title = "轨迹横向抖动",
            valueText = fmt(config.pathJitterMeters, 1, " m"),
            fraction = SettingsMath.pathJitterFraction(config.pathJitterMeters),
            onFractionChange = { f ->
                actions.onConfigChange(config.copy(pathJitterMeters = SettingsMath.pathJitterFromFraction(f)))
            },
        )
        Divider()
        CouiPickerRow(
            title = "横向抖动方向",
            selectedLabel = when (config.pathJitterSide) {
                PathJitterSide.SYMMETRIC -> "双向"
                PathJitterSide.LEFT -> "偏左"
                PathJitterSide.RIGHT -> "偏右"
            },
            summary = "录制点位于跑道边缘时，可让它只向一侧偏移",
            options = listOf(
                "双向" to "向路径两侧等概率偏移",
                "偏左" to "只向路径左侧偏移",
                "偏右" to "只向路径右侧偏移",
            ),
            onSelect = { idx ->
                actions.onConfigChange(
                    config.copy(
                        pathJitterSide = when (idx) {
                            0 -> PathJitterSide.SYMMETRIC
                            1 -> PathJitterSide.LEFT
                            else -> PathJitterSide.RIGHT
                        },
                    ),
                )
            },
        )
        Divider()
        CouiSliderRow(
            title = "海拔抖动",
            valueText = fmt(config.altitudeJitterMeters, 1, " m"),
            fraction = SettingsMath.altitudeJitterFraction(config.altitudeJitterMeters),
            onFractionChange = { f ->
                actions.onConfigChange(config.copy(altitudeJitterMeters = SettingsMath.altitudeJitterFromFraction(f)))
            },
        )
    }
}

// ---------------------------------------------------------------- 反检测

@Composable
private fun CouiWifiSection(state: SettingsState, actions: SettingsActions) {
    Group(footer = "部分运动 App 会检测手机是否连着 WiFi 来判断是否真在户外。系统关闭最稳（需 Root，会断整机 WiFi）；仅隐藏只对目标 App 伪装已断开（实验功能）。") {
        CouiPickerRow(
            title = "模拟时 WiFi",
            selectedLabel = when (state.wifiBlockMode) {
                WifiBlockMode.OFF -> "不处理"
                WifiBlockMode.SYSTEM_OFF -> "系统关闭 WiFi"
                WifiBlockMode.HOOK_TARGET -> "仅对目标 App 隐藏"
            },
            options = listOf(
                "不处理" to "保持系统 WiFi 原样",
                "系统关闭 WiFi" to "需 root，影响整机，但最稳",
                "仅对目标 App 隐藏" to "为目标 App 伪装 WiFi 断开（实验）",
            ),
            onSelect = { idx ->
                actions.onWifiBlockModeChange(
                    when (idx) {
                        0 -> WifiBlockMode.OFF
                        1 -> WifiBlockMode.SYSTEM_OFF
                        else -> WifiBlockMode.HOOK_TARGET
                    },
                )
            },
        )
    }
}

// ---------------------------------------------------------------- 通知

@Composable
private fun CouiNotificationSection(state: SettingsState, actions: SettingsActions) {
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
    val statusColor = when (liveStatus) {
        LiveUpdate.Status.GRANTED -> CouiStatus.success
        LiveUpdate.Status.DENIED -> CouiStatus.warning
        LiveUpdate.Status.UNSUPPORTED -> CouiTheme.colorScheme.onSurfaceVariant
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

    Group(
        footer = "「实况通知」走 Android 16 原生 Live Updates 通道，ColorOS 16+ 会自动渲染为流体云胶囊与卡片；" +
            "「小米超级岛」走焦点通知模板，可显示步频 / 步幅 / 速度 / 里程。系统不支持或未授权时均自动退回普通常驻通知。",
    ) {
        CouiPickerRow(
            title = "通知样式",
            selectedLabel = when (state.notificationStyle) {
                NotificationStyle.LIVE_UPDATE -> "实况通知"
                NotificationStyle.HYPER_ISLAND -> "小米超级岛"
            },
            options = listOf(
                "实况通知" to "Android 16+ 原生实况卡片（适配 ColorOS 16+ 流体云 / 系统胶囊）",
                "小米超级岛" to "HyperOS 3 焦点通知模板（指标更全）",
            ),
            onSelect = { idx ->
                actions.onNotificationStyleChange(
                    if (idx == 0) NotificationStyle.LIVE_UPDATE else NotificationStyle.HYPER_ISLAND,
                )
            },
        )
        Divider()
        Item(
            onClick = if (liveStatus != LiveUpdate.Status.UNSUPPORTED) {
                { LiveUpdate.openSettings(context) }
            } else {
                null
            },
            title = {
                CouiText(
                    text = if (isColorOs) "流体云 / 实况通知权限" else "实况通知权限",
                    kind = CouiTextKind.ItemTitle,
                )
            },
            summary = {
                CouiText(
                    text = statusSummary,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CouiItemValue(text = statusText, color = statusColor)
                    if (liveStatus != LiveUpdate.Status.UNSUPPORTED) {
                        CouiChevron()
                    }
                }
            },
        )
    }
}

// ---------------------------------------------------------------- 隐身

@Composable
private fun CouiStealthSection(state: SettingsState, actions: SettingsActions) {
    val context = LocalContext.current
    var iconStyle by remember {
        mutableStateOf(
            com.ghostrun.app.util.AppIconStyle.fromKey(
                com.ghostrun.app.data.SettingsStore(context).appIconStyle,
            ),
        )
    }
    Group(footer = "只隐藏「最近任务」里的卡片：通知栏、模拟定位与计步都不受影响；部分 ROM 的缓存需 1~2 秒才刷新。") {
        CouiSwitchRow(
            title = "最近任务不显示",
            summary = "多任务/最近应用里看不到本应用；需要时从桌面图标重新打开",
            checked = state.hideInRecents,
            onCheckedChange = actions.onHideInRecentsChange,
        )
        CouiPickerRow(
            title = "应用图标伪装",
            selectedLabel = iconStyle.label,
            options = com.ghostrun.app.util.AppIconStyle.entries.map { it.label to "切换后桌面入口立即变为「${it.label}」" },
            summary = "把桌面图标换成计算器或便签，减少被翻手机时被发现的概率",
            onSelect = { idx ->
                val next = com.ghostrun.app.util.AppIconStyle.entries[idx]
                iconStyle = next
                com.ghostrun.app.util.AppIconSwitcher.apply(context, next)
            },
        )
    }
}

// ---------------------------------------------------------------- 反检测

@Composable
private fun CouiAntiDetectionSection(state: SettingsState, actions: SettingsActions) {
    val context = LocalContext.current
    var envMode by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).envSpoofMode) }
    var envCaptureNote by remember { mutableStateOf("采集当前周边 Wi-Fi 与基站，供回放模式使用") }
    var ipNote by remember { mutableStateOf("点击手动检查当前公网 IP 所在城市") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CouiWifiSection(state, actions)
        Group(footer = "环境伪装由 Xposed 在目标进程内生效：清空致盲让扫描结果为空，快照回放把采集到的周边 Wi-Fi / 基站原样喂给目标 App；出口 IP 只做一致性检查，不改变网络出口。") {
            CouiPickerRow(
                title = "Wi-Fi / 基站环境伪装",
                selectedLabel = when (envMode) {
                    com.ghostrun.app.data.EnvSpoofMode.OFF -> "关闭"
                    com.ghostrun.app.data.EnvSpoofMode.BLIND -> "清空致盲"
                    com.ghostrun.app.data.EnvSpoofMode.PLAYBACK -> "真实快照回放"
                },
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
            Item(
                icon = { CouiIcon(Icons.Filled.Refresh) },
                onClick = {
                    val snap = com.ghostrun.app.data.EnvSnapshotStore.captureCurrentEnvironment(context)
                    envCaptureNote = if (snap == null) {
                        "采集失败：请先授予定位权限"
                    } else {
                        "已采集 Wi-Fi ${snap.wifis.size} 个、基站 ${snap.cells.size} 个"
                    }
                },
                title = { CouiText(text = "一键采集当前环境", kind = CouiTextKind.ItemTitle) },
                summary = { CouiText(text = envCaptureNote, kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
                trailing = { CouiChevron() },
            )
            Item(
                icon = { CouiIcon(Icons.Filled.Wifi) },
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
                title = { CouiText(text = "出口 IP 一致性检查", kind = CouiTextKind.ItemTitle) },
                summary = { CouiText(text = ipNote, kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
                trailing = { CouiChevron() },
            )
        }
    }
}

// ---------------------------------------------------------------- 注入与自动化

@Composable
private fun CouiInjectionSection() {
    val context = LocalContext.current
    var directLoc by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).directLocationInjection) }
    var extCtrl by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).externalControlEnabled) }
    Group(footer = "Xposed 直注需要先在 LSPosed 里启用 GhostRun 模块并勾选目标应用；外部广播控制面向 ADB / Tasker 自动化，默认关闭。") {
        CouiSwitchRow(
            title = "Xposed 直注定位",
            summary = "目标进程内直接接管定位与国内地图 SDK，降低对模拟位置权限的依赖",
            checked = directLoc,
            onCheckedChange = {
                directLoc = it
                com.ghostrun.app.data.SettingsStore(context).directLocationInjection = it
            },
        )
        CouiSwitchRow(
            title = "外部广播控制",
            summary = "允许通过 ADB / Tasker 广播启停模拟（默认关闭）",
            checked = extCtrl,
            onCheckedChange = {
                extCtrl = it
                com.ghostrun.app.data.SettingsStore(context).externalControlEnabled = it
            },
        )
    }
}

// ---------------------------------------------------------------- 性能与悬浮球

@Composable
private fun CouiPerformanceSection() {
    val context = LocalContext.current
    var lowPerformance by remember { mutableStateOf(PerformanceMode.enabled) }
    var floatingBall by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).floatingBall) }
    val overlayGranted = Settings.canDrawOverlays(context)
    Group(footer = "低性能模式只影响界面渲染与地图刷新率，不影响模拟精度；悬浮球需要「显示在其他应用上层」权限。") {
        CouiSwitchRow(
            title = "低性能模式",
            summary = "实时毛玻璃、地图 30Hz、纯色面板；老机与长距离更省电，不影响模拟精度",
            checked = lowPerformance,
            onCheckedChange = {
                lowPerformance = it
                PerformanceMode.set(context, it)
            },
        )
        CouiSwitchRow(
            title = "悬浮控制球",
            summary = if (overlayGranted) {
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

// ---------------------------------------------------------------- 外观

@Composable
private fun CouiAppearanceSection(state: SettingsState, actions: SettingsActions) {
    Group(footer = "三套界面完全独立；当前是 COUI（ColorOS 17 / COUI-Kit）。") {
        CouiPickerRow(
            title = "界面风格",
            selectedLabel = when (state.uiTheme) {
                AppUiTheme.MIUIX -> "Miuix"
                AppUiTheme.MD3E -> "MD3E"
                AppUiTheme.COUI -> "COUI"
            },
            summary = "切换后立即生效并保留到下次启动",
            options = listOf(
                "Miuix" to "HyperOS 风格独立界面",
                "MD3E" to "Material 3 表达性独立界面",
                "COUI" to "ColorOS 17 风格独立界面",
            ),
            onSelect = { idx ->
                actions.onUiThemeChange(
                    when (idx) {
                        0 -> AppUiTheme.MIUIX
                        1 -> AppUiTheme.MD3E
                        else -> AppUiTheme.COUI
                    },
                )
            },
        )
        Divider()
        CouiPickerRow(
            title = "显示大小",
            selectedLabel = DisplayScale.display(state.uiScale),
            summary = "应用内缩放，不改系统 DPI；小屏或系统字号偏大时调小一档",
            options = DisplayScale.presets.map { preset ->
                DisplayScale.display(preset.value) to when (preset.label) {
                    "小" -> "0.85×：一屏放更多内容，适合小屏"
                    "标准" -> "1.0×：跟随系统默认"
                    "大" -> "1.15×：控件与文字整体放大"
                    else -> "1.30×：最大档，适合远看"
                }
            },
            onSelect = { idx -> actions.onUiScaleChange(DisplayScale.valueAt(idx)) },
        )
        Divider()
        CouiPickerRow(
            title = "字体大小",
            selectedLabel = DisplayScale.display(state.fontScale),
            summary = "在显示大小与系统字号之上再调文字；只影响文字，不放大控件",
            options = DisplayScale.presets.map { preset ->
                DisplayScale.display(preset.value) to "文字 ${preset.value}×"
            },
            onSelect = { idx -> actions.onFontScaleChange(DisplayScale.valueAt(idx)) },
        )
        Divider()
        CouiPickerRow(
            title = "主题外观",
            selectedLabel = when (state.themeMode) {
                AppThemeMode.SYSTEM -> "跟随系统"
                AppThemeMode.LIGHT -> "浅色"
                AppThemeMode.DARK -> "深色"
                AppThemeMode.AMOLED -> "纯黑 AMOLED"
            },
            summary = "控制全局界面明暗配色",
            options = listOf(
                "跟随系统" to "随系统深色模式自动切换",
                "浅色" to "始终使用浅色配色",
                "深色" to "始终使用深色配色",
                "纯黑 AMOLED" to "深色 + 纯黑背景；COUI 仍用 ColorOS 深色卡面色",
            ),
            onSelect = { idx ->
                actions.onThemeModeChange(
                    when (idx) {
                        0 -> AppThemeMode.SYSTEM
                        1 -> AppThemeMode.LIGHT
                        2 -> AppThemeMode.DARK
                        else -> AppThemeMode.AMOLED
                    },
                )
            },
        )
        Divider()
        CouiSwitchRow(
            title = "随壁纸自动换色",
            summary = "COUI 固定使用 ColorOS 强调色，不参与壁纸取色（切回 Miuix / MD3E 时仍保留原开关）",
            checked = false,
            onCheckedChange = {},
            enabled = false,
        )
        Divider()
        Item(
            title = { CouiText(text = "主题色 / 配色风格 / 色彩标准", kind = CouiTextKind.ItemTitle) },
            summary = {
                CouiText(
                    text = "COUI 固定使用 ColorOS 强调色，不参与 Material You 取色；这三个选项只在 MD3E 与 Miuix 生效。",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        Divider()
        Item(
            title = { CouiText(text = "日志云端备份（规划中）", kind = CouiTextKind.ItemTitle) },
            summary = {
                CouiText(
                    text = "后续支持将运行日志自动备份到网盘（WebDAV）；当前版本暂未接入。",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

// ---------------------------------------------------------------- 关于

/**
 * 关于页 Hero：按 COUI Demo 的 About 页结构做「品牌大卡 + 版本信息」。
 *
 * Demo 用 MediaPlayer 播一段品牌动画；GhostRun 没有品牌视频资产，所以这里用
 * COUI 原生 Canvas / 渐变 / CouiShape 做同尺寸的静态 Hero，保持同样的视觉层级：
 * 大圆角品牌卡 → 应用图标 → 字标 → 版本胶囊 → 下方版本信息 Group。
 */
@Composable
private fun CouiAboutHero() {
    val accent = CouiTheme.colorScheme.accent
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 8.dp)
            .height(248.dp)
            .clip(CouiShape(28.dp, 3f))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF061A3A),
                        Color(0xFF0B3475),
                        accent,
                    ),
                    start = Offset.Zero,
                    end = Offset(1200f, 900f),
                ),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val route = Path().apply {
                moveTo(size.width * 0.06f, size.height * 0.78f)
                cubicTo(
                    size.width * 0.22f, size.height * 0.34f,
                    size.width * 0.44f, size.height * 0.96f,
                    size.width * 0.60f, size.height * 0.58f,
                )
                cubicTo(
                    size.width * 0.72f, size.height * 0.28f,
                    size.width * 0.86f, size.height * 0.38f,
                    size.width * 0.94f, size.height * 0.16f,
                )
            }
            drawPath(
                path = route,
                color = Color.White.copy(alpha = 0.16f),
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(9.dp.toPx(), 11.dp.toPx()),
                    ),
                ),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.26f),
                radius = 5.dp.toPx(),
                center = Offset(size.width * 0.94f, size.height * 0.16f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = 14.dp.toPx(),
                center = Offset(size.width * 0.06f, size.height * 0.78f),
            )
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(70.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            BasicText(
                text = "GhostRun",
                style = TextStyle(
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = Color.White,
                ),
            )
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "校园跑辅助 · ColorOS 17",
                style = TextStyle(
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.72f),
                ),
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.13f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                BasicText(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.92f),
                    ),
                )
            }
        }
    }
}

@Composable
private fun CouiAboutValueRow(title: String, value: String) {
    Item(
        title = { CouiText(text = title, kind = CouiTextKind.ItemTitle) },
        trailing = { CouiItemValue(text = value) },
    )
}

@Composable
private fun CouiAboutSection(onOpenDoc: (String) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    val updateState = rememberUpdateCheckState()

    CouiAboutHero()

    Group(
        title = "版本信息",
        footer = "GhostRun 以 GPL-3.0 许可发布",
    ) {
        CouiAboutValueRow("应用版本", "v${BuildConfig.VERSION_NAME}")
        Divider(startIndent = 16.dp)
        CouiAboutValueRow("COUI 组件", "17.0.0")
        Divider(startIndent = 16.dp)
        CouiAboutValueRow("设计基线", "ColorOS 17")
        Divider(startIndent = 16.dp)
        CouiAboutValueRow("构建时间", BuildConfig.BUILD_TIME)
        Divider(startIndent = 16.dp)
        CouiAboutValueRow("应用包名", context.packageName)
    }

    Group(title = "开发者") {
        ghostRunDevelopers.forEachIndexed { index, developer ->
            if (index > 0) Divider(startIndent = 72.dp)
            Item(
                icon = { DeveloperAvatar(developer = developer, size = 40.dp) },
                onClick = { uriHandler.openUri(developer.profileUrl) },
                title = { CouiText(text = developer.displayName, kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = "@" + developer.handle,
                        kind = CouiTextKind.ItemSummary,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailing = { CouiChevron() },
            )
        }
    }

    Group(title = "应用") {
        Item(
            icon = { CouiIcon(Icons.Filled.Settings) },
            onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + context.packageName),
                    ),
                )
            },
            title = { CouiText(text = "应用信息", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "在系统设置中查看权限、存储与通知", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = { CouiChevron() },
        )
        Divider(startIndent = CouiPageDefaults.iconSize + CouiPageDefaults.rowPadding + CouiPageDefaults.iconSpacing)
        Item(
            icon = { CouiIcon(Icons.Filled.SystemUpdate) },
            onClick = { updateState.check() },
            title = { CouiText(text = "检查更新", kind = CouiTextKind.ItemTitle) },
            summary = {
                CouiText(
                    text = if (updateState.isChecking) "正在查询 GitHub Releases…" else "向 GitHub Releases 查询最新版本",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailing = { CouiChevron() },
        )
        Divider(startIndent = CouiPageDefaults.iconSize + CouiPageDefaults.rowPadding + CouiPageDefaults.iconSpacing)
        Item(
            icon = { CouiIcon(Icons.Filled.Description) },
            onClick = { uriHandler.openUri("https://www.gnu.org/licenses/gpl-3.0.html") },
            title = { CouiText(text = "开源许可", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "GPL-3.0", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = { CouiChevron() },
        )
    }

    Group(title = "法律信息") {
        // 四份文档与 GhostRunLegal.documents 顺序一致（阶段 12–15），改文案只动共享内容文件。
        CouiLegalRow("用户协议", "使用本软件前请阅读", Icons.Filled.Description) { onOpenDoc("terms") }
        Divider(startIndent = CouiPageDefaults.iconSize + CouiPageDefaults.rowPadding + CouiPageDefaults.iconSpacing)
        CouiLegalRow("免责声明", "使用风险与责任边界", Icons.Filled.Warning) { onOpenDoc("disclaimer") }
        Divider(startIndent = CouiPageDefaults.iconSize + CouiPageDefaults.rowPadding + CouiPageDefaults.iconSpacing)
        CouiLegalRow("隐私政策", "本机数据、权限与网络访问说明", Icons.Filled.PrivacyTip) { onOpenDoc("privacy") }
        Divider(startIndent = CouiPageDefaults.iconSize + CouiPageDefaults.rowPadding + CouiPageDefaults.iconSpacing)
        CouiLegalRow("开源代码声明", "GPL-3.0 与第三方组件许可", Icons.Filled.Code) { onOpenDoc("opensource") }
    }

    Group(title = "开源与反馈") {
        Item(
            icon = { CouiIcon(Icons.Filled.Extension) },
            onClick = { uriHandler.openUri("https://github.com/LSPosed/LSPosed") },
            title = { CouiText(text = "LSPosed 框架", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "运行环境注入所依赖的开源框架", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = { CouiChevron() },
        )
        Divider(startIndent = CouiPageDefaults.iconSize + CouiPageDefaults.rowPadding + CouiPageDefaults.iconSpacing)
        Item(
            icon = { CouiIcon(Icons.Filled.RocketLaunch) },
            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun") },
            title = { CouiText(text = "在 GitHub 查看源码", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "github.com/chuncui24/ghostrun", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = { CouiChevron() },
        )
        Divider(startIndent = CouiPageDefaults.iconSize + CouiPageDefaults.rowPadding + CouiPageDefaults.iconSpacing)
        Item(
            icon = { CouiIcon(Icons.Filled.Refresh) },
            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun/issues") },
            title = { CouiText(text = "提交问题反馈", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "github.com/chuncui24/ghostrun/issues", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = { CouiChevron() },
        )
    }

    val updateCopy = updateState.result?.let(::updateCheckCopy)
    CouiContentDialog(
        visible = updateState.phase == UpdateCheckPhase.FINISHED && updateCopy != null,
        title = updateCopy?.title.orEmpty(),
        message = updateCopy?.message.orEmpty(),
        confirmLabel = updateCopy?.confirmLabel ?: "知道了",
        dismissLabel = if (updateCopy?.releaseUrl != null) "取消" else null,
        onConfirm = {
            val url = updateCopy?.releaseUrl
            updateState.dismiss()
            if (url != null) uriHandler.openUri(url)
        },
        onDismiss = updateState::dismiss,
    )
}

// ---------------------------------------------------------------- 法律文档

/** 关于页的法律文档行：icon + 标题 + 一句说明 + chevron，与「应用信息」同一行型。 */
@Composable
private fun CouiLegalRow(
    title: String,
    summary: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Item(
        icon = { CouiIcon(icon) },
        onClick = onClick,
        title = { CouiText(text = title, kind = CouiTextKind.ItemTitle) },
        summary = {
            CouiText(
                text = summary,
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailing = { CouiChevron() },
    )
}

/** docId → 设置阶段；未知 id 回落到关于页。 */
private fun couiLegalStage(docId: String): Int {
    val index = GhostRunLegal.documents.indexOfFirst { it.id == docId }
    return if (index >= 0) COUI_SETTINGS_STAGE_LEGAL_TERMS + index else COUI_SETTINGS_STAGE_ABOUT
}

private fun couiLegalDoc(stage: Int): LegalDocument? =
    GhostRunLegal.documents.getOrNull(stage - COUI_SETTINGS_STAGE_LEGAL_TERMS)

/**
 * 法律文档正文（COUI）：全部走 CouiText 的官方文本角色（标题 ItemTitle、正文 ItemSummary、
 * 日期 GroupFooter），不另造字号，保证 MiSans 与 ColorOS 17 的字阶体系不被打破。
 */
@Composable
private fun CouiLegalDocContent(doc: LegalDocument) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CouiText(
            text = "最后更新：${doc.updated}",
            kind = CouiTextKind.GroupFooter,
            color = CouiTheme.colorScheme.onSurfaceVariant,
        )
        doc.blocks.forEach { block ->
            when (block) {
                is LegalBlock.Heading -> CouiText(
                    text = block.text,
                    kind = CouiTextKind.ItemTitle,
                    color = CouiTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 6.dp),
                )

                is LegalBlock.Paragraph -> CouiText(
                    text = block.text,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurface,
                )

                is LegalBlock.Bullets -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    block.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            CouiText(
                                text = "•",
                                kind = CouiTextKind.GroupFooter,
                                color = CouiTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            CouiText(
                                text = item,
                                kind = CouiTextKind.ItemSummary,
                                color = CouiTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 注入作用域

@Composable
private fun CouiScopeSection() {
    val context = LocalContext.current
    val editor = rememberScopeEditorState()
    val connected by XposedManager.serviceConnected.collectAsState()
    val activeScope by XposedManager.activeScopeList.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }

    LaunchedEffect(connected) {
        if (connected) XposedManager.refreshScope()
    }

    val effective = editor.effectiveTargets
    val covered = effective.filter { it in activeScope }
    val missing = effective - covered.toSet()

    Group(title = "常用运动 App", footer = "勾选需要模拟步数和心率的运动 App，保存即生效。") {
        ScopePresets.forEachIndexed { index, preset ->
            if (index > 0) Divider()
            CouiSwitchRow(
                title = preset.label,
                summary = preset.packageName,
                checked = preset.packageName in editor.enabledPresets,
                onCheckedChange = { on -> editor.togglePreset(preset.packageName, on) },
            )
        }
    }

    Group(title = "自定义包名", footer = "包名格式：a.b.c，每段以字母开头；重复包名会被拒绝。") {
        editor.customTargets.forEachIndexed { index, pkg ->
            if (index > 0) Divider()
            Item(
                title = { CouiText(text = pkg, kind = CouiTextKind.ItemTitle) },
                summary = { CouiText(text = "自定义目标", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
                trailing = {
                    CouiTextButton(
                        text = "删除",
                        onClick = { editor.removeCustom(pkg) },
                        danger = true,
                    )
                },
            )
        }
        if (editor.customTargets.isNotEmpty()) Divider()
        Item(
            onClick = { showAddDialog = true },
            title = { CouiText(text = "添加自定义包名", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "手动输入包名后加入生效集合", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = { CouiChevron() },
        )
    }

    Group(title = "生效状态") {
        Item(
            title = { CouiText(text = "LSPosed 连接", kind = CouiTextKind.ItemTitle) },
            summary = { CouiText(text = "检测模块与 LSPosed 框架是否正常连通", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
            trailing = {
                CouiItemValue(
                    text = if (connected) "已连接" else "未连接",
                    color = if (connected) CouiStatus.success else CouiStatus.warning,
                )
            },
        )
        Divider()
        Item(
            title = { CouiText(text = "已生效的应用", kind = CouiTextKind.ItemTitle) },
            summary = {
                CouiText(
                    text = if (activeScope.isEmpty()) "暂无已生效的应用"
                    else activeScope.joinToString("、"),
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailing = { CouiItemValue("${activeScope.size} 个") },
        )
        Divider()
        Item(
            title = { CouiText(text = "覆盖情况", kind = CouiTextKind.ItemTitle) },
            summary = {
                CouiText(
                    text = when {
                        effective.isEmpty() -> "未勾选任何应用，步频与心率模拟不会生效"
                        missing.isEmpty() -> "全部目标都已覆盖"
                        else -> "未覆盖：" + missing.joinToString("、")
                    },
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailing = {
                CouiItemValue(
                    text = "${covered.size}/${effective.size}",
                    color = if (missing.isEmpty() && effective.isNotEmpty()) CouiStatus.success else CouiStatus.warning,
                )
            },
        )
    }

    CouiPrimaryButton(
        text = if (connected) "向 LSPosed 申请生效" else "先在 LSPosed 里启用模块",
        onClick = { editor.requestScope() },
        enabled = connected && effective.isNotEmpty(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 12.dp),
    )

    CouiInputDialog(
        visible = showAddDialog,
        title = "添加自定义包名",
        placeholder = "包名（如 com.example.app）",
        initialValue = "",
        confirmLabel = "添加",
        confirmEnabled = { it.trim().isNotEmpty() },
        onConfirm = { raw ->
            val error = scopePackageError(raw, editor.enabledPresets + editor.customTargets)
            if (error == null) {
                editor.addCustom(raw)
            } else {
                toastOnMain(context, error)
            }
            showAddDialog = false
        },
        onDismiss = { showAddDialog = false },
    )
}

private fun fmt(value: Double, decimals: Int, suffix: String): String =
    String.format(Locale.US, "%.${decimals}f%s", value, suffix)
