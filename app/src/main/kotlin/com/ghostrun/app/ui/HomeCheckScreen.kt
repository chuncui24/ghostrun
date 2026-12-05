package com.ghostrun.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus

@Composable
fun HomeCheckScreen(
    checks: List<EnvCheck>,
    onRecheck: () -> Unit,
    onFix: () -> Unit,
    onCheckClick: (EnvCheck) -> Unit,
) {
    val okCount = checks.count { it.status == EnvStatus.OK }
    val errorCount = checks.count { it.status == EnvStatus.ERROR }
    val pendingCount = checks.count { it.status == EnvStatus.PENDING }
    val warnCount = checks.count { it.status == EnvStatus.WARN }

    val summaryTitle = when {
        errorCount > 0 -> "需处理"
        pendingCount > 0 || warnCount > 0 -> "待完善"
        else -> "可用"
    }
    val summaryText = if (pendingCount > 0) {
        okCount.toString() + " 项通过 · " + pendingCount + " 项待接入"
    } else {
        okCount.toString() + " / " + checks.size + " 项通过"
    }
    val summaryStatus = when {
        errorCount > 0 -> EnvStatus.ERROR
        pendingCount > 0 || warnCount > 0 -> EnvStatus.PENDING
        else -> EnvStatus.OK
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = summaryTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = statusColor(summaryStatus),
                    )
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = statusIcon(summaryStatus),
                    contentDescription = null,
                    tint = statusColor(summaryStatus),
                    modifier = Modifier.size(52.dp),
                )
            }
        }

        checks.forEach { check ->
            Card(
                onClick = { onCheckClick(check) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = statusIcon(check.status),
                        contentDescription = null,
                        tint = statusColor(check.status),
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = check.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = check.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = check.value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = statusColor(check.status),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onFix,
                modifier = Modifier.weight(1f),
            ) {
                Text("一键修复")
            }
            OutlinedButton(
                onClick = onRecheck,
                modifier = Modifier.weight(1f),
            ) {
                Text("重新检测")
            }
        }
    }
}

@Composable
private fun statusColor(status: EnvStatus): androidx.compose.ui.graphics.Color = when (status) {
    EnvStatus.OK -> MaterialTheme.colorScheme.primary
    EnvStatus.WARN -> MaterialTheme.colorScheme.secondary
    EnvStatus.ERROR -> MaterialTheme.colorScheme.error
    EnvStatus.PENDING -> MaterialTheme.colorScheme.tertiary
}

@Composable
private fun statusIcon(status: EnvStatus): androidx.compose.ui.graphics.vector.ImageVector = when (status) {
    EnvStatus.OK -> Icons.Filled.CheckCircle
    EnvStatus.WARN -> Icons.Filled.WarningAmber
    EnvStatus.ERROR -> Icons.Filled.ErrorOutline
    EnvStatus.PENDING -> Icons.Filled.HelpOutline
}
