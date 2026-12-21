package com.ghostrun.app.ui.miuix

import com.ghostrun.app.ui.map.TrackMapView

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.compose.ui.text.style.TextAlign
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding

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
    var saveSnapshot by remember { mutableStateOf<TrackRecorderState?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    // 底部玻璃卡实测高度：地图提示条贴它上方，不悬在屏幕中间挡轨迹。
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
    // 外层 recordExitPromptTick 退出录制页后不会归零，若只看 > 0，
    // 第二次进入录制页会在 LaunchedEffect 首次执行时立刻弹出「退出路径录制？」。
    var lastPromptTick by remember { mutableStateOf(exitPromptTick) }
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

    val previewTrack = remember(recordingState.points) {
        Track(
            id = "recording_preview",
            name = "路径录制",
            points = recordingState.points,
            loop = false,
            createdAt = 0L,
        )
    }

    // 地图单独录一层玻璃采样：面板再采样这一层，才有真正的背景模糊
    //（与路线模拟页同一套做法；不接 backdrop 时面板就是一整块死白，实机反馈「框内白色长方形」）。
    val mapBackdrop =
        if (glassEffectsEnabled()) {
            rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
        } else {
            null
        }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 页面自己处理系统栏：外层不再统一加 padding，内容才能穿透到底栏下面。
            .statusBarsPadding()
            .navigationBarsPadding(),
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
            modifier = Modifier
                .fillMaxSize()
                .then(if (mapBackdrop != null) Modifier.layerBackdrop(mapBackdrop) else Modifier),
        )

        // 顶栏与路线编辑页共用 A3 面板：返回键、标题/录制状态在同一张玻璃卡内。
        MiuixMapTopScrim(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .height(190.dp),
        )
        MiuixGlassPanel(
            backdrop = mapBackdrop,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MiuixCircularBackButton(onClick = ::handleBackClick)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "路径录制",
                            color = MiuixTheme.colorScheme.onBackground,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        val (statusText, statusColor) = when {
                            !permissionGranted -> "未授予定位权限" to GhostStatusColors.danger
                            !gpsProviderEnabled -> "系统 GPS 未开启" to GhostStatusColors.warning
                            recordingState.phase == RecordingPhase.RECORDING ->
                                "录制中 · 已关闭模拟注入" to miuixGlassAccent()
                            recordingState.phase == RecordingPhase.PAUSED ->
                                "已暂停 · 已关闭模拟注入" to GhostStatusColors.warning
                            recordingState.currentLocation != null ->
                                "GPS 就绪 · 仅真实定位" to GhostStatusColors.success
                            else ->
                                "搜星定位中 · 仅真实定位" to miuixGlassSecondary()
                        }
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 12.sp,
                        )
                    }
                }

                // 与路线编辑页对齐：胶囊收在右端（编辑页是「搜索框占满 + 标准图靠右」），
                // 不再左对齐跟在标题下面（实机反馈「模拟/录制的按钮位置和编辑页不一样」）。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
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
        }

        // 底部数据 + 控制合并成一张玻璃卡，不再让按钮散落在卡片外面。
        MiuixGlassPanel(
            backdrop = mapBackdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { mapPanelHeight = with(density) { it.height.toDp() } }
                .padding(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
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
                            .background(GhostStatusColors.danger.copy(alpha = 0.13f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "已过滤 ${recordingState.rejectedMockCount} 个模拟定位点，请关闭外部模拟位置应用。",
                            color = GhostStatusColors.danger,
                            fontSize = 12.sp,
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
                        color = miuixGlassSecondary(),
                        fontSize = 12.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MiuixTheme.colorScheme.onBackground.copy(alpha = 0.08f)),
                )

                if (!permissionGranted) {
                    MiuixOs4Button(
                        text = "授予定位权限",
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth(),
                        role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                    )
                } else {
                    when (recordingState.phase) {
                        RecordingPhase.IDLE -> {
                            MiuixOs4Button(
                                text = "开始录制",
                                onClick = onStartRecording,
                                enabled = gpsProviderEnabled,
                                modifier = Modifier.fillMaxWidth(),
                                role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                            )
                        }

                        RecordingPhase.RECORDING -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MiuixOs4Button(
                                    text = "暂停",
                                    onClick = onPauseRecording,
                                    modifier = Modifier.weight(1f),
                                )
                                MiuixOs4Button(
                                    text = "完成保存",
                                    onClick = {
                                        onPauseRecording()
                                        openSaveDialog()
                                    },
                                    enabled = recordingState.points.size >= 2,
                                    modifier = Modifier.weight(1f),
                                    role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                                )
                            }
                        }

                        RecordingPhase.PAUSED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MiuixOs4Button(
                                    text = "继续",
                                    onClick = onResumeRecording,
                                    enabled = gpsProviderEnabled,
                                    modifier = Modifier.weight(1f),
                                    role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                                )
                                MiuixOs4Button(
                                    text = "重录",
                                    onClick = onResetRecording,
                                    modifier = Modifier.weight(1f),
                                )
                                MiuixOs4Button(
                                    text = "保存",
                                    onClick = { openSaveDialog() },
                                    enabled = recordingState.points.size >= 2,
                                    modifier = Modifier.weight(1f),
                                    role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                                )
                            }
                        }

                        RecordingPhase.STOPPED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MiuixOs4Button(
                                    text = "丢弃",
                                    onClick = onDiscardAndBack,
                                    modifier = Modifier.weight(1f),
                                )
                                MiuixOs4Button(
                                    text = "保存",
                                    onClick = { openSaveDialog() },
                                    enabled = recordingState.points.size >= 2,
                                    modifier = Modifier.weight(1f),
                                    role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 常驻组合 + show 开关：这样关闭时 OverlayDialog 能播完退场动画，
    // 而不是被直接从组合里移除（会「啪」地消失）。
    val saveState = saveSnapshot ?: recordingState
    SaveRecordedTrackDialog(
        show = showSaveDialog,
        recordingState = saveState,
        onDismiss = { showSaveDialog = false },
        onSave = { name, loop, goToEditor ->
            val track = Track(
                id = Track.defaultId(),
                name = name.ifBlank { defaultRecordedTrackName() },
                points = saveState.points,
                loop = loop,
                createdAt = System.currentTimeMillis(),
            )
            showSaveDialog = false
            onSaveTrack(track, goToEditor)
        },
    )

    DiscardRecordingDialog(
        show = showDiscardDialog,
        canSave = recordingState.points.size >= 2,
        onContinue = { showDiscardDialog = false },
        onSaveInstead = {
            showDiscardDialog = false
            if (recordingState.phase == RecordingPhase.RECORDING) {
                onPauseRecording()
            }
            openSaveDialog()
        },
        onDiscard = {
            showDiscardDialog = false
            onDiscardAndBack()
        },
    )
}

