package com.ghostrun.app.ui.miuix

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.R
import com.ghostrun.app.ui.common.DeveloperAvatar
import com.ghostrun.app.ui.common.GhostRunDeveloper
import com.ghostrun.app.ui.common.GhostRunLegal
import com.ghostrun.app.ui.common.ghostRunDevelopers
import com.ghostrun.app.ui.common.UpdateCheckPhase
import com.ghostrun.app.ui.common.UpdateCheckState
import com.ghostrun.app.ui.common.rememberUpdateCheckState
import com.ghostrun.app.ui.common.updateCheckCopy
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix 标准「关于」页。
 *
 * 版式对齐 Miuix Gallery 的 About：
 * - 全屏柔和渐变背景 + 居中 App 图标 / 标题 / 版本（随列表滚走）；
 * - 顶栏默认只有返回键，内容上滑后才淡入「关于」标题；
 * - 三张 GlassCard：开发者、项目入口、许可入口；行尾只放英文值，不放副标题。
 * 与 Gallery 的差异：图标用 GhostRun 自己的跑步符号（工程里没有位图 launcher 可直接取），
 * 「Third Party Licenses」用 GlassDialog 列依赖清单，不额外开二级页。
 */
@Composable
internal fun MiuixAboutScreen(
    onBack: () -> Unit,
    onOpenDoc: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val glassSupported = glassEffectsEnabled()
    val surface = MiuixTheme.colorScheme.surface
    val backdrop = if (glassSupported) {
        rememberLayerBackdrop(backgroundColor = surface)
    } else {
        null
    }

    val density = LocalDensity.current
    var barHeightPx by remember { mutableIntStateOf(0) }
    val barHeight = with(density) { barHeightPx.toDp() }

    val scrolled by remember { androidx.compose.runtime.derivedStateOf { listState.canScrollBackward } }
    val titleAlpha by animateFloatAsState(
        targetValue = if (scrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "aboutTitleAlpha",
    )

    var showLicenses by remember { mutableStateOf(false) }

    // 「检查更新」状态三套皮肤共用同一份实现（ui/common/UpdateCheck.kt）。
    val updateState = rememberUpdateCheckState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surface),
    ) {
        // 全屏流动渐变必须画在玻璃采样层「之外」。
        // 它每帧都在重绘，一旦被 layerBackdrop 录进离屏纹理，退场（expansion）动画把页面缩回
        // 源元素大小时只会更新可视区的脏区，未被覆盖的屏幕右侧会留着上一帧的彩色光斑
        // （实机反馈：从关于页返回后右边还挂着一块青色光效）。
        // 顺带把顶栏区域也让出来：玻璃栏只采样列表内容，不再把整幅渐变糊进标题栏。
        AboutGradientBackground(modifier = Modifier.fillMaxSize())

        // 列表单独一层玻璃采样：顶栏的 progressive blur 只糊滚动内容。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = barHeight + 12.dp,
                    bottom = 36.dp,
                ),
            ) {
                item(key = "aboutHero") {
                    AboutHero()
                }
                item(key = "aboutDeveloperLabel") {
                    Text(
                        text = "开发者",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                    )
                }
                item(key = "aboutDevelopers") {
                    AboutCard {
                        ghostRunDevelopers.forEachIndexed { index, developer ->
                            if (index > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 74.dp)
                                        .height(0.5.dp)
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                                )
                            }
                            AboutDeveloperRow(
                                developer = developer,
                                onClick = { uriHandler.openUri(developer.profileUrl) },
                            )
                        }
                    }
                }
                item(key = "aboutDeveloperSpacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
                item(key = "aboutLinks") {
                    AboutCard {
                        AboutRow(
                            title = "查看源码",
                            value = "GitHub",
                            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun") },
                        )
                        AboutRow(
                            title = "问题反馈",
                            value = "Issues",
                            onClick = { uriHandler.openUri("https://github.com/chuncui24/ghostrun/issues") },
                        )
                        AboutRow(
                            title = "检查更新",
                            value = if (updateState.isChecking) "检查中…" else null,
                            onClick = { updateState.check() },
                        )
                    }
                }
                item(key = "aboutLegalSpacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
                item(key = "aboutLegalLabel") {
                    Text(
                        text = "法律信息",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                    )
                }
                item(key = "aboutLegal") {
                    AboutCard {
                        GhostRunLegal.documents.forEach { doc ->
                            AboutRow(
                                title = doc.title,
                                value = null,
                                onClick = { onOpenDoc(doc.id) },
                            )
                        }
                    }
                }
                item(key = "aboutLicenseSpacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
                item(key = "aboutLicense") {
                    AboutCard {
                        AboutRow(
                            title = "开源许可",
                            value = "GPL-3.0",
                            onClick = { uriHandler.openUri("https://www.gnu.org/licenses/gpl-3.0.html") },
                        )
                        AboutRow(
                            title = "第三方许可",
                            value = null,
                            onClick = { showLicenses = true },
                        )
                    }
                }
            }
        }

        // OS4 顶部渐变模糊带：和列表页同一套 progressive blur，滚动时标题区被糊住。
        // 高度严格等于栏高：带子底部就是正文起始线（contentPadding top = barHeight + 12dp），
        // 多出来的那 26dp 会直接糊住首屏内容。
        MiuixOs4TopBlurBand(
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.TopCenter),
            height = barHeight,
        )

        GlassTopAppBar(
            title = "关于",
            largeTitle = "关于",
            expandable = false,
            scrollBehavior = scrollBehavior,
            backdrop = backdrop,
            // 带子由 MiuixOs4TopBlurBand 统一绘制，避免两层叠加发灰。
            progressiveBlur = false,
            titleAlpha = { titleAlpha },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { barHeightPx = it.height },
            navigationIcon = {
                GlassIconButton(onClick = onBack) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                        contentDescription = "返回",
                    )
                }
            },
        )
    }

    ThirdPartyLicensesDialog(
        show = showLicenses,
        onDismiss = { showLicenses = false },
    )

    MiuixUpdateResultDialog(
        state = updateState,
        onOpenRelease = { uriHandler.openUri(it) },
    )
}

