package com.ghostrun.app.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.data.SyncClient
import com.ghostrun.app.data.SyncResult
import com.ghostrun.app.data.SyncStore
import com.ghostrun.app.data.TrackSyncEngine
import com.ghostrun.app.data.TrackSyncMode
import com.ghostrun.app.data.TrackSyncOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置页「与电脑连接」的 UI 状态（PR-C1）。
 *
 * 三套主题（Miuix / MD3E / COUI）共用这一份逻辑，各自只负责画；
 * 网络请求丢到 IO 线程，状态回主线程写 Compose State。
 */
class PairingState(context: Context) {

    private val appContext = context.applicationContext

    private val store = SyncStore(context)

    /** 电脑地址输入框：`192.168.1.7` 或 `192.168.1.7:8790`。 */
    var address by mutableStateOf(if (store.isPaired) "${store.host}:${store.port}" else "")

    /** 6 位配对码输入框。 */
    var pin by mutableStateOf("")

    var busy by mutableStateOf(false)

    /** 一行反馈：成功 / 失败原因。 */
    var message by mutableStateOf<String?>(null)

    var paired by mutableStateOf(store.isPaired)

    /**
     * 最近一次测试/同步看到的连通状态：
     * null = 还没测过，true = 连得上，false = 连不上。
     * 不能把「有令牌」当成「现在能连上」——电脑关机/换 Wi-Fi 时两者会分叉。
     */
    var online by mutableStateOf<Boolean?>(null)

    /** 配对卡片标题：测过之后明确显示「已连接 / 未连接」，而不是一直挂「已配对」。 */
    val pairedStatusTitle: String
        get() = when {
            testing -> "正在连接…"
            online == true -> "已连接"
            online == false -> "未连接"
            else -> "已配对"
        }

    val pairedStatusSummary: String
        get() = when {
            online == false && pairedSummary.isNotBlank() -> "点此一键连接 · 配对记录还在 · $pairedSummary"
            else -> pairedSummary
        }

    /** 已配对时的摘要：`DESKTOP-XXX · 192.168.1.7:8790`。 */
    var pairedSummary by mutableStateOf(
        if (store.isPaired) "${store.pcName} · ${store.host}:${store.port}" else "",
    )

    var testing by mutableStateOf(false)

    /** 正在跑的同步方向；null = 空闲。 */
    var syncingMode by mutableStateOf<TrackSyncMode?>(null)

    /** 是否有同步在跑（任一方向）。 */
    val syncing: Boolean get() = syncingMode != null

    val syncingPush: Boolean get() = syncingMode == TrackSyncMode.PUSH
    val syncingPull: Boolean get() = syncingMode == TrackSyncMode.PULL

    /** 上一次「推送到电脑」的结果。 */
    var pushSummary by mutableStateOf<String?>(null)

    /** 上一次「从电脑拉取」的结果。 */
    var pullSummary by mutableStateOf<String?>(null)

