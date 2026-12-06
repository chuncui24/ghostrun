package com.ghostrun.app.service

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * Android 16+ 实况通知（Live Updates）能力探测。
 *
 * 系统是否把一条常驻通知提升为实况通知由系统决定，应用只能：
 * 1. 在清单声明 `android.permission.POST_PROMOTED_NOTIFICATIONS`（API 36.1 起）；
 * 2. 用 `Notification.ProgressStyle` + `setRequestPromotedOngoing(true)` 申请；
 * 3. 用 [NotificationManager.canPostPromotedNotifications] 判断当前是否可申请
 *    （用户可能在系统设置里关掉本应用的实况通知）。
 *
 * 注意：`setRequestPromotedOngoing` 与 `POST_PROMOTED_NOTIFICATIONS` 都是
 * Android 16 QPR2（API 36.1）才加入的，API 36.0 只能显示普通进度样式通知。
 *
 * HyperOS 4 目前走的是自家的超级岛/焦点通知体系，AOSP 实况通知能否上岛由小米系统决定；
 * 这里只做标准适配，不依赖任何厂商私有接口。
 */
internal object LiveUpdate {

    /** 状态栏胶囊短文本上限（API 约定 7 个字符）。 */
    private const val SHORT_TEXT_MAX = 7

    fun isSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        // 36.1 才支持「申请提升」；36.0 只显示普通进度样式，不申请。
        if (Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.BAKLAVA_1) return false
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return nm.canPostPromotedNotifications()
    }

    fun shortText(text: String): String =
        if (text.length <= SHORT_TEXT_MAX) text else text.take(SHORT_TEXT_MAX)
}
