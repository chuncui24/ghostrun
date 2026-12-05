package com.ghostrun.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.SimulationConfig

/**
 * 设置页：速度/步频、步频区间、圈数与最大速度、GNSS 参数。
 *
 * 硬约束（HANDOFF round3 第 1 节第 2 条）：
 * **步频是第一性变量**，v = cadence/60 × stride。
 * 速度滑条用 SimulationConfig.speedFromSlider / sliderFromSpeed
 * （非线性 1.6 次幂，低速段分辨率高），不要自己写线性映射。
 *
 * 持久化：所有改动立刻写进 SettingsStore（SharedPreferences），
 * Service 重启读同一份 key。
 */
@Composable
fun SettingsPanel(
    config: SimulationConfig,
    onConfigChange: (SimulationConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = "配速", style = MaterialTheme.typography.titleMedium)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChipLike(
                selected = config.pacingMode == PacingMode.CADENCE,
                label = "步频优先",
                onClick = {
                    onConfigChange(config.copy(pacingMode = PacingMode.CADENCE))
                },
            )
            FilterChipLike(
                selected = config.pacingMode == PacingMode.SPEED,
                label = "速度优先",
                onClick = {
                    onConfigChange(config.copy(pacingMode = PacingMode.SPEED))
                },
            )
        }

        SliderRow(
            label = "速度",
            valueText = String.format("%.2f m/s  (%.1f km/h)",
                config.targetSpeedMps, config.targetSpeedMps * 3.6),
            fraction = config.sliderFromSpeed(config.targetSpeedMps),
            onFractionChange = { f ->
                onConfigChange(config.copy(targetSpeedMps = config.speedFromSlider(f)))
            },
        )

        SliderRow(
            label = "步频",
            valueText = String.format("%.0f 步/分", config.baseCadenceSpm),
            fraction = ((config.baseCadenceSpm - MIN_CADENCE) / (MAX_CADENCE - MIN_CADENCE))
                .coerceIn(0.0, 1.0),
            onFractionChange = { f ->
                val cadence = MIN_CADENCE + (MAX_CADENCE - MIN_CADENCE) * f
                onConfigChange(config.copy(baseCadenceSpm = cadence))
            },
        )

        SliderRow(
            label = "步幅",
            valueText = String.format("%.2f m", config.strideMeters),
            fraction = ((config.strideMeters - MIN_STRIDE) / (MAX_STRIDE - MIN_STRIDE))
                .coerceIn(0.0, 1.0),
            onFractionChange = { f ->
                val stride = MIN_STRIDE + (MAX_STRIDE - MIN_STRIDE) * f
                onConfigChange(config.copy(strideMeters = stride))
            },
        )

        Text(
            text = "推导速度 " + String.format("%.2f m/s",
                config.speedForCadence(config.baseCadenceSpm)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(text = "圈数与限速", style = MaterialTheme.typography.titleMedium)

        SliderRow(
            label = "圈数",
            valueText = config.loopCount.toString(),
            fraction = ((config.loopCount - 1) / (MAX_LOOPS - 1).toDouble()).coerceIn(0.0, 1.0),
            onFractionChange = { f ->
                val loops = (1 + f * (MAX_LOOPS - 1)).toInt().coerceIn(1, MAX_LOOPS)
                onConfigChange(config.copy(loopCount = loops))
            },
        )

        SliderRow(
            label = "最大速度",
            valueText = if (config.maxSpeedMps <= 0.0) "不限" else
                String.format("%.1f m/s", config.maxSpeedMps),
            fraction = ((config.maxSpeedMps - MIN_MAX_SPEED) / (MAX_MAX_SPEED - MIN_MAX_SPEED))
                .coerceIn(0.0, 1.0),
            onFractionChange = { f ->
                val maxSpeed = MIN_MAX_SPEED + (MAX_MAX_SPEED - MIN_MAX_SPEED) * f
                onConfigChange(config.copy(maxSpeedMps = maxSpeed))
            },
        )

        Text(text = "GNSS 参数", style = MaterialTheme.typography.titleMedium)

        SliderRow(
            label = "卫星数抖动",
            valueText = String.format("%.2f", config.gnssSatelliteJitterRatio),
            fraction = config.gnssSatelliteJitterRatio.coerceIn(0.0, 1.0),
            onFractionChange = { f ->
                onConfigChange(config.copy(gnssSatelliteJitterRatio = f))
            },
        )

        SliderRow(
            label = "路径抖动",
            valueText = String.format("%.1f m", config.pathJitterMeters),
            fraction = (config.pathJitterMeters / MAX_PATH_JITTER).coerceIn(0.0, 1.0),
            onFractionChange = { f ->
                onConfigChange(config.copy(pathJitterMeters = f * MAX_PATH_JITTER))
            },
        )

        SliderRow(
            label = "海拔抖动",
            valueText = String.format("%.1f m", config.altitudeJitterMeters),
            fraction = (config.altitudeJitterMeters / MAX_ALT_JITTER).coerceIn(0.0, 1.0),
            onFractionChange = { f ->
                onConfigChange(config.copy(altitudeJitterMeters = f * MAX_ALT_JITTER))
            },
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    fraction: Double,
    onFractionChange: (Double) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = fraction.toFloat(),
            onValueChange = { onFractionChange(it.toDouble()) },
        )
    }
}

@Composable
private fun FilterChipLike(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

private const val MIN_CADENCE = 120.0
private const val MAX_CADENCE = 200.0
private const val MIN_STRIDE = 0.5
private const val MAX_STRIDE = 1.5
private const val MAX_LOOPS = 20
private const val MIN_MAX_SPEED = 0.5
private const val MAX_MAX_SPEED = 12.0
private const val MAX_PATH_JITTER = 3.0
private const val MAX_ALT_JITTER = 2.0
