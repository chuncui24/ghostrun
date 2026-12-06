package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.RecordingPhase
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackRecorderState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Miuix 版真实路径录制页：全屏高德地图 + 实时 GPS 轨迹 + 悬浮控制台。
 *
 * - 进入页面并具备定位权限时自动触发 [onPrepareRecording]，停用一切模拟位置注入；
 * - 实时绘制真实 WGS-84 GPS 采集到的轨迹与定位蓝点，支持跟随视角与卫星底图切换；
 * - 支持开始、暂停、继续、重录与命名保存（可直接保存或转入路线编辑页精修）。
 */
@Composable
internal fun MiuixRouteRecordScreen(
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
    onSaveTrack: (Track, goToEditor: Boolean) -> Unit,
    onDiscardAndBack: () -> Unit,
) {
    var followLocation by remember { mutableStateOf(true) }
    var initialCameraTarget by remember { mutableStateOf<GeoPoint?>(null) }
    var initialCentered by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) {
            onPrepareRecording()
        }
    }

    // 首次拿到定位时把镜头缩放定位一次；之后由 followTarget 平移跟随（不改缩放、无动画）。
    LaunchedEffect(recordingState.currentLocation) {
        val loc = recordingState.currentLocation
        if (!initialCentered && loc != null) {
            initialCameraTarget = loc
            initialCentered = true
        }
    }

    LaunchedEffect(exitPromptTick) {
        if (exitPromptTick > 0) {
            showDiscardDialog = true
        }
    }

    fun handleBackClick() {
        val hasProgress = recordingState.phase != RecordingPhase.IDLE || recordingState.points.isNotEmpty()
        if (hasProgress) {
            showDiscardDialog = true
        } else {
            onDiscardAndBack()
        }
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

    Box(modifier = Modifier.fillMaxSize()) {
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

        // 顶部状态栏：返回 + 录制状态徽标 + 底图/跟随快捷胶囊
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiuixCircularBackButton(onClick = ::handleBackClick)
                Card {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = "路径录制",
                            color = MiuixTheme.colorScheme.onBackground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        val (statusText, statusColor) = when {
                            !permissionGranted -> "未授予定位权限" to Color(0xFFFF453A)
                            !gpsProviderEnabled -> "系统 GPS 未开启" to Color(0xFFFFB020)
                            recordingState.phase == RecordingPhase.RECORDING ->
                                "录制中 · 已关闭模拟注入" to MiuixTheme.colorScheme.primary
                            recordingState.phase == RecordingPhase.PAUSED ->
                                "已暂停 · 已关闭模拟注入" to Color(0xFFFFB020)
                            recordingState.currentLocation != null ->
                                "GPS 就绪 · 仅真实定位" to Color(0xFF34C759)
                            else ->
                                "搜星定位中 · 仅真实定位" to MiuixTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                        }
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MapLayerTogglePill(
                    satelliteMap = satelliteMap,
                    onToggle = onToggleSatelliteMap,
                )
                FollowLocationPill(
                    following = followLocation,
                    onToggle = { followLocation = !followLocation },
                )
            }
        }

        // 底部悬浮数据与控制面板
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
                        RecordStatCell("里程", distText, Modifier.weight(1f))
                        RecordStatCell("用时", formatDuration(recordingState.activeElapsedMillis), Modifier.weight(1f))
                        RecordStatCell("点数", "${recordingState.points.size}", Modifier.weight(1f))
                        RecordStatCell("精度", accText, Modifier.weight(1f))
                    }

                    if (recordingState.rejectedMockCount > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x22FF453A))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "已过滤 ${recordingState.rejectedMockCount} 个模拟定位点，请关闭外部模拟位置应用。",
                                color = Color(0xFFFF453A),
                                fontSize = 12.sp,
                            )
                        }
                    } else {
                        val hintText = when {
                            !permissionGranted -> "需要精确位置权限才可采集真实 GPS 轨迹。"
                            !gpsProviderEnabled -> "请在系统设置中开启位置信息（GPS）开关。"
                            recordingState.phase == RecordingPhase.IDLE ->
                                "录制期间已停用位置注入，仅采集真实 WGS-84 轨迹（点距 >= 4m、精度 <= 25m）。"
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
                        Text(
                            text = hintText,
                            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            if (!permissionGranted) {
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "授予定位权限")
                }
            } else {
                when (recordingState.phase) {
                    RecordingPhase.IDLE -> {
                        Button(
                            onClick = onStartRecording,
                            enabled = gpsProviderEnabled,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = "开始录制")
                        }
                    }

                    RecordingPhase.RECORDING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onPauseRecording,
                                colors = ButtonDefaults.buttonColors(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "暂停")
                            }
                            Button(
                                onClick = {
                                    onPauseRecording()
                                    showSaveDialog = true
                                },
                                enabled = recordingState.points.size >= 2,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "完成保存")
                            }
                        }
                    }

                    RecordingPhase.PAUSED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onResumeRecording,
                                enabled = gpsProviderEnabled,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "继续")
                            }
                            Button(
                                onClick = onResetRecording,
                                colors = ButtonDefaults.buttonColors(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "重录")
                            }
                            Button(
                                onClick = { showSaveDialog = true },
                                enabled = recordingState.points.size >= 2,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "保存")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SaveRecordedTrackDialog(
            recordingState = recordingState,
            onDismiss = { showSaveDialog = false },
            onSave = { name, loop, goToEditor ->
                val track = Track(
                    id = Track.defaultId(),
                    name = name.ifBlank { defaultRecordedTrackName() },
                    points = recordingState.points,
                    loop = loop,
                    createdAt = System.currentTimeMillis(),
                )
                showSaveDialog = false
                onSaveTrack(track, goToEditor)
            },
        )
    }

    if (showDiscardDialog) {
        DiscardRecordingDialog(
            canSave = recordingState.points.size >= 2,
            onContinue = { showDiscardDialog = false },
            onSaveInstead = {
                showDiscardDialog = false
                if (recordingState.phase == RecordingPhase.RECORDING) {
                    onPauseRecording()
                }
                showSaveDialog = true
            },
            onDiscard = {
                showDiscardDialog = false
                onDiscardAndBack()
            },
        )
    }
}

