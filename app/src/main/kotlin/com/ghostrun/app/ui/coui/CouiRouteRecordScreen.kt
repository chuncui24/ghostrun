package com.ghostrun.app.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MyLocation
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.miuix.AMapTrackView
import com.ghostrun.app.ui.miuix.defaultRecordedTrackName
import com.ghostrun.app.ui.miuix.formatDuration
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路径录制页：COUI 的顶部信息卡 + 底部控制卡，状态色走 CouiStatus。
 *
 * 业务调用链与 Miuix / MD3E 完全一致，页面只负责画状态和转发点击。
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
    var showSaveDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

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
            showDiscardDialog = true
        }
    }

    fun handleBackClick() {
        val hasProgress = recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()
        if (hasProgress) showDiscardDialog = true else onDiscardAndBack()
    }

    fun saveWith(name: String, loop: Boolean, goToEditor: Boolean) {
        val track = Track(
            id = Track.defaultId(),
            name = name.trim().ifBlank { defaultRecordedTrackName() },
            points = recordingState.points,
            loop = loop,
            createdAt = System.currentTimeMillis(),
        )
        showSaveDialog = false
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
        AMapTrackView(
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
            modifier = Modifier.fillMaxSize(),
        )

        CouiMapPanel(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CouiIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = ::handleBackClick,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "路径录制",
                        style = CouiType.hero.copy(fontSize = 20.sp, lineHeight = 26.sp),
                        color = CouiTheme.colorScheme.onSurface,
                    )
                    val (statusText, statusColor) = when {
                        !permissionGranted -> "未授予定位权限" to CouiStatus.error
                        !gpsProviderEnabled -> "系统 GPS 未开启" to CouiStatus.warning
                        recordingState.phase == RecordingPhase.RECORDING ->
                            "录制中 · 已关闭模拟注入" to CouiStatus.success
                        recordingState.phase == RecordingPhase.PAUSED ->
                            "已暂停 · 已关闭模拟注入" to CouiStatus.warning
                        recordingState.currentLocation != null ->
                            "GPS 就绪 · 仅真实定位" to CouiStatus.success
                        else ->
                            "搜星定位中 · 仅真实定位" to CouiTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = statusText,
                        style = CouiType.caption,
                        color = statusColor,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CouiChip(
                        text = if (satelliteMap) "卫星" else "标准",
                        active = satelliteMap,
                        onClick = onToggleSatelliteMap,
                    )
                    CouiChip(
                        text = if (followLocation) "跟随" else "自由",
                        active = followLocation,
                        icon = Icons.Filled.MyLocation,
                        onClick = { followLocation = !followLocation },
                    )
                }
            }
        }

        CouiMapPanel(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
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

            if (recordingState.rejectedMockCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CouiStatus.error.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "已过滤 ${recordingState.rejectedMockCount} 个模拟定位点，请关闭外部模拟位置应用。",
                        style = CouiType.caption,
                        color = CouiStatus.error,
                    )
                }
            } else {
                Text(
                    text = when {
                        !permissionGranted -> "需要精确位置权限才可采集真实 GPS 轨迹。"
                        !gpsProviderEnabled -> "请在系统设置中开启位置信息（GPS）开关。"
                        recordingState.phase == RecordingPhase.IDLE ->
                            "录制期间已停用位置注入，仅采集真实 WGS-84 轨迹（点距 ≥ 4m、精度 ≤ 25m）。"
                        recordingState.points.size < 2 ->
                            "保持移动以采集至少 2 个有效 GPS 航点后即可保存路线。"
                        else ->
                            String.format(
                                Locale.US,
                                "当前速度 %.2f m/s · 已滤除低精度/跳变 %d 次",
                                recordingState.currentSpeedMps,
                                recordingState.rejectedLowAccuracyCount + recordingState.rejectedJumpCount,
                            )
                    },
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }

            CouiDivider()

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
                                    showSaveDialog = true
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
                                onClick = { showSaveDialog = true },
                                enabled = recordingState.points.size >= 2,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        var loop by remember(recordingState.suggestLoop) { mutableStateOf(recordingState.suggestLoop) }
        CouiInputDialog(
            title = "保存录制路径",
            label = "路线名称",
            initialValue = defaultRecordedTrackName(),
            confirmLabel = "保存",
            extraActionLabel = "存并编辑",
            confirmEnabled = { it.isNotBlank() },
            onConfirm = { name -> saveWith(name, loop, goToEditor = false) },
            onExtraAction = { name -> saveWith(name, loop, goToEditor = true) },
            onDismiss = { showSaveDialog = false },
            extraContent = {
                CouiSwitchRow(
                    title = "闭环路线",
                    summary = if (recordingState.suggestLoop) {
                        "起终点接近，建议作为操场/环线闭环"
                    } else {
                        "关闭则按起终点往返或单向开环保存"
                    },
                    checked = loop,
                    onCheckedChange = { loop = it },
                )
            },
        )
    }

    if (showDiscardDialog) {
        CouiDialogPanel(
            title = "退出路径录制？",
            message = if (recordingState.points.size >= 2) {
                "当前已有已采集轨迹，直接退出将丢弃本次录制数据。"
            } else {
                "当前有效轨迹点不足 2 个，退出将清空本次录制状态。"
            },
            onDismissRequest = { showDiscardDialog = false },
            buttons = {
                CouiSecondaryButton(
                    text = "继续录制",
                    onClick = { showDiscardDialog = false },
                    modifier = Modifier.weight(1f),
                )
                if (recordingState.points.size >= 2) {
                    CouiTextButton(
                        text = "去保存",
                        onClick = {
                            showDiscardDialog = false
                            if (recordingState.phase == RecordingPhase.RECORDING) onPauseRecording()
                            showSaveDialog = true
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                CouiTextButton(
                    text = "放弃退出",
                    onClick = {
                        showDiscardDialog = false
                        onDiscardAndBack()
                    },
                    danger = true,
                    modifier = Modifier.weight(1f),
                )
            },
        )
    }
}

@Composable
private fun CouiRecordStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = CouiType.value.copy(fontSize = 16.sp),
            color = CouiTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = label,
            style = CouiType.caption,
            color = CouiTheme.colorScheme.onSurfaceVariant,
        )
    }
}
