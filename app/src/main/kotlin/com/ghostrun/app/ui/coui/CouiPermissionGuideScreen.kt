package com.ghostrun.app.ui.coui

import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.app.home.HyperOsEntry
import com.ghostrun.app.home.HyperOsSettings
import com.ghostrun.app.root.RootChecker
import com.ghostrun.app.xposed.GhostRunModule
import com.ghostrun.app.xposed.XposedManager
import com.itos.coui.theme.CouiTheme

/**
 * COUI 权限引导页：顶部返回行 + 三个分组（核心权限 / HyperOS 保活 / 增强能力）。
 *
 * 与 MD3E 版同一套业务入口，但版式是 ColorOS 的「图标 + 两行文案 + 底部文字按钮」，
 * 状态直接用状态点 + 可选标签表达，不做 MD3 的 tonal 色块。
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 96.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDimen.pagePadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CouiIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f)) {
                androidx.compose.material3.Text(
                    text = "权限引导",
                    style = CouiType.hero,
                    color = CouiTheme.colorScheme.onSurface,
                )
                androidx.compose.material3.Text(
                    text = "按顺序完成下列授权，GhostRun 才能正常使用定位模拟与注入能力。",
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        CouiGroup(title = "核心权限") {
            CouiGuideItem(
                icon = Icons.Filled.Info,
                title = "定位权限",
                subtitle = "ACCESS_FINE_LOCATION 用于地图显示与位置能力。",
                status = statusOf(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
                actionText = "去授予",
                onAction = onRequestLocation,
            )
            CouiDivider()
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
            CouiGroup(title = "HyperOS 系统设置（可选，不强制授权）") {
                CouiGuideItem(
                    icon = Icons.Filled.BatterySaver,
                    title = "省电策略",
                    subtitle = "设为「无限制」，避免息屏后模拟服务被系统清理。路径：应用信息 → 省电策略。",
                    status = statusOf(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                    actionText = "去设置",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.BATTERY_SAVER) },
                )
                CouiDivider()
                CouiGuideItem(
                    icon = Icons.Filled.Autorenew,
                    title = "自启动",
                    subtitle = "允许开机或进程被清理后由系统拉起，模拟中断后可自动恢复。",
                    status = null,
                    actionText = "去开启",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.AUTOSTART) },
                )
                CouiDivider()
                CouiGuideItem(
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

        CouiGroup(title = "增强能力（可选）") {
            CouiGuideItem(
                icon = Icons.Filled.Security,
                title = "Root 权限",
                subtitle = "用于免重启底层注入与特权系统操作（非必选）。",
                status = statusOf(checks, EnvironmentChecker.ID_ROOT),
                actionText = "申请授权",
                onAction = { RootChecker.requestRoot { } },
            )
            CouiDivider()
            CouiGuideItem(
                icon = Icons.Filled.Layers,
                title = "作用域（${GhostRunModule.TARGET_YUNZHI}）",
                subtitle = "向 LSPosed 框架申请将目标应用（云职体育）加入注入作用域。",
                status = statusOf(checks, EnvironmentChecker.ID_SCOPE),
                actionText = "申请加入",
                onAction = { XposedManager.requestScope(listOf(GhostRunModule.TARGET_YUNZHI)) { _, _ -> } },
            )
            CouiDivider()
            CouiGuideItem(
                icon = Icons.Filled.RestartAlt,
                title = "模块热重载",
                subtitle = "模块更新后无需重启目标应用：通过 LSPosed API 102 把新代码换入已注入进程。",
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
private fun CouiGuideItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    status: EnvStatus?,
    actionText: String,
    onAction: () -> Unit,
    optional: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CouiDimen.rowPaddingH, vertical = CouiDimen.rowPaddingV),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        color = CouiTheme.colorScheme.accent.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CouiTheme.colorScheme.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                androidx.compose.material3.Text(
                    text = title,
                    style = CouiType.itemTitle,
                    color = CouiTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(3.dp))
                androidx.compose.material3.Text(
                    text = subtitle,
                    style = CouiType.itemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .background(
                        color = if (optional && status != EnvStatus.OK) CouiStatus.warning.copy(alpha = 0.5f) else status.couiGuideColor,
                        shape = CircleShape,
                    ),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (optional) {
                androidx.compose.material3.Text(
                    text = "可选",
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Spacer(modifier = Modifier.size(8.dp))
            }
            CouiTextButton(text = actionText, onClick = onAction)
        }
    }
}

private val EnvStatus?.couiGuideColor: Color
    get() = when (this) {
        EnvStatus.OK -> CouiStatus.success
        EnvStatus.WARN, EnvStatus.PENDING -> CouiStatus.warning
        EnvStatus.ERROR -> CouiStatus.error
        null -> CouiStatus.warning.copy(alpha = 0.5f)
    }

private fun statusOf(checks: List<EnvCheck>, id: String): EnvStatus =
    checks.firstOrNull { it.id == id }?.status ?: EnvStatus.PENDING
