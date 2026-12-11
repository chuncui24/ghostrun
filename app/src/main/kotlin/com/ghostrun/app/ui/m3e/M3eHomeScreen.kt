package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.ui.scope.rememberScopeProcessActions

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
    scrollState: ScrollState,
) {
    // 「可选」项（HyperOS 省电策略等只能手动确认的系统开关）不进入自检列表，也不参与整体结论。
    val requiredChecks = checks.filter { !it.optional }
    val summary = when {
        requiredChecks.isEmpty() -> EnvStatus.PENDING
        requiredChecks.any { it.status == EnvStatus.ERROR } -> EnvStatus.ERROR
        requiredChecks.any { it.status == EnvStatus.WARN || it.status == EnvStatus.PENDING } -> EnvStatus.WARN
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
    val okCount = requiredChecks.count { it.status == EnvStatus.OK }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = M3eSpace.d20)
            .padding(top = M3eSpace.d16, bottom = M3eSpace.d24),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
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

        Spacer(modifier = Modifier.height(M3eSpace.d6))

        // 状态大卡：tonal container + 大字号，MD3 表达性靠色块和字号建立层级
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(color = heroContainer, shape = RoundedCornerShape(M3eRadius.hero))
                .padding(M3eSpace.d22),
            verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = heroTitle,
                        color = heroOnContainer,
                        style = LocalTextStyle.current.merge(M3eType.hero),
                    )
                    Spacer(modifier = Modifier.height(M3eSpace.d6))
                    Text(
                        text = heroDesc,
                        color = heroOnContainer.copy(alpha = 0.82f),
                        style = LocalTextStyle.current.merge(M3eType.heroBody),
                    )
                }
            }
            Spacer(modifier = Modifier.height(M3eSpace.d2))
            Text(
                text = "$okCount / ${requiredChecks.size} 项通过 · GhostRun ${BuildConfig.VERSION_NAME}",
                color = heroOnContainer.copy(alpha = 0.7f),
                style = LocalTextStyle.current.merge(M3eType.caption),
            )
            Spacer(modifier = Modifier.height(M3eSpace.d4))
            M3ePillButton(
                text = "申请权限",
                onClick = onOpenPermissionGuide,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        M3eSectionLabel(text = "自检结果")
        M3eCard {
            requiredChecks.forEachIndexed { index, check ->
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
            if (requiredChecks.isEmpty()) {
                M3eRow(title = "正在检测…", subtitle = "读取权限、root 与框架状态")
            }
        }

        // 权限引导的显式入口：Miuix 首页一直有这张卡，MD3E 之前只在状态卡里放按钮，
        // 用户反馈「首页找不到权限引导」，这里补一张与 Miuix 同文案的行卡。
        M3eCard {
            M3eRow(
                title = "权限引导",
                subtitle = "按顺序完成定位、模拟位置与框架授权",
                icon = Icons.Filled.Security,
                onClick = onOpenPermissionGuide,
                trailing = {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }

        // 作用域进程（issue #33）：与 Miuix 首页同文案、同动作。
        ScopeProcessCard()

        // 首页只保留结论、自检和权限入口；诊断细节、设备信息收进设置/关于页，
        // 避免首屏堆成状态报表。
        Spacer(modifier = Modifier.height(M3eSpace.d96))
    }
}

@Composable
private fun ScopeProcessCard() {
    val actions = rememberScopeProcessActions()
    val primary = actions.primary
    M3eSectionLabel(text = "目标应用控制")
    M3eCard {
        M3eRow(
            title = "强制关闭目标应用",
            subtitle = if (actions.targetCount == 0) {
                "未选择目标应用，请先在 设置 → 目标应用管理 勾选"
            } else {
                "一键关闭 ${actions.targetCount} 个已选运动 App 的进程（需 Root，防止定位跳回被发现）"
            },
            trailing = {
                M3ePillButton(
                    text = if (actions.busy) "处理中" else "停止",
                    onClick = actions.forceStopAll,
                    enabled = !actions.busy && actions.targetCount > 0,
                    horizontalPadding = M3eSpace.d16,
                )
            },
        )
        M3eDivider()
        M3eRow(
            title = "打开目标应用",
            subtitle = primary?.let { "启动「${it.label}」；建议先开始模拟再打开它" } ?: "目标应用列表为空，请先在设置里勾选",
            trailing = {
                M3ePillButton(
                    text = if (actions.busy) "处理中" else "启动",
                    onClick = actions.launchPrimary,
                    enabled = !actions.busy && primary != null,
                    horizontalPadding = M3eSpace.d16,
                )
            },
        )
    }
}

/** 语义状态色：与 Miuix 那套保持同一套色相，避免两套 UI 的语义色不一致。 */
@Composable
internal fun m3eStatusColor(status: EnvStatus): Color = when (status) {
    // 不能用 colorScheme.primary / error：开了 Monet 之后它们会跟着壁纸变成蓝/紫，
    // 而权限引导页的同一状态用的是固定的语义绿 / 红，同一状态两页两种颜色（§39.6）。
    EnvStatus.OK -> M3eStatus.success
    EnvStatus.ERROR -> M3eStatus.error
    EnvStatus.WARN, EnvStatus.PENDING -> M3eStatus.warning
}
