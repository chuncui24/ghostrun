package com.ghostrun.app.xposed

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * LSPosed / libxposed API 102 通信与作用域管理。
 */
object XposedManager {

    private const val TAG = "GhostRunXposedMgr"

    private var xposedService: XposedService? = null
    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected

    private val _activeScopeList = MutableStateFlow<List<String>>(emptyList())
    val activeScopeList: StateFlow<List<String>> = _activeScopeList

    private var initialized = false

    /**
     * 在 Application.onCreate 中尽早调用。
     */
    fun init(context: Context) {
        if (initialized) return
        initialized = true

        // 覆盖安装（含同版本号 Debug 重装）后 lastUpdateTime 必变：
        // 记下来，清掉自动热重载的退避/跳过状态，让所有目标都被重载一次。
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            noteModuleUpdateTime(info.lastUpdateTime)
        }.onFailure { Log.w(TAG, "read lastUpdateTime failed: ${it.message}") }

        try {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    Log.i(TAG, "LSPosed service connected, API: ${service.apiVersion}, FW: ${service.frameworkName} ${service.frameworkVersion}")
                    xposedService = service
                    _serviceConnected.value = true
                    refreshScope()
                    // 冷启动 / 服务重连：目标进程若还跑着旧代模块，静默热重载一次。
                    autoHotReloadIfNeeded("service-connected")
                }

