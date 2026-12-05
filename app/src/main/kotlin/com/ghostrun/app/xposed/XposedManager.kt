package com.ghostrun.app.xposed

import android.content.Context
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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

        try {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    Log.i(TAG, "LSPosed service connected, API: ${service.apiVersion}, FW: ${service.frameworkName} ${service.frameworkVersion}")
                    xposedService = service
                    _serviceConnected.value = true
                    refreshScope()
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
        packages: List<String> = listOf(GhostRunModule.TARGET_YUNZHI),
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
}
