package com.ghostrun.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider as M3Slider
import androidx.compose.material3.Text as M3Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.ui.coui.CouiContentDialog
import com.ghostrun.app.ui.miuix.MiuixDialogActions
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPresets
import com.itos.coui.slider.Slider as CouiSlider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.PI

/**
 * 自定义跑道几何参数（阶段 2，2026-12-13）。
 *
 * 直道长度 / 弯道半径 / 朝向三轴**互相独立**：不再像 [TrackPresets.customTrack] 那样
 * 按周长整体等比缩放，用户可以真的把场地拉长、压扁或转一个角度，
 * 贴合那些并非 IAAF 标准形状的操场 / 环形广场。
 */
internal data class TrackShapeParams(
    val straightMeters: Double = TrackPresets.STRAIGHT_LENGTH_M,
    val radiusMeters: Double = TrackPresets.RUN_LINE_RADIUS_M,
    val headingDegrees: Double = 90.0,
) {
    /** 一圈的理论长度（2 条直道 + 2 个半圆）。 */
    val lapLengthMeters: Double get() = 2.0 * straightMeters + 2.0 * PI * radiusMeters

    fun toTrack(center: GeoPoint): Track = TrackPresets.standardTrack(
        center = center,
        headingDegrees = headingDegrees,
        straightMeters = straightMeters,
        radiusMeters = radiusMeters,
    )
}

private const val STRAIGHT_MIN_M = 40.0
private const val STRAIGHT_MAX_M = 200.0
private const val RADIUS_MIN_M = 20.0
private const val RADIUS_MAX_M = 80.0

private fun metersText(value: Double): String = String.format(Locale.US, "%.1f m", value)

/**
 * 「自定义跑道尺寸」弹窗：三套皮肤共用一份参数与文案。
 *
 * 中心点不在这里调：示例菜单里的「拖动中心」会在地图上放出可拖拽的十字手柄，
 * 用户先把场地移到目标位置，再回来调尺寸 / 朝向，避免弹窗遮住地图无法拖动。
 */
@Composable
internal fun TrackShapeDialog(
    theme: AppUiTheme,
    visible: Boolean,
    initial: TrackShapeParams,
    onDismiss: () -> Unit,
    onConfirm: (TrackShapeParams) -> Unit,
) {
    when (theme) {
        AppUiTheme.MIUIX -> MiuixTrackShapeDialog(visible, initial, onDismiss, onConfirm)
        AppUiTheme.COUI -> CouiTrackShapeDialog(visible, initial, onDismiss, onConfirm)
        AppUiTheme.MD3E -> M3eTrackShapeDialog(visible, initial, onDismiss, onConfirm)
    }
}

@Composable
private fun MiuixTrackShapeDialog(
    visible: Boolean,
    initial: TrackShapeParams,
    onDismiss: () -> Unit,
    onConfirm: (TrackShapeParams) -> Unit,
) {
    var straight by remember(visible) { mutableStateOf(initial.straightMeters) }
    var radius by remember(visible) { mutableStateOf(initial.radiusMeters) }
    var heading by remember(visible) { mutableStateOf(initial.headingDegrees) }

    GlassDialog(
        show = visible,
        title = "自定义跑道尺寸",
        backdrop = null,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MiuixShapeSlider("直道长度", straight, STRAIGHT_MIN_M, STRAIGHT_MAX_M) { straight = it }
            MiuixShapeSlider("弯道半径", radius, RADIUS_MIN_M, RADIUS_MAX_M) { radius = it }
            MiuixShapeSlider("朝向（旋转）", heading, 0.0, 180.0) { heading = it }
            MiuixText(
                text = String.format(
                    Locale.US,
                    "一圈约 %.0f m · 直道 %.1f m · 半径 %.1f m",
                    2.0 * straight + 2.0 * PI * radius,
                    straight,
                    radius,
                ),
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 13.sp,
            )
            MiuixDialogActions(
                confirmText = "生成",
                onDismiss = onDismiss,
                onConfirm = {
                    onConfirm(TrackShapeParams(straight, radius, heading))
                },
            )
        }
    }
}

