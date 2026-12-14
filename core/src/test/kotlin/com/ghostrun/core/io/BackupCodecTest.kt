package com.ghostrun.core.io

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.route.TrackProfile
import com.ghostrun.core.sim.PathJitterSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupCodecTest {

    private fun sampleTrack(id: String, name: String) = Track(
        id = id,
        name = name,
        points = listOf(
            TrackPoint(36.667662, 117.027707, 55.0),
            TrackPoint(36.668000, 117.028100, 56.0),
            TrackPoint(36.668400, 117.028500, 55.5),
        ),
        loop = true,
        createdAt = 1_700_000_000_000L,
    )

    private fun sampleBackup() = GhostRunBackup(
        appVersion = "0.6.10",
        createdAt = 1_765_000_000_000L,
        settings = BackupSettings(
            strings = mapOf(
                "pacing_mode" to "CADENCE",
                "ui_theme" to "MIUIX",
                "theme_palette_style" to "TonalSpot",
            ),
            ints = mapOf("loops" to 3, "theme_key_color" to -0x123456),
            longs = mapOf("frame_lat_bits" to 460_000_000_000_000_000L),
            floats = mapOf("speed" to 2.8f, "max_speed" to 5.0f),
            booleans = mapOf("hide_in_recents" to false, "monet_enabled" to true),
            stringSets = mapOf(
                "scope_preset_targets" to listOf("com.example.a", "com.example.b"),
                "scope_custom_targets" to emptyList(),
            ),
        ),
        library = TrackLibrary(
            tracks = listOf(sampleTrack("t-1", "路线一"), sampleTrack("t-2", "路线二")),
            activeTrackId = "t-2",
        ),
    )

    // ---------- round trip ----------

    @Test
    fun `round trip preserves every settings type`() {
        val decoded = BackupCodec.decode(BackupCodec.encode(sampleBackup()))

        assertEquals("0.6.10", decoded.appVersion)
        assertEquals(1_765_000_000_000L, decoded.createdAt)
        assertEquals(1, decoded.schema)

        assertEquals("CADENCE", decoded.settings.strings["pacing_mode"])
        assertEquals(3, decoded.settings.ints["loops"])
        // int 负值也要原样保留（主题色 ARGB 是有符号 Int）
        assertEquals(-0x123456, decoded.settings.ints["theme_key_color"])
        assertEquals(460_000_000_000_000_000L, decoded.settings.longs["frame_lat_bits"])
        assertEquals(2.8f, decoded.settings.floats["speed"])
        assertEquals(false, decoded.settings.booleans["hide_in_recents"])
        assertEquals(true, decoded.settings.booleans["monet_enabled"])
        assertEquals(
            listOf("com.example.a", "com.example.b"),
            decoded.settings.stringSets["scope_preset_targets"],
        )
    }

    @Test
    fun `round trip preserves track library`() {
        val decoded = BackupCodec.decode(BackupCodec.encode(sampleBackup()))

        assertEquals(2, decoded.library.tracks.size)
        assertEquals("t-2", decoded.library.activeTrackId)
        assertEquals("路线一", decoded.library.tracks[0].name)
        assertEquals(3, decoded.library.tracks[1].points.size)
        assertEquals(36.667662, decoded.library.tracks[0].points[0].lat, 1e-9)
    }

    @Test
    fun `round trip preserves track profile`() {
        val track = sampleTrack("t-profile", "带参数路线").copy(
            profile = TrackProfile(
                loopCount = 5,
                pathJitterMeters = 0.8,
                pathJitterSide = PathJitterSide.LEFT,
                altitudeJitterMeters = 0.3,
                gnssSatelliteJitterRatio = 0.2,
            ),
        )
        val backup = GhostRunBackup(
            library = TrackLibrary(listOf(track), track.id),
        )
        val decoded = BackupCodec.decode(BackupCodec.encode(backup))

        val profile = decoded.library.tracks.single().profile
        assertEquals(5, profile?.loopCount)
        assertEquals(0.8, profile?.pathJitterMeters ?: 0.0, 1e-9)
        assertEquals(PathJitterSide.LEFT, profile?.pathJitterSide)
    }

    @Test
    fun `empty backup stays empty through round trip`() {
        val decoded = BackupCodec.decode(BackupCodec.encode(GhostRunBackup()))
        assertTrue(decoded.isEmpty())
        assertTrue(decoded.library.tracks.isEmpty())
        assertEquals(0, decoded.settings.size)
    }

    // ---------- validation ----------

    @Test
    fun `decode rejects non GhostRun json`() {
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode("""{"hello":"world"}""")
        }
    }

    @Test
    fun `decode rejects other app tag`() {
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode("""{"app":"OtherApp","schema":1}""")
        }
    }

    @Test
    fun `decode rejects schema newer than current`() {
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode(
                """{"app":"GhostRun","schema":${GhostRunBackup.SCHEMA_VERSION + 1},"settings":{},"library":{}}""",
            )
        }
    }

    @Test
    fun `decode rejects broken json`() {
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode("{not json")
        }
    }

    @Test
    fun `decode tolerates missing settings and library`() {
        val decoded = BackupCodec.decode("""{"app":"GhostRun","schema":1}""")
        assertTrue(decoded.isEmpty())
        assertTrue(decoded.library.tracks.isEmpty())
    }

    @Test
    fun `decode skips a bad setting value without dropping the rest`() {
        // string 组里塞了一个数字：该键按 "" 读出（类型不对不抛错），其余键照常。
        val json = """
            {
              "app": "GhostRun",
              "schema": 1,
              "settings": {
                "string": { "good": "v", "bad": 123 },
                "int": { "loops": 2 }
              },
              "library": {}
            }
        """.trimIndent()
        val decoded = BackupCodec.decode(json)

        assertEquals("v", decoded.settings.strings["good"])
        assertEquals(2, decoded.settings.ints["loops"])
    }

    @Test
    fun `decode drops track entries that fail to parse`() {
        // 第二条路线没有 points：TrackJsonCodec 会跳过它，第一条必须保留。
        val json = """
            {
              "app": "GhostRun",
              "schema": 1,
              "library": {
                "version": 1,
                "tracks": [
                  {
                    "id": "ok",
                    "name": "有效",
                    "points": [{"wgsLat": 36.6, "wgsLng": 117.0, "alt": 0}]
                  },
                  { "id": "broken" }
                ]
              }
            }
        """.trimIndent()
        val decoded = BackupCodec.decode(json)

        assertEquals(1, decoded.library.tracks.size)
        assertEquals("ok", decoded.library.tracks.single().id)
    }

    // ---------- preview ----------

    @Test
    fun `preview counts tracks and settings`() {
        val preview = sampleBackup().toPreview()
        assertEquals(2, preview.trackCount)
        assertEquals(sampleBackup().settings.size, preview.settingCount)
        assertEquals("0.6.10", preview.appVersion)
        assertEquals(1_765_000_000_000L, preview.createdAt)
    }

    // ---------- 文件级行为（模拟 App 层白名单过滤后的内容） ----------

    @Test
    fun `encoded json is readable and tagged`() {
        val json = BackupCodec.encode(sampleBackup())
        assertTrue(json.contains("\"app\": \"GhostRun\""))
        assertTrue(json.contains("\"schema\": 1"))
        assertTrue(json.contains("\"library\""))
        assertFalse(json.contains("frame_lat_bits\", \"string\""))
    }

    // ---------- 导出/恢复前的可恢复性校验（报告第 7 项） ----------

    @Test
    fun `normal backup passes restore validation`() {
        val json = BackupCodec.encode(sampleBackup())
        val bytes = json.toByteArray(Charsets.UTF_8).size.toLong()
        assertEquals(null, BackupCodec.validateForRestore(sampleBackup(), bytes))
        assertEquals(null, BackupCodec.validateForRestore(sampleBackup(), null))
    }

    @Test
    fun `oversized byte count is rejected`() {
        val reason = BackupCodec.validateForRestore(
            sampleBackup(),
            BackupCodec.MAX_BACKUP_BYTES + 1,
        )
        assertTrue(reason != null && reason.contains("MB"), "应拒绝超过 16 MB 的备份")
    }

    @Test
    fun `exactly at byte limit passes`() {
        assertEquals(
            null,
            BackupCodec.validateForRestore(sampleBackup(), BackupCodec.MAX_BACKUP_BYTES),
        )
    }

    @Test
    fun `too many tracks is rejected even if bytes small`() {
        val tracks = (0..BackupCodec.MAX_TRACKS).map { sampleTrack("t$it", "T$it") }
        val backup = GhostRunBackup(library = TrackLibrary(tracks))
        // 传 null 字节数，确保是「条数」这条规则拦下的
        val reason = BackupCodec.validateForRestore(backup, null)
        assertTrue(reason != null && reason.contains("路线过多"), "应拒绝超过 4096 条")
        assertTrue(reason.contains("${BackupCodec.MAX_TRACKS + 1} 条"))
    }

    @Test
    fun `exactly at track limit passes`() {
        val tracks = (0 until BackupCodec.MAX_TRACKS).map { sampleTrack("t$it", "T$it") }
        val backup = GhostRunBackup(library = TrackLibrary(tracks))
        assertEquals(null, BackupCodec.validateForRestore(backup, null))
    }
}
