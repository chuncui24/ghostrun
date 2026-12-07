package com.ghostrun.app.ui.coui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.miuix.AMapTrackView
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.SimulationConfig
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路线模拟页：与编辑页同一套「顶部卡 + 底部卡」，但数据区是 ColorOS 的
 * 五格统计 + 细线速度曲线 + 胶囊分段 + COUI 滑条。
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
    val tabs = listOf("速度", "步频", "步幅", "联动")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        AMapTrackView(
            track = track,
            currentLocation = currentLocation,
            satelliteMap = satelliteMap,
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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "路线模拟",
                        style = CouiType.hero.copy(fontSize = 20.sp, lineHeight = 26.sp),
                        color = CouiTheme.colorScheme.onSurface,
                    )
                    val statusText = when {
                        running -> "运行中"
                        paused -> "已暂停"
                        else -> "未启动"
                    }
                    Text(
                        text = track.name.ifBlank { "未命名路线" } + " · " + statusText,
                        style = CouiType.caption,
                        color = when {
                            running -> CouiStatus.success
                            paused -> CouiStatus.warning
                            else -> CouiTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
                CouiChip(
                    text = if (satelliteMap) "卫星" else "标准",
                    active = satelliteMap,
                    onClick = onToggleSatelliteMap,
                )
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

            CouiDivider()

            CouiSpeedCurve(
                speedHistory = speedHistory,
                targetSpeedMps = config.targetSpeedMps,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tabs.forEachIndexed { index, label ->
                    CouiChip(
                        text = label,
                        active = selectedTab == index,
                        onClick = { selectedTab = index },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            when (selectedTab) {
                0 -> CouiParamSlider(
                    title = "速度",
                    valueText = String.format(Locale.US, "%.2f m/s", config.targetSpeedMps),
                    fraction = config.sliderFromSpeed(config.targetSpeedMps),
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
                1 -> CouiParamSlider(
                    title = "步频",
                    valueText = String.format(Locale.US, "%.0f 步/分", config.baseCadenceSpm),
                    fraction = ((config.baseCadenceSpm - 120.0) / 80.0).coerceIn(0.0, 1.0),
                ) { fraction ->
                    val newCadence = 120.0 + 80.0 * fraction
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
                        Text(
                            text = "真实跑步联动",
                            style = CouiType.itemTitle,
                            color = CouiTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "按手机真实步频驱动虚拟跑步；需授予「身体活动」权限。",
                            style = CouiType.caption,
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
                    Text(
                        text = "模拟位置未授权",
                        style = CouiType.caption,
                        color = CouiStatus.error,
                        modifier = Modifier.weight(1f),
                    )
                    CouiTextButton(text = "去授权", onClick = onRequestMockPermission)
                }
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
                            else -> onStart()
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
}

@Composable
private fun CouiStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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

@Composable
private fun CouiParamSlider(
    title: String,
    valueText: String,
    fraction: Double,
    onFractionChange: (Double) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = CouiType.itemTitle,
                color = CouiTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = CouiType.value,
                color = CouiTheme.colorScheme.accent,
            )
        }
        Slider(
            value = fraction.toFloat().coerceIn(0f, 1f),
            onValueChange = { onFractionChange(it.toDouble()) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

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