@Composable
private fun AboutHero() {
    // 对齐 Miuix Gallery / HyperOS 关于页：图标-名称-版本整体居中，
    // 上下各留一大段呼吸区，卡片从屏幕中段才开始（不是紧贴版本号）。
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 44.dp, bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .background(Color.White, RoundedCornerShape(GhostShapes.card)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_directions_run),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(58.dp),
            )
        }
        Text(
            text = "GhostRun",
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 38.sp,
            lineHeight = 44.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
        )
        Text(
            text = "v" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/** OS4 关于页分组卡：半透明玻璃卡，渐变背景透得出来（和 Gallery 关于页同一质感）。 */
@Composable
private fun AboutCard(content: @Composable ColumnScope.() -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = GhostShapes.card,
        insideMargin = PaddingValues(0.dp),
        colors = GlassCardDefaults.colors(
            color = MiuixTheme.colorScheme.surface.copy(alpha = 0.74f),
        ),
        content = content,
    )
}

/**
 * 关于页单行入口：标题 17sp 半粗、右侧值 15sp 次要色 + chevron。
 *
 * 用 Miuix `BasicComponent` 而不是手写 Row：OS4 的按压水波、行高（54dp）、
 * 左右 16dp 内边距都由库给，和设置页其它条目保持同一节奏。
 */
@Composable
private fun AboutRow(
    title: String,
    value: String?,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        onClick = onClick,
        endActions = {
            if (value != null) {
                Text(
                    text = value,
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                )
            }
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions.copy(alpha = 0.7f),
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(20.dp),
            )
        },
    )
}

/**
 * 关于页开发者行：头像 + 昵称 + @handle + chevron，整行可点跳 GitHub 主页。
 *
 * 与 [AboutRow] 一样吃 54dp 行高与水波，但左侧换成头像，不用 BasicComponent
 * （它只接受标题字符串，塞不进 44dp 的圆形头像）。
 */
@Composable
private fun AboutDeveloperRow(
    developer: GhostRunDeveloper,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeveloperAvatar(developer = developer, size = 44.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = developer.displayName,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "@" + developer.handle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
            )
        }
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions.copy(alpha = 0.7f),
            modifier = Modifier
                .padding(start = 6.dp)
                .size(20.dp),
        )
    }
}

