package com.ghostrun.app.ui.coui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.ui.scope.ScopePresets
import com.ghostrun.app.ui.scope.rememberScopeEditorState
import com.ghostrun.app.ui.scope.scopePackageError
import com.ghostrun.app.ui.scope.toastOnMain
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.app.xposed.XposedManager
import com.ghostrun.core.sim.HeartRateProfile
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import com.itos.coui.theme.CouiTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * COUI 设置页：**结构与 Miuix 对齐** —— 一级页只有分类入口，具体开关在二级子页里。
 *
 * stage 口径和三套主题统一（1 配速 / 2 心率 / 3 GNSS / 4 反检测 / 5 外观 / 6 关于 / 7 注入作用域），
 * 这样同一个入口名字、同一组分类顺序在三套皮肤下完全一致；0 = 设置主页。
 * 之前「一页到底」的写法已经废弃：分类多起来之后一屏之内找不到目标项。
 */
internal const val COUI_SETTINGS_STAGE_PACING = 1
internal const val COUI_SETTINGS_STAGE_HEART_RATE = 2
internal const val COUI_SETTINGS_STAGE_GNSS = 3
internal const val COUI_SETTINGS_STAGE_WIFI = 4
internal const val COUI_SETTINGS_STAGE_APPEARANCE = 5
internal const val COUI_SETTINGS_STAGE_ABOUT = 6
internal const val COUI_SETTINGS_STAGE_SCOPE = 7
internal const val COUI_SETTINGS_STAGE_STEALTH = 8
internal const val COUI_SETTINGS_STAGE_LOG_SYNC = 9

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

        COUI_SETTINGS_STAGE_GNSS -> CouiSettingsSubPage("GNSS 仿真噪声", onBack = { onStageChange(0) }) {
            CouiGnssSection(state, actions)
        }

        COUI_SETTINGS_STAGE_WIFI -> CouiSettingsSubPage("反检测（WiFi）", onBack = { onStageChange(0) }) {
            CouiWifiSection(state, actions)
        }

        COUI_SETTINGS_STAGE_APPEARANCE -> CouiSettingsSubPage("外观", onBack = { onStageChange(0) }) {
            CouiAppearanceSection(state, actions)
        }

        COUI_SETTINGS_STAGE_ABOUT -> CouiSettingsSubPage("关于", onBack = { onStageChange(0) }) {
            CouiAboutSection()
        }

        COUI_SETTINGS_STAGE_SCOPE -> CouiSettingsSubPage("注入作用域", onBack = { onStageChange(0) }) {
            CouiScopeSection()
        }

        COUI_SETTINGS_STAGE_STEALTH -> CouiSettingsSubPage("隐身", onBack = { onStageChange(0) }) {
            CouiStealthSection(state, actions)
        }

        COUI_SETTINGS_STAGE_LOG_SYNC -> CouiSettingsSubPage("日志与 WebDAV", onBack = { onStageChange(0) }) {
            CouiLogSyncSection()
        }

        else -> CouiSettingsHome(state, actions, onStageChange, scrollState)
    }
}

// ---------------------------------------------------------------- 一级页

