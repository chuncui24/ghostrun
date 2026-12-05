package com.ghostrun.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import com.ghostrun.core.sim.SimulationConfig

/**
 * 「路径」页 —— 本项目的核心页。
 *
 * 自上而下：画布 → 工具条 → 点位列表 → 轨迹处理 → 模拟参数 → 启停。
 *
 * 坐标约定（硬约束）：全链路 **WGS-84**。
 * 画布只负责把 WGS-84 投影成屏幕坐标，不做任何坐标系转换；
 * 注入时也直接用 WGS-84。GCJ-02 只在需要接高德底图时才引入。
 */
@Composable
fun RouteDrawScreen(
    track: Track,
    config: SimulationConfig,
    running: Boolean,
    distanceMeters: Double,
    stepCount: Long,
    cadenceSpm: Double,
    loopIndex: Int,
    mockPermission: Boolean,
    onTrackPointAdd: (GeoPoint) -> Unit,
    onTrackClear: () -> Unit,
    onTrackToggleLoop: (Boolean) -> Unit,
    onTrackLoadSample: (GeoPoint) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onTrackPointDelete: (Int) -> Unit,
    onConfigChange: (SimulationConfig) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRequestMockPermission: () -> Unit,
) {
    var undoStack by remember { mutableStateOf(listOf<Track>()) }
    var selectedIndex by remember { mutableStateOf(-1) }
    var processingNote by remember { mutableStateOf<String?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    undoStack = (undoStack + track).takeLast(20)
                    onTrackPointAdd(currentCenter(track))
                },
            ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = "在中心加点")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                RouteCanvas(
                    points = track.points,
                    loop = track.loop,
                    modifier = Modifier.fillMaxSize(),
                    onMapClick = { geo ->
                        undoStack = (undoStack + track).takeLast(20)
                        onTrackPointAdd(geo)
                    },
                    interactive = true,
                    selectedIndex = selectedIndex,
                )

                if (track.points.isEmpty()) {
                    Text(
                        text = "点击画布任意位置开始加点\n或点右下角 + 在中心加一个点",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(16.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            val prev = undoStack.last()
                            undoStack = undoStack.dropLast(1)
                            onTrackReplace(prev)
                        }
                    },
                    enabled = undoStack.isNotEmpty(),
                ) {
                    Text("撤销")
                }
                OutlinedButton(onClick = onTrackClear) {
                    Text("清空")
                }
                OutlinedButton(onClick = { onTrackLoadSample(currentCenter(track)) }) {
                    Text("示例跑道")
                }
                OutlinedButton(onClick = { onTrackToggleLoop(!track.loop) }) {
                    Text(if (track.loop) "闭环" else "开环")
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "点位（" + track.points.size + " 个）· 点一行选中",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (track.points.isEmpty()) {
                        Text(
                            text = "还没有点，先在画布上点两下。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    track.points.forEachIndexed { index, p ->
                        PointRow(
                            index = index,
                            lat = p.lat,
                            lng = p.lng,
                            selected = index == selectedIndex,
                            onClick = {
                                selectedIndex = if (selectedIndex == index) -1 else index
                            },
                            onDelete = {
                                undoStack = (undoStack + track).takeLast(20)
                                onTrackPointDelete(index)
                                selectedIndex = -1
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProcessButton(
                    label = "加密",
                    onClick = {
                        undoStack = (undoStack + track).takeLast(20)
                        val processed = TrackGeometry.densify(track, 5.0, keepOriginal = true)
                        onTrackReplace(processed)
                        processingNote = "加密 " + track.points.size + " → " + processed.points.size + " 点"
                    },
                )
                ProcessButton(
                    label = "圆角",
                    onClick = {
                        undoStack = (undoStack + track).takeLast(20)
                        val processed = TrackGeometry.roundCorners(track, 6.0, 45.0)
                        onTrackReplace(processed)
                        processingNote = "圆角 " + track.points.size + " → " + processed.points.size + " 点"
                    },
                )
                ProcessButton(
                    label = "平滑",
                    onClick = {
                        undoStack = (undoStack + track).takeLast(20)
                        val processed = TrackGeometry.smooth(track, 6.0, 3.0)
                        onTrackReplace(processed)
                        processingNote = "平滑 " + track.points.size + " → " + processed.points.size + " 点"
                    },
                )
                ProcessButton(
                    label = "简化",
                    onClick = {
                        undoStack = (undoStack + track).takeLast(20)
                        val processed = track.simplified(2.0)
                        onTrackReplace(processed)
                        processingNote = "简化 " + track.points.size + " → " + processed.points.size + " 点"
                    },
                )
            }

            processingNote?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            SimParamsCard(config = config, onConfigChange = onConfigChange)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onStart,
                    enabled = track.isUsable() && mockPermission,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (running) "重启模拟" else "启动模拟")
                }
                OutlinedButton(
                    onClick = onStop,
                    enabled = running,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("停止")
                }
            }

            if (!mockPermission) {
                Text(
                    text = "未授权模拟位置：需要在开发者选项里把 GhostRun 设为模拟位置应用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                OutlinedButton(
                    onClick = onRequestMockPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    Text("去授权")
                }
            }

            if (running) {
                Text(
                    text = "运行中 · 里程 " + String.format("%.1f m", distanceMeters) +
                        " · 步数 " + stepCount +
                        " · 步频 " + String.format("%.0f", cadenceSpm) +
                        " · 圈 " + loopIndex,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}
@Composable
private fun ProcessButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Text(label)
    }
}

