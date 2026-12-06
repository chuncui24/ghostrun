package com.ghostrun.app.ui.miuix

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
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

/** 状态色：所有页面共用，保证提示语义一致。 */
internal fun miuixStatusAccent(status: EnvStatus): Color = when (status) {
    EnvStatus.OK -> Color(0xFF4CD964)
    EnvStatus.ERROR -> Color(0xFFFF6A60)
    EnvStatus.WARN, EnvStatus.PENDING -> Color(0xFFFFC044)
}

/** 状态图标：提示类图标放在文字前面（leading），不要做成被裁切的大装饰。 */
internal fun miuixStatusGlyph(status: EnvStatus): ImageVector = when (status) {
    EnvStatus.OK -> Icons.Filled.Check
    EnvStatus.ERROR -> Icons.Filled.Close
    EnvStatus.WARN, EnvStatus.PENDING -> Icons.Filled.WarningAmber
}

/** 状态提示图标：紧跟状态文字，尺寸与标题一致。 */
@Composable
private fun StatusInlineIcon(status: EnvStatus, sizeDp: Int = 20) {
    Icon(
        imageVector = miuixStatusGlyph(status),
        contentDescription = null,
        tint = miuixStatusAccent(status),
        modifier = Modifier.size(sizeDp.dp),
    )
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
 * 首页：参照 LSPosed 首屏重排的「大标题 + 状态卡 + 信息卡 + 行式操作」。
 *
 * 视觉硬规则（改动前先读 docs/layout/UX-FINAL.md §31）：
 * - 纯黑/纯白底、20 dp 水平边距、32 dp 大标题；
 * - 状态卡 22 dp 圆角，右侧超大环形状态图标被卡片边缘裁切；
 * - 信息卡按键/值分组，键 16 sp 粗体、值 14 sp 次级色，组间 22 dp；
 * - 操作改为行式卡片 + chevron，不再用并排实心按钮。
 *
 * 功能回调保持不变：自检列表、诊断开关、权限引导、重新检测。
 */
@Composable
internal fun MiuixHomeScreen(
    checks: List<EnvCheck>,
    showDiagnostics: Boolean,
    onShowDiagnosticsChange: (Boolean) -> Unit,
    onRecheck: () -> Unit,
    onOpenPermissionGuide: () -> Unit,
) {
    val summary = summaryStatus(checks)
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val pageBg = if (dark) Color(0xFF000000) else Color(0xFFFFFFFF)
    val cardBg = if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    val textPrimary = if (dark) Color.White else Color(0xFF1C1C1E)
    val textSecondary = if (dark) Color(0xFF98989F) else Color(0xFF6E6E73)
    val textTertiary = if (dark) Color(0xFF6E6E73) else Color(0xFFAEAEB2)

    val (heroBg, heroTitle) = when (summary) {
        EnvStatus.OK -> Color(0xFF1B3A2B) to "已就绪"
        EnvStatus.ERROR -> Color(0xFF3A1F22) to "需处理"
        EnvStatus.WARN, EnvStatus.PENDING -> Color(0xFF37301C) to "待完善"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 26.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "GhostRun",
                color = textPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(text = "运行环境", color = textSecondary, fontSize = 14.sp)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(heroBg),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 警告图标按提示规范置于状态文字之前，且完整可见，不再放右侧裁切。
                    StatusInlineIcon(status = summary)
                    Text(
                        text = heroTitle,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "GhostRun " + BuildConfig.VERSION_NAME,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                )
                Text(
                    text = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                )
                Text(
                    text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            checks.forEach { check ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = check.label,
                        color = textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(miuixStatusColor(check.status)),
                        )
                        Text(text = check.value, color = textSecondary, fontSize = 14.sp)
                        if (showDiagnostics && check.detail.isNotBlank() && check.detail != check.value) {
                            Text(
                                text = "· ${check.detail}",
                                color = textTertiary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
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
                        text = "显示诊断信息",
                        color = textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "在环境自检行内附带框架与权限详情",
                        color = textTertiary,
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = showDiagnostics,
                    onCheckedChange = onShowDiagnosticsChange,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg),
        ) {
            HomeActionRow(
                title = "权限引导",
                textColor = textPrimary,
                chevronColor = textTertiary,
                onClick = onOpenPermissionGuide,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .height(0.6.dp)
                    .background(textTertiary.copy(alpha = 0.25f)),
            )
            HomeActionRow(
                title = "重新检测",
                textColor = textPrimary,
                chevronColor = textTertiary,
                onClick = onRecheck,
            )
        }
    }
}

/** 行式操作入口：标题 + 右侧 chevron，替代原来的并排实心按钮。 */
@Composable
private fun HomeActionRow(
    title: String,
    textColor: Color,
    chevronColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = chevronColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * 二级页面：权限引导。
 *
 * 信息层级：页头 → 核心权限 → 系统入口 → 增强能力（可选）。
 * 状态提示统一为「图标在文字前」+ 状态色，不再用裸文本或右侧大图标。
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = "权限引导",
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = "按顺序完成下列授权，GhostRun 才能正常使用定位模拟与注入能力。",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        GuideSection(title = "核心权限") {
            GuideCard(
                icon = Icons.Filled.Info,
                title = "定位权限",
                detail = "ACCESS_FINE_LOCATION 用于地图显示与位置能力。",
                status = statusOf(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
                statusText = statusText(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
                actionText = "去授予",
                onAction = onRequestLocation,
            )
            GuideCard(
                icon = Icons.Filled.Settings,
                title = "模拟位置权限",
                detail = "开发者选项 → 选择模拟位置应用 → GhostRun。",
                status = statusOf(checks, EnvironmentChecker.ID_MOCK_PERMISSION),
                statusText = statusText(checks, EnvironmentChecker.ID_MOCK_PERMISSION),
                actionText = "去设置",
                onAction = onRequestMock,
            )
        }

        GuideSection(title = "系统入口") {
            GuideCard(
                icon = Icons.Filled.Info,
                title = "应用信息",
                detail = "查看本应用的权限、通知与存储占用。",
                status = null,
                statusText = "入口",
                actionText = "打开",
                onAction = { openAppInfo() },
            )
            GuideCard(
                icon = Icons.Filled.Settings,
                title = "开发者选项",
                detail = "模拟位置应用、USB 调试等系统开关。",
                status = null,
                statusText = "入口",
                actionText = "打开",
                onAction = { openDeveloperOptions() },
            )
        }

        GuideSection(title = "增强能力（可选）") {
            GuideCard(
                icon = Icons.Filled.Security,
                title = "Root 权限",
                detail = "用于免重启底层注入与特权系统操作（非必选）。",
                status = statusOf(checks, EnvironmentChecker.ID_ROOT),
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
                status = statusOf(checks, EnvironmentChecker.ID_SCOPE),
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
}

/** 分组容器：标题 + 一张 Miuix Card，组内用库内 HorizontalDivider 分隔。 */
@Composable
private fun GuideSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

/** 单条引导：图标标题说明 + 状态（图标前置）+ Miuix 主色按钮。 */
@Composable
private fun GuideCard(
    icon: ImageVector,
    title: String,
    detail: String,
    status: EnvStatus?,
    statusText: String,
    actionText: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = detail,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                )
            }
        }
        HorizontalDivider(color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.08f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (status != null) {
                    StatusInlineIcon(status = status, sizeDp = 16)
                }
                Text(
                    text = statusText,
                    color = status?.let { miuixStatusAccent(it) }
                        ?: MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
            }
            Button(onClick = onAction, colors = ButtonDefaults.buttonColorsPrimary()) {
                Text(text = actionText)
            }
        }
    }
}

private fun statusText(checks: List<EnvCheck>, id: String): String =
    checks.firstOrNull { it.id == id }?.value ?: "未知"

private fun statusOf(checks: List<EnvCheck>, id: String): EnvStatus =
    checks.firstOrNull { it.id == id }?.status ?: EnvStatus.PENDING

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
