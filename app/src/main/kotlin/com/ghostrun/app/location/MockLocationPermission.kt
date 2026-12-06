package com.ghostrun.app.location

import android.app.AppOpsManager
import android.content.Context
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Process

/**
 * 模拟位置权限检测。
 *
 * 真机上单看 AppOps 不够稳：不同 ROM 对 android:mock_location 的返回值不一致。
 * 这里采用「AppOps 或实测通过」双通道：
 * - AppOps 通过：通常是开发者选项里选了 GhostRun；
 * - 实测通过：能 addTestProvider 就说明系统允许本应用注入模拟位置。
 *
 * 实测使用独立临时 provider，不碰 GPS/NETWORK，避免影响正在运行的服务。
 */
object MockLocationPermission {

    data class Report(
        val granted: Boolean,
        val appOpsMode: String,
        val probeOk: Boolean,
        val detail: String,
    )

    fun report(context: Context): Report {
        val appOpsResult = appOpsMode(context)
        // AppOps 已经明确「允许」时不再做实测：实测要真的 add/remove 一个 TestProvider，
        // 是走 system_server 的 Binder 调用，而调用点在 onCreate / 每次 onResume / 每次点「开始模拟」，
        // 全在主线程上。开发者选项里选了 GhostRun 之后 AppOps 就是 MODE_ALLOWED，实测是多余的。
        if (appOpsResult == AppOpsManager.MODE_ALLOWED) {
            return Report(
                granted = true,
                appOpsMode = appOpsModeName(appOpsResult),
                probeOk = true,
                detail = "AppOps=" + appOpsModeName(appOpsResult) + " · 已授权",
            )
        }
        val probeResult = probeTestProvider(context)
        val granted = probeResult
        val detail = if (granted) {
            "AppOps=" + appOpsModeName(appOpsResult) + " · 实测=" + yesNo(probeResult)
        } else {
            "开发者选项未授权；AppOps=" + appOpsModeName(appOpsResult) + " · 实测失败"
        }
        return Report(granted, appOpsModeName(appOpsResult), probeResult, detail)
    }

    fun isGranted(context: Context): Boolean = report(context).granted

    private fun appOpsMode(context: Context): Int = try {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_MOCK_LOCATION,
            Process.myUid(),
            context.packageName,
        )
    } catch (t: Throwable) {
        AppOpsManager.MODE_ERRORED
    }

    private fun probeTestProvider(context: Context): Boolean {
        val locationManager = try {
            context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        } catch (t: Throwable) {
            return false
        }
        val providerName = PROBE_PROVIDER
        return try {
            try {
                locationManager.removeTestProvider(providerName)
            } catch (_: Throwable) {
            }
            locationManager.addTestProvider(
                providerName,
                false,
                false,
                false,
                false,
                true,
                true,
                true,
                ProviderProperties.POWER_USAGE_LOW,
                ProviderProperties.ACCURACY_FINE,
            )
            locationManager.setTestProviderEnabled(providerName, true)
            true
        } catch (se: SecurityException) {
            false
        } catch (t: Throwable) {
            false
        } finally {
            try {
                locationManager.setTestProviderEnabled(providerName, false)
                locationManager.removeTestProvider(providerName)
            } catch (_: Throwable) {
            }
        }
    }

    private fun appOpsModeName(mode: Int): String = when (mode) {
        AppOpsManager.MODE_ALLOWED -> "允许"
        AppOpsManager.MODE_IGNORED -> "忽略"
        AppOpsManager.MODE_DEFAULT -> "默认"
        AppOpsManager.MODE_ERRORED -> "错误"
        else -> mode.toString()
    }

    private fun yesNo(value: Boolean): String = if (value) "通过" else "失败"

    private const val PROBE_PROVIDER = "ghostrun_mock_probe"
}
