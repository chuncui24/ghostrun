package com.ghostrun.app.ui.m3e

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import java.util.Locale

/**
 * MD3E 路径页，结构对齐 Miuix：
 * - 顶栏放大标题，右侧「新建 / 录制」两个图标动作；
 * - 每条路线一张卡片，点击切换当前路线；
 * - 只有当前路线展开操作行：编辑、模拟为实心药丸，重命名 / 删除为图标按钮。
 *
 * 不再把四个动作塞进所有卡片（旧版的连接式按钮组会让列表看起来像一排控制台）。
 */
@Composable
internal fun M3eRouteListScreen(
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
    scrollState: ScrollState,
) {
    var renameTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }
    // 与列表 Arrangement.spacedBy(M3eSpace.d10) 保持一致，让位距离才准确。
    val reorder = rememberRouteReorderState(
        tracks = tracks,
        onMove = onMoveTrack,
        spacing = M3eSpace.d10,
        scrollState = scrollState,
    )
    val displayTracks = reorder.items

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .routeReorderContainer(reorder)
            .padding(horizontal = M3eSpace.d20)
            .padding(top = M3eSpace.d16, bottom = M3eSpace.d24),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
    ) {
        M3eLargeHeader(
            title = "路径",
            subtitle = if (displayTracks.isEmpty()) "还没有路线" else "共 ${displayTracks.size} 条路线",
            trailing = {
                M3eIconButton(
                    icon = Icons.Filled.FileOpen,
                    contentDescription = "导入 GPX / TCX",
                    onClick = onImportClick,
                )
                M3eIconButton(
                    icon = Icons.Filled.Add,
                    contentDescription = "新建路线",
                    onClick = onCreateRoute,
                )
                M3eIconButton(
                    icon = Icons.Filled.FiberManualRecord,
                    contentDescription = "录制轨迹",
                    onClick = onOpenRecord,
                )
            },
        )

        if (displayTracks.isEmpty()) {
            M3eCard {
                M3eRow(
                    title = "还没有路线",
                    subtitle = "点右上角「+」手绘一条，或点录制按钮走一段真实 GPS 轨迹。",
                )
            }
        }

        displayTracks.forEachIndexed { index, track ->
            val selected = track.id == activeTrackId
            M3eCard(
                modifier = Modifier.routeReorderItem(reorder, index),
                onClick = { onSelectTrack(track.id) },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(M3eSpace.d18),
                    verticalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "当前路线",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = track.name.ifBlank { "未命名路线" },
                            color = MaterialTheme.colorScheme.onSurface,
                            style = LocalTextStyle.current.merge(M3eType.subtitle),
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Text(
                                text = "当前",
                                color = MaterialTheme.colorScheme.primary,
                                style = LocalTextStyle.current.merge(M3eType.bodySmall),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                    ) {
                        Text(
                            text = "${track.points.size} 点 · " + (if (track.loop) "闭环" else "开环"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.bodySmall),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f m", track.lengthMeters()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.bodySmall),
                        )
                    }
                    if (selected) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = M3eSpace.d2),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(M3eSpace.d8),
                        ) {
                            M3ePillButton(
                                text = "编辑",
                                onClick = { onOpenEditor(track.id) },
                                primary = true,
                                modifier = Modifier.weight(1f),
                            )
                            M3ePillButton(
                                text = "模拟",
                                onClick = { onOpenSimulate(track.id) },
                                enabled = track.isUsable(),
                                modifier = Modifier.weight(1f),
                            )
                            M3eIconButton(
                                icon = Icons.Filled.Edit,
                                contentDescription = "重命名",
                                onClick = { renameTarget = track },
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            M3eIconButton(
                                icon = Icons.Filled.Delete,
                                contentDescription = "删除",
                                onClick = { deleteTarget = track },
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "长按卡片可拖动排序；点卡片切换当前路线，选中后可编辑、模拟、重命名或删除。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(M3eType.caption),
            modifier = Modifier.padding(horizontal = M3eSpace.d4),
        )
        Spacer(modifier = Modifier.height(M3eSpace.d96))
    }

    renameTarget?.let { target ->
        M3eInputDialog(
            title = "重命名路线",
            initialValue = target.name,
            label = "路线名称",
            confirmLabel = "确定",
            confirmEnabled = { it.isNotBlank() },
            onConfirm = { newName ->
                onRenameTrack(target.id, newName.trim())
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        M3eConfirmDialog(
            title = "删除路线？",
            text = "将删除「${target.name.ifBlank { "未命名路线" }}」，此操作不可撤销。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                onDeleteTrack(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}
