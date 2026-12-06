package com.ghostrun.app.ui.miuix

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.core.sim.HeartRateProfile
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SimulationConfig
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Miuix 设置页：主页只列分类卡片，点击分类进入全屏子页（非 Tab、非折叠）。
 *
 * - stage 0 = 设置主页（标题 + 分类卡片列表）
 * - stage 1..5 = 分类子页（返回箭头 + 分类标题 + 该分类原分组内容）
 * - stage 6 = 关于（应用名称、版本、说明与相关入口）
 * - 分类：1 配速、2 心率、3 GNSS 仿真噪声、4 反检测（WiFi）、5 外观、6 关于
 *
 * stage 由 MainScreen 持有：系统手势返回与子页左上角按钮都通过
 * onStageChange(0) 退回设置主页，避免手势返回绕过子页层级直接跳首页。
 */
@Composable
internal fun MiuixSettingsScreen(
    config: SimulationConfig,
    heartRateStrategy: HeartRateStrategy,
    lastEnabledMaxSpeedMps: Float,
    themeMode: AppThemeMode,
    uiTheme: AppUiTheme,
    wifiBlockMode: WifiBlockMode,
    stage: Int,
    onStageChange: (Int) -> Unit,
    onOpenPermissionGuide: () -> Unit,
    onConfigChange: (SimulationConfig) -> Unit,
    onHeartRateStrategyChange: (HeartRateStrategy) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onUiThemeChange: (AppUiTheme) -> Unit,
    onWifiBlockModeChange: (WifiBlockMode) -> Unit,
) {
    when (stage) {
        1 -> SettingsSubPage(title = "配速", onBack = { onStageChange(0) }) {
            PacingSection(
                config = config,
                lastEnabledMaxSpeedMps = lastEnabledMaxSpeedMps,
                onConfigChange = onConfigChange,
            )
        }

        2 -> SettingsSubPage(title = "心率", onBack = { onStageChange(0) }) {
            HeartRateSection(
                config = config,
                heartRateStrategy = heartRateStrategy,
                onConfigChange = onConfigChange,
                onHeartRateStrategyChange = onHeartRateStrategyChange,
            )
        }

        3 -> SettingsSubPage(title = "GNSS 仿真噪声", onBack = { onStageChange(0) }) {
            GnssSection(config = config, onConfigChange = onConfigChange)
        }

        4 -> SettingsSubPage(title = "反检测（WiFi）", onBack = { onStageChange(0) }) {
            WifiSection(
                wifiBlockMode = wifiBlockMode,
                onWifiBlockModeChange = onWifiBlockModeChange,
            )
        }

        5 -> SettingsSubPage(title = "外观", onBack = { onStageChange(0) }) {
            AppearanceSection(
                themeMode = themeMode,
                uiTheme = uiTheme,
                onThemeModeChange = onThemeModeChange,
                onUiThemeChange = onUiThemeChange,
            )
        }

        6 -> SettingsSubPage(title = "关于", onBack = { onStageChange(0) }) {
            AboutScreen(onOpenPermissionGuide = onOpenPermissionGuide)
        }

        else -> SettingsHome(onOpenCategory = onStageChange)
    }
}

