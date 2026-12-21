package com.ghostrun.app.ui.miuix

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置 → 备份与恢复（Miuix 皮肤）。
 *
 * 页面结构对齐系统设置里的「备份」分组：
 * - 备份组：导出备份 / 从备份恢复（SAF 选文件，恢复前先预览并挑内容）；
 * - 重置组：重置设置（保留路线库）/ 清除全部本地数据（红色，全部清空）。
 *
 * 所有写盘逻辑在 [BackupStore]，本文件只负责文件选择、弹窗与提示。
 */
@Composable
internal fun MiuixBackupSection(actions: SettingsActions) {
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
                    toast(
                        "备份已导出：${backup.library.tracks.size} 条路线 · ${backup.settings.size} 项设置",
                    )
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

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BackupRow(
                icon = Icons.Filled.Backup,
                title = "导出备份",
                subtitle = "设置、路线库、外观偏好等",
                onClick = { exportLauncher.launch(defaultBackupFileName()) },
            )
            BackupRow(
                icon = Icons.Filled.SettingsBackupRestore,
                title = "从备份恢复",
                subtitle = "选择备份文件，挑选要恢复的内容",
                onClick = { importLauncher.launch(arrayOf("*/*")) },
            )
            SwitchPreference(
                title = "导出时剥离环境锚点",
                summary = "备份中的路线不携带 Wi-Fi / 基站快照（仅存本机，适合分享给他人前开启）",
                checked = stripEnvOnExport,
                onCheckedChange = { stripEnvOnExport = it },
            )
        }
    }

    BackupFootnote(
        "备份不包含：模拟运行状态、定位残留、权限授权与 LSPosed 开关。" +
            "恢复后设置立即生效；路线库会整体替换为备份中的内容。",
    )

    Text(
        text = "重置",
        color = MiuixTheme.colorScheme.primary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp),
    )

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BackupRow(
                icon = Icons.Filled.RestartAlt,
                title = "重置设置",
                subtitle = "只恢复默认设置，路线库与引导状态不动",
                onClick = { showResetConfirm = true },
            )
            BackupRow(
                icon = Icons.Filled.DeleteOutline,
                title = "清除全部本地数据",
                subtitle = "设置、路线库、模拟状态与电脑配对都清除",
                destructive = true,
                onClick = { showClearConfirm = true },
            )
        }
    }

    BackupFootnote("两项都保留权限授权与已安装的 LSPosed 模块状态。")

    MiuixConfirmDialog(
        show = showResetConfirm,
        title = "重置设置？",
        message = "全部设置将恢复默认值，路线库、已导入的路线与首次启动引导状态会保留。",
        confirmText = "重置",
        onDismissRequest = { showResetConfirm = false },
        onConfirm = {
            showResetConfirm = false
            store.resetSettings()
                .onSuccess {
                    actions.onReloadFromPreferences()
                    toast("设置已重置")
                }
                .onFailure { toast("重置失败：${it.message ?: "写入设置失败"}") }
        },
    )

    MiuixConfirmDialog(
        show = showClearConfirm,
        title = "清除全部本地数据？",
        message = "设置、路线库、模拟状态与电脑配对（含同步基线）都会被清除，此操作不可撤销。建议先停止模拟再清除。",
        confirmText = "清除",
        destructive = true,
        onDismissRequest = { showClearConfirm = false },
        onConfirm = {
            showClearConfirm = false
            store.clearAllData()
                .onSuccess {
                    actions.onReloadFromPreferences()
                    toast("本地数据已清除")
                }
                .onFailure { toast("清除失败：${it.message ?: "写入设置失败"}") }
        },
    )

    pendingBackup?.let { backup ->
        MiuixRestorePreviewDialog(
            backup = backup,
            recognizableSettingCount = BackupStore.recognizableSettingCount(backup),
            onDismiss = { pendingBackup = null },
            onConfirm = { restoreSettings, restoreTracks ->
                applyRestore(backup, restoreSettings, restoreTracks)
            },
        )
    }
}

/** 设置行：图标 + 标题 + 副标题 + chevron；[destructive] 用错误色（清除类操作）。 */
@Composable
private fun BackupRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        summary = subtitle,
        onClick = onClick,
        startAction = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (destructive) {
                    MiuixTheme.colorScheme.error
                } else {
                    MiuixTheme.colorScheme.primary
                },
                modifier = Modifier.size(24.dp),
            )
        },
        endActions = {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

/** 分组说明小字：和系统设置页的 footer 同一字号与颜色。 */
@Composable
private fun BackupFootnote(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 14.sp,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

/**
 * 恢复预览：先展示备份的来源信息，再让用户勾选「恢复设置 / 恢复路线库」。
 *
 * 默认只勾选备份里确实有内容的部分：没有设置的旧备份不会把「恢复设置」置灰成可用，
 * 没有路线的备份同理。
 */
@Composable
private fun MiuixRestorePreviewDialog(
    backup: GhostRunBackup,
    recognizableSettingCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (restoreSettings: Boolean, restoreTracks: Boolean) -> Unit,
) {
    val preview = backup.toPreview()
    val libraryProblem = BackupCodec.validateLibraryForRestore(backup)
    var restoreSettings by remember(backup) {
        mutableStateOf(recognizableSettingCount > 0)
    }
    var restoreTracks by remember(backup) {
        mutableStateOf(libraryProblem == null && backup.library.tracks.isNotEmpty())
    }

    GlassDialog(
        show = true,
        title = "从备份恢复",
        backdrop = null,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "备份时间：${formatBackupTime(preview.createdAt)}",
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 14.sp,
            )
            Text(
                text = "来源版本：${preview.appVersion.ifBlank { "未知" }}",
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 14.sp,
            )
            Text(
                text = "包含：${preview.trackCount} 条路线 · $recognizableSettingCount 项可恢复设置",
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            if (recognizableSettingCount > 0) {
                SwitchPreference(
                    checked = restoreSettings,
                    onCheckedChange = { restoreSettings = it },
                    title = "恢复设置",
                    summary = "配速、心率、定位拟真、外观与目标应用设置",
                )
            } else {
                Text(
                    text = "备份里没有本机可恢复的设置",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 14.sp,
                )
            }
            if (libraryProblem == null) {
                SwitchPreference(
                    checked = restoreTracks,
                    onCheckedChange = { restoreTracks = it },
                    title = "恢复路线库",
                    summary = if (preview.trackCount == 0) {
                        "备份路线库为空——勾选后将清空本机全部路线"
                    } else {
                        "共 ${preview.trackCount} 条路线（整体替换当前路线库）"
                    },
                )
            } else {
                Text(
                    text = libraryProblem,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 14.sp,
                )
            }

            MiuixDialogActions(
                confirmText = "恢复",
                confirmEnabled = restoreSettings || restoreTracks,
                onDismiss = onDismiss,
                onConfirm = { onConfirm(restoreSettings, restoreTracks) },
            )
        }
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
