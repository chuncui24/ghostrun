package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus

/**
 * MD3E 首页：运行环境自检。
 *
 * 结构与 Miuix 那套完全独立：
 * - 双色大标题 + 圆形刷新按钮（Material 3 表达性的大字重对比）；
 * - 状态区用 tonal container 的大卡片（圆角 28dp），不再堆设备/诊断信息；
 * - 自检项是带状态点的 M3 行；重新检测只保留标题右侧的刷新按钮。
 */
@Composable
internal fun M3eHomeScreen(
    checks: List<EnvCheck>,
    onRecheck: () -> Unit,
    onOpenPermissionGuide: () -> Unit,
) {
    val summary = when {
        checks.isEmpty() -> EnvStatus.PENDING
        checks.any { it.status == EnvStatus.ERROR } -> EnvStatus.ERROR
        checks.any { it.status == EnvStatus.WARN || it.status == EnvStatus.PENDING } -> EnvStatus.WARN
        else -> EnvStatus.OK
    }
    val heroContainer = when (summary) {
        EnvStatus.OK -> MaterialTheme.colorScheme.primaryContainer
        EnvStatus.ERROR -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val heroOnContainer = when (summary) {
        EnvStatus.OK -> MaterialTheme.colorScheme.onPrimaryContainer
        EnvStatus.ERROR -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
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
    val okCount = checks.count { it.status == EnvStatus.OK }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        M3eLargeHeader(
            title = "Ghost",
            accent = "Run",
            subtitle = "运行环境",
            trailing = {
                M3eIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "重新检测",
                    onClick = onRecheck,
                )
            },
        )

        Spacer(modifier = Modifier.height(6.dp))

        // 状态大卡：tonal container + 大字号，MD3 表达性靠色块和字号建立层级
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(color = heroContainer, shape = RoundedCornerShape(28.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = heroTitle,
                        color = heroOnContainer,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = heroDesc,
                        color = heroOnContainer.copy(alpha = 0.82f),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$okCount / ${checks.size} 项通过 · GhostRun ${BuildConfig.VERSION_NAME}",
                color = heroOnContainer.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            M3ePillButton(
                text = "申请权限",
                onClick = onOpenPermissionGuide,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        M3eSectionLabel(text = "自检结果")
        M3eCard {
            checks.forEachIndexed { index, check ->
                if (index > 0) {
                    M3eDivider()
                }
                M3eRow(
                    title = check.label,
                    subtitle = check.value,
                    trailing = {
                        M3eDot(color = m3eStatusColor(check.status))
                    },
                )
            }
            if (checks.isEmpty()) {
                M3eRow(title = "正在检测…", subtitle = "读取权限、root 与框架状态")
            }
        }

        // 首页只保留结论、自检和权限入口；诊断细节、设备信息收进设置/关于页，
        // 避免首屏堆成状态报表。
        Spacer(modifier = Modifier.height(96.dp))
    }
}

/** 语义状态色：与 Miuix 那套保持同一套色相，避免两套 UI 的语义色不一致。 */
@Composable
internal fun m3eStatusColor(status: EnvStatus): Color = when (status) {
    EnvStatus.OK -> MaterialTheme.colorScheme.primary
    EnvStatus.ERROR -> MaterialTheme.colorScheme.error
    EnvStatus.WARN, EnvStatus.PENDING -> Color(0xFFE8A33D)
}