                override fun onServiceDied(service: XposedService) {
                    Log.w(TAG, "LSPosed service died")
                    if (xposedService == service) {
                        xposedService = null
                        _serviceConnected.value = false
                        _activeScopeList.value = emptyList()
                    }
                }
            })
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to register XposedServiceListener", t)
        }
    }

    /**
     * 刷新当前已生效的作用域列表。
     */
    fun refreshScope(): List<String> {
        val service = xposedService ?: return emptyList()
        return try {
            val scope = service.scope
            _activeScopeList.value = scope
            scope
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to get scope", t)
            emptyList()
        }
    }

    /**
     * 检查框架连接状态。
     */
    val isConnected: Boolean get() = xposedService != null

    /**
     * 获取框架名称与版本信息。
     */
    fun getFrameworkInfo(): String {
        val s = xposedService ?: return "未连接"
        return runCatching { "${s.frameworkName} ${s.frameworkVersion} (API ${s.apiVersion})" }
            .getOrDefault("已连接")
    }

    /**
     * 主动向 LSPosed 发起作用域申请通知（触发通知栏 Approve 弹窗）。
     *
     * @param packages 要申请加入的目标包名列表，默认包含用户指定的 com.yunzhi.tiyu
     */
    fun requestScope(
        packages: List<String> = listOf(PresetTargets.TARGET_YUNZHI),
        onResult: (success: Boolean, message: String?) -> Unit,
    ) {
        val service = xposedService
        if (service == null) {
            onResult(false, "LSPosed 服务未连接（模块未在 LSPosed 中启用或框架未激活）")
            return
        }

        try {
            service.requestScope(packages, object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(approved: List<String>) {
                    Log.i(TAG, "Scope approved: $approved")
                    refreshScope()
                    onResult(true, null)
                }

                override fun onScopeRequestFailed(message: String) {
                    Log.w(TAG, "Scope request failed: $message")
                    onResult(false, message)
                }
            })
        } catch (t: Throwable) {
            Log.e(TAG, "requestScope error", t)
            onResult(false, t.message)
        }
    }

    /** 当前是否已绑定 libxposed 服务，可用 RemotePreferences 安全通道。 */
    val hasRemotePreferences: Boolean
        get() = xposedService != null

    /**
     * 通过 libxposed API 102 RemotePreferences 写入模拟状态（仅 LSPosed 作用域内目标进程可读）。
     * 返回 true 表示已写入，调用方可跳过 Settings.Global 全局广播。
     */
    fun writeRemoteSimState(encoded: String): Boolean {
        val service = xposedService ?: return false
        return try {
            val prefs = service.getRemotePreferences(com.ghostrun.core.sim.SimStateProtocol.REMOTE_PREFS_GROUP)
            prefs.edit().putString(com.ghostrun.core.sim.SimStateProtocol.REMOTE_STATE_KEY, encoded).apply()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "writeRemoteSimState failed: ${t.message}")
            false
        }
    }

    /** #161：通过同一条 RemotePreferences 通道写入已解析的环境回放载荷。 */
    fun writeRemoteEnvState(encoded: String): Boolean {
        val service = xposedService ?: return false
        return try {
            val prefs = service.getRemotePreferences(com.ghostrun.core.sim.SimStateProtocol.REMOTE_PREFS_GROUP)
            prefs.edit().putString(com.ghostrun.core.sim.SimStateProtocol.REMOTE_ENV_KEY, encoded).apply()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "writeRemoteEnvState failed: ${t.message}")
            false
        }
    }

    /** 当前框架是否支持 API 102 的模块热重载。 */
    val supportsHotReload: Boolean
        get() = xposedService?.let { it.apiVersion >= XposedService.API_102 } == true

    /** 当前已注入且可请求热重载的进程快照。 */
    fun runningTargets(): List<HookedTarget> =
        try {
            xposedService?.runningTargets ?: emptyList()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to get running targets", t)
            emptyList()
        }

    /**
     * 对当前所有已注入进程请求 API 102 热重载。
     *
     * 服务回调是异步的；这里按目标计数，全部返回后在主线程给出一句可直接展示的中文结果。
     */
    fun hotReloadRunningTargets(onResult: (String) -> Unit) {
        val service = xposedService
        val mainHandler = Handler(Looper.getMainLooper())
        val finished = AtomicInteger(0)
        fun finish(message: String) {
            if (finished.compareAndSet(0, 1)) {
                mainHandler.post { onResult(message) }
            }
        }

        if (service == null) {
            finish("LSPosed 服务未连接，无法热重载")
            return
        }
        if (service.apiVersion < XposedService.API_102) {
            finish("当前框架 API ${service.apiVersion} 不支持热重载（需要 API 102+）")
            return
        }

        val targets = try {
            service.runningTargets
        } catch (t: Throwable) {
            finish("读取已注入进程失败：${t.message}")
            return
        }
        if (targets.isEmpty()) {
            finish("目标应用未运行，暂无可热重载的进程")
            return
        }

        val results = Collections.synchronizedList(
            mutableListOf<Pair<HookedTarget, HotReloadResult>>(),
        )
        val remaining = AtomicInteger(targets.size)
        fun collect(target: HookedTarget, result: HotReloadResult) {
            results.add(target to result)
            if (remaining.decrementAndGet() <= 0) {
                // 必须传快照：results 是 synchronizedList，遍历它时另一条线程仍在 add
                // 会抛 ConcurrentModificationException（回调与超时回调并发时尤其容易撞上）。
                finish(summarizeHotReload(synchronized(results) { results.toList() }, targets.size))
            }
        }

        for (target in targets) {
            try {
                service.hotReloadModule(
                    target,
                    Bundle().apply { putString("source", "GhostRun") },
                    object : XposedService.HotReloadCallback {
                        override fun onHotReloadResult(target: HookedTarget, result: HotReloadResult) {
                            collect(target, result)
                        }
                    },
                )
            } catch (t: Throwable) {
                Log.e(TAG, "hotReloadModule failed for ${target.processName}", t)
                collect(target, HotReloadResult(HotReloadResult.Status.FAILED, t.message))
            }
        }

        // 框架/服务异常时可能永远不回调；超时后按已收到的结果收口，避免 UI 一直等。
        mainHandler.postDelayed({
            if (remaining.get() > 0) {
                // 同上：超时回调与业务回调可能并发，遍历前先取快照。
                val snapshot = synchronized(results) { results.toList() }
                finish(summarizeHotReload(snapshot, targets.size) + "（等待超时）")
            }
        }, 12_000L)
    }

    private fun summarizeHotReload(
        results: List<Pair<HookedTarget, HotReloadResult>>,
        total: Int,
    ): String {
        val succeeded = results.count { it.second.status() == HotReloadResult.Status.SUCCEEDED }
        val unsupported = results.count { it.second.status() == HotReloadResult.Status.UNSUPPORTED }
        val died = results.count { it.second.status() == HotReloadResult.Status.PROCESS_DIED }
        val failed = results.filter {
            it.second.status() != HotReloadResult.Status.SUCCEEDED &&
                it.second.status() != HotReloadResult.Status.UNSUPPORTED &&
                it.second.status() != HotReloadResult.Status.PROCESS_DIED
        }
        val details = failed.joinToString("；") { (target, result) ->
            val reason = result.message()?.takeIf { it.isNotBlank() } ?: statusLabel(result.status())
            "${target.processName}: $reason"
        }

        return buildString {
            append("热重载：成功 $succeeded/$total")
            if (unsupported > 0) append("，不支持 $unsupported")
            if (died > 0) append("，进程已退出 $died")
            if (failed.isNotEmpty()) append("，失败 ${failed.size}")
            if (details.isNotBlank()) append("（$details）")
        }
    }

    private fun statusLabel(status: HotReloadResult.Status): String = when (status) {
        HotReloadResult.Status.SUCCEEDED -> "成功"
        HotReloadResult.Status.FAILED -> "旧模块拒绝或执行失败"
        HotReloadResult.Status.UNSUPPORTED -> "框架不支持"
        HotReloadResult.Status.IN_PROGRESS -> "仍在进行"
        HotReloadResult.Status.PROCESS_DIED -> "进程已退出"
    }

    // ------------------------------------------------------------------
    // 自动热重载编排（阶段 1，2026-12-13）
    //
    // 之前只有手动按钮：覆盖安装后目标进程还跑着旧代模块，AGENTS.md 里记录的
    // 「偶发旧模块残留」就是这么来的。这里在三个时机静默重载：
    //   1. LSPosed 服务连接（App 冷启动 / 服务重连）
    //   2. MY_PACKAGE_REPLACED / BOOT_COMPLETED 广播（AutoHotReloadReceiver）
    //   3. 点「开始模拟」之前（MockLocationService）
    // 约束：单目标 15s 冷却、最多 2 次退避重试、UNSUPPORTED 永久跳过，
    // 避免失败目标被反复重载卡住启动模拟。
    // ------------------------------------------------------------------

    private const val AUTO_COOLDOWN_MS = 15_000L
    private const val AUTO_MAX_ATTEMPTS = 2

    private class AutoState {
        @Volatile var lastAttemptAt: Long = 0L
        @Volatile var attempts: Int = 0
        @Volatile var permanentlySkipped: Boolean = false
    }

    private val autoStates = ConcurrentHashMap<String, AutoState>()

    /** 已处理过的模块自身 lastUpdateTime；变化即视为覆盖安装，清空所有退避状态。 */
    @Volatile
    private var handledModuleUpdateTime: Long = 0L

    /**
     * 记录模块自身 `PackageInfo.lastUpdateTime`。
     *
     * 同版本号 Debug 覆盖安装不会改 versionCode，只有 lastUpdateTime 会变；
     * 变化时清空退避/跳过状态，让所有目标都被重载一次。
     */
    fun noteModuleUpdateTime(lastUpdateTime: Long) {
        if (lastUpdateTime <= 0L || lastUpdateTime == handledModuleUpdateTime) return
        handledModuleUpdateTime = lastUpdateTime
        autoStates.clear()
        Log.i(TAG, "module update detected (lastUpdateTime=$lastUpdateTime), auto reload states reset")
    }

    /**
     * 对仍在运行、且可能跑着旧代模块的目标静默发起一次热重载。
     *
     * 全程不回调 UI：成功/失败只写日志，避免自动编排弹提示打扰用户。
     */
    fun autoHotReloadIfNeeded(reason: String) {
        val service = xposedService ?: return
        if (service.apiVersion < XposedService.API_102) return
        val targets = runningTargets()
        if (targets.isEmpty()) return

        val now = System.currentTimeMillis()
        for (target in targets) {
            val key: String = target.processName ?: continue
            val state = autoStates.getOrPut(key) { AutoState() }
            if (state.permanentlySkipped) continue
            if (state.attempts >= AUTO_MAX_ATTEMPTS) {
                // 连续失败：不再重试，避免每次冷启动都去打扰目标进程。
                state.permanentlySkipped = true
                Log.w(TAG, "auto hot reload gave up on $key after $AUTO_MAX_ATTEMPTS attempts")
                continue
            }
            if (now - state.lastAttemptAt < AUTO_COOLDOWN_MS) continue

            state.lastAttemptAt = now
            state.attempts++
            try {
                service.hotReloadModule(
                    target,
                    Bundle().apply {
                        putString("source", "GhostRun-auto")
                        putString("reason", reason)
                    },
                    object : XposedService.HotReloadCallback {
                        override fun onHotReloadResult(target: HookedTarget, result: HotReloadResult) {
                            when (result.status()) {
                                HotReloadResult.Status.SUCCEEDED -> {
                                    state.attempts = 0
                                    Log.i(TAG, "auto hot reload ok: $key ($reason)")
                                }
                                HotReloadResult.Status.UNSUPPORTED -> {
                                    state.permanentlySkipped = true
                                    Log.i(TAG, "auto hot reload unsupported, skip permanently: $key")
                                }
                                HotReloadResult.Status.PROCESS_DIED -> {
                                    state.attempts = 0
                                }
                                else -> {
                                    // 保留 attempts，等 15s 冷却后按退避重试。
                                    Log.w(
                                        TAG,
                                        "auto hot reload failed: $key -> " +
                                            (result.message() ?: statusLabel(result.status())),
                                    )
                                }
                            }
                        }
                    },
                )
            } catch (t: Throwable) {
                Log.w(TAG, "auto hot reload request failed for $key: ${t.message}")
            }
        }
    }
}
