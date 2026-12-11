package com.ghostrun.app.data

import android.os.Build
import android.os.Process
import com.ghostrun.app.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 手机端运行日志采集器。
 *
 * 优先通过 `logcat -d -v threadtime -t <N> --pid=<pid>` 抓取当前进程的真实日志
 * （覆盖 `GhostRunMock`、`GhostRunRecord`、`TestProviderManager`、同步客户端等全部输出），
 * 若设备环境受限抓不到，则回退输出基础环境诊断头，保证桌面编辑器端始终有可读内容。
 */
object AppLogCollector {

    private val timeFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun collect(maxLines: Int = 800): String {
        val header = buildString {
            appendLine("==== GhostRun Android Log ====")
            appendLine("Time     : ${LocalDateTime.now().format(timeFmt)}")
            appendLine("Version  : ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device   : ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
            appendLine("PID      : ${Process.myPid()}")
            appendLine("---- logcat ----")
        }

        val lines = runCatching {
            val pid = Process.myPid()
            val proc = ProcessBuilder(
                "logcat",
                "-d",
                "-v",
                "threadtime",
                "-t",
                maxLines.coerceIn(50, 2000).toString(),
                "--pid=$pid",
            )
                .redirectErrorStream(true)
                .start()
            val collected = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                reader.readLines()
            }
            proc.waitFor()
            collected
        }.getOrDefault(emptyList())

        return if (lines.isEmpty()) {
            header + "(logcat unavailable or empty on this device)"
        } else {
            header + lines.joinToString("\n")
        }
    }
}
