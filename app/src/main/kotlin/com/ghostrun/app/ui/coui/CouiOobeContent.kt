package com.ghostrun.app.ui.coui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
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
import com.ghostrun.app.ui.oobe.OobeActions
import com.ghostrun.app.ui.oobe.OobeStep
import com.ghostrun.app.ui.oobe.OobeStepId
import com.ghostrun.app.ui.oobe.OobeSteps
import com.ghostrun.app.ui.oobe.OobeUiModel
import com.ghostrun.app.ui.scope.rememberScopeEditorState
import com.itos.coui.checkbox.Checkbox
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle

/**
 * COUI 首次启动引导，页面结构与 Miuix 对齐：
 * 启动页 → 权限设置 → 注入作用域 → 协议与声明 → 完成。
 *
 * 不再是「10 个步骤逐页翻」：权限合并到一页，避免用户在系统设置和引导页之间来回十次；
 * 作用域选择、协议确认各占一页，完成页只给结论和一个进入按钮。
 * 所有视觉仍由 COUI 的 Group / Item / Button / Checkbox 表达。
 */
@Composable
internal fun CouiOobeContent(
    model: OobeUiModel,
    actions: OobeActions,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_WELCOME) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    val scopeEditor = rememberScopeEditorState(onChanged = actions.refresh)
    val dark = CouiTheme.isDark

    OobeSystemBars(dark = dark)

    BackHandler(enabled = page in PAGE_PERMISSIONS..PAGE_NOTICE) {
        page -= 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CouiTheme.colorScheme.background),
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
            label = "coui_oobe_page",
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
            .background(CouiTheme.colorScheme.background),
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
            CouiText(
                text = "GhostRun",
                kind = CouiTextKind.HomeTitle,
                color = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            CouiText(
                text = "校园跑辅助",
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
            Column(
                modifier = Modifier
                    .weight(0.40f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                CouiPrimaryButton(
                    text = "开始配置",
                    onClick = onNext,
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
        CouiText(
            text = label,
            kind = CouiTextKind.ItemSummary,
            color = CouiTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        OobeStepperButton(
            glyph = "−",
            enabled = !DisplayScale.isMin(value),
            onClick = { onChange(DisplayScale.prev(value)) },
        )
        CouiText(
            text = DisplayScale.display(value),
            kind = CouiTextKind.ItemTitle,
            color = CouiTheme.colorScheme.onSurface,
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
            .background(CouiTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.06f else 0.03f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CouiText(
            text = glyph,
            kind = CouiTextKind.ItemTitle,
            color = CouiTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.75f else 0.25f),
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
        Spacer(Modifier.height(6.dp))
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
        CouiText(
            text = "轻触条目可前往系统处理；返回本页会自动重新检测。",
            kind = CouiTextKind.GroupFooter,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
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
    Group(title = title) {
        ids.forEachIndexed { index, id ->
            val step = stepOf(id)
            val check = model.summary.firstOrNull { it.first.id == id }?.second
            val status = check?.status ?: EnvStatus.PENDING
            val hasAction = id == OobeStepId.LSPOSED ||
                step.primaryAction != com.ghostrun.app.ui.oobe.OobeActionKind.NONE ||
                step.secondaryAction != com.ghostrun.app.ui.oobe.OobeActionKind.NONE
            if (index > 0) Divider(startIndent = 16.dp, endIndent = 16.dp)
            Item(
                onClick = if (hasAction) {
                    {
                        when {
                            id == OobeStepId.LSPOSED -> onScope()
                            step.primaryAction != com.ghostrun.app.ui.oobe.OobeActionKind.NONE ->
                                actions.runAction(step.primaryAction)
                            step.secondaryAction != com.ghostrun.app.ui.oobe.OobeActionKind.NONE ->
                                actions.runAction(step.secondaryAction)
                        }
                    }
                } else {
                    null
                },
                title = { CouiText(text = step.title, kind = CouiTextKind.ItemTitle) },
                summary = if (check?.value?.isNotBlank() == true) {
                    {
                        CouiText(
                            text = check.value,
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    null
                },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = oobeStatusGlyph(status),
                            contentDescription = null,
                            tint = oobeStatusColor(status),
                            modifier = Modifier.size(16.dp),
                        )
                        CouiText(
                            text = when (status) {
                                EnvStatus.OK -> "已完成"
                                EnvStatus.ERROR -> "待处理"
                                EnvStatus.WARN -> "建议处理"
                                EnvStatus.PENDING -> "待检测"
                            },
                            kind = CouiTextKind.GroupFooter,
                            color = oobeStatusColor(status),
                        )
                    }
                },
            )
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
        CouiScopeSelector(
            editor = scopeEditor,
            showRequestButton = true,
        )
        CouiText(
            text = "只有需要模拟步数、心率时才需要勾选目标 App；纯模拟定位可跳过。",
            kind = CouiTextKind.GroupFooter,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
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
        Group {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CouiText(
                    text = "数据与定位说明",
                    kind = CouiTextKind.GroupTitle,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                CouiText(
                    text = "GhostRun 的所有授权都在 Android 系统内完成，应用不会上传任何数据。",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurface,
                )
                CouiText(
                    text = step.subtitle,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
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
                                .background(CouiTheme.colorScheme.accent),
                        )
                        CouiText(
                            text = line,
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Checkbox) { onAgreedChange(!agreed) }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(checked = agreed)
            CouiText(
                text = "我已阅读并理解上述说明",
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurface,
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
        loading -> CouiTheme.colorScheme.onSurfaceVariant
        model.requiredMissing == 0 -> CouiStatus.success
        else -> CouiStatus.error
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CouiTheme.colorScheme.background),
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
            CouiText(
                text = "GhostRun",
                kind = CouiTextKind.HomeTitle,
                color = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            CouiText(
                text = headline,
                kind = CouiTextKind.TopBar,
                color = headlineColor,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            CouiText(
                text = if (model.requiredMissing == 0) {
                    "基础模拟定位已就绪，可以开始使用"
                } else {
                    "仍可进入，稍后可在设置 → 首次启动引导补齐"
                },
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.weight(1f))
            CouiPrimaryButton(
                text = "开始使用",
                onClick = actions.quit,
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CouiTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight()
                .fillMaxWidth()
                .align(Alignment.TopCenter)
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
                CouiIconButton(
                    icon = CouiIcons.Filled.Back,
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
                    tint = CouiTheme.colorScheme.accent,
                    modifier = Modifier.size(70.dp),
                )
                Spacer(Modifier.height(8.dp))
                CouiText(
                    text = title,
                    kind = CouiTextKind.HomeTitle,
                    color = CouiTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 15.dp),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                CouiText(
                    text = subtitle,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 15.dp),
                    textAlign = TextAlign.Center,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CouiPrimaryButton(
                    text = primaryText,
                    onClick = onPrimary,
                    enabled = primaryEnabled,
                    modifier = Modifier
                        .widthIn(max = 336.dp)
                        .fillMaxWidth(),
                )
                if (onSkip != null) {
                    // 正文里的次级动作走官方透明按钮，不再用自定义顶栏文字盒。
                    CouiTextButton(text = "跳过", onClick = onSkip)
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

private fun oobeStatusColor(status: EnvStatus): Color = when (status) {
    EnvStatus.OK -> CouiStatus.success
    EnvStatus.ERROR -> CouiStatus.error
    EnvStatus.WARN, EnvStatus.PENDING -> CouiStatus.warning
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
