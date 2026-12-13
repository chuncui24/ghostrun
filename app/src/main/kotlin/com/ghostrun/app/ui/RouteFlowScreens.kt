package com.ghostrun.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.m3e.M3eConfirmDialog
import com.ghostrun.app.ui.m3e.M3eIconButton
import com.ghostrun.app.ui.m3e.M3ePillButton
import com.ghostrun.app.ui.m3e.M3eRadius
import com.ghostrun.app.ui.m3e.M3eSpace
import com.ghostrun.app.ui.m3e.M3eStatus
import com.ghostrun.app.ui.m3e.M3eType
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.ui.map.MapPlaceResult
import com.ghostrun.app.ui.map.MapPlaceSearchSheet
import com.ghostrun.app.ui.map.TrackMapView
import com.ghostrun.app.ui.miuix.LocationSearchHelper
import com.ghostrun.app.ui.scope.rememberScopeProcessActions
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackGeometry
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.PrecheckSeverity
import com.ghostrun.core.sim.SettingsMath
import com.ghostrun.core.sim.SimulationConfig
import com.ghostrun.core.sim.SimulationPrecheck
import com.ghostrun.core.sim.SimulationPrecheckReport
import java.util.Locale

/**
 * MD3E 路径编辑页。
 *
 * 地图铺满整页；顶部只留一张圆角面板（返回 + 标题/摘要 + 保存 + 搜索/底图切换），
 * 底部只留一张圆角面板（撤销/清空/闭环/示例 + 四种轨迹处理）。
 * 不再把页头、说明气泡、两排按钮拆成五六块浮层。
 */
