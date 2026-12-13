package com.ghostrun.app.util

import android.content.Context
import android.content.SharedPreferences
import android.net.wifi.WifiManager
import android.util.Log
import com.ghostrun.app.root.RootChecker
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * WiFi 运行期控制（SYSTEM_OFF 策略）：root 关闭 / 恢复整机 WiFi。
 *
 * 设计要点：
 *
 * 1. **只在首次记录 prior**：`wifi_disabled_by_us` 为 true 期间不覆盖
 *    `wifi_prior_enabled`，避免重复 disable 把“关之前是开的”记成“关之前是关的”。
 * 2. **异常残留自愈**：进程被杀 / 崩溃导致没走到 restore 时，
 *    下次 [restoreIfLeftover] 会把 WiFi 还原，不会把用户留在断网状态。
 * 3. **全路径 try/catch**：root 不可用、su 不存在、命令失败都只记日志，
 *    绝不抛出到 Service。
 * 4. **绝不阻塞调用线程**：`su` 要等 root 授权弹窗，输出还可能写满管道。
 *    以前是 `Runtime.exec` + `waitFor()` 无超时、不读流，并且直接在
 *    Service 的主线程上调用——root 弹窗一挂起就是 ANR，管道写满就是死锁。
 *    现在所有动作都丢到单线程后台执行器（保序：disable → restore 不会乱序），
 *    单条命令带超时并合并 stderr。
 */
object WifiRootController {

    private const val TAG = "GhostRunWifi"

    private const val KEY_WIFI_DISABLED_BY_US = "wifi_disabled_by_us"
    private const val KEY_WIFI_PRIOR_ENABLED = "wifi_prior_enabled"

    /** 单条 su 命令的等待上限：覆盖 root 授权弹窗的正常等待，超时直接放弃。 */
    private const val SU_TIMEOUT_MS = 8_000L

    /** 单线程执行器：保证 disable → restore 的先后顺序，且不占用主线程。 */
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GhostRunWifi").apply { isDaemon = true }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(
            com.ghostrun.app.data.SettingsStore.PREFS_NAME,
            Context.MODE_PRIVATE,
        )

    private fun wifiManager(context: Context): WifiManager? = try {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    } catch (t: Throwable) {
        Log.w(TAG, "get WifiManager failed: " + t.message)
        null
    }

    /** 关闭整机 WiFi（SYSTEM_OFF 策略）。异步执行，立即返回。 */
    fun disable(context: Context) {
        io.execute { disableBlocking(context) }
    }

    /** 恢复 WiFi（停止模拟 / 服务销毁 / 残留自愈）。异步执行，立即返回。 */
    fun restore(context: Context) {
        io.execute { restoreBlocking(context) }
    }

    /** 进程重启 / 异常退出后的残留自愈：上次关过 WiFi 就还原。异步执行。 */
    fun restoreIfLeftover(context: Context) {
        io.execute { restoreIfLeftoverBlocking(context) }
    }

    private fun disableBlocking(context: Context) {
        try {
            val p = prefs(context)
            val wm = wifiManager(context)
            val prior = try {
                wm?.isWifiEnabled == true
            } catch (t: Throwable) {
                Log.w(TAG, "read isWifiEnabled failed: " + t.message)
                false
            }

            // 仅首次记录 prior，重复调用不覆盖
            if (!p.getBoolean(KEY_WIFI_DISABLED_BY_US, false)) {
                p.edit()
                    .putBoolean(KEY_WIFI_PRIOR_ENABLED, prior)
                    .putBoolean(KEY_WIFI_DISABLED_BY_US, true)
                    .apply()
                Log.i(TAG, "disable: recorded prior wifi state, priorEnabled=$prior")
            }

            if (!prior) {
                Log.i(TAG, "disable: wifi already disabled, nothing to do")
                return
            }

            val first = execSu("svc wifi disable")
            if (first) {
                Log.i(TAG, "disable: svc wifi disable ok")
            } else {
                val second = execSu("cmd wifi set-wifi-enabled disabled")
                Log.i(TAG, "disable: svc failed, cmd fallback ok=$second")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "disable failed", t)
        }
    }

    /**
     * 恢复 WiFi。
     *
     * 无论恢复命令成功与否都清除标记，避免下次误以为仍需恢复。
     */
    private fun restoreBlocking(context: Context) {
        try {
            val p = prefs(context)
            if (!p.getBoolean(KEY_WIFI_DISABLED_BY_US, false)) return

            val prior = p.getBoolean(KEY_WIFI_PRIOR_ENABLED, false)
            if (prior) {
                val ok = execSu("svc wifi enable") ||
                    execSu("cmd wifi set-wifi-enabled enabled")
                Log.i(TAG, "restore: enable=$ok (priorEnabled=true)")
            } else {
                Log.i(TAG, "restore: wifi was off before us, leave it off")
            }

            p.edit()
                .putBoolean(KEY_WIFI_DISABLED_BY_US, false)
                .putBoolean(KEY_WIFI_PRIOR_ENABLED, false)
                .apply()
        } catch (t: Throwable) {
            Log.w(TAG, "restore failed", t)
        }
    }

    private fun restoreIfLeftoverBlocking(context: Context) {
        try {
            if (prefs(context).getBoolean(KEY_WIFI_DISABLED_BY_US, false)) {
                Log.i(TAG, "restoreIfLeftover: leftover flag found, restoring")
                restoreBlocking(context)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "restoreIfLeftover failed", t)
        }
    }

    /**
     * 执行 `su -c` 命令。
     *
     * 合并 stderr（两条管道分开读会因缓冲区写满而卡死）、带超时等待、
     * 超时强制销毁；任何异常都返回 false，绝不抛出。
     */
    private fun execSu(cmd: String): Boolean {
        var process: Process? = null
        return try {
            val proc = ProcessBuilder(RootChecker.suBinary(), "-c", cmd)
                .redirectErrorStream(true)
                .start()
            process = proc
            val finished = proc.waitFor(SU_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                Log.w(TAG, "execSu [$cmd] timeout after ${SU_TIMEOUT_MS}ms")
                runCatching { proc.destroyForcibly() }
                false
            } else {
                val out = runCatching {
                    proc.inputStream.bufferedReader().use { it.readText() }
                }.getOrDefault("")
                val code = runCatching { proc.exitValue() }.getOrDefault(-1)
                Log.i(TAG, "execSu [$cmd] exit=$code out=${out.trim().take(120)}")
                code == 0
            }
        } catch (t: Throwable) {
            Log.w(TAG, "execSu [$cmd] failed: " + t.message)
            false
        } finally {
            runCatching { process?.destroy() }
        }
    }
}
