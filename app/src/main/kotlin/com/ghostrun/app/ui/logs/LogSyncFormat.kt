package com.ghostrun.app.ui.logs

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 正在编辑的配置项；三套界面的输入弹窗共用。 */
internal enum class LogSyncField(val title: String, val hint: String) {
    URL("服务器地址", "https://dav.example.com/remote.php/dav/files/user"),
    USERNAME("用户名", "账号"),
    PASSWORD("密码", "应用密码"),
    REMOTE_PATH("远端目录", "GhostRun/logs"),
}

/** 三套界面共用的文案格式化，避免每套各写一份。 */
internal object LogSyncFormat {

    fun bytes(value: Long): String = when {
        value <= 0L -> "0 B"
        value < 1024L -> "$value B"
        value < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", value / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", value / (1024.0 * 1024.0))
    }

    /** 上传时间；0 = 从未。 */
    fun time(epochMillis: Long): String =
        if (epochMillis <= 0L) "从未" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMillis))

    /** 密码只显示占位圆点，不回显明文。 */
    fun mask(value: String): String =
        if (value.isBlank()) "未设置" else "•".repeat(minOf(value.length, 8))

    fun valueOrUnset(value: String, blank: String = "未设置"): String = value.ifBlank { blank }

    /** 远端列表摘要。 */
    fun remoteSummary(count: Int): String = if (count <= 0) "远端暂无归档" else "远端 $count 个归档"
}
