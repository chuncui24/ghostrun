package com.ghostrun.app.xposed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * 覆盖安装 / 开机后自动触发一次 API 102 热重载（阶段 1，2026-12-13）。
 *
 * 背景：手动热重载按钮之外，覆盖安装后目标进程会继续跑旧代模块，
 * AGENTS.md 记录的「偶发旧模块残留」即来源于此。
 *
 * 这里只负责「在合适的时机喊一声」：
 * - `MY_PACKAGE_REPLACED`：模块自身被覆盖安装（含同版本号 Debug 重装）；
 * - `BOOT_COMPLETED`：开机后目标 App 可能在模块更新前就已被拉起。
 *
 * 真正的冷却 / 退避 / 永久跳过逻辑都在 [XposedManager.autoHotReloadIfNeeded] 里，
 * 重复触发是安全的。服务还没连上时什么都不做，连上后由 `onServiceBind` 补一次。
 */
class AutoHotReloadReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.i(TAG, "auto hot reload trigger: $action")
        // 广播可能在 Application.onCreate 之前到达：init 幂等，重复调用无副作用。
        XposedManager.init(context.applicationContext)
        XposedManager.autoHotReloadIfNeeded("broadcast:$action")
    }

    private companion object {
        private const val TAG = "GhostRunAutoReload"
    }
}
