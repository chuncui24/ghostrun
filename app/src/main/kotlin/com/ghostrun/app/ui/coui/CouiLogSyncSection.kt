package com.ghostrun.app.ui.coui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ghostrun.app.log.LogSyncController
import com.ghostrun.app.ui.logs.LogSyncField
import com.ghostrun.app.ui.logs.LogSyncFormat
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/**
 * 「日志与 WebDAV」子页（COUI）。
 *
 * 用官方 `Group` / `Item` / `Divider` 拼分组卡，配置值点击后用 [CouiInputDialog] 改。
 */
@Composable
internal fun CouiLogSyncSection() {
    val state by LogSyncController.state.collectAsState()
    var editing by remember { mutableStateOf<LogSyncField?>(null) }
    val summaryColor = CouiTheme.colorScheme.onSurfaceVariant

    Column(modifier = Modifier.fillMaxWidth()) {
        Group(footer = "配置只保存在本机；上传时才会连接服务器。") {
            Item(
                onClick = { editing = LogSyncField.URL },
                title = { CouiText(text = "服务器地址", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = LogSyncFormat.valueOrUnset(state.serverUrl),
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
                trailing = { CouiChevron() },
            )
            Divider()
            Item(
                onClick = { editing = LogSyncField.USERNAME },
                title = { CouiText(text = "用户名", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = LogSyncFormat.valueOrUnset(state.username),
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
                trailing = { CouiChevron() },
            )
            Divider()
            Item(
                onClick = { editing = LogSyncField.PASSWORD },
                title = { CouiText(text = "密码", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = LogSyncFormat.mask(state.password),
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
                trailing = { CouiChevron() },
            )
            Divider()
            Item(
                onClick = { editing = LogSyncField.REMOTE_PATH },
                title = { CouiText(text = "远端目录", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = LogSyncFormat.valueOrUnset(state.remotePath, "（服务器根目录）"),
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
                trailing = { CouiChevron() },
            )
            Divider()
            CouiSwitchRow(
                title = "模拟结束后自动上传",
                summary = "模拟停止时自动归档并上传一次",
                checked = state.autoUpload,
                onCheckedChange = LogSyncController::setAutoUpload,
            )
        }

        Group {
            Item(
                onClick = { LogSyncController.testConnection() },
                title = { CouiText(text = "测试连接", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = if (state.busy) "进行中…" else "校验地址、账号与目录权限",
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
            )
            Divider()
            Item(
                onClick = { LogSyncController.uploadNow() },
                title = { CouiText(text = "立即归档并上传", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = "本地日志 ${state.localFiles} 个 · ${LogSyncFormat.bytes(state.localBytes)}",
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
            )
            Divider()
            Item(
                onClick = { LogSyncController.refreshRemote() },
                title = { CouiText(text = "刷新远端列表", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = LogSyncFormat.remoteSummary(state.remoteFiles.size),
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
            )
            Divider()
            Item(
                onClick = { LogSyncController.clearLocalLogs() },
                title = { CouiText(text = "清空本地日志", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = "只删本地日志目录，不影响远端归档",
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
            )
        }

        Group(footer = "最近成功上传：${LogSyncFormat.time(state.lastSyncAt)}") {
            Item(
                title = { CouiText(text = "最近一次结果", kind = CouiTextKind.ItemTitle) },
                summary = {
                    CouiText(
                        text = state.message.ifBlank { "还没有操作过" },
                        kind = CouiTextKind.ItemSummary,
                        color = summaryColor,
                    )
                },
            )
            state.remoteFiles.take(8).forEach { file ->
                Divider()
                Item(
                    title = { CouiText(text = file.name, kind = CouiTextKind.ItemTitle) },
                    summary = {
                        CouiText(
                            text = "${LogSyncFormat.bytes(file.size)} · ${file.lastModified.ifBlank { "未知时间" }}",
                            kind = CouiTextKind.ItemSummary,
                            color = summaryColor,
                        )
                    },
                )
            }
        }
    }

    // 主干版 CouiInputDialog 没有 visible 参数：显隐由「是否组合」决定，
    // 因此这里按 editing 分支挂载，而不是常驻组合 + visible 控制。
    when (editing) {
        LogSyncField.URL -> CouiInputDialog(
            title = LogSyncField.URL.title,
            label = LogSyncField.URL.hint,
            initialValue = state.serverUrl,
            confirmLabel = "确定",
            onConfirm = {
                LogSyncController.setServerUrl(it)
                editing = null
            },
            onDismiss = { editing = null },
        )

        LogSyncField.USERNAME -> CouiInputDialog(
            title = LogSyncField.USERNAME.title,
            label = LogSyncField.USERNAME.hint,
            initialValue = state.username,
            confirmLabel = "确定",
            onConfirm = {
                LogSyncController.setUsername(it)
                editing = null
            },
            onDismiss = { editing = null },
        )

        LogSyncField.PASSWORD -> CouiInputDialog(
            title = LogSyncField.PASSWORD.title,
            label = LogSyncField.PASSWORD.hint,
            initialValue = state.password,
            confirmLabel = "确定",
            onConfirm = {
                LogSyncController.setPassword(it)
                editing = null
            },
            onDismiss = { editing = null },
        )

        LogSyncField.REMOTE_PATH -> CouiInputDialog(
            title = LogSyncField.REMOTE_PATH.title,
            label = LogSyncField.REMOTE_PATH.hint,
            initialValue = state.remotePath,
            confirmLabel = "确定",
            onConfirm = {
                LogSyncController.setRemotePath(it)
                editing = null
            },
            onDismiss = { editing = null },
        )

        null -> Unit
    }
}
