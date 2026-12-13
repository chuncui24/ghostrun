package com.ghostrun.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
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

    /**
     * 「刚停止仍收到模拟定位」的判定窗口。
     *
     * 系统定位缓存会保留最后一次 fix，停止注入后短时间内 lastKnownLocation 仍是模拟点属正常；
     * 只有在这个窗口内**还在持续刷新**的模拟 fix 才当成残留 / 被其它 Mock 应用占用。
     */
    const val FRESH_MOCK_WINDOW_MS: Long = 15_000L

    /** 一条系统缓存的最近定位（只读 lastKnownLocation，不发起新的定位请求）。 */
    data class LastKnownFix(
        val provider: String,
        val isMock: Boolean,
        val ageMillis: Long,
    )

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

    /**
     * 读取 gps / network 两个 provider 的 lastKnownLocation，标注是否来自模拟。
     *
     * 用于「停止注入后的本机位置自检」：不发起新的定位请求，只反映系统缓存，
     * 因此开销很小（两次 Binder 调用），可以在环境自检里反复调用。
     * 没有定位权限 / provider 不存在 / 从未定位过时对应项直接省略。
     */
    fun probeLastKnownFixes(context: Context): List<LastKnownFix> {
        // 没有定位权限时 lastKnownLocation 会直接抛 SecurityException，先显式挡掉。
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return emptyList()
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return emptyList()
        val nowNanos = android.os.SystemClock.elapsedRealtimeNanos()
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).mapNotNull { provider ->
            try {
                @SuppressLint("MissingPermission")
                val location = lm.getLastKnownLocation(provider) ?: return@mapNotNull null
                val ageMillis = if (location.elapsedRealtimeNanos > 0L) {
                    (nowNanos - location.elapsedRealtimeNanos) / 1_000_000L
                } else {
                    System.currentTimeMillis() - location.time
                }
                LastKnownFix(provider, location.isMock, ageMillis.coerceAtLeast(0L))
            } catch (t: Throwable) {
                // 权限被撤销 / provider 不可用：当作没有这条 fix，不影响其它自检项。
                Log.w(TAG, "probe last known location failed: $provider", t)
                null
            }
        }
    }

    /**
     * 停止注入后延迟复查一次「是否还在收到模拟定位」，结果只写日志。
     *
     * 为什么延迟：unregister 之后系统可能还会投递一两次队列里的 fix，
     * 立刻查容易误报；600 ms 足够让残留的最后一帧落地，又不会让用户等。
     * 真正的用户可见结论由首页「定位残留自检」行读取 [probeLastKnownFixes] 实时给出。
     */
    fun verifyAfterStop(context: Context) {
        val appContext = context.applicationContext
        executor.execute {
            try {
                Thread.sleep(600L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return@execute
            }
            val freshMock = probeLastKnownFixes(appContext)
                .firstOrNull { it.isMock && it.ageMillis <= FRESH_MOCK_WINDOW_MS }
            if (freshMock != null) {
                Log.w(
                    TAG,
                    "post-stop check: still receiving mock location from ${freshMock.provider} " +
                        "(${freshMock.ageMillis}ms ago)",
                )
            } else {
                Log.i(TAG, "post-stop check: no fresh mock location")
            }
        }
    }

    private fun notify(cb: ((Boolean) -> Unit)?, value: Boolean) {
        if (cb == null) return
        Handler(Looper.getMainLooper()).post { cb(value) }
    }
}
