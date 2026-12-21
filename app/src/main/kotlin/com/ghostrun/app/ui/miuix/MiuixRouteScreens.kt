package com.ghostrun.app.ui.miuix

import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.data.RoadSnapper
import com.ghostrun.app.ui.map.TrackMapView
import com.ghostrun.app.ui.map.MapPlaceResult
import com.ghostrun.app.ui.map.MapPlaceSearchSheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.route.TrackPresets
import com.ghostrun.app.ui.currentEditorCenter
import com.ghostrun.app.ui.common.TrackShapeDialog
import com.ghostrun.app.ui.common.TrackShapeParams
import com.ghostrun.app.ui.common.rememberRouteReorderState
import com.ghostrun.app.ui.common.routeReorderContainer
import com.ghostrun.app.ui.common.routeReorderItem
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Rename
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding

/**
 * Miuix 版路径列表页：多路线卡片，先选路径，再决定编辑/模拟/重命名/删除。
 *
 * 页面里不再画标题行：「新建 / 录制」是 Scaffold 顶部栏的 action，标题是顶部栏的大标题。
 * 每张路线卡是 [Card] + [BasicComponent]，选中态用左侧对勾 + 行尾「当前」；
 * 展开后是一行动作：左侧「编辑 / 模拟」两枚实心玻璃按钮，右侧重命名 / 删除用
 * Miuix Symbol 图标按钮（主色 / 错误色），四个动作同一条水平线。
 */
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
    /** 长按拖拽排序：把第 from 条移到第 to 条（移动后的下标）。 */
    onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
    scrollConnection: NestedScrollConnection? = null,
    scrollState: ScrollState = rememberScrollState(),
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 24.dp,
    /** 「编辑」按钮的附加 modifier：点按钮进编辑页时，从按钮本身扩展开场（与「模拟」同构）。 */
    editButtonModifier: Modifier = Modifier,
    /** 「模拟」按钮的附加 modifier：点按钮进模拟页时，从按钮本身扩展开场。 */
    simulateButtonModifier: Modifier = Modifier,
    /** 空态「还没有路线」整行的附加 modifier：点它进编辑页时同样走 Expansion。 */
    createRouteModifier: Modifier = Modifier,
) {
    var renameTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }
    // 与列表 Arrangement.spacedBy(12.dp) 保持一致，让位距离才准确。
    val reorder = rememberRouteReorderState(
        tracks = tracks,
        onMove = onMoveTrack,
        spacing = 12.dp,
        scrollState = scrollState,
    )
    val displayTracks = reorder.items

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (scrollConnection != null) {
                    Modifier.nestedScroll(scrollConnection)
                } else {
                    Modifier
                },
            )
            .miuixScrollEndHaptic()
            .miuixPageVerticalScroll(scrollState)
            .routeReorderContainer(reorder)
            .padding(horizontal = 16.dp)
            .padding(top = topPadding + 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (displayTracks.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth().then(createRouteModifier)) {
                BasicComponent(
                    title = "还没有路线",
                    summary = "点右上角「+」手绘一条，或点录制按钮走一段真实 GPS 轨迹。",
                    onClick = onCreateRoute,
                    endActions = { MiuixChevron() },
                )
            }
        }

        displayTracks.forEachIndexed { index, track ->
            val selected = track.id == activeTrackId
            // 卡片本身不再挂转场源：整卡按下会盖住按钮的源，
            // 编辑页就会「从整张卡」而不是「从编辑按钮」展开（实机反馈动画和模拟页不一致）。
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .routeReorderItem(reorder, index),
            ) {
                BasicComponent(
                    title = track.name.ifBlank { "未命名路线" },
                    summary = buildString {
                        append(track.points.size).append(" 点 · ")
                        append(if (track.loop) "闭环" else "开环")
                        append(" · ")
                        append(String.format(Locale.US, "%.1f m", track.lengthMeters()))
                    },
                    startAction = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "当前路线",
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        null
                    },
                    endActions = {
                        if (selected) {
                            Text(
                                text = "当前",
                                color = MiuixTheme.colorScheme.primary,
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                            )
                        }
                    },
                    onClick = { onSelectTrack(track.id) },
                )
                if (selected) {
                    // 四个动作同一行：左侧「编辑 / 模拟」实心玻璃按钮按权重占满左侧空间，
                    // 右侧紧跟 Miuix Symbol 图标按钮承载「重命名 / 删除」（主色 / 错误色）。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RowActionButton(
                            text = "编辑",
                            primary = true,
                            modifier = Modifier.weight(1f).then(editButtonModifier),
                        ) { onOpenEditor(track.id) }
                        RowActionButton(
                            text = "模拟",
                            enabled = track.isUsable(),
                            modifier = Modifier.weight(1f).then(simulateButtonModifier),
                        ) {
                            onOpenSimulate(track.id)
                        }
                        RouteIconAction(
                            icon = MiuixIcons.Symbol.Rename.toImageVector(),
                            contentDescription = "重命名",
                            tint = MiuixTheme.colorScheme.primary,
                        ) { renameTarget = track }
                        RouteIconAction(
                            icon = MiuixIcons.Symbol.Delete.toImageVector(),
                            contentDescription = "删除",
                            tint = MiuixTheme.colorScheme.error,
                        ) { deleteTarget = track }
                    }
                }
            }
        }

        Text(
            text = "长按卡片可拖动排序；点卡片切换当前路线，选中后可编辑、模拟、重命名或删除。录制会追加为新路线，不再覆盖旧路线。",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = MiuixTheme.textStyles.footnote1.fontSize,
            modifier = Modifier.padding(horizontal = 4.dp),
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

/** 卡片内的操作按钮：统一 OS4 玻璃按钮，主操作用主题色，其余用 tonal 灰。 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.RowActionButton(
    text: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier.weight(1f),
    onClick: () -> Unit,
) {
    MiuixOs4Button(
        text = text,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        role = if (primary) {
            top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary
        } else {
            top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Normal
        },
        minHeight = 50.dp,
    )
}

/**
 * 低频二级动作：Miuix [IconButton] + Symbol 图标。
 *
 * 重命名用 `Symbol.Rename`（主色），删除用 `Symbol.Delete`（错误色）；
 * 只保留图标与 40dp 触控区，不占主操作的位置。
 */
@Composable
private fun RouteIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun RenameTrackDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    MiuixInputDialog(
        show = true,
        title = "重命名路线",
        label = "路线名称",
        initialValue = initialName,
        onDismissRequest = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
private fun DeleteTrackDialog(
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    MiuixConfirmDialog(
        show = true,
        title = "删除路线？",
        message = "将删除「" + name.ifBlank { "未命名路线" } + "」，此操作不可撤销。",
        confirmText = "删除",
        destructive = true,
        onDismissRequest = onDismiss,
        onConfirm = onConfirm,
    )
}

/** 路线编辑页的状态提示；[undoable] 只表示这条操作语义上可以撤销，是否显示后缀由撤销栈决定。 */
private data class EditorNotice(val text: String, val undoable: Boolean = false)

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
    onTrackLoadSample: (GeoPoint, Int) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onTrackReplaceIfUnchanged: (Track, Track) -> Boolean = { _, replacement ->
        onTrackReplace(replacement)
        true
    },
    onSaveRoute: (() -> Unit)? = null,
    /** 外层返回键（含系统手势）递增：> 变化过一次就弹「保存 / 不保存」。 */
    exitPromptTick: Int = 0,
) {
    val context = LocalContext.current
    var undoStack by remember { mutableStateOf(listOf<Track>()) }
    // 进入编辑页时的路线：用来判断「有没有未保存的改动」，也是返回时的对比基准。
    val initialTrack = remember(track.id) { track }
    val hasUnsavedChanges = track != initialTrack
    var showExitDialog by remember { mutableStateOf(false) }
    // 只对计数变化作出反应：外层 tick 退出后不归零，只看 > 0 会第二次进页面就弹窗。
    var lastPromptTick by remember { mutableStateOf(exitPromptTick) }
    LaunchedEffect(exitPromptTick) {
        if (exitPromptTick != lastPromptTick && exitPromptTick > 0) {
            lastPromptTick = exitPromptTick
            if (hasUnsavedChanges) showExitDialog = true else onBack()
        }
    }

    fun handleBackClick() {
        if (hasUnsavedChanges) showExitDialog = true else onBack()
    }
    // 底部操作面板实测高度：地图提示条贴它上方，不悬在屏幕中间挡轨迹。
    var mapPanelHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    var sampleMenuOpen by remember { mutableStateOf(false) }
    var customTrackDialogOpen by remember { mutableStateOf(false) }
    // 示例 / 自定义跑道的场地中心：null = 尚未手动放置，退回当前路线质心。
    var sampleCenter by remember { mutableStateOf<GeoPoint?>(null) }
    var centerHandleVisible by remember { mutableStateOf(false) }
    var shapeDialogOpen by remember { mutableStateOf(false) }
    var shapeDraft by remember { mutableStateOf(TrackShapeParams()) }
    var showEnvDialog by remember { mutableStateOf(false) }
    var snapping by remember { mutableStateOf(false) }
    var freehand by remember { mutableStateOf(false) }
    // 提示只描述「发生了什么」；「可撤销」由 undoStack 在渲染时实时派生。
    // 之前把「可撤销」写进文案字符串，撤销后提示不会跟着变（实机反馈③）。
    var notice by remember { mutableStateOf<EditorNotice?>(EditorNotice("点选处理方式后按「应用」生效")) }
    var pendingProcess by remember { mutableIntStateOf(-1) }
    var searchQuery by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<MapPlaceResult>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var cameraTarget by remember { mutableStateOf<GeoPoint?>(null) }

    fun rememberCurrent() {
        undoStack = (undoStack + track).takeLast(20)
    }

    fun sampleCenterNow(): GeoPoint = sampleCenter ?: currentEditorCenter(track)

    fun undoLast() {
        val previous = undoStack.lastOrNull() ?: return
        onTrackReplace(previous)
        undoStack = undoStack.dropLast(1)
        pendingProcess = -1
        notice = EditorNotice("已撤销一步", undoable = undoStack.isNotEmpty())
    }

    fun clearTrack() {
        // 清空是不可逆的大动作，必须先入撤销栈，否则误触后「撤销」救不回来。
        rememberCurrent()
        onTrackClear()
        pendingProcess = -1
        notice = EditorNotice("已清空路线", undoable = true)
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

    // 路线处理改成两段式：点按钮只算「预览」，点「应用」才真正改路线。
    //
    // 原来用 Miuix TabRow 做单选 + 点选即执行，两个问题叠在一起：
    //   1. 点选即执行，手滑就削掉路线尖角，只能靠撤销找回；
    //   2. TabRow 的选中索引不允许「无选中」，而库内部是把 index 原样丢给
    //      LazyListState.scrollToItem / animateScrollToItem，没有任何钳制
    //      （TabRowConfig.scrollToSelected 的字节码已核实），传 -1 是否安全取决于
    //      Compose 内部实现，不赌它。
    // 所以改用四个可反选的 Button 承载「选中/未选」语义，索引恒不越界。
    val processingModes = listOf("加密", "圆角", "平滑", "简化", "贴路")

    fun processWith(src: Track, index: Int): Track = when (index) {
        0 -> TrackGeometry.densify(src, 20.0, keepOriginal = true)
        1 -> TrackGeometry.roundCorners(src, 10.0, 45.0)
        2 -> TrackGeometry.smooth(src, 12.0, 6.0)
        else -> src.simplified(8.0)
    }

    // 预览按 (track, 选中项) 缓存：只有路线或选择变化才重算几何。
    val previewTrack = remember(track, pendingProcess) {
        if (pendingProcess !in 0..3 || track.points.size < 2) {
            null
        } else {
            processWith(track, pendingProcess)
        }
    }
    val previewBefore = track.points.size
    val previewAfter = previewTrack?.points?.size

    fun snapToRoads() {
        if (snapping || track.points.size < 2) return
        snapping = true
        notice = EditorNotice("正在沿道路吸附…")
        RoadSnapper.snap(track) { snapped, error ->
            snapping = false
            if (snapped == null) {
                notice = EditorNotice(error ?: "贴路失败")
                return@snap
            }
            val newPoints = snapped.points.map { TrackPoint.of(it) }
            // #161：贴路会重建全部点位，把原航点上的环境锚点迁到最近的新点，避免整条路线锚点丢失。
            val replacement = track.copy(points = com.ghostrun.core.env.EnvAnchorTransfer.transferAnchors(track.points, newPoints))
            if (!onTrackReplaceIfUnchanged(track, replacement)) {
                notice = EditorNotice("路线已切换或已被修改，贴路结果已丢弃，请重新操作")
                return@snap
            }
            rememberCurrent()
            pendingProcess = -1
            notice = EditorNotice(
                "已贴路：" + snapped.points.size + " 点 · " +
                    String.format(java.util.Locale.US, "%.0f m", snapped.distanceMeters),
                undoable = true,
            )
        }
    }

    fun applyPending() {
        val index = pendingProcess
        if (index == processingModes.lastIndex) {
            snapToRoads()
            return
        }
        val processed = previewTrack ?: return
        val before = track.points.size
        rememberCurrent()
        onTrackReplace(processed)
        notice = EditorNotice(
            text = processingModes[index] + "：" + before + " → " + processed.points.size + " 点",
            undoable = true,
        )
        // 应用完回到「未选」，避免选中态继续声称「当前就是简化/圆角」。
        pendingProcess = -1
    }

    // 地图单独录一层玻璃采样：面板再采样这一层，才有真正的背景模糊。
    // 采样层只包地图、不包面板（面板是兄弟节点），避免自采样递归。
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
            track = track,
            modifier = Modifier
                .fillMaxSize()
                .then(if (mapBackdrop != null) Modifier.layerBackdrop(mapBackdrop) else Modifier),
            cameraTarget = cameraTarget,
            satelliteMap = satelliteMap,
            bottomPanelHeight = mapPanelHeight,
            centerHandle = if (centerHandleVisible) sampleCenterNow() else null,
            onCenterHandleMoved = { sampleCenter = it },
            freehand = freehand,
            onFreehandComplete = { points ->
                freehand = false
                rememberCurrent()
                pendingProcess = -1
                onTrackReplace(track.copy(points = track.points + points.map { TrackPoint.of(it) }))
                notice = EditorNotice("已加入手绘笔画：" + points.size + " 点", undoable = true)
            },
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
                    notice = EditorNotice("已连接首末点闭合路线", undoable = true)
                } else {
                    rememberCurrent()
                    onTrackPointAdd(clicked)
                    // 加点后上一条操作提示已经过时；直接清掉，避免「已撤销一步」挂在地图上。
                    notice = null
                }
            },
        )

        if (searchOpen) {
            MapPlaceSearchSheet(
                theme = AppUiTheme.MIUIX,
                results = searchResults,
                loading = searchLoading,
                error = searchError,
                onPick = { result ->
                    cameraTarget = result.point
                    searchQuery = result.name
                    searchOpen = false
                    notice = EditorNotice("已定位：${result.name}")
                },
                onRetry = { doSearch() },
                onDismiss = { searchOpen = false },
            )
        }

        // 顶部操作栏：返回键并入面板，一张玻璃卡承载标题/摘要/保存 + 搜索/底图。
        // 面板下垫一层 OS4 surface 渐变，地图上滑时顶部不会直接切断（和列表页的渐进模糊同视觉）。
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
                .padding(horizontal = 12.dp, vertical = 12.dp),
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
                                text = "路线编辑",
                                color = MiuixTheme.colorScheme.onBackground,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = buildString {
                                    append(track.name.ifBlank { "未命名路线" })
                                    append(" · ")
                                    append(String.format(Locale.US, "%.2f km", track.lengthMeters() / 1000.0))
                                    append(" · ")
                                    append(track.points.size)
                                    append(" 点")
                                    // 闭环状态下面那枚胶囊已经在显示（闭环 / 已闭环），
                                    // 副标题不再重复：窄屏上这 4 个字正好把「253 点」挤出屏幕
                                    // （实机反馈「副标题被截断成 253…」）。
                                },
                                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                // 名称较长时允许折成两行，不再一行省略号；右栏宽度由「保存」胶囊决定，
                                // 360dp 设备只剩约 184dp，单行放不下「名称 · 距离 · 点数」。
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        MiuixOs4Pill(
                            text = "保存",
                            onClick = {
                                notice = EditorNotice("路线已保存（${track.points.size} 点）")
                                onSaveRoute?.invoke()
                            },
                            primary = true,
                            // 与返回键同为 40dp；最小宽度兜住两个字，避免被裁成半个字。
                            minWidth = 76.dp,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(45.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        InputField(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            onSearch = { doSearch() },
                            expanded = false,
                            onExpandedChange = {},
                            modifier = Modifier.weight(1f),
                            label = "搜地点或坐标",
                        )
                        MapLayerTogglePill(
                            satelliteMap = satelliteMap,
                            onToggle = onToggleSatelliteMap,
                        )
                    }
                }
            }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { mapPanelHeight = with(density) { it.height.toDp() } }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 底部操作条同样走玻璃：地图模糊后是柔和的色块，按钮文字不会和路名打架
            // （原先用不透明 MiuixMapPanel，实机看起来就是一块死白的方块）。
            MiuixGlassPanel(
                backdrop = mapBackdrop,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 结果提示放在面板内：文案只描述操作，「可撤销」按撤销栈实时追加。
                    notice?.let { current ->
                        val undoHint = if (current.undoable && undoStack.isNotEmpty()) "，可撤销" else ""
                        Text(
                            text = current.text + undoHint,
                            color = miuixGlassAccent(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiuixOs4IconPill(
                            icon = MiuixIcons.Symbol.Undo.toImageVector(),
                            contentDescription = "撤销",
                            onClick = { undoLast() },
                            enabled = undoStack.isNotEmpty(),
                            active = false,
                        )
                        MiuixOs4IconPill(
                            icon = MiuixIcons.Symbol.Delete.toImageVector(),
                            contentDescription = "清空路线",
                            onClick = { clearTrack() },
                            active = false,
                        )
                        // 三枚动作胶囊改用 FlowRow：窄屏或大字号放不下时换行，
                        // 不再像之前那样把右侧「示例」挤出面板、只剩半个「例」
                        // （实机反馈「示例被截断，只看到一个示字」）。
                        // FlowRow 在剩余宽度里右对齐，单行时和原来的版式一致。
                        FlowRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                        MiuixOs4Pill(
                            text = if (freehand) "手绘中" else "手绘",
                            onClick = {
                                freehand = !freehand
                                notice = EditorNotice(
                                    if (freehand) {
                                        "手绘：按住地图拖动描绘路线，松手即加入"
                                    } else {
                                        "已退出手绘"
                                    },
                                )
                            },
                            primary = freehand,
                            active = false,
                            contentColor = if (freehand) {
                                MiuixTheme.colorScheme.onPrimary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                        MiuixOs4Pill(
                            text = if (track.loop) "已闭环" else "闭环",
                            onClick = {
                                rememberCurrent()
                                val newLoop = !track.loop
                                onTrackToggleLoop(newLoop)
                                notice = EditorNotice(
                                    text = if (newLoop) "已设置为闭环" else "已切换为开放路线",
                                    undoable = true,
                                )
                            },
                            primary = track.loop,
                            active = false,
                            contentColor = if (track.loop) {
                                MiuixTheme.colorScheme.onPrimary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                        MiuixOs4Pill(
                            text = if (track.envAnchorCount() > 0) "环境锚点 ${track.envAnchorCount()}" else "环境锚点",
                            onClick = { showEnvDialog = true },
                            active = false,
                            contentColor = MiuixTheme.colorScheme.onSurface,
                        )
                        Box {
                            MiuixOs4Pill(
                                text = "示例",
                                onClick = { sampleMenuOpen = true },
                                active = false,
                                contentColor = MiuixTheme.colorScheme.onSurface,
                            )
                            OverlayListPopup(
                                show = sampleMenuOpen,
                                alignment = PopupPositionProvider.Align.End,
                                enableWindowDim = false,
                                onDismissRequest = { sampleMenuOpen = false },
                            ) {
                                ListPopupColumn {
                                    listOf(
                                        "标准 400m 跑道" to 1,
                                        "标准 800m 跑道（两圈）" to 2,
                                        "自定义周长…" to 0,
                                        "自定义尺寸…" to -1,
                                        (if (centerHandleVisible) "隐藏场地中心" else "拖动场地中心") to -2,
                                    ).forEach { (label, laps) ->
                                        BasicComponent(
                                            title = label,
                                            onClick = {
                                                sampleMenuOpen = false
                                                when (laps) {
                                                    0 -> customTrackDialogOpen = true
                                                    -1 -> shapeDialogOpen = true
                                                    -2 -> {
                                                        centerHandleVisible = !centerHandleVisible
                                                        notice = EditorNotice(
                                                            if (centerHandleVisible) {
                                                                "拖动地图上的橙色十字调整场地中心，再生成跑道"
                                                            } else {
                                                                "已隐藏场地中心标记"
                                                            },
                                                        )
                                                    }
                                                    else -> {
                                                        rememberCurrent()
                                                        pendingProcess = -1
                                                        onTrackLoadSample(sampleCenterNow(), laps)
                                                        notice = EditorNotice("已载入 $label", undoable = true)
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }

                    if (customTrackDialogOpen) {
                        MiuixInputDialog(
                            show = true,
                            title = "自定义跑道周长",
                            label = "一圈米数（100–2000）",
                            initialValue = "400",
                            confirmText = "生成",
                            onDismissRequest = { customTrackDialogOpen = false },
                            onConfirm = { text ->
                                val meters = text.trim().toDoubleOrNull()
                                if (meters != null && meters in 100.0..2000.0) {
                                    val custom = TrackPresets.customTrack(sampleCenterNow(), meters)
                                    rememberCurrent()
                                    pendingProcess = -1
                                    onTrackReplace(custom)
                                    notice = EditorNotice("已生成 ${meters.toInt()}m 跑道", undoable = true)
                                }
                                customTrackDialogOpen = false
                            },
                        )
                    }

                    TrackShapeDialog(
                        theme = AppUiTheme.MIUIX,
                        visible = shapeDialogOpen,
                        initial = shapeDraft,
                        onDismiss = { shapeDialogOpen = false },
                        onConfirm = { params ->
                            shapeDraft = params
                            shapeDialogOpen = false
                            rememberCurrent()
                            pendingProcess = -1
                            onTrackReplace(params.toTrack(sampleCenterNow()))
                            notice = EditorNotice(
                                "已生成 " + params.lapLengthMeters.toInt() + "m 跑道（可拖动中心后重新生成）",
                                undoable = true,
                            )
                        },
                    )

                    // 路线处理四项：与模拟页底部参数 Tab 同一套胶囊语言。
                    // 未选为深色 surfaceContainerHigh，选中直接走主题色实心；再点一次取消选择。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        processingModes.forEachIndexed { index, label ->
                            val selected = pendingProcess == index
                            MiuixOs4Pill(
                                text = label,
                                onClick = {
                                    // 再点一次同一个 = 取消选择，回到「原始」。
                                    pendingProcess = if (selected) -1 else index
                                },
                                modifier = Modifier.weight(1f),
                                primary = selected,
                                active = false,
                                // 五枚两字胶囊等分一行，360dp 下每枚只有约 59dp；
                                // 默认 16dp 内边距会把文字顶到边框上，这里收到 10dp。
                                horizontalPadding = 10.dp,
                                contentColor = if (selected) {
                                    MiuixTheme.colorScheme.onPrimary
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }

                    val currentLabel = if (previewTrack != null) processingModes[pendingProcess] else null
                    val snappingMode = pendingProcess == processingModes.lastIndex
                    val canApply = !snapping &&
                        (previewTrack != null || (snappingMode && track.points.size >= 2))
                    val summary = if (currentLabel != null && previewAfter != null) {
                        buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                                    fontSize = 13.sp,
                                ),
                            ) {
                                append(currentLabel)
                                append("  ")
                            }
                            withStyle(
                                SpanStyle(
                                    color = miuixGlassAccent(),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            ) {
                                append(previewBefore.toString())
                            }
                            withStyle(SpanStyle(color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.55f))) {
                                append("  →  ")
                            }
                            withStyle(
                                SpanStyle(
                                    color = miuixGlassAccent(),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            ) {
                                append(previewAfter.toString())
                            }
                            withStyle(
                                SpanStyle(
                                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                                    fontSize = 13.sp,
                                ),
                            ) {
                                append(" 点")
                            }
                        }
                    } else {
                        AnnotatedString(
                            if (snappingMode) {
                                "贴路：按真实路网重新连线（需要联网）"
                            } else {
                                "选一种处理方式，点「应用」生效"
                            },
                        )
                    }
                    Text(
                        text = summary,
                        color = if (previewTrack != null || snappingMode) {
                            MiuixTheme.colorScheme.onSurface
                        } else {
                            miuixGlassSecondary()
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 19.sp,
                        maxLines = 2,
                    )
                    // 主操作与模拟页「开始模拟」同规格：50dp 全宽主色胶囊，居中单行文字。
                    MiuixOs4Pill(
                        text = if (snapping) "贴路中" else "应用",
                        onClick = { applyPending() },
                        enabled = canApply,
                        primary = true,
                        height = 50.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    // 未保存就返回时只问不做：三个动作都由用户显式选择，未经确认不会落盘。
    if (showEnvDialog) {
        GlassDialog(
            show = true,
            title = "路线环境锚点",
            backdrop = null,
            onDismissRequest = { showEnvDialog = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = com.ghostrun.app.data.EnvAnchorOps.summary(track),
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                Text(
                    text = com.ghostrun.app.data.EnvAnchorOps.PRIVACY_HINT,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                MiuixDialogActionStack(
                    actions = buildList {
                        add("重采当前环境" to {
                            showEnvDialog = false
                            val result = com.ghostrun.app.data.EnvAnchorOps.recaptureNearest(context, track)
                            val updated = result.track
                            if (updated != null) {
                                rememberCurrent()
                                pendingProcess = -1
                                onTrackReplace(updated)
                                notice = EditorNotice(result.message, undoable = true)
                            } else {
                                notice = EditorNotice(result.message)
                            }
                        })
                        if (track.envAnchorCount() > 0) {
                            add("清除全部锚点" to {
                                showEnvDialog = false
                                rememberCurrent()
                                pendingProcess = -1
                                onTrackReplace(track.stripEnvAnchors())
                                notice = EditorNotice("已清除全部环境锚点", undoable = true)
                            })
                        }
                        add("关闭" to { showEnvDialog = false })
                    },
                )
            }
        }
    }

    val canSave = onSaveRoute != null && track.points.size >= 2
    EditorExitDialog(
        show = showExitDialog,
        message = buildString {
            if (initialTrack.points.isEmpty()) {
                append("这条新路线还没有保存")
            } else {
                append("「").append(track.name.ifBlank { "未命名路线" }).append("」有未保存的修改")
            }
            if (track.points.size >= 2) {
                append("：").append(track.points.size).append(" 点 · ")
                append(String.format(Locale.US, "%.0f m", track.lengthMeters()))
            }
            append("。")
            if (!canSave) append("当前点数不足 2 个，无法保存。")
        },
        canSave = canSave,
        onContinue = { showExitDialog = false },
        onDiscard = {
            showExitDialog = false
            onBack()
        },
        onSave = {
            showExitDialog = false
            onSaveRoute?.invoke()
        },
    )
}

/** 路线编辑页「未保存就退出」的三选一确认。[canSave] = false 时不给「保存」。 */
@Composable
private fun EditorExitDialog(
    show: Boolean,
    message: String,
    canSave: Boolean,
    onContinue: () -> Unit,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
) {
    GlassDialog(
        show = show,
        title = "还没有保存",
        // 页面内弹窗不能复用页面 layerBackdrop，避免玻璃自采样导致 RenderThread 栈溢出。
        backdrop = null,
        onDismissRequest = onContinue,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = message,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            MiuixDialogActionStack(
                actions = buildList {
                    add("继续编辑" to onContinue)
                    if (canSave) add("保存" to onSave)
                    add("不保存" to onDiscard)
                },
            )
        }
    }
}

@Composable
internal fun MapLayerTogglePill(
    satelliteMap: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 与返回键同高同圆角：40dp 胶囊、14sp/20sp 单行文字。
    // 之前用 Miuix Button + insideMargin(vertical = 0) + height(44dp)，
    // 三个字被挤成「标准…」且字被裁掉半截（实机反馈「字体显示不正常」）。
    MiuixOs4Pill(
        text = if (satelliteMap) "卫星图" else "标准图",
        onClick = onToggle,
        modifier = modifier,
        icon = Icons.Filled.Layers,
        // 104dp：图标 18 + 间距 6 + 三个 14sp 汉字（约 42dp）+ 左右内边距 32dp，
        // 正好留出 6dp 余量，不会像 96dp 时贴边（实机反馈「标准图」最后一笔被切）。
        minWidth = 104.dp,
        // 选中态用不透明的「主题色 + 表面色」混合底，而不是 primary 半透明：
        // 半透明底会透出 Card 的阴影，实机是一块发灰的脏色（「跟随」就是这么难看的）。
        containerColor = if (satelliteMap) {
            lerp(MiuixTheme.colorScheme.surfaceContainerHigh, MiuixTheme.colorScheme.primary, 0.20f)
        } else {
            MiuixTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (satelliteMap) {
            miuixGlassAccent()
        } else {
            MiuixTheme.colorScheme.onSurface
        },
    )
}

