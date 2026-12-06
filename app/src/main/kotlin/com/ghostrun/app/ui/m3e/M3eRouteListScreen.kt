package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
            M3eCard(
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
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
                        Text(
                            text = String.format(Locale.US, "%.1f m", track.lengthMeters()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = LocalTextStyle.current.merge(M3eType.bodySmall),
                        )
                    }
                    Text(
                        text = "${track.points.size} 点 · " + (if (track.loop) "闭环" else "开环") +
                            (if (selected) " · 当前" else ""),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = LocalTextStyle.current.merge(M3eType.bodySmall),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(M3eSpace.d4),
                    ) {
                        M3eTextAction(
                            text = "编辑",
                            icon = Icons.Filled.Edit,
                            onClick = { onOpenEditor(track.id) },
                            modifier = Modifier.weight(1f),
                        )
                        M3eTextAction(
                            text = "模拟",
                            icon = Icons.Filled.PlayArrow,
                            enabled = track.isUsable(),
                            onClick = { onOpenSimulate(track.id) },
                            modifier = Modifier.weight(1f),
                        )
                        M3eTextAction(
                            text = "重命名",
                            onClick = { renameTarget = track },
                            modifier = Modifier.weight(1f),
                        )
                        M3eTextAction(
                            text = "删除",
                            icon = Icons.Filled.Delete,
                            onClick = { deleteTarget = track },
                            modifier = Modifier.weight(1f),
                        )
                    }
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
        M3eRenameDialog(
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenameTrack(target.id, newName)
                renameTarget = null
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(M3eRadius.hero),
            title = { Text("删除路线？", fontWeight = FontWeight.SemiBold) },
            text = {
                Text("将删除「${target.name.ifBlank { "未命名路线" }}」，此操作不可撤销。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTrack(target.id)
                        deleteTarget = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun M3eTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    enabled: Boolean = true,
) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.size(M3eSpace.d4))
        }
        Text(text = text, style = LocalTextStyle.current.merge(M3eType.bodySmall))
    }
}

@Composable
private fun M3eRenameDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(M3eRadius.hero),
        title = { Text("重命名路线", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("路线名称") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
