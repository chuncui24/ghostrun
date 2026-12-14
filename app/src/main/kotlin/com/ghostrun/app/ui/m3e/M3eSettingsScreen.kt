package com.ghostrun.app.ui.m3e

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.ghostrun.app.ui.import.M3eAmapKeyDialog
import com.ghostrun.app.ui.import.amapKeyStatus
import com.ghostrun.app.ui.import.amapSecurityStatus
import com.ghostrun.app.ui.map.AmapRuntimeConfig
import com.ghostrun.app.ui.theme.ghostColorSpecs
import com.ghostrun.app.ui.theme.ghostPaletteStyles
import com.ghostrun.app.ui.scope.M3eScopeSelector
import com.ghostrun.app.ui.scope.rememberScopeEditorState
import com.ghostrun.core.sim.HeartRateProfile
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 设置子页阶段号。
 *
 * 0 = 设置首页；1–11 = 原有分类；12–15 = 关于页的四份法律文档
 * （顺序与 [GhostRunLegal.documents] 一致，返回时回到「关于」而不是设置首页）；
 * 16 = 与电脑连接，17 = 注入与自动化，18 = 性能与悬浮球。
 */
internal const val M3E_SETTINGS_STAGE_ABOUT = 6
internal const val M3E_SETTINGS_STAGE_PAIRING = 16
internal const val M3E_SETTINGS_STAGE_LEGAL_TERMS = 12
internal const val M3E_SETTINGS_STAGE_LEGAL_DISCLAIMER = 13
internal const val M3E_SETTINGS_STAGE_LEGAL_PRIVACY = 14
internal const val M3E_SETTINGS_STAGE_LEGAL_LICENSE = 15
internal val M3E_LEGAL_DOC_STAGES = M3E_SETTINGS_STAGE_LEGAL_TERMS..M3E_SETTINGS_STAGE_LEGAL_LICENSE

/**
 * MD3E 设置页：与 Miuix 那套**功能等价、风格独立**。
 *
 * 这里是完整设置，不是「只放一个主题切换」的占位页：
 * 配速 / 心率 / GNSS 噪声 / 反检测 / 外观 / 关于 六个分类全部可用，
 * 切换界面风格也在这里（否则用户切到 MD3E 就回不去了）。
 *
 * stage 由 MainScreen 持有，手势返回与子页返回按钮共用同一层级。
 */