@Composable
private fun CouiSettingsHome(
    state: SettingsState,
    actions: SettingsActions,
    onStageChange: (Int) -> Unit,
    scrollState: ScrollState,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 96.dp),
    ) {
        CouiPageTitle(
            title = "设置",
            subtitle = "配速、心率、GNSS、反检测、隐身与外观",
        )

        CouiGroup {
            CouiCategoryRow(
                title = "配速",
                summary = "安全限速、默认配速模式、步频步幅与圈数",
                icon = Icons.Filled.Speed,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_PACING) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "心率",
                summary = "体质预设、Health Connect 拦截策略与生理微扰",
                icon = Icons.Filled.Favorite,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_HEART_RATE) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "GNSS 仿真噪声",
                summary = "卫星数、横向与海拔抖动、抖动方向",
                icon = Icons.Filled.GpsFixed,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_GNSS) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "反检测（WiFi）",
                summary = "模拟运行时的 WiFi 处理策略",
                icon = Icons.Filled.Wifi,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_WIFI) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "隐身",
                summary = "最近任务（多任务界面）不显示本应用",
                icon = Icons.Filled.VisibilityOff,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_STEALTH) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "注入作用域",
                summary = "LSPosed 预设勾选、自定义包名与生效状态",
                icon = Icons.Filled.Layers,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_SCOPE) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "外观",
                summary = "界面风格、主题明暗配色",
                icon = Icons.Filled.Palette,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_APPEARANCE) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "日志与 WebDAV",
                summary = "模拟日志归档、WebDAV 上传与同步",
                icon = Icons.Filled.CloudUpload,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_LOG_SYNC) },
            )
            CouiDivider()
            CouiCategoryRow(
                title = "关于",
                summary = "应用名称、版本信息与相关入口",
                icon = Icons.Filled.Settings,
                onClick = { onStageChange(COUI_SETTINGS_STAGE_ABOUT) },
            )
        }

        CouiGroup(title = "引导") {
            CouiRow(
                title = "首次启动引导",
                summary = "重新查看权限、作用域与定位残留说明",
                icon = Icons.Filled.RocketLaunch,
                onClick = actions.onOpenOobe,
                trailing = { CouiChevron() },
            )
        }

        CouiSettingsFooterNote()
    }
}

@Composable
private fun CouiCategoryRow(
    title: String,
    summary: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    CouiRow(
        title = title,
        summary = summary,
        icon = icon,
        onClick = onClick,
        trailing = { CouiChevron() },
    )
}

// ---------------------------------------------------------------- 二级页骨架

@Composable
private fun CouiSettingsSubPage(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = CouiDimen.pagePadding + 4.dp,
                    end = CouiDimen.pagePadding,
                    top = 12.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CouiIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                tint = CouiTheme.colorScheme.onSurface,
            )
            Text(
                text = title,
                style = CouiType.pageTitle.copy(fontSize = 26.sp, lineHeight = 34.sp),
                color = CouiTheme.colorScheme.onSurface,
            )
        }
        content()
        CouiSettingsFooterNote()
    }
}

