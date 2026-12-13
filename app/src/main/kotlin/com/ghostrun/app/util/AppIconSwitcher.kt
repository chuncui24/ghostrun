package com.ghostrun.app.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.ghostrun.app.data.SettingsStore

/**
 * 可切换应用图标样式（通过 AndroidManifest 的 `<activity-alias>` 切换桌面入口）。
 */
enum class AppIconStyle(val key: String, val label: String, val componentClass: String) {
    DEFAULT("DEFAULT", "默认图标", "com.ghostrun.app.MainActivity"),
    CALCULATOR("CALCULATOR", "计算器伪装", "com.ghostrun.app.AliasCalculator"),
    NOTES("NOTES", "便签伪装", "com.ghostrun.app.AliasNotes");

    companion object {
        fun fromKey(key: String): AppIconStyle =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

object AppIconSwitcher {

    fun apply(context: Context, style: AppIconStyle) {
        val pm = context.packageManager
        val pkg = context.packageName
        SettingsStore(context).appIconStyle = style.key
        for (entry in AppIconStyle.entries) {
            val state = if (entry == style) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, entry.componentClass),
                    state,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
