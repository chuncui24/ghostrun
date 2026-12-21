package com.ghostrun.core.env

import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.sim.PacingMode
import com.ghostrun.core.sim.SimulationConfig
import com.ghostrun.core.sim.SimulationPrecheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EnvPlaybackTest {

    private val baseLat = 36.667662
    private val baseLng = 117.027707

    private fun point(metersNorth: Double, env: EnvAnchor? = null): TrackPoint =
        TrackPoint(baseLat + metersNorth / 111_195.0, baseLng, 0.0, env)

    private fun wifi(bssid: String, rssi: Int, ssid: String = "ap-$bssid") =
        EnvWifiAp(ssid = ssid, bssid = bssid, frequency = 2437, rssi = rssi)

    private fun lte(cid: Long, dbm: Int, registered: Boolean = true) =
        EnvCell(
            type = "LTE",
            registered = registered,
            dbm = dbm,
            mcc = 460,
            mnc = 0,
            cid = cid,
            lac = 123,
            pci = 88,
            arfcn = 1650,
        )

    @Test
    fun `normalized keeps top 10 wifi and serving plus 2 neighbors`() {
        val wifis = (1..12).map { wifi("AA:BB:CC:00:00:%02X".format(it), -90 + it) } +
            EnvWifiAp(ssid = "hidden", bssid = "  ", rssi = -10)
        val cells = listOf(
            lte(1, -100, registered = true),
            lte(2, -85, registered = true),
            lte(3, -70, registered = false),
            lte(4, -90, registered = false),
            lte(5, -95, registered = false),
        )
        val normalized = EnvAnchor(wifis = wifis, cells = cells).normalized()
        assertEquals(10, normalized.wifis.size)
        assertTrue(normalized.wifis.zipWithNext().all { (a, b) -> a.rssi >= b.rssi })
        assertEquals(3, normalized.cells.size)
        assertEquals(2L, normalized.cells.first().cid)
        assertTrue(normalized.cells.first().registered)
        assertEquals(setOf(3L, 4L), normalized.cells.drop(1).map { it.cid }.toSet())
    }

    @Test
    fun `anchor wire and track json round trip and strip`() {
        val anchor = EnvAnchor(
            capturedAtMillis = 1234L,
            wifis = listOf(wifi("AA:BB:CC:DD:EE:01", -55, "Home")),
            cells = listOf(lte(1001, -88)),
        )
        val track = Track(
            id = "t1",
            name = "路线",
            points = listOf(
                point(0.0, anchor),
                point(100.0),
                point(200.0, anchor),
            ),
            loop = false,
        )
        val decoded = TrackJsonCodec.decode(TrackJsonCodec.encode(track))
        assertEquals(2, decoded.envAnchorCount())
        assertEquals("AA:BB:CC:DD:EE:01", decoded.points[0].env?.wifis?.first()?.bssid)
        assertEquals(1001L, decoded.points[2].env?.cells?.first()?.cid)
        assertNull(decoded.points[1].env)

        val stripped = TrackJsonCodec.decode(TrackJsonCodec.encode(track, stripEnvAnchors = true))
        assertEquals(0, stripped.envAnchorCount())
        assertTrue(stripped.points.all { it.env == null })
        assertFalse(TrackJsonCodec.encode(track, stripEnvAnchors = true).contains("bssid"))

        val lib = TrackLibrary(tracks = listOf(track), activeTrackId = "t1")
        val decodedLib = TrackJsonCodec.decodeLibrary(TrackJsonCodec.encodeLibrary(lib, stripEnvAnchors = true))
        assertEquals(0, decodedLib.tracks.first().envAnchorCount())

        val wire = EnvWire(
            mode = EnvSpoofMode.PLAYBACK,
            updatedAtMs = 99L,
            wifis = anchor.wifis,
            cells = anchor.cells,
        )
        val decodedWire = EnvWire.decode(wire.encode())
        assertNotNull(decodedWire)
        assertEquals(EnvSpoofMode.PLAYBACK, decodedWire.mode)
        assertEquals(99L, decodedWire.updatedAtMs)
        assertEquals(anchor.wifis, decodedWire.wifis)
        assertEquals(anchor.cells, decodedWire.cells)
        assertEquals(EnvSpoofMode.BLIND, EnvWire.decode(EnvWire.blind().encode())?.mode)
    }

    @Test
    fun `route without anchors resolves to null and precheck warns in playback mode`() {
        val track = Track(
            id = "empty-env",
            name = "空锚点",
            points = listOf(point(0.0), point(100.0), point(200.0)),
            loop = false,
        )
        assertNull(EnvPlayback.resolve(track, 50.0))
        assertFalse(EnvPlayback.hasAnchors(track))
        assertEquals(0, EnvPlayback.anchorCount(track))

        val cfg = SimulationConfig(
            pacingMode = PacingMode.CADENCE,
            baseCadenceSpm = 172.0,
            strideMeters = 0.85,
            maxSpeedMps = 5.0,
        )
        val report = SimulationPrecheck.inspect(track, cfg, EnvSpoofMode.PLAYBACK)
        assertTrue(report.issues.any { it.title == "暂无实采环境锚点" })
        val blindReport = SimulationPrecheck.inspect(track, cfg, EnvSpoofMode.BLIND)
        assertFalse(blindReport.issues.any { it.title == "暂无实采环境锚点" })
    }

    @Test
    fun `between anchors shares interpolate and exclusive fade in and out`() {
        val a = EnvAnchor(
            capturedAtMillis = 1L,
            wifis = listOf(wifi("AA:AA:AA:AA:AA:01", -60), wifi("AA:AA:AA:AA:AA:02", -55)),
            cells = listOf(lte(100, -85), lte(101, -80, registered = false)),
        )
        val b = EnvAnchor(
            capturedAtMillis = 2L,
            wifis = listOf(wifi("AA:AA:AA:AA:AA:01", -70), wifi("BB:BB:BB:BB:BB:01", -55)),
            cells = listOf(lte(100, -95)),
        )
        val track = Track(
            id = "env",
            name = "带锚点",
            points = listOf(point(0.0, a), point(100.0), point(200.0, b)),
            loop = false,
        )
        val total = track.lengthMeters()
        assertTrue(total in 195.0..205.0, "total=$total")

        // 起点：A 独有的 AP / 邻区仍在
        val atStart = EnvPlayback.resolve(track, 0.0, jitterSeed = 7L)!!
        assertEquals(setOf("AA:AA:AA:AA:AA:01", "AA:AA:AA:AA:AA:02"), atStart.wifis.map { it.bssid }.toSet())
        assertEquals(setOf(100L, 101L), atStart.cells.map { it.cid }.toSet())

        // 中点：共有 AP 线性插值（-60 → -70 ≈ -65 ± 扰动）；A 独有 AP 已衰减到阈值以下
        val middle = EnvPlayback.resolve(track, 100.0, jitterSeed = 7L)!!
        val shared = middle.wifis.first { it.bssid == "AA:AA:AA:AA:AA:01" }
        assertTrue(shared.rssi in -67..-63, "rssi=${shared.rssi}")
        assertFalse(middle.wifis.any { it.bssid == "AA:AA:AA:AA:AA:02" })
        assertFalse(middle.wifis.any { it.bssid == "BB:BB:BB:BB:BB:01" })
        val sharedCell = middle.cells.first { it.cid == 100L }
        assertTrue(sharedCell.dbm in -92..-88, "dbm=${sharedCell.dbm}")
        assertFalse(middle.cells.any { it.cid == 101L })

        // 靠近 B（距 A 20 m）：A 独有 AP 仍可见且被衰减；B 独有 AP 尚未淡入
        val nearA = EnvPlayback.resolve(track, 20.0, jitterSeed = 7L)!!
        val exclusiveA = nearA.wifis.firstOrNull { it.bssid == "AA:AA:AA:AA:AA:02" }
        assertNotNull(exclusiveA)
        assertTrue(exclusiveA.rssi in -68..-64, "rssi=${exclusiveA.rssi}")
        assertFalse(nearA.wifis.any { it.bssid == "BB:BB:BB:BB:BB:01" })

        // 靠近 B（距 A 180 m）：B 独有 AP 反向渐入
        val nearB = EnvPlayback.resolve(track, 180.0, jitterSeed = 7L)!!
        val exclusiveB = nearB.wifis.firstOrNull { it.bssid == "BB:BB:BB:BB:BB:01" }
        assertNotNull(exclusiveB)
        assertTrue(exclusiveB.rssi in -68..-64, "rssi=${exclusiveB.rssi}")
    }

    @Test
    fun `loop route wraps around and single anchor fades with distance`() {
        val anchor = EnvAnchor(
            capturedAtMillis = 1L,
            wifis = listOf(wifi("CC:CC:CC:CC:CC:01", -50)),
            cells = listOf(lte(500, -80)),
        )
        val loopTrack = Track(
            id = "loop",
            name = "环线",
            // 100 m 正方形闭环：0,100,200,300 米处各一点，仅出发点有锚点
            points = listOf(
                point(0.0, anchor),
                TrackPoint(baseLat, baseLng + 100.0 / (111_195.0 * 0.8)),
                point(100.0),
                TrackPoint(baseLat, baseLng),
            ),
            loop = true,
        )
        val total = loopTrack.lengthMeters()
        assertTrue(total > 300.0)
        // 闭环末尾靠近下一圈起点，仍能回放（wrap 段）
        val wrap = EnvPlayback.resolve(loopTrack, total - 10.0, jitterSeed = 3L)!!
        assertNotNull(wrap.wifis.firstOrNull { it.bssid == "CC:CC:CC:CC:CC:01" })
        // 跑出很远（距锚点 180 m 以上）信号低于阈值自然消失
        val far = EnvPlayback.resolve(loopTrack, 250.0, jitterSeed = 3L)!!
        assertTrue(far.wifis.isEmpty())
        assertTrue(far.cells.isEmpty())
    }

    @Test
    fun `jitter is bounded and non periodic`() {
        val samples = (0 until 20).map { i ->
            EnvPlayback.jitter("AA:BB:CC:DD:EE:01", distance = i * 7.0, seed = 42L)
        }
        assertTrue(samples.all { it in -EnvPlayback.JITTER_DB..EnvPlayback.JITTER_DB })
        assertTrue(samples.distinct().size > 10)
        // 同距离段与同 key 稳定
        assertEquals(
            EnvPlayback.jitter("AA:BB:CC:DD:EE:01", 12.0, 42L),
            EnvPlayback.jitter("AA:BB:CC:DD:EE:01", 12.1, 42L),
        )
    }

    @Test
    fun `sampling policy captures first point and throttles by distance or time`() {
        assertTrue(EnvSamplingPolicy.shouldCapture(null, null))
        assertFalse(EnvSamplingPolicy.shouldCapture(50.0, 10_000L))
        assertTrue(EnvSamplingPolicy.shouldCapture(100.0, 10_000L))
        assertTrue(EnvSamplingPolicy.shouldCapture(20.0, 30_000L))
    }

    @Test
    fun `anchor transfer keeps anchors near rebuilt points`() {
        val anchor = EnvAnchor(wifis = listOf(wifi("DD:DD:DD:DD:DD:01", -60)))
        val source = listOf(point(0.0, anchor), point(100.0), point(200.0))
        val rebuilt = listOf(point(2.0), point(102.0), point(202.0))
        val transferred = EnvAnchorTransfer.transferAnchors(source, rebuilt)
        assertEquals(1, transferred.count { it.env != null })
        assertEquals(2.0 / 111_195.0 + baseLat, transferred[0].lat, 1e-9)
        assertFalse(EnvAnchorTransfer.transferAnchors(source, listOf(point(500.0))).any { it.env != null })
    }

    @Test
    fun `library strip removes anchors from every track`() {
        val anchor = EnvAnchor(wifis = listOf(wifi("EE:EE:EE:EE:EE:01", -60)))
        val lib = com.ghostrun.core.route.TrackLibrary(
            tracks = listOf(
                Track(id = "a", name = "A", points = listOf(point(0.0, anchor), point(100.0))),
                Track(id = "b", name = "B", points = listOf(point(0.0, anchor), point(100.0))),
            ),
        )
        val stripped = lib.stripEnvAnchors()
        assertEquals(2, stripped.tracks.size)
        assertTrue(stripped.tracks.all { it.envAnchorCount() == 0 })
    }
}