@Composable
internal fun M3eSettingsScreen(
    state: SettingsState,
    actions: SettingsActions,
    stage: Int,
    onStageChange: (Int) -> Unit,
    homeScrollState: ScrollState = rememberScrollState(),
    subPageScrollState: ScrollState = rememberScrollState(),
) {
    val config = state.config
    val heartRateStrategy = state.heartRateStrategy
    val lastEnabledMaxSpeedMps = state.lastEnabledMaxSpeedMps
    val themeMode = state.themeMode
    val uiTheme = state.uiTheme
    val monetEnabled = state.monetEnabled
    val wifiBlockMode = state.wifiBlockMode
    // 法律文档页不沿用 subPageScrollState：从滚动过的关于页进入文档时，
    // 共享的滚动偏移会让正文直接从中间开始，长文首屏反而看不到标题与更新日期。
    val legalScrollState = rememberScrollState()

    when (stage) {
        1 -> M3eSubPage(title = "配速", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3ePacingSection(config, lastEnabledMaxSpeedMps, actions.onConfigChange)
        }

        2 -> M3eSubPage(title = "心率", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eHeartRateSection(
                config,
                heartRateStrategy,
                actions.onConfigChange,
                actions.onHeartRateStrategyChange,
            )
        }

        3 -> M3eSubPage(title = "定位信号拟真", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eGnssSection(config, actions.onConfigChange)
        }

        4 -> M3eSubPage(title = "反检测", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eAntiDetectionSection(wifiBlockMode, actions.onWifiBlockModeChange)
        }

        5 -> M3eSubPage(title = "外观", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eAppearanceSection(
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

        M3E_SETTINGS_STAGE_ABOUT -> M3eSubPage(
            title = "关于",
            onBack = { onStageChange(0) },
            scrollState = subPageScrollState,
        ) {
            M3eAboutSection(onOpenDoc = { docId -> onStageChange(m3eLegalStage(docId)) })
        }

        7 -> M3eSubPage(title = "目标应用管理", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eScopeSelector(rememberScopeEditorState())
        }

        8 -> M3eSubPage(title = "应用隐身", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eStealthSection(
                hideInRecents = state.hideInRecents,
                onHideInRecentsChange = actions.onHideInRecentsChange,
            )
        }

        17 -> M3eSubPage(title = "注入与自动化", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eInjectionSection()
        }

        18 -> M3eSubPage(title = "性能与悬浮球", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3ePerformanceSection()
        }

        9 -> M3eSubPage(title = "通知", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eNotificationSection(state, actions)
        }

        10 -> M3eSubPage(title = "地图与高德 Key", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eAmapKeySection()
        }

        11 -> M3eSubPage(title = "备份与恢复", onBack = { onStageChange(0) }, scrollState = subPageScrollState) {
            M3eBackupSection(actions)
        }

        M3E_SETTINGS_STAGE_PAIRING -> M3eSubPage(
            title = "与电脑连接",
            onBack = { onStageChange(0) },
            scrollState = subPageScrollState,
        ) {
            M3ePairingSection(onLibraryChanged = actions.onReloadFromPreferences)
        }

        in M3E_LEGAL_DOC_STAGES -> {
            val doc = m3eLegalDoc(stage)
            if (doc != null) {
                M3eSubPage(
                    title = doc.title,
                    onBack = { onStageChange(M3E_SETTINGS_STAGE_ABOUT) },
                    scrollState = legalScrollState,
                ) {
                    M3eLegalDocContent(doc)
                }
            }
        }

        else -> M3eSettingsHome(
            onOpenCategory = onStageChange,
            onOpenOobe = actions.onOpenOobe,
            scrollState = homeScrollState,
        )
    }
}

/** 设置主页的一级分组标题（模拟 / 隐蔽性 / 应用与数据 / 其他）。 */
@Composable
private fun M3eGroupTitle(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(M3eType.captionLoose),
        modifier = Modifier.padding(horizontal = M3eSpace.d8, vertical = M3eSpace.d2),
    )
}

@Composable
private fun M3eSettingsHome(
    onOpenCategory: (Int) -> Unit,
    onOpenOobe: () -> Unit = {},
    scrollState: ScrollState,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = M3eSpace.d20)
            .padding(top = M3eSpace.d16, bottom = M3eSpace.d24),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
    ) {
        M3eLargeHeader(title = "设置", subtitle = "模拟、隐蔽性与应用数据")

        Spacer(modifier = Modifier.height(M3eSpace.d6))

        M3eGroupTitle("模拟")
        M3eSegmentedGroup {
            M3eSegment(index = 0, count = 3) {
                M3eCategoryRow(
                    icon = Icons.Filled.Speed,
                    title = "配速",
                    subtitle = "安全限速、默认配速模式、步频步幅与圈数",
                    onClick = { onOpenCategory(1) },
                )
            }
            M3eSegment(index = 1, count = 3) {
                M3eCategoryRow(
                    icon = Icons.Filled.Favorite,
                    title = "心率",
                    subtitle = "体质预设、运动心率注入方式与自然波动",
                    onClick = { onOpenCategory(2) },
                )
            }
            M3eSegment(index = 2, count = 3) {
                M3eCategoryRow(
                    icon = Icons.Filled.GpsFixed,
                    title = "定位信号拟真",
                    subtitle = "模拟卫星信号与轨迹轻微偏移，更接近真实户外跑步",
                    onClick = { onOpenCategory(3) },
                )
            }
        }

        M3eGroupTitle("隐蔽性")
        M3eSegmentedGroup {
            M3eSegment(index = 0, count = 4) {
                M3eCategoryRow(
                    icon = Icons.Filled.Wifi,
                    title = "反检测",
                    subtitle = "WiFi 处理策略、Wi-Fi / 基站环境伪装与出口 IP 检查",
                    onClick = { onOpenCategory(4) },
                )
            }
            M3eSegment(index = 1, count = 4) {
                M3eCategoryRow(
                    icon = Icons.Filled.VisibilityOff,
                    title = "应用隐身",
                    subtitle = "最近任务不显示、桌面图标伪装",
                    onClick = { onOpenCategory(8) },
                )
            }
            M3eSegment(index = 2, count = 4) {
                M3eCategoryRow(
                    icon = Icons.Filled.Extension,
                    title = "注入与自动化",
                    subtitle = "Xposed 直注定位、ADB / Tasker 外部广播控制",
                    onClick = { onOpenCategory(17) },
                )
            }
            M3eSegment(index = 3, count = 4) {
                M3eCategoryRow(
                    icon = Icons.Filled.Speed,
                    title = "性能与悬浮球",
                    subtitle = "低性能模式、悬浮控制球",
                    onClick = { onOpenCategory(18) },
                )
            }
        }

        M3eGroupTitle("应用与数据")
        M3eSegmentedGroup {
            M3eSegment(index = 0, count = 6) {
                M3eCategoryRow(
                    icon = Icons.Filled.Layers,
                    title = "目标应用管理",
                    subtitle = "选择要对哪些运动 App 生效及查看生效状态",
                    onClick = { onOpenCategory(7) },
                )
            }
            M3eSegment(index = 1, count = 6) {
                M3eCategoryRow(
                    icon = Icons.Filled.Notifications,
                    title = "通知",
                    subtitle = "实况通知 / ColorOS 流体云 / 小米超级岛",
                    onClick = { onOpenCategory(9) },
                )
            }
            M3eSegment(index = 2, count = 6) {
                M3eCategoryRow(
                    icon = Icons.Filled.Palette,
                    title = "外观",
                    subtitle = "界面风格、显示大小、主题色与配色",
                    onClick = { onOpenCategory(5) },
                )
            }
            M3eSegment(index = 3, count = 6) {
                M3eCategoryRow(
                    icon = Icons.Filled.Map,
                    title = "地图与高德 Key",
                    subtitle = "配置高德地图密钥（解决地图空白不显示问题）",
                    onClick = { onOpenCategory(10) },
                )
            }
            M3eSegment(index = 4, count = 6) {
                M3eCategoryRow(
                    icon = Icons.Filled.Devices,
                    title = "与电脑连接",
                    subtitle = "配对电脑端的路线编辑器，为路线同步做准备",
                    onClick = { onOpenCategory(M3E_SETTINGS_STAGE_PAIRING) },
                )
            }
            M3eSegment(index = 5, count = 6) {
                M3eCategoryRow(
                    icon = Icons.Filled.Backup,
                    title = "备份与恢复",
                    subtitle = "导出设置与路线库，或从备份文件恢复",
                    onClick = { onOpenCategory(11) },
                )
            }
        }

        M3eGroupTitle("其他")
        M3eSegmentedGroup {
            M3eSegment(index = 0, count = 2) {
                M3eCategoryRow(
                    icon = Icons.Filled.RocketLaunch,
                    title = "首次启动引导",
                    subtitle = "重新查看权限、作用域与定位残留说明",
                    onClick = onOpenOobe,
                )
            }
            M3eSegment(index = 1, count = 2) {
                M3eCategoryRow(
                    icon = Icons.Filled.Info,
                    title = "关于",
                    subtitle = "应用名称、版本信息与相关入口",
                    onClick = { onOpenCategory(6) },
                )
            }
        }
        Spacer(modifier = Modifier.height(M3eSpace.d96))
    }
}

@Composable
private fun M3eSubPage(
    title: String,
    onBack: () -> Unit,
    scrollState: ScrollState,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = M3eSpace.d20)
            .padding(top = M3eSpace.d12, bottom = M3eSpace.d24),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d12),
        ) {
            M3eIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
            )
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = LocalTextStyle.current.merge(M3eType.title),
            )
        }
        Spacer(modifier = Modifier.height(M3eSpace.d4))
        content()
    }
}

