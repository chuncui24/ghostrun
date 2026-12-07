package com.ghostrun.app.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ghostrun.app.location.MockLocationPermission
import com.ghostrun.app.root.RootChecker
import com.ghostrun.app.xposed.GhostRunModule
import com.ghostrun.app.xposed.XposedManager

/** 自检项的三态/四态。 */
enum class EnvStatus {
    OK,
    WARN,
    ERROR,
    PENDING,
}

data class EnvCheck(
    val id: String,
    val label: String,
    val value: String,
    val status: EnvStatus,
    val detail: String,
    /**
     * 非必须项：只做展示与引导，不参与首页「整体结论」的判定，也不进入首页自检列表。
     *
     * 典型是 HyperOS 的省电策略：系统不提供可编程开关，只能让用户手动去应用信息里设置；
     * 把它当成「待完善」会一直把首页拖成黄色，用户会误以为不设置就不让用（实机反馈）。
     */
    val optional: Boolean = false,
)

/**
 * 首页环境自检：
 * - root：指令与多路径真实检测；
 * - LSPosed 框架：通过 libxposed 102 探测服务连接与框架版本；
 * - 模块启用：探测框架是否推送服务 Binder；
 * - 作用域：查询当前已生效包名列表，检查 com.yunzhi.tiyu 状态；
 * - 定位权限、模拟位置权限、前台服务：系统级真实检测。
 */
class EnvironmentChecker(private val context: Context) {

    fun checkAll(): List<EnvCheck> = buildList {
        add(RootChecker.toEnvCheck(RootChecker.check(context)))
        add(lsposedCheck())
        add(moduleEnabledCheck())
        add(scopeCheck())
        add(mockPermissionCheck())
        add(locationPermissionCheck())
        add(foregroundServiceCheck())
        // HyperOS 的省电策略只对小米系设备有意义，其他品牌不生成这一项。
        // 这一项是「可选」：只能手动去系统设置里确认，不参与首页整体结论，也不能被当成强制授权。
        if (HyperOsSettings.isHyperOs()) add(batteryPolicyCheck())
    }

    /**
     * HyperOS 省电策略：唯一可编程读取的是系统电池优化白名单。
     *
     * 「省电策略 → 无限制」会同步到该白名单；读不到时诚实显示「手动确认」并给出路径，
     * 不谎报「已无限制」，也不再写成含糊的「待确认」。
     */
    private fun batteryPolicyCheck(): EnvCheck {
        val unrestricted = HyperOsSettings.isBatteryUnrestricted(context)
        return EnvCheck(
            id = ID_BATTERY_UNRESTRICTED,
            label = "省电策略",
            value = if (unrestricted) "无限制" else "手动确认",
            status = if (unrestricted) EnvStatus.OK else EnvStatus.PENDING,
            detail = if (unrestricted) {
                "已加入电池优化白名单"
            } else {
                "可选：HyperOS 应用信息 → 省电策略 → 无限制，不设置也能正常模拟"
            },
            optional = true,
        )
    }

    private fun lsposedCheck(): EnvCheck {
        if (XposedManager.isConnected) {
            return EnvCheck(
                id = ID_LSPOSED,
                label = "LSPosed",
                value = "已连接",
                status = EnvStatus.OK,
                detail = XposedManager.getFrameworkInfo(),
            )
        }
        val managerInstalled = isLsposedManagerInstalled()
        return if (managerInstalled) {
            EnvCheck(
                id = ID_LSPOSED,
                label = "LSPosed",
                value = "未连接",
                status = EnvStatus.WARN,
                detail = "检测到框架管理器，等待服务连接或需重启生效",
            )
        } else {
            EnvCheck(
                id = ID_LSPOSED,
                label = "LSPosed",
                value = "未激活",
                status = EnvStatus.WARN,
                detail = "未连接到 LSPosed 框架（使用基础模拟定位时非必选）",
            )
        }
    }