/** 设置主页：标题 + 分类卡片列表（前置 icon + 标题 + 副说明 + 右侧 chevron）。 */
@Composable
private fun SettingsHome(onOpenCategory: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "设置",
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp),
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsCategoryRow(
                    icon = Icons.Filled.Speed,
                    title = "配速",
                    subtitle = "安全限速、默认配速模式、步频步幅与圈数",
                    onClick = { onOpenCategory(1) },
                )
                SettingsDivider()
                SettingsCategoryRow(
                    icon = Icons.Filled.Favorite,
                    title = "心率",
                    subtitle = "体质预设、Health Connect 拦截策略与生理微扰",
                    onClick = { onOpenCategory(2) },
                )
                SettingsDivider()
                SettingsCategoryRow(
                    icon = Icons.Filled.GpsFixed,
                    title = "GNSS 仿真噪声",
                    subtitle = "卫星数、横向与海拔抖动、抖动方向",
                    onClick = { onOpenCategory(3) },
                )
                SettingsDivider()
                SettingsCategoryRow(
                    icon = Icons.Filled.Wifi,
                    title = "反检测（WiFi）",
                    subtitle = "模拟运行时的 WiFi 处理策略",
                    onClick = { onOpenCategory(4) },
                )
                SettingsDivider()
                SettingsCategoryRow(
                    icon = Icons.Filled.Palette,
                    title = "外观",
                    subtitle = "界面风格、主题明暗配色",
                    onClick = { onOpenCategory(5) },
                )
                SettingsDivider()
                SettingsCategoryRow(
                    icon = Icons.Filled.Info,
                    title = "关于",
                    subtitle = "应用名称、版本信息与相关入口",
                    onClick = { onOpenCategory(6) },
                )
            }
        }
    }
}

/** 关于页：应用名称、版本、简要说明与相关入口。沿用设置主页的 Card / 列表行，风格一致。 */
@Composable
private fun AboutScreen(onOpenPermissionGuide: () -> Unit) {
    val context = LocalContext.current

    fun openAppInfo() {
        context.startActivity(
            Intent(
                AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.packageName),
            )
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = "GhostRun",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "版本 ${BuildConfig.VERSION_NAME}",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
                HorizontalDivider(color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.08f))
                Text(
                    text = "GhostRun 是基于 LSPosed 注入与高德地图能力的运行环境辅助工具，提供路径编辑、轨迹模拟、设备自检与权限引导。",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 13.sp,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsCategoryRow(
                    icon = Icons.Filled.Info,
                    title = "权限引导",
                    subtitle = "查看并申请运行所需的系统权限",
                    onClick = onOpenPermissionGuide,
                )
                SettingsDivider()
                SettingsCategoryRow(
                    icon = Icons.Filled.Settings,
                    title = "应用信息",
                    subtitle = "在系统设置中查看权限与存储占用",
                    onClick = { openAppInfo() },
                )
            }
        }
    }
}

/** 分类子页外壳：左上返回箭头 + 分类标题 + 该分类内容。 */
@Composable
private fun SettingsSubPage(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MiuixCircularBackButton(onClick = onBack)
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        content()
    }
}

