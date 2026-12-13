package com.ghostrun.core.sim

import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale

/**
 * NMEA 0183 语句生成器。
 *
 * 为什么需要：`GnssStatus` 只覆盖「读系统卫星回调」的 App；还有一类 App（含部分地图/
 * 运动 SDK）直接注册 `LocationManager.addNmeaListener`，从 `$GPGGA/$GPGSV` 里取
 * 卫星数、HDOP、信号条。模拟定位时真实 GNSS 引擎被 TestProvider 顶掉、NMEA 断流，
 * 这类 App 的「GNSS 信号」就会变成空的。由 Xposed 模块在目标进程里补一套自洽的 NMEA。
 *
 * 输出只包含定位/卫星相关语句（GGA / RMC / GSA / GSV），字段与真实接收机同构：
 * - 经纬度 ddmm.mmmm（WGS-84）
 * - 卫星数是「参与定位」的总数，GSV 按星座分多条
 * - 航向/速度来自轨迹模拟，与注入的 Location 完全同一帧
 */
object NmeaGenerator {

    /** 生成一整组 1Hz NMEA 语句（每条带 $ 与 *校验和 和 CRLF）。 */
    fun messages(
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        satellites: Int,
        hdop: Double,
        signalQuality: Int,
        speedMps: Double,
        bearingDeg: Double,
        timeMillis: Long,
        sats: List<SyntheticSatellite>,
    ): List<String> {
        val out = ArrayList<String>(12)
        out.add(gga(latitude, longitude, altitudeMeters, satellites, hdop, signalQuality, timeMillis))
        // 没有卫星 / 信号质量为 0 时 RMC 必须写 V（无效），否则等于谎报定位已锁定。
        val hasFix = satellites > 0 && signalQuality > 0
        out.add(rmc(latitude, longitude, speedMps, bearingDeg, timeMillis, valid = hasFix))
        out.add(gst(hdop, bearingDeg, timeMillis))
        out.add(zda(timeMillis))
        // 每个出现的星座各发一条 GSA（真实接收机在北斗/Galileo/QZSS 参与解算时都会发）。
        for (constellation in sats.map { it.constellationType }.distinct()) {
            out.add(gsaFor(constellation, sats, hdop))
        }
        out.addAll(gsv(sats))
        return out
    }

    /** $GPGGA：定位质量、卫星数、HDOP、海拔。 */
    fun gga(
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        satellites: Int,
        hdop: Double,
        signalQuality: Int,
        timeMillis: Long,
    ): String {
        val time = utc(timeMillis)
        val fixQuality = if (satellites > 0 && signalQuality > 0) 1 else 0
        val body = buildString {
            append("GPGGA,")
            append(time.hhmmss).append('.')
            append(time.centis)
            append(',').append(formatLatitude(latitude)).append(',').append(if (latitude >= 0) "N" else "S")
            append(',').append(formatLongitude(longitude)).append(',').append(if (longitude >= 0) "E" else "W")
            append(',').append(fixQuality)
            append(',').append(String.format(Locale.US, "%02d", satellites.coerceIn(0, 99)))
            append(',').append(String.format(Locale.US, "%.1f", hdop.coerceIn(0.0, 99.9)))
            append(',').append(String.format(Locale.US, "%.1f", altitudeMeters))
            append(",M,0.0,M,,")
        }
        return sentence(body)
    }

    /** $GPRMC：时间、定位有效性、速度（节）、航向。 */
    fun rmc(
        latitude: Double,
        longitude: Double,
        speedMps: Double,
        bearingDeg: Double,
        timeMillis: Long,
        /** 定位是否有效。false 时状态位写 V（无效），供 messages() 按卫星状态传入。 */
        valid: Boolean = true,
    ): String {
        val time = utc(timeMillis)
        val knots = speedMps.coerceAtLeast(0.0) * 1.943844
        val course = normalizeDegrees(bearingDeg)
        val body = buildString {
            append("GPRMC,")
            append(time.hhmmss).append('.').append(time.centis)
            // 没有卫星时还写 A（有效）等于谎报定位已锁定，目标 App 会按有效帧处理
            // 一条根本没解算出来的位置。
            append(if (valid) ",A," else ",V,")
            append(formatLatitude(latitude)).append(',').append(if (latitude >= 0) "N" else "S")
            append(',').append(formatLongitude(longitude)).append(',').append(if (longitude >= 0) "E" else "W")
            append(',').append(String.format(Locale.US, "%.2f", knots))
            append(',').append(String.format(Locale.US, "%.1f", course))
            append(',').append(time.ddmmyy)
            append(",,,A")
        }
        return sentence(body)
    }

