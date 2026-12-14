package com.ghostrun.app.ui.oobe

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.ghostrun.app.R
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.ui.common.DisplayScale
import com.ghostrun.app.ui.m3e.M3eCard
import com.ghostrun.app.ui.m3e.M3eDivider
import com.ghostrun.app.ui.m3e.M3eIconButton
import com.ghostrun.app.ui.m3e.M3ePillButton
import com.ghostrun.app.ui.m3e.M3eRadius
import com.ghostrun.app.ui.m3e.M3eRow
import com.ghostrun.app.ui.m3e.M3eSpace
import com.ghostrun.app.ui.m3e.M3eStatus
import com.ghostrun.app.ui.m3e.M3eType
import com.ghostrun.app.ui.scope.M3eScopeSelector
import com.ghostrun.app.ui.scope.rememberScopeEditorState

/**
 * MD3E 首次启动引导，页序与 Miuix 完全一致：
 * 启动 → 权限 → 作用域 → 声明 → 完成。
 *
 * 权限合并到一页，作用域单独一页；不再按 10 个步骤逐页翻。
 * 视觉是 Material 3 Expressive：24dp 卡片、药丸按钮、圆形图标动作。
 */
@Composable
internal fun M3eOobeContent(
    model: OobeUiModel,
    actions: OobeActions,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_WELCOME) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    val scopeEditor = rememberScopeEditorState(onChanged = actions.refresh)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    OobeSystemBars(dark = dark)

    BackHandler(enabled = page in PAGE_PERMISSIONS..PAGE_NOTICE) {
        page -= 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AnimatedContent(
            targetState = page,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val goingForward = targetState > initialState
                val spec = tween<androidx.compose.ui.unit.IntOffset>(
                    durationMillis = if (goingForward) 260 else 240,
                )
                if (goingForward) {
                    ContentTransform(
                        targetContentEnter = slideInHorizontally(spec) { it },
                        initialContentExit = slideOutHorizontally(spec) { 1 },
                        targetContentZIndex = 1f,
                        sizeTransform = null,
                    )
                } else {
                    ContentTransform(
                        targetContentEnter = slideInHorizontally(spec) { 1 },
                        initialContentExit = slideOutHorizontally(spec) { it },
                        targetContentZIndex = -1f,
                        sizeTransform = null,
                    )
                }
            },
            label = "m3e_oobe_page",
        ) { current ->
            when (current) {
                PAGE_WELCOME -> WelcomePage(
                    model = model,
                    actions = actions,
                    onNext = { page = PAGE_PERMISSIONS },
                )
                PAGE_PERMISSIONS -> PermissionPage(
                    model = model,
                    actions = actions,
                    onBack = { page = PAGE_WELCOME },
                    onNext = { page = PAGE_SCOPE },
                    onScope = { page = PAGE_SCOPE },
                )
                PAGE_SCOPE -> ScopePage(
                    model = model,
                    actions = actions,
                    scopeEditor = scopeEditor,
                    onBack = { page = PAGE_PERMISSIONS },
                    onNext = { page = PAGE_NOTICE },
                )
                PAGE_NOTICE -> NoticePage(
                    agreed = agreed,
                    onAgreedChange = { agreed = it },
                    onBack = { page = PAGE_SCOPE },
                    onNext = { page = PAGE_FINISH },
                )
                PAGE_FINISH -> FinishPage(model = model, actions = actions)
            }
        }
    }
}

private const val PAGE_WELCOME = 0
private const val PAGE_PERMISSIONS = 1
private const val PAGE_SCOPE = 2
private const val PAGE_NOTICE = 3
private const val PAGE_FINISH = 4

@Composable
private fun WelcomePage(
    model: OobeUiModel,
    actions: OobeActions,
    onNext: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight()
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 显示大小放顶部固定区：系统字号已经把页面撑坏时，这里仍然点得到。
            OobeDisplayStepperPanel(model = model, actions = actions)
            Spacer(Modifier.weight(0.30f))
            BrandLogo(size = 104.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = "GhostRun",
                color = MaterialTheme.colorScheme.onSurface,
                style = M3eType.display,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "校园跑辅助",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = M3eType.body,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Column(
                modifier = Modifier
                    .weight(0.40f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                M3ePillButton(
                    text = "开始配置",
                    onClick = onNext,
                    primary = true,
                    modifier = Modifier
                        .widthIn(max = 336.dp)
                        .fillMaxWidth(),
                )
            }
            Spacer(Modifier.weight(0.20f))
        }
    }
}

