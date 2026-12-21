package com.ghostrun.core.env

import org.json.JSONArray
import org.json.JSONObject

/**
 * 环境锚点 / 下发载荷的 JSON 编解码（core 与 app、target 进程模块共用）。
 */
object EnvJson {

    fun encodeAnchor(anchor: EnvAnchor): JSONObject = JSONObject()
        .put("capturedAtMillis", anchor.capturedAtMillis)
        .put("wifis", encodeWifis(anchor.wifis))
        .put("cells", encodeCells(anchor.cells))

    fun decodeAnchor(obj: JSONObject): EnvAnchor? {
        val wifis = decodeWifis(obj.optJSONArray("wifis"))
        val cells = decodeCells(obj.optJSONArray("cells"))
        if (wifis.isEmpty() && cells.isEmpty()) return null
        return EnvAnchor(
            capturedAtMillis = obj.optLong("capturedAtMillis", 0L),
            wifis = wifis,
            cells = cells,
        ).normalized()
    }

    fun encodeWifis(wifis: List<EnvWifiAp>): JSONArray {
        val arr = JSONArray()
        for (w in wifis) {
            arr.put(
                JSONObject()
                    .put("ssid", w.ssid)
                    .put("bssid", w.bssid)
                    .put("frequency", w.frequency)
                    .put("rssi", w.rssi),
            )
        }
        return arr
    }

    fun decodeWifis(arr: JSONArray?): List<EnvWifiAp> {
        if (arr == null) return emptyList()
        val out = ArrayList<EnvWifiAp>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val bssid = o.optString("bssid", "").trim()
            if (bssid.isEmpty()) continue
            out.add(
                EnvWifiAp(
                    ssid = o.optString("ssid", ""),
                    bssid = bssid,
                    frequency = o.optInt("frequency", 2437),
                    rssi = o.optInt("rssi", -70),
                ),
            )
        }
        return out
    }

    fun encodeCells(cells: List<EnvCell>): JSONArray {
        val arr = JSONArray()
        for (c in cells) {
            val o = JSONObject()
                .put("type", c.type)
                .put("registered", c.registered)
                .put("dbm", c.dbm)
            c.mcc?.let { o.put("mcc", it) }
            c.mnc?.let { o.put("mnc", it) }
            c.cid?.let { o.put("cid", it) }
            c.lac?.let { o.put("lac", it) }
            c.pci?.let { o.put("pci", it) }
            c.arfcn?.let { o.put("arfcn", it) }
            arr.put(o)
        }
        return arr
    }

    fun decodeCells(arr: JSONArray?): List<EnvCell> {
        if (arr == null) return emptyList()
        val out = ArrayList<EnvCell>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                EnvCell(
                    type = o.optString("type", "LTE").ifBlank { "LTE" },
                    registered = o.optBoolean("registered", false),
                    dbm = o.optInt("dbm", -90),
                    mcc = o.optIntOrNull("mcc"),
                    mnc = o.optIntOrNull("mnc"),
                    cid = o.optLongOrNull("cid"),
                    lac = o.optIntOrNull("lac"),
                    pci = o.optIntOrNull("pci"),
                    arfcn = o.optIntOrNull("arfcn"),
                ),
            )
        }
        return out
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        val v = optInt(key, Int.MIN_VALUE)
        return if (v == Int.MIN_VALUE) null else v
    }

    private fun JSONObject.optLongOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        val v = optLong(key, Long.MIN_VALUE)
        return if (v == Long.MIN_VALUE) null else v
    }
}

/**
 * 下发到目标进程模块的环境状态载荷。
 *
 * 同一份载荷同时经 `StepProvider`（bundle）与 libxposed `RemotePreferences` 传递；
 * 由服务在每一帧（或节流）按当前路线位置解析并覆盖写入。
 */
data class EnvWire(
    val mode: EnvSpoofMode = EnvSpoofMode.OFF,
    val updatedAtMs: Long = 0L,
    val wifis: List<EnvWifiAp> = emptyList(),
    val cells: List<EnvCell> = emptyList(),
) {
    fun encode(): String = JSONObject()
        .put("v", VERSION)
        .put("mode", mode.name)
        .put("updatedAtMs", updatedAtMs)
        .put("wifis", EnvJson.encodeWifis(wifis))
        .put("cells", EnvJson.encodeCells(cells))
        .toString()

    companion object {
        const val VERSION = 1

        fun decode(raw: String?): EnvWire? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                val mode = EnvSpoofMode.entries.firstOrNull { it.name == o.optString("mode") }
                    ?: EnvSpoofMode.OFF
                EnvWire(
                    mode = mode,
                    updatedAtMs = o.optLong("updatedAtMs", 0L),
                    wifis = EnvJson.decodeWifis(o.optJSONArray("wifis")),
                    cells = EnvJson.decodeCells(o.optJSONArray("cells")),
                )
            }.getOrNull()
        }

        fun off(updatedAtMs: Long = System.currentTimeMillis()): EnvWire =
            EnvWire(mode = EnvSpoofMode.OFF, updatedAtMs = updatedAtMs)

        fun blind(updatedAtMs: Long = System.currentTimeMillis()): EnvWire =
            EnvWire(mode = EnvSpoofMode.BLIND, updatedAtMs = updatedAtMs)
    }
}