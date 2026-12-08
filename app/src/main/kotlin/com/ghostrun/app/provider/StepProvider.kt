package com.ghostrun.app.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.xposed.ScopeTargets

/**
 * 跨进程运动状态与步数提供者。
 * 供 LSPosed 模块（在目标进程如 com.yunzhi.tiyu 中）低延迟、跨沙箱获取 GhostRun 的实时模拟步数、步频与运行状态。
 */
class StepProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    /**
     * 允许读取模拟状态的调用方：本应用自己 + LSPosed 模块所在的目标进程。
     *
     * 模块代码跑在目标 App 的进程里，所以 `callingPackage` 是目标包名而不是 GhostRun。
     * 调用方为 null 时（极少数 ROM 不给 attribution）按拒绝处理，宁可模块走
     * Settings.Global 兜底通道，也不把状态开放给未知调用方。
     */
    private fun isCallerAllowed(): Boolean {
        val ctx = context ?: return false
        val caller = callingPackage ?: return false
        if (caller == ctx.packageName) return true
        if (caller == com.ghostrun.app.xposed.PresetTargets.TARGET_YUNZHI) return true
        if (caller in com.ghostrun.app.xposed.PresetTargets.PRESET_TARGETS) return true
        // #29：用户自定义补充的作用域目标也要放行，否则模块在自定义包进程里
        // 读不到状态（表现为「名字填了但 hook 不生效」）。
        return try {
            val store = SettingsStore(ctx)
            caller in store.customScopeTargets
        } catch (_: Throwable) {
            false
        }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val bundle = Bundle()
        val ctx = context ?: return bundle
        if (!isCallerAllowed()) {
            // Provider 是 exported 的（目标进程里的 LSPosed 模块要跨沙箱读它），
            // 不做调用方校验就等于把「用户正在用模拟定位」广播给全机任何应用。
            android.util.Log.w(TAG, "rejected call from ${callingPackage}")
            return bundle
        }
        val prefs = ctx.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)

        when (method) {
            METHOD_GET_SIM_STATE -> {
                val store = SettingsStore(ctx)
                val running = prefs.getBoolean(SettingsStore.KEY_RUNNING, false)
                val paused = prefs.getBoolean(SettingsStore.KEY_PAUSED, false)
                val steps = prefs.getLong(SettingsStore.KEY_STEPS, 0L)
                val cadence = prefs.getFloat(SettingsStore.KEY_CADENCE, 172f)
                val speed = prefs.getFloat(SettingsStore.KEY_SPEED, 2.8f)
                val heartRate = prefs.getInt(SettingsStore.KEY_HEART_RATE, 0)

                bundle.putBoolean("running", running)
                bundle.putBoolean("paused", paused)
                bundle.putLong("steps", steps)
                bundle.putFloat("cadence", cadence)
                bundle.putFloat("speed", speed)
                bundle.putInt("heart_rate", heartRate)
                bundle.putString("hr_strategy", store.heartRateStrategy.name)
                bundle.putString("hr_profile", store.heartRateProfile.name)
                bundle.putString("wifi_block", store.wifiBlockMode.name)

                // #75：目标 App 的 GNSS/罗盘伪装需要和注入 Location 同一帧的数据。
                // 坐标用 long 位模式传（Bundle 的 getFloat 会让 39°N 附近产生 ~1m 误差）。
                bundle.putLong("frame_lat_bits", prefs.getLong(SettingsStore.KEY_FRAME_LAT_BITS, 0L))
                bundle.putLong("frame_lng_bits", prefs.getLong(SettingsStore.KEY_FRAME_LNG_BITS, 0L))
                bundle.putFloat("frame_alt", prefs.getFloat(SettingsStore.KEY_FRAME_ALT, 0f))
                bundle.putFloat("frame_bearing", prefs.getFloat(SettingsStore.KEY_FRAME_BEARING, 0f))
                bundle.putInt("satellites", prefs.getInt(SettingsStore.KEY_FRAME_SATELLITES, 0))
                bundle.putFloat("hdop", prefs.getFloat(SettingsStore.KEY_FRAME_HDOP, 0f))
                bundle.putFloat("accuracy", prefs.getFloat(SettingsStore.KEY_FRAME_ACCURACY, 0f))
                bundle.putInt("signal_quality", prefs.getInt(SettingsStore.KEY_FRAME_SIGNAL_QUALITY, 0))
                bundle.putBoolean("fixed", prefs.getBoolean(SettingsStore.KEY_FRAME_FIXED, false))
            }

            // #29：把「生效作用域目标集合」下发给模块，模块在 onPackageReady 里判断
            // 当前包名是否在其中，从而支持用户自定义的包名（不框死预设列表）。
            METHOD_GET_SCOPE_TARGETS -> {
                val store = SettingsStore(ctx)
                val effective = ScopeTargets.effective(store)
                bundle.putStringArrayList("targets", ArrayList(effective))
                // 回传「用户是否显式配置过」。注意：配置为空（一个都不选）时 targets 是空列表，
                // 但 configured=true，模块不能把空列表当成「Provider 不可用」而回退预设。
                bundle.putBoolean("configured", store.scopeConfigured)
            }
        }
        return bundle
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY = "com.ghostrun.app.step_provider"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY")
        const val METHOD_GET_SIM_STATE = "get_sim_state"

        /** #29：查询生效作用域目标集合（返回 `targets` 列表 + `configured` 标志）。 */
        const val METHOD_GET_SCOPE_TARGETS = "get_scope_targets"

        private const val TAG = "GhostRunStepProvider"
    }
}
