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
 * 小米澎湃 OS 焦点通知 / 超级岛适配层。
 *
 * 超级岛不是独立的通知类型，而是**一条普通通知加三个 extras**（小米《开发指南》pId=2131）：
 *
 * - `miui.focus.param`  —— JSON 字符串，根节点 `param_v2`，描述岛 / 息屏 / 焦点卡片
 * - `miui.focus.pics`   —— Bundle，key → Icon；JSON 里引用的图片 key 必须在这里有同名项
 * - `miui.focus.actions`—— Bundle，key → Notification.Action；JSON 里的 `action` 引用这里的 key
 *
 * 三个 Bundle 的 key 必须与 JSON 里的引用**逐字对齐**，否则对应区域空白。
 *
 * 本文件按官方协议的分层组织：
 *
 * ```
 * param_v2
 * ├── business / protocol / updatable / reopen / sequence / islandFirstFloat / enableFloat
 * ├── aodTitle                        息屏显示
 * ├── chatInfo                        焦点通知展开卡片（模板库「IM 图文组件」）
 * ├── actions[]                       展开卡片上的按钮（引用 miui.focus.actions）
 * └── param_island                    岛（摘要态 + 展开态）
 *     ├── islandProperty / islandTimeout
 *     ├── bigIslandArea               大岛：A 区图文组件 1 + B 区文本组件（模板库组合 2）
 *     └── smallIslandArea             小岛：识别图形组件
 * ```
 *
 * 字段名与模板组合均取自小米《开发指南》(pId=2131)、《常见 Q&A》(pId=2146)
 * 与《小米超级岛通知模板库》。这些都是与系统通信所必需的协议字段。
 *
 * 卡片固定用「IM 图文组件 + 按钮」结构：左侧圆头像、右侧圆形按钮，与系统秒表卡片同构。
 * 模拟与路径录制共用这套结构，只是文案与按钮指向的服务不同。
 *
 * 几个实机调过的行为，改动前先确认不会破坏：
 * 1. `islandFirstFloat = true` 首次出现就展开；`enableFloat = false` 后续更新不反复弹。
 * 2. `updatable = true` + `reopen = reopen`，同 id 的多次更新才会原地替换而不是被丢弃。
 * 3. `sequence` 递增，防止高频更新乱序。
 * 4. 头像走 `miui.focus.pics` 里的 `miui.focus.pic_card`，不是 JSON 里给 URL。
 * 5. 按钮走 `miui.focus.actions` + `actions[]` 引用，避免自定义 Receiver 的
 *    `exported` 与厂商白名单问题。
 */
internal object HyperIsland {

    // ---------- 协议字段名（官方文档） ----------

    /** 通知 extras 上的三个挂载点与内部引用 key。 */
    private object Protocol {
        const val EXTRA_PARAM = "miui.focus.param"
        const val EXTRA_PICS = "miui.focus.pics"
        const val EXTRA_ACTIONS = "miui.focus.actions"

        const val PIC_SMALL = "miui.focus.pic_small"
        const val PIC_SMALL_DARK = "miui.focus.pic_small_dark"
        const val PIC_CARD = "miui.focus.pic_card"
        const val PIC_CARD_DARK = "miui.focus.pic_card_dark"

        const val ACTION_TOGGLE = "miui.focus.action_toggle"
        const val ACTION_STOP = "miui.focus.action_stop"

        /** 能力探测：设备是否有岛。 */
        const val PROP_FEATURE_ISLAND = "persist.sys.feature.island"

        /** 能力探测：焦点通知协议版本（0 无 / 1 OS1 / 2 OS2 / 3 OS3）。 */
        const val SETTING_FOCUS_PROTOCOL = "notification_focus_protocol"

        /** 能力探测：焦点通知权限。 */
        const val URI_NOTIFICATION_PUBLIC = "content://miui.statusbar.notification.public"
        const val METHOD_CAN_SHOW_FOCUS = "canShowFocus"
    }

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

