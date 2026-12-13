package com.ghostrun.app.ui.m3e

import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ghostrun.app.home.ColorOsEntry
import com.ghostrun.app.home.ColorOsSettings
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.app.home.HyperOsEntry
import com.ghostrun.app.home.HyperOsSettings
import com.ghostrun.app.root.RootChecker
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.service.LiveUpdate
import com.ghostrun.app.xposed.ScopeTargets
import com.ghostrun.app.xposed.XposedManager

/**
 * MD3E 版权限引导页。
 *
 * Miuix 侧早就有这个二级页，MD3E 侧一直把「权限引导」入口错绑到「申请定位权限」，
 * 切到 MD3E 主题就点不到引导页。这里按同样的信息层级补齐：
 * 核心权限 → HyperOS 系统设置（仅小米系）→ 增强能力（可选）。
 *
 * 「应用信息 / 开发者选项」这类纯跳转入口不放这里（属于系统设置页的职责），
 * 但 HyperOS 的省电策略 / 自启动 / 后台弹出界面是系统级保活开关，
 * 不跳过去手动打开，模拟服务会被系统清掉，所以单列一组。
 */
@Composable
internal fun M3ePermissionGuideScreen(
    checks: List<EnvCheck>,
    onBack: () -> Unit,
    onRequestLocation: () -> Unit,
    onRequestMock: () -> Unit,
    scrollState: ScrollState,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = M3eSpace.d20, vertical = M3eSpace.d12),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d12),
    ) {
        M3eRow(
            title = "权限引导",
            subtitle = "按顺序完成下列授权，GhostRun 才能正常使用定位模拟与注入能力。",
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            onClick = onBack,
        )

        M3eSectionLabel("核心权限")
        M3eCard {
            M3eGuideRow(
                icon = Icons.Filled.Info,
                title = "定位权限",
                subtitle = "精确定位权限，用于显示当前位置、绘制路线与录制真实轨迹。",
                status = statusOf(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
                actionText = "去授予",
                onAction = onRequestLocation,
            )
            M3eDivider()
            M3eGuideRow(
                icon = Icons.Filled.Settings,
                title = "模拟位置权限",
                subtitle = "开发者选项 → 选择模拟位置应用 → GhostRun。",
                status = statusOf(checks, EnvironmentChecker.ID_MOCK_PERMISSION),
                actionText = "去设置",
                onAction = onRequestMock,
            )
        }

        if (HyperOsSettings.isHyperOs()) {
            M3eSectionLabel("HyperOS 4 系统设置（可选，不强制授权）")
            M3eCard {
                M3eGuideRow(
                    icon = Icons.Filled.BatterySaver,
                    title = "省电策略",
                    subtitle = "设为「无限制」，避免息屏后模拟服务被系统清理。路径：应用信息 → 省电策略。",
                    status = statusOf(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                    actionText = "去设置",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.BATTERY_SAVER) },
                )
                M3eDivider()
                M3eGuideRow(
                    icon = Icons.Filled.Autorenew,
                    title = "自启动",
                    subtitle = "允许开机或进程被清理后由系统拉起，模拟中断后可自动恢复。",
                    status = null,
                    actionText = "去开启",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.AUTOSTART) },
                )
                M3eDivider()
                M3eGuideRow(
                    icon = Icons.Filled.PictureInPictureAlt,
                    title = "后台弹出页面",
                    subtitle = "HyperOS 的「后台弹出界面」开关，后台拉起界面时需要；按系统实际文案为准。",
                    status = null,
                    actionText = "去开启",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.BACKGROUND_POPUP) },
                )
            }
        }

        if (ColorOsSettings.isColorOs()) {
            var liveStatus by remember { mutableStateOf(LiveUpdate.status(context)) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                liveStatus = LiveUpdate.status(context)
            }
            val fluidStatus = when (liveStatus) {
                LiveUpdate.Status.GRANTED -> EnvStatus.OK
                LiveUpdate.Status.DENIED -> EnvStatus.PENDING
                LiveUpdate.Status.UNSUPPORTED -> null
            }
            val fluidSubtitle = when (liveStatus) {
                LiveUpdate.Status.GRANTED -> "已开启：模拟与录制时将自动以流体云胶囊与卡片展示。"
                LiveUpdate.Status.DENIED -> "在系统通知设置中允许本应用的「流体云 / 实时活动」，模拟与录制才会显示胶囊。"
                LiveUpdate.Status.UNSUPPORTED -> "需要 Android 16（ColorOS 16+）才能接入开放流体云通道；低版本将使用普通常驻通知。"
            }
            M3eSectionLabel("ColorOS 系统设置（可选）")
            M3eCard {
                M3eGuideRow(
                    icon = Icons.Filled.Notifications,
                    title = "流体云 / 实况通知",
                    subtitle = fluidSubtitle,
                    status = fluidStatus,
                    actionText = "去设置",
                    optional = true,
                    onAction = { ColorOsSettings.open(context, ColorOsEntry.FLUID_CLOUD) },
                )
                M3eDivider()
                M3eGuideRow(
                    icon = Icons.Filled.BatterySaver,
                    title = "耗电管理",
                    subtitle = "设为「允许完全后台行为」，避免息屏后模拟服务被系统清理。",
                    status = statusOf(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                    actionText = "去设置",
                    optional = true,
                    onAction = { ColorOsSettings.open(context, ColorOsEntry.BATTERY) },
                )
                M3eDivider()
                M3eGuideRow(
                    icon = Icons.Filled.Autorenew,
                    title = "允许自启动",
                    subtitle = "允许进程被系统清理后自动恢复模拟与通知状态。",
                    status = null,
                    actionText = "去开启",
                    optional = true,
                    onAction = { ColorOsSettings.open(context, ColorOsEntry.AUTOSTART) },
                )
            }
        }

        M3eSectionLabel("增强能力（可选）")
        M3eCard {
            M3eGuideRow(
                icon = Icons.Filled.Security,
                title = "Root 权限",
                subtitle = "用于更稳定地模拟步数、心率及自动授权（非必选，无 Root 也能模拟定位）。",
                status = statusOf(checks, EnvironmentChecker.ID_ROOT),
                actionText = "申请授权",
                onAction = { RootChecker.requestRoot { } },
            )
            M3eDivider()
            M3eGuideRow(
                icon = Icons.Filled.Layers,
                title = "目标应用授权",
                subtitle = "向 LSPosed 申请对「设置 → 目标应用管理」中勾选的运动 App 生效。",
                status = statusOf(checks, EnvironmentChecker.ID_SCOPE),
                actionText = "申请加入",
                onAction = {
                    val targets = ScopeTargets.effective(SettingsStore(context))
                    if (targets.isEmpty()) {
                        android.widget.Toast.makeText(
                            context,
                            "未选择目标应用，请先在 设置 → 目标应用管理 里勾选",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        XposedManager.requestScope(targets.toList()) { _, _ -> }
                    }
                },
            )
            M3eDivider()
            M3eGuideRow(
                icon = Icons.Filled.RestartAlt,
                title = "功能即时生效（热重载）",
                subtitle = "更新 GhostRun 后点击此项，无需重启运动 App 即可刷新模块功能（需框架支持）。",
                status = null,
                actionText = "立即重载",
                onAction = {
                    XposedManager.hotReloadRunningTargets { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                },
            )
        }
    }
}

@Composable
private fun M3eGuideRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    status: EnvStatus?,
    actionText: String,
    optional: Boolean = false,
    onAction: () -> Unit,
) {
    M3eRow(
        title = title,
        subtitle = if (optional) "可选 · " + subtitle else subtitle,
        icon = icon,
        trailing = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                M3eDot(
                    color = if (optional && status != EnvStatus.OK) {
                        M3eStatus.neutral
                    } else {
                        m3eStatusColor(status)
                    },
                )
                M3ePillButton(
                    text = actionText,
                    onClick = onAction,
                    primary = !optional,
                    horizontalPadding = M3eSpace.d14,
                    modifier = Modifier.padding(top = M3eSpace.d6),
                )
            }
        },
    )
}

@Composable
private fun m3eStatusColor(status: EnvStatus?): androidx.compose.ui.graphics.Color = when (status) {
    EnvStatus.OK -> M3eStatus.success
    EnvStatus.WARN, EnvStatus.PENDING -> M3eStatus.warning
    EnvStatus.ERROR -> M3eStatus.error
    null -> M3eStatus.neutral
}

private fun statusOf(checks: List<EnvCheck>, id: String): EnvStatus =
    checks.firstOrNull { it.id == id }?.status ?: EnvStatus.PENDING
