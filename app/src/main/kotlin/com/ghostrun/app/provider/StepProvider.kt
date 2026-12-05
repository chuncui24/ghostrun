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

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val bundle = Bundle()
        val ctx = context ?: return bundle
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
    }
}
