package com.ghostrun.app.ui.m3e

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.app.root.RootChecker
import com.ghostrun.app.xposed.GhostRunModule
import com.ghostrun.app.xposed.XposedManager

/**
 * MD3E 版权限引导页。
 *
 * Miuix 侧早就有这个二级页，MD3E 侧一直把「权限引导」入口错绑到「申请定位权限」，
 * 切到 MD3E 主题就点不到引导页。这里按同样的信息层级补齐：
 * 核心权限 → 系统入口 → 增强能力（可选）。
 */
@Composable
internal fun M3ePermissionGuideScreen(
    checks: List<EnvCheck>,
    onBack: () -> Unit,
    onRequestLocation: () -> Unit,
    onRequestMock: () -> Unit,
) {
    val context = LocalContext.current

    fun openAppInfo() {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.packageName),
            ),
        )
    }

    fun openDeveloperOptions() {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Throwable) {
            openAppInfo()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
                subtitle = "ACCESS_FINE_LOCATION 用于地图显示与位置能力。",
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

        M3eSectionLabel("系统入口")
        M3eCard {
            M3eGuideRow(
                icon = Icons.Filled.Info,
                title = "应用信息",
                subtitle = "查看本应用的权限、通知与存储占用。",
                status = null,
                actionText = "打开",
                onAction = { openAppInfo() },
            )
            M3eDivider()
            M3eGuideRow(
                icon = Icons.Filled.Settings,
                title = "开发者选项",
                subtitle = "模拟位置应用、USB 调试等系统开关。",
                status = null,
                actionText = "打开",
                onAction = { openDeveloperOptions() },
            )
        }

        M3eSectionLabel("增强能力（可选）")
        M3eCard {
            M3eGuideRow(
                icon = Icons.Filled.Security,
                title = "Root 权限",
                subtitle = "用于免重启底层注入与特权系统操作（非必选）。",
                status = statusOf(checks, EnvironmentChecker.ID_ROOT),
                actionText = "申请授权",
                onAction = { RootChecker.requestRoot { } },
            )
            M3eDivider()
            M3eGuideRow(
                icon = Icons.Filled.Layers,
                title = "作用域（${GhostRunModule.TARGET_YUNZHI}）",
                subtitle = "向 LSPosed 框架申请将目标应用（云职体育）加入注入作用域。",
                status = statusOf(checks, EnvironmentChecker.ID_SCOPE),
                actionText = "申请加入",
                onAction = {
                    XposedManager.requestScope(listOf(GhostRunModule.TARGET_YUNZHI)) { _, _ -> }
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
    onAction: () -> Unit,
) {
    M3eRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        trailing = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                M3eDot(color = m3eStatusColor(status))
                M3ePillButton(
                    text = actionText,
                    onClick = onAction,
                    primary = true,
                    horizontalPadding = 14.dp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
    )
}

private fun m3eStatusColor(status: EnvStatus?): androidx.compose.ui.graphics.Color = when (status) {
    EnvStatus.OK -> androidx.compose.ui.graphics.Color(0xFF34C759)
    EnvStatus.WARN, EnvStatus.PENDING -> androidx.compose.ui.graphics.Color(0xFFFFB020)
    EnvStatus.ERROR -> androidx.compose.ui.graphics.Color(0xFFFF453A)
    null -> androidx.compose.ui.graphics.Color(0xFF8E8E93)
}

private fun statusOf(checks: List<EnvCheck>, id: String): EnvStatus =
    checks.firstOrNull { it.id == id }?.status ?: EnvStatus.PENDING
