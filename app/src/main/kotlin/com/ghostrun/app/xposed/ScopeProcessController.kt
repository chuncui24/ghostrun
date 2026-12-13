package com.ghostrun.app.xposed

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.util.Log
import com.ghostrun.app.root.RootChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * 作用域进程控制：停止 / 启动 LSPosed 作用域里的目标应用（issue #33）。
 *
 * 为什么停止必须优先走 root：
 * - `ActivityManager.forceStopPackage` 是 signature 权限（`FORCE_STOP_PACKAGES`），
 *   普通 App 调用直接 `SecurityException`，拿不到；
 * - `killBackgroundProcesses` 只结束后台进程：目标 App 只要在前台就杀不掉，
 *   停止模拟后它下一秒就能读到真实坐标 —— 这正是 issue 里说的「坐标回落偏移」。
 * 所以这里先 `su -c am force-stop`，没有 root 时退化为 killBackgroundProcesses，
 * 并在结果文案里明确告诉用户「前台进程可能仍在运行」，不谎报成功。
 *
 * 启动优先用 PackageManager 的 launch intent；manifest 的 `<queries>` 已声明
 * MAIN/LAUNCHER，自定义作用域包名也能被解析到。没有 launcher activity 时用
 * root 的 `monkey -p …` 兜底（无 root 则如实报失败）。
 *
 * 所有方法都在 IO 线程执行（`su` / Binder 都不能放主线程），调用方直接用
 * `rememberCoroutineScope().launch { … }` 即可。包名只接受 `[A-Za-z0-9._]`，
 * 因为要拼进 shell 脚本；非法项直接跳过，避免命令注入。
 */
object ScopeProcessController {

    private const val TAG = "GhostRunScopeProc"

    /** `am force-stop` / `monkey` 的等待上限；root 授权弹窗可能让人等一会儿。 */
    private const val ROOT_TIMEOUT_MS = 8_000L

    /** 包名白名单：与 [ScopeTargets.isValidPackageName] 同源，但这里只允许 ASCII 安全字符。 */
    private val SAFE_PACKAGE = Regex("[A-Za-z0-9._]+")

    /**
     * 一次批量操作的结果。
     *
     * @param attempted 实际尝试的包数（非法 / 空包名不计）
     * @param succeeded 确认成功数；无 root 的降级停止固定为 0（无法确认）
     * @param usedRoot 是否走了 root 通道
     * @param degraded 是否发生了降级（root 失败 → killBackgroundProcesses）
     */
    data class Report(
        val action: String,
        val attempted: Int,
        val succeeded: Int,
        val usedRoot: Boolean,
        val degraded: Boolean = false,
        val detail: String = "",
    ) {
        /** 可直接 Toast 的一句话结论。 */
        fun summary(): String = when {
            attempted == 0 -> "$action：没有生效中的作用域目标"
            degraded -> "$action：已请求系统结束后台进程（无 root，前台进程可能仍在运行）"
            succeeded == attempted && attempted > 0 -> "$action：$succeeded/$attempted 个目标已完成"
            succeeded > 0 -> "$action：成功 $succeeded/$attempted（$detail）"
            else -> "${action}失败：$detail"
        }
    }

    /** 强制停止一批作用域包（所有进程，含前台）。 */
    suspend fun forceStop(context: Context, packages: Collection<String>): Report =
        withContext(Dispatchers.IO) {
            forceStopBlocking(context.applicationContext, packages)
        }

    /** 启动一批作用域包（各拉起自己的 launcher activity）。 */
    suspend fun launch(context: Context, packages: Collection<String>): Report =
        withContext(Dispatchers.IO) {
            launchBlocking(context.applicationContext, packages)
        }

