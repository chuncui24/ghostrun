package com.ghostrun.editor.launcher

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color

object OobeTokens {
    val EaseHero = CubicBezierEasing(0.18f, 0.96f, 0.24f, 1f)
    val EasePage = CubicBezierEasing(0.22f, 0.72f, 0.16f, 1f)
    val EaseEmphasized = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val EaseStagger = CubicBezierEasing(0.22f, 0.08f, 0.16f, 1f)

    const val HeroMorphMs = 640
    const val WelcomeMorphMs = 340
    const val PageMs = 400
    const val RevealMs = 520
    const val ProgressColorMs = 400
    const val PressMs = 110

    const val StepCount = 5
    const val ActiveWeight = 2.2f
    const val DoneAlpha = 0.55f
    const val FutureAlpha = 0.18f

    const val HeroWelcomeDp = 120f
    const val HeroDoneDp = 112f
    const val HeroHeaderDp = 26f
    const val PageEnterScale = 1.03f

    fun rowProgress(visibility: Float, index: Int): Float {
        val start = 0.04f + index * 0.04f
        val x = ((visibility - start) / 0.72f).coerceIn(0f, 1f)
        return EaseStagger.transform(x)
    }
}

object OobePalette {
    val Bg = Color(0xFF12141A)
    val Panel = Color(0xFF1B1E26)
    val Field = Color(0xFF232732)
    val Border = Color(0xFF2E3342)
    val Text = Color(0xFFE6E9F0)
    val Muted = Color(0xFF8B93A7)
    val Accent = Color(0xFF4F8CFF)
    val Good = Color(0xFF2ECC71)
    val Warn = Color(0xFFF1C40F)
    val Bad = Color(0xFFE74C3C)
    val GradientTop = Color(0xFF0D2350)
    val GradientBottom = Color(0xFF080A0F)
}

