package com.ghostrun.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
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
 * 排版、自己做展开收起动画。
 *
 * 卡片固定用模板 12（IM 图文组件 + 按钮组件 1）：左侧 48dp 圆头像、右侧圆形按钮，
 * 和系统秒表卡片同一结构。模拟与路径录制共用这套模板，只是文案与按钮指向的服务不同。
 *
 * 几个关键细节：
 * 1. `islandFirstFloat = true` 首次出现就展开；`enableFloat = false` 后续更新不反复弹。
 * 2. `updatable = true` + `reopen = reopen`，同 id 的多次更新才会原地替换而不是被丢弃。
 * 3. `sequence` 递增，防止高频更新乱序。
 * 4. 头像走 `miui.focus.pics` Bundle 里的 `miui.focus.pic_card`，不是 JSON 里给 URL。
 * 5. 按钮走 `miui.focus.actions` Bundle + `actions[]` 引用，避免自定义 Receiver
 *    带来的 `exported` 与厂商白名单问题。
 */
internal object HyperIsland {

    private const val CHANNEL_ID = "ghostrun_island"
    private const val CHANNEL_NAME = "超级岛 · 模拟与录制"
    private const val BUSINESS_TAG = "ghostrun_sim"
    private const val NOTIFICATION_ID = 2001

    /** 官方 sequence：保证多次更新不乱序。 */
    private val sequenceCounter = AtomicLong(System.currentTimeMillis() / 1000L)

    /**
     * 模拟进度快照。只带「岛需要的那几个字」——摘要态每格只有十几个半角宽，
     * 传长文案会被系统从尾部截断。
     */
    data class Snapshot(
        val content: String,
        val stateLabel: String,
        val distanceLabel: String,
        val cadenceLabel: String,
        val speedLabel: String,
        val strideLabel: String,
        val aodLabel: String,
        val paused: Boolean,
    )

