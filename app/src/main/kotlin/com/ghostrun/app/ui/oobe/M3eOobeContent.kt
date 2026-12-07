package com.ghostrun.app.ui.oobe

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
// 图标扩展属性必须逐个 import，全限定名（Icons.Filled.Xxx）在 Kotlin 里解析不到。
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.ui.m3e.M3eCard
import com.ghostrun.app.ui.m3e.M3ePillButton
import com.ghostrun.app.ui.m3e.M3eRadius
import com.ghostrun.app.ui.m3e.M3eSpace
import com.ghostrun.app.ui.m3e.M3eStatus
import com.ghostrun.app.ui.m3e.M3eType
import com.ghostrun.app.ui.scope.M3eScopeSelector
import com.ghostrun.app.ui.scope.rememberScopeEditorState

/**
 * MD3E 版引导页。
 *
 * 与 Miuix 版结构一致（进度 → 标题 → 状态卡 → 要点 → 上一步/下一步），
 * 但使用 MD3E 自己的卡片/药丸按钮/token，不做「换皮」式中途混用。
 */
@Composable
internal fun M3eOobeContent(model: OobeUiModel, actions: OobeActions) {
    val step = model.step

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = M3eSpace.d20),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = M3eSpace.d10),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "首次启动引导",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.bodySmall),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "跳过引导",
                    color = MaterialTheme.colorScheme.primary,
                    style = LocalTextStyle.current.merge(M3eType.bodySmall),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { actions.quit() }
                        .padding(horizontal = M3eSpace.d10, vertical = M3eSpace.d6),
                )
            }

            Spacer(modifier = Modifier.height(M3eSpace.d12))
            M3eProgressHeader(model)
            Spacer(modifier = Modifier.height(M3eSpace.d18))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(M3eSpace.d12),
            ) {
                StepHeader(model)

                if (step.id == OobeStepId.FINISH) {
                    FinishSummary(model, actions)
                }

                if (step.checkTitle != null) {
                    StepStatusCard(model, actions)
                }

                if (step.id == OobeStepId.LSPOSED) {
                    // #41：作用域选择直接嵌在这一步里，用户勾完就能点「申请作用域」。
                    // 勾选/申请后重新跑一遍环境检查，状态卡不会停在上一次结论。
                    M3eScopeSelector(
                        editor = rememberScopeEditorState(onChanged = actions.refresh),
                        // 本步底部已经有「申请作用域」主按钮，选择器里不再重复一个。
                        showRequestButton = false,
                    )
                }

                if (step.bullets.isNotEmpty()) {
                    BulletsCard(step.bullets)
                }

                if (step.secondaryAction != OobeActionKind.NONE && step.secondaryLabel != null) {
                    M3ePillButton(
                        text = step.secondaryLabel,
                        onClick = actions.secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(modifier = Modifier.height(M3eSpace.d4))
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = M3eSpace.d12),
                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d10),
            ) {
                if (model.index > 0) {
                    M3ePillButton(
                        text = "上一步",
                        onClick = actions.back,
                        modifier = Modifier.weight(1f),
                    )
                }
                M3ePillButton(
                    text = step.nextLabel ?: "下一步",
                    onClick = actions.next,
                    modifier = Modifier.weight(if (model.index > 0) 1.3f else 1f),
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun M3eProgressHeader(model: OobeUiModel) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(M3eSpace.d8)) {
        Text(
            text = "第 ${model.index + 1} / ${model.total} 步" +
                if (model.step.required) " · 必需项" else "",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.caption),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d4),
        ) {
            repeat(model.total) { i ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (i <= model.index) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
                            },
                        ),
                )
            }
        }
    }
}

@Composable
private fun StepHeader(model: OobeUiModel) {
    val step = model.step
    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d12)) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = step.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = step.title,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(M3eType.title),
        )
        Text(
            text = step.subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.body),
        )
    }
}

@Composable
private fun StepStatusCard(model: OobeUiModel, actions: OobeActions) {
    val step = model.step
    val check = model.check
    M3eCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(M3eSpace.d18),
            verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
            ) {
                if (check == null) {
                    Text(
                        text = if (model.refreshing) "正在检测…" else "尚未检测",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = LocalTextStyle.current.merge(M3eType.body),
                    )
                } else {
                    Icon(
                        imageVector = statusGlyph(check.status),
                        contentDescription = null,
                        tint = statusColor(check.status),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = check.value,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = LocalTextStyle.current.merge(M3eType.rowTitle),
                    )
                    if (model.skipped && check.status != EnvStatus.OK) {
                        Text(
                            text = "已跳过",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.caption),
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (step.primaryAction != OobeActionKind.NONE && step.primaryLabel != null) {
                    M3ePillButton(
                        text = step.primaryLabel,
                        onClick = actions.primary,
                        primary = true,
                        horizontalPadding = M3eSpace.d14,
                    )
                }
            }
            Text(
                text = check?.detail ?: step.checkTitle.orEmpty(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.merge(M3eType.captionLoose),
            )
        }
    }
}

@Composable
private fun BulletsCard(bullets: List<String>) {
    M3eCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(M3eSpace.d18),
            verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
        ) {
            bullets.forEach { line ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    if (line.startsWith("adb ")) {
                        BasicText(
                            text = line,
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    } else {
                        Text(
                            text = line,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.bodySmall),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishSummary(model: OobeUiModel, actions: OobeActions) {
    // 与 Miuix 侧同一判定：第一次检测结果回来前不给「未完成」结论。
    val loading = model.refreshing && model.summary.isEmpty()
    val headline = when {
        loading -> "正在检测运行环境…"
        model.requiredMissing == 0 -> "必需项已全部就绪"
        else -> "还有 ${model.requiredMissing} 项必需配置未完成"
    }
    val headlineColor = when {
        loading -> MaterialTheme.colorScheme.onSurfaceVariant
        model.requiredMissing == 0 -> M3eStatus.success
        else -> M3eStatus.error
    }
    M3eCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(M3eSpace.d18),
            verticalArrangement = Arrangement.spacedBy(M3eSpace.d12),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = headline,
                    color = headlineColor,
                    style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = if (model.refreshing) "检测中…" else "重新检测",
                    color = MaterialTheme.colorScheme.primary,
                    style = LocalTextStyle.current.merge(M3eType.bodySmall),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !model.refreshing) { actions.refresh() }
                        .padding(horizontal = M3eSpace.d8, vertical = M3eSpace.d4),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            model.summary.forEach { (step, check) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                ) {
                    Icon(
                        imageVector = statusGlyph(check.status),
                        contentDescription = null,
                        tint = statusColor(check.status),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = step.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = LocalTextStyle.current.merge(M3eType.body),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = check.value,
                        color = if (check.status == EnvStatus.OK) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            statusColor(check.status)
                        },
                        style = LocalTextStyle.current.merge(M3eType.caption),
                    )
                }
            }
        }
    }
}

@Composable
private fun statusColor(status: EnvStatus): Color = when (status) {
    EnvStatus.OK -> M3eStatus.success
    EnvStatus.WARN, EnvStatus.PENDING -> M3eStatus.warning
    EnvStatus.ERROR -> M3eStatus.error
}

private fun statusGlyph(status: EnvStatus) = when (status) {
    EnvStatus.OK -> Icons.Filled.CheckCircle
    EnvStatus.ERROR -> Icons.Filled.Close
    EnvStatus.WARN, EnvStatus.PENDING -> Icons.Filled.WarningAmber
}
