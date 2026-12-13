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
            header + sanitize(lines.joinToString("\n"))
        }
    }

    /**
     * 导出前脱敏：高德 Key / securityJsCode / 配对 Token 不能随诊断日志离开设备。
     *
     * 只匹配「键名 = 值」这种明确上下文，不做全量十六进制抹除，
     * 避免把堆栈里的地址、类名也一起打码导致日志不可读。
     */
    private fun sanitize(text: String): String {
        var out = text
        out = out.replace(Regex("(?i)(key\\s*[=:]\\s*)[A-Za-z0-9]{6,}"), "$1***")
        out = out.replace(
            Regex("(?i)(securityJsCode[\"']?\\s*[=:]\\s*[\"']?)[A-Za-z0-9]{4,}"),
            "$1***",
        )
        out = out.replace(
            Regex("(?i)((?:pair(?:ing)?_?)?token[\"']?\\s*[=:]\\s*[\"']?)[A-Za-z0-9._-]{12,}"),
            "$1***",
        )
        return out
    }
}