    private fun forceStopBlocking(context: Context, packages: Collection<String>): Report {
        val targets = sanitize(packages)
        if (targets.isEmpty()) {
            return Report(action = "强制停止", attempted = 0, succeeded = 0, usedRoot = false)
        }

        // 一条 su 里批量执行：只弹一次授权，避免 5 个目标弹 5 次。
        // 每个包单独回显 ok/fail：某个包没装/被系统拒绝时，不会让整批被误判为失败，
        // 也不会因为最后一条 am 的退出码掩盖前面已经杀掉的进程。
        val script = targets.joinToString(";") {
            "am force-stop $it >/dev/null 2>&1 && echo ok:$it || echo fail:$it"
        }
        val root = runRoot(script)
        if (root.ok) {
            val okCount = root.output.lineSequence().count { it.startsWith("ok:") }
            if (okCount == targets.size) {
                Log.i(TAG, "force-stop via root ok: ${targets.size} targets")
                return Report("强制停止", targets.size, targets.size, usedRoot = true)
            }
            if (okCount > 0) {
                val failed = root.output.lineSequence()
                    .filter { it.startsWith("fail:") }
                    .map { it.removePrefix("fail:") }
                    .toList()
                Log.w(TAG, "force-stop partially failed: $failed")
                return Report(
                    action = "强制停止",
                    attempted = targets.size,
                    succeeded = okCount,
                    usedRoot = true,
                    detail = "未停止：${failed.joinToString("、")}",
                )
            }
        }

        Log.w(TAG, "root force-stop failed (exit=${root.exitCode}): ${root.output}")
        val am = runCatching {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        if (am != null) {
            targets.forEach { pkg ->
                runCatching { am.killBackgroundProcesses(pkg) }
                    .onFailure { Log.w(TAG, "killBackgroundProcesses($pkg) failed", it) }
            }
            return Report(
                action = "强制停止",
                attempted = targets.size,
                succeeded = 0,
                usedRoot = false,
                degraded = true,
                detail = root.failureReason(),
            )
        }
        return Report(
            action = "强制停止",
            attempted = targets.size,
            succeeded = 0,
            usedRoot = false,
            detail = root.failureReason(),
        )
    }

    private fun launchBlocking(context: Context, packages: Collection<String>): Report {
        val targets = sanitize(packages)
        if (targets.isEmpty()) {
            return Report(action = "启动", attempted = 0, succeeded = 0, usedRoot = false)
        }

        val pm = context.packageManager
        var launched = 0
        var usedRoot = false
        val failures = mutableListOf<String>()

        targets.forEach { pkg ->
            val intent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val ok = runCatching { context.startActivity(intent) }.isSuccess
                if (ok) {
                    launched++
                } else {
                    failures += "$pkg（launch intent 启动失败）"
                }
            } else {
                // 非 launcher 应用（或包可见性没覆盖到）走 root monkey；
                // 成功判据同时看退出码和输出，避免把 "No activities found" 当成启动成功。
                val root = runRoot("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
                usedRoot = usedRoot || root.ok
                if (root.ok && !root.output.contains("No activities found")) {
                    launched++
                } else {
                    failures += "$pkg（没有可启动的 Activity）"
                }
            }
        }

        return Report(
            action = "启动",
            attempted = targets.size,
            succeeded = launched,
            usedRoot = usedRoot,
            detail = failures.joinToString("；"),
        )
    }

    /** 去掉空项、非法包名与重复项；包名要拼 shell，必须先过白名单。 */
    private fun sanitize(packages: Collection<String>): List<String> =
        packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.matches(SAFE_PACKAGE) }
            .distinct()
            .toList()

    private data class RootResult(
        val ok: Boolean,
        val exitCode: Int,
        val output: String,
        val timedOut: Boolean = false,
    ) {
        fun failureReason(): String = when {
            timedOut -> "root 授权等待超时"
            output.isNotBlank() -> output.take(120)
            else -> "su 退出码 $exitCode"
        }
    }

    /**
     * 执行 `su -c <script>`。
     *
     * 用 `redirectErrorStream(true)` 合并 stderr：`am` / `su` 的输出都很短，
     * 但两条流分开读有 pipe 缓冲区写满导致 waitFor 死锁的风险，合并最稳。
     * 超时后主动 destroy，绝不把 UI 线程/协程一直挂着。
     */
    private fun runRoot(script: String): RootResult {
        var process: Process? = null
        return try {
            val proc = ProcessBuilder(RootChecker.suBinary(), "-c", script)
                .redirectErrorStream(true)
                .start()
            process = proc
            val finished = proc.waitFor(ROOT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                // destroy() 只是发 SIGTERM，su / 被它拉起的子进程可能忽略，
                // 结果是超时后进程继续占着。必须 destroyForcibly 强杀。
                proc.destroyForcibly()
                Log.w(TAG, "su timeout: $script")
                RootResult(ok = false, exitCode = -1, output = "", timedOut = true)
            } else {
                val output = proc.inputStream.bufferedReader().use { it.readText() }.trim()
                val code = runCatching { proc.exitValue() }.getOrDefault(-1)
                RootResult(ok = code == 0, exitCode = code, output = output)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "runRoot failed: $script", t)
            RootResult(ok = false, exitCode = -1, output = t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { process?.destroyForcibly() }
        }
    }
}
