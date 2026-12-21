package com.ghostrun.app.ui.coui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ghostrun.app.ui.map.TrackMapView
import com.ghostrun.app.ui.scope.rememberScopeProcessActions
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PrecheckSeverity
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import com.ghostrun.core.sim.SimulationPrecheck
import com.ghostrun.core.sim.SimulationPrecheckReport
import com.itos.coui.layout.Divider
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路线模拟页：与编辑页同一套浮层语言。
 *
 * - 顶部：官方 `CouiMapTopBar`（返回 / 路线与运行状态 / 地图样式）；
 * - 底部：COUI 卡片里放五格统计、速度曲线、官方 `SegmentedControl`、官方 `Slider`；
 * - 开始/暂停/停止是 COUI 胶囊按钮，参数区随分段切换，不再自绘药丸 Chip。
 */
@Composable
internal fun CouiRouteSimulateScreen(
    track: Track,
    config: SimulationConfig,
    running: Boolean,
    paused: Boolean = false,
    distanceMeters: Double,
    stepCount: Long,
    cadenceSpm: Double,
    loopIndex: Int,
    heartRateBpm: Int = 0,
    speedHistory: List<Double> = emptyList(),
    satelliteMap: Boolean = false,
    currentLocation: GeoPoint? = null,
    mockPermission: Boolean,
    onBack: () -> Unit,
    onToggleSatelliteMap: () -> Unit = {},
    onConfigChange: (SimulationConfig) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onStop: () -> Unit,
    onRequestMockPermission: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var exactParam by remember { mutableStateOf<CouiSimParam?>(null) }
    var followLocation by remember { mutableStateOf(true) }
    var precheckReport by remember { mutableStateOf<SimulationPrecheckReport?>(null) }
    var precheckVisible by remember { mutableStateOf(false) }
    // 底部参数面板实测高度：地图提示条贴它上方，模拟页面板更高也不会被盖住。
    var mapPanelHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val tabs = listOf("速度", "步频", "步幅", "联动")
    val scopeActions = rememberScopeProcessActions()

    val context = LocalContext.current

    fun requestStart() {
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        TrackMapView(
            track = track,
            currentLocation = currentLocation,
            satelliteMap = satelliteMap,
            followTarget = if (followLocation) currentLocation else null,
            onUserInteract = { followLocation = false },
            bottomPanelHeight = mapPanelHeight,
            modifier = Modifier.fillMaxSize(),
        )

        CouiMapTopBar(
            title = "路线模拟",
            subtitle = track.name.ifBlank { "未命名路线" } + " · " + when {
                running -> "运行中"
                paused -> "已暂停"
                else -> "未启动"
            },
            subtitleColor = when {
                running -> CouiStatus.success
                paused -> CouiStatus.warning
                else -> CouiTheme.colorScheme.onSurfaceVariant
            },
            onBack = onBack,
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
                val hrText = if (running && heartRateBpm > 0) heartRateBpm.toString() else "--"
                val loopText = if (config.loopCount >= Int.MAX_VALUE / 2) {
                    "$loopIndex/∞"
                } else {
                    "$loopIndex/${config.loopCount}"
                }
                CouiStatCell("里程", distText, Modifier.weight(1f))
                CouiStatCell("步数", stepCount.toString(), Modifier.weight(1f))
                CouiStatCell("步频", cadenceText, Modifier.weight(1f))
                CouiStatCell("心率", hrText, Modifier.weight(1f))
                CouiStatCell("圈数", loopText, Modifier.weight(1f))
            }

            Divider()
            CouiSpeedCurve(
                speedHistory = speedHistory,
                targetSpeedMps = config.targetSpeedMps,
            )

            CouiSegmentedControl(
                modifier = Modifier.fillMaxWidth(),
                labels = tabs,
                selectedIndex = selectedTab,
                onSelected = { selectedTab = it },
            )

            exactParam?.let { param ->
                val title = when (param) {
                    CouiSimParam.SPEED -> "速度"
                    CouiSimParam.CADENCE -> "步频"
                    CouiSimParam.STRIDE -> "步幅"
                }
                val placeholder = when (param) {
                    CouiSimParam.SPEED -> "m/s（0.5–12）"
                    CouiSimParam.CADENCE -> "步/分（60–200）"
                    CouiSimParam.STRIDE -> "米（0.5–1.5）"
                }
                val initial = when (param) {
                    CouiSimParam.SPEED -> String.format(Locale.US, "%.2f", config.targetSpeedMps)
                    CouiSimParam.CADENCE -> String.format(Locale.US, "%.0f", config.baseCadenceSpm)
                    CouiSimParam.STRIDE -> String.format(Locale.US, "%.2f", config.strideMeters)
                }
                CouiInputDialog(
                    visible = true,
                    title = "精确输入$title",
                    placeholder = placeholder,
                    initialValue = initial,
                    confirmLabel = "应用",
                    confirmEnabled = { it.trim().toDoubleOrNull() != null },
                    onConfirm = { text ->
                        val v = text.trim().toDoubleOrNull()
                        if (v != null) {
                            when (param) {
                                CouiSimParam.SPEED -> if (v in 0.5..12.0) {
                                    onConfigChange(
                                        config.copy(
                                            pacingMode = PacingMode.SPEED,
                                            targetSpeedMps = v,
                                            baseCadenceSpm = config.cadenceForSpeed(v),
                                        ),
                                    )
                                }
                                CouiSimParam.CADENCE -> if (v in 60.0..200.0) {
                                    onConfigChange(
                                        config.copy(
                                            pacingMode = PacingMode.CADENCE,
                                            baseCadenceSpm = v,
                                            targetSpeedMps = config.speedForCadence(v),
                                        ),
                                    )
                                }
                                CouiSimParam.STRIDE -> if (v in 0.5..1.5) {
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
                    onDismiss = { exactParam = null },
                )
            }

            when (selectedTab) {
                0 -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CouiSpeedPresets { speed ->
                        onConfigChange(
                            config.copy(
                                pacingMode = PacingMode.SPEED,
                                targetSpeedMps = speed,
                                baseCadenceSpm = config.cadenceForSpeed(speed),
                            ),
                        )
                    }
                    CouiParamSlider(
                        title = "速度",
                        valueText = String.format(Locale.US, "%.2f m/s", config.targetSpeedMps),
                        fraction = config.sliderFromSpeed(config.targetSpeedMps),
                        onValueClick = { exactParam = CouiSimParam.SPEED },
                        onReset = {
                            onConfigChange(
                                config.copy(
                                    pacingMode = PacingMode.SPEED,
                                    targetSpeedMps = COUI_DEFAULT_SPEED_MPS,
                                    baseCadenceSpm = config.cadenceForSpeed(COUI_DEFAULT_SPEED_MPS),
                                ),
                            )
                        },
                    ) { fraction ->
                        val newSpeed = config.speedFromSlider(fraction)
                        onConfigChange(
                            config.copy(
                                pacingMode = PacingMode.SPEED,
                                targetSpeedMps = newSpeed,
                                baseCadenceSpm = config.cadenceForSpeed(newSpeed),
                            ),
                        )
                    }
                }

                1 -> CouiParamSlider(
                    title = "步频",
                    valueText = String.format(Locale.US, "%.0f 步/分", config.baseCadenceSpm),
                    // 与设置页同一套取值范围（60~200）：原来这里写死 120~200，
                    // 设置页存下来的低步频在模拟页会被钳成 0 且一拖就跳到 120 以上。
                    fraction = SettingsMath.cadenceFraction(config.baseCadenceSpm),
                    onValueClick = { exactParam = CouiSimParam.CADENCE },
                    onReset = {
                        onConfigChange(
                            config.copy(
                                pacingMode = PacingMode.CADENCE,
                                baseCadenceSpm = COUI_DEFAULT_CADENCE_SPM,
                                targetSpeedMps = config.speedForCadence(COUI_DEFAULT_CADENCE_SPM),
                            ),
                        )
                    },
                ) { fraction ->
                    val newCadence = SettingsMath.cadenceFromFraction(fraction)
                    onConfigChange(
                        config.copy(
                            pacingMode = PacingMode.CADENCE,
                            baseCadenceSpm = newCadence,
                            targetSpeedMps = config.speedForCadence(newCadence),
                        ),
                    )
                }

                2 -> CouiParamSlider(
                    title = "步幅",
                    valueText = String.format(Locale.US, "%.2f m", config.strideMeters),
                    fraction = ((config.strideMeters - 0.5) / 1.0).coerceIn(0.0, 1.0),
                    onValueClick = { exactParam = CouiSimParam.STRIDE },
                    onReset = {
                        onConfigChange(
                            config.copy(
                                strideMeters = COUI_DEFAULT_STRIDE_M,
                                targetSpeedMps = config.baseCadenceSpm / 60.0 * COUI_DEFAULT_STRIDE_M,
                            ),
                        )
                    },
                ) { fraction ->
                    val newStride = 0.5 + 1.0 * fraction
                    onConfigChange(
                        config.copy(
                            strideMeters = newStride,
                            targetSpeedMps = config.baseCadenceSpm / 60.0 * newStride,
                        ),
                    )
                }

                else -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        CouiText(
                            text = "真实跑步联动",
                            kind = CouiTextKind.ItemTitle,
                            color = CouiTheme.colorScheme.onSurface,
                        )
                        CouiText(
                            text = "按手机真实步频驱动虚拟跑步；需授予「身体活动」权限。",
                            kind = CouiTextKind.ItemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
            }

            if (!mockPermission) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CouiText(
                        text = "模拟位置未授权",
                        kind = CouiTextKind.ItemSummary,
                        color = CouiStatus.error,
                        modifier = Modifier.weight(1f),
                    )
                    CouiTextButton(text = "去授权", onClick = onRequestMockPermission)
                }
            }

            if ((running || paused) && scopeActions.primary != null) {
                CouiSecondaryButton(
                    text = if (scopeActions.busy) "正在打开…" else "打开目标应用",
                    onClick = scopeActions.launchPrimary,
                    enabled = !scopeActions.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val primaryText = when {
                    running -> "暂停模拟"
                    paused -> "继续模拟"
                    else -> "开始模拟"
                }
                val primaryEnabled = when {
                    running -> true
                    paused -> mockPermission
                    else -> track.isUsable() && mockPermission
                }
                CouiPrimaryButton(
                    text = primaryText,
                    onClick = {
                        when {
                            running -> onPause()
                            paused -> onResume()
                            else -> requestStart()
                        }
                    },
                    enabled = primaryEnabled,
                    modifier = Modifier.weight(1f),
                )
                CouiSecondaryButton(
                    text = "停止",
                    onClick = onStop,
                    enabled = running || paused,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    precheckReport?.let { report ->
        CouiConfirmDialog(
            visible = precheckVisible,
            title = if (report.hasBlockingErrors) "无法启动模拟" else "模拟前检查提醒",
            message = buildString {
                append("路线 ")
                append(report.trackReport.pointCount)
                append(" 点 · 总长 ")
                append(String.format(Locale.US, "%.1f m", report.trackReport.lengthMeters))
                report.issues.forEach { issue ->
                    append("\n\n")
                    append(if (issue.severity == PrecheckSeverity.ERROR) "错误" else "提醒")
                    append(" · ")
                    append(issue.title)
                    append("\n")
                    append(issue.detail)
                }
            },
            confirmLabel = if (report.hasBlockingErrors) "返回调整" else "仍要启动",
            onConfirm = {
                precheckVisible = false
                if (!report.hasBlockingErrors) onStart()
            },
            onDismiss = { precheckVisible = false },
        )
    }
}

@Composable
private fun CouiStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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

@Composable
private fun CouiParamSlider(
    title: String,
    valueText: String,
    fraction: Double,
    onValueClick: (() -> Unit)? = null,
    onReset: (() -> Unit)? = null,
    onFractionChange: (Double) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (onReset != null) {
                CouiText(
                    text = "恢复默认",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable(onClick = onReset)
                        .padding(horizontal = 6.dp),
                )
            }
            CouiText(
                text = valueText,
                kind = CouiTextKind.ItemValue,
                color = CouiTheme.colorScheme.accent,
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
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 速度页的常用配速胶囊。 */
@Composable
private fun CouiSpeedPresets(onPick: (Double) -> Unit) {
    // 不按 1/3 等分：360dp 下每枚约 100dp，「轻松跑 6'00"」会被裁；
    // FlowRow 让胶囊按文字宽度排布，窄屏 / 大字号自动换行。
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
            CouiSecondaryButton(
                text = label,
                onClick = { onPick(speed) },
            )
        }
    }
}

private enum class CouiSimParam { SPEED, CADENCE, STRIDE }

private const val COUI_DEFAULT_SPEED_MPS = 2.8
private const val COUI_DEFAULT_CADENCE_SPM = 172.0
private const val COUI_DEFAULT_STRIDE_M = 0.85

/** COUI 速度曲线：细线 + 强调色渐变面积，不做 Material 的大圆点。 */
@Composable
private fun CouiSpeedCurve(
    speedHistory: List<Double>,
    targetSpeedMps: Double,
) {
    val accent = CouiTheme.colorScheme.accent
    val baselineColor = CouiTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .padding(horizontal = 2.dp),
    ) {
        if (speedHistory.isEmpty()) return@Canvas
        val maxSpeed = (speedHistory.maxOrNull() ?: 1.0).coerceAtLeast(targetSpeedMps).coerceAtLeast(0.5)
        val stepX = size.width / (speedHistory.size - 1).coerceAtLeast(1)
        val baseY = size.height - 2.dp.toPx()
        val path = Path().apply {
            speedHistory.forEachIndexed { index, speed ->
                val x = stepX * index
                val y = baseY - (speed / maxSpeed).toFloat() * (size.height - 6.dp.toPx())
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(size.width, baseY)
            lineTo(0f, baseY)
            close()
        }
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = 0.18f), Color.Transparent),
                startY = 0f,
                endY = size.height,
            ),
        )
        drawPath(
            path = path,
            color = accent.copy(alpha = 0.75f),
            style = Stroke(width = 1.5.dp.toPx()),
        )
        drawLine(
            color = baselineColor,
            start = Offset(0f, baseY),
            end = Offset(size.width, baseY),
            strokeWidth = 1.dp.toPx(),
        )
    }
}
