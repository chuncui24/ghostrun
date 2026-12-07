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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.ui.miuix.MiuixOs4Button
import com.ghostrun.app.ui.miuix.miuixStatusAccent
import com.ghostrun.app.ui.miuix.miuixStatusGlyph
import com.ghostrun.app.ui.scope.MiuixScopeSelector
import com.ghostrun.app.ui.scope.rememberScopeEditorState
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix 版引导页。
 *
 * 结构：顶部「跳过引导」→ 步骤进度 → 图标/标题/说明 → 状态卡（含本步动作）→ 要点 → 底部上一步/下一步。
 * 所有状态色与图标复用 `miuixStatusAccent` / `miuixStatusGlyph`，与首页自检、权限引导保持同一套语义色。
 */
@Composable
internal fun MiuixOobeContent(model: OobeUiModel, actions: OobeActions) {
    val step = model.step

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "首次启动引导",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "跳过引导",
                    color = MiuixTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { actions.quit() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            ProgressHeader(model)
            Spacer(modifier = Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    MiuixScopeSelector(
                        editor = rememberScopeEditorState(onChanged = actions.refresh),
                        // 本步底部已经有「申请作用域」主按钮，选择器里不再重复一个。
                        showRequestButton = false,
                    )
                }

                if (step.bullets.isNotEmpty()) {
                    BulletsCard(step.bullets)
                }

                if (step.secondaryAction != OobeActionKind.NONE && step.secondaryLabel != null) {
                    MiuixOs4Button(
                        text = step.secondaryLabel,
                        onClick = actions.secondary,
                        modifier = Modifier.fillMaxWidth(),
                        role = GlassDialogButtonRole.Normal,
                        minHeight = 44.dp,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (model.index > 0) {
                    MiuixOs4Button(
                        text = "上一步",
                        onClick = actions.back,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Normal,
                        minHeight = 50.dp,
                    )
                }
                MiuixOs4Button(
                    text = step.nextLabel ?: "下一步",
                    onClick = actions.next,
                    modifier = Modifier.weight(if (model.index > 0) 1.3f else 1f),
                    role = GlassDialogButtonRole.Primary,
                    minHeight = 50.dp,
                )
            }
        }
    }
}

@Composable
private fun ProgressHeader(model: OobeUiModel) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "第 ${model.index + 1} / ${model.total} 步" +
                if (model.step.required) " · 必需项" else "",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(model.total) { i ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (i <= model.index) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = step.icon,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = step.title,
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = step.subtitle,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun StepStatusCard(model: OobeUiModel, actions: OobeActions) {
    val step = model.step
    val check = model.check
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (check == null) {
                    Text(
                        text = if (model.refreshing) "正在检测…" else "尚未检测",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 14.sp,
                    )
                } else {
                    Icon(
                        imageVector = miuixStatusGlyph(check.status),
                        contentDescription = null,
                        tint = miuixStatusAccent(check.status),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = check.value,
                        color = MiuixTheme.colorScheme.onBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    if (model.skipped && check.status != EnvStatus.OK) {
                        Text(
                            text = "已跳过",
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (step.primaryAction != OobeActionKind.NONE && step.primaryLabel != null) {
                    MiuixOs4Button(
                        text = step.primaryLabel,
                        onClick = actions.primary,
                        role = GlassDialogButtonRole.Normal,
                        minHeight = 38.dp,
                    )
                }
            }
            Text(
                text = check?.detail ?: step.checkTitle.orEmpty(),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun BulletsCard(bullets: List<String>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            bullets.forEach { line ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary),
                    )
                    if (line.startsWith("adb ")) {
                        // 命令用等宽字体，避免 l/1、O/0 这类字符看错抄错。
                        BasicText(
                            text = line,
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            ),
                        )
                    } else {
                        Text(
                            text = line,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishSummary(model: OobeUiModel, actions: OobeActions) {
    // 首次进入完成页时检查还没回来：不要先把 3 项必需项都判成「未完成」，
    // 等第一轮结果到了再给结论（summary 非空即视为已检测过一次）。
    val loading = model.refreshing && model.summary.isEmpty()
    val headline = when {
        loading -> "正在检测运行环境…"
        model.requiredMissing == 0 -> "必需项已全部就绪"
        else -> "还有 ${model.requiredMissing} 项必需配置未完成"
    }
    val headlineColor = when {
        loading -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        model.requiredMissing == 0 -> miuixStatusAccent(EnvStatus.OK)
        else -> miuixStatusAccent(EnvStatus.ERROR)
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = headline,
                    color = headlineColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = if (model.refreshing) "检测中…" else "重新检测",
                    color = MiuixTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !model.refreshing) { actions.refresh() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            HorizontalDivider(color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.08f))
            model.summary.forEach { (step, check) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = miuixStatusGlyph(check.status),
                        contentDescription = null,
                        tint = miuixStatusAccent(check.status),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = step.title,
                        color = MiuixTheme.colorScheme.onBackground,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = check.value,
                        color = if (check.status == EnvStatus.OK) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else {
                            miuixStatusAccent(check.status)
                        },
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
