package com.ghostrun.app.location

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.ghostrun.app.service.MockLocationService
import java.util.concurrent.Executors

/**
 * 清除「上一次进程被杀后残留的 TestProvider」。
 *
 * 为什么需要这个类（#26）：
 * - 用户从最近任务划卡、或系统强杀 GhostRun 时，`onDestroy()` / `onTaskRemoved()`
 *   不一定执行，`addTestProvider` 注册的 gps / network 会残留在系统里，
 *   把真实 GPS 屏蔽掉（表现为其它 App 定位失败）。
 * - `MockLocationService.onCreate()` 里的 `register()` 会先 remove 再 add（AGENTS §3.5），
 *   但那只在**用户重新启动模拟**时才跑；用户不启动模拟，残留就一直存在。
 *
 * 判定原则（关键，别改成「Activity 启动就清」）：
 * 只有当 [MockLocationService] **不在 AMS 存活列表**里时才清。
 * - 墓碑重建（Activity 被系统回收但进程还活着）：服务仍在列表 → **不清**，避免误伤正在跑的模拟。
 * - 正常运行中切回 App：服务仍在列表 → **不清**。
 * - 划卡 / force-stop 后重新打开：服务不在列表 → 残留确定 → **清**。
 *
 * 清理动作走后台线程（`TestProviderManager` 要求不在主线程调 Binder），
 * 且 `unregister()` 本身幂等：没有残留时调用也安全。
 */
object LocationLeakGuard {

    private const val TAG = "GhostRunLeakGuard"

    /** 单线程执行器：避免清理任务在主线程做 LocationManager Binder 调用。 */
    private val executor by lazy { Executors.newSingleThreadExecutor { r ->
        Thread(r, "GhostRun-LeakGuard").apply { isDaemon = true }
    } }

    /**
     * `MockLocationService` 是否正在运行。
     *
     * Android 8+ 起 [ActivityManager.getRunningServices] 只返回**本应用自己的**服务，
     * 这里够用（只查自己）。
     */
    fun isMockServiceRunning(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val target = ComponentName(context, MockLocationService::class.java)
            @Suppress("DEPRECATION")
            am.getRunningServices(Int.MAX_VALUE).any { it.service == target }
        } catch (t: Throwable) {
            Log.w(TAG, "query running services failed, assume running to avoid false cleanup", t)
            // 查不到时保守处理：当作在跑，宁可不清理也不误伤
            true
        }
    }

    /**
     * 若模拟服务已不在运行，则清掉可能残留的 TestProvider。
     *
     * @param onResult 清理完成后回调（主线程），参数为是否真正执行了清理动作。
     */
    fun clearStaleIfServiceDead(context: Context, onResult: ((cleared: Boolean) -> Unit)? = null) {
        val appContext = context.applicationContext
        executor.execute {
            val running = isMockServiceRunning(appContext)
            if (running) {
                Log.i(TAG, "mock service alive; skip stale provider cleanup")
                notify(onResult, false)
                return@execute
            }
            try {
                val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val manager = TestProviderManager(lm)
                // unregisterAndReport 返回「是否真的移除了残留」：
                // 没有残留时清理是空操作，不该给用户弹提示。
                val removed = manager.unregisterAndReport()
                if (removed) {
                    Log.i(TAG, "stale test providers cleaned (service was not running)")
                } else {
                    Log.i(TAG, "no stale test provider found; nothing to clean")
                }
                notify(onResult, removed)
            } catch (t: Throwable) {
                Log.w(TAG, "clean stale test providers failed", t)
                notify(onResult, false)
            }
        }
    }

    private fun notify(cb: ((Boolean) -> Unit)?, value: Boolean) {
        if (cb == null) return
        Handler(Looper.getMainLooper()).post { cb(value) }
    }
}
