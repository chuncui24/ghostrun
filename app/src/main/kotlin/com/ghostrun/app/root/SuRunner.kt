package com.ghostrun.app.root

import android.content.Context
import android.util.Log
import com.ghostrun.app.data.SettingsStore
import java.util.concurrent.TimeUnit

/**
 * 统一 Root 命令执行器：支持自定义 `su` 路径，并自动探测 `-c` 与 `stdin` 两种调用方式。
 */
object SuRunner {

    private const val TAG = "GhostRunSu"
    private const val DEFAULT_TIMEOUT_MS = 8_000L

    data class Result(val ok: Boolean, val exitCode: Int, val output: String)

    fun exec(
        context: Context?,
        command: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): Result {
        val suBin = context?.let { SettingsStore(it).customSuPath }?.takeIf { it.isNotBlank() } ?: "su"
        val dashC = runProcess(listOf(suBin, "-c", command), stdinCmd = null, timeoutMs = timeoutMs)
        if (dashC.ok) return dashC
        return runProcess(listOf(suBin), stdinCmd = "$command\nexit\n", timeoutMs = timeoutMs)
    }

    private fun runProcess(
        args: List<String>,
        stdinCmd: String?,
        timeoutMs: Long,
    ): Result {
        var proc: Process? = null
        return try {
            proc = ProcessBuilder(args).redirectErrorStream(true).start()
            if (stdinCmd != null) {
                proc.outputStream.bufferedWriter().use {
                    it.write(stdinCmd)
                    it.flush()
                }
            }
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                runCatching { proc.destroyForcibly() }
                Result(false, -1, "timeout after ${timeoutMs}ms")
            } else {
                val out = runCatching { proc.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("")
                val code = runCatching { proc.exitValue() }.getOrDefault(-1)
                Result(code == 0, code, out.trim())
            }
        } catch (t: Throwable) {
            Log.w(TAG, "exec [${args.firstOrNull()}] failed: ${t.message}")
            Result(false, -1, t.message.orEmpty())
        } finally {
            runCatching { proc?.destroy() }
        }
    }
}
