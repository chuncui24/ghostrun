package com.ghostrun.app.ui.coui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.data.BackupStore
import com.ghostrun.app.ui.settings.SettingsActions
import com.ghostrun.core.io.GhostRunBackup
import com.ghostrun.core.io.BackupCodec
import com.ghostrun.core.io.toPreview
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置 → 备份与恢复（COUI / ColorOS 17 皮肤）。
 *
 * 结构与另外两套一致；视觉用 COUI-Kit 的 Group / Item / Dialog：
 * - 分组卡片：Group + Item + Divider；
 * - 危险项（清除全部本地数据）标题用 `CouiStatus.error` 红色；
 * - 恢复预览用 CouiContentDialog + CouiSwitchRow。
 */
@Composable
internal fun CouiBackupSection(actions: SettingsActions) {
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

    Group {
        CouiBackupItem(
            icon = Icons.Filled.Backup,
            title = "导出备份",
            summary = "设置、路线库、外观偏好等",
            onClick = { exportLauncher.launch(defaultBackupFileName()) },
        )
        Divider()
        CouiBackupItem(
            icon = Icons.Filled.SettingsBackupRestore,
            title = "从备份恢复",
            summary = "选择备份文件，挑选要恢复的内容",
            onClick = { importLauncher.launch(arrayOf("*/*")) },
        )
        Divider()
        CouiSwitchRow(
            title = "导出时剥离环境锚点",
            summary = "备份中的路线不携带 Wi-Fi / 基站快照（仅存本机，适合分享给他人前开启）",
            checked = stripEnvOnExport,
            onCheckedChange = { stripEnvOnExport = it },
        )
    }

    CouiBackupFootnote(
        "备份不包含：模拟运行状态、定位残留、权限授权与 LSPosed 开关。" +
            "恢复后设置立即生效；路线库会整体替换为备份中的内容。",
    )

    Group(title = "重置") {
        CouiBackupItem(
            icon = Icons.Filled.RestartAlt,
            title = "重置设置",
            summary = "只恢复默认设置，路线库与引导状态不动",
            onClick = { showResetConfirm = true },
        )
        Divider(startIndent = 60.dp, endIndent = 16.dp)
        CouiBackupItem(
            icon = Icons.Filled.DeleteOutline,
            title = "清除全部本地数据",
            summary = "设置、路线库、模拟状态与电脑配对都清除",
            titleColor = CouiStatus.error,
            onClick = { showClearConfirm = true },
        )
    }

    CouiBackupFootnote("两项都保留权限授权与已安装的 LSPosed 模块状态。")

    CouiConfirmDialog(
        visible = showResetConfirm,
        title = "重置设置？",
        message = "全部设置将恢复默认值，路线库、已导入的路线与首次启动引导状态会保留。",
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

    CouiConfirmDialog(
        visible = showClearConfirm,
        title = "清除全部本地数据？",
        message = "设置、路线库、模拟状态与电脑配对（含同步基线）都会被清除，此操作不可撤销。建议先停止模拟再清除。",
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

    pendingBackup?.let { backup ->
        CouiRestorePreviewDialog(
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
private fun CouiBackupItem(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    titleColor: Color? = null,
) {
    Item(
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (titleColor != null) titleColor else CouiTheme.colorScheme.accent,
                modifier = Modifier.size(CouiPageDefaults.iconSize),
            )
        },
        onClick = onClick,
        title = {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = titleColor ?: CouiTheme.colorScheme.onSurface,
            )
        },
        summary = {
            CouiText(
                text = summary,
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailing = { CouiChevron() },
    )
}

@Composable
private fun CouiBackupFootnote(text: String) {
    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 8.dp),
    ) {
        CouiText(
            text = text,
            kind = CouiTextKind.GroupFooter,
            color = CouiTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CouiRestorePreviewDialog(
    backup: GhostRunBackup,
    recognizableSettingCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (restoreSettings: Boolean, restoreTracks: Boolean) -> Unit,
) {
    val preview = backup.toPreview()
    val libraryProblem = BackupCodec.validateLibraryForRestore(backup)
    var restoreSettings by remember(backup) { mutableStateOf(recognizableSettingCount > 0) }
    var restoreTracks by remember(backup) { mutableStateOf(libraryProblem == null && backup.library.tracks.isNotEmpty()) }

    CouiContentDialog(
        visible = true,
        title = "从备份恢复",
        confirmLabel = "恢复",
        onConfirm = { onConfirm(restoreSettings, restoreTracks) },
        onDismiss = onDismiss,
        confirmEnabled = restoreSettings || restoreTracks,
        message = "备份时间：${formatBackupTime(preview.createdAt)}\n" +
            "来源版本：${preview.appVersion.ifBlank { "未知" }}\n" +
            "包含：${preview.trackCount} 条路线 · $recognizableSettingCount 项可恢复设置",
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (recognizableSettingCount > 0) {
                CouiSwitchRow(
                    title = "恢复设置",
                    checked = restoreSettings,
                    onCheckedChange = { restoreSettings = it },
                    summary = "配速、心率、定位拟真、外观与目标应用设置",
                )
            } else {
                CouiText(
                    text = "备份里没有本机可恢复的设置",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (libraryProblem == null) {
                CouiSwitchRow(
                    title = "恢复路线库",
                    checked = restoreTracks,
                    onCheckedChange = { restoreTracks = it },
                    summary = if (preview.trackCount == 0) {
                        "备份路线库为空——勾选后将清空本机全部路线"
                    } else {
                        "共 ${preview.trackCount} 条路线（整体替换当前路线库）"
                    },
                )
            } else {
                CouiText(
                    text = libraryProblem,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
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
