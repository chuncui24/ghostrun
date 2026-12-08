package com.ghostrun.app.ui.import

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ghostrun.core.io.TrackImport
import com.ghostrun.core.io.TrackImportException
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackProfile
import com.ghostrun.core.sim.SimulationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

/**
 * 导入流程弹窗按主题分流。
 *
 * MIUIX / COUI 不能复用 Material3 `AlertDialog`：那会在两套皮肤里弹出 Material 风格的居中卡片，
 * 与 GlassDialog / COUI Dialog 的圆角、按钮和遮罩都不一致（实机反馈）。MD3E 才走 Material3。
 */
enum class TrackImportDialogStyle { MATERIAL, MIUIX, COUI }

/**
 * 导入流程的状态与启动入口。
 *
 * 拆成 controller + [TrackImportDialogs] 两步，是因为三套主题的主题壳不在同一个组合位置：
 * MIUIX 的 `MiuixTheme` / COUI 的 `CouiScope` 都在 MainScreen 中段，而顶栏按钮所在的
 * `RouteHost` 局部函数定义在主题壳之前。弹窗必须组合在主题壳内部，否则 GlassDialog /
 * COUI Dialog 拿不到配色与材质；所以 launcher 在外面创建，弹窗由各自主壳在内部渲染。
 */
@Stable
class TrackImportController internal constructor() {
    internal var pending by mutableStateOf<ImportedFile?>(null)
    internal var errorMessage by mutableStateOf<String?>(null)
    internal var importTrack: (Track) -> Unit = {}
    private var launchPicker: () -> Unit = {}

    /** 打开 SAF 文件选择器。 */
    fun launch() = launchPicker()

    internal fun bindLauncher(block: () -> Unit) {
        launchPicker = block
    }
}

@Composable
fun rememberTrackImportController(
    onImportTrack: (Track) -> Unit,
): TrackImportController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { TrackImportController() }
    controller.importTrack = onImportTrack

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { readTrackFromUri(context, uri) }
            }
            result.onSuccess { controller.pending = it }
            result.onFailure { controller.errorMessage = importErrorMessage(it) }
        }
    }
    controller.bindLauncher { launcher.launch(arrayOf("*/*")) }
    return controller
}

/**
 * 渲染导入确认框与失败提示。
 *
 * 必须由各主题在**自己的主题壳内部**调用（MIUIX 在 `MiuixTheme` 内、COUI 在 `CouiScope` 内）；
 * MD3E 在根 `MaterialTheme` 内即可。
 */
@Composable
fun TrackImportDialogs(
    controller: TrackImportController,
    config: SimulationConfig,
    dialogStyle: TrackImportDialogStyle = TrackImportDialogStyle.MATERIAL,
) {
    controller.pending?.let { file ->
        when (dialogStyle) {
            TrackImportDialogStyle.MATERIAL -> MaterialImportConfirmDialog(
                file = file,
                config = config,
                onConfirm = { track ->
                    controller.importTrack(track)
                    controller.pending = null
                },
                onDismiss = { controller.pending = null },
            )

            TrackImportDialogStyle.MIUIX -> MiuixTrackImportConfirmDialog(
                file = file,
                config = config,
                onConfirm = { track ->
                    controller.importTrack(track)
                    controller.pending = null
                },
                onDismiss = { controller.pending = null },
            )

            TrackImportDialogStyle.COUI -> CouiTrackImportConfirmDialog(
                file = file,
                config = config,
                onConfirm = { track ->
                    controller.importTrack(track)
                    controller.pending = null
                },
                onDismiss = { controller.pending = null },
            )
        }
    }

    controller.errorMessage?.let { message ->
        when (dialogStyle) {
            TrackImportDialogStyle.MATERIAL -> MaterialImportErrorDialog(
                message = message,
                onDismiss = { controller.errorMessage = null },
            )

            TrackImportDialogStyle.MIUIX -> MiuixTrackImportErrorDialog(
                message = message,
                onDismiss = { controller.errorMessage = null },
            )

            TrackImportDialogStyle.COUI -> CouiTrackImportErrorDialog(
                message = message,
                onDismiss = { controller.errorMessage = null },
            )
        }
    }
}

internal data class ImportedFile(
    val track: Track,
    val displayName: String,
)

/**
 * 读文件 + 解析。
 *
 * `TrackImport.parse(ByteArray)` 按真实字节数卡 10MB；显示名通过 `OpenableColumns`
 * 取，用来做扩展名判定和兜底路线名。
 */
