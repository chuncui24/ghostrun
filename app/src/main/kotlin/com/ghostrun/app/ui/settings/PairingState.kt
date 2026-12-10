package com.ghostrun.app.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ghostrun.app.data.SyncClient
import com.ghostrun.app.data.SyncResult
import com.ghostrun.app.data.SyncStore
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

    private val store = SyncStore(context)

    /** 电脑地址输入框：`192.168.1.7` 或 `192.168.1.7:8790`。 */
    var address by mutableStateOf(if (store.isPaired) "${store.host}:${store.port}" else "")

    /** 6 位配对码输入框。 */
    var pin by mutableStateOf("")

    var busy by mutableStateOf(false)

    /** 一行反馈：成功 / 失败原因。 */
    var message by mutableStateOf<String?>(null)

    var paired by mutableStateOf(store.isPaired)

    /** 已配对时的摘要：`DESKTOP-XXX · 192.168.1.7:8790`。 */
    var pairedSummary by mutableStateOf(
        if (store.isPaired) "${store.pcName} · ${store.host}:${store.port}" else "",
    )

    var testing by mutableStateOf(false)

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
        testing = true
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                SyncClient.state(store.host, store.port, store.token)
            }
            testing = false
            message = when (result) {
                is SyncResult.Ok -> "连接正常：电脑上有 ${result.value.tracks} 条路线"
                is SyncResult.Err -> result.message
            }
        }
    }

    fun unpair() {
        store.clear()
        paired = false
        pairedSummary = ""
        address = ""
        pin = ""
        message = "已清空本机配对信息；电脑端的记录可在「手机连接」里解除"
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
