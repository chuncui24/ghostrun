package com.ghostrun.app

import android.app.Application
import com.amap.api.location.AMapLocationClient
import com.amap.api.maps.MapsInitializer

/**
 * GhostRun 应用入口。
 *
 * 高德 SDK 必须在使用前初始化，且必须在主线程之外的时机做，
 * 否则会拖慢冷启动。这里放在 Application.onCreate 里是官方推荐位置。
 */
class GhostRunApp : Application() {

    override fun onCreate() {
        super.onCreate()
        com.ghostrun.app.xposed.XposedManager.init(this)
        // 日志落盘目录 + WebDAV 上传状态要先于任何界面就绪（设置页直接读它的 StateFlow）
        com.ghostrun.app.log.LogSyncController.init(this)
        initAmap()
    }

    private fun initAmap() {
        try {
            // 隐私合规：必须先同意再初始化，否则 SDK 不工作
            AMapLocationClient.updatePrivacyShow(this, true, true)
            AMapLocationClient.updatePrivacyAgree(this, true)

            // 地图渲染需要关闭 OpenGL 硬件加速的某些特性时才需要，
            // 默认开启即可；这里显式设置是为了避免部分机型白屏
            MapsInitializer.updatePrivacyShow(this, true, true)
            MapsInitializer.updatePrivacyAgree(this, true)
        } catch (t: Throwable) {
            // 高德 SDK 初始化失败不应该让 App 崩掉，
            // 地图功能降级为不可用，但模拟定位仍然可用
            android.util.Log.e("GhostRun", "AMap init failed", t)
        }
    }

    // 不在 onTerminate 里销毁 AMapLocationClient：
    // 它的 onDestroy() 是实例方法，且 SDK 内部管理生命周期。
    // 进程被杀时系统会自己清理。
}