private fun readTrackFromUri(context: Context, uri: Uri): ImportedFile {
    val displayName = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "GPX/TCX"
    val bytes = readBytesLimited(context, uri)
    val track = try {
        TrackImport.parse(bytes, fileName = displayName)
    } catch (e: TrackImportException) {
        // 实机反馈「无法识别格式」时，必须能看出选的是哪个文件，避免把「选错文件」
        // 误判成解析器漏了某种 GPX。只补文件名，不改变错误类型。
        if (e.reason == TrackImportException.Reason.UNSUPPORTED_FORMAT) {
            throw TrackImportException(
                e.reason,
                "无法识别「" + displayName + "」的格式，请选择 .gpx 或 .tcx 文件。",
                e,
            )
        }
        throw e
    }
    return ImportedFile(track, displayName)
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index < 0) null else cursor.getString(index)
    }
}.getOrNull()?.takeIf { it.isNotBlank() }

private fun readBytesLimited(context: Context, uri: Uri): ByteArray {
    val resolver = context.contentResolver
    val input = resolver.openInputStream(uri) ?: throw IOException("无法打开文件")
    input.use { stream ->
        val buffer = ByteArray(64 * 1024)
        val output = ByteArrayOutputStream()
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            if (output.size() + read > TrackImport.MAX_IMPORT_BYTES) {
                throw TrackImportException(
                    TrackImportException.Reason.FILE_TOO_LARGE,
                    "文件超过 ${TrackImport.MAX_IMPORT_BYTES / 1024 / 1024}MB 上限",
                )
            }
            output.write(buffer, 0, read)
        }
        if (output.size() == 0) {
            throw TrackImportException(TrackImportException.Reason.EMPTY_INPUT, "文件内容为空")
        }
        return output.toByteArray()
    }
}

private fun importErrorMessage(error: Throwable): String = when (error) {
    is TrackImportException -> when (error.reason) {
        TrackImportException.Reason.EMPTY_INPUT -> "文件为空，或不是有效的 GPX / TCX 文本。"
        TrackImportException.Reason.FILE_TOO_LARGE -> "文件超过 10MB，已拒绝导入。"
        TrackImportException.Reason.UNSUPPORTED_FORMAT -> error.message ?: "无法识别格式，请选择 .gpx 或 .tcx 文件。"
        TrackImportException.Reason.MALFORMED_XML ->
            "XML 解析失败，文件可能已损坏。\n" + error.message.orEmpty()
    }

    is SecurityException -> "没有读取该文件的权限，请重新选择文件。"
    else -> "读取文件失败：" + (error.message ?: error.javaClass.simpleName)
}

@Composable
private fun MaterialImportErrorDialog(
    message: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入失败") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
    )
}

@Composable
private fun MaterialImportConfirmDialog(
    file: ImportedFile,
    config: SimulationConfig,
    onConfirm: (Track) -> Unit,
    onDismiss: () -> Unit,
) {
    var writeProfile by remember(file) { mutableStateOf(true) }
    val usable = file.track.isUsable()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入 GPX / TCX") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("路线名称：${file.track.name}")
                Text(
                    file.displayName + " · " + file.track.points.size + " 个点 · " +
                        String.format(Locale.US, "%.1f m", file.track.lengthMeters()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!usable) {
                    Text(
                        "有效点少于 2 个，或轨迹长度不足 1 米，无法用于模拟。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("写入当前全局模拟参数", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            String.format(
                                Locale.US,
                                "圈数 %d · 轨迹抖动 %.1f m · 海拔抖动 %.1f m · 卫星抖动 %.0f%%",
                                config.loopCount,
                                config.pathJitterMeters,
                                config.altitudeJitterMeters,
                                config.gnssSatelliteJitterRatio * 100,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = writeProfile,
                        onCheckedChange = { writeProfile = it },
                        enabled = usable,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = usable,
                onClick = {
                    val profile = if (writeProfile) {
                        TrackProfile(
                            loopCount = config.loopCount,
                            pathJitterMeters = config.pathJitterMeters,
                            pathJitterSide = config.pathJitterSide,
                            altitudeJitterMeters = config.altitudeJitterMeters,
                            gnssSatelliteJitterRatio = config.gnssSatelliteJitterRatio,
                        )
                    } else {
                        null
                    }
                    onConfirm(file.track.copy(profile = profile))
                },
            ) { Text("导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

