package com.ghostrun.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.ghostrun.core.env.EnvAnchor
import com.ghostrun.core.env.EnvCell
import com.ghostrun.core.env.EnvWifiAp
import java.io.File

/** 兼容旧引用：模式枚举已下沉到 core，App 与桌面编辑器共用。 */
typealias EnvSpoofMode = com.ghostrun.core.env.EnvSpoofMode

/**
 * #161：真实 Wi-Fi / 基站环境采集。
 *
 * 不再维护全局单点 `env-snapshot.json`：采集结果返回 [EnvAnchor]，
 * 由调用方（录制服务 / 路线编辑页重采）直接挂到路线的 [com.ghostrun.core.route.TrackPoint] 上。
 * 补全 CellIdentity 字段（MCC/MNC/CID/LAC/TAC/PCI/ARFCN），否则空壳基站无法用于回放。
 */
object EnvSnapshotStore {

    private const val LEGACY_FILE_NAME = "env-snapshot.json"

    @SuppressLint("MissingPermission")
    fun captureCurrentEnvironment(context: Context): EnvAnchor? {
        val app = context.applicationContext
        val fineGranted = ContextCompat.checkSelfPermission(
            app,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted) return null

        val wifis = runCatching {
            val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return@runCatching emptyList()
            @Suppress("DEPRECATION")
            wm.scanResults.orEmpty().mapNotNull { sr ->
                val bssid = sr.BSSID.orEmpty().trim()
                if (bssid.isEmpty()) return@mapNotNull null
                @Suppress("DEPRECATION")
                val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    sr.wifiSsid?.toString().orEmpty()
                } else {
                    sr.SSID.orEmpty()
                }
                EnvWifiAp(
                    ssid = ssid,
                    bssid = bssid,
                    frequency = sr.frequency,
                    rssi = sr.level,
                )
            }
        }.getOrDefault(emptyList())

        val cells = runCatching {
            val tm = app.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return@runCatching emptyList()
            tm.allCellInfo.orEmpty().mapNotNull { toEnvCell(it) }
        }.getOrDefault(emptyList())

        val anchor = EnvAnchor(
            capturedAtMillis = System.currentTimeMillis(),
            wifis = wifis,
            cells = cells,
        ).normalized()
        return if (anchor.isEmpty()) null else anchor
    }

    private fun toEnvCell(info: CellInfo): EnvCell? = runCatching {
        when (info) {
            is CellInfoLte -> {
                val id = info.cellIdentity
                EnvCell(
                    type = "LTE",
                    registered = info.isRegistered,
                    dbm = info.cellSignalStrength.dbm,
                    mcc = runCatching { id.mcc }.getOrNull(),
                    mnc = runCatching { id.mnc }.getOrNull(),
                    cid = runCatching { id.ci.toLong() }.getOrNull(),
                    lac = runCatching { id.tac }.getOrNull(),
                    pci = runCatching { id.pci }.getOrNull(),
                    arfcn = runCatching { id.earfcn }.getOrNull(),
                )
            }
            is CellInfoGsm -> {
                val id = info.cellIdentity
                EnvCell(
                    type = "GSM",
                    registered = info.isRegistered,
                    dbm = info.cellSignalStrength.dbm,
                    mcc = runCatching { id.mcc }.getOrNull(),
                    mnc = runCatching { id.mnc }.getOrNull(),
                    cid = runCatching { id.cid.toLong() }.getOrNull(),
                    lac = runCatching { id.lac }.getOrNull(),
                    pci = runCatching { id.bsic }.getOrNull(),
                    arfcn = runCatching { id.arfcn }.getOrNull(),
                )
            }
            is CellInfoWcdma -> {
                val id = info.cellIdentity
                EnvCell(
                    type = "WCDMA",
                    registered = info.isRegistered,
                    dbm = info.cellSignalStrength.dbm,
                    mcc = runCatching { id.mcc }.getOrNull(),
                    mnc = runCatching { id.mnc }.getOrNull(),
                    cid = runCatching { id.cid.toLong() }.getOrNull(),
                    lac = runCatching { id.lac }.getOrNull(),
                    pci = runCatching { id.psc }.getOrNull(),
                    arfcn = runCatching { id.uarfcn }.getOrNull(),
                )
            }
            is CellInfoNr -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@runCatching null
                val id = info.cellIdentity
                EnvCell(
                    type = "NR",
                    registered = info.isRegistered,
                    dbm = info.cellSignalStrength.dbm,
                    mcc = readMember(id, "mccString")?.toString()?.toIntOrNull()
                        ?: (readMember(id, "mcc") as? Int),
                    mnc = readMember(id, "mncString")?.toString()?.toIntOrNull()
                        ?: (readMember(id, "mnc") as? Int),
                    cid = (readMember(id, "nci") as? Number)?.toLong(),
                    lac = (readMember(id, "tac") as? Number)?.toInt(),
                    pci = (readMember(id, "pci") as? Number)?.toInt(),
                    arfcn = (readMember(id, "nrarfcn") as? Number)?.toInt(),
                )
            }
            else -> null
        }
    }.getOrNull()

    /** 兼容不同 API 级别：优先公开 getter，再退回本类及父类的同名字段（部分字段是 @hide）。 */
    private fun readMember(target: Any, name: String): Any? {
        val getter = "get" + name.replaceFirstChar { it.uppercaseChar() }
        runCatching { target.javaClass.getMethod(getter).invoke(target) }.getOrNull()?.let { return it }
        var c: Class<*>? = target.javaClass
        while (c != null) {
            val value = runCatching {
                c!!.getDeclaredField(name).apply { isAccessible = true }.get(target)
            }.getOrNull()
            if (value != null) return value
            c = c.superclass
        }
        return null
    }

    /** 清掉旧版本遗留的全局单点环境快照文件（含真实 BSSID / 基站标识）。 */
    fun deleteLegacySnapshot(context: Context) {
        runCatching {
            val f = File(context.applicationContext.filesDir, LEGACY_FILE_NAME)
            if (f.isFile) f.delete()
        }
    }
}