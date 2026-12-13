package com.ghostrun.app.data

import android.os.Handler
import android.os.Looper
import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * 出口 IP 城市一致性校验（手动触发，默认不联网）。
 *
 * 比对当前公网 IP 所在城市与模拟路线起点的距离；超过 50 km 时给出跨城穿帮提醒。
 */
object ExitIpChecker {

    private const val TIMEOUT_MS = 6_000
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GhostRunExitIp").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    data class Result(
        val ip: String,
        val city: String,
        val distanceKm: Int?,
        val warning: String?,
    )

    fun check(targetPoint: GeoPoint?, onResult: (Result?, String?) -> Unit) {
        executor.execute {
            try {
                val body = httpGet("https://ipapi.co/json/")
                val json = JSONObject(body)
                val ip = json.optString("ip", "-")
                val city = listOf(json.optString("region"), json.optString("city"))
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { "未知城市" }
                val lat = json.optDouble("latitude", Double.NaN)
                val lng = json.optDouble("longitude", Double.NaN)
                val distKm = if (targetPoint != null && lat.isFinite() && lng.isFinite()) {
                    (Geo.distanceMeters(GeoPoint(lat, lng), targetPoint) / 1000.0).roundToInt()
                } else {
                    null
                }
                val warn = if (distKm != null && distKm > 50) {
                    "公网 IP 距模拟起点约 ${distKm} km，建议切换对应地区代理/VPN"
                } else {
                    null
                }
                mainHandler.post { onResult(Result(ip, city, distKm, warn), null) }
            } catch (t: Throwable) {
                mainHandler.post { onResult(null, "查询失败：${t.message ?: t.javaClass.simpleName}") }
            }
        }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "GhostRun/1.0")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
