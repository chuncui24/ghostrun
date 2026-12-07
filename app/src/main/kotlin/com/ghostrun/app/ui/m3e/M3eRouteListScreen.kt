package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.ghostrun.core.route.Track
import java.util.Locale

/**
 * MD3E 路径列表：多路线卡片 + 新建/编辑/模拟/重命名/删除。
 *
 * 之前 m3e 的路径页只有一个 track，多路线能力只在 Miuix 侧有；
 * 这里补齐同样的功能，但样式完全是 Material 3（卡片 24dp 圆角、药丸按钮、行内文字按钮）。
 */
@Composable
internal fun M3eRouteListScreen(
    tracks: List<Track>,
    activeTrackId: String?,
    onCreateRoute: () -> Unit,
    onSelectTrack: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onOpenSimulate: (String) -> Unit,
    onOpenRecord: () -> Unit,
    onRenameTrack: (String, String) -> Unit,
    onDeleteTrack: (String) -> Unit,
    scrollState: ScrollState,
) {
    var renameTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = M3eSpace.d20)
            .padding(top = M3eSpace.d16, bottom = M3eSpace.d24),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
    ) {
        M3eLargeHeader(
            title = "路径",
            subtitle = if (tracks.isEmpty()) "还没有路线" else "共 ${tracks.size} 条路线",
        )

        Spacer(modifier = Modifier.height(M3eSpace.d6))

        Row(horizontalArrangement = Arrangement.spacedBy(M3eSpace.d10)) {
            M3ePillButton(
                text = "新建路线",
                icon = Icons.Filled.Add,
                onClick = onCreateRoute,
                primary = true,
                modifier = Modifier.weight(1f),
            )
            M3ePillButton(
                text = "录制轨迹",
                icon = Icons.Filled.FiberManualRecord,
                onClick = onOpenRecord,
                modifier = Modifier.weight(1f),
            )
        }

        if (tracks.isEmpty()) {
            M3eCard {
                M3eRow(
                    title = "还没有路线",
                    subtitle = "点上面的「新建路线」手绘一条，或用「录制轨迹」采集真实 GPS 轨迹。",
                )
            }
        }

        tracks.forEach { track ->
            val selected = track.id == activeTrackId
            M3eCard(onClick = { onSelectTrack(track.id) }) {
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
                        Text(
                            text = String.format(Locale.US, "%.1f m", track.lengthMeters()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.bodySmall),
                        )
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
                        if (selected) M3eCurrentBadge()
                    }
                    // M3 表达性的连接式按钮组：编辑 / 模拟 / 重命名 / 删除 连成一条分段胶囊。
                    // 模拟是主操作（primary 实心），删除走 errorContainer，其余为 filled tonal。
                    M3eConnectedActions(
                        actions = listOf(
                            M3eActionButton(
                                label = "编辑",
                                icon = Icons.Filled.Edit,
                                onClick = { onOpenEditor(track.id) },
                            ),
                            M3eActionButton(
                                label = "模拟",
                                icon = Icons.Filled.PlayArrow,
                                emphasis = M3eActionEmphasis.Filled,
                                enabled = track.isUsable(),
                                onClick = { onOpenSimulate(track.id) },
                            ),
                            M3eActionButton(
                                label = "重命名",
                                icon = Icons.Filled.DriveFileRenameOutline,
                                onClick = { renameTarget = track },
                            ),
                            M3eActionButton(
                                label = "删除",
                                icon = Icons.Filled.Delete,
                                emphasis = M3eActionEmphasis.Danger,
                                onClick = { deleteTarget = track },
                            ),
                        ),
                    )
                }
            }
        }

        Text(
            text = "点卡片切换当前路线；选中后可编辑、模拟、重命名或删除。",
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

@Composable
private fun M3eCurrentBadge() {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            text = "当前",
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = LocalTextStyle.current.merge(M3eType.caption),
        )
    }
}
