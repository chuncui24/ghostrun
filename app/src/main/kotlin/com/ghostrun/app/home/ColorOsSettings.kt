package com.ghostrun.app.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import com.ghostrun.app.service.LiveUpdate
import java.util.Locale

enum class ColorOsEntry {
    /** 流体云 / 实况通知权限。 */
    FLUID_CLOUD,

    /** 耗电管理 → 允许完全后台行为。 */
    BATTERY,

    /** 允许自启动。 */
    AUTOSTART,
}

object ColorOsSettings {

    private const val PROP_OPLUS_ROM = "ro.build.version.oplusrom"
    private const val PROP_OPPO_ROM = "ro.build.version.opporom"
    private val OPLUS_BRANDS = setOf("oppo", "oneplus", "realme")

    private val detectedColorOs: Boolean by lazy {
        var oplusRom: String? = null
        var oppoRom: String? = null
        val reflectionSucceeded = try {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            oplusRom = getMethod.invoke(null, PROP_OPLUS_ROM, "") as? String
            oppoRom = getMethod.invoke(null, PROP_OPPO_ROM, "") as? String
            true
        } catch (_: Throwable) {
            false
        }
        detectColorOs(
            oplusRom = oplusRom,
            oppoRom = oppoRom,
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            reflectionSucceeded = reflectionSucceeded,
        )
    }

    internal fun detectColorOs(
        oplusRom: String?,
        oppoRom: String?,
        manufacturer: String,
        brand: String,
        reflectionSucceeded: Boolean,
    ): Boolean {
        if (!oplusRom.isNullOrBlank() || !oppoRom.isNullOrBlank()) return true
        if (reflectionSucceeded) return false
        val m = manufacturer.lowercase(Locale.ROOT)
        val b = brand.lowercase(Locale.ROOT)
        return m in OPLUS_BRANDS || b in OPLUS_BRANDS
    }

    fun isColorOs(): Boolean = detectedColorOs

    fun isBatteryUnrestricted(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    fun open(context: Context, entry: ColorOsEntry): Boolean {
        if (entry == ColorOsEntry.FLUID_CLOUD) {
            return LiveUpdate.openSettings(context)
        }
        for (intent in candidates(entry)) {
            if (startQuietly(context, intent)) return true
        }
        val fallback = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = startQuietly(context, fallback)
        if (opened) {
            val message = when (entry) {
                ColorOsEntry.BATTERY -> "已打开应用信息，请在耗电管理中设为允许完全后台行为"
                ColorOsEntry.AUTOSTART -> "已打开应用信息，请手动开启自启动与后台运行权限"
                ColorOsEntry.FLUID_CLOUD -> "已打开应用信息，请在通知管理中开启流体云"
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
        return opened
    }

    private fun candidates(entry: ColorOsEntry): List<Intent> {
        val list = when (entry) {
            ColorOsEntry.FLUID_CLOUD -> emptyList()
            ColorOsEntry.BATTERY -> listOf(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                Intent().setComponent(
                    ComponentName(
                        "com.oplus.battery",
                        "com.oplus.battery.freezer.FrozenAppListActivity",
                    ),
                ),
            )
            ColorOsEntry.AUTOSTART -> listOf(
                Intent().setComponent(
                    ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                    ),
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.startupapp.StartupAppListActivity",
                    ),
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.permission.startupapp.StartupAppListActivity",
                    ),
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.coloros.oppoguardelf",
                        "com.coloros.oppoguardelf.bootmanager.bootallowlist.BootAllowListActivity",
                    ),
                ),
            )
        }
        return list.onEach { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    }

    private fun startQuietly(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: Throwable) {
        false
    }
}