/** 全屏柔和渐变：四个大半径光团缓慢漂移，和 Miuix Gallery 的 About 背景同一路数。 */
@Composable
private fun AboutGradientBackground(modifier: Modifier = Modifier) {
    val scheme = MiuixTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val phase by rememberInfiniteTransition(label = "aboutBackground").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aboutBackgroundPhase",
    )

    // clipToBounds：光团半径按「宽度」算（0.44–0.58w），圆心又贴着屏幕边缘，画出来的圆会大幅
    // 超出节点边界（右侧青色团最远到 1.4w）。DrawScope 默认不裁剪，越界绘制既会盖到父层，
    // 也会在转场缩放 / 离屏采样时留下清不掉的脏区——实机表现就是「返回完成后右边还挂着光效」。
    Canvas(modifier = modifier.clipToBounds()) {
        val w = size.width
        val h = size.height
        drawRect(
            brush = Brush.linearGradient(
                colors = if (dark) {
                    listOf(Color(0xFF0A0D16), Color(0xFF121326), Color(0xFF171225))
                } else {
                    listOf(Color(0xFFF7F2FF), Color(0xFFFFF3F8), Color(0xFFEEF5FF))
                },
                start = Offset(0f, 0f),
                end = Offset(w * 0.85f, h),
            ),
        )

        val t = phase * 2f * PI.toFloat()
        val baseAlpha = if (dark) 0.30f else 0.34f
        fun blob(cx: Float, cy: Float, radius: Float, color: Color, alpha: Float) {
            val center = Offset(cx * w, cy * h)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = alpha),
                        color.copy(alpha = alpha * 0.45f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius * w,
                ),
                radius = radius * w,
                center = center,
            )
        }

        blob(0.10f + 0.10f * sin(t), 0.10f + 0.08f * cos(t * 1.2f), 0.58f, scheme.primary, baseAlpha)
        blob(0.94f + 0.05f * cos(t * 0.8f + 1.4f), 0.20f + 0.10f * sin(t * 0.9f), 0.46f, Color(0xFF35C9FF), baseAlpha * 0.62f)
        blob(0.80f + 0.12f * sin(t * 0.7f + 2.2f), 0.76f + 0.08f * cos(t * 0.9f), 0.52f, Color(0xFF8B6CFF), baseAlpha * 0.70f)
        blob(0.12f + 0.08f * cos(t * 1.1f + 1.9f), 0.90f + 0.06f * sin(t * 0.8f), 0.44f, Color(0xFFFF6FB5), baseAlpha * 0.55f)

        // 顶部冷白高光，避免状态栏区域太闷。
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (dark) 0.05f else 0.32f),
                    Color.Transparent,
                ),
                start = Offset(0f, 0f),
                end = Offset(w * 0.55f, h * 0.4f),
            ),
        )
    }
}

@Composable
private fun ThirdPartyLicensesDialog(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        show = show,
        title = "第三方许可",
        backdrop = null,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LicenseEntry("Miuix", "Apache-2.0")
                LicenseEntry("AndroidX / Jetpack Compose", "Apache-2.0")
                LicenseEntry("Kotlin / Kotlin Coroutines", "Apache-2.0")
                LicenseEntry("高德地图 SDK", "高德开放平台许可")
                LicenseEntry("LSPosed", "GPL-3.0")
                LicenseEntry("JetBrains Compose Multiplatform", "Apache-2.0")
            }
            Spacer(modifier = Modifier.height(16.dp))
            MiuixOs4DialogActions(
                dismissText = null,
                confirmText = "完成",
                onDismiss = onDismiss,
                onConfirm = onDismiss,
            )
        }
    }
}

@Composable
private fun LicenseEntry(name: String, license: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = name,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = license,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
        )
    }
}

/**
 * 「检查更新」结果弹窗：玻璃弹窗 + 可滚动正文（Release 说明可能很长）。
 *
 * 只有「发现新版本」给两个动作（取消 / 前往下载）；已是最新或失败时只留「知道了」。
 */
@Composable
private fun MiuixUpdateResultDialog(
    state: UpdateCheckState,
    onOpenRelease: (String) -> Unit,
) {
    val result = state.result ?: return
    val copy = updateCheckCopy(result)
    GlassDialog(
        show = state.phase == UpdateCheckPhase.FINISHED,
        title = copy.title,
        // 弹窗在页面 layerBackdrop 的采样范围内，不能再采样同一份内容。
        backdrop = null,
        onDismissRequest = state::dismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = copy.message,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = MiuixTheme.textStyles.body1.fontSize,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            MiuixDialogActions(
                dismissText = if (copy.releaseUrl != null) "取消" else null,
                confirmText = copy.confirmLabel,
                onDismiss = state::dismiss,
                onConfirm = {
                    val url = copy.releaseUrl
                    state.dismiss()
                    if (url != null) onOpenRelease(url)
                },
            )
        }
    }
}