/** 分类列表行：前置 icon + 标题 + 副说明 + 右侧 chevron。 */
@Composable
private fun SettingsCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp),
        )
    }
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
    val isInfiniteLoop = config.loopCount >= INFINITE_LOOP_THRESHOLD

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsSwitchRow(
                title = "启用全局速度上限",
                subtitle = if (speedLimitEnabled) {
                    "同时约束速度、步频反推与联动推进，并作为模拟页速度滑条顶端"
                } else {
                    "已关闭限速（0 = 不限），模拟页速度滑条顶端扩展至 ${fmt(SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS, 1, " m/s")}"
                },
                checked = speedLimitEnabled,
                onCheckedChange = { enabled ->
                    val nextMax = if (enabled) lastEnabledMaxSpeedMps.toDouble().coerceIn(MIN_MAX_SPEED, MAX_MAX_SPEED) else 0.0
                    onConfigChange(config.copy(maxSpeedMps = nextMax))
                },
            )

            if (speedLimitEnabled) {
                SettingsSliderItem(
                    label = "速度上限",
                    valueText = "${fmt(config.maxSpeedMps, 1, " m/s")} (${fmt(config.maxSpeedMps * 3.6, 1, " km/h")})",
                    fraction = ((config.maxSpeedMps - MIN_MAX_SPEED) / (MAX_MAX_SPEED - MIN_MAX_SPEED)).coerceIn(0.0, 1.0),
                    onFractionChange = { f ->
                        val raw = MIN_MAX_SPEED + (MAX_MAX_SPEED - MIN_MAX_SPEED) * f
                        val stepped = ((raw * 10.0).roundToInt() / 10.0).coerceIn(MIN_MAX_SPEED, MAX_MAX_SPEED)
                        onConfigChange(config.copy(maxSpeedMps = stepped))
                    },
                )
            }

            SettingsDivider()

            SettingsPickerRow(
                title = "默认配速模式",
                selectedLabel = if (config.pacingMode == PacingMode.CADENCE) "步频优先" else "速度优先",
                subtitle = "恒等关系：速度 = 步频 / 60 × 步幅，当前推导 ${fmt(config.speedForCadence(config.baseCadenceSpm), 2, " m/s")}",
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
                fraction = ((config.baseCadenceSpm - MIN_CADENCE) / (MAX_CADENCE - MIN_CADENCE)).coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    val cadence = (MIN_CADENCE + (MAX_CADENCE - MIN_CADENCE) * f).roundToInt().toDouble()
                    onConfigChange(config.copy(baseCadenceSpm = cadence))
                },
            )

            SettingsSliderItem(
                label = "默认步幅",
                valueText = fmt(config.strideMeters, 2, " m"),
                fraction = ((config.strideMeters - MIN_STRIDE) / (MAX_STRIDE - MIN_STRIDE)).coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    val raw = MIN_STRIDE + (MAX_STRIDE - MIN_STRIDE) * f
                    val stepped = ((raw * 100.0).roundToInt() / 100.0).coerceIn(MIN_STRIDE, MAX_STRIDE)
                    onConfigChange(config.copy(strideMeters = stepped))
                },
            )

            SettingsDivider()

            SettingsSwitchRow(
                title = "无限跑模式",
                subtitle = "跑完当前路线后自动从起点继续，直到手动停止",
                checked = isInfiniteLoop,
                onCheckedChange = { infinite ->
                    val loops = if (infinite) Int.MAX_VALUE else 1
                    onConfigChange(config.copy(loopCount = loops))
                },
            )

            if (!isInfiniteLoop) {
                SettingsSliderItem(
                    label = "默认圈数",
                    valueText = "${config.loopCount} 圈",
                    fraction = ((config.loopCount - 1).toDouble() / (MAX_LOOPS - 1)).coerceIn(0.0, 1.0),
                    onFractionChange = { f ->
                        val loops = (1 + (f * (MAX_LOOPS - 1)).roundToInt()).coerceIn(1, MAX_LOOPS)
                        onConfigChange(config.copy(loopCount = loops))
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
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsPickerRow(
                title = "体质预设",
                selectedLabel = if (config.heartRateProfile == HeartRateProfile.STANDARD) "一般体质" else "体质较差",
                subtitle = "静息 ${hrParams.restingHrBpm.roundToInt()} · 基准稳态 ${hrParams.baseSteadyHrBpm.roundToInt()} bpm · 爬升 τ=${hrParams.tauRiseSeconds.roundToInt()}s / 恢复 τ=${hrParams.tauFallSeconds.roundToInt()}s · 漂移上限 +${hrParams.maxDriftBpm.roundToInt()} bpm",
                options = listOf(
                    "一般体质" to "健康青年/大学生，中等有氧基础",
                    "体质较差" to "静息心率偏高、恢复更慢、漂移更早",
                ),
                onSelect = { idx ->
                    val profile = if (idx == 0) HeartRateProfile.STANDARD else HeartRateProfile.LOW_FITNESS
                    onConfigChange(config.copy(heartRateProfile = profile))
                },
            )

            SettingsDivider()

            val strategySummary = when (heartRateStrategy) {
                HeartRateStrategy.SMART_PROTECT -> "仅当外设写入静息心率时原地替换为拟合运动心率（推荐）。"
                HeartRateStrategy.FORCE_INJECT -> "即使无穿戴记录也构造同源拟合心率曲线返回。"
                HeartRateStrategy.DISABLED -> "关闭 Health Connect 心率拦截，仅本地模拟计算。"
            }
            SettingsPickerRow(
                title = "Health Connect 拦截策略",
                selectedLabel = when (heartRateStrategy) {
                    HeartRateStrategy.SMART_PROTECT -> "智能防护"
                    HeartRateStrategy.FORCE_INJECT -> "强制注入"
                    HeartRateStrategy.DISABLED -> "关闭"
                },
                subtitle = strategySummary,
                options = listOf(
                    "智能防护" to "仅当外设写入静息心率时原地替换为拟合运动心率（推荐）",
                    "强制注入" to "即使无穿戴记录也构造同源拟合心率曲线返回",
                    "关闭" to "关闭 Health Connect 心率拦截，仅本地模拟计算",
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

            SettingsDivider()

            SettingsSliderItem(
                label = "生理微扰强度",
                valueText = if (config.heartRateJitterScale <= 0.01) "关闭 (0.0x)" else fmt(config.heartRateJitterScale, 2, "x"),
                fraction = (config.heartRateJitterScale / 2.0).coerceIn(0.0, 1.0),
                hint = "控制 RSA 呼吸窦性波动与高斯微扰幅度（0 = 平滑输出，1.0 = 默认）",
                onFractionChange = { f ->
                    val scaled = ((f * 20.0).roundToInt() / 10.0).coerceIn(0.0, 2.0)
                    onConfigChange(config.copy(heartRateJitterScale = scaled))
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
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsSliderItem(
                label = "卫星数抖动",
                valueText = "${(config.gnssSatelliteJitterRatio * 100).roundToInt()}%",
                fraction = config.gnssSatelliteJitterRatio.coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    val stepped = ((f * 100.0).roundToInt() / 100.0).coerceIn(0.0, 1.0)
                    onConfigChange(config.copy(gnssSatelliteJitterRatio = stepped))
                },
            )
            SettingsSliderItem(
                label = "轨迹横向抖动",
                valueText = fmt(config.pathJitterMeters, 1, " m"),
                fraction = (config.pathJitterMeters / MAX_PATH_JITTER).coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    val stepped = ((f * MAX_PATH_JITTER * 10.0).roundToInt() / 10.0).coerceIn(0.0, MAX_PATH_JITTER)
                    onConfigChange(config.copy(pathJitterMeters = stepped))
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
                fraction = (config.altitudeJitterMeters / MAX_ALT_JITTER).coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    val stepped = ((f * MAX_ALT_JITTER * 10.0).roundToInt() / 10.0).coerceIn(0.0, MAX_ALT_JITTER)
                    onConfigChange(config.copy(altitudeJitterMeters = stepped))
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
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsPickerRow(
                title = "模拟时 WiFi",
                selectedLabel = when (wifiBlockMode) {
                    WifiBlockMode.OFF -> "不处理"
                    WifiBlockMode.SYSTEM_OFF -> "系统关闭WiFi"
                    WifiBlockMode.HOOK_TARGET -> "仅对目标App隐藏"
                },
                subtitle = "系统关闭最稳（需root，影响整机）；仅隐藏为目标App伪装WiFi断开（实验）",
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
// 分类 5：外观
// ---------------------------------------------------------------------------

@Composable
private fun AppearanceSection(
    themeMode: AppThemeMode,
    uiTheme: AppUiTheme,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onUiThemeChange: (AppUiTheme) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsPickerRow(
                title = "界面风格",
                selectedLabel = when (uiTheme) {
                    AppUiTheme.MIUIX -> "Miuix"
                    AppUiTheme.MD3E -> "MD3E"
                },
                subtitle = "切换后立即生效，偏好会保留到下次启动",
                options = listOf(
                    "Miuix" to "完整 Miuix 界面（默认）",
                    "MD3E" to "Material 3 简版界面",
                ),
                onSelect = { idx ->
                    onUiThemeChange(if (idx == 0) AppUiTheme.MIUIX else AppUiTheme.MD3E)
                },
            )

            SettingsDivider()

            SettingsPickerRow(
                title = "主题外观",
                selectedLabel = when (themeMode) {
                    AppThemeMode.SYSTEM -> "跟随系统"
                    AppThemeMode.LIGHT -> "浅色"
                    AppThemeMode.DARK -> "深色"
                },
                subtitle = "控制全局 Miuix 界面明暗配色",
                options = listOf(
                    "跟随系统" to "随系统深色模式自动切换",
                    "浅色" to "始终使用浅色配色",
                    "深色" to "始终使用深色配色",
                ),
                onSelect = { idx ->
                    val next = when (idx) {
                        0 -> AppThemeMode.SYSTEM
                        1 -> AppThemeMode.LIGHT
                        else -> AppThemeMode.DARK
                    }
                    onThemeModeChange(next)
                },
            )

            SettingsDivider()

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "日志 WebDAV 上传（规划中）",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "后续将支持模拟日志归档与 WebDAV 同步；当前环境诊断开关位于「首页」。",
                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 通用控件
// ---------------------------------------------------------------------------

/**
 * 点击弹出单选的选择器行：收起态一行（title 左 / 当前值中右 / chevron 右），
 * 点击后弹出 [Dialog]，纵向列出全部选项（文案完整显示、可带副说明、当前项蓝色 + 勾）。
 *
 * @param options 每项为 (显示文案, 可选副说明)。
 */
@Composable
private fun SettingsPickerRow(
    title: String,
    selectedLabel: String,
    subtitle: String,
    options: List<Pair<String, String?>>,
    onSelect: (Int) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    val selectedIndex = options.indexOfFirst { it.first == selectedLabel }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { showPicker = true }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        }
        Text(
            text = selectedLabel,
            color = MiuixTheme.colorScheme.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(end = 4.dp),
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp),
        )
    }

    if (showPicker) {
        SettingsPickerDialog(
            options = options,
            selectedIndex = selectedIndex,
            onDismiss = { showPicker = false },
            onSelect = { idx ->
                showPicker = false
                onSelect(idx)
            },
        )
    }
}

/** 单选弹层：圆角 Card 内纵向列出选项。 */
@Composable
private fun SettingsPickerDialog(
    options: List<Pair<String, String?>>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                options.forEachIndexed { index, option ->
                    val selected = index == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onSelect(index) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = option.first,
                                color = if (selected) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onBackground
                                },
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            val desc = option.second
                            if (!desc.isNullOrBlank()) {
                                Text(
                                    text = desc,
                                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsSliderItem(
    label: String,
    valueText: String,
    fraction: Double,
    hint: String? = null,
    onFractionChange: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = valueText,
                color = MiuixTheme.colorScheme.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = fraction.toFloat().coerceIn(0f, 1f),
            onValueChange = { onFractionChange(it.toDouble()) },
        )
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(MiuixTheme.colorScheme.onBackground.copy(alpha = 0.1f)),
    )
}

private fun fmt(value: Double, decimals: Int, suffix: String): String =
    String.format(Locale.US, "%.${decimals}f%s", value, suffix)

private const val MIN_MAX_SPEED = 1.0
private const val MAX_MAX_SPEED = 12.0
private const val MIN_CADENCE = 60.0
private const val MAX_CADENCE = 200.0
private const val MIN_STRIDE = 0.5
private const val MAX_STRIDE = 1.5
private const val MAX_LOOPS = 20
private const val MAX_PATH_JITTER = 3.0
private const val MAX_ALT_JITTER = 2.0
private const val INFINITE_LOOP_THRESHOLD = Int.MAX_VALUE / 2