    fun pair(scope: CoroutineScope) {
        if (busy) return
        val endpoint = parseAddress(address)
        if (endpoint == null) {
            message = "地址格式不对，示例：192.168.1.7:8790"
            return
        }
        if (pin.trim().length != 6 || pin.trim().any { !it.isDigit() }) {
            message = "配对码是电脑上显示的 6 位数字"
            return
        }

        busy = true
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                SyncClient.pair(
                    host = endpoint.first,
                    port = endpoint.second,
                    pin = pin.trim(),
                    deviceId = store.deviceId,
                    deviceName = store.deviceName,
                )
            }
            busy = false
            when (result) {
                is SyncResult.Ok -> {
                    val info = result.value
                    store.save(endpoint.first, endpoint.second, info.token, info.pcName)
                    paired = true
                    online = true
                    pairedSummary = "${info.pcName} · ${endpoint.first}:${endpoint.second}"
                    address = "${endpoint.first}:${endpoint.second}"
                    pin = ""
                    message = "配对成功，电脑上的路线可以同步了"
                }

                is SyncResult.Err -> message = result.message
            }
        }
    }

    fun test(scope: CoroutineScope) {
        if (testing) return
        if (!store.isPaired) {
            message = "还没有配对"
            return
        }
        val endpoint = applyTypedAddress() ?: run {
            message = "地址格式不对，示例：192.168.1.7:8790"
            return
        }
        testing = true
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                SyncClient.state(endpoint.first, endpoint.second, store.token)
            }
            testing = false
            message = when (result) {
                is SyncResult.Ok -> {
                    online = true
                    "连接正常：电脑上有 ${result.value.tracks} 条路线"
                }
                is SyncResult.Err -> {
                    // 401 说明电脑端没有这台设备的记录（重置过数据/解除了配对）：
                    // 把本机状态也清掉，别继续显示「已配对」骗人。
                    // 其余网络层失败保留令牌，只把状态标成「未连接」——电脑可能只是关机了。
                    if (result.message.contains("配对已失效")) {
                        clearPaired()
                    } else {
                        online = !result.offline
                    }
                    result.message
                }
            }
        }
    }

    /**
     * 把输入框里的地址落到本地；与已存地址不同时只更新 host/port，保留令牌。
     * 返回 null 表示地址格式不对。
     */
    private fun applyTypedAddress(): Pair<String, Int>? {
        val endpoint = parseAddress(address) ?: return null
        if (endpoint.first != store.host || endpoint.second != store.port) {
            store.updateEndpoint(endpoint.first, endpoint.second)
            pairedSummary = "${store.pcName} · ${endpoint.first}:${endpoint.second}"
            // 换了地址就没有「上次测过」的结论了，等下一次测试再显示已连接/未连接。
            online = null
        }
        return endpoint
    }

    private fun clearPaired() {
        store.clear()
        paired = false
        online = null
        pairedSummary = ""
        pin = ""
        pushSummary = null
        pullSummary = null
    }

    fun unpair() {
        store.clear()
        paired = false
        online = null
        pairedSummary = ""
        address = ""
        pin = ""
        pushSummary = null
        pullSummary = null
        message = "已清空本机配对信息；电脑端的记录可在「手机连接」里解除"
    }

    /** 手机 → 电脑：只把本地新录/改过的路线推上去。 */
    fun pushToPc(scope: CoroutineScope, onLibraryChanged: () -> Unit = {}) {
        syncTracks(scope, TrackSyncMode.PUSH, onLibraryChanged)
    }

    /** 电脑 → 手机：只把电脑上改过的路线拉下来。 */
    fun pullFromPc(scope: CoroutineScope, onLibraryChanged: () -> Unit = {}) {
        syncTracks(scope, TrackSyncMode.PULL, onLibraryChanged)
    }

    /**
     * 路线库单向同步（PR-C2）。
     *
     * 手机设置页拆成「推送到电脑」「从电脑拉取」两个入口，不再合并成一个双向动作：
     * 用户能明确知道这次是覆盖哪一边，结果也分开记。
     *
     * 写盘成功才回调 [onLibraryChanged]：让设置页把 MainViewModel 里的路线列表重新读一遍，
     * 否则用户切回首页还看到同步前的路线。
     */
    fun syncTracks(
        scope: CoroutineScope,
        mode: TrackSyncMode,
        onLibraryChanged: () -> Unit = {},
    ) {
        if (syncingMode != null) return
        if (!store.isPaired) {
            message = "还没有配对"
            return
        }
        if (applyTypedAddress() == null) {
            message = "地址格式不对，示例：192.168.1.7:8790"
            return
        }
        syncingMode = mode
        message = null
        scope.launch {
            val outcome = try {
                withContext(Dispatchers.IO) {
                    TrackSyncEngine(SettingsStore(appContext), store).run(mode)
                }
            } catch (t: Throwable) {
                TrackSyncOutcome(failures = listOf(t.message ?: t.javaClass.simpleName))
            }
            syncingMode = null
            val summary = outcome.summary(mode)
            when (mode) {
                TrackSyncMode.PUSH -> pushSummary = summary
                TrackSyncMode.PULL -> pullSummary = summary
                TrackSyncMode.UPLOAD_LOGS -> message = summary
                TrackSyncMode.BOTH -> {
                    pushSummary = summary
                    pullSummary = summary
                }
            }
            if (outcome.failures.any { it.contains("配对已失效") }) {
                clearPaired()
            } else if (outcome.offline) {
                online = false
            } else if (outcome.ok) {
                online = true
            }
            if (outcome.pulled > 0 || outcome.pushed > 0) onLibraryChanged()
        }
    }

    companion object {

        /**
         * 解析用户输入：允许带 `http://`、尾部 `/`，端口缺省用 8790。
         * 只支持 IPv4 / 主机名；IPv6 的 `:` 会和端口冲突，明确不支持。
         */
        fun parseAddress(raw: String): Pair<String, Int>? {
            var text = raw.trim()
            if (text.isEmpty()) return null
            text = text.removePrefix("http://").removePrefix("https://").trimEnd('/')
            text = text.substringBefore('/')
            if (text.isEmpty()) return null

            val colon = text.lastIndexOf(':')
            return if (colon > 0) {
                val port = text.substring(colon + 1).toIntOrNull() ?: return null
                val host = text.substring(0, colon).trim()
                if (host.isEmpty() || port !in 1..65535) null else host to port
            } else {
                text to SyncStore.DEFAULT_PORT
            }
        }
    }
}

