package com.ghostrun.app.ui.import

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ghostrun.app.ui.miuix.MiuixDialogActions
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackProfile
import com.ghostrun.core.sim.SimulationConfig
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/**
 * MIUIX 皮肤的导入弹窗。
 *
 * 统一走 `GlassDialog` + `MiuixDialogActions`：标题居中、圆角跟随 HyperOS、
 * 底部是「取消 tonal / 确认主色」的玻璃按钮，不能退回 Material3 AlertDialog。
 */

@Composable
internal fun MiuixTrackImportErrorDialog(
    message: String,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        show = true,
        title = "导入失败",
        // 弹窗在页面 layerBackdrop 的采样范围内，不能再采样同一份内容，否则自采样递归。
        backdrop = null,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = message,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            MiuixDialogActions(
                dismissText = null,
                confirmText = "知道了",
                onDismiss = {},
                onConfirm = onDismiss,
            )
        }
    }
}

@Composable
internal fun MiuixTrackImportConfirmDialog(
    file: ImportedFile,
    config: SimulationConfig,
    onConfirm: (Track) -> Unit,
    onDismiss: () -> Unit,
) {
    var writeProfile by remember(file) { mutableStateOf(true) }
    val usable = file.track.isUsable()

    GlassDialog(
        show = true,
        title = "导入 GPX / TCX",
        backdrop = null,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "路线名称：" + file.track.name,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = fileSummary(file),
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
            )
            if (!usable) {
                Text(
                    text = "有效点少于 2 个，或轨迹长度不足 1 米，无法用于模拟。",
                    color = MiuixTheme.colorScheme.error,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            BasicComponent(
                title = "写入当前全局模拟参数",
                summary = String.format(
                    Locale.US,
                    "圈数 %d · 轨迹抖动 %.1f m · 海拔抖动 %.1f m · 卫星抖动 %.0f%%",
                    config.loopCount,
                    config.pathJitterMeters,
                    config.altitudeJitterMeters,
                    config.gnssSatelliteJitterRatio * 100,
                ),
                onClick = { if (usable) writeProfile = !writeProfile },
                endActions = {
                    Switch(
                        checked = writeProfile,
                        onCheckedChange = { writeProfile = it },
                        enabled = usable,
                    )
                },
            )
            MiuixDialogActions(
                confirmText = "导入",
                confirmEnabled = usable,
                onDismiss = onDismiss,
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
            )
        }
    }
}

private fun fileSummary(file: ImportedFile): String =
    file.displayName + " · " + file.track.points.size + " 个点 · " +
        String.format(Locale.US, "%.1f m", file.track.lengthMeters())
