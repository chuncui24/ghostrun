package com.ghostrun.editor.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class Scene { Welcome, Step, Done }

private class FormState(initial: LauncherSettings) {
    var languageIndex by mutableStateOf(
        when (initial.language) {
            "zh" -> 1
            "en" -> 2
            else -> 0
        },
    )
    var accepted by mutableStateOf(false)
    var autoStart by mutableStateOf(initial.autoStart)
    var closeToTray by mutableStateOf(initial.closeToTray)
    var apiPort by mutableStateOf(initial.apiPort.toString())
    var webPort by mutableStateOf(initial.webPort.toString())
    var amapKey by mutableStateOf(initial.amapKey)
    var amapSecurity by mutableStateOf(initial.amapSecurityJsCode)
    var uiScale by mutableStateOf(initial.uiScale)
    var fontScale by mutableStateOf(initial.fontScale)
    var notice by mutableStateOf<String?>(null)
    var pressed by mutableStateOf<String?>(null)
}

@Composable
fun OobeScreen(
    icon: Painter,
    initial: LauncherSettings,
    onFinish: (LauncherSettings) -> Unit,
    auto: Boolean = false,
) {
    val form = remember(initial) { FormState(initial) }
    val scope = rememberCoroutineScope()

    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val w = rootSize.width.toFloat()
    val h = rootSize.height.toFloat()
    val density = LocalDensity.current.density

    val welcomeCenter = Offset(w / 2f, h * 0.38f)
    val headerCenter = Offset(w / 2f, 44f * density)
    val doneCenter = Offset(w / 2f, h * 0.35f)

    val center = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    // heroSize 存的是**像素**（下面 .size((heroSize.value / density).dp) 会除回去）。
    // 所有 animateTo / snapTo 的目标值都必须乘 density——漏乘的话在 150%/200% 缩放屏上
    // 切页后图标会明显缩小（dp 数值被当成像素用）。
    val heroSize = remember { Animatable(OobeTokens.HeroWelcomeDp * density) }
    val page = remember { Animatable(0f) }
    val chrome = remember { Animatable(0f) }
    val gradient = remember { Animatable(1f) }
    val arrow = remember { Animatable(0f) }
    val arrowAlpha = remember { Animatable(1f) }
    val wordAlpha = remember { Animatable(0f) }
    val doneAlpha = remember { Animatable(0f) }

    var scene by remember { mutableStateOf(Scene.Welcome) }
    var step by remember { mutableStateOf(2) }

    fun start() {
        if (scene != Scene.Welcome) return
        scene = Scene.Step
        step = 2
        scope.launch {
            page.snapTo(0f)
            chrome.snapTo(0f)
            launch { center.animateTo(headerCenter, tween(OobeTokens.WelcomeMorphMs, easing = OobeTokens.EaseHero)) }
            launch { heroSize.animateTo(OobeTokens.HeroHeaderDp * density, tween(OobeTokens.WelcomeMorphMs, easing = OobeTokens.EaseHero)) }
            launch { wordAlpha.animateTo(0f, tween(150, easing = OobeTokens.EasePage)) }
            launch { gradient.animateTo(0f, tween(640, easing = OobeTokens.EasePage)) }
            launch { arrow.animateTo(1f, tween(420, easing = OobeTokens.EaseHero)) }
            arrowAlpha.animateTo(1f, tween(100))
            launch { chrome.animateTo(1f, tween(320, easing = OobeTokens.EasePage)) }
            page.animateTo(1f, tween(OobeTokens.PageMs, easing = OobeTokens.EasePage))
        }
    }

    fun finish() {
        if (scene != Scene.Step) return
        scene = Scene.Done
        scope.launch {
            launch { center.animateTo(doneCenter, tween(OobeTokens.HeroMorphMs, easing = OobeTokens.EaseHero)) }
            launch { heroSize.animateTo(OobeTokens.HeroDoneDp * density, tween(OobeTokens.HeroMorphMs, easing = OobeTokens.EaseHero)) }
            launch { gradient.animateTo(1f, tween(520, easing = OobeTokens.EasePage)) }
            launch { page.animateTo(0f, tween(220, easing = OobeTokens.EasePage)) }
            launch { chrome.animateTo(0f, tween(160)) }
            launch { arrowAlpha.animateTo(0f, tween(160)) }
            delay(480)
            launch { wordAlpha.animateTo(1f, tween(OobeTokens.RevealMs, easing = OobeTokens.EaseEmphasized)) }
            doneAlpha.animateTo(1f, tween(OobeTokens.PageMs, easing = OobeTokens.EasePage))
        }
    }

    fun back() {
        if (scene != Scene.Step) return
        if (step > 2) {
            step -= 1
            return
        }
        scene = Scene.Welcome
        step = 2
        scope.launch {
            launch { center.animateTo(welcomeCenter, tween(OobeTokens.WelcomeMorphMs, easing = OobeTokens.EaseHero)) }
            launch { heroSize.animateTo(OobeTokens.HeroWelcomeDp * density, tween(OobeTokens.WelcomeMorphMs, easing = OobeTokens.EaseHero)) }
            launch { gradient.animateTo(1f, tween(520, easing = OobeTokens.EasePage)) }
            launch { arrow.animateTo(0f, tween(420, easing = OobeTokens.EaseHero)) }
            launch { page.animateTo(0f, tween(200, easing = OobeTokens.EasePage)) }
            launch { chrome.animateTo(0f, tween(160)) }
            page.snapTo(0f)
            chrome.snapTo(0f)
            wordAlpha.animateTo(1f, tween(OobeTokens.RevealMs, easing = OobeTokens.EaseEmphasized))
        }
    }

    fun reset() {
        scene = Scene.Welcome
        step = 2
        form.accepted = false
        scope.launch {
            doneAlpha.animateTo(0f, tween(160))
            wordAlpha.animateTo(0f, tween(160))
            launch { center.animateTo(welcomeCenter, tween(OobeTokens.WelcomeMorphMs, easing = OobeTokens.EaseHero)) }
            launch { heroSize.animateTo(OobeTokens.HeroWelcomeDp * density, tween(OobeTokens.WelcomeMorphMs, easing = OobeTokens.EaseHero)) }
            launch { gradient.animateTo(1f, tween(520, easing = OobeTokens.EasePage)) }
            launch { arrow.animateTo(0f, tween(420, easing = OobeTokens.EaseHero)) }
            launch { arrowAlpha.animateTo(1f, tween(200)) }
            page.snapTo(0f)
            chrome.snapTo(0f)
            delay(300)
            wordAlpha.animateTo(1f, tween(OobeTokens.RevealMs, easing = OobeTokens.EaseEmphasized))
        }
    }

    fun commit() {
        val port = { raw: String, fallback: Int -> raw.toIntOrNull()?.takeIf { it in 1024..65535 } ?: fallback }
        onFinish(
            LauncherSettings(
                apiPort = port(form.apiPort, initial.apiPort),
                webPort = port(form.webPort, initial.webPort),
                autoStart = form.autoStart,
                closeToTray = form.closeToTray,
                amapKey = form.amapKey.trim(),
                amapSecurityJsCode = form.amapSecurity.trim(),
                language = when (form.languageIndex) {
                    1 -> "zh"
                    2 -> "en"
                    else -> "system"
                },
                uiScale = DisplayScale.clamp(form.uiScale),
                fontScale = DisplayScale.clamp(form.fontScale),
                oobeDone = true,
            ).normalized(),
        )
    }

    fun advance() {
        when (scene) {
            Scene.Welcome -> start()
            Scene.Step -> {
                if (step < OobeTokens.StepCount) step += 1 else finish()
            }
            Scene.Done -> commit()
        }
    }

    LaunchedEffect(rootSize) {
        if (rootSize != IntSize.Zero && center.value == Offset.Zero) {
            center.snapTo(welcomeCenter)
            heroSize.snapTo(OobeTokens.HeroWelcomeDp * density)
            page.snapTo(0f)
            wordAlpha.animateTo(1f, tween(OobeTokens.RevealMs, easing = OobeTokens.EaseEmphasized))
        }
    }

    LaunchedEffect(auto, rootSize) {
        if (!auto || rootSize == IntSize.Zero) return@LaunchedEffect
        form.languageIndex = 1
        delay(7000)
        start()
        delay(700)
        form.languageIndex = 2
        delay(2000)
        advance()
        delay(700)
        form.accepted = true
        delay(1400)
        advance()
        delay(1800)
        advance()
        delay(2500)
        finish()
    }

    LaunchedEffect(form.notice) {
        if (form.notice != null) {
            delay(2600)
            form.notice = null
        }
    }

    val lang = when (form.languageIndex) {
        0 -> systemUiLang()
        1 -> UiLang.Zh
        else -> UiLang.En
    }

    CompositionLocalProvider(LocalForm provides form, LocalUiLang provides lang) {
        Box(
            Modifier
                .size(420.dp, 640.dp)
                .background(OobePalette.Bg)
                .onSizeChanged { rootSize = it },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = gradient.value }
                    .background(
                        Brush.verticalGradient(
                            0f to OobePalette.GradientTop,
                            1f to OobePalette.GradientBottom,
                        )
                    ),
            )

            // 显示大小 / 字体大小：放在欢迎页顶部固定区。
            // 桌面窗口只有 420×640，放在中段会和品牌图标抢位置；顶部两行步进器
            // 不改版式高度，也不会被系统字号撑出屏幕。
            if (scene == Scene.Welcome) {
                OobeScalePanel(form = form)
            }

            if (page.value > 0.01f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = page.value
                            val s = OobeTokens.PageEnterScale - (OobeTokens.PageEnterScale - 1f) * page.value
                            scaleX = s
                            scaleY = s
                        }
                        .blur(run { val b = 1f - page.value; (b * b * 8f).dp }),
                ) {
                    StepCrossfade(step = step)
                }
            }

        // 欢迎页版本信息
        if (rootSize != IntSize.Zero && scene == Scene.Welcome) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, (center.value.y + heroSize.value / 2f + 60f * density).roundToInt()) },
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    text = tr(lang, "桌面路线编辑器 · Windows / Linux", "Desktop route editor · Windows / Linux"),
                    color = OobePalette.Muted.copy(alpha = wordAlpha.value.coerceIn(0f, 1f)),
                    fontSize = 11.sp,
                )
            }
        }

        // 完成页标题
        if (scene == Scene.Done) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, (center.value.y + heroSize.value / 2f + 76f * density).roundToInt()) }
                    .graphicsLayer { alpha = doneAlpha.value },
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr(lang, "设置完成", "Setup complete"), color = OobePalette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(tr(lang, "语言、基础项和高德 Key 都可以在设置里随时改", "Language, basics, and AMap key can be changed later"), color = OobePalette.Muted, fontSize = 10.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(tr(lang, "v$LAUNCHER_VERSION · 桌面版", "v$LAUNCHER_VERSION · Desktop"), color = OobePalette.Muted.copy(alpha = 0.7f), fontSize = 10.sp)
                }
            }
        }

        // 字标
        if (rootSize != IntSize.Zero) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, (center.value.y + heroSize.value / 2f + 18f * density).roundToInt()) },
                contentAlignment = Alignment.TopCenter,
            ) {
                BasicText(
                    "GhostRun",
                    style = TextStyle(
                        brush = Brush.linearGradient(listOf(Color(0xFF7FB0FF), Color(0xFF2F6BFF))),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1).sp,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = wordAlpha.value },
                )
            }
        }

        // 步数 + 进度
        if (scene == Scene.Step) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, end = 24.dp)
                    .graphicsLayer { alpha = chrome.value },
                contentAlignment = Alignment.TopEnd,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x1FFFFFFF))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("$step / ${OobeTokens.StepCount}", color = OobePalette.Text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
            OobeProgressBar(
                step = step,
                modifier = Modifier
                    .padding(top = 62.dp, start = 24.dp, end = 24.dp)
                    .graphicsLayer { alpha = chrome.value },
            )
        }

        // 底部主按钮
        if (scene != Scene.Welcome) {
            val label = when {
                scene == Scene.Done -> tr(lang, "开始使用", "Get started")
                step == OobeTokens.StepCount -> tr(lang, "完成设置", "Finish")
                else -> tr(lang, "继续", "Continue")
            }
            val enabled = (scene == Scene.Done) || (step != 3 || form.accepted)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp)
                    .graphicsLayer { alpha = if (scene == Scene.Done) doneAlpha.value else page.value },
            ) {
                Button(
                    onClick = { advance() },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    minHeight = 48.dp,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // 高德页的底部固定说明，避免被按钮压住
        if (scene == Scene.Step && step == OobeTokens.StepCount) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 84.dp)
                    .graphicsLayer { alpha = page.value },
            ) {
                Text(
                    tr(
                        lang,
                        "Key 只保存在本机；缺一项地图会白屏，可稍后在设置里补。",
                        "Key stays local. A missing field blanks the map; fix it in Settings.",
                    ),
                    color = OobePalette.Muted,
                    fontSize = 10.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // hero
        if (rootSize != IntSize.Zero) {
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (center.value.x - heroSize.value / 2f).roundToInt(),
                            (center.value.y - heroSize.value / 2f).roundToInt(),
                        )
                    }
                    .size((heroSize.value / density).dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // 欢迎页箭头 / 返回键
        if (arrowAlpha.value > 0.01f && rootSize != IntSize.Zero) {
            val startPoint = Offset(w / 2f, h - 112f * density)
            val endPoint = Offset(32f * density, 32f * density)
            Box(
                Modifier
                    .offset { IntOffset((startPoint.x - 28f * density).roundToInt(), (startPoint.y - 28f * density).roundToInt()) }
                    .size(56.dp)
                    .graphicsLayer {
                        translationX = (endPoint.x - startPoint.x) * arrow.value
                        translationY = (endPoint.y - startPoint.y) * arrow.value
                        val s = 1f - (1f - OobeTokens.HeroHeaderDp / 56f) * arrow.value
                        scaleX = s
                        scaleY = s
                        rotationZ = 180f * arrow.value
                        alpha = arrowAlpha.value
                    }
                    .clip(CircleShape)
                    .background(Color(0x1FFFFFFF))
                    .border(1.dp, Color(0x40FFFFFF), CircleShape)
                    .clickable {
                        when (scene) {
                            Scene.Welcome -> start()
                            Scene.Step -> back()
                            Scene.Done -> Unit
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("→", color = OobePalette.Text, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 欢迎页底部提示
        if (scene == Scene.Welcome) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 48.dp)
                    .graphicsLayer { alpha = wordAlpha.value },
            ) {
                Text(tr(lang, "欢迎页 1 / 5 · 约 1 分钟完成", "Welcome 1 / 5 · About a minute"), color = OobePalette.Muted, fontSize = 11.sp)
            }
        }

        form.notice?.let {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 86.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            ) {
                Text(it, color = OobePalette.Accent, fontSize = 11.sp, lineHeight = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
        }
    }
}

@Composable
private fun StepCrossfade(step: Int) {
    val density = LocalDensity.current.density
    var current by remember { mutableStateOf(step) }
    var previous by remember { mutableStateOf(step) }
    val p = remember { Animatable(1f) }

    LaunchedEffect(step) {
        if (step != current) {
            previous = current
            current = step
            p.snapTo(0f)
            p.animateTo(1f, tween(OobeTokens.PageMs, easing = OobeTokens.EasePage))
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (p.value < 0.999f) {
            StepPage(
                step = previous,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = (1f - p.value) * (1f - p.value)
                        translationY = -20f * density * p.value
                    }
                    .blur((p.value * 8f).dp),
            )
        }
        StepPage(
            step = current,
            modifier = Modifier
                .graphicsLayer { alpha = p.value }
                .blur(run { val b = 1f - p.value; (b * b * 8f).dp }),
        )
    }
}

@Composable
private fun StepPage(step: Int, modifier: Modifier = Modifier) {
    val lang = LocalUiLang.current
    val title = when (step) {
        2 -> tr(lang, "语言设置", "Language")
        3 -> tr(lang, "免责声明", "Disclaimer")
        4 -> tr(lang, "基础设置", "Basics")
        else -> tr(lang, "高德 Web Key", "AMap Web Key")
    }
    val subtitle = when (step) {
        2 -> tr(lang, "选择 GhostRun 的界面语言，OOBE 会立即切换。", "Pick GhostRun's interface language. Switching is immediate.")
        3 -> tr(lang, "开始之前，请先读完这一段。", "Please read this before you start.")
        4 -> tr(lang, "决定启动器的启动方式和本地服务端口。", "Choose how the launcher starts and which local ports it uses.")
        else -> tr(lang, "路线编辑器用高德 JS API 显示底图，需要一对 Web 端 Key。", "AMap JS API basemap needs a Web key and security code.")
    }

    Column(
        modifier
            .fillMaxSize()
            .padding(top = 98.dp, start = 24.dp, end = 24.dp, bottom = 96.dp),
    ) {
        Text(
            tr(lang, "第 $step 步 / 共 ${OobeTokens.StepCount} 步", "Step $step of ${OobeTokens.StepCount}"),
            color = OobePalette.Muted.copy(alpha = 0.9f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(6.dp))
        Text(title, color = OobePalette.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(5.dp))
        Text(subtitle, color = OobePalette.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(16.dp))

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (step) {
                2 -> LanguagePage()
                3 -> DisclaimerPage()
                4 -> BasicsPage()
                else -> AmapPage()
            }
        }
    }
}

@Composable
private fun ColumnScope.LanguagePage() {
    val form = LocalForm.current
    val lang = LocalUiLang.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(),
    ) {
        LanguageOptionRow(
            title = tr(lang, "跟随系统", "System default"),
            description = tr(
                lang,
                "使用系统显示语言（当前为${if (systemUiLang() == UiLang.Zh) "简体中文" else "英文"}）",
                "Use the system display language (currently ${if (systemUiLang() == UiLang.Zh) "Simplified Chinese" else "English"})",
            ),
            selected = form.languageIndex == 0,
            onSelect = { form.languageIndex = 0 },
        )
        HorizontalDivider(modifier = Modifier.padding(start = 16.dp), thickness = 1.dp, color = MiuixTheme.colorScheme.dividerLine)
        LanguageOptionRow(
            title = tr(lang, "简体中文", "Simplified Chinese"),
            description = tr(lang, "当前版本的完整界面文案", "Complete UI copy in this build"),
            selected = form.languageIndex == 1,
            onSelect = { form.languageIndex = 1 },
        )
        HorizontalDivider(modifier = Modifier.padding(start = 16.dp), thickness = 1.dp, color = MiuixTheme.colorScheme.dividerLine)
        LanguageOptionRow(
            title = "English",
            description = tr(lang, "English UI (preview)", "Full English setup flow"),
            selected = form.languageIndex == 2,
            onSelect = { form.languageIndex = 2 },
        )
    }
    Text(
        tr(
            lang,
            "选 English 会立即切换这组设置页，并保存给编辑器使用。",
            "English switches this setup flow immediately and is saved for the editor.",
        ),
        color = OobePalette.Muted,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun LanguageOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .background(if (selected) OobePalette.Accent.copy(alpha = 0.10f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(1.dp, if (selected) OobePalette.Accent else OobePalette.Border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(OobePalette.Accent))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = OobePalette.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(description, color = OobePalette.Muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
        if (selected) {
            Text("✓", color = OobePalette.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ColumnScope.DisclaimerPage() {
    val form = LocalForm.current
    val lang = LocalUiLang.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp),
        colors = CardDefaults.defaultColors(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(lang, "仅供学习与开发调试", "For learning and development only"), color = OobePalette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                tr(
                    lang,
                    "GhostRun 用来学习和调试位置模拟、路线回放与桌面端联动。请勿把它用于考勤代打、外卖或打车激励、社交位置造假等用途。",
                    "GhostRun is for learning location simulation, route playback, and desktop integration. Do not use it for attendance fraud, delivery or ride-hailing incentives, or social location faking.",
                ),
                color = OobePalette.Muted,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
            )
            Text(tr(lang, "本机运行，不上传数据", "Runs locally, uploads nothing"), color = OobePalette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                tr(
                    lang,
                    "桌面端只在本机启动 HTTP 服务并打开编辑器；路线、头像和高德 Key 都保存在你自己的电脑上，不会发往第三方服务器。",
                    "The desktop app starts a local HTTP service and opens the editor. Routes, avatars, and the AMap key stay on your computer and are never sent to third-party servers.",
                ),
                color = OobePalette.Muted,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
            )
            Text(tr(lang, "后果自负", "Use at your own risk"), color = OobePalette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                tr(
                    lang,
                    "使用本工具产生的一切后果由使用者承担；因违规使用导致的账号封禁、纠纷或法律责任，与作者无关。继续即表示你理解并接受这一点。",
                    "You are responsible for any consequences. Account bans, disputes, or legal liability caused by misuse are not the author's responsibility. Continuing means you accept this.",
                ),
                color = OobePalette.Muted,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
            )
        }
    }
    CheckRow(
        checked = form.accepted,
        text = tr(lang, "我已阅读并同意上述声明", "I have read and agree to the disclaimer"),
        onToggle = { form.accepted = !form.accepted },
    )
}

@Composable
private fun ColumnScope.BasicsPage() {
    val form = LocalForm.current
    val lang = LocalUiLang.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(),
    ) {
        SwitchRow(
            title = tr(lang, "开机自启", "Launch at startup"),
            description = tr(lang, "登录 Windows 后自动启动启动器", "Start the launcher after you sign in to Windows"),
            checked = form.autoStart,
            onCheckedChange = { form.autoStart = it },
        )
        HorizontalDivider(modifier = Modifier.padding(start = 16.dp), thickness = 1.dp, color = MiuixTheme.colorScheme.dividerLine)
        SwitchRow(
            title = tr(lang, "关窗收进托盘", "Close to tray"),
            description = tr(lang, "点关闭时收进托盘，而不是退出进程", "Closing hides the window in the tray instead of quitting"),
            checked = form.closeToTray,
            onCheckedChange = { form.closeToTray = it },
        )
        HorizontalDivider(modifier = Modifier.padding(start = 16.dp), thickness = 1.dp, color = MiuixTheme.colorScheme.dividerLine)
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    FieldLabel(tr(lang, "API 端口", "API port"))
                    Spacer(Modifier.height(6.dp))
                    PortField(value = form.apiPort, onValue = { form.apiPort = it })
                }
                Column(Modifier.weight(1f)) {
                    FieldLabel(tr(lang, "Web 端口", "Web port"))
                    Spacer(Modifier.height(6.dp))
                    PortField(value = form.webPort, onValue = { form.webPort = it })
                }
            }
        }
    }
    Text(
        tr(
            lang,
            "端口被占用时会自动往后顺延；开机自启只在安装版可用，绿色版会跳过。",
            "If a port is taken, the next one is used. Startup launch works in the installed build and is skipped in the portable build.",
        ),
        color = OobePalette.Muted,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun ColumnScope.AmapPage() {
    val form = LocalForm.current
    val lang = LocalUiLang.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp),
        colors = CardDefaults.defaultColors(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LabeledField(
                label = "Web Key",
                value = form.amapKey,
                placeholder = tr(lang, "高德 Web端(JS API) Key", "AMap Web (JS API) key"),
                onValue = { form.amapKey = it },
            )
            LabeledField(
                label = tr(lang, "安全密钥 securityJsCode", "Security code (securityJsCode)"),
                value = form.amapSecurity,
                placeholder = tr(lang, "与 Key 成对出现", "Paired with the key"),
                onValue = { form.amapSecurity = it },
            )
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp),
        colors = CardDefaults.defaultColors(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(lang, "如何申请", "How to get a key"), color = OobePalette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                tr(
                    lang,
                    "1. 登录 lbs.amap.com，控制台 → 应用管理 → 创建新应用。\n" +
                        "2. 添加 Key，服务平台选「Web端(JS API）」。\n" +
                        "3. 复制 Key 和「安全密钥」，两项都填进来。",
                    "1. Sign in at lbs.amap.com, open Console → App management → Create app.\n" +
                        "2. Add a key and choose Web (JS API).\n" +
                        "3. Copy the key and security code into both fields.",
                ),
                color = OobePalette.Muted,
                fontSize = 11.sp,
                lineHeight = 17.sp,
            )
            TextButton(
                text = tr(lang, "打开高德开放平台", "Open AMap platform"),
                onClick = {
                    when (val r = LauncherBackend.openBrowser("https://lbs.amap.com")) {
                        is OpenResult.Ok -> Unit
                        is OpenResult.Failed ->
                            form.notice = tr(lang, "打开失败，请手动访问 lbs.amap.com", "Open failed — visit lbs.amap.com manually: ${r.reason}")
                    }
                },
                minWidth = 0.dp,
                minHeight = 34.dp,
                cornerRadius = 10.dp,
                insideMargin = PaddingValues(horizontal = 0.dp, vertical = 6.dp),
                colors = ButtonDefaults.textButtonColors(color = Color.Transparent, textColor = OobePalette.Accent),
                textStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
            )
        }
    }
}

/** 欢迎页的显示大小 / 字体大小步进器；只改表单，完成引导后随设置一起落盘。 */
@Composable
private fun OobeScalePanel(form: FormState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 18.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        OobeScaleRow(
            label = "显示大小",
            value = form.uiScale,
            onChange = { form.uiScale = it },
        )
        OobeScaleRow(
            label = "字体大小",
            value = form.fontScale,
            onChange = { form.fontScale = it },
        )
    }
}

@Composable
private fun OobeScaleRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = OobePalette.Muted,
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
            color = OobePalette.Text.copy(alpha = 0.85f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(78.dp),
        )
        OobeStepperButton(
            glyph = "+",
            enabled = !DisplayScale.isMax(value),
            onClick = { onChange(DisplayScale.next(value)) },
        )
    }
}

@Composable
private fun OobeStepperButton(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.08f else 0.03f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            color = OobePalette.Text.copy(alpha = if (enabled) 0.9f else 0.35f),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

// 简单地把表单塞进 CompositionLocal，避免每个页面都写一长串参数。
private val LocalForm = androidx.compose.runtime.staticCompositionLocalOf<FormState> {
    error("form not provided")
}


