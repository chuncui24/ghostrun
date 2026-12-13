package com.ghostrun.app.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.service.MockLocationService

/**
 * 外部广播自动化控制（默认关闭，需在设置页显式开启 `externalControlEnabled`）。
 *
 * 支持 ADB / Tasker 发送：
 * - `com.ghostrun.app.action.START`
 * - `com.ghostrun.app.action.PAUSE`
 * - `com.ghostrun.app.action.RESUME`
 * - `com.ghostrun.app.action.STOP`
 */
class ExternalControlReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (!SettingsStore(context).externalControlEnabled) {
            Log.i(TAG, "ignored $action (external control disabled)")
            return
        }
        val serviceAction = when (action) {
            ACTION_START -> MockLocationService.ACTION_START
            ACTION_PAUSE -> MockLocationService.ACTION_PAUSE
            ACTION_RESUME -> MockLocationService.ACTION_RESUME
            ACTION_STOP -> MockLocationService.ACTION_STOP
            else -> return
        }
        val svcIntent = Intent(context, MockLocationService::class.java).apply {
            this.action = serviceAction
        }
        runCatching {
            if (serviceAction == MockLocationService.ACTION_START) {
                context.startForegroundService(svcIntent)
            } else {
                context.startService(svcIntent)
            }
        }.onFailure {
            Log.w(TAG, "forward $action failed: ${it.message}")
        }
    }

    companion object {
        private const val TAG = "GhostRunExtCtrl"
        const val ACTION_START = "com.ghostrun.app.action.START"
        const val ACTION_PAUSE = "com.ghostrun.app.action.PAUSE"
        const val ACTION_RESUME = "com.ghostrun.app.action.RESUME"
        const val ACTION_STOP = "com.ghostrun.app.action.STOP"
    }
}
