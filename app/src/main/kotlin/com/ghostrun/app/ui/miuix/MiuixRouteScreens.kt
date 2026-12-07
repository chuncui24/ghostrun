package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import com.ghostrun.app.ui.currentEditorCenter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Rename
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.BasicComponent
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
    scrollConnection: NestedScrollConnection? = null,
    scrollState: ScrollState = rememberScrollState(),
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 24.dp,
    /** 「编辑」按钮的附加 modifier：点按钮进编辑页时，从按钮本身扩展开场（与「模拟」同构）。 */
    editButtonModifier: Modifier = Modifier,
    /** 「模拟」按钮的附加 modifier：点按钮进模拟页时，从按钮本身扩展开场。 */
    simulateButtonModifier: Modifier = Modifier,
) {
    var renameTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }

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
            .padding(horizontal = 16.dp)
            .padding(top = topPadding + 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (tracks.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "还没有路线",
                    summary = "点右上角「+」手绘一条，或点录制按钮走一段真实 GPS 轨迹。",
                    onClick = onCreateRoute,
                    endActions = { MiuixChevron() },
                )
            }
        }

        for (track in tracks) {
            val selected = track.id == activeTrackId
            // 卡片本身不再挂转场源：整卡按下会盖住按钮的源，
            // 编辑页就会「从整张卡」而不是「从编辑按钮」展开（实机反馈动画和模拟页不一致）。
            Card(modifier = Modifier.fillMaxWidth()) {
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
            text = "点卡片切换当前路线；选中后可编辑、模拟、重命名或删除。录制会追加为新路线，不再覆盖旧路线。",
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
    onTrackLoadSample: (GeoPoint) -> Unit,
    onTrackReplace: (Track) -> Unit,
    onSaveRoute: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var undoStack by remember { mutableStateOf(listOf<Track>()) }
    // 提示只描述「发生了什么」；「可撤销」由 undoStack 在渲染时实时派生。
    // 之前把「可撤销」写进文案字符串，撤销后提示不会跟着变（实机反馈③）。
    var notice by remember { mutableStateOf<EditorNotice?>(EditorNotice("点选处理方式后按「应用」生效")) }
    var pendingProcess by remember { mutableIntStateOf(-1) }
    var searchQuery by remember { mutableStateOf("") }
    var cameraTarget by remember { mutableStateOf<GeoPoint?>(null) }

    fun rememberCurrent() {
        undoStack = (undoStack + track).takeLast(20)
    }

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
        if (searchQuery.isNotBlank()) {
            LocationSearchHelper.search(context, searchQuery) { point, note ->
                if (point != null) {
                    cameraTarget = point
                    notice = EditorNotice("已定位：$note")
                } else {
                    notice = EditorNotice(note ?: "未找到目标地点")
                }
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
    val processingModes = listOf("加密", "圆角", "平滑", "简化")

    fun processWith(src: Track, index: Int): Track = when (index) {
        0 -> TrackGeometry.densify(src, 20.0, keepOriginal = true)
        1 -> TrackGeometry.roundCorners(src, 10.0, 45.0)
        2 -> TrackGeometry.smooth(src, 12.0, 6.0)
        else -> src.simplified(8.0)
    }

    // 预览按 (track, 选中项) 缓存：只有路线或选择变化才重算几何。
    val previewTrack = remember(track, pendingProcess) {
        if (pendingProcess < 0 || track.points.size < 2) {
            null
        } else {
            processWith(track, pendingProcess)
        }
    }
    val previewBefore = track.points.size
    val previewAfter = previewTrack?.points?.size

    fun applyPending() {
        val index = pendingProcess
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
        if (isRuntimeShaderSupported()) {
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
        AMapTrackView(
            track = track,
            modifier = Modifier
                .fillMaxSize()
                .then(if (mapBackdrop != null) Modifier.layerBackdrop(mapBackdrop) else Modifier),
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
                    notice = EditorNotice("已连接首末点闭合路线", undoable = true)
                } else {
                    rememberCurrent()
                    onTrackPointAdd(clicked)
                    // 加点后上一条操作提示已经过时；直接清掉，避免「已撤销一步」挂在地图上。
                    notice = null
                }
            },
        )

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
                    MiuixCircularBackButton(onClick = onBack)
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
                                    if (track.loop) append(" · 闭环")
                                },
                                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                                fontSize = 11.sp,
                                maxLines = 1,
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
                            // 与返回键同为 44dp；最小宽度兜住两个字，避免被裁成半个字。
                            minWidth = 76.dp,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .padding(horizontal = 10.dp),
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
                                            text = "搜地点 / 坐标…",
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
                            color = MiuixTheme.colorScheme.primary,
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
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = { undoLast() },
                            enabled = undoStack.isNotEmpty(),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Undo.toImageVector(),
                                contentDescription = "撤销",
                                tint = MiuixTheme.colorScheme.onSurface.copy(
                                    alpha = if (undoStack.isNotEmpty()) 0.9f else 0.3f,
                                ),
                            )
                        }
                        IconButton(
                            onClick = { clearTrack() },
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                                contentDescription = "清空路线",
                                tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = {
                                rememberCurrent()
                                val newLoop = !track.loop
                                onTrackToggleLoop(newLoop)
                                notice = EditorNotice(
                                    text = if (newLoop) "已设置为闭环" else "已切换为开放路线",
                                    undoable = true,
                                )
                            },
                            colors = if (track.loop) {
                                ButtonDefaults.buttonColors(
                                    color = MiuixTheme.colorScheme.secondaryContainer,
                                    contentColor = MiuixTheme.colorScheme.onSecondaryContainer,
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                        ) {
                            Text(
                                text = if (track.loop) "已闭环" else "闭环",
                                style = MiuixTheme.textStyles.button,
                                maxLines = 1,
                            )
                        }
                        TextButton(
                            text = "示例",
                            onClick = {
                                rememberCurrent()
                                pendingProcess = -1
                                onTrackLoadSample(currentEditorCenter(track))
                                notice = EditorNotice("已载入示例跑道", undoable = true)
                            },
                            colors = ButtonDefaults.textButtonColors(),
                        )
                    }

                    // 路线处理四项：Miuix 标准 Button，未选走默认 secondaryVariant 实底，
                    // 选中走 TabRow 同款 secondaryContainer 软底；不允许出现透明底按钮。
                    // 尺寸/圆角/内边距全部走 ButtonDefaults（58/40/16/13）。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        processingModes.forEachIndexed { index, label ->
                            val selected = pendingProcess == index
                            Button(
                                onClick = {
                                    // 再点一次同一个 = 取消选择，回到「原始」。
                                    pendingProcess = if (selected) -1 else index
                                },
                                modifier = Modifier.weight(1f),
                                minWidth = 0.dp,
                                colors = if (selected) {
                                    ButtonDefaults.buttonColors(
                                        color = MiuixTheme.colorScheme.secondaryContainer,
                                        contentColor = MiuixTheme.colorScheme.onBackground,
                                    )
                                } else {
                                    ButtonDefaults.buttonColors()
                                },
                            ) {
                                Text(
                                    text = label,
                                    style = MiuixTheme.textStyles.button,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val currentLabel = if (previewTrack != null) processingModes[pendingProcess] else null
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
                                        color = MiuixTheme.colorScheme.primary,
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
                                        color = MiuixTheme.colorScheme.primary,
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
                            AnnotatedString("选一种处理方式，点「应用」生效")
                        }
                        Text(
                            text = summary,
                            color = if (previewTrack != null) {
                                MiuixTheme.colorScheme.onSurface
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 19.sp,
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { applyPending() },
                            enabled = previewTrack != null,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = "应用",
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                    }
                }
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
    // 与返回键同高同圆角：44dp 胶囊、14sp/20sp 单行文字。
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
            MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurface
        },
    )
}
