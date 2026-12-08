package com.ghostrun.app.ui.m3e

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Switch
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

/**
 * 「日志与 WebDAV」子页（MD3E）。
 *
 * 行组件全部走 [M3eRow]，与其它设置子页同构；配置值点击后用 [M3eInputDialog] 改。
 */
@Composable
internal fun M3eLogSyncSection() {
    val state by LogSyncController.state.collectAsState()
    var editing by remember { mutableStateOf<LogSyncField?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(M3eSpace.d10),
    ) {
        M3eCard {
            M3eRow(
                title = "服务器地址",
                subtitle = LogSyncFormat.valueOrUnset(state.serverUrl),
                onClick = { editing = LogSyncField.URL },
            )
            M3eDivider()
            M3eRow(
                title = "用户名",
                subtitle = LogSyncFormat.valueOrUnset(state.username),
                onClick = { editing = LogSyncField.USERNAME },
            )
            M3eDivider()
            M3eRow(
                title = "密码",
                subtitle = LogSyncFormat.mask(state.password),
                onClick = { editing = LogSyncField.PASSWORD },
            )
            M3eDivider()
            M3eRow(
                title = "远端目录",
                subtitle = LogSyncFormat.valueOrUnset(state.remotePath, "（服务器根目录）"),
                onClick = { editing = LogSyncField.REMOTE_PATH },
            )
            M3eDivider()
            M3eRow(
                title = "模拟结束后自动上传",
                subtitle = "模拟停止时自动归档并上传一次",
                onClick = { LogSyncController.setAutoUpload(!state.autoUpload) },
                trailing = {
                    Switch(
                        checked = state.autoUpload,
                        onCheckedChange = LogSyncController::setAutoUpload,
                    )
                },
            )
        }

        M3eCard {
            M3eRow(
                title = "测试连接",
                subtitle = if (state.busy) "进行中…" else "校验地址、账号与目录权限",
                onClick = { LogSyncController.testConnection() },
            )
            M3eDivider()
            M3eRow(
                title = "立即归档并上传",
                subtitle = "本地日志 ${state.localFiles} 个 · ${LogSyncFormat.bytes(state.localBytes)}",
                onClick = { LogSyncController.uploadNow() },
            )
            M3eDivider()
            M3eRow(
                title = "刷新远端列表",
                subtitle = LogSyncFormat.remoteSummary(state.remoteFiles.size),
                onClick = { LogSyncController.refreshRemote() },
            )
            M3eDivider()
            M3eRow(
                title = "清空本地日志",
                subtitle = "只删本地日志目录，不影响远端归档",
                onClick = { LogSyncController.clearLocalLogs() },
            )
        }

        M3eCard {
            M3eRow(
                title = "最近一次结果",
                subtitle = state.message.ifBlank { "还没有操作过" },
            )
            M3eDivider()
            M3eRow(
                title = "最近成功上传",
                subtitle = LogSyncFormat.time(state.lastSyncAt),
            )
            state.remoteFiles.take(8).forEach { file ->
                M3eDivider()
                M3eRow(
                    title = file.name,
                    subtitle = "${LogSyncFormat.bytes(file.size)} · ${file.lastModified.ifBlank { "未知时间" }}",
                )
            }
        }
    }

    // 关闭时整个弹窗离开组合，下次打开重新按当前值初始化。
    editing?.let { field ->
        val initial = when (field) {
            LogSyncField.URL -> state.serverUrl
            LogSyncField.USERNAME -> state.username
            LogSyncField.PASSWORD -> state.password
            LogSyncField.REMOTE_PATH -> state.remotePath
        }
        M3eInputDialog(
            title = field.title,
            initialValue = initial,
            label = field.hint,
            confirmLabel = "确定",
            onConfirm = { value ->
                when (field) {
                    LogSyncField.URL -> LogSyncController.setServerUrl(value)
                    LogSyncField.USERNAME -> LogSyncController.setUsername(value)
                    LogSyncField.PASSWORD -> LogSyncController.setPassword(value)
                    LogSyncField.REMOTE_PATH -> LogSyncController.setRemotePath(value)
                }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}
