package com.ghostrun.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.core.route.Track

/**
 * 模拟状态卡片 + 启动/停止按钮。
 *
 * 数据源：运行状态由 Service 广播回来；里程/步数在 1.4（进度查询）
 * 接上之前先显示 SharedPreferences 里持久化的值，或者只显示
 * 「运行中 / 已停止」。这里两者都留了口子。
 */
@Composable
fun SimStatusCard(
    running: Boolean,
    distanceMeters: Double,
    stepCount: Long,
    cadenceSpm: Double,
    loopIndex: Int,
    loopCount: Int,
    trackUsable: Boolean,
    mockPermission: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestMockPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (running) "模拟中" else "已停止",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (running) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(
                    text = "圈 " + loopIndex + " / " + loopCount,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StatItem(label = "里程", value = String.format("%.1f m", distanceMeters))
                StatItem(label = "步数", value = stepCount.toString())
                StatItem(
                    label = "步频",
                    value = if (cadenceSpm > 0) String.format("%.0f", cadenceSpm) else "-",
                )
            }

            if (!mockPermission) {
                Text(
                    text = "未授权模拟位置：请到开发者选项里把 GhostRun 设为模拟位置应用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(onClick = onRequestMockPermission, modifier = Modifier.fillMaxWidth()) {
                    Text("去授权")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onStart,
                    enabled = trackUsable && mockPermission,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (running) "重启模拟" else "启动模拟")
                }
                OutlinedButton(
                    onClick = onStop,
                    enabled = running,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("停止")
                }
            }

            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                Text("设置")
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column {
        Text(text = value, style = MaterialTheme.typography.titleMedium)
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
