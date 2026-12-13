package com.ghostrun.core.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NmeaGeneratorTest {

    private val sats = GnssSynthesis.satellites(
        count = 12,
        signalQuality = 3,
        bearingDeg = 90.0,
        elapsedSeconds = 10.0,
        seed = 7L,
    )

    @Test
    fun `every sentence carries a valid checksum`() {
        val messages = NmeaGenerator.messages(
            latitude = 39.118723,
            longitude = 117.027707,
            altitudeMeters = 55.0,
            satellites = 12,
            hdop = 1.1,
            signalQuality = 3,
            speedMps = 2.8,
            bearingDeg = 90.0,
            timeMillis = 1_764_000_000_000L,
            sats = sats,
        )
        assertTrue(messages.isNotEmpty())
        for (sentence in messages) {
            assertTrue(sentence.startsWith("$"), "bad sentence: $sentence")
            assertTrue(sentence.endsWith("\r\n"), "missing CRLF: $sentence")
            val star = sentence.indexOf('*')
            assertTrue(star > 0)
            val body = sentence.substring(1, star)
            val given = sentence.substring(star + 1, star + 3)
            assertEquals(NmeaGenerator.checksum(body), given, "checksum mismatch: $sentence")
        }
    }

    @Test
    fun `gga exposes satellites hdop altitude and wgs84 coordinates`() {
        val gga = NmeaGenerator.gga(
            latitude = 39.118723,
            longitude = 117.027707,
            altitudeMeters = 55.5,
            satellites = 12,
            hdop = 1.1,
            signalQuality = 3,
            timeMillis = 1_764_000_000_000L,
        )
        val body = gga.substringBefore('*')
        val fields = body.split(',')
        assertEquals("GPGGA", fields[0].removePrefix("$"))
        assertEquals("3907.1234", fields[2], "latitude must be ddmm.mmmm")
        // 经度 117.027707 → 11702.7624（117 度 + 0.027707*60 = 1.66242 分）
        assertEquals("11701.6624", fields[4], "longitude must be dddmm.mmmm")
        assertEquals("12", fields[7])
        assertEquals("1.1", fields[8])
        assertEquals("55.5", fields[9])
        assertEquals("M", fields[10])
    }

    @Test
    fun `rmc carries course and knots`() {
        val rmc = NmeaGenerator.rmc(
            latitude = -33.8688,
            longitude = 151.2093,
            speedMps = 3.0,
            bearingDeg = 123.4,
            timeMillis = 1_764_000_000_000L,
        )
        val fields = rmc.substringBefore('*').split(',')
        assertEquals("GPRMC", fields[0].removePrefix("$"))
        assertEquals("S", fields[4])
        assertEquals("E", fields[6])
        assertEquals("5.83", fields[7])
        assertEquals("123.4", fields[8])
    }

    @Test
    fun `gsv splits satellites into groups of four per constellation`() {
        val gsv = NmeaGenerator.gsv(sats)
        val gpsCount = sats.count { it.constellationType == GnssSynthesis.CONSTELLATION_GPS }
        val gpsSentences = gsv.filter { it.startsWith("\$GPGSV") }
        assertEquals((gpsCount + 3) / 4, gpsSentences.size)
        for (sentence in gsv) {
            val fields = sentence.substringBefore('*').split(',')
            val total = fields[1].toInt()
            val index = fields[2].toInt()
            assertTrue(index in 1..total, "bad GSV index: $sentence")
            assertTrue(fields[3].toInt() > 0)
        }
    }

    @Test
    fun `gsa always has twelve satellite slots`() {
        val gsa = NmeaGenerator.gsa(1.1, sats.filter { it.constellationType == GnssSynthesis.CONSTELLATION_GPS })
        val fields = gsa.substringBefore('*').split(',')
        // $GPGSA,A,3 + 12 个槽位 + 3 个 DOP
        assertEquals(1 + 2 + 12 + 3, fields.size, "fields=${fields}")
    }

    @Test
    fun `messages include gst and zda sentences`() {
        val messages = NmeaGenerator.messages(
            latitude = 36.667662,
            longitude = 117.027707,
            altitudeMeters = 50.0,
            satellites = sats.size,
            hdop = 1.1,
            signalQuality = 3,
            speedMps = 2.8,
            bearingDeg = 123.4,
            timeMillis = 1_764_000_000_000L,
            sats = sats,
        )
        val gst = messages.first { it.startsWith("\$GPGST") }
        val zda = messages.first { it.startsWith("\$GPZDA") }
        // GST 字段：语句名 + 时间 + RMS + 长短轴 + 方向 + 经纬高三个标准差 = 9 段
        assertEquals(9, gst.substringBefore('*').split(',').size)
        assertTrue(gst.substringBefore('*').split(',')[5] == "123.4", "GST 方向应取当前航向：$gst")
        // ZDA 字段：语句名 + 时间 + 日 + 月 + 年 + 两个空时区 = 7 段
        val zdaFields = zda.substringBefore('*').split(',')
        assertEquals(7, zdaFields.size)
        val utc = java.time.Instant.ofEpochMilli(1_764_000_000_000L)
            .atZone(java.time.ZoneOffset.UTC)
        assertEquals(String.format(java.util.Locale.US, "%02d", utc.dayOfMonth), zdaFields[2])
        assertEquals(String.format(java.util.Locale.US, "%02d", utc.monthValue), zdaFields[3])
        assertEquals(utc.year.toString(), zdaFields[4])
    }

    @Test
    fun `every constellation present in the fix emits its own gsa`() {
        val messages = NmeaGenerator.messages(
            latitude = 36.667662,
            longitude = 117.027707,
            altitudeMeters = 50.0,
            satellites = sats.size,
            hdop = 1.1,
            signalQuality = 3,
            speedMps = 2.8,
            bearingDeg = 90.0,
            timeMillis = 1_764_000_000_000L,
            sats = sats,
        )
        val talkers = sats.map { it.constellationType }.distinct().map { GnssSynthesis.talkerFor(it) }
        for (talker in talkers) {
            assertTrue(
                messages.any { it.startsWith("\$${talker}GSA") },
                "缺少 ${talker}GSA：$messages",
            )
        }
    }

    @Test
    fun `qzss satellites get their own nmea talker`() {
        // 12 颗卫星的默认分配里应包含 QZSS（中国地区真实手机常见）。
        assertTrue(sats.any { it.constellationType == GnssSynthesis.CONSTELLATION_QZSS })
        assertTrue(sats.filter { it.constellationType == GnssSynthesis.CONSTELLATION_QZSS }
            .all { it.svid in 193..202 })
        val gsv = NmeaGenerator.gsv(sats)
        assertTrue(gsv.any { it.startsWith("\$QZGSV") }, "缺少 QZGSV：$gsv")
    }

    @Test
    fun `gsaFor formats non gps svid with three digits`() {
        val beidou = sats.filter { it.constellationType == GnssSynthesis.CONSTELLATION_BEIDOU }
        val gsa = NmeaGenerator.gsaFor(GnssSynthesis.CONSTELLATION_BEIDOU, beidou, 1.2)
        val fields = gsa.substringBefore('*').split(',')
        assertEquals("BDGSA", fields[0].removePrefix("$"))
        // 北斗 SVID 是 201 起的三位号
        assertTrue(fields[3].length == 3, "北斗槽位应是三位：${fields[3]}")
        assertEquals(1 + 2 + 12 + 3, fields.size)
    }

    @Test
    fun `messages are internally consistent with simulation frame`() {
        val messages = NmeaGenerator.messages(
            latitude = 22.543096,
            longitude = 114.057865,
            altitudeMeters = 12.0,
            satellites = 9,
            hdop = 1.4,
            signalQuality = 2,
            speedMps = 4.0,
            bearingDeg = 45.0,
            timeMillis = 1_764_000_000_000L,
            sats = GnssSynthesis.satellites(9, 2, 45.0, 0.0),
        )
        val gga = messages.first { it.startsWith("\$GPGGA") }
        val rmc = messages.first { it.startsWith("\$GPRMC") }
        assertTrue(gga.contains(",09,"))
        assertTrue(rmc.contains(",45.0,"))
        assertEquals(1, messages.count { it.startsWith("\$GPGGA") })
        assertEquals(1, messages.count { it.startsWith("\$GPRMC") })
    }

    // ---------- P2-5 ----------

    @Test
    fun `formatAngle carries minutes at 60 into degrees`() {
        // 36.99999999 → 度=36、分位四舍五入后是 60.0000，必须进位成 37 度 00.0000。
        // 不进位会输出「3637 60.0000」这种非法 NMEA。
        val text = NmeaGenerator.formatLatitude(36.99999999)
        assertEquals("3700.0000", text)
    }

    @Test
    fun `formatAngle keeps normal values untouched`() {
        assertEquals("3640.0597", NmeaGenerator.formatLatitude(36.667662))
    }

    @Test
    fun `rmc marks invalid when there are no satellites`() {
        val messages = NmeaGenerator.messages(
            latitude = 36.667662,
            longitude = 117.027707,
            altitudeMeters = 50.0,
            satellites = 0,
            hdop = 1.0,
            signalQuality = 0,
            speedMps = 0.0,
            bearingDeg = 0.0,
            timeMillis = 1_764_000_000_000L,
            sats = emptyList(),
        )
        val rmc = messages.first { it.startsWith("\$GPRMC") }
        assertTrue(rmc.contains(",V,"), "无卫星时状态位必须是 V：$rmc")
    }

    @Test
    fun `rmc marks valid when satellites are present`() {
        val messages = NmeaGenerator.messages(
            latitude = 36.667662,
            longitude = 117.027707,
            altitudeMeters = 50.0,
            satellites = 9,
            hdop = 1.0,
            signalQuality = 2,
            speedMps = 4.0,
            bearingDeg = 45.0,
            timeMillis = 1_764_000_000_000L,
            sats = GnssSynthesis.satellites(9, 2, 45.0, 0.0),
        )
        val rmc = messages.first { it.startsWith("\$GPRMC") }
        assertTrue(rmc.contains(",A,"), "有卫星时状态位必须是 A：$rmc")
    }
}
