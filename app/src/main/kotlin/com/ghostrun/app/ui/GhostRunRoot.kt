package com.ghostrun.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import com.ghostrun.app.MainUiActions
import com.ghostrun.app.MainUiState
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.ui.coui.CouiMainScreen as CouiMainScreen
import com.ghostrun.app.ui.m3e.MainScreen as M3eMainScreen
import com.ghostrun.app.ui.miuix.MainScreen as MiuixMainScreen
import com.ghostrun.app.ui.oobe.OobeScreen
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
) {
    GhostRunTheme {
        // OOBE 与主壳之间做淡入淡出，避免设置里「重新进入引导」时整屏硬切。
        AnimatedContent(
            targetState = state.showOobe,
            transitionSpec = {
                fadeIn(tween(durationMillis = 320)) togetherWith fadeOut(tween(durationMillis = 220))
            },
            label = "oobeSwitch",
        ) { showOobe ->
            if (showOobe) {
                // 首次启动 / 设置里重新进入：独立整屏，不参与主壳的三 tab 与二级页转场（issue #30）。
                OobeScreen(
                    uiTheme = state.uiTheme,
                    themeMode = state.themeMode,
                    monetEnabled = state.monetEnabled,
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
                useSatelliteMap = state.useSatelliteMap,
                wifiBlockMode = state.wifiBlockMode,
                recordingState = state.recordingState,
                gpsProviderEnabled = state.gpsProviderEnabled,
                mockPermission = state.mockPermission,
                currentLocation = state.effectiveLocation,
                onTrackPointAdd = actions::onTrackPointAdd,
                onTrackClear = actions::onTrackClear,
                onTrackToggleLoop = actions::onTrackToggleLoop,
                onTrackLoadSample = actions::onTrackLoadSample,
                onTrackReplace = actions::onTrackReplace,
                onSelectTrack = actions::onSelectTrack,
                onRenameTrack = actions::onRenameTrack,
                onDeleteTrack = actions::onDeleteTrack,
                onCreateTrack = actions::onCreateTrack,
                onTrackPointDelete = actions::onTrackPointDelete,
                onConfigChange = actions::onConfigChange,
                onHeartRateStrategyChange = actions::onHeartRateStrategyChange,
                onThemeModeChange = actions::onThemeModeChange,
                onUiThemeChange = actions::onUiThemeChange,
                onMonetChange = actions::onMonetChange,
                onUseSatelliteMapChange = actions::onUseSatelliteMapChange,
                onWifiBlockModeChange = actions::onWifiBlockModeChange,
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
                useSatelliteMap = state.useSatelliteMap,
                wifiBlockMode = state.wifiBlockMode,
                recordingState = state.recordingState,
                gpsProviderEnabled = state.gpsProviderEnabled,
                mockPermission = state.mockPermission,
                currentLocation = state.effectiveLocation,
                onTrackPointAdd = actions::onTrackPointAdd,
                onTrackClear = actions::onTrackClear,
                onTrackToggleLoop = actions::onTrackToggleLoop,
                onTrackLoadSample = actions::onTrackLoadSample,
                onTrackReplace = actions::onTrackReplace,
                onSelectTrack = actions::onSelectTrack,
                onRenameTrack = actions::onRenameTrack,
                onDeleteTrack = actions::onDeleteTrack,
                onCreateTrack = actions::onCreateTrack,
                onTrackPointDelete = actions::onTrackPointDelete,
                onConfigChange = actions::onConfigChange,
                onHeartRateStrategyChange = actions::onHeartRateStrategyChange,
                onThemeModeChange = actions::onThemeModeChange,
                onUiThemeChange = actions::onUiThemeChange,
                onMonetChange = actions::onMonetChange,
                onUseSatelliteMapChange = actions::onUseSatelliteMapChange,
                onWifiBlockModeChange = actions::onWifiBlockModeChange,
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
                useSatelliteMap = state.useSatelliteMap,
                wifiBlockMode = state.wifiBlockMode,
                recordingState = state.recordingState,
                gpsProviderEnabled = state.gpsProviderEnabled,
                mockPermission = state.mockPermission,
                currentLocation = state.effectiveLocation,
                onTrackPointAdd = actions::onTrackPointAdd,
                onTrackClear = actions::onTrackClear,
                onTrackToggleLoop = actions::onTrackToggleLoop,
                onTrackLoadSample = actions::onTrackLoadSample,
                onTrackReplace = actions::onTrackReplace,
                onSelectTrack = actions::onSelectTrack,
                onRenameTrack = actions::onRenameTrack,
                onDeleteTrack = actions::onDeleteTrack,
                onCreateTrack = actions::onCreateTrack,
                onConfigChange = actions::onConfigChange,
                onHeartRateStrategyChange = actions::onHeartRateStrategyChange,
                onThemeModeChange = actions::onThemeModeChange,
                onUiThemeChange = actions::onUiThemeChange,
                onMonetChange = actions::onMonetChange,
                onUseSatelliteMapChange = actions::onUseSatelliteMapChange,
                onWifiBlockModeChange = actions::onWifiBlockModeChange,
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
                onRequestMockPermission = onRequestMockPermission,
                onOpenOobe = actions::onOpenOobe,
                openSimulateTick = state.openSimulateTick,
            )
                    }
                }
            }
        }
    }
}
