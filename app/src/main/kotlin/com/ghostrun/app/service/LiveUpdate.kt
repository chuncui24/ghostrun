package com.ghostrun.app.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat

/**
 * Android 16+ 实况通知（Live Updates）与 ColorOS 16+ 流体云能力探测及设置跳转。
 *
 * 系统是否把一条常驻通知提升为实况通知 / 流体云胶囊由系统决定，应用只能：
 * 1. 在清单声明 `android.permission.POST_PROMOTED_NOTIFICATIONS`（API 36 起）；
 * 2. 用 `NotificationCompat.ProgressStyle` + `NotificationCompat.Builder.setRequestPromotedOngoing(true)`
 *    （写入 `EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"`）申请；
 * 3. 用 [NotificationManagerCompat.canPostPromotedNotifications] 判断当前是否可申请
 *    （用户可能在系统设置里关掉本应用的实况通知 / 流体云）。
 *
 * 从 API 36.0（Android 16 `BAKLAVA`）起即可通过 AndroidX `NotificationCompat` 兼容链路
 * 触达原生实况通知与 ColorOS 16+ 流体云双兼容通道，无需等待 36.1。
 */
internal object LiveUpdate {

    /** 状态栏胶囊短文本上限（API 约定 7 个字符）。 */
    private const val SHORT_TEXT_MAX = 7
    private const val API_LEVEL_BAKLAVA = 36

    enum class Status {
        GRANTED,
        DENIED,
        UNSUPPORTED,
    }

    internal fun isApiLevelSupported(sdkInt: Int): Boolean = sdkInt >= API_LEVEL_BAKLAVA

    internal fun resolveStatus(apiSupported: Boolean, canPostPromoted: Boolean): Status = when {
        !apiSupported -> Status.UNSUPPORTED
        canPostPromoted -> Status.GRANTED
        else -> Status.DENIED
    }

    fun isApiSupported(): Boolean = isApiLevelSupported(Build.VERSION.SDK_INT)

    fun isSupported(context: Context): Boolean {
        if (!isApiSupported()) return false
        return runCatching {
            NotificationManagerCompat.from(context).canPostPromotedNotifications()
        }.getOrDefault(false)
    }

    fun status(context: Context): Status = resolveStatus(isApiSupported(), isSupported(context))

    fun shortText(text: String): String =
        if (text.length <= SHORT_TEXT_MAX) text else text.take(SHORT_TEXT_MAX)

    /**
     * 打开系统「实况通知 / 流体云」权限设置页，按三级回退保证任何 ROM 点下去都有响应。
     */
    fun openSettings(context: Context): Boolean {
        val pkg = context.packageName
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                add(
                    Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
                )
            }
            add(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
            )
        }
        for (intent in candidates) {
            if (startQuietly(context, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) {
                return true
            }
        }
        val fallback = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", pkg, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = startQuietly(context, fallback)
        if (opened) {
            Toast.makeText(
                context,
                "已打开应用信息，请在通知管理中开启实况通知 / 流体云",
                Toast.LENGTH_LONG,
            ).show()
        }
        return opened
    }

    private fun startQuietly(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: Throwable) {
        false
    }
}