    /** $GPGSA：定位模式与参与解算的卫星列表（固定 12 个槽位）。 */
    fun gsa(hdop: Double, gpsSats: List<SyntheticSatellite>): String =
        gsaFor(GnssSynthesis.CONSTELLATION_GPS, gpsSats, hdop)

    /**
     * 按星座输出 GSA：`$GPGSA` / `$BDGSA` / `$GAGSA` / `$QZGSA` / `$GLGSA`。
     *
     * PDOP / VDOP 由 HDOP 按常见比例推导（水平几何通常优于垂直），
     * 保持三者与注入的 Location 精度同一量级，不出现「HDOP 1.0、VDOP 99」的矛盾。
     */
    fun gsaFor(
        constellationType: Int,
        sats: List<SyntheticSatellite>,
        hdop: Double,
    ): String {
        val list = sats.filter { it.constellationType == constellationType }
        val talker = GnssSynthesis.talkerFor(constellationType)
        val h = hdop.coerceIn(0.0, 99.9)
        val vdop = (h * 1.4).coerceIn(0.0, 99.9)
        val pdop = (h * 1.6).coerceIn(0.0, 99.9)
        val slots = (0 until 12).map { index ->
            list.getOrNull(index)?.let { formatSvid(it.svid, constellationType) } ?: ""
        }
        val body = talker + "GSA,A,3," + slots.joinToString(",") +
            "," + format1(pdop) + "," + format1(h) + "," + format1(vdop)
        return sentence(body)
    }

    /**
     * $GPGST：定位误差统计。
     *
     * 真实接收机在固定解/浮点解后会输出 RMS、椭圆长短轴、方向与经纬高标准差；
     * 只发 GGA/RMC 的假 NMEA 在专业一点的 App 里会显得「少了半套」。
     * 这里按 HDOP 推导一组自洽的统计量，方向取当前航向。
     */
    fun gst(hdop: Double, bearingDeg: Double, timeMillis: Long): String {
        val time = utc(timeMillis)
        val sigma = (hdop.coerceIn(0.3, 9.9) * 3.0).coerceIn(0.5, 30.0)
        val major = sigma
        val minor = sigma * 0.6
        val stdLat = sigma * 0.75
        val stdLon = sigma * 0.75
        val stdAlt = sigma * 1.5
        val rms = sigma * 0.8
        val body = buildString {
            append("GPGST,")
            append(time.hhmmss).append('.').append(time.centis)
            append(',').append(format2(rms))
            append(',').append(format2(major))
            append(',').append(format2(minor))
            append(',').append(format1(normalizeDegrees(bearingDeg)))
            append(',').append(format2(stdLat))
            append(',').append(format2(stdLon))
            append(',').append(format2(stdAlt))
        }
        return sentence(body)
    }

    /** $GPZDA：UTC 日期与时间（本地时区偏移留空）。 */
    fun zda(timeMillis: Long): String {
        val time = utc(timeMillis)
        val body = "GPZDA," + time.hhmmss + "." + time.centis +
            "," + time.day + "," + time.month + "," + time.year + ",00,00"
        return sentence(body)
    }

