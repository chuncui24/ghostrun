package com.ghostrun.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.ghostrun.core.io.AtomicFileWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Wi-Fi / 基站环境伪装模式。 */
enum class EnvSpoofMode {
    OFF,
    BLIND,
    PLAYBACK,
}

data class CapturedWifi(
    val ssid: String,
    val bssid: String,
    val frequency: Int,
    val rssi: Int,
)

data class CapturedCell(
    val type: String,
    val registered: Boolean,
    val dbm: Int,
)

data class EnvSnapshot(
    val capturedAtMillis: Long,
    val wifis: List<CapturedWifi>,
    val cells: List<CapturedCell>,
)

/**
 * 真实 Wi-Fi / 基站环境采集与持久化（用于动态信号回放）。
 */
object EnvSnapshotStore {

    private const val FILE_NAME = "env-snapshot.json"

    @SuppressLint("MissingPermission")
    fun captureCurrentEnvironment(context: Context): EnvSnapshot? {
        val app = context.applicationContext
        val fineGranted = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted) return null

        val wifis = runCatching {
            val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return@runCatching emptyList()
            @Suppress("DEPRECATION")
            wm.scanResults.orEmpty().take(30).map { sr ->
                @Suppress("DEPRECATION")
                val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    sr.wifiSsid?.toString().orEmpty()
                } else {
                    sr.SSID.orEmpty()
                }
                CapturedWifi(
                    ssid = ssid,
                    bssid = sr.BSSID.orEmpty(),
                    frequency = sr.frequency,
                    rssi = sr.level,
                )
            }
        }.getOrDefault(emptyList())

        val cells = runCatching {
            val tm = app.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return@runCatching emptyList()
            tm.allCellInfo.orEmpty().take(12).mapNotNull { info ->
                val dbm = when (info) {
                    is CellInfoLte -> info.cellSignalStrength.dbm
                    is CellInfoGsm -> info.cellSignalStrength.dbm
                    is CellInfoWcdma -> info.cellSignalStrength.dbm
                    else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) {
                        info.cellSignalStrength.dbm
                    } else {
                        -95
                    }
                }
                val type = when (info) {
                    is CellInfoLte -> "LTE"
                    is CellInfoGsm -> "GSM"
                    is CellInfoWcdma -> "WCDMA"
                    else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) "NR" else "OTHER"
                }
                CapturedCell(type = type, registered = info.isRegistered, dbm = dbm)
            }
        }.getOrDefault(emptyList())

        val snapshot = EnvSnapshot(
            capturedAtMillis = System.currentTimeMillis(),
            wifis = wifis,
            cells = cells,
        )
        save(app, snapshot)
        return snapshot
    }

    fun save(context: Context, snapshot: EnvSnapshot) {
        val root = JSONObject()
            .put("capturedAtMillis", snapshot.capturedAtMillis)
            .put(
                "wifis",
                JSONArray().apply {
                    snapshot.wifis.forEach { w ->
                        put(
                            JSONObject()
                                .put("ssid", w.ssid)
                                .put("bssid", w.bssid)
                                .put("frequency", w.frequency)
                                .put("rssi", w.rssi),
                        )
                    }
                },
            )
            .put(
                "cells",
                JSONArray().apply {
                    snapshot.cells.forEach { c ->
                        put(
                            JSONObject()
                                .put("type", c.type)
                                .put("registered", c.registered)
                                .put("dbm", c.dbm),
                        )
                    }
                },
            )
        AtomicFileWriter.writeUtf8Atomically(File(context.filesDir, FILE_NAME), root.toString())
    }

    fun load(context: Context): EnvSnapshot? = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return null
        val root = JSONObject(file.readText(Charsets.UTF_8))
        val wArr = root.optJSONArray("wifis") ?: JSONArray()
        val wifis = (0 until wArr.length()).mapNotNull { i ->
            val o = wArr.optJSONObject(i) ?: return@mapNotNull null
            CapturedWifi(
                ssid = o.optString("ssid"),
                bssid = o.optString("bssid"),
                frequency = o.optInt("frequency", 2437),
                rssi = o.optInt("rssi", -60),
            )
        }
        val cArr = root.optJSONArray("cells") ?: JSONArray()
        val cells = (0 until cArr.length()).mapNotNull { i ->
            val o = cArr.optJSONObject(i) ?: return@mapNotNull null
            CapturedCell(
                type = o.optString("type", "LTE"),
                registered = o.optBoolean("registered", false),
                dbm = o.optInt("dbm", -90),
            )
        }
        EnvSnapshot(
            capturedAtMillis = root.optLong("capturedAtMillis", 0L),
            wifis = wifis,
            cells = cells,
        )
    }.getOrNull()
}
