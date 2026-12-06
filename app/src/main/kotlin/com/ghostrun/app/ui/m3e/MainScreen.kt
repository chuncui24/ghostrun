package com.ghostrun.app.ui.m3e

import com.ghostrun.app.ui.HomeCheckScreen
import com.ghostrun.app.ui.RouteEditorScreen
import com.ghostrun.app.ui.RouteListScreen
import com.ghostrun.app.ui.RouteSimulateScreen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.HeartRateStrategy
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.ghostrun.core.sim.SimulationConfig

/**
 * 主界面：三项底部导航 + 当前页内容。
 *
 * UX-FINAL 第 1 步的壳：
 * - 首页：环境概览；
 * - 路径：沿用现有 RouteDrawScreen，保留手绘与模拟入口；
 * - 设置：先占位，但明确告诉用户这是预设入口。
 *
 * 无定位权限时，只在路径页显示申请入口；首页和设置仍可进入。
 */
@Composable
fun MainScreen(
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    track: Track,
    tracks: List<Track> = emptyList(),
    activeTrackId: String? = null,
    config: SimulationConfig,
    running: Boolean,
    paused: Boolean = false,
    distanceMeters: Double,
    stepCount: Long,
    cadenceSpm: Double,
    loopIndex: Int,
    heartRateBpm: Int = 0,
    speedHistory: List<Double> = emptyList(),
    heartRateStrategy: HeartRateStrategy = HeartRateStrategy.SMART_PROTECT,
    lastEnabledMaxSpeedMps: Float = SettingsStore.DEFAULT_MAX_SPEED_MPS,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    uiTheme: AppUiTheme = AppUiTheme.MD3E,
    showHomeDiagnostics: Boolean = true,
    useSatelliteMap: Boolean = false,
    wifiBlockMode: com.ghostrun.app.data.WifiBlockMode = com.ghostrun.app.data.WifiBlockMode.OFF,
    recordingState: TrackRecorderState = TrackRecorderState(),
    gpsProviderEnabled: Boolean = true,
    mockPermission: Boolean,
    currentLocation: com.ghostrun.core.geo.GeoPoint? = null,
    onTrackPointAdd: (com.ghostrun.core.geo.GeoPoint) -> Unit,
    onTrackClear: () -> Unit,
    onTrackToggleLoop: (Boolean) -> Unit,
    onTrackLoadSample: (com.ghostrun.core.geo.GeoPoint) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onTrackPointDelete: (Int) -> Unit,
    onSelectTrack: (String) -> Unit = {},
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onDeleteTrack: (String) -> Unit = {},
    onCreateTrack: () -> Unit = {},
    onConfigChange: (SimulationConfig) -> Unit,
    onHeartRateStrategyChange: (HeartRateStrategy) -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    onUiThemeChange: (AppUiTheme) -> Unit = {},
    onShowHomeDiagnosticsChange: (Boolean) -> Unit = {},
    onUseSatelliteMapChange: (Boolean) -> Unit = {},
    onWifiBlockModeChange: (com.ghostrun.app.data.WifiBlockMode) -> Unit = {},
    onStart: () -> Unit,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onStop: () -> Unit,
    onPrepareRecording: () -> Unit = {},
    onStartRecording: () -> Unit = {},
    onPauseRecording: () -> Unit = {},
    onResumeRecording: () -> Unit = {},
    onResetRecording: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onSaveRecordedTrack: (Track) -> Unit = {},
    onRequestMockPermission: () -> Unit,
) {
    val context = LocalContext.current
    var environmentChecks by remember { mutableStateOf(listOf<EnvCheck>()) }

    fun refreshChecks() {
        environmentChecks = EnvironmentChecker(context).checkAll()
    }

    LaunchedEffect(Unit) {
        refreshChecks()
    }

    val navTabs = listOf(
        NavTab("首页", Icons.Filled.Home),
        NavTab("路径", Icons.Filled.Map),
        NavTab("设置", Icons.Filled.Settings),
    )
    var currentPage by remember { mutableIntStateOf(0) }
    var pathStage by remember { mutableIntStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                navTabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = currentPage == index,
                        onClick = { currentPage = index },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (currentPage) {
                0 -> HomeCheckScreen(
                    checks = environmentChecks,
                    onRecheck = { refreshChecks() },
                    onFix = {
                        refreshChecks()
                        val hasLocationError = environmentChecks.any {
                            it.id == EnvironmentChecker.ID_LOCATION_PERMISSION && it.status == EnvStatus.ERROR
                        }
                        val hasMockError = environmentChecks.any {
                            it.id == EnvironmentChecker.ID_MOCK_PERMISSION && it.status == EnvStatus.ERROR
                        }
                        if (hasLocationError) onRequestPermission()
                        else if (hasMockError) onRequestMockPermission()
                    },
                    onCheckClick = { check ->
                        when (check.id) {
                            EnvironmentChecker.ID_LOCATION_PERMISSION -> onRequestPermission()
                            EnvironmentChecker.ID_MOCK_PERMISSION -> onRequestMockPermission()
                            else -> Unit
                        }
                    },
                )
                1 -> if (!permissionGranted) {
                    PermissionGate(onRequestPermission = onRequestPermission)
                } else {
                    when (pathStage) {
                        0 -> RouteListScreen(
                            track = track,
                            onCreateRoute = {
                                onTrackClear()
                                pathStage = 1
                            },
                            onOpenEditor = { pathStage = 1 },
                            onOpenSimulate = { pathStage = 2 },
                            onClearRoute = onTrackClear,
                        )
                        1 -> RouteEditorScreen(
                            track = track,
                            onBack = { pathStage = 0 },
                            onTrackPointAdd = onTrackPointAdd,
                            onTrackClear = onTrackClear,
                            onTrackToggleLoop = onTrackToggleLoop,
                            onTrackLoadSample = onTrackLoadSample,
                            onTrackReplace = onTrackReplace,
                        )
                        else -> RouteSimulateScreen(
                            track = track,
                            config = config,
                            running = running,
                            distanceMeters = distanceMeters,
                            stepCount = stepCount,
                            cadenceSpm = cadenceSpm,
                            loopIndex = loopIndex,
                            mockPermission = mockPermission,
                            onBack = { pathStage = 0 },
                            onConfigChange = onConfigChange,
                            onStart = onStart,
                            onStop = onStop,
                            onRequestMockPermission = onRequestMockPermission,
                        )
                    }
                }
                else -> M3eSettingsScreen(
                    uiTheme = uiTheme,
                    onUiThemeChange = onUiThemeChange,
                )
            }
        }
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
private fun PermissionGate(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "路径页需要定位权限", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "首页和设置仍然可用；进入路径页前请授予定位权限。",
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onRequestPermission) {
            Text("申请权限")
        }
    }
}

/**
 * MD3E 主题的设置页。
 *
 * 原 m3e flavor 的设置页是占位符，合并后必须提供「界面风格」入口，
 * 否则用户切到 MD3E 后无法切回 Miuix。其余参数请到 Miuix 的「设置 → 外观」调整。
 */
@Composable
private fun M3eSettingsScreen(
    uiTheme: AppUiTheme,
    onUiThemeChange: (AppUiTheme) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = "设置", style = MaterialTheme.typography.headlineMedium)
        Text(text = "界面风格 / 主题", style = MaterialTheme.typography.titleMedium)
        listOf(
            AppUiTheme.MIUIX to "Miuix — 完整界面（默认）",
            AppUiTheme.MD3E to "MD3E — Material 3 简版",
        ).forEach { (theme, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onUiThemeChange(theme) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = uiTheme == theme,
                    onClick = { onUiThemeChange(theme) },
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = label, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Text(
            text = "其他设置项请在 Miuix 界面的「设置」中调整。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 未开发页面的占位，明确说明状态，不留空白页。 */
@Composable
private fun PlaceholderScreen(title: String, message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineMedium)
        Text(text = message, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = "这一页是预设入口，核心路径流程已经可用。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
