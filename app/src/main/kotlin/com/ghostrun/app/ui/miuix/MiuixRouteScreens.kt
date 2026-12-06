package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.util.Locale
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Miuix 版路径列表页：多路线卡片，先选路径，再决定编辑/模拟/重命名/删除。 */
@Composable
internal fun MiuixRouteListScreen(
    tracks: List<Track>,
    activeTrackId: String?,
    onCreateRoute: () -> Unit,
    onOpenRecord: () -> Unit,
    onSelectTrack: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onOpenSimulate: (String) -> Unit,
    onRenameTrack: (String, String) -> Unit,
    onDeleteTrack: (String) -> Unit,
) {
    var renameTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "路径（" + tracks.size + "）",
                color = MiuixTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onOpenRecord, colors = ButtonDefaults.buttonColors()) {
                Text(text = "录制")
            }
            Button(onClick = onCreateRoute, colors = ButtonDefaults.buttonColorsPrimary()) {
                Text(text = "新建")
            }
        }

        if (tracks.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "还没有路线。点「新建」手绘一条，或点「录制」走一段真实 GPS 轨迹。",
                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        for (track in tracks) {
            val selected = track.id == activeTrackId
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectTrack(track.id) },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "当前选中",
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = track.name.ifBlank { "未命名路线" },
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f m", track.lengthMeters()),
                            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                        )
                    }
                    Text(
                        text = track.points.size.toString() + " 点 · " +
                            (if (track.loop) "闭环" else "开环") + (if (selected) " · 当前" else ""),
                        color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                    )
                    if (selected) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onOpenEditor(track.id) },
                                colors = ButtonDefaults.buttonColorsPrimary(),
                            ) { Text(text = "编辑") }
                            Button(
                                onClick = { onOpenSimulate(track.id) },
                                enabled = track.isUsable(),
                                colors = ButtonDefaults.buttonColors(),
                            ) { Text(text = "模拟") }
                            Button(
                                onClick = { renameTarget = track },
                                colors = ButtonDefaults.buttonColors(),
                            ) { Text(text = "重命名") }
                            Button(
                                onClick = { deleteTarget = track },
                                colors = ButtonDefaults.buttonColors(),
                            ) { Text(text = "删除") }
                        }
                    }
                }
            }
        }

        Text(
            text = "点卡片切换当前路线；选中后可编辑、模拟、重命名或删除。录制会追加为新路线，不再覆盖旧路线。",
            color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            fontSize = 12.sp,
        )
    }

    renameTarget?.let { target ->
        RenameTrackDialog(
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenameTrack(target.id, newName)
                renameTarget = null
            },
        )
    }
    deleteTarget?.let { target ->
        DeleteTrackDialog(
            name = target.name,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                onDeleteTrack(target.id)
                deleteTarget = null
            },
        )
    }
}

@Composable
private fun RenameTrackDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val nameState = rememberTextFieldState(initialText = initialName)
    Dialog(onDismissRequest = onDismiss) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "重命名路线",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                TextField(
                    state = nameState,
                    label = "路线名称",
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.weight(1f),
                    ) { Text(text = "取消") }
                    Button(
                        onClick = { onConfirm(nameState.text.toString()) },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    ) { Text(text = "确定") }
                }
            }
        }
    }
}

@Composable
private fun DeleteTrackDialog(
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "删除路线？",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "将删除「" + name.ifBlank { "未命名路线" } + "」，此操作不可撤销。",
                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(),
                        modifier = Modifier.weight(1f),
                    ) { Text(text = "取消") }
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    ) { Text(text = "删除") }
                }
            }
        }
    }
}

