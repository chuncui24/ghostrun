package com.ghostrun.app.ui.coui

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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/**
 * COUI 首页：ColorOS 的「大标题 + 状态卡 + 分组清单」。
 *
 * 与 MD3E 首页的区别不是换色：MD3E 是 tonal 大色块 + 28dp 卡片 + 分区标签，
 * 这里是白卡分组 + 12sp 分组标题 + 行内状态点，信息密度和层级都按 ColorOS 走。
 */
@Composable
internal fun CouiHomeScreen(
    checks: List<EnvCheck>,
    onRecheck: () -> Unit,
    onOpenPermissionGuide: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
) {
    val requiredChecks = checks.filter { !it.optional }
    val summary = when {
        requiredChecks.isEmpty() -> EnvStatus.PENDING
        requiredChecks.any { it.status == EnvStatus.ERROR } -> EnvStatus.ERROR
        requiredChecks.any { it.status == EnvStatus.WARN || it.status == EnvStatus.PENDING } -> EnvStatus.WARN
        else -> EnvStatus.OK
    }
    val statusColor = when (summary) {
        EnvStatus.OK -> CouiStatus.success
        EnvStatus.ERROR -> CouiStatus.error
        else -> CouiStatus.warning
    }
    val heroTitle = when (summary) {
        EnvStatus.OK -> "已就绪"
        EnvStatus.ERROR -> "需处理"
        else -> "待完善"
    }
    val heroDesc = when (summary) {
        EnvStatus.OK -> "权限、框架与定位能力都已就位，可以直接开始模拟。"
        EnvStatus.ERROR -> "存在阻塞项，未处理前无法正常模拟。请先完成权限引导。"
        else -> "基础能力可用，但仍有部分项未配置，建议补全后再模拟。"
    }
    val okCount = requiredChecks.count { it.status == EnvStatus.OK }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        CouiPageTitle(
            title = "GhostRun",
            subtitle = "运行环境",
            trailing = {
                CouiIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "重新检测",
                    onClick = onRecheck,
                )
            },
        )

        // 状态大卡：ColorOS 用「浅强调色底 + 状态点 + 一句话结论」，不是整块深色 tonal。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDimen.pagePadding)
                .padding(top = 16.dp)
                .background(
                    color = statusColor.copy(alpha = if (CouiDark.current) 0.18f else 0.10f),
                    shape = RoundedCornerShape(CouiDimen.cardRadius),
                )
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(statusColor, CircleShape),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = heroTitle,
                    style = CouiType.hero,
                    color = CouiTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = heroDesc,
                style = CouiType.itemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$okCount / ${requiredChecks.size} 项通过",
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "GhostRun ${BuildConfig.VERSION_NAME}",
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }
            CouiPrimaryButton(
                text = "申请权限",
                onClick = onOpenPermissionGuide,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        CouiGroup(title = "自检结果") {
            requiredChecks.forEachIndexed { index, check ->
                if (index > 0) CouiDivider()
                CouiRow(
                    title = check.label,
                    summary = check.value,
                    trailing = {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(check.status.couiColor, CircleShape),
                        )
                    },
                )
            }
            if (requiredChecks.isEmpty()) {
                CouiRow(title = "正在检测…", summary = "读取权限、root 与框架状态")
            }
        }

        CouiGroup {
            CouiRow(
                title = "权限引导",
                summary = "按顺序完成定位、模拟位置与框架授权",
                icon = Icons.Filled.Security,
                onClick = onOpenPermissionGuide,
                trailing = {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }

        Spacer(modifier = Modifier.height(CouiDimen.sectionGap))
        CouiText(
            text = "GhostRun 需要定位、悬浮窗与 LSPosed 框架才能完成位置模拟；本页只做环境结论与入口，诊断细节在设置页。",
            kind = CouiTextKind.GroupFooter,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = CouiDimen.pagePadding + 16.dp),
        )
        Spacer(modifier = Modifier.height(96.dp))
    }
}

/** 状态 → 颜色。 */
internal val EnvStatus.couiColor: androidx.compose.ui.graphics.Color
    get() = when (this) {
        EnvStatus.OK -> CouiStatus.success
        EnvStatus.ERROR -> CouiStatus.error
        EnvStatus.WARN, EnvStatus.PENDING -> CouiStatus.warning
    }