/** 欢迎页的「显示大小 / 字体大小」步进入口；语义同 Miuix 版。 */
@Composable
private fun OobeDisplayStepperPanel(model: OobeUiModel, actions: OobeActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        OobeDisplayStepperRow(
            label = "显示大小",
            value = model.uiScale,
            onChange = actions.onUiScaleChange,
        )
        OobeDisplayStepperRow(
            label = "字体大小",
            value = model.fontScale,
            onChange = actions.onFontScaleChange,
        )
    }
}

@Composable
private fun OobeDisplayStepperRow(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
        )
        Spacer(Modifier.weight(1f))
        OobeStepperButton(
            glyph = "−",
            enabled = !DisplayScale.isMin(value),
            onClick = { onChange(DisplayScale.prev(value)) },
        )
        Text(
            text = DisplayScale.display(value),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 74.dp),
        )
        OobeStepperButton(
            glyph = "+",
            enabled = !DisplayScale.isMax(value),
            onClick = { onChange(DisplayScale.next(value)) },
        )
    }
}

@Composable
private fun OobeStepperButton(
    glyph: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.06f else 0.03f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.75f else 0.25f),
            fontSize = 16.sp,
        )
    }
}

@Composable
private fun PermissionPage(
    model: OobeUiModel,
    actions: OobeActions,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onScope: () -> Unit,
) {
    DetailPage(
        title = "权限设置",
        subtitle = "您可以稍后设置下列必要权限",
        icon = Icons.Filled.CheckCircle,
        onBack = onBack,
        primaryText = "下一步",
        onPrimary = onNext,
        onSkip = onNext,
    ) {
        PermissionGroup(
            title = "基础权限",
            ids = listOf(OobeStepId.MOCK_LOCATION, OobeStepId.LOCATION, OobeStepId.FOREGROUND),
            model = model,
            actions = actions,
            onScope = onScope,
        )
        PermissionGroup(
            title = "增强能力",
            ids = listOf(
                OobeStepId.ROOT,
                OobeStepId.LSPOSED,
                OobeStepId.ACTIVITY_RECOGNITION,
                OobeStepId.WRITE_SECURE,
            ),
            model = model,
            actions = actions,
            onScope = onScope,
        )
        Text(
            text = "轻触条目可前往系统处理；返回本页会自动重新检测。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.caption),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun PermissionGroup(
    title: String,
    ids: List<OobeStepId>,
    model: OobeUiModel,
    actions: OobeActions,
    onScope: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d8)) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.label),
            modifier = Modifier.padding(start = M3eSpace.d4),
        )
        M3eCard {
            ids.forEachIndexed { index, id ->
                val step = stepOf(id)
                val check = model.summary.firstOrNull { it.first.id == id }?.second
                val status = check?.status ?: EnvStatus.PENDING
                val hasAction = id == OobeStepId.LSPOSED ||
                    step.primaryAction != OobeActionKind.NONE ||
                    step.secondaryAction != OobeActionKind.NONE
                if (index > 0) M3eDivider()
                M3eRow(
                    title = step.title,
                    subtitle = check?.value?.takeIf { it.isNotBlank() },
                    icon = step.icon,
                    onClick = if (hasAction) {
                        {
                            when {
                                id == OobeStepId.LSPOSED -> onScope()
                                step.primaryAction != OobeActionKind.NONE ->
                                    actions.runAction(step.primaryAction)
                                step.secondaryAction != OobeActionKind.NONE ->
                                    actions.runAction(step.secondaryAction)
                            }
                        }
                    } else {
                        null
                    },
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d6),
                        ) {
                            Icon(
                                imageVector = oobeStatusGlyph(status),
                                contentDescription = null,
                                tint = oobeStatusColor(status),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = when (status) {
                                    EnvStatus.OK -> "已完成"
                                    EnvStatus.ERROR -> "待处理"
                                    EnvStatus.WARN -> "建议处理"
                                    EnvStatus.PENDING -> "待检测"
                                },
                                color = oobeStatusColor(status),
                                style = LocalTextStyle.current.merge(M3eType.caption),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ScopePage(
    model: OobeUiModel,
    actions: OobeActions,
    scopeEditor: com.ghostrun.app.ui.scope.ScopeEditorState,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    DetailPage(
        title = "目标应用管理",
        subtitle = "勾选需要模拟步数和心率的运动 App（不选也能用基础定位模拟）",
        icon = stepOf(OobeStepId.LSPOSED).icon,
        onBack = onBack,
        primaryText = "下一步",
        onPrimary = {
            actions.refresh()
            onNext()
        },
        onSkip = onNext,
    ) {
        M3eScopeSelector(
            editor = scopeEditor,
            showRequestButton = true,
        )
        Text(
            text = "只有需要模拟步数、心率时才需要勾选目标 App；纯模拟定位可跳过。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.caption),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun NoticePage(
    agreed: Boolean,
    onAgreedChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val step = stepOf(OobeStepId.LEAK_NOTICE)
    DetailPage(
        title = "协议与声明",
        subtitle = "请阅读并确认以下说明",
        icon = step.icon,
        onBack = onBack,
        primaryText = "下一步",
        onPrimary = onNext,
        primaryEnabled = agreed,
        onSkip = onNext,
    ) {
        M3eCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(M3eSpace.d18),
                verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
            ) {
                Text(
                    text = "数据与定位说明",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.label),
                )
                Text(
                    text = "GhostRun 的所有授权都在 Android 系统内完成，应用不会上传任何数据。",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = LocalTextStyle.current.merge(M3eType.body),
                )
                Text(
                    text = step.subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.merge(M3eType.bodySmall),
                )
                step.bullets.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            text = line,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.bodySmall),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Checkbox) { onAgreedChange(!agreed) }
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d10),
        ) {
            Checkbox(checked = agreed, onCheckedChange = onAgreedChange)
            Text(
                text = "我已阅读并理解上述说明",
                color = MaterialTheme.colorScheme.onSurface,
                style = LocalTextStyle.current.merge(M3eType.body),
            )
        }
    }
}

