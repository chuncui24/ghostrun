package com.ghostrun.core.sim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SimStateProtocolTest {

    @Test
    fun `round trip keeps every field`() {
        val snapshot = SimStateSnapshot(
            steps = 1234L,
            cadenceSpm = 171.5,
            speedMps = 2.86,
            running = true,
            paused = false,
            heartRateBpm = 152,
            heartRateStrategy = "SMART_PROTECT",
            heartRateProfile = "HARD",
            satellites = 11,
            signalQuality = 3,
            latBits = java.lang.Double.doubleToRawLongBits(39.118723),
            lngBits = java.lang.Double.doubleToRawLongBits(117.027707),
            altitudeMeters = 55.5,
            bearingDeg = 123.4,
            hdop = 1.1,
            accuracyMeters = 4.2,
            fixed = true,
        )
        val decoded = SimStateProtocol.decode(SimStateProtocol.encode(snapshot))
        assertEquals(snapshot, decoded)
        assertEquals(39.118723, decoded!!.lat, 1e-9)
        assertEquals(117.027707, decoded.lng, 1e-9)
    }

    @Test
    fun `legacy seven field string still decodes`() {
        val legacy = "1000,172.0,2.8,1,150,SMART_PROTECT,STANDARD"
        val decoded = SimStateProtocol.decode(legacy)
        assertEquals(1000L, decoded!!.steps)
        assertEquals(172.0, decoded.cadenceSpm, 1e-6)
        assertTrue(decoded.running)
        assertEquals(0, decoded.satellites)
        assertEquals(0.0, decoded.lat, 1e-9)
        assertTrue(!decoded.fixed)
    }

    @Test
    fun `garbage returns null instead of defaults`() {
        assertNull(SimStateProtocol.decode(null))
        assertNull(SimStateProtocol.decode(""))
        assertNull(SimStateProtocol.decode("1,2,3"))
        assertNull(SimStateProtocol.decode("abc,def,ghi,1,2,3,4"))
    }

    @Test
    fun `encoding keeps legacy prefix layout`() {
        val encoded = SimStateProtocol.encode(SimStateSnapshot(steps = 7, cadenceSpm = 170.0, speedMps = 2.5, running = true))
        val parts = encoded.split(',')
        assertEquals("7", parts[0])
        assertEquals("170.0000", parts[1])
        assertEquals("2.5000", parts[2])
        assertEquals("1", parts[3])
        assertEquals(18, parts.size, "旧版 7 字段前缀 + 扩展字段（含 updatedAtMs）")
    }

    @Test
    fun `non-finite floating fields are rejected or sanitized`() {
        assertNull(SimStateProtocol.decode("10,NaN,2.5,1,150,SMART_PROTECT,STANDARD"))
        assertNull(SimStateProtocol.decode("10,170.0,Infinity,1,150,SMART_PROTECT,STANDARD"))

        val badOptional = "10,170.0,2.5,1,150,SMART_PROTECT,STANDARD,0,8,2,0,0,NaN,Infinity,-Infinity,NaN,1,100"
        val decoded = SimStateProtocol.decode(badOptional)!!
        assertEquals(0.0, decoded.altitudeMeters, 1e-9)
        assertEquals(0.0, decoded.bearingDeg, 1e-9)
        assertEquals(0.0, decoded.hdop, 1e-9)
        assertEquals(0.0, decoded.accuracyMeters, 1e-9)
        assertTrue(SimStateProtocol.REMOTE_PREFS_GROUP.isNotBlank())
        assertTrue(SimStateProtocol.REMOTE_STATE_KEY.isNotBlank())
    }
}
