package com.ghostrun.app.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ghostrun.app.BuildConfig

/**
 * 高德 Web 端（JS API 2.0）Key 的运行时配置。
 *
 * Web Key + securityJsCode 与 Android 原生 SDK 的 Key 不是同一种凭证；
 * 这里只保存 Web 端这一套。保存后 revision 自增，地图 WebView 会重建并重新注入，
 * 不需要杀进程。值本身会出现在本地 HTML 与 WebView 里，不能当服务端 secret。
 */
object AmapRuntimeConfig {
    private const val PREFS = "ghostrun_mock"
    private const val KEY_AMAP_WEB_KEY = "amap_web_key"
    private const val KEY_AMAP_WEB_SECURITY_CODE = "amap_web_security_code"

    var key by mutableStateOf("")
        private set
    var securityCode by mutableStateOf("")
        private set
    var revision by mutableIntStateOf(0)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // null = 从未保存过，才使用构建期默认值；保存过空串表示用户主动清除。
        key = (prefs.getString(KEY_AMAP_WEB_KEY, null) ?: BuildConfig.AMAP_WEB_KEY).trim()
        securityCode = (
            prefs.getString(KEY_AMAP_WEB_SECURITY_CODE, null)
                ?: BuildConfig.AMAP_WEB_SECURITY_CODE
            ).trim()
    }

    fun save(context: Context, key: String, securityCode: String) {
        this.key = key.trim()
        this.securityCode = securityCode.trim()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_AMAP_WEB_KEY, this.key)
            .putString(KEY_AMAP_WEB_SECURITY_CODE, this.securityCode)
            .apply()
        revision++
    }

    fun isComplete(): Boolean = key.isNotBlank() && securityCode.isNotBlank()

    fun hasKey(): Boolean = key.isNotBlank()

    fun hasSecurityCode(): Boolean = securityCode.isNotBlank()
}
