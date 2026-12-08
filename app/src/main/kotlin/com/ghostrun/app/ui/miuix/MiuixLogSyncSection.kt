package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.app.log.LogSyncController
import com.ghostrun.app.ui.logs.LogSyncField
import com.ghostrun.app.ui.logs.LogSyncFormat
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * 「日志与 WebDAV」子页（Miuix）。
 *
 * 结构与其它设置子页一致：一组配置行 + 一组动作行 + 一组状态行，全部是 [BasicComponent]。
 * 配置值不直接放输入框（HyperOS 设置里也是「点开弹窗改」），沿用 [MiuixInputDialog]。
 */
@Composable
internal fun MiuixLogSyncSection() {
    val state by LogSyncController.state.collectAsState()
    var editing by remember { mutableStateOf<LogSyncField?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "服务器地址",
                    summary = LogSyncFormat.valueOrUnset(state.serverUrl),
                    onClick = { editing = LogSyncField.URL },
                )
                BasicComponent(
                    title = "用户名",
                    summary = LogSyncFormat.valueOrUnset(state.username),
                    onClick = { editing = LogSyncField.USERNAME },
                )
                BasicComponent(
                    title = "密码",
                    summary = LogSyncFormat.mask(state.password),
                    onClick = { editing = LogSyncField.PASSWORD },
                )
                BasicComponent(
                    title = "远端目录",
                    summary = LogSyncFormat.valueOrUnset(state.remotePath, "（服务器根目录）"),
                    onClick = { editing = LogSyncField.REMOTE_PATH },
                )
                SwitchPreference(
                    checked = state.autoUpload,
                    onCheckedChange = LogSyncController::setAutoUpload,
                    title = "模拟结束后自动上传",
                    summary = "模拟停止时自动归档并上传一次",
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "测试连接",
                    summary = if (state.busy) "进行中…" else "校验地址、账号与目录权限",
                    onClick = { LogSyncController.testConnection() },
                )
                BasicComponent(
                    title = "立即归档并上传",
                    summary = "本地日志 ${state.localFiles} 个 · ${LogSyncFormat.bytes(state.localBytes)}",
                    onClick = { LogSyncController.uploadNow() },
                )
                BasicComponent(
                    title = "刷新远端列表",
                    summary = LogSyncFormat.remoteSummary(state.remoteFiles.size),
                    onClick = { LogSyncController.refreshRemote() },
                )
                BasicComponent(
                    title = "清空本地日志",
                    summary = "只删本地日志目录，不影响远端归档",
                    onClick = { LogSyncController.clearLocalLogs() },
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = "最近一次结果",
                    summary = state.message.ifBlank { "还没有操作过" },
                )
                BasicComponent(
                    title = "最近成功上传",
                    summary = LogSyncFormat.time(state.lastSyncAt),
                )
                state.remoteFiles.take(8).forEach { file ->
                    BasicComponent(
                        title = file.name,
                        summary = "${LogSyncFormat.bytes(file.size)} · ${file.lastModified.ifBlank { "未知时间" }}",
                    )
                }
            }
        }
    }

    // 弹窗常驻组合，用 show 控制显隐，保留退场动画。
    MiuixInputDialog(
        show = editing == LogSyncField.URL,
        title = LogSyncField.URL.title,
        label = LogSyncField.URL.hint,
        initialValue = state.serverUrl,
        onDismissRequest = { editing = null },
        onConfirm = {
            LogSyncController.setServerUrl(it)
            editing = null
        },
    )
    MiuixInputDialog(
        show = editing == LogSyncField.USERNAME,
        title = LogSyncField.USERNAME.title,
        label = LogSyncField.USERNAME.hint,
        initialValue = state.username,
        onDismissRequest = { editing = null },
        onConfirm = {
            LogSyncController.setUsername(it)
            editing = null
        },
    )
    MiuixInputDialog(
        show = editing == LogSyncField.PASSWORD,
        title = LogSyncField.PASSWORD.title,
        label = LogSyncField.PASSWORD.hint,
        initialValue = state.password,
        onDismissRequest = { editing = null },
        onConfirm = {
            LogSyncController.setPassword(it)
            editing = null
        },
    )
    MiuixInputDialog(
        show = editing == LogSyncField.REMOTE_PATH,
        title = LogSyncField.REMOTE_PATH.title,
        label = LogSyncField.REMOTE_PATH.hint,
        initialValue = state.remotePath,
        onDismissRequest = { editing = null },
        onConfirm = {
            LogSyncController.setRemotePath(it)
            editing = null
        },
    )
}
