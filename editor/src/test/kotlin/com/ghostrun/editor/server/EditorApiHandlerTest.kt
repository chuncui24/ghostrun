package com.ghostrun.editor.server

import com.ghostrun.core.env.EnvAnchor
import com.ghostrun.core.env.EnvWifiAp
import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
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
    fun `delete by id targets real file when sanitized names collide`() {
        // 复现备份恢复后的文件名冲突：id `a b` 与 `a_b` 经 sanitize 都成 a_b，
        // 恢复端把二者分别落成 a_b.json、a_b-2.json。删除 `a_b` 时必须删后者，
        // 不能因为约定名 a_b.json 存在就误删里面的 `a b`。
        val handler = EditorApiHandler(dataDir)
        val tracksDir = File(dataDir, "tracks").apply { mkdirs() }

        fun writeTrack(fileName: String, id: String) {
            val t = com.ghostrun.core.route.Track(
                id = id,
                name = id,
                points = listOf(
                    com.ghostrun.core.route.TrackPoint(36.6, 117.0),
                    com.ghostrun.core.route.TrackPoint(36.7, 117.1),
                ),
                loop = false,
            )
            TrackJsonCodec.encodeToFile(t, File(tracksDir, fileName))
        }

        writeTrack("a_b.json", "a b")
        writeTrack("a_b-2.json", "a_b")

        val res = handler.handle("DELETE", "tracks/a_b", "")
        assertEquals(200, res.status)

        // 真正被删的是 id 为 a_b 的那条（a_b-2.json），a b 必须还在。
        assertFalse(File(tracksDir, "a_b-2.json").exists(), "id=a_b 的文件应被删除")
        assertTrue(File(tracksDir, "a_b.json").exists(), "id=a b 的文件不应被误删")
        val survivor = TrackJsonCodec.decodeFile(File(tracksDir, "a_b.json"))
        assertEquals("a b", survivor.id)
    }

    @Test
    fun `load by id reads real file when sanitized names collide`() {
        // 同一冲突下，GET / PUT / export 也要定位到内容 id 匹配的文件，
        // 不能把 a_b-2.json 的内容读成 a_b.json 里的 `a b`。
        val handler = EditorApiHandler(dataDir)
        val tracksDir = File(dataDir, "tracks").apply { mkdirs() }

        fun writeTrack(fileName: String, id: String, name: String) {
            val t = com.ghostrun.core.route.Track(
                id = id,
                name = name,
                points = listOf(
                    com.ghostrun.core.route.TrackPoint(36.6, 117.0),
                    com.ghostrun.core.route.TrackPoint(36.7, 117.1),
                ),
                loop = false,
            )
            TrackJsonCodec.encodeToFile(t, File(tracksDir, fileName))
        }

        writeTrack("a_b.json", "a b", "带空格")
        writeTrack("a_b-2.json", "a_b", "下划线")

        val res = handler.handle("GET", "tracks/a_b", "")
        assertEquals(200, res.status)
        assertEquals("下划线", JSONObject(res.body).getString("name"))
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

    @Test
    fun `editor preserves env anchors on put and strips them on export`() {
        val tracksDir = File(dataDir, "tracks").apply { mkdirs() }
        val anchor = EnvAnchor(
            capturedAtMillis = 1_700_000_000_000L,
            wifis = listOf(EnvWifiAp("Home", "AA:BB:CC:DD:EE:01", 2412, -55)),
        )
        val track = Track(
            id = "env-track",
            name = "带锚点路线",
            points = listOf(
                TrackPoint(36.667662, 117.027707, 55.0, anchor),
                TrackPoint(36.668000, 117.028100, 56.0),
            ),
            loop = false,
        )
        TrackJsonCodec.encodeToFile(track, File(tracksDir, "env-track.json"))
        val handler = EditorApiHandler(dataDir)

        // GET 返回锚点标记与数量，供桌面端展示。
        val getRes = handler.handle("GET", "tracks/env-track", "")
        assertEquals(200, getRes.status)
        val getJson = JSONObject(getRes.body)
        assertEquals(1, getJson.getInt("envAnchorCount"))
        assertTrue(getJson.getJSONArray("points").getJSONObject(0).getBoolean("env"))

        // 网页端整包 PUT 不带 env 字段：服务端应把旧锚点迁回最近航点。
        val putRes = handler.handle("PUT", "tracks/env-track", getRes.body)
        assertEquals(200, putRes.status)
        val saved = TrackJsonCodec.decodeFile(File(tracksDir, "env-track.json"))
        assertEquals(1, saved.envAnchorCount())
        assertTrue(saved.points[0].env != null)

        // 默认导出保留锚点；?stripEnv=1 剥离。
        val exportFull = handler.handle("GET", "tracks/env-track/export", "")
        assertTrue(exportFull.body.contains("\"env\""))
        val exportStripped = handler.handle("GET", "tracks/env-track/export?stripEnv=1", "")
        assertFalse(exportStripped.body.contains("\"env\""))
        assertFalse(exportStripped.body.contains("AA:BB:CC:DD:EE:01"))
        val exportLibStripped = handler.handle("GET", "tracks/export?stripEnv=1", "")
        assertFalse(exportLibStripped.body.contains("AA:BB:CC:DD:EE:01"))
        val exportLibFull = handler.handle("GET", "tracks/export", "")
        assertTrue(exportLibFull.body.contains("AA:BB:CC:DD:EE:01"))
    }
}
