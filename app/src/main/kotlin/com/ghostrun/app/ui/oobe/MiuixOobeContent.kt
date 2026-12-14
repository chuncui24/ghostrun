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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.R
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.ui.common.DisplayScale
import com.ghostrun.app.ui.miuix.MiuixOs4Button
import com.ghostrun.app.ui.miuix.miuixStatusAccent
import com.ghostrun.app.ui.miuix.miuixStatusGlyph
import com.ghostrun.app.ui.scope.MiuixScopeSelector
import com.ghostrun.app.ui.scope.rememberScopeEditorState
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.core.view.WindowCompat

/**
 * Miuix 版首次启动引导。
 *
 * 这一版不是“把 10 个步骤换皮”，而是按 HyperOS `fan.provision` 的页面结构重排：
 * 启动页 → 权限设置 → 作用域 → 协议与声明 → 完成。
 *
 * 关键版式直接对齐参考 APK：
 * - 启动页：品牌图标 + 字标 + 70dp 圆形下一步（黑色 60% 圆、白色箭头），没有顶栏、
 *   没有进度条、没有要点列表；
 * - 详情页：56dp 顶栏、70dp 预览图、32sp 居中标题、14sp 副标题、底部 50dp 主按钮
 *   （最大 336dp）和“跳过”；
 * - 完成页：90dp 图标 + 字标 + 24sp 状态 + 50dp “开始使用”。
 *
 * 业务仍然复用 [OobeSteps] / [OobeChecks] 的检查结果；权限页把多个检查合并到一页，
 * 每行直接触发对应步骤的 primary/secondary action，因此新增了 [OobeActions.runAction]。
 */
