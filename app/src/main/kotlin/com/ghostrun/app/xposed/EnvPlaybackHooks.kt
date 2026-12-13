package com.ghostrun.app.xposed

import android.net.wifi.ScanResult
import android.os.SystemClock
import com.ghostrun.app.data.EnvSnapshot
import com.ghostrun.app.data.EnvSpoofMode
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Wi-Fi / 基站环境回放器：在 [EnvSpoofMode.PLAYBACK] 模式下，
 * 用采集到的真实快照按时间平滑微扰 RSSI，替代纯空列表致盲。
 */
internal object EnvPlaybackHooks {

    @Volatile
    var mode: EnvSpoofMode = EnvSpoofMode.BLIND

    @Volatile
    var snapshot: EnvSnapshot? = null

    fun buildWifiScanResults(): List<ScanResult>? {
        if (mode != EnvSpoofMode.PLAYBACK) return null
        val snap = snapshot ?: return null
        if (snap.wifis.isEmpty()) return null
        val tSec = SystemClock.elapsedRealtime() / 1000.0
        val out = ArrayList<ScanResult>(snap.wifis.size)
        snap.wifis.forEachIndexed { idx, w ->
            val sr = runCatching {
                ScanResult::class.java.getDeclaredConstructor().newInstance()
            }.getOrNull() ?: return@forEachIndexed
            val drift = (sin(tSec * 0.6 + idx * 1.3) * 3.0).roundToInt()
            @Suppress("DEPRECATION")
            run {
                sr.SSID = w.ssid
                sr.BSSID = w.bssid
                sr.frequency = w.frequency
                sr.level = (w.rssi + drift).coerceIn(-98, -25)
                sr.timestamp = SystemClock.elapsedRealtime() * 1000L
            }
            out.add(sr)
        }
        return out
    }
}
