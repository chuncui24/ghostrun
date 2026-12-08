package com.ghostrun.app.ui.coui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.core.route.Track
import com.ghostrun.app.ui.common.rememberRouteReorderState
import com.ghostrun.app.ui.common.routeReorderContainer
import com.ghostrun.app.ui.common.routeReorderItem
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路径页，结构对齐 Miuix：
 * - 顶栏放「新建路线 / 录制轨迹」两个图标动作，不再在正文里堆两枚大按钮；
 * - 每条路线是一张 Group 卡，点击即切换当前路线；
 * - 只有当前路线在卡内展开一条操作行：编辑、模拟、重命名、删除。
 *
 * 这样和 Miuix 路径页的「先选路径，再决定动作」是同一套交互，
 * 但按钮、卡片、颜色仍全部使用 COUI 自己的组件。
 */
@Composable
internal fun CouiRouteListScreen(
    tracks: List<Track>,
    activeTrackId: String?,
    onCreateRoute: () -> Unit,
    onImportClick: () -> Unit = {},
    onSelectTrack: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onOpenSimulate: (String) -> Unit,
    onOpenRecord: () -> Unit,
    onRenameTrack: (String, String) -> Unit,
    onDeleteTrack: (String) -> Unit,
    /** 长按拖拽排序：把第 from 条移到第 to 条（移动后的下标）。 */
    onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
    scrollState: ScrollState = rememberScrollState(),
) {
    var renameTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }
    // COUI 的路线 Group 直接相邻，没有 Arrangement.spacedBy；间距按 0 计。
    val reorder = rememberRouteReorderState(
        tracks = tracks,
        onMove = onMoveTrack,
        spacing = 0.dp,
        scrollState = scrollState,
    )
    val displayTracks = reorder.items

    CouiPageScaffold(
        title = "路径",
        large = true,
        actions = {
            // 与 Miuix / MD3E 同序：先导入，再录制，最后新建。
            CouiTopBarAction(
                icon = Icons.Filled.FileOpen,
                contentDescription = "导入 GPX / TCX",
                onClick = onImportClick,
            )
            Spacer(Modifier.width(10.dp))
            CouiTopBarAction(
                icon = Icons.Filled.FiberManualRecord,
                contentDescription = "录制轨迹",
                onClick = onOpenRecord,
            )
            Spacer(Modifier.width(10.dp))
            CouiTopBarAction(
                icon = CouiIcons.Filled.Add,
                contentDescription = "新建路线",
                onClick = onCreateRoute,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .couiVerticalScroll(scrollState)
                .routeReorderContainer(reorder)
                .padding(bottom = 112.dp),
        ) {
            if (displayTracks.isEmpty()) {
                Group(footer = "点右上角「新建路线」手绘一条，或点录制按钮采集真实 GPS 轨迹。") {
                    Item(
                        onClick = onCreateRoute,
                        title = { CouiText(text = "还没有路线", kind = CouiTextKind.ItemTitle) },
                        summary = {
                            CouiText(
                                text = "新建后可编辑轨迹、调整参数并开始模拟。",
                                kind = CouiTextKind.ItemSummary,
                                color = CouiTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailing = { CouiChevron() },
                    )
                }
            } else {
                displayTracks.forEachIndexed { index, track ->
                    val selected = track.id == activeTrackId
                    Group(modifier = Modifier.routeReorderItem(reorder, index)) {
                        Item(
                            onClick = { onSelectTrack(track.id) },
                            icon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "当前路线",
                                        tint = CouiTheme.colorScheme.accent,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            title = {
                                CouiText(
                                    text = track.name.ifBlank { "未命名路线" },
                                    kind = CouiTextKind.ItemTitle,
                                    maxLines = 1,
                                )
                            },
                            summary = {
                                CouiText(
                                    text = buildString {
                                        append(track.points.size)
                                        append(" 点 · ")
                                        append(if (track.loop) "闭环" else "开环")
                                        append(" · ")
                                        append(String.format(Locale.US, "%.1f m", track.lengthMeters()))
                                    },
                                    kind = CouiTextKind.ItemSummary,
                                    color = CouiTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            trailing = {
                                if (selected) {
                                    CouiText(
                                        text = "当前",
                                        kind = CouiTextKind.ItemValue,
                                        color = CouiTheme.colorScheme.accent,
                                    )
                                } else {
                                    CouiChevron()
                                }
                            },
                        )
                        if (selected) {
                            Divider(startIndent = 16.dp, endIndent = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    text = "编辑",
                                    onClick = { onOpenEditor(track.id) },
                                    style = CouiButtonStyle.Primary,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    text = "模拟",
                                    onClick = { onOpenSimulate(track.id) },
                                    enabled = track.isUsable(),
                                    style = CouiButtonStyle.Secondary,
                                    modifier = Modifier.weight(1f),
                                )
                                CouiIconButton(
                                    icon = CouiIcons.Filled.Pen,
                                    contentDescription = "重命名",
                                    onClick = { renameTarget = track },
                                    tint = CouiTheme.colorScheme.accent,
                                )
                                CouiIconButton(
                                    icon = CouiIcons.Filled.Delete,
                                    contentDescription = "删除",
                                    onClick = { deleteTarget = track },
                                    tint = CouiStatus.error,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            CouiText(
                text = "长按卡片可拖动排序；点卡片切换当前路线，选中后可编辑、模拟、重命名或删除。录制会追加为新路线，不覆盖旧路线。",
                kind = CouiTextKind.GroupFooter,
                color = CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            )
        }
    }

    CouiInputDialog(
        visible = renameTarget != null,
        title = "重命名路线",
        placeholder = "路线名称",
        initialValue = renameTarget?.name.orEmpty(),
        confirmLabel = "保存",
        confirmEnabled = { it.isNotBlank() },
        onConfirm = { newName ->
            val target = renameTarget ?: return@CouiInputDialog
            onRenameTrack(target.id, newName)
            renameTarget = null
        },
        onDismiss = { renameTarget = null },
    )

    CouiConfirmDialog(
        visible = deleteTarget != null,
        title = "删除路线？",
        message = "将删除「${deleteTarget?.name?.ifBlank { "未命名路线" } ?: ""}」，此操作不可撤销。",
        confirmLabel = "删除",
        destructive = true,
        onConfirm = {
            val target = deleteTarget ?: return@CouiConfirmDialog
            onDeleteTrack(target.id)
            deleteTarget = null
        },
        onDismiss = { deleteTarget = null },
    )
}
