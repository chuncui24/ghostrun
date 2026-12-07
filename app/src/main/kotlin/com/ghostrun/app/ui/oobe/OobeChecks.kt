package com.ghostrun.app.ui.oobe

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.xposed.ScopeTargets
import com.ghostrun.app.xposed.XposedManager

/**
 * OOBE 各步骤的实时环境检查。
 *
 * 复用 [EnvironmentChecker]（root / LSPosed / 模块启用 / 作用域 / 模拟位置 / 定位权限）
 * 保证引导页与首页自检**同一口径**：两处结论不一致会直接被用户当成 bug。
 * 额外补引导页独有的两项：通知权限（前台服务通知）与 WRITE_SECURE_SETTINGS（步频发布）。
 *
 * 全部在 IO 线程调用（root 探测最多 1.2s，模拟位置探测会走 Binder），不要在主线程调。
 */
object OobeChecks {

    fun evaluate(context: Context): Map<OobeStepId, OobeCheck> {
        val env = runCatching { EnvironmentChecker(context).checkAll() }
            .getOrDefault(emptyList())
            .associateBy { it.id }

        fun fromEnv(id: String): OobeCheck? = env[id]?.let {
            OobeCheck(status = it.status, value = it.value, detail = it.detail)
        }

        fun granted(permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        return buildMap {
            fromEnv(EnvironmentChecker.ID_ROOT)?.let { put(OobeStepId.ROOT, it) }

            put(OobeStepId.LSPOSED, lsposedCheck(context, fromEnv(EnvironmentChecker.ID_LSPOSED)))

            fromEnv(EnvironmentChecker.ID_MOCK_PERMISSION)?.let { put(OobeStepId.MOCK_LOCATION, it) }
            fromEnv(EnvironmentChecker.ID_LOCATION_PERMISSION)?.let { put(OobeStepId.LOCATION, it) }

            val notificationGranted = granted(Manifest.permission.POST_NOTIFICATIONS)
            put(
                OobeStepId.FOREGROUND,
                if (notificationGranted) {
                    OobeCheck(EnvStatus.OK, "已授予", "状态通知可见，前台服务通知不会被隐藏")
                } else {
                    // 通知权限是非必要权限：未授予只影响通知可见性，不能当作阻塞错误。
                    OobeCheck(
                        EnvStatus.WARN,
                        "未授予（可选）",
                        "状态通知不可见，但不影响模拟；需要时可到系统设置里开启通知",
                    )
                },
            )

            val activityGranted = granted(Manifest.permission.ACTIVITY_RECOGNITION)
            put(
                OobeStepId.ACTIVITY_RECOGNITION,
                if (activityGranted) {
                    OobeCheck(EnvStatus.OK, "已授予", "真实跑步联动可用")
                } else {
                    OobeCheck(EnvStatus.WARN, "未授予", "联动模式会回退为固定配速；不用联动可以跳过")
                },
            )

            val secureGranted = granted(Manifest.permission.WRITE_SECURE_SETTINGS)
            put(
                OobeStepId.WRITE_SECURE,
                if (secureGranted) {
                    OobeCheck(EnvStatus.OK, "已授予", "步频状态可以写入 Settings.Global 跨进程通道")
                } else {
                    OobeCheck(
                        EnvStatus.WARN,
                        "未授予",
                        "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS",
                    )
                },
            )

            put(
                OobeStepId.LEAK_NOTICE,
                OobeCheck(
                    EnvStatus.OK,
                    "自动清理已启用",
                    "启动时会检测 MockLocationService 是否存活，已退出则清理残留的 mock provider",
                ),
            )
        }
    }

    /**
     * 作用域检查：目标集合来自「预设勾选 + 自定义」（#29/#41），和设置页同一个口径。
     */
    private fun lsposedCheck(context: Context, lsposedEnv: OobeCheck?): OobeCheck {
        val targets = ScopeTargets.effective(SettingsStore(context))
        if (!XposedManager.isConnected) {
            return OobeCheck(
                EnvStatus.WARN,
                "未连接",
                lsposedEnv?.detail ?: "未连接到 LSPosed 框架；基础模拟定位不依赖它，可以跳过",
            )
        }
        if (targets.isEmpty()) {
            return OobeCheck(
                EnvStatus.WARN,
                "未选择目标",
                "下方「注入作用域」还没有勾选任何目标，点选后再申请；当前不会注入任何 App",
            )
        }
        val scope = XposedManager.refreshScope()
        val covered = targets.filter { it in scope }
        return when {
            covered.size == targets.size -> OobeCheck(
                EnvStatus.OK,
                "已生效",
                "模块已启用，作用域已覆盖全部 ${targets.size} 个目标",
            )
            covered.isNotEmpty() -> OobeCheck(
                EnvStatus.WARN,
                "已覆盖 ${covered.size}/${targets.size}",
                "未覆盖：" + (targets - covered.toSet()).joinToString("、"),
            )
            scope.isEmpty() -> OobeCheck(
                EnvStatus.WARN,
                "待申请作用域",
                "模块已连接，但还没有生效作用域；点「申请作用域」后在通知栏同意",
            )
            else -> OobeCheck(
                EnvStatus.WARN,
                "未覆盖目标",
                "当前作用域：${scope.joinToString("、")}；目标 ${targets.joinToString("、")} 不在其中",
            )
        }
    }
}
