package com.ghostrun.app.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.currentEditorCenter
import com.ghostrun.app.ui.miuix.AMapTrackView
import com.ghostrun.app.ui.miuix.LocationSearchHelper
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路线编辑页：地图铺满，顶部/底部各一张 COUI 悬浮卡。
 *
 * 与 MD3E 版共用同一套几何处理（加密/圆角/平滑/简化、撤销栈、两段式应用），
 * 但面板、按钮、搜索框、处理标签全部是 COUI 自己的形状与留白：
 * - 顶部一张卡：返回 + 标题 + 保存 + 搜索/图层；
 * - 底部一张卡：撤销/清空/闭环/示例 + 处理标签 + 应用；
 * - 不再有 M3 的 `FilterChip` 药丸和 `M3eMapPanel` 组件。
 */
@Composable
internal fun CouiRouteEditorScreen(
    track: Track,
    satelliteMap: Boolean = false,
    onToggleSatelliteMap: () -> Unit = {},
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
    var selectedProcess by remember { mutableIntStateOf(-1) }
    var searchQuery by remember { mutableStateOf("") }
    var cameraTarget by remember { mutableStateOf<GeoPoint?>(null) }
    val context = LocalContext.current

    fun rememberCurrent() {
        undoStack = (undoStack + track).takeLast(20)
    }

    val processingModes = listOf("加密", "圆角", "平滑", "简化")

    fun processWith(src: Track, index: Int): Track = when (index) {
        0 -> TrackGeometry.densify(src, 20.0, keepOriginal = true)
        1 -> TrackGeometry.roundCorners(src, 10.0, 45.0)
        2 -> TrackGeometry.smooth(src, 12.0, 6.0)
        else -> src.simplified(8.0)
    }

    val previewTrack = remember(track, selectedProcess) {
        if (selectedProcess < 0 || track.points.size < 2) null else processWith(track, selectedProcess)
    }
    val previewText = previewTrack?.let { after ->
        processingModes[selectedProcess] + "：" + track.points.size + " → " + after.points.size + " 点"
    }

    fun applyPending() {
        val index = selectedProcess
        val processed = previewTrack ?: return
        rememberCurrent()
        onTrackReplace(processed)
        processingNote = processingModes[index] + " " + track.points.size + " -> " + processed.points.size + " 点，可撤销"
        selectedProcess = -1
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        AMapTrackView(
            track = track,
            satelliteMap = satelliteMap,
            modifier = Modifier.fillMaxSize(),
            cameraTarget = cameraTarget,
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
                        text = "路线编辑",
                        style = CouiType.hero.copy(fontSize = 20.sp, lineHeight = 26.sp),
                        color = CouiTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = buildString {
                            append(track.name.ifBlank { "未命名路线" })
                            append(" · ")
                            append(track.points.size)
                            append(" 点 · ")
                            append(String.format(Locale.US, "%.1f m", track.lengthMeters()))
                            if (track.loop) append(" · 闭环")
                        },
                        style = CouiType.caption,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (onConfirm != null) {
                    CouiPrimaryButton(
                        text = "保存",
                        onClick = onConfirm,
                        modifier = Modifier.width(72.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onSearch = { doSearch() },
                    modifier = Modifier.weight(1f),
                )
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
            processingNote?.let { note ->
                Text(
                    text = note,
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.accent,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiIconButton(
                    icon = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "撤销上一步",
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            onTrackReplace(undoStack.last())
                            undoStack = undoStack.dropLast(1)
                        }
                    },
                )
                CouiIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "清空路线",
                    tint = CouiStatus.error,
                    onClick = {
                        rememberCurrent()
                        onTrackClear()
                        processingNote = "已清空路线，可点撤销恢复"
                    },
                )
                CouiSecondaryButton(
                    text = if (track.loop) "已闭环" else "闭环",
                    onClick = {
                        rememberCurrent()
                        onTrackToggleLoop(!track.loop)
                    },
                    modifier = Modifier.weight(1f),
                )
                CouiSecondaryButton(
                    text = "示例",
                    onClick = {
                        rememberCurrent()
                        onTrackLoadSample(currentEditorCenter(track))
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                processingModes.forEachIndexed { index, label ->
                    CouiChip(
                        text = label,
                        active = selectedProcess == index,
                        onClick = {
                            selectedProcess = if (selectedProcess == index) -1 else index
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = previewText ?: "选一种处理方式，点「应用」生效",
                    style = CouiType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                CouiPrimaryButton(
                    text = "应用",
                    onClick = { applyPending() },
                    enabled = previewTrack != null,
                    modifier = Modifier.width(80.dp),
                )
            }
        }
    }
}

/** COUI 地图悬浮卡：纯卡片 + 阴影，和 ColorOS 的浮层一致。 */
@Composable
internal fun CouiMapPanel(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .shadow(10.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(CouiTheme.colorScheme.card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** COUI 搜索框：container 底色，圆角 16dp，右侧「定位」文字按钮。 */
@Composable
private fun CouiSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(CouiTheme.colorScheme.container)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp),
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 14.sp,
                color = CouiTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(CouiTheme.colorScheme.accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text(
                            text = "搜索地点",
                            style = CouiType.itemSummary,
                            color = CouiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                    inner()
                }
            },
        )
        Text(
            text = "定位",
            style = CouiType.value,
            color = CouiTheme.colorScheme.accent,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(CouiTheme.colorScheme.accent.copy(alpha = 0.10f))
                .clickable(onClick = onSearch)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
