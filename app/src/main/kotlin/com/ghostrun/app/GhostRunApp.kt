package com.ghostrun.app

import android.app.Application
import com.ghostrun.app.ui.PerformanceMode
import com.ghostrun.app.ui.map.AmapRuntimeConfig

/**
 * GhostRun 应用入口。
 *
 * 地图已迁移到 WebView + 高德 JS API 2.0：地图 SDK 的隐私初始化不再需要，
 * 应用启动只保留高德 Web Key 读取与 libxposed 模块入口初始化。
 */
class GhostRunApp : Application() {

    override fun onCreate() {
        super.onCreate()
        PerformanceMode.load(this)
        AmapRuntimeConfig.load(this)
        com.ghostrun.app.xposed.XposedManager.init(this)
    }
}
