package com.ghostrun.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.provider.Settings
import com.ghostrun.app.MainActivity
import com.ghostrun.app.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/**
 * 小米超级岛（HyperOS 3）适配层。
 *
 * 实现形式抄自 NexioSchedule 的 `IslandNotificationHelper`：超级岛不是新的通知类型，
 * 而是一条带 `miui.focus.param` 扩展参数的原生通知——参数里按《小米超级岛模板库》
 * 拼 `param_v2`（通知属性 / 岛属性 / 大岛 / 小岛 / 焦点通知卡片），系统拿到后自己
 * 排版、自己做展开收起动画。这里只负责把「模拟中 / 已暂停 + 里程」翻译成这套 JSON。
 *
 * 几个从 NexioSchedule 抄来的关键细节：
 * 1. `islandFirstFloat = true` 首次出现就展开；`enableFloat = false` 后续更新不反复弹。
 * 2. `updatable = true` + `reopen = reopen`，同 id 的多次更新才会原地替换而不是被丢弃。
 * 3. `sequence` 递增，防止高频更新乱序（模拟是 1Hz 上下的刷新，很容易乱）。
 * 4. 小岛图标走 `miui.focus.pics` Bundle 里的 `miui.focus.pic_small`，不是 JSON 里给 URL。
 * 5. 暂停/停止按钮走 `miui.focus.actions` Bundle + `actions[]` 引用，避免自定义 Receiver
 *    带来的 `exported` 与厂商白名单问题。
 */
internal object HyperIsland {

    private const val CHANNEL_ID = "ghostrun_island"
    private const val CHANNEL_NAME = "超级岛 · 模拟定位"
    private const val BUSINESS_TAG = "ghostrun_sim"
    private const val NOTIFICATION_ID = 2001

    /** 官方 sequence：保证多次更新不乱序。 */
    private val sequenceCounter = AtomicLong(System.currentTimeMillis() / 1000L)

    /**
     * 岛内容快照。只带「岛需要的那几个字」——摘要态每格只有十几个半角宽，
     * 传长文案会被系统从尾部截断。
     */
    data class Snapshot(
        val title: String,
        val content: String,
        val stateLabel: String,
        val distanceLabel: String,
        val paceLabel: String,
        val aodLabel: String,
        val paused: Boolean,
    )

    // ---------- 能力探测 ----------

    /** `persist.sys.feature.island`：当前 ROM 是否支持岛（NexioSchedule 同款反射）。 */
    fun isSupported(): Boolean = try {
        val clazz = Class.forName("android.os.SystemProperties")
        val method = clazz.getMethod(
            "getBoolean",
            String::class.java,
            Boolean::class.javaPrimitiveType,
        )
        method.invoke(null, "persist.sys.feature.island", false) as Boolean
    } catch (_: Throwable) {
        false
    }