@Composable
fun RouteEditorScreen(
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
    var searchOpen by remember { mutableStateOf(false) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<MapPlaceResult>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var cameraTarget by remember { mutableStateOf<GeoPoint?>(null) }
    val context = LocalContext.current

    fun rememberCurrent() {
        undoStack = (undoStack + track).takeLast(20)
    }

    // 路线处理改成两段式：点标签只算「预览」，点「应用」才真正改路线。
    // 原来是点选即执行，手滑点到「圆角」就会立刻削掉路线尖角，只能靠撤销找回。
    val processingModes = listOf("加密", "圆角", "平滑", "简化")

    fun processWith(src: Track, index: Int): Track = when (index) {
        0 -> TrackGeometry.densify(src, 20.0, keepOriginal = true)
        1 -> TrackGeometry.roundCorners(src, 10.0, 45.0)
        2 -> TrackGeometry.smooth(src, 12.0, 6.0)
        else -> src.simplified(8.0)
    }

    // 预览按 (track, 选中项) 缓存：只有路线或选择变化才重算几何。
    val previewTrack = remember(track, selectedProcess) {
        if (selectedProcess < 0 || track.points.size < 2) {
            null
        } else {
            processWith(track, selectedProcess)
        }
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
        // 应用完回到「未选」，避免选中态继续声称「当前就是简化/圆角」。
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

    Box(modifier = Modifier.fillMaxSize()) {
        TrackMapView(
            track = track,
            satelliteMap = satelliteMap,
            modifier = Modifier.fillMaxSize(),
            cameraTarget = cameraTarget,
            onMapClick = { clicked ->
                val first = track.points.firstOrNull()
                val last = track.points.lastOrNull()
                // 与 Miuix / COUI 一致：只有「未闭环 + 点在首点极近处（<= 12m）+ 远离末点（> 25m）」才闭合。
                // 原来这里既没有 25m 的末点保护、阈值也放宽到 20m，并且已闭环时再点首点会直接解除闭环，
                // 而解除/闭合都不入撤销栈 —— 手滑点一下就改掉路线且找不回来。
                val nearFirst = first != null && track.points.size >= 3 &&
                    Geo.distanceMeters(clicked, first.toGeo()) <= 12.0 &&
                    (last == null || Geo.distanceMeters(clicked, last.toGeo()) > 25.0)
                if (nearFirst && !track.loop) {
                    rememberCurrent()
                    onTrackToggleLoop(true)
                    processingNote = "已连接首末点闭合路线，可点撤销恢复"
                } else {
                    rememberCurrent()
                    onTrackPointAdd(clicked)
                    // 加点后上一条操作提示已经过时；直接清掉，避免「已清空路线，可点撤销恢复」挂在地图上。
                    processingNote = null
                }
            },
        )

        if (searchOpen) {
            MapPlaceSearchSheet(
                theme = AppUiTheme.MD3E,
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

        M3eMapPanel(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                M3eIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "路线编辑",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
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
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onConfirm != null) {
                    M3ePillButton(
                        text = "保存",
                        onClick = onConfirm,
                        primary = true,
                        modifier = Modifier.width(88.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                M3eSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onSearch = { doSearch() },
                    modifier = Modifier.weight(1f),
                )
                M3eMapLayerChip(
                    satelliteMap = satelliteMap,
                    onToggle = onToggleSatelliteMap,
                )
            }
        }

        M3eMapPanel(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            processingNote?.let { note ->
                Text(
                    text = note,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                M3eIconButton(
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
                M3eIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "清空路线",
                    onClick = {
                        // 清空不可逆，必须先入撤销栈。
                        rememberCurrent()
                        onTrackClear()
                        processingNote = "已清空路线，可点撤销恢复"
                    },
                )
                M3ePillButton(
                    text = if (track.loop) "已闭环" else "闭环",
                    onClick = {
                        rememberCurrent()
                        onTrackToggleLoop(!track.loop)
                    },
                    primary = track.loop,
                    modifier = Modifier.weight(1f),
                )
                M3ePillButton(
                    text = "400m 跑道",
                    onClick = {
                        rememberCurrent()
                        onTrackLoadSample(currentEditorCenter(track))
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            // 路线处理是两段式：点标签只算预览（不动路线），点「应用」才真正执行。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                processingModes.forEachIndexed { index, label ->
                    FilterChip(
                        selected = selectedProcess == index,
                        onClick = {
                            // 再点一次同一个标签 = 取消选择，回到「未选」。
                            selectedProcess = if (selectedProcess == index) -1 else index
                        },
                        label = {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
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
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                M3ePillButton(
                    text = "应用",
                    onClick = { applyPending() },
                    enabled = previewTrack != null,
                    primary = true,
                    horizontalPadding = 16.dp,
                )
            }
        }
    }
}

/**
 * MD3E 路径模拟页。
 *
 * 与编辑页共用同一套地图视图和同一张「顶部面板 + 底部面板」结构：
 * - 顶部：返回 + 路线模拟 + 路线名/状态 + 底图切换；
 * - 底部：5 项实时状态 + 参数选项 + 滑条 + 授权提示 + 启动/暂停/继续/停止。
 * 地图不再缺席，实时模拟位置通过 [AMapTrackView] 的 currentLocation 绘制。
 */
@Composable
fun RouteSimulateScreen(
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
    val scopeActions = rememberScopeProcessActions()
    // 镜头是否跟随当前模拟点；用户一拖地图就自动停跟随，避免和用户抢镜头。
    var followLocation by remember { mutableStateOf(true) }
    // 启动前联合检查：Miuix / COUI 两侧早就有，MD3E 之前直接 onStart()，
    // 路线有跳变、境外点、步频与速度不匹配时没有任何提示。
    var precheckReport by remember { mutableStateOf<SimulationPrecheckReport?>(null) }

    fun requestStart() {
        val report = SimulationPrecheck.inspect(track, config)
        if (report.isClean) {
            onStart()
        } else {
            precheckReport = report
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        TrackMapView(
            track = track,
            currentLocation = currentLocation,
            satelliteMap = satelliteMap,
            followTarget = if (followLocation) currentLocation else null,
            onUserInteract = { followLocation = false },
            modifier = Modifier.fillMaxSize(),
        )

        M3eMapPanel(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(M3eSpace.d12),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d10),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                M3eIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "路线模拟",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = LocalTextStyle.current.merge(M3eType.panelTitle),
                    )
                    val statusText = when {
                        running -> "运行中"
                        paused -> "已暂停"
                        else -> "未启动"
                    }
                    Text(
                        text = track.name.ifBlank { "未命名路线" } + " · " + statusText,
                        color = when {
                            running -> MaterialTheme.colorScheme.primary
                            paused -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = LocalTextStyle.current.merge(M3eType.caption),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                M3eMapLayerChip(
                    satelliteMap = satelliteMap,
                    onToggle = onToggleSatelliteMap,
                )
                M3eFollowChip(
                    following = followLocation,
                    onToggle = { followLocation = !followLocation },
                )
            }
        }

        M3eMapPanel(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(M3eSpace.d12),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d4),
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
                M3eStat("里程", distText, Modifier.weight(1f))
                M3eStat("步数", stepCount.toString(), Modifier.weight(1f))
                M3eStat("步频", cadenceText, Modifier.weight(1f))
                M3eStat("心率", hrText, Modifier.weight(1f))
                M3eStat("圈数", loopText, Modifier.weight(1f))
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            M3eSpeedCurve(
                speedHistory = speedHistory,
                targetSpeedMps = config.targetSpeedMps,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d6),
            ) {
                tabs.forEachIndexed { index, label ->
                    FilterChip(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        label = {
                            Text(
                                text = label,
                                style = LocalTextStyle.current.merge(M3eType.caption),
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(M3eRadius.chip),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    )
                }
            }

            when (selectedTab) {
                0 -> M3eParamSlider(
                    title = "速度",
                    valueText = String.format(Locale.US, "%.2f m/s", config.targetSpeedMps),
                    fraction = config.sliderFromSpeed(config.targetSpeedMps),
                ) { fraction ->
                    val newSpeed = config.speedFromSlider(fraction)
                    val newCadence = config.cadenceForSpeed(newSpeed)
                    onConfigChange(
                        config.copy(
                            pacingMode = PacingMode.SPEED,
                            targetSpeedMps = newSpeed,
                            baseCadenceSpm = newCadence,
                        ),
                    )
                }
                1 -> M3eParamSlider(
                    title = "步频",
                    valueText = String.format(Locale.US, "%.0f 步/分", config.baseCadenceSpm),
                    // 与设置页同一套取值范围（60~200）：原来这里写死 120~200，
                    // 设置页存下来的低步频在模拟页会被钳成 0 且一拖就跳到 120 以上。
                    fraction = SettingsMath.cadenceFraction(config.baseCadenceSpm),
                ) { fraction ->
                    val newCadence = SettingsMath.cadenceFromFraction(fraction)
                    val newSpeed = config.speedForCadence(newCadence)
                    onConfigChange(
                        config.copy(
                            pacingMode = PacingMode.CADENCE,
                            baseCadenceSpm = newCadence,
                            targetSpeedMps = newSpeed,
                        ),
                    )
                }
                2 -> M3eParamSlider(
                    title = "步幅",
                    valueText = String.format(Locale.US, "%.2f m", config.strideMeters),
                    fraction = ((config.strideMeters - 0.5) / 1.0).coerceIn(0.0, 1.0),
                ) { fraction ->
                    val newStride = 0.5 + 1.0 * fraction
                    val newSpeed = config.baseCadenceSpm / 60.0 * newStride
                    onConfigChange(
                        config.copy(
                            strideMeters = newStride,
                            targetSpeedMps = newSpeed,
                        ),
                    )
                }
                else -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "真实跑步联动",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
                            )
                            Text(
                                text = "按手机真实步频驱动虚拟跑步；需授予「身体活动」权限。",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = LocalTextStyle.current.merge(M3eType.captionSmall),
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

                    // 联动打开后才出现的三个细项：Miuix 侧早就有，MD3E 之前只有总开关，
                    // 联动比例 / 断流阈值 / 回退策略只能去设置页或别的皮肤里改。
                    if (config.pacingMode == PacingMode.LINKED) {
                        M3eParamSlider(
                            title = "联动比例",
                            valueText = String.format(Locale.US, "%.2fx", config.linkRatio),
                            fraction = ((config.linkRatio - 0.5) / 2.5).coerceIn(0.0, 1.0),
                        ) { f ->
                            val stepped = (Math.round((0.5 + 2.5 * f) * 10.0) / 10.0).coerceIn(0.5, 3.0)
                            onConfigChange(config.copy(linkRatio = stepped))
                        }
                        M3eParamSlider(
                            title = "空闲停跑阈值",
                            valueText = String.format(Locale.US, "%.0f s", config.linkIdleTimeoutSec),
                            fraction = ((config.linkIdleTimeoutSec - 1.0) / 9.0).coerceIn(0.0, 1.0),
                        ) { f ->
                            val stepped = Math.round(1.0 + 9.0 * f).toDouble().coerceIn(1.0, 10.0)
                            onConfigChange(config.copy(linkIdleTimeoutSec = stepped))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "传感器不可用时回退固定配速",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = LocalTextStyle.current.merge(M3eType.bodySmall),
                            )
                            Switch(
                                checked = config.linkFallbackToConfig,
                                onCheckedChange = { on ->
                                    onConfigChange(config.copy(linkFallbackToConfig = on))
                                },
                            )
                        }

                        Text(
                            text = String.format(Locale.US, "真实步频 %.0f 步/分", cadenceSpm),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.captionSmall),
                        )
                    }
                }
            }

            if (!mockPermission) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "模拟位置未授权",
                        color = MaterialTheme.colorScheme.error,
                        style = LocalTextStyle.current.merge(M3eType.captionSmall),
                        modifier = Modifier.weight(1f),
                    )
                    M3ePillButton(
                        text = "去授权",
                        onClick = onRequestMockPermission,
                        horizontalPadding = M3eSpace.d16,
                    )
                }
            }

            if (running || paused) {
                if (scopeActions.primary != null) {
                    M3ePillButton(
                        text = if (scopeActions.busy) "正在打开…" else "打开目标应用",
                        onClick = scopeActions.launchPrimary,
                        enabled = !scopeActions.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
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
                M3ePillButton(
                    text = primaryText,
                    onClick = {
                        when {
                            running -> onPause()
                            paused -> onResume()
                            else -> requestStart()
                        }
                    },
                    primary = true,
                    enabled = primaryEnabled,
                    modifier = Modifier.weight(1f),
                )
                M3ePillButton(
                    text = "停止",
                    onClick = onStop,
                    enabled = running || paused,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // 组合期直接读 precheckReport：点击写入后本帧就会重组成弹窗（与 Miuix 侧同口径）。
    precheckReport?.let { report ->
        val blocking = report.hasBlockingErrors
        M3eConfirmDialog(
            title = if (blocking) "无法启动模拟" else "模拟前检查提醒",
            text = "路线 " + report.trackReport.pointCount + " 点 · 总长 " +
                String.format(Locale.US, "%.1f m", report.trackReport.lengthMeters),
            confirmLabel = if (blocking) "返回调整" else "仍要启动",
            dismissLabel = if (blocking) "关闭" else "返回调整",
            onConfirm = {
                precheckReport = null
                if (!blocking) onStart()
            },
            onDismiss = { precheckReport = null },
            extraContent = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                ) {
                    report.issues.forEach { issue ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = M3eSpace.d6)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (issue.severity == PrecheckSeverity.ERROR) {
                                            M3eStatus.error
                                        } else {
                                            M3eStatus.warning
                                        },
                                    ),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = issue.title,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
                                )
                                Text(
                                    text = issue.detail,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = LocalTextStyle.current.merge(M3eType.captionSmall),
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun M3eMapPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(M3eRadius.hero),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(M3eSpace.d12),
            verticalArrangement = Arrangement.spacedBy(M3eSpace.d8),
            content = content,
        )
    }
}

@Composable
private fun M3eSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(42.dp)
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = "搜索",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(18.dp)
                .clickable { onSearch() },
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            textStyle = TextStyle(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
            ),
            decorationBox = { innerTextField ->
                if (query.isEmpty()) {
                    Text(
                        text = "搜地点 / 坐标…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                }
                innerTextField()
            },
        )
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "清除",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onQueryChange("") },
            )
        }
    }
}

@Composable
private fun M3eMapLayerChip(
    satelliteMap: Boolean,
    onToggle: () -> Unit,
) {
    FilterChip(
        selected = satelliteMap,
        onClick = onToggle,
        label = {
            Text(
                text = if (satelliteMap) "卫星图" else "标准图",
                style = LocalTextStyle.current.merge(M3eType.captionSmall),
                maxLines = 1,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Layers,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        },
        shape = RoundedCornerShape(M3eRadius.chip),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    )
}

@Composable
private fun M3eFollowChip(
    following: Boolean,
    onToggle: () -> Unit,
) {
    FilterChip(
        selected = following,
        onClick = onToggle,
        label = {
            Text(
                text = if (following) "跟随" else "自由",
                style = LocalTextStyle.current.merge(M3eType.captionSmall),
                maxLines = 1,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.MyLocation,
                contentDescription = "跟随当前模拟位置",
                modifier = Modifier.size(16.dp),
            )
        },
        shape = RoundedCornerShape(M3eRadius.chip),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    )
}

@Composable
private fun M3eStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.captionSmall),
        )
    }
}

@Composable
private fun M3eParamSlider(
    title: String,
    valueText: String,
    fraction: Double,
    onFractionChange: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d4)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
            )
            Text(
                text = valueText,
                color = MaterialTheme.colorScheme.primary,
                style = LocalTextStyle.current.merge(M3eType.bodyEmphasis),
            )
        }
        Slider(
            value = fraction.toFloat().coerceIn(0f, 1f),
            onValueChange = { onFractionChange(it.toDouble()) },
        )
    }
}

