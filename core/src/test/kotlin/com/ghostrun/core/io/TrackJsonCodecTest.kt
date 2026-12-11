package com.ghostrun.core.io

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import java.io.File
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackJsonCodecTest {

    private fun sampleTrack() = Track(
        id = "t-test",
        name = "测试路线",
        points = listOf(
            TrackPoint(36.667662, 117.027707, 55.0),
            TrackPoint(36.668000, 117.028100, 56.0),
            TrackPoint(36.668400, 117.028500, 55.5),
        ),
        loop = true,
        createdAt = 1_700_000_000_000L,
    )

    // ---------- round trip ----------

    @Test
    fun `encode decode round trip preserves points`() {
        val original = sampleTrack()
        val decoded = TrackJsonCodec.decode(TrackJsonCodec.encode(original))

        assertEquals(original.points.size, decoded.points.size)
        for (i in original.points.indices) {
            assertEquals(original.points[i].lat, decoded.points[i].lat, 1e-9)
            assertEquals(original.points[i].lng, decoded.points[i].lng, 1e-9)
            assertEquals(original.points[i].alt, decoded.points[i].alt, 1e-9)
        }
    }

    @Test
    fun `round trip preserves metadata`() {
        val original = sampleTrack()
        val decoded = TrackJsonCodec.decode(TrackJsonCodec.encode(original))

        assertEquals(original.id, decoded.id)
        assertEquals(original.name, decoded.name)
        assertEquals(original.loop, decoded.loop)
        assertEquals(original.createdAt, decoded.createdAt)
    }

    @Test
    fun `round trip preserves length`() {
        val original = sampleTrack()
        val decoded = TrackJsonCodec.decode(TrackJsonCodec.encode(original))
        assertEquals(original.lengthMeters(), decoded.lengthMeters(), 0.01)
    }

    @Test
    fun `encode produces parseable json with version`() {
        val json = TrackJsonCodec.encode(sampleTrack())
        assertTrue(json.contains("formatVersion"))
        assertTrue(json.contains("\"points\""))
        assertTrue(json.contains("wgsLat"))
        assertTrue(json.contains("wgsLng"))
    }

    // ---------- 别名兼容 ----------

    @Test
    fun `decodes latitude longitude alias`() {
        val json = """
            {"name":"a","points":[{"latitude":36.5,"longitude":117.5}]}
        """.trimIndent()
        val t = TrackJsonCodec.decode(json)
        assertEquals(1, t.points.size)
        assertEquals(36.5, t.points[0].lat, 1e-9)
        assertEquals(117.5, t.points[0].lng, 1e-9)
    }

    @Test
    fun `decodes lat lng alias`() {
        val json = """{"points":[{"lat":36.5,"lng":117.5}]}"""
        val t = TrackJsonCodec.decode(json)
        assertEquals(36.5, t.points[0].lat, 1e-9)
        assertEquals(117.5, t.points[0].lng, 1e-9)
    }

    @Test
    fun `decodes bd lat lng alias`() {
        val json = """{"points":[{"bdLat":36.5,"bdLng":117.5}]}"""
        val t = TrackJsonCodec.decode(json)
        assertEquals(36.5, t.points[0].lat, 1e-9)
    }

    @Test
    fun `decodes gps lat lng alias`() {
        val json = """{"points":[{"gpsLat":36.5,"gpsLng":117.5}]}"""
        val t = TrackJsonCodec.decode(json)
        assertEquals(117.5, t.points[0].lng, 1e-9)
    }

    @Test
    fun `missing name gets default`() {
        val t = TrackJsonCodec.decode("""{"points":[{"lat":36.0,"lng":117.0}]}""")
        assertEquals("未命名路线", t.name)
    }

    @Test
    fun `missing id gets generated`() {
        val t = TrackJsonCodec.decode("""{"points":[{"lat":36.0,"lng":117.0}]}""")
        assertTrue(t.id.isNotBlank())
    }

    @Test
    fun `null id and name use defaults instead of literal null`() {
        val t = TrackJsonCodec.decode(
            """{"id":null,"name":null,"points":[{"lat":36.0,"lng":117.0}]}"""
        )
        assertTrue(t.id.isNotBlank())
        assertFalse(t.id == "null")
        assertEquals("未命名路线", t.name)
    }

    @Test
    fun `encode uses two space pretty print`() {
        val json = TrackJsonCodec.encode(sampleTrack())
        assertTrue(json.contains("\n  \""))
        assertTrue(json.trimEnd().endsWith("}"))
    }

    @Test
    fun `null active track id round trips as null`() {
        val json = TrackJsonCodec.encodeLibrary(TrackLibrary())
        val root = JSONObject(json)
        assertTrue(root.isNull("activeTrackId"))
        assertNull(TrackJsonCodec.decodeLibrary(json).activeTrackId)
    }

    @Test
    fun `loop defaults to true`() {
        val t = TrackJsonCodec.decode("""{"points":[{"lat":36.0,"lng":117.0}]}""")
        assertTrue(t.loop)
    }

    // ---------- 需求 1：非法坐标防线 ----------

    @Test
    fun `rejects origin point`() {
        // (0,0) 是录制 bug 的典型产物
        assertFalse(TrackJsonCodec.isValidCoordinate(0.0, 0.0))
    }

    @Test
    fun `accepts real coordinates`() {
        assertTrue(TrackJsonCodec.isValidCoordinate(36.667662, 117.027707))
        assertTrue(TrackJsonCodec.isValidCoordinate(-33.8688, 151.2093))
        assertTrue(TrackJsonCodec.isValidCoordinate(0.5, 0.5))
    }

    @Test
    fun `rejects out of range latitude`() {
        assertFalse(TrackJsonCodec.isValidCoordinate(91.0, 117.0))
        assertFalse(TrackJsonCodec.isValidCoordinate(-91.0, 117.0))
    }

    @Test
    fun `rejects out of range longitude`() {
        assertFalse(TrackJsonCodec.isValidCoordinate(36.0, 181.0))
        assertFalse(TrackJsonCodec.isValidCoordinate(36.0, -181.0))
    }

    @Test
    fun `rejects nan`() {
        assertFalse(TrackJsonCodec.isValidCoordinate(Double.NaN, 117.0))
        assertFalse(TrackJsonCodec.isValidCoordinate(36.0, Double.NaN))
    }

    @Test
    fun `decoding drops invalid points`() {
        val json = """
            {"points":[
              {"lat":36.0,"lng":117.0},
              {"lat":0.0,"lng":0.0},
              {"lat":36.001,"lng":117.001}
            ]}
        """.trimIndent()
        val t = TrackJsonCodec.decode(json)
        assertEquals(2, t.points.size, "origin point must be dropped")
        assertEquals(36.0, t.points[0].lat, 1e-9)
        assertEquals(36.001, t.points[1].lat, 1e-9)
    }

    @Test
    fun `decoding drops points missing coordinates`() {
        val json = """
            {"points":[
              {"lat":36.0,"lng":117.0},
              {"foo":1},
              {"lat":36.001,"lng":117.001}
            ]}
        """.trimIndent()
        val t = TrackJsonCodec.decode(json)
        assertEquals(2, t.points.size)
    }

    @Test
    fun `decoding drops points with only one coordinate`() {
        val json = """{"points":[{"lat":36.0},{"lng":117.0}]}"""
        val t = TrackJsonCodec.decode(json)
        assertEquals(0, t.points.size)
    }

    // ---------- 文件 IO ----------

    @Test
    fun `encode and decode file round trip`() {
        val tmp = File.createTempFile("track-test", ".json")
        tmp.deleteOnExit()
        try {
            val original = sampleTrack()
            TrackJsonCodec.encodeToFile(original, tmp)
            assertTrue(tmp.exists())
            assertTrue(tmp.length() > 0)

            val decoded = TrackJsonCodec.decodeFile(tmp)
            assertEquals(original.points.size, decoded.points.size)
            assertEquals(original.name, decoded.name)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `encode creates parent directories`() {
        val tmpDir = File.createTempFile("track-dir", "")
        tmpDir.delete()
        val nested = File(tmpDir, "sub/dir/route.json")
        try {
            TrackJsonCodec.encodeToFile(sampleTrack(), nested)
            assertTrue(nested.exists())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    // ---------- 原子写盘 ----------

    @Test
    fun `encodeToFile leaves no temp file behind`() {
        val dir = File.createTempFile("track-atomic", "").apply { delete(); mkdirs() }
        try {
            val target = File(dir, "route.json")
            TrackJsonCodec.encodeToFile(sampleTrack(), target)

            assertTrue(target.exists(), "目标文件应存在")
            // 写成功后临时文件必须已被改名消费掉，不能残留在目录里。
            val leftovers = dir.listFiles()?.filter { it.name != "route.json" }.orEmpty()
            assertTrue(leftovers.isEmpty(), "残留临时文件：${leftovers.map { it.name }}")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `encodeToFile overwrites existing file completely`() {
        val dir = File.createTempFile("track-atomic", "").apply { delete(); mkdirs() }
        try {
            val target = File(dir, "route.json")
            // 先写一个大文件，再写一个小文件：覆盖写不能留下旧内容的尾巴。
            val big = sampleTrack().copy(
                points = (0 until 500).map { TrackPoint(36.0 + it * 1e-5, 117.0 + it * 1e-5, 50.0) },
            )
            TrackJsonCodec.encodeToFile(big, target)
            val bigLen = target.length()

            TrackJsonCodec.encodeToFile(sampleTrack(), target)
            val smallLen = target.length()

            assertTrue(smallLen < bigLen, "覆盖写后文件应变短（$bigLen → $smallLen）")
            // 关键：内容必须仍是完整可解析的 JSON，而不是「旧内容 + 新内容」的拼接。
            val decoded = TrackJsonCodec.decodeFile(target)
            assertEquals(sampleTrack().points.size, decoded.points.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `encodeToFile failure does not corrupt existing file`() {
        val dir = File.createTempFile("track-atomic", "").apply { delete(); mkdirs() }
        try {
            val target = File(dir, "route.json")
            TrackJsonCodec.encodeToFile(sampleTrack(), target)
            val goodContent = target.readText(Charsets.UTF_8)

            // 目标路径被一个目录占住 → move 必然失败，抛异常。
            val blocked = File(dir, "blocked.json").apply { mkdirs() }
            runCatching { TrackJsonCodec.encodeToFile(sampleTrack(), blocked) }
                .onSuccess { throw AssertionError("目标被目录占用时应抛异常") }

            // 失败不能波及已写好的文件。
            assertEquals(goodContent, target.readText(Charsets.UTF_8))
        } finally {
            dir.deleteRecursively()
        }
    }

    // ---------- BOM 容错 ----------

    @Test
    fun `decode tolerates UTF-8 BOM`() {
        // Windows 记事本存过的文件会带 BOM，JSONObject 不认，直接解析会抛。
        val json = TrackJsonCodec.encode(sampleTrack())
        val withBom = "\uFEFF$json"

        val decoded = TrackJsonCodec.decode(withBom)
        assertEquals(sampleTrack().points.size, decoded.points.size)
        assertEquals(sampleTrack().name, decoded.name)
    }

    @Test
    fun `decodeLibrary tolerates UTF-8 BOM`() {
        val json = """{"tracks":[{"id":"a","name":"x","points":[{"lat":36.0,"lng":117.0}]}]}"""
        val lib = TrackJsonCodec.decodeLibrary("\uFEFF$json")
        assertEquals(1, lib.tracks.size)
    }

    @Test
    fun `decode rejects missing points array`() {
        runCatching { TrackJsonCodec.decode("""{"name":"x"}""") }
            .onSuccess { throw AssertionError("should reject missing points") }
    }

    @Test
    fun `decode rejects garbage`() {
        runCatching { TrackJsonCodec.decode("not json at all") }
            .onSuccess { throw AssertionError("should reject garbage") }
    }

    @Test
    fun `empty points array is valid`() {
        val t = TrackJsonCodec.decode("""{"points":[]}""")
        assertEquals(0, t.points.size)
        assertFalse(t.isUsable())
    }
}
