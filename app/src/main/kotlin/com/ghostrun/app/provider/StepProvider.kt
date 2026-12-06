package com.ghostrun.app.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.ghostrun.app.data.SettingsStore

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
        return caller == ctx.packageName ||
            caller == com.ghostrun.app.xposed.GhostRunModule.TARGET_YUNZHI ||
            caller in com.ghostrun.app.xposed.GhostRunModule.PRESET_TARGETS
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
                val steps = prefs.getLong(SettingsStore.KEY_STEPS, 0L)
                val cadence = prefs.getFloat(SettingsStore.KEY_CADENCE, 172f)
                val speed = prefs.getFloat(SettingsStore.KEY_SPEED, 2.8f)
                val heartRate = prefs.getInt(SettingsStore.KEY_HEART_RATE, 0)

                bundle.putBoolean("running", running)
                bundle.putLong("steps", steps)
                bundle.putFloat("cadence", cadence)
                bundle.putFloat("speed", speed)
                bundle.putInt("heart_rate", heartRate)
                bundle.putString("hr_strategy", store.heartRateStrategy.name)
                bundle.putString("hr_profile", store.heartRateProfile.name)
                bundle.putString("wifi_block", store.wifiBlockMode.name)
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

        private const val TAG = "GhostRunStepProvider"
    }
}
