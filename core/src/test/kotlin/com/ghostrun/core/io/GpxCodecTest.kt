package com.ghostrun.core.io

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GpxCodecTest {

    private fun gpx(body: String): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="GhostRun-Test" xmlns="http://www.topografix.com/GPX/1/1">
        $body
        </gpx>
    """.trimIndent()

    @Test
    fun `parses track points with ele and time`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <trk>
                  <name>晨跑</name>
                  <trkseg>
                    <trkpt lat="36.667662" lon="117.027707"><ele>55.0</ele><time>2023-11-14T22:13:20Z</time></trkpt>
                    <trkpt lat="36.668000" lon="117.028100"><ele>56.0</ele></trkpt>
                    <trkpt lat="36.668400" lon="117.028500"><ele>55.5</ele></trkpt>
                  </trkseg>
                </trk>
                """
            )
        )

        assertEquals("晨跑", track.name)
        assertEquals(3, track.points.size)
        assertEquals(36.667662, track.points[0].lat, 1e-9)
        assertEquals(117.027707, track.points[0].lng, 1e-9)
        assertEquals(55.0, track.points[0].alt, 1e-9)
        assertEquals(56.0, track.points[1].alt, 1e-9)
        assertEquals(1_700_000_000_000L, track.createdAt, "第一个有效点的 <time> 应作为 createdAt")
    }

    @Test
    fun `metadata name is used when track has no name`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <metadata><name>元数据名</name></metadata>
                <trk><trkseg><trkpt lat="36.0" lon="117.0"/><trkpt lat="36.001" lon="117.001"/></trkseg></trk>
                """
            )
        )
        assertEquals("元数据名", track.name)
    }

    @Test
    fun `missing ele defaults to zero`() {
        val track = GpxCodec.parse(
            gpx("""<trk><trkseg><trkpt lat="36.0" lon="117.0"/><trkpt lat="36.001" lon="117.001"/></trkseg></trk>""")
        )
        assertEquals(0.0, track.points[0].alt, 1e-9)
        assertEquals(0.0, track.points[1].alt, 1e-9)
    }

    @Test
    fun `drops invalid coordinates`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <trk><trkseg>
                  <trkpt lat="36.0" lon="117.0"/>
                  <trkpt lat="91.0" lon="117.0"/>
                  <trkpt lat="36.0" lon="181.0"/>
                  <trkpt lat="0.0" lon="0.0"/>
                  <trkpt lat="NaN" lon="117.0"/>
                  <trkpt lat="36.0"/>
                  <trkpt lat="36.001" lon="117.001"/>
                </trkseg></trk>
                """
            )
        )
        assertEquals(2, track.points.size)
        assertEquals(36.0, track.points[0].lat, 1e-9)
        assertEquals(36.001, track.points[1].lat, 1e-9)
    }

    @Test
    fun `waypoints are ignored`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <wpt lat="35.0" lon="116.0"><name>一个航点</name></wpt>
                <trk><trkseg><trkpt lat="36.0" lon="117.0"/><trkpt lat="36.001" lon="117.001"/></trkseg></trk>
                """
            )
        )
        assertEquals(2, track.points.size)
    }

    @Test
    fun `falls back to route points when there is no trk`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <rte>
                  <name>规划路线</name>
                  <rtept lat="36.0" lon="117.0"/>
                  <rtept lat="36.001" lon="117.001"/>
                </rte>
                """
            )
        )
        assertEquals("规划路线", track.name)
        assertEquals(2, track.points.size)
    }

    @Test
    fun `empty track parses to unusable track`() {
        val track = GpxCodec.parse(gpx("<trk><trkseg></trkseg></trk>"))
        assertTrue(track.points.isEmpty())
        assertFalse(track.isUsable())
    }

    @Test
    fun `single point is not usable`() {
        val track = GpxCodec.parse(gpx("""<trk><trkseg><trkpt lat="36.0" lon="117.0"/></trkseg></trk>"""))
        assertEquals(1, track.points.size)
        assertFalse(track.isUsable())
    }

    @Test
    fun `closed route is inferred as loop`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <trk><trkseg>
                  <trkpt lat="36.0" lon="117.0"/>
                  <trkpt lat="36.0" lon="117.001"/>
                  <trkpt lat="36.001" lon="117.001"/>
                  <trkpt lat="36.0" lon="117.0"/>
                </trkseg></trk>
                """
            )
        )
        assertTrue(track.loop)
    }

    @Test
    fun `open route is inferred as not loop`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <trk><trkseg>
                  <trkpt lat="36.0" lon="117.0"/>
                  <trkpt lat="36.0" lon="117.001"/>
                  <trkpt lat="36.0" lon="117.002"/>
                </trkseg></trk>
                """
            )
        )
        assertFalse(track.loop)
    }

    @Test
    fun `uses first non-empty trk instead of merging tracks`() {
        val track = GpxCodec.parse(
            gpx(
                """
                <trk><name>空轨迹</name><trkseg></trkseg></trk>
                <trk>
                  <name>有内容的轨迹</name>
                  <trkseg><trkpt lat="36.0" lon="117.0"/><trkpt lat="36.001" lon="117.001"/></trkseg>
                </trk>
                """
            )
        )
        assertEquals("有内容的轨迹", track.name)
        assertEquals(2, track.points.size)
    }

    @Test
    fun `created time comes from the selected trk not an earlier rte`() {
        // 文件里先出现 <rte>（2026-12-01）再出现 <trk>（2026-12-10）：
        // 导入的是 <trk>，创建时间也必须是 <trk> 自己的，不能取文件里第一个时间。
        val track = GpxCodec.parse(
            gpx(
                """
                <rte>
                  <name>路线 A</name>
                  <rtept lat="36.0" lon="117.0"><time>2026-12-01T00:00:00Z</time></rtept>
                  <rtept lat="36.001" lon="117.001"/>
                </rte>
                <trk>
                  <name>路线 B</name>
                  <trkseg><trkpt lat="36.5" lon="117.5"><time>2026-12-10T00:00:00Z</time></trkpt>
                    <trkpt lat="36.501" lon="117.501"/></trkseg>
                </trk>
                """
            )
        )
        assertEquals("路线 B", track.name)
        assertEquals(1_796_860_800_000L, track.createdAt)
    }

    @Test
    fun `coordinates are stored without any transform`() {
        val lat = 36.667662
        val lng = 117.027707
        val track = GpxCodec.parse(
            gpx("""<trk><trkseg><trkpt lat="$lat" lon="$lng"/><trkpt lat="36.67" lon="117.03"/></trkseg></trk>""")
        )
        assertEquals(lat, track.points[0].lat, 0.0)
        assertEquals(lng, track.points[0].lng, 0.0)
    }

    @Test
    fun `malformed xml throws identifiable exception`() {
        val error = assertFailsWith<TrackImportException> {
            GpxCodec.parse("""<gpx><trk><trkseg><trkpt lat="36.0" lon="117.0">""")
        }
        assertEquals(TrackImportException.Reason.MALFORMED_XML, error.reason)
    }
}
