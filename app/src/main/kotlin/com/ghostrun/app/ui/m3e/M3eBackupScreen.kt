package com.ghostrun.app.ui.m3e

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.data.BackupStore
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.core.io.GhostRunBackup
import com.ghostrun.core.io.BackupCodec
import com.ghostrun.core.io.toPreview
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置 → 备份与恢复（MD3E 皮肤）。
 *
 * 结构与 Miuix 版一致：备份组 + 重置组；恢复前预览并勾选恢复范围。
 * 视觉上遵循 MD3E：24dp 圆角 Surface 分组、行高 56dp、危险操作用 error 文案。
 */
@Composable
internal fun M3eBackupSection(actions: SettingsActions) {
    val context = LocalContext.current
    val store = remember { BackupStore(context) }
    val scope = rememberCoroutineScope()

    var pendingBackup by remember { mutableStateOf<GhostRunBackup?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var stripEnvOnExport by remember { mutableStateOf(false) }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        // 整库编码 + 写盘可能是几十 MB，放在主线程会卡住界面；这里只切线程，UI 仍由主线程更新。
        scope.launch {
            // createBackup 在路线库解析失败时会抛错：必须一起包住，否则导出界面直接崩。
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val backup = store.createBackup(BuildConfig.VERSION_NAME, stripEnvAnchors = stripEnvOnExport)
                    store.exportBackup(uri, backup).getOrThrow()
                    backup
                }
            }
            result
                .onSuccess { backup ->
                    toast("备份已导出：${backup.library.tracks.size} 条路线 · ${backup.settings.size} 项设置")
                }
                .onFailure { toast("导出失败：${it.message ?: "无法写入文件"}") }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { store.readBackup(uri) }
            result
                .onSuccess { pendingBackup = it }
                .onFailure { toast("读取失败：${it.message ?: "不是有效的备份文件"}") }
        }
    }

    fun applyRestore(backup: GhostRunBackup, restoreSettings: Boolean, restoreTracks: Boolean) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                store.restore(backup, restoreSettings, restoreTracks)
            }
            result
                .onSuccess {
                    pendingBackup = null
                    actions.onReloadFromPreferences()
                    toast("已恢复备份")
                }
                .onFailure {
                    pendingBackup = null
                    toast("恢复失败：${it.message ?: "写入设置失败"}")
                }
        }
    }

    M3eCard(modifier = Modifier.fillMaxWidth()) {
        M3eRow(
            title = "导出备份",
            subtitle = "设置、路线库、外观偏好等",
            icon = Icons.Filled.Backup,
            onClick = { exportLauncher.launch(defaultBackupFileName()) },
            trailing = { M3eBackupChevron() },
        )
        M3eDivider()
        M3eRow(
            title = "从备份恢复",
            subtitle = "选择备份文件，挑选要恢复的内容",
            icon = Icons.Filled.SettingsBackupRestore,
            onClick = { importLauncher.launch(arrayOf("*/*")) },
            trailing = { M3eBackupChevron() },
        )
        M3eDivider()
        M3eRow(
            title = "导出时剥离环境锚点",
            subtitle = "备份中的路线不携带 Wi-Fi / 基站快照（仅存本机，适合分享给他人前开启）",
            onClick = { stripEnvOnExport = !stripEnvOnExport },
            trailing = {
                Switch(
                    checked = stripEnvOnExport,
                    onCheckedChange = { stripEnvOnExport = it },
                )
            },
        )
    }

    M3eBackupFootnote(
        "备份不包含：模拟运行状态、定位残留、权限授权与 LSPosed 开关。" +
            "恢复后设置立即生效；路线库会整体替换为备份中的内容。",
    )

    Text(
        text = "重置",
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = M3eSpace.d8, top = M3eSpace.d4),
    )

    M3eCard(modifier = Modifier.fillMaxWidth()) {
        M3eRow(
            title = "重置设置",
            subtitle = "只恢复默认设置，路线库与引导状态不动",
            icon = Icons.Filled.RestartAlt,
            onClick = { showResetConfirm = true },
        )
        M3eDivider()
        M3eRow(
            title = "清除全部本地数据",
            subtitle = "设置、路线库、模拟状态与电脑配对都清除",
            icon = Icons.Filled.DeleteOutline,
            onClick = { showClearConfirm = true },
        )
    }

    M3eBackupFootnote("两项都保留权限授权与已安装的 LSPosed 模块状态。")

    if (showResetConfirm) {
        M3eConfirmDialog(
            title = "重置设置？",
            text = "全部设置将恢复默认值，路线库、已导入的路线与首次启动引导状态会保留。",
            confirmLabel = "重置",
            onConfirm = {
                showResetConfirm = false
                store.resetSettings()
                    .onSuccess {
                        actions.onReloadFromPreferences()
                        toast("设置已重置")
                    }
                    .onFailure { toast("重置失败：${it.message ?: "写入设置失败"}") }
            },
            onDismiss = { showResetConfirm = false },
        )
    }

    if (showClearConfirm) {
        M3eConfirmDialog(
            title = "清除全部本地数据？",
            text = "设置、路线库、模拟状态与电脑配对（含同步基线）都会被清除，此操作不可撤销。建议先停止模拟再清除。",
            confirmLabel = "清除",
            destructive = true,
            onConfirm = {
                showClearConfirm = false
                store.clearAllData()
                    .onSuccess {
                        actions.onReloadFromPreferences()
                        toast("本地数据已清除")
                    }
                    .onFailure { toast("清除失败：${it.message ?: "写入设置失败"}") }
            },
            onDismiss = { showClearConfirm = false },
        )
    }

    pendingBackup?.let { backup ->
        M3eRestorePreviewDialog(
            backup = backup,
            recognizableSettingCount = BackupStore.recognizableSettingCount(backup),
            onDismiss = { pendingBackup = null },
            onConfirm = { restoreSettings, restoreTracks ->
                applyRestore(backup, restoreSettings, restoreTracks)
            },
        )
    }
}

