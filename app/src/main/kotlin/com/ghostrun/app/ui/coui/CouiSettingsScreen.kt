package com.ghostrun.app.ui.coui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.WifiBlockMode
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.app.ui.settings.SettingsState
import com.ghostrun.core.sim.HeartRateProfile
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import com.itos.coui.theme.CouiTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * COUI 设置页：**一页到底**的分组设置，不再照搬 MD3E 的「分类入口卡 + 六个子页」。
 *
 * 这是 COUI 与 MD3E 结构差异最明显的地方：ColorOS 的设置就是一条长列表，
 * 分组标题 + 白卡 + 行内控件；返回只发生在离开设置页，不存在二级 stage。
 */
@Composable
internal fun CouiSettingsScreen(
    state: SettingsState,
    actions: SettingsActions,
    scrollState: ScrollState = rememberScrollState(),
) {
    val config = state.config
    val hrParams = config.heartRateProfile.toParams(config.heartRateJitterScale)
    val speedLimitEnabled = config.hasMaxSpeed()
    val isInfiniteLoop = SettingsMath.isInfiniteLoop(config.loopCount)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 96.dp),
    ) {
        CouiPageTitle(
            title = "设置",
            subtitle = "配速、心率、GNSS、反检测与外观",
        )

        // ---------------- 配速 ----------------
        CouiGroup(title = "配速", footer = "速度 = 步频 / 60 × 步幅；限速同时约束滑条顶端与联动推进。") {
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

        // ---------------- 心率 ----------------
        CouiGroup(title = "心率") {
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

        // ---------------- GNSS ----------------
        CouiGroup(title = "GNSS 仿真噪声") {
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

        // ---------------- WiFi ----------------
        CouiGroup(title = "反检测（WiFi）") {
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

        // ---------------- 外观 ----------------
        CouiGroup(title = "外观", footer = "三套界面完全独立；当前是 COUI（ColorOS 17 / COUI-Kit）。") {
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
                },
                subtitle = "控制全局界面明暗配色",
                options = listOf(
                    "跟随系统" to "随系统深色模式自动切换",
                    "浅色" to "始终使用浅色配色",
                    "深色" to "始终使用深色配色",
                ),
                onSelect = { idx ->
                    actions.onThemeModeChange(
                        when (idx) {
                            0 -> AppThemeMode.SYSTEM
                            1 -> AppThemeMode.LIGHT
                            else -> AppThemeMode.DARK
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
                title = "日志 WebDAV 上传（规划中）",
                summary = "后续支持模拟日志归档与 WebDAV 同步；当前版本未接入。",
            )
        }

        // ---------------- 关于 ----------------
        val context = LocalContext.current
        val uriHandler = LocalUriHandler.current
        CouiGroup(title = "关于", footer = "GhostRun 以 GPL-3.0 许可发布 · 构建 ${BuildConfig.BUILD_TIME}") {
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

        CouiGroup(title = "引导") {
            CouiRow(
                title = "首次启动引导",
                summary = "重新查看权限、作用域与定位残留说明",
                icon = Icons.Filled.Speed,
                onClick = actions.onOpenOobe,
                trailing = { CouiChevron() },
            )
        }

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
        Spacer(modifier = Modifier.height(96.dp))
    }
}

@Composable
private fun CouiChevron() {
    Icon(
        imageVector = Icons.Filled.ChevronRight,
        contentDescription = null,
        tint = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.size(16.dp),
    )
}

private fun fmt(value: Double, decimals: Int, suffix: String): String =
    String.format(Locale.US, "%.${decimals}f%s", value, suffix)
