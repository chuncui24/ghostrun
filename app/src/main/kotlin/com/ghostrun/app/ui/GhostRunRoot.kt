package com.ghostrun.app.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import com.ghostrun.app.MainUiActions
import com.ghostrun.app.MainUiState
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.ui.coui.CouiMainScreen as CouiMainScreen
import com.ghostrun.app.ui.m3e.MainScreen as M3eMainScreen
import com.ghostrun.app.ui.miuix.MainScreen as MiuixMainScreen
import com.ghostrun.app.ui.oobe.OobeScreen
import com.ghostrun.app.ui.splash.GhostSplashOverlay
import com.ghostrun.app.ui.theme.GhostRunTheme

/**
 * 主题选择 + 两套主壳的参数装配。
 *
 * 从 `MainActivity` 挪出来，让 Activity 只负责权限/系统设置这类必须依赖 Activity 的事。
 * 两套主壳的参数完全一致，新增字段时这里和 [MainUiState] / [MainUiActions] 各改一处。
 */
@Composable
fun GhostRunRoot(
    state: MainUiState,
    actions: MainUiActions,
    onRequestPermission: () -> Unit,
    onRequestMockPermission: () -> Unit,
    skipSplashOnLaunch: Boolean = false,
) {
    GhostRunTheme {
        // 状态栏/导航栏图标反色：App 一直是 edge-to-edge、系统栏透明，
        // 图标颜色只能由我们按主题显式指定；不指定时在浅色页面上会保持白色（实机反馈「状态栏反色有问题」）。
        // 用 themeMode 而不是 isSystemInDarkTheme 单独判断，是为了让「外观里强选浅色/深色」也立刻生效。
        SyncSystemBarIcons(themeMode = state.themeMode)

        var splashDismissed by rememberSaveable { mutableStateOf(skipSplashOnLaunch) }
        LaunchedEffect(state.openSimulateTick) {
            if (state.openSimulateTick > 0) {
                splashDismissed = true
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            // 应用内「显示大小 / 字体大小」：只改 GhostRun 自己的 LocalDensity，
            // 不动系统 DPI（系统 DPI 需要 WRITE_SECURE_SETTINGS / root，会影响整机）。
            // 先读系统 density 再乘系数，保证系统字号 / 屏幕密度变化仍然生效。
            val baseDensity = LocalDensity.current
            val uiScale = state.uiScale.coerceIn(SettingsStore.MIN_UI_SCALE, SettingsStore.MAX_UI_SCALE)
            val fontScale = state.fontScale.coerceIn(SettingsStore.MIN_FONT_SCALE, SettingsStore.MAX_FONT_SCALE)
            val contentDensity = remember(baseDensity, uiScale, fontScale) {
                if (uiScale == 1f && fontScale == 1f) {
                    baseDensity
                } else {
                    Density(
                        density = baseDensity.density * uiScale,
                        fontScale = baseDensity.fontScale * fontScale,
                    )
                }
            }
            CompositionLocalProvider(LocalDensity provides contentDensity) {
            // OOBE 与主壳之间用「淡入 + 旧屏保持不透明」的转场：
            // 两页都是不透明整屏，旧屏不能跟着 fadeOut——两页同时半透明时窗口黑底会透上来，
            // 整屏先变暗再亮回来，实机观感就是「OOBE 背景会闪烁」。
            // 旧屏只做 1px 位移（0px 会被 Compose 当成已完成提前移除，§37.9），新屏淡入压在上面。
            AnimatedContent(
            targetState = state.showOobe,
            transitionSpec = {
                ContentTransform(
                    targetContentEnter = fadeIn(tween(durationMillis = 320)),
                    initialContentExit = slideOutHorizontally(tween(durationMillis = 320)) { 1 },
                    targetContentZIndex = 1f,
                    sizeTransform = null,
                )
            },
            label = "oobeSwitch",
        ) { showOobe ->
            if (showOobe) {
                // 首次启动 / 设置里重新进入：独立整屏，不参与主壳的三 tab 与二级页转场（issue #30）。
                OobeScreen(
                    uiTheme = state.uiTheme,
                    themeMode = state.themeMode,
                    monetEnabled = state.monetEnabled,
                    themeKeyColor = state.themeKeyColor,
                    themePaletteStyle = state.themePaletteStyle,
                    themeColorSpec = state.themeColorSpec,
                    uiScale = state.uiScale,
                    fontScale = state.fontScale,
                    onUiScaleChange = actions::onUiScaleChange,
                    onFontScaleChange = actions::onFontScaleChange,
                    onFinished = actions::onFinishOobe,
                )
            } else {
                // 切换 MIUIX / MD3E / COUI 时也做一次淡入淡出，三套壳不会硬切。
                AnimatedContent(
                    targetState = state.uiTheme,
                    transitionSpec = {
                        (fadeIn(tween(durationMillis = 280)) togetherWith fadeOut(tween(durationMillis = 200)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "uiThemeSwitch",
                ) { theme ->
                    when (theme) {
            AppUiTheme.MIUIX -> MiuixMainScreen(
                permissionGranted = state.permissionGranted,
                onRequestPermission = onRequestPermission,
                track = state.activeTrack,
                tracks = state.tracks,
                activeTrackId = state.activeTrackId,
                config = state.config,
                running = state.running,
                paused = state.paused,
                distanceMeters = state.distanceMeters,
                stepCount = state.stepCount,
                cadenceSpm = state.cadenceSpm,
                loopIndex = state.loopIndex,
                heartRateBpm = state.heartRateBpm,
                speedHistory = state.speedHistory,
                heartRateStrategy = state.heartRateStrategy,
                lastEnabledMaxSpeedMps = state.lastEnabledMaxSpeedMps,
                themeMode = state.themeMode,
                uiTheme = state.uiTheme,
                monetEnabled = state.monetEnabled,
                themeKeyColor = state.themeKeyColor,
                themePaletteStyle = state.themePaletteStyle,
                themeColorSpec = state.themeColorSpec,
                uiScale = state.uiScale,
                fontScale = state.fontScale,
                onUiScaleChange = actions::onUiScaleChange,
                onFontScaleChange = actions::onFontScaleChange,
                useSatelliteMap = state.useSatelliteMap,
                wifiBlockMode = state.wifiBlockMode,
                hideInRecents = state.hideInRecents,
                notificationStyle = state.notificationStyle,
                recordingState = state.recordingState,
                gpsProviderEnabled = state.gpsProviderEnabled,
                mockPermission = state.mockPermission,
                currentLocation = state.effectiveLocation,
                onTrackPointAdd = actions::onTrackPointAdd,
                onTrackClear = actions::onTrackClear,
                onTrackToggleLoop = actions::onTrackToggleLoop,
                onTrackLoadSample = actions::onTrackLoadSample,
                onTrackReplace = actions::onTrackReplace,
                onTrackReplaceIfUnchanged = actions::onTrackReplaceIfUnchanged,
                onSelectTrack = actions::onSelectTrack,
                onRenameTrack = actions::onRenameTrack,
                onDeleteTrack = actions::onDeleteTrack,
                onMoveTrack = actions::onMoveTrack,
                onCreateTrack = actions::onCreateTrack,
                beginRouteEdit = actions::beginRouteEdit,
                endRouteEdit = actions::endRouteEdit,
                onTrackPointDelete = actions::onTrackPointDelete,
                onConfigChange = actions::onConfigChange,
                onHeartRateStrategyChange = actions::onHeartRateStrategyChange,
                onThemeModeChange = actions::onThemeModeChange,
                onUiThemeChange = actions::onUiThemeChange,
                onMonetChange = actions::onMonetChange,
                onThemeKeyColorChange = actions::onThemeKeyColorChange,
                onThemePaletteStyleChange = actions::onThemePaletteStyleChange,
                onThemeColorSpecChange = actions::onThemeColorSpecChange,
                onUseSatelliteMapChange = actions::onUseSatelliteMapChange,
                onWifiBlockModeChange = actions::onWifiBlockModeChange,
                onHideInRecentsChange = actions::onHideInRecentsChange,
                onNotificationStyleChange = actions::onNotificationStyleChange,
                onReloadFromPreferences = actions::reloadFromPreferences,
                onStart = actions::onStart,
                onPause = actions::onPause,
                onResume = actions::onResume,
                onStop = actions::onStop,
                onPrepareRecording = actions::onPrepareRecording,
                onStartRecording = actions::onStartRecording,
                onPauseRecording = actions::onPauseRecording,
                onResumeRecording = actions::onResumeRecording,
                onResetRecording = actions::onResetRecording,
                onStopRecording = actions::onStopRecording,
                onSaveRecordedTrack = actions::onSaveRecordedTrack,
                onImportTrack = actions::onImportTrack,
                onRequestMockPermission = onRequestMockPermission,
                onOpenOobe = actions::onOpenOobe,
                openSimulateTick = state.openSimulateTick,
            )

            AppUiTheme.MD3E -> M3eMainScreen(
                permissionGranted = state.permissionGranted,
                onRequestPermission = onRequestPermission,
                track = state.activeTrack,
                tracks = state.tracks,
                activeTrackId = state.activeTrackId,
                config = state.config,
                running = state.running,
                paused = state.paused,
                distanceMeters = state.distanceMeters,
                stepCount = state.stepCount,
                cadenceSpm = state.cadenceSpm,
                loopIndex = state.loopIndex,
                heartRateBpm = state.heartRateBpm,
                speedHistory = state.speedHistory,
                heartRateStrategy = state.heartRateStrategy,
                lastEnabledMaxSpeedMps = state.lastEnabledMaxSpeedMps,
                themeMode = state.themeMode,
                uiTheme = state.uiTheme,
                monetEnabled = state.monetEnabled,
                themeKeyColor = state.themeKeyColor,
                themePaletteStyle = state.themePaletteStyle,
                themeColorSpec = state.themeColorSpec,
                uiScale = state.uiScale,
                fontScale = state.fontScale,
                onUiScaleChange = actions::onUiScaleChange,
                onFontScaleChange = actions::onFontScaleChange,
                useSatelliteMap = state.useSatelliteMap,
                wifiBlockMode = state.wifiBlockMode,
                hideInRecents = state.hideInRecents,
                notificationStyle = state.notificationStyle,
                recordingState = state.recordingState,
                gpsProviderEnabled = state.gpsProviderEnabled,
                mockPermission = state.mockPermission,
                currentLocation = state.effectiveLocation,
                onTrackPointAdd = actions::onTrackPointAdd,
                onTrackClear = actions::onTrackClear,
                onTrackToggleLoop = actions::onTrackToggleLoop,
                onTrackLoadSample = actions::onTrackLoadSample,
                onTrackReplace = actions::onTrackReplace,
                onTrackReplaceIfUnchanged = actions::onTrackReplaceIfUnchanged,
                onSelectTrack = actions::onSelectTrack,
                onRenameTrack = actions::onRenameTrack,
                onDeleteTrack = actions::onDeleteTrack,
                onMoveTrack = actions::onMoveTrack,
                onCreateTrack = actions::onCreateTrack,
                beginRouteEdit = actions::beginRouteEdit,
                endRouteEdit = actions::endRouteEdit,
                onTrackPointDelete = actions::onTrackPointDelete,
                onConfigChange = actions::onConfigChange,
                onHeartRateStrategyChange = actions::onHeartRateStrategyChange,
                onThemeModeChange = actions::onThemeModeChange,
                onUiThemeChange = actions::onUiThemeChange,
                onMonetChange = actions::onMonetChange,
                onThemeKeyColorChange = actions::onThemeKeyColorChange,
                onThemePaletteStyleChange = actions::onThemePaletteStyleChange,
                onThemeColorSpecChange = actions::onThemeColorSpecChange,
                onUseSatelliteMapChange = actions::onUseSatelliteMapChange,
                onWifiBlockModeChange = actions::onWifiBlockModeChange,
                onHideInRecentsChange = actions::onHideInRecentsChange,
                onNotificationStyleChange = actions::onNotificationStyleChange,
                onReloadFromPreferences = actions::reloadFromPreferences,
                onStart = actions::onStart,
                onPause = actions::onPause,
                onResume = actions::onResume,
                onStop = actions::onStop,
                onPrepareRecording = actions::onPrepareRecording,
                onStartRecording = actions::onStartRecording,
                onPauseRecording = actions::onPauseRecording,
                onResumeRecording = actions::onResumeRecording,
                onResetRecording = actions::onResetRecording,
                onStopRecording = actions::onStopRecording,
                onSaveRecordedTrack = actions::onSaveRecordedTrack,
                onImportTrack = actions::onImportTrack,
                onRequestMockPermission = onRequestMockPermission,
                onOpenOobe = actions::onOpenOobe,
                openSimulateTick = state.openSimulateTick,
            )

            AppUiTheme.COUI -> CouiMainScreen(
                permissionGranted = state.permissionGranted,
                onRequestPermission = onRequestPermission,
                track = state.activeTrack,
                tracks = state.tracks,
                activeTrackId = state.activeTrackId,
                config = state.config,
                running = state.running,
                paused = state.paused,
                distanceMeters = state.distanceMeters,
                stepCount = state.stepCount,
                cadenceSpm = state.cadenceSpm,
                loopIndex = state.loopIndex,
                heartRateBpm = state.heartRateBpm,
                speedHistory = state.speedHistory,
                heartRateStrategy = state.heartRateStrategy,
                lastEnabledMaxSpeedMps = state.lastEnabledMaxSpeedMps,
                themeMode = state.themeMode,
                uiTheme = state.uiTheme,
                monetEnabled = state.monetEnabled,
                themeKeyColor = state.themeKeyColor,
                themePaletteStyle = state.themePaletteStyle,
                themeColorSpec = state.themeColorSpec,
                uiScale = state.uiScale,
                fontScale = state.fontScale,
                onUiScaleChange = actions::onUiScaleChange,
                onFontScaleChange = actions::onFontScaleChange,
                useSatelliteMap = state.useSatelliteMap,
                wifiBlockMode = state.wifiBlockMode,
                hideInRecents = state.hideInRecents,
                notificationStyle = state.notificationStyle,
                recordingState = state.recordingState,
                gpsProviderEnabled = state.gpsProviderEnabled,
                mockPermission = state.mockPermission,
                currentLocation = state.effectiveLocation,
                onTrackPointAdd = actions::onTrackPointAdd,
                onTrackClear = actions::onTrackClear,
                onTrackToggleLoop = actions::onTrackToggleLoop,
                onTrackLoadSample = actions::onTrackLoadSample,
                onTrackReplace = actions::onTrackReplace,
                onTrackReplaceIfUnchanged = actions::onTrackReplaceIfUnchanged,
                onSelectTrack = actions::onSelectTrack,
                onRenameTrack = actions::onRenameTrack,
                onDeleteTrack = actions::onDeleteTrack,
                onMoveTrack = actions::onMoveTrack,
                onCreateTrack = actions::onCreateTrack,
                beginRouteEdit = actions::beginRouteEdit,
                endRouteEdit = actions::endRouteEdit,
                onConfigChange = actions::onConfigChange,
                onHeartRateStrategyChange = actions::onHeartRateStrategyChange,
                onThemeModeChange = actions::onThemeModeChange,
                onUiThemeChange = actions::onUiThemeChange,
                onMonetChange = actions::onMonetChange,
                onThemeKeyColorChange = actions::onThemeKeyColorChange,
                onThemePaletteStyleChange = actions::onThemePaletteStyleChange,
                onThemeColorSpecChange = actions::onThemeColorSpecChange,
                onUseSatelliteMapChange = actions::onUseSatelliteMapChange,
                onWifiBlockModeChange = actions::onWifiBlockModeChange,
                onHideInRecentsChange = actions::onHideInRecentsChange,
                onNotificationStyleChange = actions::onNotificationStyleChange,
                onReloadFromPreferences = actions::reloadFromPreferences,
                onStart = actions::onStart,
                onPause = actions::onPause,
                onResume = actions::onResume,
                onStop = actions::onStop,
                onPrepareRecording = actions::onPrepareRecording,
                onStartRecording = actions::onStartRecording,
                onPauseRecording = actions::onPauseRecording,
                onResumeRecording = actions::onResumeRecording,
                onResetRecording = actions::onResetRecording,
                onStopRecording = actions::onStopRecording,
                onSaveRecordedTrack = actions::onSaveRecordedTrack,
                onImportTrack = actions::onImportTrack,
                onRequestMockPermission = onRequestMockPermission,
                onOpenOobe = actions::onOpenOobe,
                openSimulateTick = state.openSimulateTick,
            )
                    }
                }
            }
            }
        }

            if (!splashDismissed) {
                GhostSplashOverlay(
                    uiTheme = state.uiTheme,
                    themeMode = state.themeMode,
                    monetEnabled = state.monetEnabled,
                    themeKeyColor = state.themeKeyColor,
                    themePaletteStyle = state.themePaletteStyle,
                    themeColorSpec = state.themeColorSpec,
                    isReady = true,
                    onFinished = { splashDismissed = true },
                )
            }
        }
    }
}

/**
 * 按当前主题把状态栏/导航栏图标切成深色或浅色。
 *
 * 只有两种状态：浅色背景 → 深色图标（isAppearanceLightStatusBars = true）；
 * 深色背景 → 浅色图标。跟随 themeMode：SYSTEM 时看系统，LIGHT/DARK 时强制。
 */
@Composable
private fun SyncSystemBarIcons(themeMode: AppThemeMode) {
    val view = LocalView.current
    val dark = when (themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}
