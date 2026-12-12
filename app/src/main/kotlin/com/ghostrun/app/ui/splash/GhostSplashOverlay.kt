package com.ghostrun.app.ui.splash

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.ghostrun.app.R
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.ui.m3e.M3eSkin
import com.ghostrun.app.ui.m3e.M3eTheme
import com.ghostrun.app.ui.miuix.GhostMiuixTextStyles
import com.ghostrun.app.ui.theme.GhostFonts
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

/**
 * 开屏动画触发策略。
 */
internal object SplashLaunchPolicy {
    /**
     * 判断冷启动 / Activity 首次创建时是否跳过开屏动画。
     * 仅当由实况/常驻通知直接拉起进入模拟页、且当前不处于 OOBE 时跳过；
     * OOBE 未完成时通知事件会被 MainViewModel 吞掉，此时仍正常播放开屏动画。
     */
    fun shouldSkipOnCreate(
        launchToSimulate: Boolean,
        showOobe: Boolean,
    ): Boolean = launchToSimulate && !showOobe
}

/**
 * 全屏开场动画覆盖层（移植自 SukiSU Nova）。
 *
 * 按当前 [uiTheme] / [themeMode] / Monet 与种子色配置在对应皮肤作用域内取色，
 * 保证退场瞬间与底层 OOBE / 主壳无缝衔接、不发生底色跳变。
 */
@Composable
fun GhostSplashOverlay(
    uiTheme: AppUiTheme,
    themeMode: AppThemeMode,
    monetEnabled: Boolean,
    themeKeyColor: Int,
    themePaletteStyle: String,
    themeColorSpec: String,
    isReady: Boolean = true,
    minDisplayMillis: Long = 850L,
    onFinished: () -> Unit,
) {
    when (uiTheme) {
        AppUiTheme.MIUIX -> {
            val paletteActive = monetEnabled || themeKeyColor != 0
            val colorSchemeMode = when (themeMode) {
                AppThemeMode.SYSTEM -> if (paletteActive) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
                AppThemeMode.LIGHT -> if (paletteActive) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
                AppThemeMode.DARK,
                AppThemeMode.AMOLED -> if (paletteActive) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
            }
            val keyColor = if (themeKeyColor != 0) Color(themeKeyColor) else null
            val paletteStyle = remember(themePaletteStyle) {
                runCatching { ThemePaletteStyle.valueOf(themePaletteStyle) }
                    .getOrDefault(ThemePaletteStyle.TonalSpot)
            }
            val colorSpec = remember(themeColorSpec) {
                if (themeColorSpec.endsWith("2021")) ThemeColorSpec.Spec2021 else ThemeColorSpec.Spec2025
            }
            val controller = remember(colorSchemeMode, keyColor, paletteStyle, colorSpec) {
                ThemeController(
                    colorSchemeMode = colorSchemeMode,
                    keyColor = keyColor,
                    paletteStyle = paletteStyle,
                    colorSpec = colorSpec,
                )
            }
            MiuixTheme(controller = controller, textStyles = GhostMiuixTextStyles) {
                SplashOverlayContent(
                    backgroundColor = MiuixTheme.colorScheme.surface,
                    iconContainerColor = MiuixTheme.colorScheme.surfaceContainer,
                    textColor = MiuixTheme.colorScheme.onSurface,
                    isReady = isReady,
                    minDisplayMillis = minDisplayMillis,
                    onFinished = onFinished,
                )
            }
        }

        AppUiTheme.MD3E -> {
            val dark = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK, AppThemeMode.AMOLED -> true
            }
            M3eTheme(
                dark = dark,
                monet = monetEnabled,
                keyColor = themeKeyColor,
                paletteStyle = themePaletteStyle,
                colorSpec = themeColorSpec,
                amoled = themeMode == AppThemeMode.AMOLED,
                skin = M3eSkin.MD3E,
            ) {
                SplashOverlayContent(
                    backgroundColor = MaterialTheme.colorScheme.background,
                    iconContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    textColor = MaterialTheme.colorScheme.onBackground,
                    isReady = isReady,
                    minDisplayMillis = minDisplayMillis,
                    onFinished = onFinished,
                )
            }
        }

        AppUiTheme.COUI -> {
            val dark = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK, AppThemeMode.AMOLED -> true
            }
            CouiTheme(darkTheme = dark) {
                SplashOverlayContent(
                    backgroundColor = CouiTheme.colorScheme.background,
                    iconContainerColor = CouiTheme.colorScheme.surface,
                    textColor = CouiTheme.colorScheme.onSurface,
                    isReady = isReady,
                    minDisplayMillis = minDisplayMillis,
                    onFinished = onFinished,
                )
            }
        }
    }
}

