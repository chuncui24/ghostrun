package com.ghostrun.app.root

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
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
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val line = reader.readLine()
            val finished = process.waitFor(1200, TimeUnit.MILLISECONDS)
            if (finished && process.exitValue() == 0 && line != null && line.contains("uid=0")) {
                isGranted = true
                uidOutput = line.trim()
            } else if (!finished) {
                process.destroy()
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
            val process = Runtime.getRuntime().exec(arrayOf("which", "su"))
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val line = reader.readLine()
            val finished = process.waitFor(800, TimeUnit.MILLISECONDS)
            finished && process.exitValue() == 0 && !line.isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * 异步申请 root 权限，触发系统 Magisk/KernelSU/APatch 授权弹窗。
     */
    fun requestRoot(onResult: (Boolean) -> Unit) {
        Thread {
            try {
                val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
                val reader = BufferedReader(InputStreamReader(process.inputStream))
                val line = reader.readLine()
                val finished = process.waitFor(15, TimeUnit.SECONDS)
                val ok = finished && process.exitValue() == 0 && line != null && line.contains("uid=0")
                Log.i(TAG, "requestRoot: result=$ok, exitValue=${if (finished) process.exitValue() else -1}, line=$line")
                if (ok) {
                    try {
                        Runtime.getRuntime().exec(arrayOf("su", "-c", "pm grant com.ghostrun.app android.permission.WRITE_SECURE_SETTINGS"))
                    } catch (_: Throwable) {}
                }
                onResult(ok)
            } catch (t: Throwable) {
                Log.e(TAG, "requestRoot error", t)
                onResult(false)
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
                detail = report.uidOutput ?: "uid=0(root) 已生效",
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
                detail = "未检测到 su 二进制（基础模拟定位仍可正常使用）",
            )
        }
    }
}