@Composable
private fun MiuixShapeSlider(
    title: String,
    value: Double,
    min: Double,
    max: Double,
    onChange: (Double) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixText(text = title, color = MiuixTheme.colorScheme.onBackground, fontSize = 15.sp)
            MiuixText(
                text = if (max <= 180.0) String.format(Locale.US, "%.0f°", value) else metersText(value),
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                fontSize = 14.sp,
            )
        }
        MiuixSlider(
            value = ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f),
            onValueChange = { onChange(min + (max - min) * it) },
        )
    }
}

@Composable
private fun CouiTrackShapeDialog(
    visible: Boolean,
    initial: TrackShapeParams,
    onDismiss: () -> Unit,
    onConfirm: (TrackShapeParams) -> Unit,
) {
    var straight by remember(visible) { mutableStateOf(initial.straightMeters) }
    var radius by remember(visible) { mutableStateOf(initial.radiusMeters) }
    var heading by remember(visible) { mutableStateOf(initial.headingDegrees) }

    CouiContentDialog(
        visible = visible,
        title = "自定义跑道尺寸",
        confirmLabel = "生成",
        onConfirm = { onConfirm(TrackShapeParams(straight, radius, heading)) },
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CouiShapeSlider("直道长度", straight, STRAIGHT_MIN_M, STRAIGHT_MAX_M) { straight = it }
            CouiShapeSlider("弯道半径", radius, RADIUS_MIN_M, RADIUS_MAX_M) { radius = it }
            CouiShapeSlider("朝向（旋转）", heading, 0.0, 180.0) { heading = it }
            CouiText(
                text = String.format(
                    Locale.US,
                    "一圈约 %.0f m · 直道 %.1f m · 半径 %.1f m",
                    2.0 * straight + 2.0 * PI * radius,
                    straight,
                    radius,
                ),
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CouiShapeSlider(
    title: String,
    value: Double,
    min: Double,
    max: Double,
    onChange: (Double) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CouiText(text = title, kind = CouiTextKind.ItemTitle, color = CouiTheme.colorScheme.onSurface)
            CouiText(
                text = if (max <= 180.0) String.format(Locale.US, "%.0f°", value) else metersText(value),
                kind = CouiTextKind.ItemValue,
                color = CouiTheme.colorScheme.accent,
            )
        }
        CouiSlider(
            value = ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f),
            onValueChange = { onChange(min + (max - min) * it) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun M3eTrackShapeDialog(
    visible: Boolean,
    initial: TrackShapeParams,
    onDismiss: () -> Unit,
    onConfirm: (TrackShapeParams) -> Unit,
) {
    if (!visible) return
    var straight by remember(visible) { mutableStateOf(initial.straightMeters) }
    var radius by remember(visible) { mutableStateOf(initial.radiusMeters) }
    var heading by remember(visible) { mutableStateOf(initial.headingDegrees) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { M3Text(text = "自定义跑道尺寸", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                M3eShapeSlider("直道长度", straight, STRAIGHT_MIN_M, STRAIGHT_MAX_M) { straight = it }
                M3eShapeSlider("弯道半径", radius, RADIUS_MIN_M, RADIUS_MAX_M) { radius = it }
                M3eShapeSlider("朝向（旋转）", heading, 0.0, 180.0) { heading = it }
                M3Text(
                    text = String.format(
                        Locale.US,
                        "一圈约 %.0f m · 直道 %.1f m · 半径 %.1f m",
                        2.0 * straight + 2.0 * PI * radius,
                        straight,
                        radius,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(TrackShapeParams(straight, radius, heading)) }) {
                M3Text("生成", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { M3Text("取消") }
        },
    )
}

@Composable
private fun M3eShapeSlider(
    title: String,
    value: Double,
    min: Double,
    max: Double,
    onChange: (Double) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            M3Text(text = title, color = MaterialTheme.colorScheme.onSurface)
            M3Text(
                text = if (max <= 180.0) String.format(Locale.US, "%.0f°", value) else metersText(value),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        M3Slider(
            value = ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f),
            onValueChange = { onChange(min + (max - min) * it) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