/** Miuix 版路线编辑页：全屏高德地图 + 悬浮工具条。 */
@Composable
internal fun MiuixRouteEditorScreen(
    track: Track,
    satelliteMap: Boolean = false,
    onToggleSatelliteMap: () -> Unit = {},
    onBack: () -> Unit,
    onTrackPointAdd: (GeoPoint) -> Unit,
    onTrackClear: () -> Unit,
    onTrackToggleLoop: (Boolean) -> Unit,
    onTrackLoadSample: (GeoPoint) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onSaveRoute: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var undoStack by remember { mutableStateOf(listOf<Track>()) }
    var processingNote by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var cameraTarget by remember { mutableStateOf<GeoPoint?>(null) }

    fun rememberCurrent() {
        undoStack = (undoStack + track).takeLast(20)
    }

    fun doSearch() {
        if (searchQuery.isNotBlank()) {
            LocationSearchHelper.search(context, searchQuery) { point, note ->
                if (point != null) {
                    cameraTarget = point
                    processingNote = "已定位: $note"
                } else {
                    processingNote = note ?: "未找到目标地点"
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AMapTrackView(
            track = track,
            modifier = Modifier.fillMaxSize(),
            cameraTarget = cameraTarget,
            satelliteMap = satelliteMap,
            onMapClick = { clicked ->
                val first = track.points.firstOrNull()
                val last = track.points.lastOrNull()
                // 仅当首点存在且点数 >= 3，且明确点击首点极近处（<= 12m），同时远离最后一个点（> 25m）时，才触发闭合
                val nearFirst = first != null && track.points.size >= 3 &&
                    Geo.distanceMeters(clicked, first.toGeo()) <= 12.0 &&
                    (last == null || Geo.distanceMeters(clicked, last.toGeo()) > 25.0)

                if (nearFirst && !track.loop) {
                    rememberCurrent()
                    onTrackToggleLoop(true)
                    processingNote = "已连接首末点闭合路线"
                } else {
                    rememberCurrent()
                    onTrackPointAdd(clicked)
                }
            },
        )

        // 顶部操作栏：返回键 + 模糊搜索框 + 保存按钮
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixCircularBackButton(onClick = onBack)

            Card(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "搜索",
                        tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { doSearch() },
                    )
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                        textStyle = TextStyle(
                            color = MiuixTheme.colorScheme.onBackground,
                            fontSize = 13.sp,
                        ),
                        decorationBox = { innerTextField ->
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "搜地点/输入坐标...",
                                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                                    fontSize = 13.sp,
                                )
                            }
                            innerTextField()
                        },
                    )
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "清除",
                            tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { searchQuery = "" },
                        )
                    }
                }
            }

            Button(
                onClick = {
                    processingNote = "路线已保存 (${track.points.size} 点)"
                    onSaveRoute?.invoke()
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(text = "保存")
            }
        }

        // 路线概览微标 + 卫星底图切换（浮于搜索框下方）
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 64.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Card {
                Text(
                    text = track.name.ifBlank { "未命名路线" } + " · " + track.points.size + " 点" +
                        if (track.loop) " (闭环)" else "",
                    color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            MapLayerTogglePill(
                satelliteMap = satelliteMap,
                onToggle = onToggleSatelliteMap,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            processingNote?.let {
                Card {
                    Text(
                        text = it,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            onTrackReplace(undoStack.last())
                            undoStack = undoStack.dropLast(1)
                        }
                    },
                    enabled = undoStack.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = "撤销") }
                Button(
                    onClick = {
                        onTrackClear()
                        processingNote = "路线已清空"
                    },
                    colors = ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = "清空") }
                Button(
                    onClick = {
                        rememberCurrent()
                        val newLoop = !track.loop
                        onTrackToggleLoop(newLoop)
                        processingNote = if (newLoop) "已设置为闭环" else "已切换为开放路线"
                    },
                    colors = if (track.loop) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = if (track.loop) "已闭环" else "闭环") }
                Button(
                    onClick = {
                        rememberCurrent()
                        onTrackLoadSample(currentEditorCenter(track))
                    },
                    colors = ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = "示例") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        rememberCurrent()
                        val processed = TrackGeometry.densify(track, 20.0, keepOriginal = true)
                        onTrackReplace(processed)
                        processingNote = "加密 " + track.points.size + " -> " + processed.points.size + " 点"
                    },
                    colors = ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = "加密") }
                Button(
                    onClick = {
                        rememberCurrent()
                        val processed = TrackGeometry.roundCorners(track, 10.0, 45.0)
                        onTrackReplace(processed)
                        processingNote = "圆角 " + track.points.size + " -> " + processed.points.size + " 点"
                    },
                    colors = ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = "圆角") }
                Button(
                    onClick = {
                        rememberCurrent()
                        val processed = TrackGeometry.smooth(track, 12.0, 6.0)
                        onTrackReplace(processed)
                        processingNote = "平滑 " + track.points.size + " -> " + processed.points.size + " 点"
                    },
                    colors = ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = "平滑") }
                Button(
                    onClick = {
                        rememberCurrent()
                        val processed = track.simplified(8.0)
                        onTrackReplace(processed)
                        processingNote = "简化 " + track.points.size + " -> " + processed.points.size + " 点"
                    },
                    colors = ButtonDefaults.buttonColors(),
                    modifier = Modifier.weight(1f),
                ) { Text(text = "简化") }
            }
        }
    }
}

@Composable
internal fun MapLayerTogglePill(
    satelliteMap: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onToggle,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Layers,
                contentDescription = "切换地图底图",
                tint = if (satelliteMap) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (satelliteMap) "卫星图" else "标准图",
                color = if (satelliteMap) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground,
                fontSize = 12.sp,
                fontWeight = if (satelliteMap) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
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
