package com.ghostrun.app.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 高德 Web 端（JS API）Key 的运行时配置。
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
        // 运行时配置是唯一真源：不再回退到 BuildConfig，避免「清空/乱填后仍能加载」。
        // 高德 Web 端 Key / 安全密钥都是 32 位十六进制；格式不对一律按未配置处理。
        key = prefs.getString(KEY_AMAP_WEB_KEY, null).orEmpty().trim()
            .takeIf(::isValidCredential).orEmpty()
        securityCode = prefs.getString(KEY_AMAP_WEB_SECURITY_CODE, null).orEmpty().trim()
            .takeIf(::isValidCredential).orEmpty()
    }

    fun save(context: Context, key: String, securityCode: String) {
        this.key = key.trim().takeIf(::isValidCredential).orEmpty()
        this.securityCode = securityCode.trim().takeIf(::isValidCredential).orEmpty()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_AMAP_WEB_KEY, this.key)
            .putString(KEY_AMAP_WEB_SECURITY_CODE, this.securityCode)
            .apply()
        revision++
    }

    /** 高德 Web 端 Key 与 securityJsCode 均为 32 位十六进制。 */
    private fun isValidCredential(value: String): Boolean =
        value.length == 32 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    fun isComplete(): Boolean = key.isNotBlank() && securityCode.isNotBlank()

    fun hasKey(): Boolean = key.isNotBlank()

    fun hasSecurityCode(): Boolean = securityCode.isNotBlank()
}