@Composable
private fun CouiSettingsFooterNote() {
    Spacer(modifier = Modifier.height(CouiDimen.sectionGap))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CouiDimen.pagePadding + 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.GpsFixed,
            contentDescription = null,
            tint = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = "本页只做设置，不改变模拟状态；设置立即生效。",
            style = CouiType.caption,
            color = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

// ---------------------------------------------------------------- 配速

@Composable
private fun CouiPacingSection(state: SettingsState, actions: SettingsActions) {
    val config = state.config
    val speedLimitEnabled = config.hasMaxSpeed()
    val isInfiniteLoop = SettingsMath.isInfiniteLoop(config.loopCount)

    CouiGroup(footer = "速度 = 步频 / 60 × 步幅；限速同时约束滑条顶端与联动推进。") {
        CouiSwitchRow(
            title = "启用全局速度上限",
            summary = if (speedLimitEnabled) "关闭后按 10 m/s 封顶推导，不再限制速度/步频/圈速联动。" else "当前不限速，滑条顶端扩展到 10 m/s。",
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
            CouiDivider()
            CouiSliderRow(
                title = "速度上限",
                valueText = "${fmt(config.maxSpeedMps, 1, " m/s")} (${fmt(config.maxSpeedMps * 3.6, 1, " km/h")})",
                fraction = SettingsMath.maxSpeedFraction(config.maxSpeedMps),
                onFractionChange = { f ->
                    actions.onConfigChange(config.copy(maxSpeedMps = SettingsMath.maxSpeedFromFraction(f)))
                },
            )
        }
        CouiDivider()
        CouiPickerRow(
            title = "默认配速模式",
            selectedLabel = if (config.pacingMode == PacingMode.CADENCE) "步频优先" else "速度优先",
            subtitle = "当前推导 ${fmt(config.speedForCadence(config.baseCadenceSpm), 2, " m/s")}",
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
        CouiDivider()
        CouiSliderRow(
            title = "基准步频",
            valueText = "${config.baseCadenceSpm.roundToInt()} 步/分",
            fraction = SettingsMath.cadenceFraction(config.baseCadenceSpm),
            onFractionChange = { f ->
                actions.onConfigChange(config.copy(baseCadenceSpm = SettingsMath.cadenceFromFraction(f)))
            },
        )
        CouiDivider()
        CouiSliderRow(
            title = "默认步幅",
            valueText = fmt(config.strideMeters, 2, " m"),
            fraction = SettingsMath.strideFraction(config.strideMeters),
            onFractionChange = { f ->
                actions.onConfigChange(config.copy(strideMeters = SettingsMath.strideFromFraction(f)))
            },
        )
        CouiDivider()
        CouiSwitchRow(
            title = "无限跑模式",
            summary = "跑完当前路线后自动从起点继续，直到手动停止",
            checked = isInfiniteLoop,
            onCheckedChange = { infinite ->
                actions.onConfigChange(config.copy(loopCount = SettingsMath.loopCountForSwitch(infinite)))
            },
        )
        if (!isInfiniteLoop) {
            CouiDivider()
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

    CouiGroup {
        CouiPickerRow(
            title = "体质预设",
            selectedLabel = if (config.heartRateProfile == HeartRateProfile.STANDARD) "一般体质" else "体质较差",
            subtitle = "静息 ${hrParams.restingHrBpm.roundToInt()} · 稳态 ${hrParams.baseSteadyHrBpm.roundToInt()} bpm",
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
        CouiDivider()
        CouiPickerRow(
            title = "Health Connect 拦截策略",
            selectedLabel = when (state.heartRateStrategy) {
                HeartRateStrategy.SMART_PROTECT -> "智能防护"
                HeartRateStrategy.FORCE_INJECT -> "强制注入"
                HeartRateStrategy.DISABLED -> "关闭"
            },
            subtitle = when (state.heartRateStrategy) {
                HeartRateStrategy.SMART_PROTECT -> "仅当外设写入静息心率时原地替换为拟合运动心率"
                HeartRateStrategy.FORCE_INJECT -> "即使无穿戴记录也构造同源拟合心率曲线返回"
                HeartRateStrategy.DISABLED -> "关闭 Health Connect 心率拦截，仅本地模拟"
            },
            options = listOf(
                "智能防护" to "推荐；只替换静息心率写入",
                "强制注入" to "无记录也返回拟合曲线",
                "关闭" to "仅本地模拟，不拦截",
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
        CouiDivider()
        CouiSliderRow(
            title = "生理微扰强度",
            valueText = if (config.heartRateJitterScale <= 0.01) "关闭" else fmt(config.heartRateJitterScale, 2, "x"),
            hint = "控制 RSA 呼吸窦性波动与高斯微扰幅度（0 = 平滑，1.0 = 默认）",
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

    CouiGroup {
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
        CouiDivider()
        CouiSliderRow(
            title = "轨迹横向抖动",
            valueText = fmt(config.pathJitterMeters, 1, " m"),
            fraction = SettingsMath.pathJitterFraction(config.pathJitterMeters),
            onFractionChange = { f ->
                actions.onConfigChange(config.copy(pathJitterMeters = SettingsMath.pathJitterFromFraction(f)))
            },
        )
        CouiDivider()
        CouiPickerRow(
            title = "横向抖动方向",
            selectedLabel = when (config.pathJitterSide) {
                PathJitterSide.SYMMETRIC -> "双向"
                PathJitterSide.LEFT -> "偏左"
                PathJitterSide.RIGHT -> "偏右"
            },
            subtitle = "录制点位于跑道边缘时，可让它只向一侧偏移",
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
        CouiDivider()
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
    CouiGroup(footer = "系统关闭最稳（需 root，影响整机）；仅隐藏为目标 App 伪装 WiFi 断开（实验）。") {
        CouiPickerRow(
            title = "模拟时 WiFi",
            selectedLabel = when (state.wifiBlockMode) {
                WifiBlockMode.OFF -> "不处理"
                WifiBlockMode.SYSTEM_OFF -> "系统关闭 WiFi"
                WifiBlockMode.HOOK_TARGET -> "仅对目标 App 隐藏"
            },
            subtitle = "系统关闭最稳（需 root，影响整机）；仅隐藏为目标 App 伪装 WiFi 断开（实验）",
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

// ---------------------------------------------------------------- 隐身

@Composable
private fun CouiStealthSection(state: SettingsState, actions: SettingsActions) {
    CouiGroup(footer = "只隐藏「最近任务」里的卡片：通知栏、模拟定位与计步都不受影响；部分 ROM 的缓存需 1~2 秒才刷新。") {
        CouiSwitchRow(
            title = "最近任务不显示",
            summary = "多任务/最近应用里看不到本应用；需要时从桌面图标重新打开",
            checked = state.hideInRecents,
            onCheckedChange = actions.onHideInRecentsChange,
        )
    }
}

// ---------------------------------------------------------------- 外观

@Composable
private fun CouiAppearanceSection(state: SettingsState, actions: SettingsActions) {
    CouiGroup(footer = "三套界面完全独立；当前是 COUI（ColorOS 17 / COUI-Kit）。") {
        CouiPickerRow(
            title = "界面风格",
            selectedLabel = when (state.uiTheme) {
                AppUiTheme.MIUIX -> "Miuix"
                AppUiTheme.MD3E -> "MD3E"
                AppUiTheme.COUI -> "COUI"
            },
            subtitle = "切换后立即生效并保留到下次启动",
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
        CouiDivider()
        CouiPickerRow(
            title = "主题外观",
            selectedLabel = when (state.themeMode) {
                AppThemeMode.SYSTEM -> "跟随系统"
                AppThemeMode.LIGHT -> "浅色"
                AppThemeMode.DARK -> "深色"
                AppThemeMode.AMOLED -> "纯黑 AMOLED"
            },
            subtitle = "控制全局界面明暗配色",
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
        CouiDivider()
        CouiSwitchRow(
            title = "动态取色（Monet）",
            summary = "COUI 固定使用 ColorOS 强调色，不参与壁纸取色（切回 Miuix / MD3E 时仍保留原开关）",
            checked = false,
            onCheckedChange = {},
            enabled = false,
        )
        CouiDivider()
        CouiRow(
            title = "主题色 / 配色风格 / 色彩标准",
            summary = "COUI 固定使用 ColorOS 强调色，不参与 Material You 取色；这三个选项只在 MD3E 与 Miuix 生效。",
        )
    }
}

// ---------------------------------------------------------------- 关于

@Composable
private fun CouiAboutSection() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    CouiGroup(footer = "GhostRun 以 GPL-3.0 许可发布 · 构建 ${BuildConfig.BUILD_TIME}") {
        CouiRow(
            title = "应用信息",
            summary = "版本 v${BuildConfig.VERSION_NAME} · 在系统设置中查看权限与存储",
            icon = Icons.Filled.Settings,
            onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + context.packageName),
                    ),
                )
            },
            trailing = { CouiChevron() },
        )
        CouiDivider()
        CouiRow(
            title = "开源许可",
            summary = "GPL-3.0",
            icon = Icons.Filled.Description,
            onClick = { uriHandler.openUri("https://www.gnu.org/licenses/gpl-3.0.html") },
            trailing = { CouiChevron() },
        )
        CouiDivider()
        CouiRow(
            title = "MiSans 字体",
            summary = "界面字体由小米 MiSans 提供（免费商用授权）",
            icon = Icons.Filled.TextFields,
            onClick = {
                uriHandler.openUri("https://hyperos.mi.com/font-download/MiSans%E5%AD%97%E4%BD%93%E7%9F%A5%E8%AF%86%E4%BA%A7%E6%9D%83%E8%AE%B8%E5%8F%AF%E5%8D%8F%E8%AE%AE.pdf")
            },
            trailing = { CouiChevron() },
        )
        CouiDivider()
        CouiRow(
            title = "LSPosed 框架",
            summary = "运行环境注入所依赖的开源框架",
            icon = Icons.Filled.Extension,
            onClick = { uriHandler.openUri("https://github.com/LSPosed/LSPosed") },
            trailing = { CouiChevron() },
        )
        CouiDivider()
        CouiRow(
            title = "在 GitHub 查看源码",
            summary = "github.com/chuncui24/ghostrun",
            icon = Icons.Filled.RocketLaunch,
            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun") },
            trailing = { CouiChevron() },
        )
        CouiDivider()
        CouiRow(
            title = "提交问题反馈",
            summary = "github.com/chuncui24/ghostrun/issues",
            icon = Icons.Filled.Refresh,
            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun/issues") },
            trailing = { CouiChevron() },
        )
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

    CouiGroup(title = "预设目标", footer = "预设由后端统一维护；勾选即写入生效集合。") {
        ScopePresets.forEachIndexed { index, preset ->
            if (index > 0) CouiDivider()
            CouiSwitchRow(
                title = preset.label,
                summary = preset.packageName,
                checked = preset.packageName in editor.enabledPresets,
                onCheckedChange = { on -> editor.togglePreset(preset.packageName, on) },
            )
        }
    }

    CouiGroup(title = "自定义包名", footer = "包名格式：a.b.c，每段以字母开头；重复包名会被拒绝。") {
        editor.customTargets.forEachIndexed { index, pkg ->
            if (index > 0) CouiDivider()
            CouiRow(
                title = pkg,
                summary = "自定义目标",
                trailing = {
                    CouiTextButton(
                        text = "删除",
                        onClick = { editor.removeCustom(pkg) },
                        danger = true,
                    )
                },
            )
        }
        if (editor.customTargets.isNotEmpty()) CouiDivider()
        CouiRow(
            title = "添加自定义包名",
            summary = "手动输入包名后加入生效集合",
            onClick = { showAddDialog = true },
            trailing = { CouiChevron() },
        )
    }

    CouiGroup(title = "生效状态") {
        CouiRow(
            title = "LSPosed 连接",
            summary = "模块与框架之间的 Binder 链路",
            trailing = {
                Text(
                    text = if (connected) "已连接" else "未连接",
                    style = CouiType.value,
                    color = if (connected) CouiStatus.success else CouiStatus.warning,
                )
            },
        )
        CouiDivider()
        CouiRow(
            title = "实际作用域",
            summary = if (activeScope.isEmpty()) "框架侧还没有任何目标" else activeScope.joinToString("、"),
            trailing = {
                Text(
                    text = "${activeScope.size} 个",
                    style = CouiType.value,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        CouiDivider()
        CouiRow(
            title = "覆盖情况",
            summary = when {
                effective.isEmpty() -> "生效集合为空：一个目标都不注入"
                missing.isEmpty() -> "全部目标都已覆盖"
                else -> "未覆盖：" + missing.joinToString("、")
            },
            trailing = {
                Text(
                    text = "${covered.size}/${effective.size}",
                    style = CouiType.value,
                    color = if (missing.isEmpty() && effective.isNotEmpty()) CouiStatus.success else CouiStatus.warning,
                )
            },
        )
    }

    CouiPrimaryButton(
        text = if (connected) "申请作用域" else "先在 LSPosed 里启用模块",
        onClick = { editor.requestScope() },
        enabled = connected && effective.isNotEmpty(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CouiDimen.pagePadding, vertical = CouiDimen.cardGap),
    )

    if (showAddDialog) {
        CouiInputDialog(
            title = "添加自定义包名",
            label = "包名（如 com.example.app）",
            initialValue = "",
            confirmLabel = "添加",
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
            confirmEnabled = { it.trim().isNotEmpty() },
        )
    }
}

@Composable
internal fun CouiChevron() {
    Icon(
        imageVector = Icons.Filled.ChevronRight,
        contentDescription = null,
        tint = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.size(16.dp),
    )
}

private fun fmt(value: Double, decimals: Int, suffix: String): String =
    String.format(Locale.US, "%.${decimals}f%s", value, suffix)