@Composable
private fun PointRow(
    index: Int,
    lat: Double,
    lng: Double,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "#" + index + "  " + String.format("%.6f, %.6f", lat, lng),
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick),
        )
        Text(
            text = "删",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .clickable(onClick = onDelete)
                .padding(horizontal = 8.dp),
        )
    }
}

@Composable
private fun SimParamsCard(
    config: SimulationConfig,
    onConfigChange: (SimulationConfig) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "模拟参数", style = MaterialTheme.typography.titleSmall)

            ParamSlider(
                label = "速度",
                valueText = String.format("%.2f m/s", config.targetSpeedMps),
                fraction = config.sliderFromSpeed(config.targetSpeedMps),
                onFractionChange = { f ->
                    onConfigChange(config.copy(targetSpeedMps = config.speedFromSlider(f)))
                },
            )
            ParamSlider(
                label = "步频",
                valueText = String.format("%.0f 步/分", config.baseCadenceSpm),
                fraction = ((config.baseCadenceSpm - 120.0) / 80.0).coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    onConfigChange(config.copy(baseCadenceSpm = 120.0 + 80.0 * f))
                },
            )
            ParamSlider(
                label = "步幅",
                valueText = String.format("%.2f m", config.strideMeters),
                fraction = ((config.strideMeters - 0.5) / 1.0).coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    onConfigChange(config.copy(strideMeters = 0.5 + 1.0 * f))
                },
            )
            ParamSlider(
                label = "圈数",
                valueText = config.loopCount.toString(),
                fraction = ((config.loopCount - 1) / 19.0).coerceIn(0.0, 1.0),
                onFractionChange = { f ->
                    onConfigChange(
                        config.copy(loopCount = (1 + f * 19.0).toInt().coerceIn(1, 20)),
                    )
                },
            )

            Text(
                text = "推导速度 " + String.format("%.2f m/s",
                    config.speedForCadence(config.baseCadenceSpm)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ParamSlider(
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
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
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

/**
 * 加点按钮用的兜底中心：路线已有质心就用它，没有就用天安门（WGS-84）。
 */
private fun currentCenter(track: Track): GeoPoint {
    if (track.points.isEmpty()) return GeoPoint(39.9087, 116.3975)
    var lat = 0.0
    var lng = 0.0
    for (p in track.points) {
        lat += p.lat
        lng += p.lng
    }
    return GeoPoint(lat / track.points.size, lng / track.points.size)
}