@Composable
internal fun MiuixOobeContent(model: OobeUiModel, actions: OobeActions) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_WELCOME) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    val scopeEditor = rememberScopeEditorState(onChanged = actions.refresh)
    val darkTheme = MiuixTheme.colorScheme.onBackground.luminance() > 0.5f

    // 启动页是固定的浅色原生背景，不管应用主题如何都要用深色状态栏图标；
    // 其它页跟随 Miuix 主题，避免深色页面上出现深色图标。
    OobeSystemBars(darkIcons = page == PAGE_WELCOME || !darkTheme)

    BackHandler(enabled = page in PAGE_PERMISSIONS..PAGE_NOTICE) {
        page -= 1
    }

    // 屏幕底色单独一层：转场只动页面内容，底色永远是这块不透明 surface。
    // 之前底色画在各页自己的 Box 里，跨页 alpha 一叠加，窗口黑底就会透上来，
    // 观感就是「切页的时候背景闪一下」。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface),
    ) {
        AnimatedContent(
            targetState = page,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                // 全屏页之间禁止跨页 alpha（§28）：旧页原地保持不透明，新页整幅推入；
                // 返回时新旧角色对调，旧页整幅滑出。任何一帧都至少有一张不透明页盖满屏幕。
                val goingForward = targetState > initialState
                val spec = tween<IntOffset>(durationMillis = if (goingForward) 260 else 240)
                if (goingForward) {
                    ContentTransform(
                        targetContentEnter = slideInHorizontally(spec) { it },
                        // 1px 而非 0：0px 退出会被 Compose 当成已完成，旧页提前移除（§37.9）。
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
            label = "miuixOobePage",
        ) { current ->
            when (current) {
                PAGE_WELCOME -> StartupPage(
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
private fun StartupPage(
    model: OobeUiModel,
    actions: OobeActions,
    onNext: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(oobeWelcomeBrush()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight()
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 显示大小放顶部固定区：系统字号已经把页面撑坏时，这里仍然点得到。
            OobeDisplayStepperPanel(model = model, actions = actions)
            // 对齐 provision_startup_layout：上 30% 空白 → 90dp 图标 → 字标 →
            // 中段 40%（下一步按钮贴这段底部）→ 下 20% 空白。没有顶栏和说明。
            Spacer(modifier = Modifier.weight(0.30f))
            BrandLogo(size = 104.dp)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "GhostRun",
                style = MiuixTheme.textStyles.title1,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1A1A1A),
                textAlign = TextAlign.Center,
            )
            Column(
                modifier = Modifier
                    .weight(0.40f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onNext,
                    modifier = Modifier.size(70.dp),
                    backgroundColor = Color.Black.copy(alpha = 0.60f),
                    cornerRadius = 35.dp,
                    minHeight = 70.dp,
                    minWidth = 70.dp,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_oobe_arrow),
                        contentDescription = "开始配置",
                        tint = Color.White,
                        modifier = Modifier.size(width = 31.dp, height = 22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.weight(0.20f))
        }
    }
}

/**
 * 欢迎页的「显示大小 / 字体大小」入口。
 *
 * 用加减步进而不是四枚并排胶囊：窄屏 + 系统特大字号下，四枚胶囊本身就会挤爆；
 * 步进行只有两个 30dp 圆钮，任何字号下都点得到。改动即时写回 ViewModel，
 * 根组合的 `LocalDensity` 会立刻重算，所以调整时看到的就是最终效果。
 */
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
            fontSize = 12.sp,
            color = Color(0xFF1A1A1A).copy(alpha = 0.55f),
        )
        Spacer(modifier = Modifier.weight(1f))
        OobeStepperButton(
            glyph = "−",
            enabled = !DisplayScale.isMin(value),
            onClick = { onChange(DisplayScale.prev(value)) },
        )
        Text(
            text = DisplayScale.display(value),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF1A1A1A).copy(alpha = 0.78f),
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
            .background(Color.Black.copy(alpha = if (enabled) 0.06f else 0.03f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            fontSize = 16.sp,
            color = Color(0xFF1A1A1A).copy(alpha = if (enabled) 0.75f else 0.25f),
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
    DetailScaffold(
        title = "权限设置",
        subtitle = "您可以稍后设置下列必要权限",
        icon = Icons.Filled.Security,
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
        Spacer(modifier = Modifier.height(10.dp))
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
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "轻触条目可前往系统处理；返回本页会自动重新检测。",
            style = MiuixTheme.textStyles.footnote2.copy(lineHeight = 17.sp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 4.dp),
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                ids.forEachIndexed { index, id ->
                    val step = stepOf(id)
                    val status = model.checkOf(id)?.status
                    val hasAction = id == OobeStepId.LSPOSED ||
                        step.primaryAction != OobeActionKind.NONE ||
                        step.secondaryAction != OobeActionKind.NONE
                    PermissionRow(
                        step = step,
                        status = status,
                        hasAction = hasAction,
                        onClick = {
                            when {
                                id == OobeStepId.LSPOSED -> onScope()
                                step.primaryAction != OobeActionKind.NONE ->
                                    actions.runAction(step.primaryAction)
                                step.secondaryAction != OobeActionKind.NONE ->
                                    actions.runAction(step.secondaryAction)
                            }
                        },
                    )
                    if (index != ids.lastIndex) {
                        HorizontalDivider(
                            color = MiuixTheme.colorScheme.dividerLine,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    step: OobeStep,
    status: EnvStatus?,
    hasAction: Boolean,
    onClick: () -> Unit,
) {
    val accent = status?.let { miuixStatusAccent(it) }
        ?: MiuixTheme.colorScheme.onSurfaceVariantSummary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(
                if (hasAction) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = step.title,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (step.required) {
            OobeTag(text = "必需", color = MiuixTheme.colorScheme.primary)
        }
        Icon(
            imageVector = miuixStatusGlyph(status ?: EnvStatus.PENDING),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp),
        )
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
    DetailScaffold(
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
        MiuixScopeSelector(
            editor = scopeEditor,
            showRequestButton = true,
        )
        OobeTextAction(
            text = "打开 LSPosed 管理器（模块需在管理器内启用）",
            onClick = { actions.runAction(OobeActionKind.OPEN_LSPOSED) },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MiuixTheme.textStyles.footnote2,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "只有需要模拟步数、心率时才需要勾选目标 App；纯模拟定位可跳过。",
            style = MiuixTheme.textStyles.footnote2.copy(lineHeight = 17.sp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 4.dp),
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
    val notice = stepOf(OobeStepId.LEAK_NOTICE)
    DetailScaffold(
        title = "协议与声明",
        subtitle = "请阅读并确认以下说明",
        icon = notice.icon,
        onBack = onBack,
        primaryText = "下一步",
        onPrimary = onNext,
        primaryEnabled = agreed,
        onSkip = onNext,
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "数据与定位说明",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = "GhostRun 的所有授权都在 Android 系统内完成，应用不会上传任何数据。",
                    style = MiuixTheme.textStyles.body2.copy(lineHeight = 22.sp),
                    color = MiuixTheme.colorScheme.onBackground,
                )
                Text(
                    text = notice.subtitle,
                    style = MiuixTheme.textStyles.body2.copy(lineHeight = 22.sp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                notice.bullets.forEach { line ->
                    BulletLine(
                        text = line,
                        textStyle = MiuixTheme.textStyles.body2.copy(lineHeight = 20.sp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Checkbox) { onAgreedChange(!agreed) }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(
                state = ToggleableState(agreed),
                onClick = null,
            )
            Text(
                text = "我已阅读并理解上述说明",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onBackground,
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
        loading -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        model.requiredMissing == 0 -> miuixStatusAccent(EnvStatus.OK)
        else -> miuixStatusAccent(EnvStatus.ERROR)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight()
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.weight(1f))
            BrandLogo(size = 96.dp)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "GhostRun",
                style = MiuixTheme.textStyles.title1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = headline,
                style = MiuixTheme.textStyles.title2.copy(fontSize = 24.sp),
                fontWeight = FontWeight.SemiBold,
                color = headlineColor,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (model.requiredMissing == 0) {
                    "基础模拟定位已就绪，可以开始使用"
                } else {
                    "仍可进入，稍后可在设置 → 首次启动引导补齐"
                },
                style = MiuixTheme.textStyles.body2.copy(lineHeight = 21.sp),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.weight(1f))
            MiuixOs4Button(
                text = "开始使用",
                onClick = actions.quit,
                modifier = Modifier
                    .widthIn(max = 336.dp)
                    .fillMaxWidth(),
                role = GlassDialogButtonRole.Primary,
            )
            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}

@Composable
private fun DetailScaffold(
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
            .background(MiuixTheme.colorScheme.surface),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight()
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            DetailTopBar(onBack = onBack)
            StepHeader(icon = icon, title = title, subtitle = subtitle)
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
                MiuixOs4Button(
                    text = primaryText,
                    onClick = onPrimary,
                    enabled = primaryEnabled,
                    modifier = Modifier
                        .widthIn(max = 336.dp)
                        .fillMaxWidth(),
                    role = GlassDialogButtonRole.Primary,
                )
                if (onSkip != null) {
                    OobeTextAction(
                        text = "跳过",
                        onClick = onSkip,
                        modifier = Modifier
                            .widthIn(max = 336.dp)
                            .fillMaxWidth(),
                        textStyle = MiuixTheme.textStyles.body2,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailTopBar(onBack: () -> Unit) {
    // 对齐 provision_actionbar_layout：距顶 50dp（含状态栏）→ 26dp padding，
    // 高 56dp、左右 20dp、返回图标 40dp。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 26.dp, bottom = 2.dp)
            .padding(horizontal = 20.dp)
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(40.dp),
            backgroundColor = Color.Transparent,
            cornerRadius = 20.dp,
            minHeight = 40.dp,
            minWidth = 40.dp,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                contentDescription = "上一步",
                tint = MiuixTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StepHeader(icon: ImageVector, title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.size(70.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp),
            textAlign = TextAlign.Center,
            style = MiuixTheme.textStyles.title1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp),
            textAlign = TextAlign.Center,
            style = MiuixTheme.textStyles.body2.copy(lineHeight = 21.sp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun BrandLogo(size: Dp) {
    Image(
        painter = painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}

@Composable
private fun BulletLine(text: String, textStyle: TextStyle) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary),
        )
        if (text.startsWith("adb ")) {
            BasicText(
                text = text,
                style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                ),
            )
        } else {
            Text(
                text = text,
                style = textStyle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun OobeTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = MiuixTheme.textStyles.footnote1,
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minWidth = 0.dp,
        minHeight = 40.dp,
        cornerRadius = 8.dp,
        insideMargin = PaddingValues(horizontal = 12.dp),
        textStyle = textStyle,
        colors = ButtonDefaults.textButtonColors(
            color = Color.Transparent,
            disabledColor = Color.Transparent,
            textColor = MiuixTheme.colorScheme.primary,
            disabledTextColor = MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        ),
    )
}

@Composable
private fun OobeTag(text: String, color: Color) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MiuixTheme.textStyles.footnote2,
        fontWeight = FontWeight.Medium,
        color = color,
    )
}

private fun stepOf(id: OobeStepId): OobeStep =
    OobeSteps.all.first { it.id == id }

private fun OobeUiModel.checkOf(id: OobeStepId): OobeCheck? =
    summary.firstOrNull { it.first.id == id }?.second

@Composable
private fun OobeSystemBars(darkIcons: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    SideEffect {
        val activity = context.findActivity() ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = darkIcons
            isAppearanceLightNavigationBars = darkIcons
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun oobeWelcomeBrush(): Brush =
    // 取自 HyperOS 原生 OOBE 启动背景：奶油白 → 粉 → 长春花蓝。
    // 原版启动页不跟随深色主题，固定这块浅色底，所以字标和 70dp 圆钮也用固定色。
    Brush.verticalGradient(
        0.0f to Color(0xFFFFF3E8),
        0.42f to Color(0xFFFFD6DE),
        1.0f to Color(0xFFD8D9FF),
    )
