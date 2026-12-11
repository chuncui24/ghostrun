package com.ghostrun.editor.server

import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.io.TrackJsonCodec
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 桌面端 GPX / TCX 导入端点（issue #72）。
 *
 * 覆盖：GPX / TCX 正常导入、WGS-84 落盘 + GCJ-02 返回、格式错误、不可用轨迹拒绝。
 */
class EditorApiHandlerTest {

    private lateinit var dataDir: File

    @BeforeTest
    fun setUp() {
        dataDir = Files.createTempDirectory("ghostrun-editor-import-").toFile()
    }

    @AfterTest
    fun tearDown() {
        dataDir.deleteRecursively()
    }

    private fun import(fileName: String, content: String): ApiResponse {
        val body = JSONObject()
            .put("fileName", fileName)
            .put("content", content)
            .toString()
        return EditorApiHandler(dataDir).handle("POST", "import", body)
    }

    @Test
    fun `imports gpx and stores wgs84 while returning gcj02`() {
        val gpx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1" creator="GhostRun-Test" xmlns="http://www.topografix.com/GPX/1/1">
              <trk>
                <name>晨跑</name>
                <trkseg>
                  <trkpt lat="36.667662" lon="117.027707"><ele>55.0</ele></trkpt>
                  <trkpt lat="36.668000" lon="117.028100"><ele>56.0</ele></trkpt>
                  <trkpt lat="36.667662" lon="117.027707"><ele>55.0</ele></trkpt>
                </trkseg>
              </trk>
            </gpx>
        """.trimIndent()

        val res = import("晨跑.gpx", gpx)
        assertEquals(201, res.status)

        val json = JSONObject(res.body)
        val id = json.getString("id")
        assertEquals("晨跑", json.getString("name"))
        assertEquals(3, json.getJSONArray("points").length())
        assertTrue(json.getBoolean("loop"), "首尾重合应推断为闭环")

        // 落盘是 WGS-84：原始坐标不能变。
        val saved = TrackJsonCodec.decodeFile(File(dataDir, "tracks/$id.json"))
        assertEquals(36.667662, saved.points[0].lat, 1e-9)
        assertEquals(117.027707, saved.points[0].lng, 1e-9)
        assertEquals(55.0, saved.points[0].alt, 1e-9)

        // 回给前端的是 GCJ-02，供高德地图直接显示。
        val apiPoint = json.getJSONArray("points").getJSONObject(0)
        val expected = CoordTransform.wgs84ToGcj02(GeoPoint(36.667662, 117.027707, 55.0))
        assertEquals(expected.lat, apiPoint.getDouble("lat"), 1e-9)
        assertEquals(expected.lng, apiPoint.getDouble("lng"), 1e-9)
    }

    @Test
    fun `imports tcx with fallback name from file name`() {
        val tcx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">
              <Activities>
                <Activity Sport="Running">
                  <Lap>
                    <Track>
                      <Trackpoint>
                        <Time>2026-12-08T10:00:00Z</Time>
                        <Position><LatitudeDegrees>36.667662</LatitudeDegrees><LongitudeDegrees>117.027707</LongitudeDegrees></Position>
                        <AltitudeMeters>55.0</AltitudeMeters>
                      </Trackpoint>
                      <Trackpoint>
                        <Time>2026-12-08T10:00:05Z</Time>
                        <Position><LatitudeDegrees>36.668000</LatitudeDegrees><LongitudeDegrees>117.028100</LongitudeDegrees></Position>
                        <AltitudeMeters>56.0</AltitudeMeters>
                      </Trackpoint>
                    </Track>
                  </Lap>
                </Activity>
              </Activities>
            </TrainingCenterDatabase>
        """.trimIndent()

        val res = import("晚间骑行.tcx", tcx)
        assertEquals(201, res.status)

        val json = JSONObject(res.body)
        val id = json.getString("id")
        assertEquals("晚间骑行", json.getString("name"))
        assertEquals(2, json.getJSONArray("points").length())
        assertFalse(json.getBoolean("loop"), "两点不重合应按开环处理")

        val saved = TrackJsonCodec.decodeFile(File(dataDir, "tracks/$id.json"))
        assertEquals(2, saved.points.size)
        assertEquals(36.668000, saved.points[1].lat, 1e-9)
    }

    @Test
    fun `rejects unsupported format with readable message`() {
        val res = import("notes.txt", "这不是轨迹文件")
        assertEquals(400, res.status)
        assertTrue(res.body.contains("无法识别格式"), res.body)
        assertFalse(File(dataDir, "tracks").listFiles().orEmpty().any { it.extension == "json" })
    }

    @Test
    fun `rejects single point track as unusable`() {
        val gpx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
              <trk><trkseg><trkpt lat="36.667662" lon="117.027707"/></trkseg></trk>
            </gpx>
        """.trimIndent()

        val res = import("单点.gpx", gpx)
        assertEquals(400, res.status)
        assertTrue(res.body.contains("有效点不足 2 个"), res.body)
        assertFalse(File(dataDir, "tracks").listFiles().orEmpty().any { it.extension == "json" })
    }

    @Test
    fun `rejects malformed xml`() {
        val res = import("坏文件.gpx", "<gpx><trk><trkseg><trkpt lat=\"36.0\" lon=\"117.0\">")
        assertEquals(400, res.status)
        assertTrue(res.body.contains("XML 解析失败"), res.body)
    }

    @Test
    fun `amap config reports configured flags without leaking secrets`() {
        val handler = EditorApiHandler(
            dataDir = dataDir,
            amapResolver = { com.ghostrun.editor.map.AmapWebConfig.resolve(dataDir, dataDir) },
        )

        val initialRes = handler.handle("GET", "amap-config", "")
        assertEquals(200, initialRes.status)
        val initialJson = JSONObject(initialRes.body)
        assertFalse(initialJson.getBoolean("keyConfigured"))
        assertFalse(initialJson.getBoolean("securityConfigured"))
        assertEquals("", initialJson.getString("keySuffix"))

        val fakeKey = "0123456789abcdef0123456789abaf99"
        val fakeSec = "fedcba9876543210fedcba9876541234"
        val putBody = JSONObject()
            .put("key", fakeKey)
            .put("securityCode", fakeSec)
            .toString()
        val putRes = handler.handle("PUT", "amap-config", putBody)
        assertEquals(200, putRes.status)

        val afterRes = handler.handle("GET", "amap-config", "")
        assertEquals(200, afterRes.status)
        val afterJson = JSONObject(afterRes.body)
        assertTrue(afterJson.getBoolean("keyConfigured"))
        assertTrue(afterJson.getBoolean("securityConfigured"))
        assertEquals("af99", afterJson.getString("keySuffix"))
        assertFalse(afterRes.body.contains(fakeKey))
        assertFalse(afterRes.body.contains(fakeSec))
        assertFalse(afterRes.body.contains("1234"))
    }
}
