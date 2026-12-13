package com.ghostrun.app.root

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 路径无关的多重 Root 检测与授权申请。
 */
object RootChecker {

    private const val TAG = "GhostRunRoot"

    private val SU_PATHS = arrayOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/vendor/bin/su",
        "/system/sd/xbin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/data/adb/magisk/su",
    )

    private val ROOT_MANAGERS = arrayOf(
        "com.topjohnwu.magisk",
        "me.weishu.kernelsu",
        "me.bmax.apatch",
        "io.github.a13e300.ksu",
    )

    @Volatile
    private var cachedSuBinary: String? = null

    /**
     * 实际可用的 `su` 可执行文件路径。
     *
     * 非标准 Root（KernelSU / APatch / 临时 Root）不一定有 `/system/bin/su`，
     * 直接写死 `su` 会依赖 PATH；这里按常见路径探测一次并缓存，找不到再回退 "su"。
     */
    fun suBinary(): String {
        cachedSuBinary?.let { return it }
        val found = SU_PATHS.firstOrNull { File(it).exists() } ?: "su"
        cachedSuBinary = found
        return found
    }

    /** 清除缓存（例如用户刚完成 Root，重新检测时调用）。 */
    fun resetSuBinaryCache() {
        cachedSuBinary = null
    }

    data class RootReport(
        val isGranted: Boolean,
        val isBinaryPresent: Boolean,
        val managerPkg: String?,
        val uidOutput: String?,
    )

    fun check(context: Context): RootReport {
        // 1. 尝试非阻塞/短时执行 su -c id
        var isGranted = false
        var uidOutput: String? = null
        try {
            // 合并 stderr + 先带超时等待再读输出：
            // 旧写法先 readLine() 再 waitFor(1200ms)，su 等 root 授权弹窗时
            // readLine() 会永久阻塞，后面那个超时形同虚设。
            val process = ProcessBuilder(suBinary(), "-c", "id").redirectErrorStream(true).start()
            val finished = process.waitFor(1200, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
            } else {
                val line = runCatching {
                    process.inputStream.bufferedReader().use { it.readLine() }
                }.getOrNull()
                val code = runCatching { process.exitValue() }.getOrDefault(-1)
                if (code == 0 && line != null && line.contains("uid=0")) {
                    isGranted = true
                    uidOutput = line.trim()
                }
            }
        } catch (_: Throwable) {
        }

        // 2. 检测 su 二进制文件
        val isBinaryPresent = isGranted || hasSuBinary()

        // 3. 检测常见 root 管理器包名
        var managerPkg: String? = null
        val pm = context.packageManager
        for (pkg in ROOT_MANAGERS) {
            try {
                pm.getPackageInfo(pkg, 0)
                managerPkg = pkg
                break
            } catch (_: PackageManager.NameNotFoundException) {
            }
        }

        val report = RootReport(
            isGranted = isGranted,
            isBinaryPresent = isBinaryPresent,
            managerPkg = managerPkg,
            uidOutput = uidOutput,
        )
        Log.d(TAG, "check: granted=$isGranted, binaryPresent=$isBinaryPresent, manager=$managerPkg, uid=$uidOutput")
        return report
    }

    private fun hasSuBinary(): Boolean {
        for (path in SU_PATHS) {
            if (File(path).exists()) return true
        }
        return try {
            val process = ProcessBuilder("which", "su").redirectErrorStream(true).start()
            val finished = process.waitFor(800, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                false
            } else {
                val line = runCatching {
                    process.inputStream.bufferedReader().use { it.readLine() }
                }.getOrNull()
                val code = runCatching { process.exitValue() }.getOrDefault(-1)
                code == 0 && !line.isNullOrBlank()
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * 异步申请 root 权限，触发系统 Magisk/KernelSU/APatch 授权弹窗。
     *
     * @param packageName 要授予 WRITE_SECURE_SETTINGS 的包名；调用方应传
     *   `context.packageName`，fork 改包名后硬编码会 grant 给不存在的包。
     * @param onResult **在主线程回调**（调用方多半直接更新 UI）。
     */
    fun requestRoot(
        packageName: String = "com.ghostrun.app",
        onResult: (Boolean) -> Unit,
    ) {
        // 包名会拼进 su -c 的 shell 字符串，必须先收敛字符集防注入。
        val safePkg = packageName.takeIf { it.matches(Regex("[A-Za-z0-9._]+")) }
            ?: "com.ghostrun.app"
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        fun deliver(ok: Boolean) = mainHandler.post { onResult(ok) }

        Thread {
            try {
                val process = ProcessBuilder(suBinary(), "-c", "id").redirectErrorStream(true).start()
                val finished = process.waitFor(15, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    Log.i(TAG, "requestRoot: timeout")
                    deliver(false)
                    return@Thread
                }
                val line = runCatching {
                    process.inputStream.bufferedReader().use { it.readLine() }
                }.getOrNull()
                val code = runCatching { process.exitValue() }.getOrDefault(-1)
                val ok = code == 0 && line != null && line.contains("uid=0")
                Log.i(TAG, "requestRoot: result=$ok, exitValue=$code, line=$line")
                if (ok) {
                    try {
                        val grant = ProcessBuilder(
                            suBinary(), "-c",
                            "pm grant $safePkg android.permission.WRITE_SECURE_SETTINGS",
                        ).redirectErrorStream(true).start()
                        if (!grant.waitFor(10, TimeUnit.SECONDS)) grant.destroyForcibly()
                    } catch (_: Throwable) {
                    }
                }
                deliver(ok)
            } catch (t: Throwable) {
                Log.e(TAG, "requestRoot error", t)
                deliver(false)
            }
        }.start()
    }

    fun toEnvCheck(report: RootReport): EnvCheck {
        return when {
            report.isGranted -> EnvCheck(
                id = EnvironmentChecker.ID_ROOT,
                label = "root",
                value = "已授权",
                status = EnvStatus.OK,
                detail = report.uidOutput ?: "Root 权限已就绪",
            )
            report.isBinaryPresent || report.managerPkg != null -> EnvCheck(
                id = EnvironmentChecker.ID_ROOT,
                label = "root",
                value = "未授权",
                status = EnvStatus.WARN,
                detail = "检测到 Root 环境但尚未授权给 GhostRun",
            )
            else -> EnvCheck(
                id = EnvironmentChecker.ID_ROOT,
                label = "root",
                value = "未 Root",
                status = EnvStatus.WARN,
                detail = "手机未 Root（不影响使用基础模拟定位功能）",
            )
        }
    }
}