@Composable
private fun M3eCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    M3eRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onClick = onClick,
        trailing = {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

// ---------------------------------------------------------------------------
// 分类 1：配速
// ---------------------------------------------------------------------------

@Composable
private fun M3eAmapKeySection() {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    val key = AmapRuntimeConfig.key
    val securityCode = AmapRuntimeConfig.securityCode

    M3eSegmentedGroup {
        M3eSegment(index = 0, count = 3) {
            M3eRow(title = "Web Key", subtitle = amapKeyStatus(key))
        }
        M3eSegment(index = 1, count = 3) {
            M3eRow(title = "安全密钥 securityJsCode", subtitle = amapSecurityStatus(securityCode))
        }
        M3eSegment(index = 2, count = 3) {
            M3eRow(
                title = "导入 / 修改高德 Key",
                subtitle = "保存后地图会自动重新加载",
                onClick = { showDialog = true },
                trailing = { M3eRowChevron() },
            )
        }
    }
    Text(
        text = "手机端使用高德 JS API 2.0，必须同时配置 Web Key 和 securityJsCode。" +
            "如果控制台启用了域名白名单，需要允许 WebView 的虚拟源域名 appassets.androidplatform.net。",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(M3eType.captionLoose),
        modifier = Modifier.padding(horizontal = M3eSpace.d8, vertical = M3eSpace.d10),
    )

    if (showDialog) {
        M3eAmapKeyDialog(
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
private fun M3ePacingSection(
    config: SimulationConfig,
    lastEnabledMaxSpeedMps: Float,
    onConfigChange: (SimulationConfig) -> Unit,
) {
    val speedLimitEnabled = config.hasMaxSpeed()
    val isInfiniteLoop = SettingsMath.isInfiniteLoop(config.loopCount)

    M3eCard {
        M3eSwitchRow(
            title = "启用全局速度上限",
            subtitle = if (speedLimitEnabled) {
                "开启后限制最高速度，防止跑太快触发异常检测"
            } else {
                "已关闭限速，模拟页速度滑条最高可调至 ${m3eFmt(SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS, 1, " m/s")}"
            },
            checked = speedLimitEnabled,
            onCheckedChange = { enabled ->
                onConfigChange(
                    config.copy(
                        maxSpeedMps = SettingsMath.maxSpeedForSwitch(enabled, lastEnabledMaxSpeedMps.toDouble()),
                    ),
                )
            },
        )

        if (speedLimitEnabled) {
            M3eDivider()
            M3eSliderRow(
                title = "速度上限",
                valueText = "${m3eFmt(config.maxSpeedMps, 1, " m/s")} (${m3eFmt(config.maxSpeedMps * 3.6, 1, " km/h")})",
                fraction = SettingsMath.maxSpeedFraction(config.maxSpeedMps),
                onFractionChange = { f ->
                    onConfigChange(config.copy(maxSpeedMps = SettingsMath.maxSpeedFromFraction(f)))
                },
            )
        }

        M3eDivider()
        M3ePickerRow(
            title = "默认配速模式",
            selectedLabel = if (config.pacingMode == PacingMode.CADENCE) "步频优先" else "速度优先",
            subtitle = "计算规则：速度 = 步频 ÷ 60 × 步幅，当前约 " +
                m3eFmt(config.speedForCadence(config.baseCadenceSpm), 2, " m/s"),
            options = listOf(
                "步频优先" to "按基准步频与步幅推导速度",
                "速度优先" to "按目标速度反推所需步频",
            ),
            onSelect = { idx ->
                val mode = if (idx == 0) PacingMode.CADENCE else PacingMode.SPEED
                onConfigChange(config.copy(pacingMode = mode))
            },
        )

        M3eDivider()
        M3eSliderRow(
            title = "基准步频",
            valueText = "${config.baseCadenceSpm.roundToInt()} 步/分",
            fraction = SettingsMath.cadenceFraction(config.baseCadenceSpm),
            onFractionChange = { f ->
                onConfigChange(config.copy(baseCadenceSpm = SettingsMath.cadenceFromFraction(f)))
            },
        )

        M3eDivider()
        M3eSliderRow(
            title = "默认步幅",
            valueText = m3eFmt(config.strideMeters, 2, " m"),
            fraction = SettingsMath.strideFraction(config.strideMeters),
            onFractionChange = { f ->
                onConfigChange(config.copy(strideMeters = SettingsMath.strideFromFraction(f)))
            },
        )

        M3eDivider()
        M3eSwitchRow(
            title = "无限跑模式",
            subtitle = "跑完当前路线后自动从起点继续，直到手动停止",
            checked = isInfiniteLoop,
            onCheckedChange = { infinite ->
                onConfigChange(config.copy(loopCount = SettingsMath.loopCountForSwitch(infinite)))
            },
        )

        if (!isInfiniteLoop) {
            M3eDivider()
            M3eSliderRow(
                title = "默认圈数",
                valueText = "${config.loopCount} 圈",
                fraction = SettingsMath.loopFraction(config.loopCount),
                onFractionChange = { f ->
                    onConfigChange(config.copy(loopCount = SettingsMath.loopFromFraction(f)))
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 分类 2：心率
// ---------------------------------------------------------------------------

@Composable
private fun M3eHeartRateSection(
    config: SimulationConfig,
    heartRateStrategy: HeartRateStrategy,
    onConfigChange: (SimulationConfig) -> Unit,
    onHeartRateStrategyChange: (HeartRateStrategy) -> Unit,
) {
    val hrParams = config.heartRateProfile.toParams(config.heartRateJitterScale)
    val strategySummary = when (heartRateStrategy) {
        HeartRateStrategy.SMART_PROTECT -> "仅当手环/手表写入静止心率时，自动替换为跑步心率（推荐）。"
        HeartRateStrategy.FORCE_INJECT -> "即使没有佩戴手表/手环，也直接提供模拟跑步心率。"
        HeartRateStrategy.DISABLED -> "不向其他应用注入心率，仅在 GhostRun 界面内预览。"
    }

    M3eCard {
        M3ePickerRow(
            title = "体质预设",
            selectedLabel = if (config.heartRateProfile == HeartRateProfile.STANDARD) "一般体质" else "体质较差",
            subtitle = "静息心率 ${hrParams.restingHrBpm.roundToInt()} · 跑步稳态约 ${hrParams.baseSteadyHrBpm.roundToInt()} 次/分（自动模拟爬升、恢复与疲劳微升）",
            options = listOf(
                "一般体质" to "健康青年/大学生，中等有氧基础",
                "体质较差" to "静息心率偏高、恢复更慢、漂移更早",
            ),
            onSelect = { idx ->
                onConfigChange(
                    config.copy(
                        heartRateProfile = if (idx == 0) HeartRateProfile.STANDARD else HeartRateProfile.LOW_FITNESS,
                    ),
                )
            },
        )

        M3eDivider()
        M3ePickerRow(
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
                onHeartRateStrategyChange(
                    when (idx) {
                        0 -> HeartRateStrategy.SMART_PROTECT
                        1 -> HeartRateStrategy.FORCE_INJECT
                        else -> HeartRateStrategy.DISABLED
                    },
                )
            },
        )

        M3eDivider()
        M3eSliderRow(
            title = "心率自然波动幅度",
            valueText = if (config.heartRateJitterScale <= 0.01) {
                "关闭 (0.0x)"
            } else {
                m3eFmt(config.heartRateJitterScale, 2, "x")
            },
            hint = "让心率随呼吸自然上下起伏，避免像一条死直线（0 为平稳输出，1.0 为默认）",
            fraction = SettingsMath.heartRateJitterFraction(config.heartRateJitterScale),
            onFractionChange = { f ->
                onConfigChange(
                    config.copy(heartRateJitterScale = SettingsMath.heartRateJitterFromFraction(f)),
                )
            },
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 3：GNSS 噪声
// ---------------------------------------------------------------------------

@Composable
private fun M3eGnssSection(
    config: SimulationConfig,
    onConfigChange: (SimulationConfig) -> Unit,
) {
    M3eCard {
        M3eSliderRow(
            title = "卫星数抖动",
            valueText = "${(config.gnssSatelliteJitterRatio * 100).roundToInt()}%",
            fraction = SettingsMath.satelliteJitterFraction(config.gnssSatelliteJitterRatio),
            onFractionChange = { f ->
                onConfigChange(
                    config.copy(gnssSatelliteJitterRatio = SettingsMath.satelliteJitterFromFraction(f)),
                )
            },
        )
        M3eDivider()
        M3eSliderRow(
            title = "轨迹横向抖动",
            valueText = m3eFmt(config.pathJitterMeters, 1, " m"),
            fraction = SettingsMath.pathJitterFraction(config.pathJitterMeters),
            onFractionChange = { f ->
                onConfigChange(config.copy(pathJitterMeters = SettingsMath.pathJitterFromFraction(f)))
            },
        )
        M3eDivider()
        M3ePickerRow(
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
                onConfigChange(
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
        M3eDivider()
        M3eSliderRow(
            title = "海拔抖动",
            valueText = m3eFmt(config.altitudeJitterMeters, 1, " m"),
            fraction = SettingsMath.altitudeJitterFraction(config.altitudeJitterMeters),
            onFractionChange = { f ->
                onConfigChange(
                    config.copy(altitudeJitterMeters = SettingsMath.altitudeJitterFromFraction(f)),
                )
            },
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 4：反检测（WiFi）
// ---------------------------------------------------------------------------

@Composable
private fun M3eWifiSection(
    wifiBlockMode: WifiBlockMode,
    onWifiBlockModeChange: (WifiBlockMode) -> Unit,
) {
    M3eCard {
        M3ePickerRow(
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
                "仅对目标App隐藏" to "为目标 App 伪装 WiFi 断开（实验）",
            ),
            onSelect = { idx ->
                onWifiBlockModeChange(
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

// ---------------------------------------------------------------------------
// 分类 9：通知
// ---------------------------------------------------------------------------

@Composable
private fun M3eNotificationSection(state: SettingsState, actions: SettingsActions) {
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

    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d10)) {
        M3eCard {
            M3ePickerRow(
                title = "通知样式",
                selectedLabel = when (state.notificationStyle) {
                    NotificationStyle.LIVE_UPDATE -> "实况通知"
                    NotificationStyle.HYPER_ISLAND -> "小米超级岛"
                },
                subtitle = "二选一：同一时间只发一种岛卡片",
                options = listOf(
                    "实况通知" to "Android 16+ 原生实况卡片（适配 ColorOS 16+ 流体云 / 系统胶囊）",
                    "小米超级岛" to "焦点通知模板，可显示步频 / 步幅 / 速度 / 里程",
                ),
                onSelect = { idx ->
                    actions.onNotificationStyleChange(
                        if (idx == 0) NotificationStyle.LIVE_UPDATE else NotificationStyle.HYPER_ISLAND,
                    )
                },
            )
            M3eDivider()
            M3eRow(
                title = if (isColorOs) "流体云 / 实况通知权限" else "实况通知权限",
                subtitle = statusSummary,
                onClick = if (liveStatus != LiveUpdate.Status.UNSUPPORTED) {
                    { LiveUpdate.openSettings(context) }
                } else {
                    null
                },
                trailing = {
                    M3eRowEndText(statusText)
                    if (liveStatus != LiveUpdate.Status.UNSUPPORTED) {
                        M3eRowChevron()
                    }
                },
            )
        }
        Text(
            text = "「实况通知」走 Android 16 原生 Live Updates 通道，ColorOS 16+ 会自动渲染为流体云胶囊与卡片；" +
                "「小米超级岛」走焦点通知模板。系统不支持或未授权时均自动退回普通常驻通知。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.captionLoose),
            modifier = Modifier.padding(horizontal = M3eSpace.d6),
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 8：隐身
// ---------------------------------------------------------------------------

@Composable
private fun M3eStealthSection(
    hideInRecents: Boolean,
    onHideInRecentsChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var iconStyle by remember {
        mutableStateOf(
            com.ghostrun.app.util.AppIconStyle.fromKey(
                com.ghostrun.app.data.SettingsStore(context).appIconStyle,
            ),
        )
    }
    M3eSegmentedGroup {
        M3eSegment(index = 0, count = 2) {
            M3eSwitchRow(
                title = "最近任务不显示",
                subtitle = "多任务界面里看不到本应用；需要时从桌面图标重新打开" +
                    "（通知栏、模拟定位与计步不受影响）",
                checked = hideInRecents,
                onCheckedChange = onHideInRecentsChange,
            )
        }
        M3eSegment(index = 1, count = 2) {
            M3eRow(
                title = "应用图标伪装",
                subtitle = "当前：${iconStyle.label}（点击切换）",
                onClick = {
                    val entries = com.ghostrun.app.util.AppIconStyle.entries
                    val next = entries[(entries.indexOf(iconStyle) + 1) % entries.size]
                    iconStyle = next
                    com.ghostrun.app.util.AppIconSwitcher.apply(context, next)
                },
                trailing = { M3eRowChevron() },
            )
        }
    }
    Text(
        text = "只隐藏「最近任务」里的卡片：通知栏、模拟定位与计步都不受影响；" +
            "部分 ROM 的最近任务缓存需 1~2 秒才刷新。",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(M3eType.captionLoose),
        modifier = Modifier.padding(horizontal = M3eSpace.d8, vertical = M3eSpace.d10),
    )
}

// ---------------------------------------------------------------------------
// 分类 4：反检测（WiFi / 基站 / 出口 IP）
// ---------------------------------------------------------------------------

@Composable
private fun M3eAntiDetectionSection(
    wifiBlockMode: WifiBlockMode,
    onWifiBlockModeChange: (WifiBlockMode) -> Unit,
) {
    val context = LocalContext.current
    var envMode by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).envSpoofMode) }
    var envCaptureNote by remember { mutableStateOf("采集当前周边 Wi-Fi 与基站，供回放模式使用") }
    var ipNote by remember { mutableStateOf("点击手动检查当前公网 IP 所在城市") }
    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d10)) {
        M3eWifiSection(wifiBlockMode, onWifiBlockModeChange)
        M3eSegmentedGroup {
            M3eSegment(index = 0, count = 3) {
                M3eRow(
                    title = "Wi-Fi / 基站环境伪装",
                    subtitle = when (envMode) {
                        com.ghostrun.app.data.EnvSpoofMode.OFF -> "当前：关闭（透传真实扫描）"
                        com.ghostrun.app.data.EnvSpoofMode.BLIND -> "当前：清空致盲（点击切换）"
                        com.ghostrun.app.data.EnvSpoofMode.PLAYBACK -> "当前：真实快照回放（点击切换）"
                    },
                    onClick = {
                        val next = when (envMode) {
                            com.ghostrun.app.data.EnvSpoofMode.OFF -> com.ghostrun.app.data.EnvSpoofMode.BLIND
                            com.ghostrun.app.data.EnvSpoofMode.BLIND -> com.ghostrun.app.data.EnvSpoofMode.PLAYBACK
                            com.ghostrun.app.data.EnvSpoofMode.PLAYBACK -> com.ghostrun.app.data.EnvSpoofMode.OFF
                        }
                        envMode = next
                        com.ghostrun.app.data.SettingsStore(context).envSpoofMode = next
                    },
                    trailing = { M3eRowChevron() },
                )
            }
            M3eSegment(index = 1, count = 3) {
                M3eRow(
                    title = "一键采集当前环境",
                    subtitle = envCaptureNote,
                    onClick = {
                        val snap = com.ghostrun.app.data.EnvSnapshotStore.captureCurrentEnvironment(context)
                        envCaptureNote = if (snap == null) {
                            "采集失败：请先授予定位权限"
                        } else {
                            "已采集 Wi-Fi ${snap.wifis.size} 个、基站 ${snap.cells.size} 个"
                        }
                    },
                    trailing = { M3eRowChevron() },
                )
            }
            M3eSegment(index = 2, count = 3) {
                M3eRow(
                    title = "出口 IP 一致性检查",
                    subtitle = ipNote,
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
                    trailing = { M3eRowChevron() },
                )
            }
        }
        Text(
            text = "环境伪装由 Xposed 在目标进程内生效：清空致盲让扫描结果为空，" +
                "快照回放把采集到的周边 Wi-Fi / 基站原样喂给目标 App；" +
                "出口 IP 只做一致性检查，不改变网络出口。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.captionLoose),
            modifier = Modifier.padding(horizontal = M3eSpace.d8, vertical = M3eSpace.d10),
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 17：注入与自动化
// ---------------------------------------------------------------------------

@Composable
private fun M3eInjectionSection() {
    val context = LocalContext.current
    var directLoc by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).directLocationInjection) }
    var extCtrl by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).externalControlEnabled) }
    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d10)) {
        M3eCard {
            M3eSwitchRow(
                title = "Xposed 直注定位",
                subtitle = "目标进程内直接接管定位与国内地图 SDK，降低对模拟位置权限的依赖",
                checked = directLoc,
                onCheckedChange = {
                    directLoc = it
                    com.ghostrun.app.data.SettingsStore(context).directLocationInjection = it
                },
            )
            M3eSwitchRow(
                title = "外部广播控制",
                subtitle = "允许通过 ADB / Tasker 广播启停模拟（默认关闭）",
                checked = extCtrl,
                onCheckedChange = {
                    extCtrl = it
                    com.ghostrun.app.data.SettingsStore(context).externalControlEnabled = it
                },
            )
        }
        Text(
            text = "Xposed 直注需要先在 LSPosed 里启用 GhostRun 模块并勾选目标应用；" +
                "外部广播控制面向 ADB / Tasker 自动化，默认关闭。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.captionLoose),
            modifier = Modifier.padding(horizontal = M3eSpace.d8, vertical = M3eSpace.d10),
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 18：性能与悬浮球
// ---------------------------------------------------------------------------

@Composable
private fun M3ePerformanceSection() {
    val context = LocalContext.current
    var lowPerformance by remember { mutableStateOf(PerformanceMode.enabled) }
    var floatingBall by remember { mutableStateOf(com.ghostrun.app.data.SettingsStore(context).floatingBall) }
    val overlayGranted = Settings.canDrawOverlays(context)
    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d10)) {
        M3eCard {
            M3eSwitchRow(
                title = "低性能模式",
                subtitle = "实时毛玻璃、地图 30Hz、纯色面板；老机与长距离更省电，不影响模拟精度",
                checked = lowPerformance,
                onCheckedChange = {
                    lowPerformance = it
                    PerformanceMode.set(context, it)
                },
            )
            M3eSwitchRow(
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
        Text(
            text = "低性能模式只影响界面渲染与地图刷新率，不影响模拟精度；" +
                "悬浮球需要「显示在其他应用上层」权限。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.captionLoose),
            modifier = Modifier.padding(horizontal = M3eSpace.d8, vertical = M3eSpace.d10),
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 12：与电脑连接（PR-C1）
// ---------------------------------------------------------------------------

@Composable
private fun M3ePairingSection(onLibraryChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { PairingState(context) }
    val gate = rememberPairingGate(state, scope, onLibraryChanged)
    var address by remember { mutableStateOf(state.address) }
    var pin by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d10)) {
        M3eCard {
            Column(Modifier.fillMaxWidth().padding(M3eSpace.d16)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("电脑地址") },
                    placeholder = { Text("192.168.1.7:8790") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(M3eSpace.d12))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value -> pin = value.filter { it.isDigit() }.take(6) },
                    label = { Text("配对码") },
                    placeholder = { Text("6 位数字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(M3eSpace.d16))
                M3ePillButton(
                    text = if (state.busy) "配对中…" else "配对",
                    onClick = {
                        state.address = address
                        state.pin = pin
                        gate.pair()
                    },
                    primary = true,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (state.paired) {
            M3eSegmentedGroup {
                M3eSegment(index = 0, count = 5) {
                    M3eRow(
                        title = state.pairedStatusTitle,
                        subtitle = state.pairedStatusSummary,
                        onClick = { gate.test() },
                    )
                }
                M3eSegment(index = 1, count = 5) {
                    M3eRow(
                        title = if (state.testing) "正在测试连接…" else "测试连接",
                        subtitle = "确认电脑在同一网络、令牌仍然有效",
                        onClick = { gate.test() },
                    )
                }
                M3eSegment(index = 2, count = 5) {
                    M3eRow(
                        title = if (state.syncingPush) "正在推送到电脑…" else "推送到电脑",
                        subtitle = state.pushSummary ?: "把手机上录的路线推到电脑",
                        onClick = { gate.push() },
                    )
                }
                M3eSegment(index = 3, count = 5) {
                    M3eRow(
                        title = if (state.syncingPull) "正在从电脑拉取…" else "从电脑拉取",
                        subtitle = state.pullSummary ?: "把电脑上改过的路线拉到手机",
                        onClick = { gate.pull() },
                    )
                }
                M3eSegment(index = 4, count = 5) {
                    M3eRow(
                        title = "断开配对",
                        subtitle = "只清手机上的令牌；电脑端可另行解除",
                        onClick = { state.unpair() },
                    )
                }
            }
        }

        state.message?.let { msg ->
            val success = msg.startsWith("配对成功") || msg.startsWith("连接正常")
            Text(
                text = msg,
                style = MaterialTheme.typography.bodyMedium,
                color = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }

        Text(
            text = "1. 电脑端启动器「设置 → 手机连接」，进入后生成地址和配对码。\n" +
                "2. 两端连同一个 Wi-Fi；校园网隔离客户端时，用手机开热点给电脑连。\n" +
                "3. 配对码 5 分钟有效、输错 3 次失效，过期在电脑上刷新。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 5：外观
// ---------------------------------------------------------------------------

@Composable
private fun M3eAppearanceSection(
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
    val modeLabel = when (themeMode) {
        AppThemeMode.SYSTEM -> "跟随系统"
        AppThemeMode.LIGHT -> "浅色"
        AppThemeMode.DARK -> "深色"
        AppThemeMode.AMOLED -> "纯黑 AMOLED"
    }
    val specLabel = colorSpec.removePrefix("SPEC_")

    // SukiSU Nova 主题设置页顶部的 compact preview：先让用户看到「当前是什么主题」。
    M3eThemePreviewCard(
        modeLabel = modeLabel,
        styleLabel = "$paletteStyle · Material $specLabel",
    )

    M3eSectionLabel("显示")

    M3eSegmentedGroup {
        M3eSegment(index = 0, count = 1) {
            var showUiScaleDialog by remember { mutableStateOf(false) }
            M3eRow(
                title = "显示大小",
                subtitle = "应用内缩放，不改系统 DPI；小屏或系统字号偏大时调小一档",
                onClick = { showUiScaleDialog = true },
                trailing = {
                    M3eRowEndText(DisplayScale.display(uiScale))
                    M3eRowChevron()
                },
            )
            if (showUiScaleDialog) {
                M3eSingleChoiceDialog(
                    title = "显示大小",
                    options = DisplayScale.presets.map { preset ->
                        preset.label to when (preset.label) {
                            "小" -> "0.85×：一屏放更多内容，适合小屏"
                            "标准" -> "1.0×：跟随系统默认"
                            "大" -> "1.15×：控件与文字整体放大"
                            else -> "1.30×：最大档，适合远看"
                        }
                    },
                    selectedIndex = DisplayScale.indexOf(uiScale),
                    onSelect = { index ->
                        showUiScaleDialog = false
                        onUiScaleChange(DisplayScale.valueAt(index))
                    },
                    onDismiss = { showUiScaleDialog = false },
                )
            }
            M3eDivider()
            var showFontScaleDialog by remember { mutableStateOf(false) }
            M3eRow(
                title = "字体大小",
                subtitle = "在显示大小与系统字号之上再调文字；只影响文字，不放大控件",
                onClick = { showFontScaleDialog = true },
                trailing = {
                    M3eRowEndText(DisplayScale.display(fontScale))
                    M3eRowChevron()
                },
            )
            if (showFontScaleDialog) {
                M3eSingleChoiceDialog(
                    title = "字体大小",
                    options = DisplayScale.presets.map { preset ->
                        preset.label to "文字 ${preset.value}×"
                    },
                    selectedIndex = DisplayScale.indexOf(fontScale),
                    onSelect = { index ->
                        showFontScaleDialog = false
                        onFontScaleChange(DisplayScale.valueAt(index))
                    },
                    onDismiss = { showFontScaleDialog = false },
                )
            }
        }
    }

    M3eSectionLabel("颜色")

    M3eSegmentedGroup {
        M3eSegment(index = 0, count = 3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = M3eSpace.d16, vertical = M3eSpace.d14),
                verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
            ) {
                Text(
                    text = "主题模式",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = LocalTextStyle.current.merge(M3eType.rowTitle),
                )
                M3eThemeModeButtons(
                    mode = themeMode,
                    onModeChange = onThemeModeChange,
                )
                Text(
                    text = "AMOLED 会把页面与卡片表面压成纯黑；跟随系统时随系统深色模式自动切换。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.captionLoose),
                )
            }
        }
        M3eSegment(index = 1, count = 3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = M3eSpace.d14, bottom = M3eSpace.d4),
                verticalArrangement = Arrangement.spacedBy(M3eSpace.d8),
            ) {
                Text(
                    text = "主题色",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = LocalTextStyle.current.merge(M3eType.rowTitle),
                    modifier = Modifier.padding(horizontal = M3eSpace.d18),
                )
                M3eColorSwatchRow(
                    selectedColor = keyColor,
                    onSelect = onKeyColorChange,
                )
                Text(
                    text = "选「自动」跟随壁纸；选具体颜色后由 Material You 重新生成整套配色。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.captionLoose),
                    modifier = Modifier.padding(horizontal = M3eSpace.d18),
                )
            }
        }
        M3eSegment(index = 2, count = 3) {
            var showStyleDialog by remember { mutableStateOf(false) }
            M3eRow(
                title = "配色风格",
                subtitle = "温和 / 鲜艳 / 跳跃三种调色方案",
                onClick = { showStyleDialog = true },
                trailing = {
                    M3eRowEndText(paletteStyle)
                    M3eRowChevron()
                },
            )
            if (showStyleDialog) {
                M3eSingleChoiceDialog(
                    title = "配色风格",
                    options = ghostPaletteStyles.map { style ->
                        style.name to when (style) {
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.TonalSpot -> "默认：平静、低饱和的色调"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.Neutral -> "近乎黑白灰，只保留一点点色相"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.Vibrant -> "强调色最鲜艳，适合想要高对比的界面"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.Expressive -> "跳跃的玩色方案，源色相不会直接出现"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.Rainbow -> "彩虹式多彩，多种色相同时出现"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.FruitSalad -> "水果沙拉：相邻色相组合"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.Monochrome -> "纯黑白灰"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.Fidelity -> "高亮卡片底色跟随主色"
                            com.ghostrun.app.ui.theme.GhostPaletteStyle.Content -> "按内容图片取色（无图片时退回源色）"
                            else -> "Material You 扩展配色"
                        }
                    },
                    selectedIndex = ghostPaletteStyles.indexOfFirst { it.name == paletteStyle },
                    onSelect = { index ->
                        showStyleDialog = false
                        onPaletteStyleChange(ghostPaletteStyles[index].name)
                    },
                    onDismiss = { showStyleDialog = false },
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(M3eSpace.d10))

    M3eSegmentedGroup {
        M3eSegment(index = 0, count = 2) {
            var showSpecDialog by remember { mutableStateOf(false) }
            M3eRow(
                title = "色彩标准",
                subtitle = "2021 / 2025 两版取色规范",
                onClick = { showSpecDialog = true },
                trailing = {
                    M3eRowEndText(colorSpec)
                    M3eRowChevron()
                },
            )
            if (showSpecDialog) {
                M3eSingleChoiceDialog(
                    title = "色彩标准",
                    options = ghostColorSpecs.map { spec ->
                        spec.name to when (spec) {
                            com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.SPEC_2021 -> "2021 规范：经典 Material 3 取色"
                            com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.SPEC_2025 -> "2025 规范：更细腻的色调映射（推荐）"
                            else -> "最新实验规范"
                        }
                    },
                    selectedIndex = ghostColorSpecs.indexOfFirst { it.name == colorSpec },
                    onSelect = { index ->
                        showSpecDialog = false
                        onColorSpecChange(ghostColorSpecs[index].name)
                    },
                    onDismiss = { showSpecDialog = false },
                )
            }
        }
        M3eSegment(index = 1, count = 2) {
            M3eSwitchRow(
                title = "随壁纸自动换色",
                subtitle = "跟随系统壁纸；关闭时使用设计绿",
                checked = monetEnabled,
                onCheckedChange = onMonetChange,
            )
        }
    }

    M3eSectionLabel("界面")

    M3eSegmentedGroup {
        M3eSegment(index = 0, count = 2) {
            M3ePickerRow(
                title = "界面风格",
                selectedLabel = when (uiTheme) {
                    AppUiTheme.MIUIX -> "Miuix"
                    AppUiTheme.MD3E -> "MD3E"
                    AppUiTheme.COUI -> "COUI"
                },
                subtitle = "三套界面完全独立，切换后立即生效并保留到下次启动",
                options = listOf(
                    "Miuix" to "Miuix / HyperOS 风格完整界面",
                    "MD3E" to "Material 3 表达性风格界面",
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
        }
        M3eSegment(index = 1, count = 2) {
            M3eRow(
                title = "主题设置说明",
                subtitle = "MD3E 的主题色、配色风格、色彩标准与 AMOLED 只作用于 MD3E；" +
                    "Miuix 在它自己的主题设置页里维护同样的选项。",
            )
        }
    }

    Spacer(modifier = Modifier.height(M3eSpace.d10))

    M3eCard {
        M3eRow(
            title = "日志云端备份（规划中）",
            subtitle = "后续支持将运行日志自动备份到网盘（WebDAV）；当前版本暂未接入。",
        )
    }
}

// ---------------------------------------------------------------------------
// 分类 6：关于
// ---------------------------------------------------------------------------

@Composable
private fun M3eAboutSection(onOpenDoc: (String) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    val updateState = rememberUpdateCheckState()

    fun openAppInfo() {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.packageName),
            ),
        )
    }

    M3eAboutHero()

    M3eSectionLabel("开发者")
    M3eCard {
        ghostRunDevelopers.forEachIndexed { index, developer ->
            if (index > 0) M3eDivider()
            M3eRow(
                title = developer.displayName,
                subtitle = "@" + developer.handle,
                leading = { DeveloperAvatar(developer = developer, size = 36.dp) },
                onClick = { uriHandler.openUri(developer.profileUrl) },
                trailing = { M3eRowChevron() },
            )
        }
    }

    M3eSectionLabel("应用")
    M3eCard {
        M3eRow(
            title = "应用信息",
            subtitle = "在系统设置中查看权限与存储占用",
            icon = Icons.Filled.Settings,
            onClick = { openAppInfo() },
            trailing = { M3eRowChevron() },
        )
        M3eDivider()
        M3eRow(
            title = "检查更新",
            subtitle = "向 GitHub Releases 查询最新版本",
            icon = Icons.Filled.SystemUpdate,
            onClick = { updateState.check() },
            trailing = {
                if (updateState.isChecking) M3eRowEndText("检查中…") else M3eRowChevron()
            },
        )
        M3eDivider()
        M3eRow(
            title = "开源许可",
            subtitle = "GhostRun 以 GPL-3.0 许可发布",
            icon = Icons.Filled.Description,
            onClick = { uriHandler.openUri("https://www.gnu.org/licenses/gpl-3.0.html") },
            trailing = { M3eRowEndText("GPL-3.0") },
        )
        M3eDivider()
        M3eRow(
            title = "LSPosed 框架",
            subtitle = "运行环境注入所依赖的开源框架",
            icon = Icons.Filled.Extension,
            onClick = { uriHandler.openUri("https://github.com/LSPosed/LSPosed") },
            trailing = { M3eRowEndText("GitHub") },
        )
    }

    M3eSectionLabel("法律信息")
    M3eCard {
        // 四份文档的顺序 = GhostRunLegal.documents，阶段 12–15 一一对应；
        // 行尾不放版本号，只留 chevron，和「应用信息」那一段保持同一种行型。
        M3eLegalRow("用户协议", "使用本软件前请阅读", Icons.Filled.Description) { onOpenDoc("terms") }
        M3eDivider()
        M3eLegalRow("免责声明", "使用风险与责任边界", Icons.Filled.Warning) { onOpenDoc("disclaimer") }
        M3eDivider()
        M3eLegalRow("隐私政策", "本机数据、权限与网络访问说明", Icons.Filled.PrivacyTip) { onOpenDoc("privacy") }
        M3eDivider()
        M3eLegalRow("开源代码声明", "GPL-3.0 与第三方组件许可", Icons.Filled.Code) { onOpenDoc("opensource") }
    }

    M3eSectionLabel("链接")
    M3eCard {
        M3eTextLinkRow("在 GitHub 查看源码") {
            uriHandler.openUri("https://github.com/chuncui24/ghostrun")
        }
        M3eDivider()
        M3eTextLinkRow("提交问题反馈") {
            uriHandler.openUri("https://github.com/chuncui24/ghostrun/issues")
        }
    }

    Column(
        modifier = Modifier.padding(horizontal = M3eSpace.d4, vertical = M3eSpace.d8),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d6),
    ) {
        Text(
            text = "GhostRun 是一款辅助工具，支持在地图上规划路线并模拟跑步定位、步频与心率，" +
                "同时提供运行环境自检。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.bodySmallLoose),
        )
        Text(
            text = "构建时间 ${BuildConfig.BUILD_TIME}",
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            style = LocalTextStyle.current.merge(M3eType.caption),
        )
    }

    M3eUpdateResultDialog(
        state = updateState,
        onOpenRelease = { uriHandler.openUri(it) },
    )
}

/**
 * 「检查更新」结果弹窗（MD3E）：与 M3eConfirmDialog 同一套 AlertDialog 版式，
 * 只是「已是最新 / 失败」时不画取消按钮。
 */
@Composable
private fun M3eUpdateResultDialog(
    state: UpdateCheckState,
    onOpenRelease: (String) -> Unit,
) {
    if (state.phase != UpdateCheckPhase.FINISHED) return
    val result = state.result ?: return
    val copy = updateCheckCopy(result)
    AlertDialog(
        onDismissRequest = state::dismiss,
        shape = RoundedCornerShape(M3eRadius.hero),
        title = { Text(text = copy.title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = copy.message,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.body),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val url = copy.releaseUrl
                    state.dismiss()
                    if (url != null) onOpenRelease(url)
                },
            ) {
                Text(copy.confirmLabel)
            }
        },
        dismissButton = {
            if (copy.releaseUrl != null) {
                TextButton(onClick = state::dismiss) { Text("取消") }
            }
        },
    )
}

/**
 * 关于页的法律文档行：icon + 标题 + 一句说明 + chevron。
 *
 * 与「应用信息」行同一行型；不放版本号 / 日期，避免四行的行尾参差不齐。
 */
@Composable
private fun M3eLegalRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    M3eRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onClick = onClick,
        trailing = { M3eRowChevron() },
    )
}

/** docId → 设置阶段；未知 id 回落到关于页，避免把用户送到备份页之类的错误阶段。 */
private fun m3eLegalStage(docId: String): Int {
    val index = GhostRunLegal.documents.indexOfFirst { it.id == docId }
    return if (index >= 0) M3E_SETTINGS_STAGE_LEGAL_TERMS + index else M3E_SETTINGS_STAGE_ABOUT
}

private fun m3eLegalDoc(stage: Int): LegalDocument? =
    GhostRunLegal.documents.getOrNull(stage - M3E_SETTINGS_STAGE_LEGAL_TERMS)

/**
 * 法律文档正文（MD3E）：章节标题 16sp SemiBold、正文 14sp / 23sp 行高、
 * 项目符号用 10dp 缩进的圆点列表；顶部只留一行更新日期，不重复页标题。
 */
@Composable
private fun M3eLegalDocContent(doc: LegalDocument) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
    ) {
        Text(
            text = "最后更新：${doc.updated}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.caption),
        )
        doc.blocks.forEach { block ->
            when (block) {
                is LegalBlock.Heading -> Text(
                    text = block.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = LocalTextStyle.current.merge(
                        TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
                    ),
                    modifier = Modifier.padding(top = M3eSpace.d4),
                )

                is LegalBlock.Paragraph -> Text(
                    text = block.text,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                    style = LocalTextStyle.current.merge(
                        TextStyle(fontSize = 14.sp, lineHeight = 23.sp),
                    ),
                )

                is LegalBlock.Bullets -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(M3eSpace.d6),
                ) {
                    block.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "•",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = LocalTextStyle.current.merge(
                                    TextStyle(fontSize = 14.sp, lineHeight = 23.sp),
                                ),
                            )
                            Spacer(modifier = Modifier.width(M3eSpace.d8))
                            Text(
                                text = item,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                                style = LocalTextStyle.current.merge(
                                    TextStyle(fontSize = 14.sp, lineHeight = 23.sp),
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 关于页的 hero 卡：流动渐变（HyperOS 3 风格）+ 应用图标 + 大号应用名 + 版本号。
 *
 * 形态对齐用户给的 SukiSU Nova 关于页，但底色不是纯色块，而是
 * primaryContainer / tertiaryContainer / secondaryContainer 的多色线性渐变 + 一层柔光，
 * 两个互质周期的慢速往复让色带一直在「流动」，不做突然的循环跳变（RepeatMode.Reverse）。
 */
@Composable
private fun M3eAboutHero() {
    val scheme = MaterialTheme.colorScheme
    val flow = rememberInfiniteTransition(label = "aboutHeroFlow")
    val drift by flow.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "aboutHeroDrift",
    )
    val breathe by flow.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(11_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "aboutHeroBreathe",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(M3eRadius.hero))
            .drawBehind {
                val w = size.width
                val h = size.height
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            scheme.primaryContainer,
                            scheme.tertiaryContainer,
                            scheme.secondaryContainer,
                            scheme.primaryContainer,
                        ),
                        start = Offset(w * (0.05f + 0.50f * drift), -h * 0.45f + h * 0.25f * breathe),
                        end = Offset(w * (0.95f - 0.50f * drift), h * 1.35f - h * 0.10f * breathe),
                    ),
                )
                // 柔光：跟着另一个周期在色块里游走，制造「有厚度」的流动感。
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            scheme.onPrimaryContainer.copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                        center = Offset(
                            w * (0.15f + 0.70f * breathe),
                            h * (0.05f + 0.45f * drift),
                        ),
                        radius = w * 0.80f,
                    ),
                )
            }
            .padding(M3eSpace.d22),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(64.dp),
            )
        }
        // 参考图的关键比例：图标在上、名字沉在色块下部，中间留出大片呼吸区。
        Spacer(modifier = Modifier.height(56.dp))
        Text(
            text = "GhostRun",
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = LocalTextStyle.current.merge(M3eType.hero),
        )
        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
            style = LocalTextStyle.current.merge(M3eType.body),
            modifier = Modifier.padding(top = M3eSpace.d6),
        )
    }
}

/** 纯文字链接行：无图标、单行标题，形态对齐参考图底部的「在 GitHub 查看源码」。 */
@Composable
private fun M3eTextLinkRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = M3eSpace.d18, vertical = M3eSpace.d16),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(M3eType.rowTitle),
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun M3eRowChevron() {
    Icon(
        imageVector = Icons.Filled.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun M3eRowEndText(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(M3eType.bodySmall),
    )
}

// ---------------------------------------------------------------------------
// 通用行：开关 / 滑条 / 单选
// ---------------------------------------------------------------------------

@Composable
private fun M3eSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    M3eRow(
        title = title,
        subtitle = subtitle,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            M3eSwitch(checked = checked, onCheckedChange = onCheckedChange)
        },
    )
}

@Composable
private fun M3eSliderRow(
    title: String,
    valueText: String,
    fraction: Double,
    hint: String? = null,
    onFractionChange: (Double) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = M3eSpace.d18, vertical = M3eSpace.d14),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d6),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = LocalTextStyle.current.merge(M3eType.rowTitle),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                color = MaterialTheme.colorScheme.primary,
                style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
            )
        }
        Slider(
            value = fraction.toFloat().coerceIn(0f, 1f),
            onValueChange = { onFractionChange(it.toDouble()) },
        )
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.merge(M3eType.captionLoose),
            )
        }
    }
}

/** 单选行：点击弹出 Material 3 单选对话框（不是系统原生风格弹窗，是 MD3 的 AlertDialog）。 */
@Composable
private fun M3ePickerRow(
    title: String,
    selectedLabel: String,
    subtitle: String,
    options: List<Pair<String, String?>>,
    onSelect: (Int) -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }
    val selectedIndex = options.indexOfFirst { it.first == selectedLabel }

    M3eRow(
        title = title,
        subtitle = subtitle,
        onClick = { showDialog = true },
        trailing = {
            Text(
                text = selectedLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.merge(M3eType.body),
            )
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )

    if (showDialog) {
        M3eSingleChoiceDialog(
            title = title,
            options = options,
            selectedIndex = selectedIndex,
            onSelect = { index ->
                showDialog = false
                onSelect(index)
            },
            onDismiss = { showDialog = false },
        )
    }
}

private fun m3eFmt(value: Double, decimals: Int, suffix: String): String =
    String.format(Locale.US, "%.${decimals}f%s", value, suffix)
