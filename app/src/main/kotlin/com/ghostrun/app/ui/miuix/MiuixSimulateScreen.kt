package com.ghostrun.app.ui.miuix

import com.ghostrun.app.ui.map.TrackMapView

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PrecheckSeverity
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import com.ghostrun.core.sim.SimulationPrecheck
import com.ghostrun.core.sim.SimulationPrecheckReport
import com.ghostrun.app.ui.scope.rememberScopeProcessActions
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import androidx.compose.foundation.clickable
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import androidx.compose.foundation.layout.heightIn
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding

/**
 * Miuix 版模拟页：全屏高德地图 + 悬浮控件。
 *
 * - 顶部悬浮：返回 + 路径名 + 状态（运行中/已暂停/未启动） + 卫星底图切换
 * - 底部悬浮：5 项实时状态 + 实时速度变化曲线 + 干净透明 Tab + 滑条 + 暂停/继续/启动按钮
 * - 退出模拟界面即自动停止模拟；启动前执行 [SimulationPrecheck] 联合检查。
 */
@Composable
internal fun MiuixSimulateScreen(
    track: Track,
    config: SimulationConfig,
    running: Boolean,
    paused: Boolean,
    distanceMeters: Double,
    stepCount: Long,
    cadenceSpm: Double,
    loopIndex: Int,
    heartRateBpm: Int,
    speedHistory: List<Double>,
    satelliteMap: Boolean,
    mockPermission: Boolean,
    currentLocation: GeoPoint? = null,
    onBack: () -> Unit,
    onToggleSatelliteMap: () -> Unit,
    onConfigChange: (SimulationConfig) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRequestMockPermission: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var exactParam by remember { mutableStateOf<MiuixSimParam?>(null) }
    val tabs = listOf("速度", "步频", "步幅", "联动")
    // 预检查结果与「弹窗是否可见」拆成两个状态：
    // - precheckReport 在组合期直接读（下面的 `precheckReport?.let`），点击写入会立刻触发重组；
    //   之前用 `lastReport` + SideEffect 中转，组合期没有任何 observer，点击后不会重组，
    //   表现就是「点开始模拟没反应」，要等拖动滑条等无关状态变化才补弹（实机反馈）。
    // - precheckVisible 单独控制 show，让 GlassDialog 退场动画还能播完。
    var precheckReport by remember { mutableStateOf<SimulationPrecheckReport?>(null) }
    var precheckVisible by remember { mutableStateOf(false) }
    // 作用域进程动作（issue #33）：模拟跑起来后，一键把目标 App 拉起来。
    val scopeActions = rememberScopeProcessActions()
    // 镜头是否跟随当前模拟点；用户一拖地图就自动停跟随，避免和用户抢镜头。
    var followLocation by remember { mutableStateOf(true) }
    // 底部面板实测高度：地图提示条贴它上方，面板再高也不会把提示压住。
    var mapPanelHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    // 模拟页不能用「整页 layerBackdrop」直接采 WebView：HyperOS 4 + WebView 160 会在
    // HWUI 的 WebView Overlay(Vulkan) 绘制路径里触发 SIGTRAP。这里改成给玻璃面板一个
    // **独立的 Compose 背景层**（地图同色系的纵向渐变），只采这一层，不采 WebView，
    // 既保住面板的 24px 模糊+噪点材质，也不会把地图的 Vulkan 图层带进采样链。
    val mapGlassBackdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop()
    } else {
        null
    }

    val context = LocalContext.current

    fun handleStartClick() {
        val report = SimulationPrecheck.inspect(
            track,
            config,
            envSpoofMode = com.ghostrun.app.data.SettingsStore(context).envSpoofMode,
        )
        if (report.isClean) {
            onStart()
        } else {
            precheckReport = report
            precheckVisible = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // 页面自己处理系统栏：外层不再统一加 padding，内容才能穿透到底栏下面。
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val bottomPanelMaxHeight = (maxHeight - 140.dp).coerceAtLeast(360.dp)
        // 玻璃面板的采样源：只画一层 surface 渐变，不包含 WebView。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (mapGlassBackdrop != null) Modifier.layerBackdrop(mapGlassBackdrop) else Modifier)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MiuixTheme.colorScheme.surface,
                            MiuixTheme.colorScheme.surfaceContainerHigh,
                        ),
                    ),
                ),
        )
        TrackMapView(
            track = track,
            currentLocation = currentLocation,
            satelliteMap = satelliteMap,
            followTarget = if (followLocation) currentLocation else null,
            onUserInteract = { followLocation = false },
            bottomPanelHeight = mapPanelHeight,
            modifier = Modifier.fillMaxSize(),
        )

        // 顶栏与路线编辑页共用一套 A3 面板：返回键、标题/状态、底图切换同卡。
        // 下面垫 OS4 渐变遮罩，地图全屏时顶栏不会直接压在等高线上。
        MiuixMapTopScrim(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .height(180.dp),
        )
        MiuixGlassPanel(
            backdrop = mapGlassBackdrop,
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
                // 标题行只放返回键与标题：底图 / 跟随两个胶囊挪到第二行，
                // 否则挤在一行里会被压成 50dp 左右的小胶囊（实机反馈「右上角按钮太小」）。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiuixCircularBackButton(onClick = onBack)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "路线模拟",
                            color = MiuixTheme.colorScheme.onBackground,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        val (statusText, statusColor) = when {
                            running -> "运行中" to miuixGlassAccent()
                            paused -> "已暂停" to GhostStatusColors.warning
                            else -> "未启动" to miuixGlassSecondary()
                        }
                        Text(
                            text = track.name.ifBlank { "未命名路线" } + " · " + statusText,
                            color = statusColor,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
                // 第二行：底图 / 跟随两个胶囊，**右对齐**，与路线编辑页第二行的
                // 「搜索框占满 + 胶囊收在右端」同一版式（实机反馈「模拟页按钮位置奇怪」）。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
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

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                // 底部面板在小屏/横屏下可能超出可用高度，按屏幕剩余空间限制最大高度并允许内部滚动，
                // 正常竖屏下可完整展示 Slider 与开始按钮，横屏/极小屏下仍保留顶部地图可视区。
                .heightIn(max = bottomPanelMaxHeight)
                .onSizeChanged { mapPanelHeight = with(density) { it.height.toDp() } }
                .miuixScrollEndHaptic()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiuixGlassPanel(
                backdrop = mapGlassBackdrop,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val distText = if (distanceMeters >= 1000.0) {
                            String.format(Locale.US, "%.2f km", distanceMeters / 1000.0)
                        } else {
                            String.format(Locale.US, "%.0f m", distanceMeters)
                        }
                        val cadenceText = if ((running || paused) && cadenceSpm > 0.0) {
                            String.format(Locale.US, "%.0f", cadenceSpm)
                        } else {
                            "--"
                        }
                        val hrText = if (running && heartRateBpm > 0) {
                            heartRateBpm.toString()
                        } else {
                            "--"
                        }
                        val loopText = if (config.loopCount >= Int.MAX_VALUE / 2) {
                            "${loopIndex}/∞"
                        } else {
                            "${loopIndex}/${config.loopCount}"
                        }
                        FloatingStat("里程", distText, Modifier.weight(1f))
                        FloatingStat("步数", stepCount.toString(), Modifier.weight(1f))
                        FloatingStat("步频", cadenceText, Modifier.weight(1f))
                        FloatingStat("心率", hrText, Modifier.weight(1f))
                        FloatingStat("圈数", loopText, Modifier.weight(1f))
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.6.dp)
                            .background(MiuixTheme.colorScheme.onBackground.copy(alpha = 0.08f)),
                    )

                    SpeedCurveStrip(
                        speedHistory = speedHistory,
                        targetSpeedMps = config.targetSpeedMps,
                        sliderMaxSpeedMps = if (config.hasMaxSpeed()) {
                            config.maxSpeedMps
                        } else {
                            SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS
                        },
                        running = running,
                        paused = paused,
                    )
                }
            }

            MiuixGlassPanel(
                backdrop = mapGlassBackdrop,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassTabRow(
                        tabs = tabs,
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                        backdrop = mapGlassBackdrop,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    exactParam?.let { param ->
                        val title = when (param) {
                            MiuixSimParam.SPEED -> "速度"
                            MiuixSimParam.CADENCE -> "步频"
                            MiuixSimParam.STRIDE -> "步幅"
                        }
                        val label = when (param) {
                            MiuixSimParam.SPEED -> "m/s（0.5–12）"
                            MiuixSimParam.CADENCE -> "步/分（60–200）"
                            MiuixSimParam.STRIDE -> "米（0.5–1.5）"
                        }
                        val initial = when (param) {
                            MiuixSimParam.SPEED -> String.format(Locale.US, "%.2f", config.targetSpeedMps)
                            MiuixSimParam.CADENCE -> String.format(Locale.US, "%.0f", config.baseCadenceSpm)
                            MiuixSimParam.STRIDE -> String.format(Locale.US, "%.2f", config.strideMeters)
                        }
                        MiuixInputDialog(
                            show = true,
                            title = "精确输入$title",
                            label = label,
                            initialValue = initial,
                            confirmText = "应用",
                            onDismissRequest = { exactParam = null },
                            onConfirm = { text ->
                                val v = text.trim().toDoubleOrNull()
                                if (v != null) {
                                    when (param) {
                                        MiuixSimParam.SPEED -> if (v in 0.5..12.0) {
                                            onConfigChange(
                                                config.copy(
                                                    pacingMode = PacingMode.SPEED,
                                                    targetSpeedMps = v,
                                                    baseCadenceSpm = config.cadenceForSpeed(v),
                                                ),
                                            )
                                        }
                                        MiuixSimParam.CADENCE -> if (v in 60.0..200.0) {
                                            onConfigChange(
                                                config.copy(
                                                    pacingMode = PacingMode.CADENCE,
                                                    baseCadenceSpm = v,
                                                    targetSpeedMps = config.speedForCadence(v),
                                                ),
                                            )
                                        }
                                        MiuixSimParam.STRIDE -> if (v in 0.5..1.5) {
                                            onConfigChange(
                                                config.copy(
                                                    strideMeters = v,
                                                    targetSpeedMps = config.baseCadenceSpm / 60.0 * v,
                                                ),
                                            )
                                        }
                                    }
                                }
                                exactParam = null
                            },
                        )
                    }

                    when (selectedTab) {
                        0 -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiuixSpeedPresets { speed ->
                                onConfigChange(
                                    config.copy(
                                        pacingMode = PacingMode.SPEED,
                                        targetSpeedMps = speed,
                                        baseCadenceSpm = config.cadenceForSpeed(speed),
                                    ),
                                )
                            }
                            FloatingParam(
                                title = "速度",
                                valueText = String.format(Locale.US, "%.2f m/s", config.targetSpeedMps),
                                fraction = config.sliderFromSpeed(config.targetSpeedMps),
                                onValueClick = { exactParam = MiuixSimParam.SPEED },
                                onReset = {
                                    onConfigChange(
                                        config.copy(
                                            pacingMode = PacingMode.SPEED,
                                            targetSpeedMps = MIUIX_DEFAULT_SPEED_MPS,
                                            baseCadenceSpm = config.cadenceForSpeed(MIUIX_DEFAULT_SPEED_MPS),
                                        ),
                                    )
                                },
                            ) { fraction ->
                                val newSpeed = config.speedFromSlider(fraction)
                                val newCadence = config.cadenceForSpeed(newSpeed)
                                onConfigChange(
                                    config.copy(
                                        pacingMode = PacingMode.SPEED,
                                        targetSpeedMps = newSpeed,
                                        baseCadenceSpm = newCadence,
                                    ),
                                )
                            }
                        }
                        1 -> FloatingParam(
                            title = "步频",
                            valueText = String.format(Locale.US, "%.0f 步/分", config.baseCadenceSpm),
                            // 与设置页同一套取值范围（60~200）：原来这里写死 120~200，
                            // 设置页存下来的低步频在模拟页会被钳成 0 且一拖就跳到 120 以上。
                            fraction = SettingsMath.cadenceFraction(config.baseCadenceSpm),
                            onValueClick = { exactParam = MiuixSimParam.CADENCE },
                            onReset = {
                                onConfigChange(
                                    config.copy(
                                        pacingMode = PacingMode.CADENCE,
                                        baseCadenceSpm = MIUIX_DEFAULT_CADENCE_SPM,
                                        targetSpeedMps = config.speedForCadence(MIUIX_DEFAULT_CADENCE_SPM),
                                    ),
                                )
                            },
                        ) { fraction ->
                            val newCadence = SettingsMath.cadenceFromFraction(fraction)
                            val newSpeed = config.speedForCadence(newCadence)
                            onConfigChange(
                                config.copy(
                                    pacingMode = PacingMode.CADENCE,
                                    baseCadenceSpm = newCadence,
                                    targetSpeedMps = newSpeed,
                                ),
                            )
                        }
                        2 -> FloatingParam(
                            title = "步幅",
                            valueText = String.format(Locale.US, "%.2f m", config.strideMeters),
                            fraction = ((config.strideMeters - 0.5) / 1.0).coerceIn(0.0, 1.0),
                            onValueClick = { exactParam = MiuixSimParam.STRIDE },
                            onReset = {
                                onConfigChange(
                                    config.copy(
                                        strideMeters = MIUIX_DEFAULT_STRIDE_M,
                                        targetSpeedMps = config.baseCadenceSpm / 60.0 * MIUIX_DEFAULT_STRIDE_M,
                                    ),
                                )
                            },
                        ) { fraction ->
                            val newStride = 0.5 + 1.0 * fraction
                            val newSpeed = config.baseCadenceSpm / 60.0 * newStride
                            onConfigChange(
                                config.copy(
                                    strideMeters = newStride,
                                    targetSpeedMps = newSpeed,
                                ),
                            )
                        }
                        else -> Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "真实跑步联动",
                                    color = MiuixTheme.colorScheme.onBackground,
                                )
                                Switch(
                                    checked = config.pacingMode == PacingMode.LINKED,
                                    onCheckedChange = { on ->
                                        onConfigChange(
                                            config.copy(
                                                pacingMode = if (on) PacingMode.LINKED else PacingMode.CADENCE,
                                            ),
                                        )
                                    },
                                )
                            }

                            if (config.pacingMode == PacingMode.LINKED) {
                                FloatingParam(
                                    title = "联动比例",
                                    valueText = String.format(Locale.US, "%.2fx", config.linkRatio),
                                    fraction = ((config.linkRatio - 0.5) / 2.5).coerceIn(0.0, 1.0),
                                ) { f ->
                                    val r = 0.5 + 2.5 * f
                                    val stepped = (Math.round(r * 10.0) / 10.0).coerceIn(0.5, 3.0)
                                    onConfigChange(config.copy(linkRatio = stepped))
                                }
                                FloatingParam(
                                    title = "空闲停跑阈值",
                                    valueText = String.format(Locale.US, "%.0f s", config.linkIdleTimeoutSec),
                                    fraction = ((config.linkIdleTimeoutSec - 1.0) / 9.0).coerceIn(0.0, 1.0),
                                ) { f ->
                                    val s = 1.0 + 9.0 * f
                                    val stepped = Math.round(s).toDouble().coerceIn(1.0, 10.0)
                                    onConfigChange(config.copy(linkIdleTimeoutSec = stepped))
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "传感器不可用时回退固定配速",
                                        color = MiuixTheme.colorScheme.onBackground,
                                    )
                                    Switch(
                                        checked = config.linkFallbackToConfig,
                                        onCheckedChange = { on ->
                                            onConfigChange(config.copy(linkFallbackToConfig = on))
                                        },
                                    )
                                }

                                Text(
                                    text = String.format(Locale.US, "真实步频 %.0f 步/分", cadenceSpm),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontSize = 12.sp,
                                )
                                if (running && cadenceSpm <= 0.0) {
                                    Text(
                                        text = "未检测到步频：请授予‘身体活动’权限并确认设备有计步传感器",
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        fontSize = 11.sp,
                                    )
                                }
                            } else {
                                Text(
                                    text = "开启后按手机真实步频驱动虚拟跑步；需授予‘身体活动’权限。",
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }

            if (!mockPermission) {
                MiuixOs4Button(
                    text = "模拟位置未授权 · 去授权",
                    onClick = onRequestMockPermission,
                    modifier = Modifier.fillMaxWidth(),
                    onMap = true,
                )
            }

            // 模拟跑起来后再提供「打开目标应用」：这时目标进程一启动就能读到模拟位置。
            // 未启动时打开只会看到真实定位，反而让人以为模拟没生效，所以只在运行/暂停时显示。
            if ((running || paused) && scopeActions.primary != null) {
                MiuixOs4Button(
                    text = if (scopeActions.busy) "正在打开…" else "打开目标应用",
                    onClick = scopeActions.launchPrimary,
                    enabled = !scopeActions.busy,
                    modifier = Modifier.fillMaxWidth(),
                    onMap = true,
                )
            }

            when {
                running -> {
                    // 暂停与停止同一行：停止是「结束这次模拟」，夹在暂停下面单独一行
                    // 会让人以为是二级操作，也把小屏的地图可视区顶掉（实机反馈）。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiuixOs4Button(
                            text = "暂停模拟",
                            onClick = onPause,
                            modifier = Modifier.weight(1f),
                            onMap = true,
                        )
                        MiuixOs4Button(
                            text = "停止模拟",
                            onClick = onStop,
                            modifier = Modifier.weight(1f),
                            onMap = true,
                        )
                    }
                }
                paused -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiuixOs4Button(
                            text = "继续模拟",
                            onClick = onResume,
                            enabled = mockPermission,
                            modifier = Modifier.weight(1f),
                            role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                            onMap = true,
                        )
                        MiuixOs4Button(
                            text = "停止模拟",
                            onClick = onStop,
                            modifier = Modifier.weight(1f),
                            onMap = true,
                        )
                    }
                }
                else -> {
                    MiuixOs4Button(
                        text = "开始模拟",
                        onClick = ::handleStartClick,
                        enabled = mockPermission,
                        modifier = Modifier.fillMaxWidth(),
                        role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                        onMap = true,
                    )
                }
            }
        }
    }

    // 组合期直接读 precheckReport：点击写入后本帧就会重组成弹窗。
    // 弹窗在关闭动画播完后（onDismissFinished）再把 report 清掉，保留完整的 GlassDialog 退场。
    precheckReport?.let { report ->
        PrecheckDialog(
            show = precheckVisible,
            report = report,
            onDismiss = { precheckVisible = false },
            onDismissFinished = { precheckReport = null },
            onConfirmLaunch = {
                precheckVisible = false
                onStart()
            },
        )
    }
}

