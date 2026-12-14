package com.ghostrun.app.data

import android.content.Context
import android.os.Build
import java.util.UUID

/**
 * 手机侧配对信息（PR-C1）。
 *
 * 只存「哪台电脑 + 端口 + 长期令牌」；令牌是电脑端签发的 64 位十六进制，
 * 用来访问对方的同步接口（`/api/sync/…`）。这里用普通 SharedPreferences：
 * 令牌只能读写局域网同步接口，不涉及账号与云端；后续要更进一步可以包一层 Keystore。
 */
class SyncStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 稳定的设备 id（配对时告诉电脑端，用于去重）。格式满足电脑端 `[A-Za-z0-9_-]{6,64}` */
    val deviceId: String
        get() {
            prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }?.let { return it }
            val created = UUID.randomUUID().toString().replace("-", "")
            prefs.edit().putString(KEY_DEVICE_ID, created).apply()
            return created
        }

    /** 展示给电脑端的设备名。 */
    val deviceName: String
        get() = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" }

    var host: String
        get() = prefs.getString(KEY_HOST, "").orEmpty()
        private set(value) {
            prefs.edit().putString(KEY_HOST, value).apply()
        }

    var port: Int
        get() = prefs.getInt(KEY_PORT, DEFAULT_PORT)
        private set(value) {
            prefs.edit().putInt(KEY_PORT, value).apply()
        }

    var token: String
        get() = prefs.getString(KEY_TOKEN, "").orEmpty()
        private set(value) {
            prefs.edit().putString(KEY_TOKEN, value).apply()
        }

    var pcName: String
        get() = prefs.getString(KEY_PC_NAME, "").orEmpty()
        private set(value) {
            prefs.edit().putString(KEY_PC_NAME, value).apply()
        }

    var pairedAt: Long
        get() = prefs.getLong(KEY_PAIRED_AT, 0L)
        private set(value) {
            prefs.edit().putLong(KEY_PAIRED_AT, value).apply()
        }

    val isPaired: Boolean
        get() = token.isNotBlank() && host.isNotBlank()

    /** 配对成功后一次性落盘：用 commit 同步写入，避免刚配对就被杀进程时令牌还没落盘。 */
    fun save(host: String, port: Int, token: String, pcName: String) {
        prefs.edit()
            .putString(KEY_HOST, host)
            .putInt(KEY_PORT, port)
            .putString(KEY_TOKEN, token)
            .putString(KEY_PC_NAME, pcName)
            .putLong(KEY_PAIRED_AT, System.currentTimeMillis())
            .commit()
    }

    fun clear() {
        val endpoint = if (host.isNotBlank()) "$host:$port" else null
        val editor = prefs.edit()
            .remove(KEY_HOST)
            .remove(KEY_PORT)
            .remove(KEY_TOKEN)
            .remove(KEY_PC_NAME)
            .remove(KEY_PAIRED_AT)
        // 解绑必须同时清掉这台电脑的同步基线：留着的话重新配对后
        // TrackSyncPlanner 会拿旧指纹当基线，把「本地改过」的路线误判成「两端一致」，
        // 结果是用户的新编辑被静默跳过。
        if (endpoint != null) {
            val raw = prefs.getString(KEY_LAST_SYNCED, null)
            val root = raw?.takeIf { it.isNotBlank() }
                ?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
            if (root != null && root.has(endpoint)) {
                root.remove(endpoint)
                editor.putString(KEY_LAST_SYNCED, root.toString())
            }
        }
        editor.commit()
    }

    /**
     * 「清除全部本地数据」时一并解绑：配对信息与同步基线都属于本机与电脑的绑定，
     * 不随「首次安装状态」保留，否则清空后再次拉取会拿旧基线跳过电脑端未变化的路线。
     */
    fun clearAll() {
        prefs.edit().clear().commit()
    }

    /**
     * 只改地址/端口，保留令牌（PR-C2）。
     *
     * 电脑重启后 DHCP 可能换一个 IP，令牌仍然有效；让用户改地址即可继续用，
     * 不必重新走一遍 6 位配对码。
     */
    fun updateEndpoint(host: String, port: Int) {
        prefs.edit().putString(KEY_HOST, host).putInt(KEY_PORT, port).commit()
    }

    /**
     * 上次同步成功的基线：`id → 指纹`，按「电脑地址:端口」分开存。
     *
     * 分开存是因为换一台电脑重新配对后，旧基线会把「两边都有、但内容不同」误判成
     * 「只有一端改过」。按端点隔离后，新电脑上所有路线都按「首次同步」处理。
     */
    fun loadLastSynced(endpoint: String): Map<String, String> {
        val raw = prefs.getString(KEY_LAST_SYNCED, null)?.takeIf { it.isNotBlank() } ?: return emptyMap()
        val root = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val obj = root.optJSONObject(endpoint) ?: return emptyMap()
        val out = LinkedHashMap<String, String>(obj.length())
        for (key in obj.keys()) {
            val value = obj.optString(key)
            if (value.isNotBlank()) out[key] = value
        }
        return out
    }

    fun saveLastSynced(endpoint: String, baselines: Map<String, String>) {
        val raw = prefs.getString(KEY_LAST_SYNCED, null)?.takeIf { it.isNotBlank() }
        val root = raw?.let { runCatching { org.json.JSONObject(it) }.getOrNull() } ?: org.json.JSONObject()
        val obj = org.json.JSONObject()
        for ((key, value) in baselines) obj.put(key, value)
        root.put(endpoint, obj)
        prefs.edit().putString(KEY_LAST_SYNCED, root.toString()).apply()
    }

    companion object {
        private const val PREFS = "ghostrun_sync"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_TOKEN = "token"
        private const val KEY_PC_NAME = "pc_name"
        private const val KEY_PAIRED_AT = "paired_at"
        private const val KEY_LAST_SYNCED = "last_synced"

        /** 和编辑器 `SyncServer.DEFAULT_PORT` 保持一致。 */
        const val DEFAULT_PORT = 8790
    }
}