    /** 1 = OS1 焦点通知，2 = OS2 焦点通知，3 = OS3 超级岛。 */
    fun focusProtocol(context: Context): Int = try {
        Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0)
    } catch (_: Throwable) {
        0
    }

    /**
     * 焦点通知权限（耗时 Binder 调用，别放主线程，这里只在诊断日志里用一次）。
     * 注意：没有这个权限时通知仍然会显示，只是不会以岛 / 焦点卡片形式出现。
     */
    fun hasFocusPermission(context: Context): Boolean = try {
        val uri = android.net.Uri.parse("content://miui.statusbar.notification.public")
        val extras = Bundle().apply { putString("package", context.packageName) }
        val bundle = context.contentResolver.call(uri, "canShowFocus", null, extras)
        bundle?.getBoolean("canShowFocus", false) ?: false
    } catch (_: Throwable) {
        false
    }

    // ---------- 发送 ----------

    fun update(context: Context, snapshot: Snapshot) {
        if (!isSupported()) return
        ensureChannel(context)

        val appIcon = Icon.createWithResource(context, R.mipmap.ic_launcher)
        val pics = Bundle().apply {
            putParcelable("miui.focus.pic_small", appIcon)
            putParcelable("miui.focus.pic_small_dark", appIcon)
        }
        val actions = Bundle().apply {
            putParcelable("miui.focus.action_toggle", toggleAction(context, snapshot.paused))
            putParcelable("miui.focus.action_stop", stopAction(context))
        }

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle(snapshot.title)
            .setContentText(snapshot.content)
            .setContentIntent(contentIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addExtras(
                Bundle().apply {
                    putBundle("miui.focus.pics", pics)
                    putBundle("miui.focus.actions", actions)
                },
            )

        val notification = builder.build()
        notification.extras.putString("miui.focus.param", buildParams(snapshot))

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    // ---------- 内部 ----------

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "模拟定位进度（小米超级岛 / 焦点通知）"
            setShowBadge(true)
            // 开「勿扰」时实况类通知仍需可见，否则模拟中的岛会被一并屏蔽。
            setBypassDnd(true)
        }
        manager.createNotificationChannel(channel)
    }

    private fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OPEN_SIMULATE, true)
        }
        return PendingIntent.getActivity(
            context,
            REQ_OPEN_SIMULATE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun toggleAction(context: Context, paused: Boolean): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(
                context,
                if (paused) R.drawable.ic_stat_play else R.drawable.ic_stat_pause,
            ),
            if (paused) "继续" else "暂停",
            serviceAction(
                context,
                if (paused) MockLocationService.ACTION_RESUME else MockLocationService.ACTION_PAUSE,
                REQ_TOGGLE,
            ),
        ).build()

    private fun stopAction(context: Context): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_stat_stop),
            "停止",
            serviceAction(context, MockLocationService.ACTION_STOP, REQ_STOP),
        ).build()

    private fun serviceAction(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context,
            requestCode,
            Intent(context, MockLocationService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * `param_v2`：结构照抄 NexioSchedule 的 `buildIslandParamsJson`，
     * 只把「课程」换成「模拟定位」，模板仍用同一套 templateNo = 2（文本 A 区 + 文本 B 区）。
     */
    private fun buildParams(snapshot: Snapshot): String {
        val paramV2 = JSONObject().apply {
            put("business", BUSINESS_TAG)
            put("protocol", 1)
            put("islandFirstFloat", true)
            // 模拟进度每 2s 更新一次，绝不能让每次更新都自动展开。
            put("enableFloat", false)
            put("updatable", true)
            put("reopen", "reopen")
            put("sequence", sequenceCounter.incrementAndGet())
            put("aodTitle", snapshot.aodLabel)

            put(
                "baseInfo",
                JSONObject().apply {
                    put("type", 2)
                    put("title", snapshot.title)
                    put("content", snapshot.content)
                    put("subTitle", "")
                    put("extraTitle", "")
                    put("specialTitle", "")
                    put("subContent", "")
                    put("picFunction", "")
                    put("showDivider", true)
                    put("showContentDivider", false)
                    put("colorTitle", "#111111")
                    put("colorTitleDark", "#ffffff")
                    put("colorContent", "#333333")
                    put("colorContentDark", "#cccccc")
                },
            )

            put(
                "picInfo",
                JSONObject().apply {
                    put("type", 1)
                    put("pic", "")
                },
            )

            put(
                "hintInfo",
                JSONObject().apply {
                    put("type", 2)
                    put("content", snapshot.stateLabel)
                    put("title", snapshot.paceLabel)
                    // 静态展示，不用倒计时/正计时：模拟进度由 App 每 2s 自己推。
                    put(
                        "timerInfo",
                        JSONObject().apply {
                            put("timerType", 0)
                            put("timerWhen", 0L)
                            put("timerTotal", 0L)
                            put("timerSystemCurrent", 0L)
                        },
                    )
                    put("subContent", "里程")
                    put("subTitle", snapshot.distanceLabel)
                    put("colorContent", "#666666")
                    put("colorContentDark", "#aaaaaa")
                    put("colorTitle", "#222222")
                    put("colorTitleDark", "#eeeeee")
                    put("colorSubContent", "#666666")
                    put("colorSubContentDark", "#aaaaaa")
                    put("colorSubTitle", "#222222")
                    put("colorSubTitleDark", "#eeeeee")
                },
            )

            put(
                "actions",
                JSONArray().apply {
                    put(JSONObject().put("action", "miui.focus.action_toggle"))
                    put(JSONObject().put("action", "miui.focus.action_stop"))
                },
            )

            put(
                "param_island",
                JSONObject().apply {
                    put("islandProperty", 1)
                    put("islandTimeout", 3600)
                    put(
                        "bigIslandArea",
                        JSONObject().apply {
                            put("templateNo", 2)
                            put(
                                "imageTextInfoLeft",
                                JSONObject().apply {
                                    put("type", 1)
                                    put(
                                        "textInfo",
                                        JSONObject().apply {
                                            put("title", snapshot.stateLabel)
                                            put("content", "")
                                            put("showHighlightColor", false)
                                            put("narrowFont", true)
                                        },
                                    )
                                },
                            )
                            put(
                                "textInfo",
                                JSONObject().apply {
                                    put("frontTitle", "")
                                    put("title", snapshot.distanceLabel)
                                    put("content", "")
                                    put("showHighlightColor", false)
                                    put("narrowFont", false)
                                },
                            )
                        },
                    )
                    put(
                        "smallIslandArea",
                        JSONObject().apply {
                            put(
                                "picInfo",
                                JSONObject().apply {
                                    put("type", 1)
                                    put("pic", "miui.focus.pic_small")
                                    put("picDark", "miui.focus.pic_small_dark")
                                },
                            )
                        },
                    )
                },
            )
        }

        return JSONObject().put("param_v2", paramV2).toString()
    }

    private const val REQ_TOGGLE = 21
    private const val REQ_STOP = 22
    private const val REQ_OPEN_SIMULATE = 23
}