@Composable
private fun FollowLocationPill(
    following: Boolean,
    onToggle: () -> Unit,
) {
    Card(onClick = onToggle) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.MyLocation,
                contentDescription = "跟随真实定位",
                tint = if (following) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (following) "跟随" else "自由",
                color = if (following) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground,
                fontSize = 12.sp,
                fontWeight = if (following) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun RecordStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = MiuixTheme.colorScheme.onBackground,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun SaveRecordedTrackDialog(
    recordingState: TrackRecorderState,
    onDismiss: () -> Unit,
    onSave: (name: String, loop: Boolean, goToEditor: Boolean) -> Unit,
) {
    val defaultName = remember { defaultRecordedTrackName() }
    val nameState = rememberTextFieldState(initialText = defaultName)
    var loop by remember(recordingState.suggestLoop) { mutableStateOf(recordingState.suggestLoop) }

    Dialog(onDismissRequest = onDismiss) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "保存录制路径",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "已采集 %d 个航点 · %.1f m · 用时 %s",
                        recordingState.points.size,
                        recordingState.totalDistanceMeters,
                        formatDuration(recordingState.activeElapsedMillis),
                    ),
                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                )
                TextField(
                    state = nameState,
                    label = "路线名称",
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "闭环路线",
                            color = MiuixTheme.colorScheme.onBackground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (recordingState.suggestLoop) {
                                "起终点接近，建议作为操场/环线闭环"
                            } else {
                                "关闭则按起终点往返或单向开环保存"
                            },
                            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                        )
                    }
                    Switch(checked = loop, onCheckedChange = { loop = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "取消")
                    }
                    Button(
                        onClick = { onSave(nameState.text.toString().trim(), loop, true) },
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "存并编辑")
                    }
                    Button(
                        onClick = { onSave(nameState.text.toString().trim(), loop, false) },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "保存")
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscardRecordingDialog(
    canSave: Boolean,
    onContinue: () -> Unit,
    onSaveInstead: () -> Unit,
    onDiscard: () -> Unit,
) {
    Dialog(onDismissRequest = onContinue) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "退出路径录制？",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (canSave) {
                        "当前已有已采集轨迹，直接退出将丢弃本次录制数据。"
                    } else {
                        "当前有效轨迹点不足 2 个，退出将清空本次录制状态。"
                    },
                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onDiscard,
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "放弃退出")
                    }
                    if (canSave) {
                        Button(
                            onClick = onSaveInstead,
                            colors = ButtonDefaults.buttonColors(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "去保存")
                        }
                    }
                    Button(
                        onClick = onContinue,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "继续录制")
                    }
                }
            }
        }
    }
}

private fun defaultRecordedTrackName(): String {
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.US)
    return "录制路线 ${fmt.format(Date())}"
}

private fun formatDuration(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
