package com.ghostrun.app.ui.coui

import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import com.ghostrun.app.service.LiveUpdate
import com.ghostrun.app.xposed.PresetTargets
import com.ghostrun.app.xposed.XposedManager
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/**
 * COUI 权限引导：TopAppBar + 官方 Group/Item。
 *
 * 每个权限项都是一行：图标、标题、说明 + 状态摘要、行尾动作。
 * 状态用文字和语义色表达，不再用自定义圆点 + 大块彩色背景。
 */
@Composable
internal fun CouiPermissionGuideScreen(
    checks: List<EnvCheck>,
    onBack: () -> Unit,
    onRequestLocation: () -> Unit,
    onRequestMock: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
) {
    val context = LocalContext.current
    CouiPageScaffold(title = "权限引导", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .couiVerticalScroll(scrollState)
                .padding(bottom = 112.dp),
        ) {
            CouiText(
                text = "按顺序完成下列授权，GhostRun 才能正常使用定位模拟与注入能力。标注「可选」的项不阻塞基础模拟。",
                kind = CouiTextKind.GroupFooter,
                color = CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
            )

            Group(title = "核心权限") {
                CouiGuideItem(
                    icon = Icons.Filled.Info,
                    title = "定位权限",
                    subtitle = "精确定位权限，用于显示当前位置、绘制路线与录制真实轨迹。",
                    status = statusOf(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
                    actionText = "去授予",
                    onAction = onRequestLocation,
                )
                Divider(startIndent = 56.dp)
                CouiGuideItem(
                    icon = Icons.Filled.Settings,
                    title = "模拟位置权限",
                    subtitle = "开发者选项 → 选择模拟位置应用 → GhostRun。",
                    status = statusOf(checks, EnvironmentChecker.ID_MOCK_PERMISSION),
                    actionText = "去设置",
                    onAction = onRequestMock,
                )
            }

            if (HyperOsSettings.isHyperOs()) {
                Group(title = "HyperOS 系统设置（可选，不强制授权）") {
                    CouiGuideItem(
                        icon = Icons.Filled.BatterySaver,
                        title = "省电策略",
                        subtitle = "设为「无限制」，避免息屏后模拟服务被系统清理。路径：应用信息 → 省电策略。",
                        status = statusOf(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                        actionText = "去设置",
                        optional = true,
                    ) { HyperOsSettings.open(context, HyperOsEntry.BATTERY_SAVER) }
                    Divider(startIndent = 56.dp)
                    CouiGuideItem(
                        icon = Icons.Filled.Autorenew,
                        title = "自启动",
                        subtitle = "允许开机或进程被清理后由系统拉起，模拟中断后可自动恢复。",
                        status = null,
                        actionText = "去开启",
                        optional = true,
                    ) { HyperOsSettings.open(context, HyperOsEntry.AUTOSTART) }
                    Divider(startIndent = 56.dp)
                    CouiGuideItem(
                        icon = Icons.Filled.PictureInPictureAlt,
                        title = "后台弹出页面",
                        subtitle = "HyperOS 的「后台弹出界面」开关，后台拉起界面时需要；按系统实际文案为准。",
                        status = null,
                        actionText = "去开启",
                        optional = true,
                    ) { HyperOsSettings.open(context, HyperOsEntry.BACKGROUND_POPUP) }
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
                Group(title = "ColorOS 系统设置（可选）") {
                    CouiGuideItem(
                        icon = Icons.Filled.Notifications,
                        title = "流体云 / 实况通知",
                        subtitle = fluidSubtitle,
                        status = fluidStatus,
                        actionText = "去设置",
                        optional = true,
                    ) { ColorOsSettings.open(context, ColorOsEntry.FLUID_CLOUD) }
                    Divider(startIndent = 56.dp)
                    CouiGuideItem(
                        icon = Icons.Filled.BatterySaver,
                        title = "耗电管理",
                        subtitle = "设为「允许完全后台行为」，避免息屏后模拟服务被系统清理。",
                        status = statusOf(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                        actionText = "去设置",
                        optional = true,
                    ) { ColorOsSettings.open(context, ColorOsEntry.BATTERY) }
                    Divider(startIndent = 56.dp)
                    CouiGuideItem(
                        icon = Icons.Filled.Autorenew,
                        title = "允许自启动",
                        subtitle = "允许进程被系统清理后自动恢复模拟与通知状态。",
                        status = null,
                        actionText = "去开启",
                        optional = true,
                    ) { ColorOsSettings.open(context, ColorOsEntry.AUTOSTART) }
                }
            }

            Group(title = "增强能力（可选）") {
                CouiGuideItem(
                    icon = Icons.Filled.Security,
                    title = "Root 权限",
                    subtitle = "用于更稳定地模拟步数、心率及自动授权（非必选，无 Root 也能模拟定位）。",
                    status = statusOf(checks, EnvironmentChecker.ID_ROOT),
                    actionText = "申请授权",
                    optional = true,
                ) { RootChecker.requestRoot { } }
                Divider(startIndent = 56.dp)
                CouiGuideItem(
                    icon = Icons.Filled.Layers,
                    title = "目标应用（${PresetTargets.TARGET_YUNZHI}）",
                    subtitle = "向 LSPosed 申请对「云职体育」生效，开启后步频与心率模拟才会作用于它。",
                    status = statusOf(checks, EnvironmentChecker.ID_SCOPE),
                    actionText = "申请加入",
                    optional = true,
                ) { XposedManager.requestScope(listOf(PresetTargets.TARGET_YUNZHI)) { _, _ -> } }
                Divider(startIndent = 56.dp)
                CouiGuideItem(
                    icon = Icons.Filled.RestartAlt,
                    title = "功能即时生效（热重载）",
                    subtitle = "更新 GhostRun 后点击此项，无需重启运动 App 即可刷新模块功能（需框架支持）。",
                    status = null,
                    actionText = "立即重载",
                    optional = true,
                ) {
                    XposedManager.hotReloadRunningTargets { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}

@Composable
private fun CouiGuideItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    status: EnvStatus?,
    actionText: String,
    optional: Boolean = false,
    onAction: () -> Unit,
) {
    val statusText = when {
        optional && status != EnvStatus.OK -> "可选"
        status == null -> "手动确认"
        else -> when (status) {
            EnvStatus.OK -> "已完成"
            EnvStatus.ERROR -> "未授权"
            EnvStatus.WARN -> "建议处理"
            EnvStatus.PENDING -> "待检测"
        }
    }
    val statusColor = when {
        optional && status != EnvStatus.OK -> CouiTheme.colorScheme.onSurfaceVariant
        else -> status.couiGuideColor
    }
    Item(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 12.dp,
        ),
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CouiTheme.colorScheme.accent,
                modifier = Modifier.size(24.dp),
            )
        },
        title = { CouiText(text = title, kind = CouiTextKind.ItemTitle) },
        summary = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CouiText(
                    text = subtitle,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (status != null) {
                        Icon(
                            imageVector = statusGlyph(status),
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    CouiText(
                        text = statusText,
                        kind = CouiTextKind.GroupFooter,
                        color = statusColor,
                    )
                }
            }
        },
        trailing = {
            Button(
                text = actionText,
                onClick = onAction,
                style = if (optional) CouiButtonStyle.Secondary else CouiButtonStyle.Primary,
                modifier = Modifier.widthIn(min = 88.dp),
            )
        },
    )
}

private fun statusGlyph(status: EnvStatus): ImageVector = when (status) {
    EnvStatus.OK -> Icons.Filled.CheckCircle
    EnvStatus.ERROR -> Icons.Filled.Close
    EnvStatus.WARN, EnvStatus.PENDING -> Icons.Filled.WarningAmber
}

private val EnvStatus?.couiGuideColor: Color
    @Composable get() = when (this) {
        EnvStatus.OK -> CouiStatus.success
        EnvStatus.WARN, EnvStatus.PENDING -> CouiStatus.warning
        EnvStatus.ERROR -> CouiStatus.error
        null -> CouiTheme.colorScheme.onSurfaceVariant
    }

private fun statusOf(checks: List<EnvCheck>, id: String): EnvStatus =
    checks.firstOrNull { it.id == id }?.status ?: EnvStatus.PENDING