@Composable
private fun M3eBackupChevron() {
    Icon(
        imageVector = Icons.Filled.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun M3eBackupFootnote(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = M3eSpace.d8),
    )
}

@Composable
private fun M3eRestorePreviewDialog(
    backup: GhostRunBackup,
    recognizableSettingCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (restoreSettings: Boolean, restoreTracks: Boolean) -> Unit,
) {
    val preview = backup.toPreview()
    val libraryProblem = BackupCodec.validateLibraryForRestore(backup)
    var restoreSettings by remember(backup) { mutableStateOf(recognizableSettingCount > 0) }
    var restoreTracks by remember(backup) { mutableStateOf(libraryProblem == null && backup.library.tracks.isNotEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(M3eRadius.hero),
        title = { Text(text = "从备份恢复", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(M3eSpace.d8)) {
                Text(
                    text = "备份时间：${formatBackupTime(preview.createdAt)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "来源版本：${preview.appVersion.ifBlank { "未知" }}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "包含：${preview.trackCount} 条路线 · $recognizableSettingCount 项可恢复设置",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = M3eSpace.d4),
                )

                if (recognizableSettingCount > 0) {
                    M3eBackupToggleRow(
                        title = "恢复设置",
                        subtitle = "配速、心率、定位拟真、外观与目标应用设置",
                        checked = restoreSettings,
                        onCheckedChange = { restoreSettings = it },
                    )
                } else {
                    Text(
                        text = "备份里没有本机可恢复的设置",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (libraryProblem == null) {
                    M3eBackupToggleRow(
                        title = "恢复路线库",
                        subtitle = if (preview.trackCount == 0) {
                            "备份路线库为空——勾选后将清空本机全部路线"
                        } else {
                            "共 ${preview.trackCount} 条路线（整体替换当前路线库）"
                        },
                        checked = restoreTracks,
                        onCheckedChange = { restoreTracks = it },
                    )
                } else {
                    Text(
                        text = libraryProblem,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(restoreSettings, restoreTracks) },
                enabled = restoreSettings || restoreTracks,
            ) {
                Text("恢复")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun M3eBackupToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = M3eSpace.d4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun defaultBackupFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    return "GhostRun-backup-$stamp.json"
}

private fun formatBackupTime(timestamp: Long): String {
    if (timestamp <= 0L) return "未知"
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(timestamp))
}