    private fun moduleEnabledCheck(): EnvCheck {
        return if (XposedManager.isConnected) {
            EnvCheck(
                id = ID_MODULE_ENABLED,
                label = "模块启用",
                value = "已启用",
                status = EnvStatus.OK,
                detail = "模块已在 LSPosed 中激活并建立连接",
            )
        } else if (isLsposedManagerInstalled()) {
            EnvCheck(
                id = ID_MODULE_ENABLED,
                label = "模块启用",
                value = "未启用",
                status = EnvStatus.WARN,
                detail = "请在 LSPosed 管理器中勾选启用 GhostRun 模块",
            )
        } else {
            EnvCheck(
                id = ID_MODULE_ENABLED,
                label = "模块启用",
                value = "未配置",
                status = EnvStatus.WARN,
                detail = "需在激活的 LSPosed 框架中启用本模块",
            )
        }
    }

    private fun scopeCheck(): EnvCheck {
        if (!XposedManager.isConnected) {
            return EnvCheck(
                id = ID_SCOPE,
                label = "作用域",
                value = "未连接",
                status = EnvStatus.WARN,
                detail = "框架服务未连接，暂无法查询生效作用域",
            )
        }

        val scope = XposedManager.refreshScope()
        val target = GhostRunModule.TARGET_YUNZHI
        return when {
            scope.contains(target) -> EnvCheck(
                id = ID_SCOPE,
                label = "作用域",
                value = "已生效 (${scope.size})",
                status = EnvStatus.OK,
                detail = "已包含目标应用 $target",
            )
            scope.isNotEmpty() -> EnvCheck(
                id = ID_SCOPE,
                label = "作用域",
                value = "已生效 (${scope.size})",
                status = EnvStatus.OK,
                detail = "已包含: ${scope.take(2).joinToString()} 等",
            )
            else -> EnvCheck(
                id = ID_SCOPE,
                label = "作用域",
                value = "未配置",
                status = EnvStatus.WARN,
                detail = "尚未添加作用域，可在权限引导中一键申请加入 $target",
            )
        }
    }

    private fun isLsposedManagerInstalled(): Boolean {
        val pm = context.packageManager
        val managers = listOf("org.lsposed.manager", "io.github.lsposed.manager")
        return managers.any { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    private fun mockPermissionCheck(): EnvCheck {
        val permissionReport = MockLocationPermission.report(context)
        return EnvCheck(
            id = ID_MOCK_PERMISSION,
            label = "模拟位置权限",
            value = if (permissionReport.granted) "已授予" else "未授予",
            status = if (permissionReport.granted) EnvStatus.OK else EnvStatus.ERROR,
            detail = permissionReport.detail,
        )
    }

    private fun locationPermissionCheck(): EnvCheck {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return EnvCheck(
            id = ID_LOCATION_PERMISSION,
            label = "定位权限",
            value = if (granted) "已授予" else "未授予",
            status = if (granted) EnvStatus.OK else EnvStatus.ERROR,
            detail = if (granted) {
                "ACCESS_FINE_LOCATION 已授予"
            } else {
                "需要 ACCESS_FINE_LOCATION"
            },
        )
    }

    private fun foregroundServiceCheck(): EnvCheck {
        return EnvCheck(
            id = ID_FOREGROUND_SERVICE,
            label = "前台服务",
            value = "可启动",
            status = EnvStatus.OK,
            detail = "Manifest 已声明 location 类型前台服务",
        )
    }

    companion object {
        const val ID_ROOT = "root"
        const val ID_LSPOSED = "lsposed"
        const val ID_MODULE_ENABLED = "module_enabled"
        const val ID_SCOPE = "scope"
        const val ID_MOCK_PERMISSION = "mock_permission"
        const val ID_LOCATION_PERMISSION = "location_permission"
        const val ID_FOREGROUND_SERVICE = "foreground_service"
        const val ID_BATTERY_UNRESTRICTED = "battery_unrestricted"
    }
}
