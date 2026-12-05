package com.ghostrun.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 通用圆形返回键：正常粗细的圆形箭头按钮。
 */
@Composable
internal fun MiuixCircularBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "返回",
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Material You (M3 Expressive) 12瓣花瓣扇形波浪徽章。
 * 放置在状态卡片右上角，搭配勾（正常）或叉（异常）。
 */
@Composable
internal fun MaterialYouScallopBadge(
    status: EnvStatus,
    modifier: Modifier = Modifier,
    sizeDp: Int = 46,
) {
    val (bgColor, iconColor, icon) = when (status) {
        EnvStatus.OK -> Triple(
            Color(0xFF264E36), // 深森林绿底
            Color(0xFF81E299), // 亮绿勾
            Icons.Filled.Check,
        )
        EnvStatus.ERROR -> Triple(
            Color(0xFF5E2129), // 深红底
            Color(0xFFFFB4AB), // 亮红叉
            Icons.Filled.Close,
        )
        EnvStatus.WARN, EnvStatus.PENDING -> Triple(
            Color(0xFF53431D), // 深琥珀底
            Color(0xFFFFDF9E), // 亮黄提示
            Icons.Filled.WarningAmber,
        )
    }

    Box(
        modifier = modifier.size(sizeDp.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rAvg = size.width * 0.445f
            val amplitude = size.width * 0.034f
            val petals = 8
            val points = 128
            val path = Path()

            for (i in 0 until points) {
                val theta = (i.toFloat() / points) * 2f * Math.PI.toFloat()
                val r = rAvg + amplitude * cos(petals * theta)
                val x = cx + r * cos(theta)
                val y = cy + r * sin(theta)
                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }
            path.close()
            drawPath(path = path, color = bgColor)
        }

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size((sizeDp * 0.52f).dp),
        )
    }
}

/**
 * 统一的干净内嵌 TabRow：透明容器底（去掉浅灰/深黑底框），仅选中项带柔和胶囊高亮。
 */
@Composable
internal fun CleanMiuixTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    TabRow(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = modifier,
        colors = TabRowDefaults.tabRowColors(
            backgroundColor = Color.Transparent,
            contentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            selectedBackgroundColor = MiuixTheme.colorScheme.secondaryContainer,
            selectedContentColor = MiuixTheme.colorScheme.onBackground,
        ),
    )
}

/**
 * 首页：LSPosed daemon 风格的紧凑自检状态展示。
 *
 * 用户明确要求：
 * - 删掉“正常运行”竖排文字，右侧替换为 Material You 风格的花瓣徽章配勾/叉；
 * - 删掉统计胶囊（几项正常几项需处理）；
 * - 键值对采用键为标题、值为另起一行保持相同缩进；
 * - 输出 GhostRun 版本号与设备/Android 系统信息。
 */
@Composable
internal fun MiuixHomeScreen(
    checks: List<EnvCheck>,
    showDiagnostics: Boolean,
    onShowDiagnosticsChange: (Boolean) -> Unit,
    onRecheck: () -> Unit,
    onOpenPermissionGuide: () -> Unit,
) {
    val summaryStatus = summaryStatus(checks)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 单个紧凑卡片：包含头部状态与所有键值对，如同 LSPosed daemon 状态展示
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                // 顶部状态行：左侧版本与设备信息，右侧 Material You 花瓣徽章（勾/叉）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "GhostRun 运行环境",
                            color = MiuixTheme.colorScheme.onBackground,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "GhostRun " + BuildConfig.VERSION_NAME,
                            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                            fontSize = 13.sp,
                        )
                        Text(
                            text = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                        )
                    }

                    Spacer(modifier = Modifier.size(12.dp))

                    MaterialYouScallopBadge(
                        status = summaryStatus,
                        sizeDp = 48,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(MiuixTheme.colorScheme.onBackground.copy(alpha = 0.1f)),
                )
                Spacer(modifier = Modifier.height(10.dp))

                // 紧凑键值对列表：键为标题，值为另起一行保持相同缩进
                checks.forEachIndexed { index, check ->
                    if (index > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        // 键（标题）
                        Text(
                            text = check.label,
                            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                        )
                        // 值（另起一行，带状态指示圆点与详细说明）
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(miuixStatusColor(check.status)),
                            )
                            Text(
                                text = check.value,
                                color = miuixStatusColor(check.status),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            if (showDiagnostics && check.detail.isNotBlank() && check.detail != check.value) {
                                Text(
                                    text = "· " + check.detail,
                                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 诊断信息开关（仅放在首页）
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "显示诊断信息",
                        color = MiuixTheme.colorScheme.onBackground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "在环境自检行内附带框架与权限详情",
                        color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = showDiagnostics,
                    onCheckedChange = onShowDiagnosticsChange,
                )
            }
        }

        // 首页底部操作按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onOpenPermissionGuide,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "权限引导")
            }
            Button(
                onClick = onRecheck,
                colors = ButtonDefaults.buttonColors(),
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "重新检测")
            }
        }
    }
}

