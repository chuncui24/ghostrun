package com.ghostrun.app.ui.coui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.ui.currentEditorCenter
import com.ghostrun.app.ui.map.MapPlaceResult
import com.ghostrun.app.ui.map.MapPlaceSearchSheet
import com.ghostrun.app.ui.map.TrackMapView
import com.ghostrun.app.ui.miuix.LocationSearchHelper
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import com.itos.coui.icons.CouiIcons
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.textfield.UnderlinedTextField
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路线编辑页：地图铺满，上下各一张 COUI 浮层卡。
 *
 * 关键变化：
 * - 顶部只用官方 `CouiMapTopBar`（返回 / 标题 / 行尾动作），不再在卡里塞搜索框；
 * - 搜索改成 COUI 底部面板 + 官方 `UnderlinedTextField`；
 * - 处理方式用官方 `SegmentedControl`（API 34+ 自动浮动，低版本填色分段）；
 * - 底部操作、预览、应用按钮全部走 COUI 胶囊与 `Item` 排版。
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
    val searchVisible = remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<MapPlaceResult>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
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
        if (searchQuery.isBlank()) return
        searchOpen = true
        searchLoading = true
        searchResults = emptyList()
        searchError = null
        LocationSearchHelper.searchPlaces(context, searchQuery) { results, error ->
            searchLoading = false
            if (results != null) {
                searchResults = results
                searchError = null
                if (results.isEmpty()) searchError = "没有找到匹配的地点"
            } else {
                searchError = error ?: "搜索失败，请稍后重试"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        TrackMapView(
            track = track,
            satelliteMap = satelliteMap,
            modifier = Modifier.fillMaxSize(),
            cameraTarget = cameraTarget,
            onMapClick = { clicked ->
                val first = track.points.firstOrNull()
                val last = track.points.lastOrNull()
                // 与 Miuix 一致：只在「未闭环、点到首点附近且远离末点」时闭合；
                // 已闭环时再点首点不再误触解除闭环，解除闭环由底部按钮负责。
                val nearFirst = first != null && track.points.size >= 3 &&
                    Geo.distanceMeters(clicked, first.toGeo()) <= 12.0 &&
                    (last == null || Geo.distanceMeters(clicked, last.toGeo()) > 25.0)
                if (nearFirst && !track.loop) {
                    rememberCurrent()
                    selectedProcess = -1
                    onTrackToggleLoop(true)
                } else {
                    rememberCurrent()
                    selectedProcess = -1
                    onTrackPointAdd(clicked)
                }
            },
        )

        if (searchOpen) {
            MapPlaceSearchSheet(
                theme = AppUiTheme.COUI,
                results = searchResults,
                loading = searchLoading,
                error = searchError,
                onPick = { result ->
                    cameraTarget = result.point
                    searchQuery = result.name
                    searchOpen = false
                    processingNote = "已定位：${result.name}"
                },
                onRetry = { doSearch() },
                onDismiss = { searchOpen = false },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CouiMapTopBar(
                title = "路线编辑",
                subtitle = buildString {
                    append(track.name.ifBlank { "未命名路线" })
                    append(" · ")
                    append(track.points.size)
                    append(" 点")
                    if (track.points.size >= 2) {
                        append(" · ")
                        append(String.format(Locale.US, "%.0f m", track.lengthMeters()))
                    }
                    if (track.loop) append(" · 闭环")
                },
                subtitleColor = CouiTheme.colorScheme.onSurfaceVariant,
                onBack = onBack,
                trailing = {
                    CouiIconButton(
                        icon = CouiIcons.Outlined.Search,
                        contentDescription = "搜索地点",
                        onClick = { searchVisible.value = true },
                    )
                    if (onConfirm != null) {
                        // Miuix 的保存是面板里的主色胶囊按钮，不是一行裸文字。
                        CouiPrimaryButton(
                            text = "保存",
                            onClick = onConfirm,
                            modifier = Modifier.widthIn(min = 76.dp),
                        )
                    }
                },
            )
        }

        CouiMapPanel(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            processingNote?.let { note ->
                CouiText(
                    text = note,
                    kind = CouiTextKind.ItemSummary,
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
                            selectedProcess = -1
                            processingNote = "已撤销一步"
                        }
                    },
                )
                CouiIconButton(
                    icon = CouiIcons.Filled.Delete,
                    contentDescription = "清空路线",
                    tint = CouiStatus.error,
                    onClick = {
                        rememberCurrent()
                        onTrackClear()
                        selectedProcess = -1
                        processingNote = "已清空路线，可点撤销恢复"
                    },
                )
                CouiSecondaryButton(
                    text = if (track.loop) "已闭环" else "闭环",
                    onClick = {
                        rememberCurrent()
                        selectedProcess = -1
                        processingNote = if (track.loop) "已取消闭环" else "已闭合路线"
                        onTrackToggleLoop(!track.loop)
                    },
                    modifier = Modifier.weight(1f),
                )
                CouiSecondaryButton(
                    text = "400m 跑道",
                    onClick = {
                        rememberCurrent()
                        selectedProcess = -1
                        processingNote = "已载入 400m 标准跑道"
                        onTrackLoadSample(currentEditorCenter(track))
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            CouiSegmentedControl(
                modifier = Modifier.fillMaxWidth(),
                labels = listOf("原样") + processingModes,
                selectedIndex = selectedProcess + 1,
                onSelected = { selectedProcess = it - 1 },
                small = true,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CouiText(
                    text = previewText ?: "选一种处理方式，点「应用」生效",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                CouiPrimaryButton(
                    text = "应用",
                    onClick = { applyPending() },
                    enabled = previewTrack != null,
                    modifier = Modifier.width(84.dp),
                )
            }
        }
    }

    CouiActionSheet(
        visible = searchVisible,
        title = "搜索地点",
        confirmLabel = "搜索",
        onConfirm = {
            if (searchQuery.isNotBlank()) {
                searchVisible.value = false
                doSearch()
            }
        },
        confirmEnabled = searchQuery.isNotBlank(),
    ) {
        UnderlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "输入地点名称或地址",
            clearable = true,
            modifier = Modifier.fillMaxWidth(),
        )
        CouiSwitchRow(
            title = "卫星底图",
            summary = "搜索时也可以切换地图类型。",
            checked = satelliteMap,
            onCheckedChange = { onToggleSatelliteMap() },
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
