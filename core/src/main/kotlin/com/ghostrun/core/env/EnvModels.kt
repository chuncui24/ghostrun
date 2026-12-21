package com.ghostrun.core.env

/**
 * Wi-Fi / 基站环境伪装模式（设置页与回放链路共用）。
 *
 * - [OFF]：透传真实扫描结果；
 * - [BLIND]：返回空扫描 / 空基站列表（全盲）；
 * - [PLAYBACK]：按路线上的实采环境锚点回放（路线无锚点时回退 [BLIND]）。
 */
enum class EnvSpoofMode {
    OFF,
    BLIND,
    PLAYBACK,
}

/** 单条 Wi-Fi AP 观测（BSSID 是 AP 的真实硬件地址）。 */
data class EnvWifiAp(
    val ssid: String = "",
    val bssid: String = "",
    val frequency: Int = 2437,
    val rssi: Int = -70,
)

/**
 * 单条基站观测。
 *
 * [mcc]/[mnc]/[cid]/[lac]/[pci] 等是 `CellIdentity` 的核心字段，
 * 缺一不可：只有信号强度的空壳基站会被定位 SDK 当成伪造数据。
 */
data class EnvCell(
    val type: String = "LTE",
    val registered: Boolean = false,
    val dbm: Int = -90,
    val mcc: Int? = null,
    val mnc: Int? = null,
    /** GSM/WCDMA 的 CID、LTE 的 CI、NR 的 NCI。 */
    val cid: Long? = null,
    /** GSM/WCDMA 的 LAC、LTE/NR 的 TAC。 */
    val lac: Int? = null,
    /** LTE/NR 的 PCI、GSM 的 BSIC、WCDMA 的 PSC。 */
    val pci: Int? = null,
    /** ARFCN / EARFCN / UARFCN / NRARFCN。 */
    val arfcn: Int? = null,
) {
    /**
     * 同一小区的稳定标识（用于锚点之间做插值匹配）。
     * 优先用 CID；老设备可能拿不到 CID，退化为「制式 + LAC + PCI + MCC/MNC」。
     */
    fun matchKey(): String =
        if (cid != null) "$type:cid:$cid"
        else "$type:lac:${lac ?: -1}:pci:${pci ?: -1}:${mcc ?: -1}:${mnc ?: -1}"
}

/**
 * 路线上的环境锚点：某一位置实采到的 Wi-Fi / 基站快照。
 *
 * 按 issue #161 的约定直接挂在 [com.ghostrun.core.route.TrackPoint] 上（稀疏锚点，默认 null），
 * 跟随路线 JSON 序列化与同步，避免独立文件在删点 / 裁剪 / 反转 / 跨端同步时错位。
 */
data class EnvAnchor(
    val capturedAtMillis: Long = 0L,
    val wifis: List<EnvWifiAp> = emptyList(),
    val cells: List<EnvCell> = emptyList(),
) {
    fun isEmpty(): Boolean = wifis.isEmpty() && cells.isEmpty()

    /**
     * 体积控制：只保留 Top 10 AP（按 RSSI 降序）与「主服务小区 + 至多 2 个强邻区」，
     * 单点约 1 KB，3 km 路线额外增量约十几 KB。
     */
    fun normalized(): EnvAnchor {
        val topWifis = wifis
            .filter { it.bssid.isNotBlank() }
            .sortedByDescending { it.rssi }
            .take(MAX_WIFI_APS)
            .map { it.copy(rssi = it.rssi.coerceIn(MIN_RSSI, MAX_RSSI)) }
        val cleanCells = cells.map { it.copy(dbm = it.dbm.coerceIn(MIN_CELL_DBM_CAPTURE, MAX_DBM)) }
        val serving = cleanCells.filter { it.registered }.sortedByDescending { it.dbm }.take(1)
        val neighbors = cleanCells.filterNot { it.registered }.sortedByDescending { it.dbm }
            .take(MAX_NEIGHBOR_CELLS)
        val topCells = if (serving.isEmpty()) {
            cleanCells.sortedByDescending { it.dbm }.take(1 + MAX_NEIGHBOR_CELLS)
        } else {
            serving + neighbors
        }
        return copy(
            wifis = topWifis,
            cells = topCells.sortedWith(compareByDescending<EnvCell> { it.registered }.thenByDescending { it.dbm }),
        )
    }

    companion object {
        const val MAX_WIFI_APS = 10
        const val MAX_NEIGHBOR_CELLS = 2
        private const val MIN_RSSI = -100
        private const val MAX_RSSI = -20
        private const val MIN_CELL_DBM_CAPTURE = -140
        private const val MAX_DBM = 0

        val EMPTY = EnvAnchor()
    }
}