@Composable
internal fun FollowLocationPill(
    following: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 和 MapLayerTogglePill / 返回键同高一档：40dp 胶囊，两个字的「跟随 / 自由」不裁字。
    MiuixOs4Pill(
        text = if (following) "跟随" else "自由",
        onClick = onToggle,
        modifier = modifier,
        icon = Icons.Filled.MyLocation,
        minWidth = 104.dp,
        // 同 MapLayerTogglePill：选中态必须是**不透明**的浅色调和色。
        containerColor = if (following) {
            lerp(MiuixTheme.colorScheme.surfaceContainerHigh, MiuixTheme.colorScheme.primary, 0.20f)
        } else {
            MiuixTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (following) {
            miuixGlassAccent()
        } else {
            MiuixTheme.colorScheme.onSurface
        },
    )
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
            color = miuixGlassSecondary(),
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun SaveRecordedTrackDialog(
    show: Boolean,
    recordingState: TrackRecorderState,
    onDismiss: () -> Unit,
    onSave: (name: String, loop: Boolean, goToEditor: Boolean) -> Unit,
) {
    val defaultName = remember { defaultRecordedTrackName() }
    val nameState = rememberTextFieldState(initialText = defaultName)
    var loop by remember(recordingState.suggestLoop) { mutableStateOf(recordingState.suggestLoop) }

    GlassDialog(
        show = show,
        title = "保存录制路径",
        // 页面内弹窗不能复用页面 layerBackdrop，避免玻璃自采样导致 RenderThread 栈溢出。
        backdrop = null,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = String.format(
                    Locale.US,
                    "已采集 %d 个航点 · %.1f m · 用时 %s",
                    recordingState.points.size,
                    recordingState.totalDistanceMeters,
                    formatDuration(recordingState.activeElapsedMillis),
                ) + if (recordingState.envAnchorCount > 0) {
                    "\n含 ${recordingState.envAnchorCount} 个环境锚点（Wi-Fi / 基站快照仅存本机，导出/分享时可剥离）"
                } else {
                    ""
                },
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
            // 与 MiuixInputDialog 同一规范：弹窗里的文本输入要有 secondaryContainer 灰底，
            // 不能用透明底的 GlassTextField。
            TextField(
                state = nameState,
                label = "路线名称",
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 8.dp),
            )
            BasicComponent(
                title = "闭环路线",
                summary = if (recordingState.suggestLoop) {
                    "起终点接近，建议作为操场/环线闭环"
                } else {
                    "关闭则按起终点往返或单向开环保存"
                },
                onClick = { loop = !loop },
                endActions = {
                    Switch(checked = loop, onCheckedChange = { loop = it })
                },
            )
            MiuixDialogActionStack(
                actions = listOf(
                    "保存" to { onSave(nameState.text.toString().trim(), loop, false) },
                    "存并编辑" to { onSave(nameState.text.toString().trim(), loop, true) },
                    "取消" to onDismiss,
                ),
            )
        }
    }
}

@Composable
private fun DiscardRecordingDialog(
    show: Boolean,
    canSave: Boolean,
    onContinue: () -> Unit,
    onSaveInstead: () -> Unit,
    onDiscard: () -> Unit,
) {
    GlassDialog(
        show = show,
        title = "退出路径录制？",
        // 页面内弹窗不能复用页面 layerBackdrop，避免玻璃自采样导致 RenderThread 栈溢出。
        backdrop = null,
        onDismissRequest = onContinue,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (canSave) {
                    "当前已有已采集轨迹，直接退出将丢弃本次录制数据。"
                } else {
                    "当前有效轨迹点不足 2 个，退出将清空本次录制状态。"
                },
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            MiuixDialogActionStack(
                actions = buildList {
                    add("继续录制" to onContinue)
                    if (canSave) add("去保存" to onSaveInstead)
                    add("放弃退出" to onDiscard)
                },
            )
        }
    }
}

// 这两个小工具被 MD3E 录制页共用（com.ghostrun.app.ui.m3e.M3eRouteRecordScreen）：
// 两套主题必须产出完全一致的默认路线名与时长格式，否则同一段录制在两套 UI 里会显示不同。
internal fun defaultRecordedTrackName(): String {
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.US)
    return "录制路线 ${fmt.format(Date())}"
}

internal fun formatDuration(millis: Long): String {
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