@Composable
private fun SpeedCurveStrip(
    speedHistory: List<Double>,
    targetSpeedMps: Double,
    sliderMaxSpeedMps: Double,
    running: Boolean,
    paused: Boolean,
) {
    val primaryColor = MiuixTheme.colorScheme.primary
    val guideColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.22f)
    val latestSpeed = speedHistory.lastOrNull()
    val rightSummary = when {
        running && latestSpeed != null ->
            String.format(Locale.US, "%.2f m/s · %.1f km/h", latestSpeed, latestSpeed * 3.6)
        paused && latestSpeed != null ->
            String.format(Locale.US, "已暂停 (%.2f m/s)", latestSpeed)
        else ->
            String.format(Locale.US, "目标 %.2f m/s", targetSpeedMps)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "速度变化曲线",
                color = miuixGlassSecondary(),
                fontSize = 12.sp,
            )
            Text(
                text = rightSummary,
                color = if (running) miuixGlassAccent() else miuixGlassSecondary(),
                fontSize = 12.sp,
                fontWeight = if (running) FontWeight.SemiBold else FontWeight.Medium,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val topPad = 4.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val plotH = (h - topPad - bottomPad).coerceAtLeast(1f)

                val histMin = speedHistory.minOrNull() ?: targetSpeedMps
                val histMax = speedHistory.maxOrNull() ?: targetSpeedMps
                val minY = minOf(0.0, histMin * 0.8)
                val maxY = maxOf(
                    sliderMaxSpeedMps.coerceAtMost(targetSpeedMps * 1.5 + 0.8),
                    histMax * 1.15,
                    targetSpeedMps * 1.25,
                    1.0,
                )
                val rangeY = (maxY - minY).coerceAtLeast(0.5)

                fun yFor(v: Double): Float {
                    val norm = ((v - minY) / rangeY).toFloat().coerceIn(0f, 1f)
                    return topPad + plotH * (1f - norm)
                }

                // 目标速度虚线基线
                val targetY = yFor(targetSpeedMps)
                drawLine(
                    color = guideColor,
                    start = Offset(0f, targetY),
                    end = Offset(w, targetY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                )

                if (speedHistory.isNotEmpty()) {
                    val points = if (speedHistory.size == 1) {
                        val y = yFor(speedHistory.first())
                        listOf(Offset(0f, y), Offset(w, y))
                    } else {
                        val stepX = w / (speedHistory.size - 1).toFloat()
                        speedHistory.mapIndexed { idx, v ->
                            Offset(idx * stepX, yFor(v))
                        }
                    }

                    val linePath = Path().apply {
                        moveTo(points.first().x, points.first().y)
                        for (i in 1 until points.size) {
                            val prev = points[i - 1]
                            val cur = points[i]
                            val midX = (prev.x + cur.x) / 2f
                            cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
                        }
                    }

                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(points.last().x, h)
                        lineTo(points.first().x, h)
                        close()
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                            startY = topPad,
                            endY = h,
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = primaryColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                    val endPt = points.last()
                    drawCircle(
                        color = primaryColor,
                        radius = 3.5.dp.toPx(),
                        center = endPt,
                    )
                }
            }

            if (speedHistory.isEmpty()) {
                Text(
                    text = "开始模拟后实时绘制速度曲线",
                    color = miuixGlassSecondary(),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun PrecheckDialog(
    show: Boolean,
    report: SimulationPrecheckReport,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit = {},
    onConfirmLaunch: () -> Unit,
) {
    GlassDialog(
        show = show,
        title = if (report.hasBlockingErrors) "无法启动模拟" else "模拟前检查提醒",
        summary = "路线点数 ${report.trackReport.pointCount} · 总长 " +
            String.format(Locale.US, "%.1f", report.trackReport.lengthMeters) + " m",
        // 页面内弹窗不能复用页面 layerBackdrop，避免玻璃自采样导致 RenderThread 栈溢出。
        backdrop = null,
        onDismissFinished = onDismissFinished,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .miuixScrollEndHaptic()
                    .verticalScroll(rememberScrollState()),
            ) {
                report.issues.forEach { issue ->
                    val dotColor = if (issue.severity == PrecheckSeverity.ERROR) {
                        MiuixTheme.colorScheme.error
                    } else {
                        GhostStatusColors.warning
                    }
                    BasicComponent(
                        title = issue.title,
                        summary = issue.detail,
                        startAction = {
                            Box(
                                modifier = Modifier.size(20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                            }
                        },
                    )
                }
            }
            if (report.hasBlockingErrors) {
                MiuixDialogActions(
                    dismissText = null,
                    confirmText = "返回调整",
                    onDismiss = onDismiss,
                    onConfirm = onDismiss,
                )
            } else {
                MiuixDialogActions(
                    dismissText = "返回调整",
                    confirmText = "仍要启动",
                    onDismiss = onDismiss,
                    onConfirm = onConfirmLaunch,
                )
            }
        }
    }
}

@Composable
private fun FloatingStat(label: String, value: String, modifier: Modifier = Modifier) {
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
private fun FloatingParam(
    title: String,
    valueText: String,
    fraction: Double,
    onValueClick: (() -> Unit)? = null,
    onReset: (() -> Unit)? = null,
    onFractionChange: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, color = MiuixTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
            if (onReset != null) {
                Text(
                    text = "恢复默认",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable(onClick = onReset)
                        .padding(horizontal = 6.dp),
                )
            }
            Text(
                text = valueText,
                color = miuixGlassAccent(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = if (onValueClick != null) {
                    Modifier.clickable(onClick = onValueClick)
                } else {
                    Modifier
                },
            )
        }
        Slider(
            value = fraction.toFloat().coerceIn(0f, 1f),
            onValueChange = { onFractionChange(it.toDouble()) },
        )
    }
}

/** 速度页的常用配速胶囊。 */
@Composable
private fun MiuixSpeedPresets(onPick: (Double) -> Unit) {
    // 三枚胶囊按内容宽度排布，不再等分：360dp 设备等分后每枚只有约 100dp，
    // 「轻松跑 6'00"」实际需要约 120dp，会被硬裁成「轻松跑 6'0」（实机反馈）。
    // FlowRow + 6dp 间距：宽屏时三枚并排（左侧留白），窄屏 / 大字号放不下自动换行。
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            "慢走" to 1.2,
            "轻松跑 6'00\"" to 2.78,
            "体测 4'30\"" to 3.70,
        ).forEach { (label, speed) ->
            MiuixOs4Pill(
                text = label,
                onClick = { onPick(speed) },
                active = false,
                minWidth = 0.dp,
                contentColor = MiuixTheme.colorScheme.onBackground,
            )
        }
    }
}

private enum class MiuixSimParam { SPEED, CADENCE, STRIDE }

private const val MIUIX_DEFAULT_SPEED_MPS = 2.8
private const val MIUIX_DEFAULT_CADENCE_SPM = 172.0
private const val MIUIX_DEFAULT_STRIDE_M = 0.85