/** MD3E 版实时速度曲线：与 Miuix 侧的 SpeedCurveStrip 同源数据，补齐两套主题的能力差。 */
@Composable
private fun M3eSpeedCurve(speedHistory: List<Double>, targetSpeedMps: Double) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val guideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d4)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "速度变化曲线",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.merge(M3eType.captionSmall),
            )
            Text(
                text = speedHistory.lastOrNull()?.let {
                    String.format(Locale.US, "%.2f m/s · %.1f km/h", it, it * 3.6)
                } ?: String.format(Locale.US, "目标 %.2f m/s", targetSpeedMps),
                color = MaterialTheme.colorScheme.primary,
                style = LocalTextStyle.current.merge(M3eType.captionSmallEmphasis),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val plotH = (h - 8.dp.toPx()).coerceAtLeast(1f)
                val histMax = speedHistory.maxOrNull() ?: targetSpeedMps
                val maxY = maxOf(histMax * 1.15, targetSpeedMps * 1.25, 1.0)
                fun yFor(v: Double): Float =
                    4.dp.toPx() + plotH * (1f - (v / maxY).toFloat().coerceIn(0f, 1f))

                drawLine(
                    color = guideColor,
                    start = Offset(0f, yFor(targetSpeedMps)),
                    end = Offset(w, yFor(targetSpeedMps)),
                    strokeWidth = 1.dp.toPx(),
                )
                if (speedHistory.size >= 2) {
                    val stepX = w / (speedHistory.size - 1).toFloat()
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, yFor(speedHistory.first()))
                        speedHistory.forEachIndexed { idx, v ->
                            if (idx > 0) lineTo(idx * stepX, yFor(v))
                        }
                    }
                    drawPath(
                        path = path,
                        color = primaryColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            if (speedHistory.isEmpty()) {
                Text(
                    text = "开始模拟后实时绘制速度曲线",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    style = LocalTextStyle.current.merge(M3eType.captionSmall),
                )
            }
        }
    }
}
