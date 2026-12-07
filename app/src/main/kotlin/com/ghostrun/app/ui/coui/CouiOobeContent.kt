package com.ghostrun.app.ui.coui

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.ui.oobe.OobeCheck
import com.ghostrun.app.ui.oobe.OobeStepId
import com.ghostrun.app.ui.oobe.OobeUiModel
import com.ghostrun.app.ui.oobe.OobeActions
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/**
 * COUI 首次启动引导：ColorOS 的「大标题 + 步骤胶囊卡 + 底部胶囊按钮」。
 *
 * 与 MD3E 引导页共用步骤模型，但版式与控件全部是 COUI 的。
 */
@Composable
internal fun CouiOobeContent(
    model: OobeUiModel,
    actions: OobeActions,
) {
    val scroll = rememberScrollState()
    val step = model.step
    val check = model.check

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CouiTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(scroll)
            .padding(bottom = 24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = CouiDimen.pagePadding + 4.dp, end = CouiDimen.pagePadding, top = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "GhostRun",
                    style = CouiType.pageTitle,
                    color = CouiTheme.colorScheme.onSurface,
                )
                Text(
                    text = "首次配置",
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier
                    .background(CouiTheme.colorScheme.accent.copy(alpha = 0.12f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${model.index + 1} / ${model.total}",
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.accent,
                )
            }
        }

        // 进度条：ColorOS 的细线，不用 Material 的圆点步进器。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDimen.pagePadding, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(model.total) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .background(
                            color = if (index <= model.index) {
                                CouiTheme.colorScheme.accent
                            } else {
                                CouiTheme.colorScheme.onSurface.copy(alpha = 0.10f)
                            },
                            shape = CircleShape,
                        ),
                )
            }
        }

        CouiGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            CouiTheme.colorScheme.accent.copy(alpha = 0.10f),
                            RoundedCornerShape(16.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = step.icon,
                        contentDescription = null,
                        tint = CouiTheme.colorScheme.accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = step.title,
                    style = CouiType.hero.copy(fontSize = 22.sp, lineHeight = 28.sp),
                    color = CouiTheme.colorScheme.onSurface,
                )
                Text(
                    text = step.subtitle,
                    style = CouiType.itemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                step.bullets.forEach { bullet ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .background(CouiTheme.colorScheme.accent, CircleShape),
                        )
                        Text(
                            text = bullet,
                            style = CouiType.itemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (step.checkTitle != null) {
                CouiDivider(startIndent = 20)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background((model.check?.status ?: EnvStatus.PENDING).couiColor, CircleShape),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = step.checkTitle,
                            style = CouiType.itemTitle,
                            color = CouiTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = check?.value ?: if (model.refreshing) "检测中…" else "尚未检测",
                            style = CouiType.caption,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    CouiChip(
                        text = when (check?.status) {
                            EnvStatus.OK -> if (model.skipped) "已跳过" else "已完成"
                            EnvStatus.ERROR -> "待处理"
                            EnvStatus.WARN -> "建议处理"
                            EnvStatus.PENDING -> "检测中"
                            null -> "未检测"
                        },
                        active = check?.status == EnvStatus.OK,
                    )
                }
                check?.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                    Text(
                        text = detail,
                        style = CouiType.caption,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                    )
                }
            }
        }

        if (step.primaryLabel != null) {
            CouiPrimaryButton(
                text = step.primaryLabel,
                onClick = actions.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CouiDimen.pagePadding)
                    .padding(top = 16.dp),
            )
        }
        if (step.secondaryLabel != null) {
            CouiSecondaryButton(
                text = step.secondaryLabel,
                onClick = actions.secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CouiDimen.pagePadding)
                    .padding(top = 8.dp),
            )
        }

        if (step.id == OobeStepId.FINISH) {
            CouiGroup(title = "检查结果") {
                model.summary.forEachIndexed { index, (summaryStep, summaryCheck) ->
                    if (index > 0) CouiDivider()
                    CouiRow(
                        title = summaryStep.checkTitle ?: summaryStep.title,
                        summary = summaryCheck.value,
                        trailing = {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .background(summaryCheck.status.couiColor, CircleShape),
                            )
                        },
                    )
                }
            }
            if (model.requiredMissing > 0) {
                Text(
                    text = "还有 ${model.requiredMissing} 项必需能力未完成，基础模拟可能不可用；可稍后在设置里重新进入引导。",
                    style = CouiType.caption,
                    color = CouiStatus.warning,
                    modifier = Modifier.padding(horizontal = CouiDimen.pagePadding + 16.dp, vertical = 8.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        CouiPrimaryButton(
            text = step.nextLabel ?: "继续",
            onClick = actions.next,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDimen.pagePadding)
                .padding(top = 12.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDimen.pagePadding, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (model.index > 0) {
                CouiTextButton(text = "上一步", onClick = actions.back)
            } else {
                CouiTextButton(text = "退出", onClick = actions.quit)
            }
            CouiTextButton(text = "跳过", onClick = actions.next)
        }

        Text(
            text = "所有授权都在系统里完成，GhostRun 不上传任何数据。",
            style = CouiType.caption,
            color = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, start = CouiDimen.pagePadding, end = CouiDimen.pagePadding),
        )
    }
}
