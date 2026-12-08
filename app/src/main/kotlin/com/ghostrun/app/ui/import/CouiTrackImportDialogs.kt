package com.ghostrun.app.ui.import

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ghostrun.app.ui.coui.CouiContentDialog
import com.ghostrun.app.ui.coui.CouiStatus
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackProfile
import com.ghostrun.core.sim.SimulationConfig
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import java.util.Locale

/**
 * COUI 皮肤的导入弹窗。
 *
 * 统一走官方 `com.itos.coui.dialog.Dialog`（COUI-Kit 的弹窗材质 / API 33+ 模糊），
 * 不能复用 Material3 AlertDialog；自定义内容由 [CouiContentDialog] 的 ColumnScope 插槽承载。
 */

@Composable
internal fun CouiTrackImportErrorDialog(
    message: String,
    onDismiss: () -> Unit,
) {
    CouiContentDialog(
        visible = true,
        title = "导入失败",
        message = message,
        confirmLabel = "知道了",
        dismissLabel = null,
        onConfirm = onDismiss,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun CouiTrackImportConfirmDialog(
    file: ImportedFile,
    config: SimulationConfig,
    onConfirm: (Track) -> Unit,
    onDismiss: () -> Unit,
) {
    var writeProfile by remember(file) { mutableStateOf(true) }
    val usable = file.track.isUsable()

    CouiContentDialog(
        visible = true,
        title = "导入 GPX / TCX",
        confirmLabel = "导入",
        confirmEnabled = usable,
        onConfirm = {
            onConfirm(
                file.track.copy(
                    profile = if (writeProfile) {
                        TrackProfile(
                            loopCount = config.loopCount,
                            pathJitterMeters = config.pathJitterMeters,
                            pathJitterSide = config.pathJitterSide,
                            altitudeJitterMeters = config.altitudeJitterMeters,
                            gnssSatelliteJitterRatio = config.gnssSatelliteJitterRatio,
                        )
                    } else {
                        null
                    },
                ),
            )
        },
        onDismiss = onDismiss,
    ) {
        CouiText(
            text = "路线名称：" + file.track.name,
            kind = CouiTextKind.ItemTitle,
            color = CouiTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        CouiText(
            text = fileSummary(file),
            kind = CouiTextKind.ItemSummary,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
        )
        if (!usable) {
            CouiText(
                text = "有效点少于 2 个，或轨迹长度不足 1 米，无法用于模拟。",
                kind = CouiTextKind.ItemSummary,
                color = CouiStatus.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CouiText(
                    text = "写入当前全局模拟参数",
                    kind = CouiTextKind.ItemTitle,
                    color = CouiTheme.colorScheme.onSurface,
                )
                CouiText(
                    text = String.format(
                        Locale.US,
                        "圈数 %d · 轨迹抖动 %.1f m · 海拔抖动 %.1f m · 卫星抖动 %.0f%%",
                        config.loopCount,
                        config.pathJitterMeters,
                        config.altitudeJitterMeters,
                        config.gnssSatelliteJitterRatio * 100,
                    ),
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = writeProfile,
                onCheckedChange = { writeProfile = it },
                enabled = usable,
            )
        }
    }
}

private fun fileSummary(file: ImportedFile): String =
    file.displayName + " · " + file.track.points.size + " 个点 · " +
        String.format(Locale.US, "%.1f m", file.track.lengthMeters())
