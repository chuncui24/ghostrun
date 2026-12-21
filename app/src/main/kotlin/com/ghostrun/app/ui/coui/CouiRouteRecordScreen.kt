package com.ghostrun.app.ui.coui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ghostrun.app.ui.map.TrackMapView
import com.ghostrun.app.ui.miuix.defaultRecordedTrackName
import com.ghostrun.app.ui.miuix.formatDuration
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.textfield.UnderlinedTextField
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路径录制页：COUI 浮层顶栏 + 底部控制卡。
 *
 * 保存路径改为官方 `BottomSheet`：名称用 `UnderlinedTextField`，闭环用官方 `Switch`，
 * 主次动作分两档；退出确认也用面板而不是三按钮弹窗，符合 ColorOS 的多选项处理。
 */
@Composable
internal fun CouiRouteRecordScreen(
    recordingState: TrackRecorderState,
    gpsProviderEnabled: Boolean,
    permissionGranted: Boolean,
    satelliteMap: Boolean,
    exitPromptTick: Int = 0,
    onToggleSatelliteMap: () -> Unit,
    onRequestPermission: () -> Unit,
    onPrepareRecording: () -> Unit,
    onStartRecording: () -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onResetRecording: () -> Unit,
    onSaveTrack: (Track, Boolean) -> Unit,
    onDiscardAndBack: () -> Unit,
) {
    var followLocation by remember { mutableStateOf(true) }
    var initialCameraTarget by remember { mutableStateOf<GeoPoint?>(null) }
    var initialCentered by remember { mutableStateOf(false) }
    val saveSheetVisible = remember { mutableStateOf(false) }
    var saveSnapshot by remember { mutableStateOf<TrackRecorderState?>(null) }
    val discardSheetVisible = remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    var draftLoop by remember { mutableStateOf(false) }
    // 底部控制卡实测高度：地图提示条贴它上方，避免悬在屏幕中间或压在面板下。
    var mapPanelHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) onPrepareRecording()
    }

    LaunchedEffect(recordingState.currentLocation) {
        val loc = recordingState.currentLocation
        if (!initialCentered && loc != null) {
            initialCameraTarget = loc
            initialCentered = true
        }
    }

    var lastPromptTick by remember { mutableIntStateOf(exitPromptTick) }
    LaunchedEffect(exitPromptTick) {
        if (exitPromptTick != lastPromptTick && exitPromptTick > 0) {
            lastPromptTick = exitPromptTick
            discardSheetVisible.value = true
        }
    }

    fun handleBackClick() {
        val hasProgress = recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()
        if (hasProgress) discardSheetVisible.value = true else onDiscardAndBack()
    }

    fun openSaveSheet() {
        saveSnapshot = recordingState
        draftName = defaultRecordedTrackName()
        draftLoop = recordingState.suggestLoop
        saveSheetVisible.value = true
    }

    fun saveWith(name: String, loop: Boolean, goToEditor: Boolean) {
        val snapshot = saveSnapshot ?: return
        if (snapshot.points.size < 2) return
        val track = Track(
            id = Track.defaultId(),
            name = name.trim().ifBlank { defaultRecordedTrackName() },
            points = snapshot.points,
            loop = loop,
            createdAt = System.currentTimeMillis(),
        )
        saveSheetVisible.value = false
        onSaveTrack(track, goToEditor)
    }

    val previewTrack = remember(recordingState.points) {
        Track(
            id = "recording_preview",
            name = "路径录制",
            points = recordingState.points,
            loop = false,
            createdAt = 0L,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        TrackMapView(
            track = previewTrack,
            currentLocation = recordingState.currentLocation,
            currentLocationTitle = "当前真实位置",
            currentLocationSnippet = recordingState.lastAccuracyMeters?.let {
                String.format(Locale.US, "GPS 精度 %.1f m", it)
            } ?: "真实定位",
            cameraTarget = initialCameraTarget,
            followTarget = if (followLocation) recordingState.currentLocation else null,
            satelliteMap = satelliteMap,
            onUserInteract = { followLocation = false },
            bottomPanelHeight = mapPanelHeight,
            modifier = Modifier.fillMaxSize(),
        )

        val statusText = when {
            !permissionGranted -> "未授予定位权限"
            !gpsProviderEnabled -> "系统 GPS 未开启"
            recordingState.phase == RecordingPhase.RECORDING -> "录制中 · 已关闭模拟注入"
            recordingState.phase == RecordingPhase.PAUSED -> "已暂停 · 已关闭模拟注入"
            recordingState.currentLocation != null -> "GPS 就绪 · 仅真实定位"
            else -> "搜星定位中 · 仅真实定位"
        }
        val statusColor = when {
            !permissionGranted -> CouiStatus.error
            !gpsProviderEnabled -> CouiStatus.warning
            recordingState.phase == RecordingPhase.RECORDING -> CouiStatus.success
            recordingState.phase == RecordingPhase.PAUSED -> CouiStatus.warning
            recordingState.currentLocation != null -> CouiStatus.success
            else -> CouiTheme.colorScheme.onSurfaceVariant
        }

        CouiMapTopBar(
            title = "路径录制",
            subtitle = statusText,
            subtitleColor = statusColor,
            onBack = ::handleBackClick,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            trailing = {
                CouiIconButton(
                    icon = if (satelliteMap) Icons.Filled.SatelliteAlt else Icons.Filled.Map,
                    contentDescription = if (satelliteMap) "切换标准地图" else "切换卫星地图",
                    onClick = onToggleSatelliteMap,
                    tint = if (satelliteMap) CouiTheme.colorScheme.accent else CouiTheme.colorScheme.onSurface,
                )
                CouiIconButton(
                    icon = Icons.Filled.MyLocation,
                    contentDescription = if (followLocation) "停止跟随" else "跟随当前位置",
                    onClick = { followLocation = !followLocation },
                    tint = if (followLocation) CouiTheme.colorScheme.accent else CouiTheme.colorScheme.onSurface,
                )
            },
        )

        CouiMapPanel(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { mapPanelHeight = with(density) { it.height.toDp() } }
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val distText = if (recordingState.totalDistanceMeters >= 1000.0) {
                    String.format(Locale.US, "%.2f km", recordingState.totalDistanceMeters / 1000.0)
                } else {
                    String.format(Locale.US, "%.0f m", recordingState.totalDistanceMeters)
                }
                val accText = recordingState.lastAccuracyMeters?.let {
                    String.format(Locale.US, "%.1f m", it)
                } ?: "--"
                CouiRecordStat("里程", distText, Modifier.weight(1f))
                CouiRecordStat("用时", formatDuration(recordingState.activeElapsedMillis), Modifier.weight(1f))
                CouiRecordStat("点数", "${recordingState.points.size}", Modifier.weight(1f))
                CouiRecordStat("精度", accText, Modifier.weight(1f))
            }

            CouiText(
                text = if (recordingState.rejectedMockCount > 0) {
                    "已过滤 ${recordingState.rejectedMockCount} 个模拟定位点，请关闭外部模拟位置应用。"
                } else {
                    when {
                        !permissionGranted -> "需要精确位置权限才可采集真实 GPS 轨迹。"
                        !gpsProviderEnabled -> "请在系统设置中开启位置信息（GPS）开关。"
                        recordingState.phase == RecordingPhase.IDLE ->
                            "录制期间已自动关闭虚拟定位，仅记录真实移动轨迹（每隔 4 米且信号准确时打点）。"
                        recordingState.points.size < 2 ->
                            "保持移动以采集至少 2 个有效 GPS 航点后即可保存路线。"
                        else ->
                            String.format(
                                Locale.US,
                                "当前速度 %.2f m/s · 已滤除低精度/跳变 %d 次",
                                recordingState.currentSpeedMps,
                                recordingState.rejectedLowAccuracyCount + recordingState.rejectedJumpCount,
                            )
                    }
                },
                kind = CouiTextKind.ItemSummary,
                color = if (recordingState.rejectedMockCount > 0) CouiStatus.error
                else CouiTheme.colorScheme.onSurfaceVariant,
            )

            Divider()

            if (!permissionGranted) {
                CouiPrimaryButton(
                    text = "授予定位权限",
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                when (recordingState.phase) {
                    RecordingPhase.IDLE -> {
                        CouiPrimaryButton(
                            text = "开始录制",
                            onClick = onStartRecording,
                            enabled = gpsProviderEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    RecordingPhase.RECORDING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CouiSecondaryButton(
                                text = "暂停",
                                onClick = onPauseRecording,
                                modifier = Modifier.weight(1f),
                            )
                            CouiPrimaryButton(
                                text = "完成保存",
                                onClick = {
                                    onPauseRecording()
                                    openSaveSheet()
                                },
                                enabled = recordingState.points.size >= 2,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    RecordingPhase.PAUSED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CouiPrimaryButton(
                                text = "继续",
                                onClick = onResumeRecording,
                                enabled = gpsProviderEnabled,
                                modifier = Modifier.weight(1f),
                            )
                            CouiSecondaryButton(
                                text = "重录",
                                onClick = onResetRecording,
                                modifier = Modifier.weight(1f),
                            )
                            CouiSecondaryButton(
                                text = "保存",
                                onClick = { openSaveSheet() },
                                enabled = recordingState.points.size >= 2,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    RecordingPhase.STOPPED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CouiSecondaryButton(
                                text = "丢弃",
                                onClick = onDiscardAndBack,
                                modifier = Modifier.weight(1f),
                            )
                            CouiPrimaryButton(
                                text = "保存",
                                onClick = { openSaveSheet() },
                                enabled = recordingState.points.size >= 2,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    val saveState = saveSnapshot ?: recordingState
    CouiActionSheet(
        visible = saveSheetVisible,
        title = "保存录制路径",
        confirmLabel = "保存",
        confirmEnabled = draftName.isNotBlank(),
        onConfirm = { saveWith(draftName, draftLoop, goToEditor = false) },
    ) {
        if (saveState.envAnchorCount > 0) {
            CouiText(
                text = "已采集 ${saveState.points.size} 个航点、${saveState.envAnchorCount} 个环境锚点（Wi-Fi / 基站快照仅存本机，导出/分享时可剥离）",
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        }
        UnderlinedTextField(
            value = draftName,
            onValueChange = { draftName = it },
            title = "路线名称",
            placeholder = "给这条路线起个名字",
            clearable = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CouiText(
                    text = "闭环路线",
                    kind = CouiTextKind.ItemTitle,
                    color = CouiTheme.colorScheme.onSurface,
                )
                CouiText(
                    text = if (saveState.suggestLoop) {
                        "起终点接近，建议作为操场/环线闭环"
                    } else {
                        "关闭则按起终点往返或单向开环保存"
                    },
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = draftLoop, onCheckedChange = { draftLoop = it })
        }
        CouiSecondaryButton(
            text = "保存并进入编辑",
            onClick = { saveWith(draftName, draftLoop, goToEditor = true) },
            enabled = draftName.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    CouiActionSheet(
        visible = discardSheetVisible,
        title = "退出路径录制？",
    ) {
        CouiText(
            text = if (recordingState.points.size >= 2) {
                "当前已有已采集轨迹，直接退出将丢弃本次录制数据。"
            } else {
                "当前有效轨迹点不足 2 个，退出将清空本次录制状态。"
            },
            kind = CouiTextKind.ItemSummary,
            color = CouiTheme.colorScheme.onSurfaceVariant,
        )
        Group {
            if (recordingState.points.size >= 2) {
                Item(
                    onClick = {
                        discardSheetVisible.value = false
                        if (recordingState.phase == RecordingPhase.RECORDING) onPauseRecording()
                        openSaveSheet()
                    },
                    title = { CouiText(text = "去保存", kind = CouiTextKind.ItemTitle, color = CouiTheme.colorScheme.accent) },
                    trailing = { CouiChevron() },
                )
                Divider()
            }
            Item(
                onClick = { discardSheetVisible.value = false },
                title = { CouiText(text = "继续录制", kind = CouiTextKind.ItemTitle) },
                trailing = { CouiChevron() },
            )
            Divider()
            Item(
                onClick = {
                    discardSheetVisible.value = false
                    onDiscardAndBack()
                },
                title = { CouiText(text = "放弃退出", kind = CouiTextKind.ItemTitle, color = CouiStatus.error) },
            )
        }
    }
}

@Composable
private fun CouiRecordStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CouiText(
            text = value,
            kind = CouiTextKind.ItemTitle,
            color = CouiTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        CouiText(
            text = label,
            kind = CouiTextKind.GroupFooter,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