    /** 一张焦点通知卡片的全部内容：模拟与录制只是填不同的值、挂不同的按钮。 */
    private class Card(
        val notificationTitle: String,
        val shadeText: String,
        val smallIconRes: Int,
        val title: String,
        val content: String,
        val capsuleTitle: String,
        val capsuleContent: String,
        val aodTitle: String,
        val paused: Boolean,
        val toggleIntent: PendingIntent,
        val stopIntent: PendingIntent,
        /** 点击卡片跳哪个页：true=模拟页，false=录制页。 */
        val openSimulate: Boolean = false,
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

    /**
     * 模拟定位卡片：标题 = 状态 · 步频，正文 = 里程 · 速度 · 步幅（cm）。
     * 卡片文字区在两只圆按钮之间只有 ~150dp，四个数值必须拆成「状态+步频」「里程+速度+步幅」两行，
     * 挤在同一行会被系统从尾部截断（实机反馈「3.7km/h …」）。
     */
    fun update(context: Context, snapshot: Snapshot) {
        post(
            context,
            Card(
                notificationTitle = "GhostRun",
                shadeText = snapshot.content,
                smallIconRes = R.drawable.ic_stat_run,
                title = "${snapshot.stateLabel}·${snapshot.cadenceLabel}",
                content = "${snapshot.distanceLabel}·${snapshot.speedLabel}·${snapshot.strideLabel}",
                capsuleTitle = snapshot.stateLabel,
                capsuleContent = snapshot.distanceLabel,
                aodTitle = snapshot.aodLabel,
                paused = snapshot.paused,
                toggleIntent = serviceAction(
                    context,
                    MockLocationService::class.java,
                    if (snapshot.paused) MockLocationService.ACTION_RESUME else MockLocationService.ACTION_PAUSE,
                    REQ_TOGGLE,
                ),
                stopIntent = serviceAction(
                    context,
                    MockLocationService::class.java,
                    MockLocationService.ACTION_STOP,
                    REQ_STOP,
                ),
            ),
        )
    }

    /** 路径录制卡片：状态 · 里程 / 点数 · 用时；按钮打到 [RouteRecordingService]。 */
    fun updateRecording(
        context: Context,
        title: String,
        content: String,
        capsuleTitle: String,
        capsuleContent: String,
        aodTitle: String,
        paused: Boolean,
        shadeText: String,
        startable: Boolean = false,
    ) {
        post(
            context,
            Card(
                notificationTitle = "GhostRun 路径录制",
                shadeText = shadeText,
                smallIconRes = R.drawable.ic_stat_record,
                title = title,
                content = content,
                capsuleTitle = capsuleTitle,
                capsuleContent = capsuleContent,
                aodTitle = aodTitle,
                paused = paused || startable,
                toggleIntent = serviceAction(
                    context,
                    RouteRecordingService::class.java,
                    when {
                        startable -> RouteRecordingService.ACTION_START
                        paused -> RouteRecordingService.ACTION_RESUME
                        else -> RouteRecordingService.ACTION_PAUSE
                    },
                    REQ_TOGGLE,
                ),
                stopIntent = serviceAction(
                    context,
                    RouteRecordingService::class.java,
                    RouteRecordingService.ACTION_STOP,
                    REQ_STOP,
                ),
            ),
        )
    }

    private fun post(context: Context, card: Card) {
        if (!isSupported()) return
        ensureChannel(context)

        val appIcon = Icon.createWithResource(context, R.mipmap.ic_launcher)
        val pics = Bundle().apply {
            putParcelable("miui.focus.pic_small", appIcon)
            putParcelable("miui.focus.pic_small_dark", appIcon)
            // 展开卡片左上角的品牌图标（识别图形组件：建议 224×224 的大图）。
            putParcelable("miui.focus.pic_card", appIcon)
            putParcelable("miui.focus.pic_card_dark", appIcon)
        }
        val actions = Bundle().apply {
            putParcelable("miui.focus.action_toggle", toggleAction(context, card.paused, card.toggleIntent))
            putParcelable("miui.focus.action_stop", stopAction(context, card.stopIntent))
        }

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(card.smallIconRes)
            .setContentTitle(card.notificationTitle)
            .setContentText(card.shadeText)
            .setContentIntent(contentIntent(context, card.openSimulate))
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
        notification.extras.putString("miui.focus.param", buildParams(card))

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    // ---------- 内部 ----------

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) {
            // 早期版本把频道写成「模拟定位」，现在录制也会用同一张卡。
            if (existing.name != CHANNEL_NAME) {
                existing.setName(CHANNEL_NAME)
                manager.createNotificationChannel(existing)
            }
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "模拟定位 / 路径录制状态（小米超级岛 / 焦点通知）"
            setShowBadge(true)
            // 开「勿扰」时实况类通知仍需可见，否则模拟中的岛会被一并屏蔽。
            setBypassDnd(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * 卡片点击意图。
     *
     * [openSimulate] 必须由调用方显式指定：以前这里写死 EXTRA_OPEN_SIMULATE=true，
     * 导致点「路径录制」的岛也会跳进模拟页。
     */
    private fun contentIntent(context: Context, openSimulate: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (openSimulate) putExtra(MainActivity.EXTRA_OPEN_SIMULATE, true)
        }
        // 两种意图用不同 requestCode，否则 FLAG_UPDATE_CURRENT 会让后者覆盖前者。
        return PendingIntent.getActivity(
            context,
            if (openSimulate) REQ_OPEN_SIMULATE else REQ_OPEN_RECORDING,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun toggleAction(
        context: Context,
        paused: Boolean,
        intent: PendingIntent,
    ): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(
                context,
                if (paused) R.drawable.ic_island_action_play else R.drawable.ic_island_action_pause,
            ),
            if (paused) "继续" else "暂停",
            intent,
        ).build()

    private fun stopAction(context: Context, intent: PendingIntent): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_island_action_stop),
            "停止",
            intent,
        ).build()

    private fun serviceAction(
        context: Context,
        service: Class<out Service>,
        action: String,
        requestCode: Int,
    ): PendingIntent = PendingIntent.getService(
        context,
        requestCode,
        Intent(context, service).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * `param_v2`：焦点通知卡片用模板 12（IM 图文组件 + 按钮组件 1），
     * 摘要态胶囊仍用 templateNo = 2（文本 A 区 + 文本 B 区）。
     */
    private fun buildParams(card: Card): String {
        val paramV2 = JSONObject().apply {
            put("business", BUSINESS_TAG)
            put("protocol", 1)
            put("islandFirstFloat", true)
            // 进度每 1~2s 更新一次，绝不能让每次更新都自动展开。
            put("enableFloat", false)
            put("updatable", true)
            put("reopen", "reopen")
            put("sequence", sequenceCounter.incrementAndGet())
            put("aodTitle", card.aodTitle)

            // 模板 12：IM 图文组件 + 按钮组件 1。头像在左上角，标题/副标题两行。
            put(
                "chatInfo",
                JSONObject().apply {
                    put("picProfile", "miui.focus.pic_card")
                    put("picProfileDark", "miui.focus.pic_card_dark")
                    put("title", card.title)
                    put("content", card.content)
                    put("colorTitle", "#111111")
                    put("colorTitleDark", "#ffffff")
                    put("colorContent", "#666666")
                    put("colorContentDark", "#aaaaaa")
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
                                            put("title", card.capsuleTitle)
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
                                    put("title", card.capsuleContent)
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
    private const val REQ_OPEN_RECORDING = 24
}
