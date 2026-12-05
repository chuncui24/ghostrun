package com.ghostrun.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.route.Track

/**
 * 路线信息条：点数、长度、闭环开关、清空。
 *
 * 长度用 Track.lengthMeters()，它内部走 simulationPoints()，
 * 闭环会把回程段算进去，和模拟实际跑的距离一致。
 */
@Composable
fun RouteInfoBar(
    track: Track,
    onToggleLoop: (Boolean) -> Unit,
    onClear: () -> Unit,
    /** 点「加示例」时调用，生成一条跑道。 */
    onLoadSample: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "路线：" + track.name,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = String.format("%.1f m", track.lengthMeters()),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "点数 " + track.points.size,
                style = MaterialTheme.typography.bodyMedium,
            )
            FilterChip(
                selected = track.loop,
                onClick = { onToggleLoop(!track.loop) },
                label = { Text(if (track.loop) "闭环" else "开环") },
            )
            OutlinedButton(onClick = { onLoadSample(currentCenter(track)) }) {
                Text("示例")
            }
            OutlinedButton(onClick = onClear) {
                Text("清空")
            }
            if (!track.isUsable()) {
                Text(
                    text = "至少需要 2 个不同的点",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * 当前中心：路线已有质心就用它，没有就用天安门（WGS-84）。
 *
 * 和 MainScreen.currentCenter 是同一套逻辑，
 * 抽出来放这里是为了让 RouteInfoBar 也能算出中心点。
 */
private fun currentCenter(track: Track): GeoPoint {
    if (track.points.isEmpty()) return GeoPoint(39.9087, 116.3975)
    var lat = 0.0
    var lng = 0.0
    for (p in track.points) {
        lat += p.lat
        lng += p.lng
    }
    return GeoPoint(lat / track.points.size, lng / track.points.size)
}
