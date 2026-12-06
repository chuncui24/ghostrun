package com.ghostrun.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import com.ghostrun.core.sim.SimulationConfig
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background

@Composable
fun RouteListScreen(
    track: Track,
    onCreateRoute: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenSimulate: () -> Unit,
    onClearRoute: () -> Unit,
) {
    var expanded by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "路径", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCreateRoute) { Text("新建") }
                OutlinedButton(onClick = {}, enabled = false) { Text("导入/导出") }
            }
        }

        Card(
            onClick = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = track.name.ifBlank { "未命名路线" }, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = String.format("%.1f m", track.lengthMeters()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = track.points.size.toString() + " 点 · " + if (track.loop) "闭环" else "开环",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (expanded) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onOpenEditor) { Text("路线编辑") }
                        OutlinedButton(onClick = onOpenSimulate, enabled = track.isUsable()) { Text("开始模拟") }
                        OutlinedButton(onClick = onClearRoute) { Text("清空") }
                    }
                }
            }
        }

        Text(
            text = "选择一条路径后再进入编辑或模拟。模拟页不会显示点位列表，启动开关始终固定在页面底部。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun RouteEditorScreen(
    track: Track,
    onBack: () -> Unit,
    onTrackPointAdd: (GeoPoint) -> Unit,
    onTrackClear: () -> Unit,
    onTrackToggleLoop: (Boolean) -> Unit,
    onTrackLoadSample: (GeoPoint) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onConfirm: (() -> Unit)? = null,
) {
    var undoStack by remember { mutableStateOf(listOf<Track>()) }
    var processingNote by remember { mutableStateOf<String?>(null) }

    fun rememberCurrent() {
        undoStack = (undoStack + track).takeLast(20)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            com.ghostrun.app.ui.m3e.M3eIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
            )
            Text(
                text = track.name.ifBlank { "未命名路线" },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (onConfirm != null) {
                com.ghostrun.app.ui.m3e.M3ePillButton(
                    text = "确定",
                    onClick = onConfirm,
                    primary = true,
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // 和 Miuix 侧共用同一套高德地图视图：MD3E 的编辑页也必须能看到真实地图，
            // 之前用的是自绘 RouteCanvas（只有一条线，没有底图）。
            com.ghostrun.app.ui.miuix.AMapTrackView(
                track = track,
                modifier = Modifier.fillMaxSize(),
                onMapClick = { clicked ->
                    val first = track.points.firstOrNull()
                    val nearFirst = first != null && track.points.size >= 3 &&
                        Geo.distanceMeters(clicked, first.toGeo()) < 20.0
                    if (nearFirst) {
                        onTrackToggleLoop(!track.loop)
                    } else {
                        rememberCurrent()
                        onTrackPointAdd(clicked)
                    }
                },
            )
            Text(
                text = if (track.points.size >= 3) "点首点可切换闭合" else "点击地图加点",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        onTrackReplace(undoStack.last())
                        undoStack = undoStack.dropLast(1)
                    }
                },
                enabled = undoStack.isNotEmpty(),
            ) { Text("撤销") }
            OutlinedButton(onClick = onTrackClear) { Text("清空") }
            OutlinedButton(onClick = { rememberCurrent(); onTrackLoadSample(currentEditorCenter(track)) }) { Text("示例") }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProcessAction("加密") {
                rememberCurrent()
                val processed = TrackGeometry.densify(track, 20.0, keepOriginal = true)
                onTrackReplace(processed)
                processingNote = "加密 " + track.points.size + " -> " + processed.points.size + " 点"
            }
            ProcessAction("圆角") {
                rememberCurrent()
                val processed = TrackGeometry.roundCorners(track, 10.0, 45.0)
                onTrackReplace(processed)
                processingNote = "圆角 " + track.points.size + " -> " + processed.points.size + " 点"
            }
            ProcessAction("平滑") {
                rememberCurrent()
                val processed = TrackGeometry.smooth(track, 12.0, 6.0)
                onTrackReplace(processed)
                processingNote = "平滑 " + track.points.size + " -> " + processed.points.size + " 点"
            }
            ProcessAction("简化") {
                rememberCurrent()
                val processed = track.simplified(8.0)
                onTrackReplace(processed)
                processingNote = "简化 " + track.points.size + " -> " + processed.points.size + " 点"
            }
        }

        processingNote?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

@Composable
fun RouteSimulateScreen(
    track: Track,
    config: SimulationConfig,
    running: Boolean,
    distanceMeters: Double,
    stepCount: Long,
    cadenceSpm: Double,
    loopIndex: Int,
    mockPermission: Boolean,
    onBack: () -> Unit,
    onConfigChange: (SimulationConfig) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRequestMockPermission: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("速度", "步频", "步幅", "联动")

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onBack) { Text("← 返回") }
            Text(
                text = track.name.ifBlank { "未命名路线" },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
        }

        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (running) "运行中" else "已停止",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatusCell("里程", String.format("%.1f m", distanceMeters))
                    StatusCell("步数", stepCount.toString())
                    StatusCell("步频", String.format("%.0f", cadenceSpm))
                    StatusCell("用时/圈", loopIndex.toString())
                }
            }
        }

        PrimaryTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, label ->
                Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(label) })
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .weight(1f, fill = false),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (selectedTab) {
                    0 -> BigParamSlider(
                        title = "速度",
                        valueText = String.format("%.2f m/s", config.targetSpeedMps),
                        fraction = config.sliderFromSpeed(config.targetSpeedMps),
                    ) { fraction ->
                        onConfigChange(config.copy(targetSpeedMps = config.speedFromSlider(fraction)))
                    }
                    1 -> BigParamSlider(
                        title = "步频",
                        valueText = String.format("%.0f 步/分", config.baseCadenceSpm),
                        fraction = ((config.baseCadenceSpm - 120.0) / 80.0).coerceIn(0.0, 1.0),
                    ) { fraction ->
                        onConfigChange(config.copy(baseCadenceSpm = 120.0 + 80.0 * fraction))
                    }
                    2 -> BigParamSlider(
                        title = "步幅",
                        valueText = String.format("%.2f m", config.strideMeters),
                        fraction = ((config.strideMeters - 0.5) / 1.0).coerceIn(0.0, 1.0),
                    ) { fraction ->
                        onConfigChange(config.copy(strideMeters = 0.5 + 1.0 * fraction))
                    }
                    else -> Text(
                        text = "真实跑步联动占位：下一步接入传感器、联动比例和降级策略。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!mockPermission) {
            Text(
                text = "未授权模拟位置。需要在开发者选项里选择 GhostRun。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            OutlinedButton(
                onClick = onRequestMockPermission,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            ) { Text("去授权") }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onStart,
                enabled = track.isUsable() && mockPermission,
                modifier = Modifier.weight(1f),
            ) { Text(if (running) "重启模拟" else "启动模拟") }
            OutlinedButton(onClick = onStop, enabled = running, modifier = Modifier.weight(1f)) { Text("停止") }
        }
    }
}

@Composable
private fun ProcessAction(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Text(label) }
}

@Composable
private fun StatusCell(label: String, value: String) {
    Column {
        Text(text = value, style = MaterialTheme.typography.titleSmall)
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BigParamSlider(
    title: String,
    valueText: String,
    fraction: Double,
    onFractionChange: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(text = valueText, style = MaterialTheme.typography.headlineSmall)
        Slider(value = fraction.toFloat(), onValueChange = { onFractionChange(it.toDouble()) })
    }
}

private fun currentEditorCenter(track: Track): GeoPoint {
    if (track.points.isEmpty()) return GeoPoint(39.9087, 116.3975)
    var lat = 0.0
    var lng = 0.0
    for (point in track.points) {
        lat += point.lat
        lng += point.lng
    }
    return GeoPoint(lat / track.points.size, lng / track.points.size)
}