/**
 * Android 17（API 37）的「本地网络保护」：应用没有 `ACCESS_LOCAL_NETWORK` 授权时，
 * 发往私有网段的 socket 会被系统静默丢弃——表现出来就是 3 秒连接超时，
 * 和「两端不在同一 Wi-Fi」长得一模一样（shell 里的 curl 不受这个限制，容易误判）。
 */
object LocalNetworkPermission {

    const val ID = "android.permission.ACCESS_LOCAL_NETWORK"

    /** 老系统没有这条权限定义，视为不需要申请。 */
    fun required(context: Context): Boolean {
        val declared = runCatching { context.packageManager.getPermissionInfo(ID, 0) }.isSuccess
        if (!declared) return false
        return context.checkSelfPermission(ID) != PackageManager.PERMISSION_GRANTED
    }
}

/** 配对 / 测试 / 推送 / 拉取四个动作，已经过本地网络权限闸门。 */
class PairingGate(
    val pair: () -> Unit,
    val test: () -> Unit,
    val push: () -> Unit,
    val pull: () -> Unit,
)

/**
 * 把「申请本地网络权限」和「配对 / 测试 / 同步」绑在一起，三套主题共用。
 *
 * 授权前不直接发请求：被系统拦掉只会得到一个误导性的超时提示。
 */
@Composable
fun rememberPairingGate(
    state: PairingState,
    scope: CoroutineScope,
    onLibraryChanged: () -> Unit = {},
): PairingGate {
    val context = LocalContext.current
    val pending = remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pending.value
        pending.value = null
        if (granted) {
            action?.invoke()
        } else {
            state.message = "没给「本地网络」权限，系统会拦掉发往电脑的请求"
        }
    }
    fun gate(action: () -> Unit) {
        if (LocalNetworkPermission.required(context)) {
            pending.value = action
            launcher.launch(LocalNetworkPermission.ID)
        } else {
            action()
        }
    }
    return remember(state, scope, onLibraryChanged) {
        PairingGate(
            pair = { gate { state.pair(scope) } },
            test = { gate { state.test(scope) } },
            push = { gate { state.pushToPc(scope, onLibraryChanged) } },
            pull = { gate { state.pullFromPc(scope, onLibraryChanged) } },
        )
    }
}