    /**
     * 一张卡片要显示的全部文案与意图（纯数据，不含任何协议结构）。
     *
     * 字段名按「显示位置」而不是「协议字段」命名：协议层的映射集中在 [buildParamV2]，
     * 换模板时只需要改那一处。
     */
    private class IslandContent(
        /** 通知栏标题。 */
        val notificationTitle: String,
        /** 通知栏正文。 */
        val shadeText: String,
        val smallIconRes: Int,
        /** 展开卡片主文本（`chatInfo.title`）。 */
        val cardTitle: String,
        /** 展开卡片次文本（`chatInfo.content`）。 */
        val cardContent: String,
        /** 大岛 A 区大字（`bigIslandArea.imageTextInfoLeft.textInfo.title`）。 */
        val islandLeftTitle: String,
        /** 大岛 B 区大字（`bigIslandArea.textInfo.title`）。 */
        val islandRightTitle: String,
        /** 息屏文案（`aodTitle`）。 */
        val aodTitle: String,
        val paused: Boolean,
        val toggleIntent: PendingIntent,
        val stopIntent: PendingIntent,
        /** 点击卡片跳哪个页：true=模拟页，false=录制页。 */
        val openSimulate: Boolean = false,
    )

    // ---------- 能力探测（官方三个查询接口） ----------

    /** `persist.sys.feature.island`：设备是否有岛能力。 */
    fun isSupported(): Boolean = try {
        val clazz = Class.forName("android.os.SystemProperties")
        val method = clazz.getMethod(
            "getBoolean",
            String::class.java,
            Boolean::class.javaPrimitiveType,
        )
        method.invoke(null, Protocol.PROP_FEATURE_ISLAND, false) as Boolean
    } catch (_: Throwable) {
        false
    }

    /** 1 = OS1 焦点通知，2 = OS2 焦点通知，3 = OS3 超级岛。 */
    fun focusProtocol(context: Context): Int = try {
        Settings.System.getInt(context.contentResolver, Protocol.SETTING_FOCUS_PROTOCOL, 0)
    } catch (_: Throwable) {
        0
    }

    /**
     * 焦点通知权限（耗时 Binder 调用，别放主线程，这里只在诊断日志里用一次）。
     * 注意：没有这个权限时通知仍然会显示，只是不会以岛 / 焦点卡片形式出现。
     */
    fun hasFocusPermission(context: Context): Boolean = try {
        val uri = android.net.Uri.parse(Protocol.URI_NOTIFICATION_PUBLIC)
        val extras = Bundle().apply { putString("package", context.packageName) }
        val bundle = context.contentResolver.call(uri, Protocol.METHOD_CAN_SHOW_FOCUS, null, extras)
        bundle?.getBoolean(Protocol.METHOD_CAN_SHOW_FOCUS, false) ?: false
    } catch (_: Throwable) {
        false
    }

    // ---------- 对外入口 ----------