/**
 * 二级页面：权限引导列表。
 */
@Composable
internal fun MiuixPermissionGuideScreen(
    checks: List<EnvCheck>,
    onBack: () -> Unit,
    onRequestLocation: () -> Unit,
    onRequestMock: () -> Unit,
) {
    val context = LocalContext.current

    fun openAppInfo() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + context.packageName),
        )
        context.startActivity(intent)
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MiuixCircularBackButton(onClick = onBack)
            Text(text = "权限引导", color = MiuixTheme.colorScheme.onBackground)
        }

        GuideCard(
            icon = Icons.Filled.Info,
            title = "定位权限",
            detail = "ACCESS_FINE_LOCATION 用于地图显示与位置能力。",
            statusText = statusText(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
            actionText = "去授予",
            onAction = onRequestLocation,
        )
        GuideCard(
            icon = Icons.Filled.Settings,
            title = "模拟位置权限",
            detail = "开发者选项 → 选择模拟位置应用 → GhostRun。",
            statusText = statusText(checks, EnvironmentChecker.ID_MOCK_PERMISSION),
            actionText = "去设置",
            onAction = onRequestMock,
        )
        GuideCard(
            icon = Icons.Filled.Info,
            title = "应用信息",
            detail = "查看本应用的权限、通知与存储占用。",
            statusText = "入口",
            actionText = "打开",
            onAction = { openAppInfo() },
        )
        GuideCard(
            icon = Icons.Filled.Settings,
            title = "开发者选项",
            detail = "模拟位置应用、USB 调试等系统开关。",
            statusText = "入口",
            actionText = "打开",
            onAction = { openDeveloperOptions() },
        )
        GuideCard(
            icon = Icons.Filled.Security,
            title = "Root 权限",
            detail = "用于免重启底层注入与特权系统操作（非必选）。",
            statusText = statusText(checks, EnvironmentChecker.ID_ROOT),
            actionText = "申请授权",
            onAction = {
                com.ghostrun.app.root.RootChecker.requestRoot { }
            },
        )
        GuideCard(
            icon = Icons.Filled.Layers,
            title = "作用域（com.yunzhi.tiyu）",
            detail = "向 LSPosed 框架申请将目标应用（云职体育）加入注入作用域。",
            statusText = statusText(checks, EnvironmentChecker.ID_SCOPE),
            actionText = "申请加入",
            onAction = {
                com.ghostrun.app.xposed.XposedManager.requestScope(
                    listOf(com.ghostrun.app.xposed.GhostRunModule.TARGET_YUNZHI)
                ) { _, _ -> }
            },
        )
    }
}

@Composable
private fun GuideCard(
    icon: ImageVector,
    title: String,
    detail: String,
    statusText: String,
    actionText: String,
    onAction: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, color = MiuixTheme.colorScheme.onBackground)
                    Text(text = detail, color = MiuixTheme.colorScheme.onBackground)
                }
                Text(text = statusText, color = MiuixTheme.colorScheme.primary)
            }
            Button(onClick = onAction, colors = ButtonDefaults.buttonColors()) {
                Text(text = actionText)
            }
        }
    }
}

private fun statusText(checks: List<EnvCheck>, id: String): String =
    checks.firstOrNull { it.id == id }?.value ?: "未知"

private fun summaryStatus(checks: List<EnvCheck>): EnvStatus = when {
    checks.any { it.status == EnvStatus.ERROR } -> EnvStatus.ERROR
    checks.any { it.status == EnvStatus.PENDING || it.status == EnvStatus.WARN } -> EnvStatus.PENDING
    else -> EnvStatus.OK
}

internal fun miuixStatusColor(status: EnvStatus): Color = when (status) {
    EnvStatus.OK -> Color(0xFF34C759)
    EnvStatus.WARN -> Color(0xFFFFB020)
    EnvStatus.ERROR -> Color(0xFFFF453A)
    EnvStatus.PENDING -> Color(0xFF8E8E93)
}

internal fun miuixStatusIcon(status: EnvStatus): ImageVector = when (status) {
    EnvStatus.OK -> Icons.Filled.CheckCircle
    EnvStatus.WARN -> Icons.Filled.WarningAmber
    EnvStatus.ERROR -> Icons.Filled.ErrorOutline
    EnvStatus.PENDING -> Icons.AutoMirrored.Filled.HelpOutline
}
