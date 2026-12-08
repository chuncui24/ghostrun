package com.ghostrun.core.io

import com.ghostrun.core.route.TrackProfile
import com.ghostrun.core.sim.PathJitterSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TrackImportTest {

    private val gpx = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="GhostRun-Test" xmlns="http://www.topografix.com/GPX/1/1">
          <trk>
            <name>导入的 GPX</name>
            <trkseg>
              <trkpt lat="36.667662" lon="117.027707"><ele>55.0</ele><time>2023-11-14T22:13:20Z</time></trkpt>
              <trkpt lat="36.668000" lon="117.028100"><ele>56.0</ele></trkpt>
              <trkpt lat="36.668400" lon="117.028500"><ele>55.5</ele></trkpt>
            </trkseg>
          </trk>
        </gpx>
    """.trimIndent()

    private val tcx = """
        <?xml version="1.0" encoding="UTF-8"?>
        <TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">
          <Activities><Activity Sport="Running"><Lap><Track>
            <Trackpoint>
              <Time>2023-11-14T22:13:20Z</Time>
              <Position><LatitudeDegrees>36.667662</LatitudeDegrees><LongitudeDegrees>117.027707</LongitudeDegrees></Position>
              <AltitudeMeters>55.0</AltitudeMeters>
            </Trackpoint>
            <Trackpoint>
              <Position><LatitudeDegrees>36.668</LatitudeDegrees><LongitudeDegrees>117.028</LongitudeDegrees></Position>
              <AltitudeMeters>56.0</AltitudeMeters>
            </Trackpoint>
          </Track></Lap></Activity></Activities>
        </TrainingCenterDatabase>
    """.trimIndent()

    // ---------- 格式判定 ----------

    @Test
    fun `sniffs gpx by content when file name is absent`() {
        val track = TrackImport.parse(gpx)
        assertEquals("导入的 GPX", track.name)
        assertEquals(3, track.points.size)
    }

    @Test
    fun `sniffs tcx by content when file name is absent`() {
        val track = TrackImport.parse(tcx)
        assertEquals(2, track.points.size)
    }

    @Test
    fun `uses extension before content sniffing`() {
        // 内容像 GPX，但文件名是 .tcx：按扩展名走 TCX，解析不到 Trackpoint → 空轨迹（不是异常）。
        val track = TrackImport.parse(gpx, fileName = "route.tcx")
        assertTrue(track.points.isEmpty())
    }

    @Test
    fun `file name fallback is used when document has no name`() {
        val body = """
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
              <trk><trkseg><trkpt lat="36.0" lon="117.0"/><trkpt lat="36.001" lon="117.001"/></trkseg></trk>
            </gpx>
        """.trimIndent()
        val track = TrackImport.parse(body, fileName = "晨跑.gpx")
        assertEquals("晨跑", track.name)
    }

    @Test
    fun `accepts utf8 bom exported by some devices`() {
        // 部分手机 / 运动健康 App 导出的 UTF-8 GPX 会带 BOM；嗅探已经处理了，
        // XML 解析前也必须剥掉，否则 SAX 会报 "Content is not allowed in prolog"。
        val track = TrackImport.parse("\uFEFF$gpx", fileName = "小米运动健康.gpx")
        assertEquals(3, track.points.size)
        assertEquals("导入的 GPX", track.name)
    }

    @Test
    fun `unknown format throws`() {
        val error = assertFailsWith<TrackImportException> {
            TrackImport.parse("""{"points":[]}""", fileName = "route.json")
        }
        assertEquals(TrackImportException.Reason.UNSUPPORTED_FORMAT, error.reason)
    }

    @Test
    fun `blank input throws`() {
        val error = assertFailsWith<TrackImportException> { TrackImport.parse("   \n\t ") }
        assertEquals(TrackImportException.Reason.EMPTY_INPUT, error.reason)
    }

    // ---------- 边界：大文件 / 空轨迹 / 单点 ----------

    @Test
    fun `oversized text is rejected`() {
        val oversized = " ".repeat(TrackImport.MAX_IMPORT_BYTES + 1)
        val error = assertFailsWith<TrackImportException> { TrackImport.parse(oversized) }
        assertEquals(TrackImportException.Reason.FILE_TOO_LARGE, error.reason)
    }

    @Test
    fun `oversized byte array is rejected`() {
        val oversized = ByteArray(TrackImport.MAX_IMPORT_BYTES + 1)
        val error = assertFailsWith<TrackImportException> { TrackImport.parse(oversized) }
        assertEquals(TrackImportException.Reason.FILE_TOO_LARGE, error.reason)
    }

    @Test
    fun `empty gpx returns unusable track instead of fallback coordinates`() {
        val body = """<gpx version="1.1"><trk><trkseg></trkseg></trk></gpx>"""
        val track = TrackImport.parse(body, fileName = "empty.gpx")
        assertTrue(track.points.isEmpty())
        assertFalse(track.isUsable())
        // AGENTS §3.3：绝不注入默认坐标
        assertTrue(track.points.none { it.lat == 36.667662 && it.lng == 117.027707 })
    }

    @Test
    fun `single point is returned but unusable`() {
        val body = """<gpx version="1.1"><trk><trkseg><trkpt lat="36.0" lon="117.0"/></trkseg></trk></gpx>"""
        val track = TrackImport.parse(body, fileName = "one.gpx")
        assertEquals(1, track.points.size)
        assertFalse(track.isUsable())
    }

    @Test
    fun `malformed xml throws instead of returning empty track`() {
        val error = assertFailsWith<TrackImportException> {
            TrackImport.parse("""<gpx><trk><trkseg><trkpt lat="36.0" lon="117.0">""", fileName = "broken.gpx")
        }
        assertEquals(TrackImportException.Reason.MALFORMED_XML, error.reason)
    }

    // ---------- 往返：导入 → JSON → 解析 ----------

    @Test
    fun `import to json round trip keeps points and profile`() {
        val profile = TrackProfile(
            loopCount = 3,
            pathJitterMeters = 1.5,
            pathJitterSide = PathJitterSide.LEFT,
            altitudeJitterMeters = 0.8,
            gnssSatelliteJitterRatio = 0.2,
        )
        val imported = TrackImport.parse(gpx).copy(profile = profile)
        val decoded = TrackJsonCodec.decode(TrackJsonCodec.encode(imported))

        assertEquals(imported.points.size, decoded.points.size)
        for (i in imported.points.indices) {
            assertEquals(imported.points[i].lat, decoded.points[i].lat, 1e-12)
            assertEquals(imported.points[i].lng, decoded.points[i].lng, 1e-12)
            assertEquals(imported.points[i].alt, decoded.points[i].alt, 1e-12)
        }
        assertEquals(imported.id, decoded.id)
        assertEquals(imported.name, decoded.name)
        assertEquals(imported.loop, decoded.loop)
        assertEquals(imported.createdAt, decoded.createdAt)

        val decodedProfile = assertNotNull(decoded.profile)
        assertEquals(profile.loopCount, decodedProfile.loopCount)
        assertEquals(profile.pathJitterMeters, decodedProfile.pathJitterMeters)
        assertEquals(profile.pathJitterSide, decodedProfile.pathJitterSide)
        assertEquals(profile.altitudeJitterMeters, decodedProfile.altitudeJitterMeters)
        assertEquals(profile.gnssSatelliteJitterRatio, decodedProfile.gnssSatelliteJitterRatio)
    }

    @Test
    fun `imported coordinates stay exactly as written`() {
        val track = TrackImport.parse(gpx)
        assertEquals(36.667662, track.points[0].lat, 0.0)
        assertEquals(117.027707, track.points[0].lng, 0.0)
        assertEquals(36.668, track.points[1].lat, 0.0)
        assertEquals(117.0281, track.points[1].lng, 0.0)
    }
}
