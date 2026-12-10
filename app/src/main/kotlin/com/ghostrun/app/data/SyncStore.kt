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

    /** 配对成功后一次性落盘。 */
    fun save(host: String, port: Int, token: String, pcName: String) {
        prefs.edit()
            .putString(KEY_HOST, host)
            .putInt(KEY_PORT, port)
            .putString(KEY_TOKEN, token)
            .putString(KEY_PC_NAME, pcName)
            .putLong(KEY_PAIRED_AT, System.currentTimeMillis())
            .apply()
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_HOST)
            .remove(KEY_PORT)
            .remove(KEY_TOKEN)
            .remove(KEY_PC_NAME)
            .remove(KEY_PAIRED_AT)
            .apply()
    }

    companion object {
        private const val PREFS = "ghostrun_sync"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_TOKEN = "token"
        private const val KEY_PC_NAME = "pc_name"
        private const val KEY_PAIRED_AT = "paired_at"

        /** 和编辑器 `SyncServer.DEFAULT_PORT` 保持一致。 */
        const val DEFAULT_PORT = 8790
    }
}

