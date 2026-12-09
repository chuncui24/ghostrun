package com.ghostrun.app.ui.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.BottomSheetDefaults as M3BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet as M3ModalBottomSheet
import androidx.compose.material3.Text as M3Text
import androidx.compose.material3.rememberModalBottomSheetState as rememberM3ModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.core.geo.GeoPoint
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 高德 PlaceSearch 返回的一条地点结果（point 已转成 WGS-84）。 */
data class MapPlaceResult(
    val name: String,
    val address: String,
    val point: GeoPoint,
)

/**
 * 各主题的地图地点搜索结果弹窗。
 *
 * 这里只负责展示和选择；查询由 [LocationSearchHelper] 发起，
 * 选中后由调用页决定是移动镜头还是追加路线点，避免把路线数据写进地图外壳。
 */
@Composable
internal fun MapPlaceSearchSheet(
    theme: AppUiTheme,
    results: List<MapPlaceResult>,
    loading: Boolean,
    error: String?,
    onPick: (MapPlaceResult) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (theme) {
        AppUiTheme.MIUIX -> MiuixPlaceSheet(results, loading, error, onPick, onRetry, onDismiss)
        AppUiTheme.COUI -> CouiPlaceSheet(results, loading, error, onPick, onRetry, onDismiss)
        AppUiTheme.MD3E -> M3ePlaceSheet(results, loading, error, onPick, onRetry, onDismiss)
    }
}

@Composable
private fun MiuixPlaceSheet(
    results: List<MapPlaceResult>,
    loading: Boolean,
    error: String?,
    onPick: (MapPlaceResult) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    OverlayBottomSheet(
        show = true,
        title = "搜索结果",
        onDismissRequest = onDismiss,
        onDismissFinished = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            when {
                loading -> Text(
                    text = "正在搜索…",
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = 14.sp,
                )
                error != null -> {
                    Text(
                        text = error,
                        color = MiuixTheme.colorScheme.error,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = "重试",
                        color = MiuixTheme.colorScheme.primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable(onClick = onRetry).padding(vertical = 8.dp),
                    )
                }
                results.isEmpty() -> Text(
                    text = "没有找到匹配的地点，换个关键词试试。",
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    fontSize = 14.sp,
                )
                else -> results.forEach { result ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(result) }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            text = result.name,
                            color = MiuixTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (result.address.isNotBlank()) {
                            Text(
                                text = result.address,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun CouiPlaceSheet(
    results: List<MapPlaceResult>,
    loading: Boolean,
    error: String?,
    onPick: (MapPlaceResult) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val visible = remember { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(visible.value) {
        if (!visible.value) onDismiss()
    }
    com.ghostrun.app.ui.coui.CouiActionSheet(
        visible = visible,
        title = "搜索结果",
        confirmLabel = if (error != null) "重试" else "关闭",
        confirmEnabled = true,
        onConfirm = {
            visible.value = false
            if (error != null) onRetry() else onDismiss()
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            when {
                loading -> CouiText(
                    text = "正在搜索…",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                error != null -> CouiText(
                    text = error,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                results.isEmpty() -> CouiText(
                    text = "没有找到匹配的地点，换个关键词试试。",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                else -> results.forEach { result ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(result) }
                            .padding(vertical = 10.dp),
                    ) {
                        CouiText(
                            text = result.name,
                            kind = CouiTextKind.ItemTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (result.address.isNotBlank()) {
                            CouiText(
                                text = result.address,
                                kind = CouiTextKind.ItemSummary,
                                color = CouiTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun M3ePlaceSheet(
    results: List<MapPlaceResult>,
    loading: Boolean,
    error: String?,
    onPick: (MapPlaceResult) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberM3ModalBottomSheetState(skipPartiallyExpanded = true)
    M3ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { M3BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            M3Text(
                text = "搜索结果",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            when {
                loading -> M3Text(
                    text = "正在搜索…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error != null -> {
                    M3Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    M3Text(
                        text = "重试",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = onRetry).padding(vertical = 8.dp),
                    )
                }
                results.isEmpty() -> M3Text(
                    text = "没有找到匹配的地点，换个关键词试试。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> results.forEach { result ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(result) }
                            .padding(vertical = 10.dp),
                    ) {
                        M3Text(
                            text = result.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (result.address.isNotBlank()) {
                            M3Text(
                                text = result.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
