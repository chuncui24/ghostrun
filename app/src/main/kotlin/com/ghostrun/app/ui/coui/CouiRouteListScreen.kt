package com.ghostrun.app.ui.coui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material3.Icon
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
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 路径页：ColorOS 的「页头 + 两个胶囊 + 白卡分组」。
 *
 * 与 MD3E 路径页的结构差异：
 * - 每条路线是一张 **独立白卡**（标题/摘要/操作都在这张卡里），不是同一张卡片的列表；
 * - 操作区是「主操作整行胶囊 + 三个文字按钮」，不是 MD3E 的四段连接式按钮组；
 * - 删除是纯文字危险操作，不做红底大按钮，符合 ColorOS 的克制用法。
 */
@Composable
internal fun CouiRouteListScreen(
    tracks: List<Track>,
    activeTrackId: String?,
    onCreateRoute: () -> Unit,
    onSelectTrack: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onOpenSimulate: (String) -> Unit,
    onOpenRecord: () -> Unit,
    onRenameTrack: (String, String) -> Unit,
    onDeleteTrack: (String) -> Unit,
    scrollState: ScrollState = rememberScrollState(),
) {
    var renameTarget by remember { mutableStateOf<Track?>(null) }
    var deleteTarget by remember { mutableStateOf<Track?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 96.dp),
    ) {
        CouiPageTitle(
            title = "路径",
            subtitle = "共 ${tracks.size} 条路线",
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiDimen.pagePadding)
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CouiPrimaryButton(
                text = "新建路线",
                onClick = onCreateRoute,
                modifier = Modifier.weight(1f),
            )
            CouiSecondaryButton(
                text = "录制轨迹",
                onClick = onOpenRecord,
                modifier = Modifier.weight(1f),
            )
        }

        if (tracks.isEmpty()) {
            CouiGroup {
                CouiRow(
                    title = "还没有路线",
                    summary = "点「新建路线」在地图上画一条，或「录制轨迹」采集真实 GPS。",
                )
            }
        } else {
            tracks.forEach { track ->
                val selected = track.id == activeTrackId
                CouiGroup(
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    CouiRow(
                        title = track.name.ifBlank { "未命名路线" },
                        summary = buildString {
                            append(track.points.size)
                            append(" 点 · ")
                            append(if (track.loop) "闭环" else "开环")
                            append(" · ")
                            append(String.format(Locale.US, "%.1f m", track.lengthMeters()))
                        },
                        onClick = { onSelectTrack(track.id) },
                        trailing = {
                            if (selected) {
                                Row(
                                    modifier = Modifier
                                        .background(
                                            color = CouiTheme.colorScheme.accent.copy(alpha = 0.12f),
                                            shape = CircleShape,
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = CouiTheme.colorScheme.accent,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = "当前",
                                        style = CouiType.caption,
                                        color = CouiTheme.colorScheme.accent,
                                    )
                                }
                            }
                        },
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CouiDimen.rowPaddingH)
                            .height(1.dp)
                            .background(CouiTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CouiDimen.rowPaddingH, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        CouiPrimaryButton(
                            text = "模拟这条路线",
                            onClick = { onOpenSimulate(track.id) },
                            enabled = track.isUsable(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CouiTextButton(
                                text = "编辑",
                                onClick = { onOpenEditor(track.id) },
                            )
                            CouiTextButton(
                                text = "重命名",
                                onClick = { renameTarget = track },
                            )
                            CouiTextButton(
                                text = "删除",
                                onClick = { deleteTarget = track },
                                danger = true,
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(CouiDimen.sectionGap))
    }

    renameTarget?.let { target ->
        CouiInputDialog(
            title = "重命名路线",
            label = "路线名称",
            initialValue = target.name,
            confirmLabel = "确定",
            onConfirm = { newName ->
                onRenameTrack(target.id, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        CouiConfirmDialog(
            title = "删除路线？",
            message = "将删除「${target.name.ifBlank { "未命名路线" }}」，此操作不可撤销。",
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
