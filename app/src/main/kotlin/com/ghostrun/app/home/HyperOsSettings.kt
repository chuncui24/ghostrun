package com.ghostrun.app.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast

/**
 * 权限引导里的 HyperOS 专属系统入口。
 *
 * 小米把「省电策略 / 自启动 / 后台弹出界面」放在安全中心（com.miui.securitycenter）
 * 与 PowerKeeper（com.miui.powerkeeper）里，既不在标准 Android 权限模型里，
 * 也没有公开的检查 API。能做的只有两件事：
 *
 * 1. 用官方 Intent / 组件名把用户送到对应开关；
 * 2. 电池优化白名单这类有标准 API 的状态做真实检测，查不到的诚实显示「需手动确认」。
 *
 * 组件名在不同 HyperOS 版本会变，这里统一按「官方 action → 组件名 → 应用详情」
 * 三级回退，保证任何版本点下去都有响应，不会出现「点了没反应」。
 */
enum class HyperOsEntry {
    /** 省电策略 → 无限制。 */
    BATTERY_SAVER,

    /** 自启动。 */
    AUTOSTART,

    /** 后台弹出界面（其他权限）。 */
    BACKGROUND_POPUP,
}

object HyperOsSettings {

    private const val SECURITY_CENTER_PKG = "com.miui.securitycenter"
    private const val POWER_KEEPER_PKG = "com.miui.powerkeeper"

    /** 是否小米系设备（HyperOS / MIUI）。非小米设备不展示这一组入口。 */
    fun isHyperOs(): Boolean {
        val manufacturer = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        return manufacturer == "xiaomi" ||
            brand == "xiaomi" ||
            brand == "redmi" ||
            brand == "poco"
    }

    /**
     * 是否已加入系统电池优化白名单。
     *
     * HyperOS 的「省电策略 → 无限制」会同步到该白名单，是目前唯一可编程读取的状态。
     */
    fun isBatteryUnrestricted(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    /**
     * 打开对应系统设置页。
     *
     * @return true 表示至少有一个入口被成功拉起。
     */
    fun open(context: Context, entry: HyperOsEntry): Boolean {
        for (intent in candidates(context, entry)) {
            if (startQuietly(context, intent)) return true
        }

        // 所有深链都失效（ROM 精简了安全中心等）时退回应用信息页，
        // 用户仍可沿「应用信息 → 权限 / 省电策略」手动找到开关。
        val fallback = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = startQuietly(context, fallback)
        if (opened) {
            Toast.makeText(
                context,
                "已打开应用信息，请手动进入对应的权限 / 省电设置",
                Toast.LENGTH_LONG,
            ).show()
        }
        return opened
    }

    private fun candidates(context: Context, entry: HyperOsEntry): List<Intent> {
        val pkg = context.packageName
        val label = runCatching {
            context.applicationInfo.loadLabel(context.packageManager).toString()
        }.getOrDefault("GhostRun")

        val list = when (entry) {
            HyperOsEntry.BATTERY_SAVER -> listOf(
                // HyperOS / MIUI 神隐模式（应用智能省电）单应用配置页。
                // 小米官方文档允许三方应用直接拉起该页面查看/调整对自己的限制。
                Intent("miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY")
                    .setPackage(POWER_KEEPER_PKG)
                    .putExtra("package_name", pkg)
                    .putExtra("package_label", label),
                Intent()
                    .setComponent(
                        ComponentName(
                            POWER_KEEPER_PKG,
                            "$POWER_KEEPER_PKG.ui.HiddenAppsConfigActivity",
                        ),
                    )
                    .putExtra("package_name", pkg)
                    .putExtra("package_label", label),
                Intent()
                    .setComponent(
                        ComponentName(
                            POWER_KEEPER_PKG,
                            "$POWER_KEEPER_PKG.ui.HiddenAppsConfigActivityAlias",
                        ),
                    )
                    .putExtra("package_name", pkg)
                    .putExtra("package_label", label),
                // 列表页兜底：没有单应用配置页时，至少把用户送到「应用智能省电」列表。
                Intent("miui.intent.action.POWER_HIDE_MODE_APP_LIST")
                    .setPackage(POWER_KEEPER_PKG),
            )

            HyperOsEntry.AUTOSTART -> listOf(
                Intent().setComponent(
                    ComponentName(
                        SECURITY_CENTER_PKG,
                        "$SECURITY_CENTER_PKG.permcenter.autostart.AutoStartManagementActivity",
                    ),
                ),
                // 旧版 MIUI 的别名入口。
                Intent().setComponent(
                    ComponentName(
                        SECURITY_CENTER_PKG,
                        "$SECURITY_CENTER_PKG.permcenter.autostart.AutoStartActivity",
                    ),
                ),
            )

            HyperOsEntry.BACKGROUND_POPUP -> listOf(
                // MIUI / HyperOS 统一的应用权限编辑页，「后台弹出界面」在「其他权限」里。
                Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setPackage(SECURITY_CENTER_PKG)
                    .setClassName(
                        SECURITY_CENTER_PKG,
                        "$SECURITY_CENTER_PKG.permcenter.permissions.PermissionsEditorActivity",
                    )
                    .putExtra("extra_pkgname", pkg),
                Intent()
                    .setComponent(
                        ComponentName(
                            SECURITY_CENTER_PKG,
                            "$SECURITY_CENTER_PKG.permcenter.permissions.PermissionsEditorActivity",
                        ),
                    )
                    .putExtra("extra_pkgname", pkg),
                // 更老的 MIUI 组件名。
                Intent()
                    .setComponent(
                        ComponentName(
                            SECURITY_CENTER_PKG,
                            "$SECURITY_CENTER_PKG.permcenter.permissions.AppPermissionsEditorActivity",
                        ),
                    )
                    .putExtra("extra_pkgname", pkg),
            )
        }
        return list.onEach { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    }

    private fun startQuietly(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: Throwable) {
        // 组件不存在 / 未导出 / 被 ROM 精简：换下一个候选
        false
    }
}
