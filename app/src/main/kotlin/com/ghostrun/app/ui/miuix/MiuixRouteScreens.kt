package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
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
 * 每张路线卡是 [Card] + [BasicComponent]，选中态用左侧对勾 + 行尾「当前」，
 * 展开的操作按钮用 2×2 的 Miuix [Button]（实心灰底/主色），保证每个按钮可见且标签不换行。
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
    bottomPadding: Dp = 24.dp,
    /** 路线卡片的附加 modifier（miuix-nav 的 navTransitionSource 无缝过渡源）。 */
    trackCardModifier: Modifier = Modifier,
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
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = bottomPadding),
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
            Card(modifier = Modifier.fillMaxWidth().then(trackCardModifier)) {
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
                    // 2×2 的实心按钮组：每个按钮都有自己的灰色底，标签不再被挤到换行。
                    // 之前用 4 个等宽透明 TextButton，实机上既看不到按钮、重命名还会折行。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowActionButton(text = "编辑", primary = true) { onOpenEditor(track.id) }
                            RowActionButton(text = "模拟", enabled = track.isUsable()) {
                                onOpenSimulate(track.id)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RowActionButton(text = "重命名") { renameTarget = track }
                            RowActionButton(text = "删除") { deleteTarget = track }
                        }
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
    onClick: () -> Unit,
) {
    MiuixOs4Button(
        text = text,
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f),
        role = if (primary) {
            top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary
        } else {
            top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Normal
        },
        minHeight = 50.dp,
    )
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
    // 初始没有任何处理方式被选中，路线就是「原始」状态，提示语要配合这一点：
    // 之前 TabRow 的 0 号位天生带选中态，看着像「加密已执行」，所以它才靠这句提示解释。
    var processingNote by remember { mutableStateOf<String?>("点选处理方式后按「应用」生效，可撤销") }
    var pendingProcess by remember { mutableIntStateOf(-1) }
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

    // 路线处理改成两段式：点按钮只算「预览」，点「应用」才真正改路线。
    //
    // 原来用 Miuix TabRow 做单选 + 点选即执行，两个问题叠在一起：
    //   1. 点选即执行，手滑就削掉路线尖角，只能靠撤销找回；
    //   2. TabRow 的选中索引不允许「无选中」，而库内部是把 index 原样丢给
    //      LazyListState.scrollToItem / animateScrollToItem，没有任何钳制
    //      （TabRowConfig.scrollToSelected 的字节码已核实），传 -1 是否安全取决于
    //      Compose 内部实现，不赌它。
    // 所以改用四个可反选的 TextButton 承载「选中/未选」语义，索引恒不越界。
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
    val previewText = previewTrack?.let { after ->
        processingModes[pendingProcess] + "：" + track.points.size + " → " + after.points.size + " 点"
    }

    fun applyPending() {
        val index = pendingProcess
        val processed = previewTrack ?: return
        rememberCurrent()
        onTrackReplace(processed)
        processingNote = processingModes[index] + " " + track.points.size + " -> " + processed.points.size + " 点，可撤销"
        // 应用完回到「未选」，避免选中态继续声称「当前就是简化/圆角」。
        pendingProcess = -1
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

        // 顶部操作栏：返回键并入面板，一张玻璃卡承载标题/摘要/保存 + 搜索/底图。
        MiuixGlassPanel(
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
                        MiuixOs4Button(
                            text = "保存",
                            onClick = {
                                processingNote = "路线已保存 (${track.points.size} 点)"
                                onSaveRoute?.invoke()
                            },
                            role = GlassDialogButtonRole.Primary,
                            minHeight = 36.dp,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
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
                            modifier = Modifier.height(34.dp),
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
            processingNote?.let {
                Card {
                    Text(
                        text = it,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            MiuixGlassPanel(
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = {
                                if (undoStack.isNotEmpty()) {
                                    onTrackReplace(undoStack.last())
                                    undoStack = undoStack.dropLast(1)
                                }
                            },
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
                            onClick = {
                                // 清空是不可逆的大动作，必须先入撤销栈，否则误触后「撤销」救不回来。
                                rememberCurrent()
                                onTrackClear()
                                processingNote = "已清空路线，可点撤销恢复"
                            },
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                                contentDescription = "清空路线",
                                tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                            )
                        }
                        TextButton(
                            text = if (track.loop) "已闭环" else "闭环",
                            onClick = {
                                rememberCurrent()
                                val newLoop = !track.loop
                                onTrackToggleLoop(newLoop)
                                processingNote = if (newLoop) "已设置为闭环" else "已切换为开放路线"
                            },
                            colors = if (track.loop) {
                                ButtonDefaults.textButtonColorsPrimary()
                            } else {
                                ButtonDefaults.textButtonColors()
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            text = "示例",
                            onClick = {
                                rememberCurrent()
                                onTrackLoadSample(currentEditorCenter(track))
                            },
                        )
                    }
                    // 路线处理：四个可反选按钮 + 预览 + 「应用」。选中只预览，不立刻改路线。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        processingModes.forEachIndexed { index, label ->
                            TextButton(
                                text = label,
                                onClick = {
                                    // 再点一次同一个 = 取消选择，回到「原始」。
                                    pendingProcess = if (pendingProcess == index) -1 else index
                                },
                                modifier = Modifier.weight(1f),
                                minWidth = 0.dp,
                                minHeight = 34.dp,
                                insideMargin = PaddingValues(horizontal = 0.dp),
                                colors = if (pendingProcess == index) {
                                    ButtonDefaults.textButtonColorsPrimary()
                                } else {
                                    ButtonDefaults.textButtonColors()
                                },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = previewText ?: "选一种处理方式，点「应用」生效",
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "应用",
                            onClick = { applyPending() },
                            enabled = previewTrack != null,
                            minHeight = 34.dp,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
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
    Button(
        onClick = onToggle,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(),
        cornerRadius = 20.dp,
        minHeight = 34.dp,
        insideMargin = PaddingValues(horizontal = 10.dp),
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
            modifier = Modifier.padding(start = 5.dp),
        )
    }
}