    /**
     * 模拟定位卡片：标题 = 状态 · 步频，正文 = 里程 · 速度 · 步幅（cm）。
     * 卡片文字区在两只圆按钮之间只有 ~150dp，四个数值必须拆成「状态+步频」「里程+速度+步幅」两行，
     * 挤在同一行会被系统从尾部截断（实机反馈「3.7km/h …」）。
     */
    fun update(context: Context, snapshot: Snapshot) {
        post(
            context,
            IslandContent(
                notificationTitle = "GhostRun",
                shadeText = snapshot.content,
                smallIconRes = R.drawable.ic_stat_run,
                cardTitle = "${snapshot.stateLabel}·${snapshot.cadenceLabel}",
                cardContent = "${snapshot.distanceLabel}·${snapshot.speedLabel}·${snapshot.strideLabel}",
                islandLeftTitle = snapshot.stateLabel,
                islandRightTitle = snapshot.distanceLabel,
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
                openSimulate = true,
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
            IslandContent(
                notificationTitle = "GhostRun 路径录制",
                shadeText = shadeText,
                smallIconRes = R.drawable.ic_stat_record,
                cardTitle = title,
                cardContent = content,
                islandLeftTitle = capsuleTitle,
                islandRightTitle = capsuleContent,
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
                openSimulate = false,
            ),
        )
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    // ---------- 通知组装 ----------

    private fun post(context: Context, content: IslandContent) {
        if (!isSupported()) return
        ensureChannel(context)

        val appIcon = Icon.createWithResource(context, R.mipmap.ic_launcher)
        val pics = Bundle().apply {
            putParcelable(Protocol.PIC_SMALL, appIcon)
            putParcelable(Protocol.PIC_SMALL_DARK, appIcon)
            // 展开卡片左上角的品牌图标（识别图形组件：建议 224×224 的大图）。
            putParcelable(Protocol.PIC_CARD, appIcon)
            putParcelable(Protocol.PIC_CARD_DARK, appIcon)
        }
        val actions = Bundle().apply {
            putParcelable(
                Protocol.ACTION_TOGGLE,
                toggleAction(context, content.paused, content.toggleIntent),
            )
            putParcelable(Protocol.ACTION_STOP, stopAction(context, content.stopIntent))
        }

        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(content.smallIconRes)
            .setContentTitle(content.notificationTitle)
            .setContentText(content.shadeText)
            .setContentIntent(contentIntent(context, content.openSimulate))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addExtras(
                Bundle().apply {
                    putBundle(Protocol.EXTRA_PICS, pics)
                    putBundle(Protocol.EXTRA_ACTIONS, actions)
                },
            )
            .build()

        notification.extras.putString(Protocol.EXTRA_PARAM, buildParamV2(content))

        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    // ---------- param_v2 构建（按官方协议分层） ----------

    /** `miui.focus.param` 的完整 JSON：根对象只有 `param_v2` 一个键。 */
    private fun buildParamV2(content: IslandContent): String {
        val paramV2 = JSONObject().apply {
            put("business", BUSINESS_TAG)
            put("protocol", 1)
            put("islandFirstFloat", true)
            // 进度每 1~2s 更新一次，绝不能让每次更新都自动展开。
            put("enableFloat", false)
            put("updatable", true)
            put("reopen", "reopen")
            put("sequence", sequenceCounter.incrementAndGet())
            put("aodTitle", content.aodTitle)
            put("chatInfo", focusCardArea(content))
            put("actions", actionRefs())
            put("param_island", islandArea(content))
        }
        return JSONObject().put("param_v2", paramV2).toString()
    }

    /** 焦点通知展开卡片：模板库「IM 图文组件」，左侧头像 + 主/次两行文本。 */
    private fun focusCardArea(content: IslandContent): JSONObject = JSONObject().apply {
        put("picProfile", Protocol.PIC_CARD)
        put("picProfileDark", Protocol.PIC_CARD_DARK)
        put("title", content.cardTitle)
        put("content", content.cardContent)
        put("colorTitle", "#111111")
        put("colorTitleDark", "#ffffff")
        put("colorContent", "#666666")
        put("colorContentDark", "#aaaaaa")
    }

    /** 展开卡片上的按钮：只引用 key，实际 `Notification.Action` 在 `miui.focus.actions` 里。 */
    private fun actionRefs(): JSONArray = JSONArray().apply {
        put(JSONObject().put("action", Protocol.ACTION_TOGGLE))
        put(JSONObject().put("action", Protocol.ACTION_STOP))
    }

    /** `param_island`：岛的摘要态与展开态。 */
    private fun islandArea(content: IslandContent): JSONObject = JSONObject().apply {
        put("islandProperty", 1)
        put("islandTimeout", 3600)
        put("bigIslandArea", bigIslandArea(content))
        put("smallIslandArea", smallIslandArea())
    }

    /**
     * 大岛：模板库组合 2 —— A 区「图文组件 1」+ B 区「文本组件」。
     *
     * 摘要态胶囊每格只有十几个半角宽，A 区用 `narrowFont = true` 压窄，B 区放开。
     */
    private fun bigIslandArea(content: IslandContent): JSONObject = JSONObject().apply {
        put("templateNo", 2)
        put(
            "imageTextInfoLeft",
            JSONObject().apply {
                put("type", 1)
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("title", content.islandLeftTitle)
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
                put("title", content.islandRightTitle)
                put("content", "")
                put("showHighlightColor", false)
                put("narrowFont", false)
            },
        )
    }

    /** 小岛：只放「识别图形组件」。不传时系统会按 小岛图标 → 大岛 A 区图标 → 应用图标 回落。 */
    private fun smallIslandArea(): JSONObject = JSONObject().apply {
        put(
            "picInfo",
            JSONObject().apply {
                put("type", 1)
                put("pic", Protocol.PIC_SMALL)
                put("picDark", Protocol.PIC_SMALL_DARK)
            },
        )
    }

    // ---------- 通知渠道与意图 ----------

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
     * [openSimulate] 必须由调用方显式指定：写死 true 会让点「路径录制」的岛也跳进模拟页。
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

    private const val REQ_TOGGLE = 21
    private const val REQ_STOP = 22
    private const val REQ_OPEN_SIMULATE = 23
    private const val REQ_OPEN_RECORDING = 24
}
