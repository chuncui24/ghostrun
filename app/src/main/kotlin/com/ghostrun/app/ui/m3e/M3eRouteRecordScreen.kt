package com.ghostrun.app.ui.m3e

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
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import java.util.Locale

/**
 * MD3E 版真实路径录制页：全屏高德地图 + 实时 GPS 轨迹 + 悬浮控制台。
 *
 * **业务调用链与 Miuix 侧完全一致**（[MiuixRouteRecordScreen] 的同名单词参数）：
 * 页面本身只负责把状态画出来、把点击转成回调，录制启停、轨迹落盘、坐标体系、权限判定
 * 全部仍在 `MainActivity` + `RouteRecordingService` 里。这里只换 UI 组件与状态色 token：
 *
 * - 状态色一律走 [M3eStatus]（不再出现裸 `0xFF...`）；
 * - 字号 / 间距 / 圆角一律走 [M3eType] / [M3eSpace] / [M3eRadius]；
 * - 进入页面并具备定位权限时自动触发 [onPrepareRecording]，停用一切模拟位置注入；
 * - 退出（返回 / 放弃 / 保存）一律经 [onDiscardAndBack] 或 [onSaveTrack]，
 *   由调用方负责 `onStopRecording()`，确保 MockLocationService 停止 +
 *   TestProviderManager.unregister() + running/paused 落盘复位 false（AGENTS.md §3.6）。
 *
 * 系统栏：页面自己加 `statusBarsPadding()`（地图要铺到状态栏后面）；
 * 底部安全区由 m3e `MainScreen` 的外层 `padding(bottom = navBarSpace)` 统一让出，
 * 所以这里**不要**再加 `navigationBarsPadding()`，否则会多出一段空白。
 */