    /** 按星座输出 $GPGSV/$BDGSV/$GAGSV/$GLGSV，每句最多 4 颗卫星。 */
    fun gsv(sats: List<SyntheticSatellite>): List<String> {
        if (sats.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (group in sats.groupBy { it.constellationType }) {
            val list = group.value
            val talker = GnssSynthesis.talkerFor(group.key)
            val totalSentences = (list.size + 3) / 4
            for (sentenceIndex in 0 until totalSentences) {
                val chunk = list.subList(sentenceIndex * 4, minOf(list.size, sentenceIndex * 4 + 4))
                val body = buildString {
                    append(talker).append("GSV,")
                    append(totalSentences).append(',')
                    append(sentenceIndex + 1).append(',')
                    append(String.format(Locale.US, "%02d", list.size))
                    for (sat in chunk) {
                        append(',').append(formatSvid(sat.svid, group.key))
                        append(',').append(String.format(Locale.US, "%02d", sat.elevationDeg.toInt().coerceIn(0, 90)))
                        append(',').append(String.format(Locale.US, "%03d", sat.azimuthDeg.toInt().coerceIn(0, 359)))
                        append(',').append(String.format(Locale.US, "%02d", sat.cn0DbHz.toInt().coerceIn(0, 99)))
                    }
                }
                out.add(sentence(body))
            }
        }
        return out
    }

    /** NMEA 校验和：`$` 与 `*` 之间所有字符的 XOR，两位大写十六进制。 */
    fun checksum(body: String): String {
        var xor = 0
        for (ch in body) {
            xor = xor xor ch.code
        }
        return String.format(Locale.US, "%02X", xor and 0xFF)
    }

    private fun sentence(body: String): String = "\$$body*${checksum(body)}\r\n"

    private data class UtcParts(
        val hhmmss: String,
        val centis: String,
        val ddmmyy: String,
        val day: String,
        val month: String,
        val year: String,
    )

    private fun utc(timeMillis: Long): UtcParts {
        val zdt: ZonedDateTime = Instant.ofEpochMilli(timeMillis).atZone(ZoneOffset.UTC)
        return UtcParts(
            hhmmss = String.format(
                Locale.US,
                "%02d%02d%02d",
                zdt.hour,
                zdt.minute,
                zdt.second,
            ),
            centis = String.format(Locale.US, "%02d", zdt.nano / 10_000_000),
            ddmmyy = String.format(Locale.US, "%02d%02d%02d", zdt.dayOfMonth, zdt.monthValue, zdt.year % 100),
            day = String.format(Locale.US, "%02d", zdt.dayOfMonth),
            month = String.format(Locale.US, "%02d", zdt.monthValue),
            year = String.format(Locale.US, "%04d", zdt.year),
        )
    }

    private fun format1(value: Double): String = String.format(Locale.US, "%.1f", value)

    private fun format2(value: Double): String = String.format(Locale.US, "%.2f", value)

    /** ddmm.mmmm（纬度）。 */
    fun formatLatitude(latitude: Double): String = formatAngle(latitude, degreeDigits = 2)

    /** dddmm.mmmm（经度）。 */
    fun formatLongitude(longitude: Double): String = formatAngle(longitude, degreeDigits = 3)

    private fun formatAngle(value: Double, degreeDigits: Int): String {
        val absValue = kotlin.math.abs(value)
        var degrees = absValue.toInt()
        // 分位先按 4 位小数四舍五入再判断进位：直接截断会让 59.99996 输出成 59.9999
        // （合法），但反过来 59.99996 截断成 59.9999 看似没事，真正的问题是进位——
        // 不先四舍五入就判断不进位，会输出「度=59、分=60.0000」这种非法 NMEA。
        var minutes = Math.round((absValue - degrees) * 60.0 * 10000.0) / 10000.0
        if (minutes >= 60.0) {
            degrees += 1
            minutes = 0.0
        }
        return String.format(Locale.US, "%0${degreeDigits}d%07.4f", degrees, minutes)
    }

    private fun formatSvid(svid: Int, constellationType: Int): String =
        if (constellationType == GnssSynthesis.CONSTELLATION_GPS) {
            String.format(Locale.US, "%02d", svid)
        } else {
            String.format(Locale.US, "%03d", svid)
        }

    private fun normalizeDegrees(v: Double): Double {
        var d = v % 360.0
        if (d < 0.0) d += 360.0
        return d
    }
}