@Composable
private fun SplashOverlayContent(
    backgroundColor: Color,
    iconContainerColor: Color,
    textColor: Color,
    isReady: Boolean,
    minDisplayMillis: Long,
    onFinished: () -> Unit,
) {
    var contentVisible by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    val currentOnFinished by rememberUpdatedState(onFinished)

    val iconScale = remember { Animatable(0.72f) }
    val iconAlpha = remember { Animatable(0f) }

    val context = LocalContext.current
    val baseConfiguration = LocalConfiguration.current
    val isDarkSurface = backgroundColor.luminance() < 0.5f
    val iconSizePx = with(LocalDensity.current) { 76.dp.roundToPx().coerceAtLeast(1) }
    val iconBitmap = remember(context, baseConfiguration, isDarkSurface, iconSizePx) {
        val config = Configuration(baseConfiguration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (isDarkSurface) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        val themedContext = context.createConfigurationContext(config)
        listOf(R.mipmap.ic_launcher, R.drawable.ic_launcher_foreground).firstNotNullOfOrNull { resId ->
            runCatching {
                themedContext.getDrawable(resId)
                    ?.toBitmap(width = iconSizePx, height = iconSizePx)
                    ?.asImageBitmap()
            }.getOrNull()
        }
    }

    LaunchedEffect(Unit) {
        contentVisible = true
        launch {
            iconAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        }
        launch {
            iconScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.75f, stiffness = 200f),
            )
        }
    }

    LaunchedEffect(isReady) {
        if (!isReady) return@LaunchedEffect
        delay(minDisplayMillis)
        exiting = true
        delay(380L)
        dismissed = true
        currentOnFinished()
    }

    if (dismissed) return

    BackHandler(enabled = true) {}

    AnimatedVisibility(
        visible = !exiting,
        enter = fadeIn(tween(durationMillis = 180)),
        exit = fadeOut(tween(durationMillis = 360, easing = FastOutSlowInEasing)) +
            scaleOut(tween(durationMillis = 360, easing = FastOutSlowInEasing), targetScale = 1.05f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                }
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = iconScale.value
                                scaleY = iconScale.value
                                alpha = iconAlpha.value
                            }
                            .size(88.dp)
                            .shadow(elevation = 12.dp, shape = RoundedCornerShape(24.dp))
                            .clip(RoundedCornerShape(24.dp))
                            .background(iconContainerColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(20.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    AnimatedVisibility(
                        visible = contentVisible,
                        enter = fadeIn(
                            tween(
                                durationMillis = 400,
                                delayMillis = 180,
                                easing = FastOutSlowInEasing,
                            ),
                        ),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.app_name),
                                color = textColor,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = GhostFonts.MiSans,
                                letterSpacing = (-0.3).sp,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.splash_subtitle),
                                color = textColor.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                fontFamily = GhostFonts.MiSans,
                                maxLines = 1,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(
                        tween(
                            durationMillis = 450,
                            delayMillis = 260,
                            easing = FastOutSlowInEasing,
                        ),
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.splash_motto),
                        color = textColor.copy(alpha = 0.35f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = GhostFonts.MiSans,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