@Composable
internal fun M3eRouteRecordScreen(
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
    var saveSnapshot by remember { mutableStateOf<TrackRecorderState?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    // 底部卡片实测高度：地图提示条贴它上方，不悬在屏幕中间挡轨迹。
    var mapPanelHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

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

    // 只对「计数的变化」作出反应，而不是「计数 > 0」：
    // 外层的 recordExitPromptTick 退出录制页后不会归零，若只看 > 0，
    // 第二次进入录制页会在 LaunchedEffect 首次执行时立刻弹出「退出路径录制？」。
    var lastPromptTick by remember { mutableIntStateOf(exitPromptTick) }
    LaunchedEffect(exitPromptTick) {
        if (exitPromptTick != lastPromptTick && exitPromptTick > 0) {
            lastPromptTick = exitPromptTick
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

    fun openSaveDialog() {
        saveSnapshot = recordingState
        showSaveDialog = true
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

        // 顶栏：返回键、标题/录制状态、图层与跟随开关。
        M3eCard(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(M3eSpace.d12),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = M3eSpace.d10, vertical = M3eSpace.d8),
                verticalArrangement = Arrangement.spacedBy(M3eSpace.d8),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                ) {
                    M3eIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        onClick = ::handleBackClick,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "路径录制",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = LocalTextStyle.current.merge(M3eType.panelTitle),
                        )
                        val (statusText, statusColor) = when {
                            !permissionGranted -> "未授予定位权限" to M3eStatus.error
                            !gpsProviderEnabled -> "系统 GPS 未开启" to M3eStatus.warning
                            recordingState.phase == RecordingPhase.RECORDING ->
                                "录制中 · 已关闭模拟注入" to MaterialTheme.colorScheme.primary
                            recordingState.phase == RecordingPhase.PAUSED ->
                                "已暂停 · 已关闭模拟注入" to M3eStatus.warning
                            recordingState.currentLocation != null ->
                                "GPS 就绪 · 仅真实定位" to M3eStatus.success
                            else ->
                                "搜星定位中 · 仅真实定位" to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = statusText,
                            color = statusColor,
                            style = LocalTextStyle.current.merge(M3eType.caption),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    M3eMapToggleChip(
                        text = if (satelliteMap) "卫星" else "标准",
                        active = satelliteMap,
                        onClick = onToggleSatelliteMap,
                    )
                    Spacer(modifier = Modifier.size(M3eSpace.d8))
                    M3eMapToggleChip(
                        text = if (followLocation) "跟随" else "自由",
                        active = followLocation,
                        icon = Icons.Filled.MyLocation,
                        contentDescription = "跟随真实定位",
                        onClick = { followLocation = !followLocation },
                    )
                }
            }
        }

        // 底部数据 + 控制合并成一张卡片。
        M3eCard(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { mapPanelHeight = with(density) { it.height.toDp() } }
                .padding(M3eSpace.d12),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(M3eSpace.d12),
                verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(M3eSpace.d4),
                ) {
                    val distText = if (recordingState.totalDistanceMeters >= 1000.0) {
                        String.format(Locale.US, "%.2f km", recordingState.totalDistanceMeters / 1000.0)
                    } else {
                        String.format(Locale.US, "%.0f m", recordingState.totalDistanceMeters)
                    }
                    val accText = recordingState.lastAccuracyMeters?.let {
                        String.format(Locale.US, "%.1f m", it)
                    } ?: "--"
                    M3eRecordStatCell("里程", distText, Modifier.weight(1f))
                    M3eRecordStatCell("用时", formatDuration(recordingState.activeElapsedMillis), Modifier.weight(1f))
                    M3eRecordStatCell("点数", "${recordingState.points.size}", Modifier.weight(1f))
                    M3eRecordStatCell("精度", accText, Modifier.weight(1f))
                }

                if (recordingState.rejectedMockCount > 0) {
                    // 与 Miuix 侧同一条警示，只是底色/文字改走 M3eStatus.error。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = M3eStatus.error.copy(alpha = 0.13f),
                                shape = RoundedCornerShape(M3eSpace.d8),
                            )
                            .padding(horizontal = M3eSpace.d10, vertical = M3eSpace.d6),
                    ) {
                        Text(
                            text = "已过滤 ${recordingState.rejectedMockCount} 个模拟定位点，请关闭外部模拟位置应用。",
                            color = M3eStatus.error,
                            style = LocalTextStyle.current.merge(M3eType.caption),
                        )
                    }
                } else {
                    val hintText = when {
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
                    Text(
                        text = hintText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = LocalTextStyle.current.merge(M3eType.caption),
                    )
                }

                M3eDivider()

                if (!permissionGranted) {
                    M3ePillButton(
                        text = "授予定位权限",
                        onClick = onRequestPermission,
                        primary = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    when (recordingState.phase) {
                        RecordingPhase.IDLE -> {
                            M3ePillButton(
                                text = "开始录制",
                                onClick = onStartRecording,
                                enabled = gpsProviderEnabled,
                                primary = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        RecordingPhase.RECORDING -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                            ) {
                                M3ePillButton(
                                    text = "暂停",
                                    onClick = onPauseRecording,
                                    modifier = Modifier.weight(1f),
                                )
                                M3ePillButton(
                                    text = "完成保存",
                                    onClick = {
                                        onPauseRecording()
                                        openSaveDialog()
                                    },
                                    enabled = recordingState.points.size >= 2,
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        RecordingPhase.PAUSED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                            ) {
                                M3ePillButton(
                                    text = "继续",
                                    onClick = onResumeRecording,
                                    enabled = gpsProviderEnabled,
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                                M3ePillButton(
                                    text = "重录",
                                    onClick = onResetRecording,
                                    modifier = Modifier.weight(1f),
                                )
                                M3ePillButton(
                                    text = "保存",
                                    onClick = { openSaveDialog() },
                                    enabled = recordingState.points.size >= 2,
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        RecordingPhase.STOPPED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                            ) {
                                M3ePillButton(
                                    text = "丢弃",
                                    onClick = onDiscardAndBack,
                                    modifier = Modifier.weight(1f),
                                )
                                M3ePillButton(
                                    text = "保存",
                                    onClick = { openSaveDialog() },
                                    enabled = recordingState.points.size >= 2,
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        val saveState = saveSnapshot ?: recordingState
        var loop by remember(saveState.suggestLoop) { mutableStateOf(saveState.suggestLoop) }
        M3eInputDialog(
            title = "保存录制路径",
            initialValue = defaultRecordedTrackName(),
            label = "路线名称",
            summary = String.format(
                Locale.US,
                "已采集 %d 个航点 · %.1f m · 用时 %s",
                saveState.points.size,
                saveState.totalDistanceMeters,
                formatDuration(saveState.activeElapsedMillis),
            ) + if (saveState.envAnchorCount > 0) {
                "\n含 ${saveState.envAnchorCount} 个环境锚点（Wi-Fi / 基站快照仅存本机，导出/分享时可剥离）"
            } else {
                ""
            },
            confirmLabel = "保存",
            extraActionLabel = "存并编辑",
            onConfirm = { name -> saveWith(name, loop, goToEditor = false) },
            onExtraAction = { name -> saveWith(name, loop, goToEditor = true) },
            onDismiss = { showSaveDialog = false },
            extraContent = {
                M3eRow(
                    title = "闭环路线",
                    subtitle = if (saveState.suggestLoop) {
                        "起终点接近，建议作为操场/环线闭环"
                    } else {
                        "关闭则按起终点往返或单向开环保存"
                    },
                    onClick = { loop = !loop },
                    trailing = {
                        Switch(checked = loop, onCheckedChange = { loop = it })
                    },
                )
            },
        )
    }

    if (showDiscardDialog) {
        M3eConfirmDialog(
            title = "退出路径录制？",
            text = if (recordingState.points.size >= 2) {
                "当前已有已采集轨迹，直接退出将丢弃本次录制数据。"
            } else {
                "当前有效轨迹点不足 2 个，退出将清空本次录制状态。"
            },
            confirmLabel = "放弃退出",
            destructive = true,
            dismissLabel = "继续录制",
            extraActionLabel = "去保存",
            extraActionEnabled = recordingState.points.size >= 2,
            onExtraAction = {
                showDiscardDialog = false
                if (recordingState.phase == RecordingPhase.RECORDING) {
                    onPauseRecording()
                }
                openSaveDialog()
            },
            onConfirm = {
                showDiscardDialog = false
                onDiscardAndBack()
            },
            onDismiss = { showDiscardDialog = false },
        )
    }
}

/** 地图上的小开关：图层切换 / 跟随真实定位。 */
@Composable
private fun M3eMapToggleChip(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    contentDescription: String? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(M3eRadius.card),
        color = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = M3eSpace.d10, vertical = M3eSpace.d6),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d6),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = if (active) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                color = if (active) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                style = LocalTextStyle.current.merge(
                    if (active) M3eType.bodyEmphasis else M3eType.bodySmall,
                ),
            )
        }
    }
}

/** 录制数据格：数值在上、标签在下。 */
@Composable
private fun M3eRecordStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.caption),
        )
    }
}