@Composable
private fun FinishPage(model: OobeUiModel, actions: OobeActions) {
    val loading = model.refreshing && model.summary.isEmpty()
    val headline = when {
        loading -> "正在检测运行环境…"
        model.requiredMissing == 0 -> "配置完成"
        else -> "还有 ${model.requiredMissing} 项必需配置未完成"
    }
    val headlineColor = when {
        loading -> MaterialTheme.colorScheme.onSurfaceVariant
        model.requiredMissing == 0 -> M3eStatus.success
        else -> MaterialTheme.colorScheme.error
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight()
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            BrandLogo(size = 96.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "GhostRun",
                color = MaterialTheme.colorScheme.onSurface,
                style = M3eType.display,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = headline,
                color = headlineColor,
                style = M3eType.title,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (model.requiredMissing == 0) {
                    "基础模拟定位已就绪，可以开始使用"
                } else {
                    "仍可进入，稍后可在设置 → 首次启动引导补齐"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = M3eType.body,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.weight(1f))
            M3ePillButton(
                text = "开始使用",
                onClick = actions.quit,
                primary = true,
                modifier = Modifier
                    .widthIn(max = 336.dp)
                    .fillMaxWidth(),
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun DetailPage(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onBack: () -> Unit,
    primaryText: String,
    onPrimary: () -> Unit,
    primaryEnabled: Boolean = true,
    onSkip: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxHeight()
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .padding(horizontal = 16.dp)
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            M3eIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "上一步",
                onClick = onBack,
            )
            Spacer(Modifier.weight(1f))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(70.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = M3eType.title,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 15.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = M3eType.body,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 15.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = M3eSpace.d12, vertical = M3eSpace.d4),
            verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
            content = content,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            M3ePillButton(
                text = primaryText,
                onClick = onPrimary,
                enabled = primaryEnabled,
                primary = true,
                modifier = Modifier
                    .widthIn(max = 336.dp)
                    .fillMaxWidth(),
            )
            if (onSkip != null) {
                TextButton(onClick = onSkip) {
                    Text(
                        text = "跳过",
                        color = MaterialTheme.colorScheme.primary,
                        style = LocalTextStyle.current.merge(M3eType.body),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandLogo(size: androidx.compose.ui.unit.Dp) {
    Image(
        painter = painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}

private fun stepOf(id: OobeStepId): OobeStep = OobeSteps.all.first { it.id == id }

@Composable
private fun oobeStatusColor(status: EnvStatus): Color = when (status) {
    EnvStatus.OK -> M3eStatus.success
    EnvStatus.ERROR -> M3eStatus.error
    EnvStatus.WARN, EnvStatus.PENDING -> M3eStatus.warning
}

private fun oobeStatusGlyph(status: EnvStatus): ImageVector = when (status) {
    EnvStatus.OK -> Icons.Filled.CheckCircle
    EnvStatus.ERROR -> Icons.Filled.Close
    EnvStatus.WARN, EnvStatus.PENDING -> Icons.Filled.WarningAmber
}

@Composable
private fun OobeSystemBars(dark: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    SideEffect {
        val activity = context.findActivity() ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
