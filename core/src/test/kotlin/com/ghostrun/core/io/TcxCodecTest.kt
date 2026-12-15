package com.ghostrun.core.io

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TcxCodecTest {

    private fun tcx(body: String): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">
        $body
        </TrainingCenterDatabase>
    """.trimIndent()

    @Test
    fun `parses track points with position altitude and time`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities>
                  <Activity Sport="Running">
                    <Id>2023-11-14T22:13:20Z</Id>
                    <Lap StartTime="2023-11-14T22:13:20Z">
                      <Track>
                        <Trackpoint>
                          <Time>2023-11-14T22:13:20Z</Time>
                          <Position>
                            <LatitudeDegrees>36.667662</LatitudeDegrees>
                            <LongitudeDegrees>117.027707</LongitudeDegrees>
                          </Position>
                          <AltitudeMeters>55.0</AltitudeMeters>
                        </Trackpoint>
                        <Trackpoint>
                          <Time>2023-11-14T22:13:21Z</Time>
                          <Position>
                            <LatitudeDegrees>36.668000</LatitudeDegrees>
                            <LongitudeDegrees>117.028100</LongitudeDegrees>
                          </Position>
                          <AltitudeMeters>56.0</AltitudeMeters>
                        </Trackpoint>
                      </Track>
                    </Lap>
                  </Activity>
                </Activities>
                """
            )
        )

        assertEquals(2, track.points.size)
        assertEquals(36.667662, track.points[0].lat, 1e-9)
        assertEquals(117.027707, track.points[0].lng, 1e-9)
        assertEquals(55.0, track.points[0].alt, 1e-9)
        assertEquals(1_700_000_000_000L, track.createdAt)
    }

    @Test
    fun `points without position are skipped`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities><Activity Sport="Running"><Lap><Track>
                  <Trackpoint><Time>2023-11-14T22:13:20Z</Time><HeartRateBpm><Value>120</Value></HeartRateBpm></Trackpoint>
                  <Trackpoint>
                    <Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position>
                  </Trackpoint>
                  <Trackpoint>
                    <Position><LatitudeDegrees>36.001</LatitudeDegrees><LongitudeDegrees>117.001</LongitudeDegrees></Position>
                  </Trackpoint>
                </Track></Lap></Activity></Activities>
                """
            )
        )
        assertEquals(2, track.points.size)
    }

    @Test
    fun `missing altitude defaults to zero`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities><Activity Sport="Running"><Lap><Track>
                  <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                </Track></Lap></Activity></Activities>
                """
            )
        )
        assertEquals(0.0, track.points[0].alt, 1e-9)
    }

    @Test
    fun `drops invalid coordinates`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities><Activity Sport="Running"><Lap><Track>
                  <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                  <Trackpoint><Position><LatitudeDegrees>91.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                  <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>181.0</LongitudeDegrees></Position></Trackpoint>
                  <Trackpoint><Position><LatitudeDegrees>0.0</LatitudeDegrees><LongitudeDegrees>0.0</LongitudeDegrees></Position></Trackpoint>
                  <Trackpoint><Position><LatitudeDegrees>NaN</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                </Track></Lap></Activity></Activities>
                """
            )
        )
        assertEquals(1, track.points.size)
        assertEquals(36.0, track.points[0].lat, 1e-9)
    }

    @Test
    fun `multiple laps are concatenated in order`() {
        val lap1 = """
            <Lap><Track>
              <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
              <Trackpoint><Position><LatitudeDegrees>36.001</LatitudeDegrees><LongitudeDegrees>117.001</LongitudeDegrees></Position></Trackpoint>
            </Track></Lap>
        """
        val lap2 = """
            <Lap><Track>
              <Trackpoint><Position><LatitudeDegrees>36.002</LatitudeDegrees><LongitudeDegrees>117.002</LongitudeDegrees></Position></Trackpoint>
              <Trackpoint><Position><LatitudeDegrees>36.003</LatitudeDegrees><LongitudeDegrees>117.003</LongitudeDegrees></Position></Trackpoint>
            </Track></Lap>
        """
        val track = TcxCodec.parse(
            tcx("<Activities><Activity Sport=\"Running\">$lap1$lap2</Activity></Activities>")
        )
        assertEquals(4, track.points.size)
        assertEquals(36.003, track.points.last().lat, 1e-9)
    }

    @Test
    fun `course name is used`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Courses><Course>
                  <Name>课程 A</Name>
                  <Track>
                    <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                    <Trackpoint><Position><LatitudeDegrees>36.001</LatitudeDegrees><LongitudeDegrees>117.001</LongitudeDegrees></Position></Trackpoint>
                  </Track>
                </Course></Courses>
                """
            )
        )
        assertEquals("课程 A", track.name)
        assertEquals(2, track.points.size)
    }

    @Test
    fun `empty activity parses to unusable track`() {
        val track = TcxCodec.parse(tcx("""<Activities><Activity Sport="Running"><Lap><Track/></Lap></Activity></Activities>"""))
        assertTrue(track.points.isEmpty())
        assertFalse(track.isUsable())
    }

    @Test
    fun `single point is not usable`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities><Activity Sport="Running"><Lap><Track>
                  <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                </Track></Lap></Activity></Activities>
                """
            )
        )
        assertEquals(1, track.points.size)
        assertFalse(track.isUsable())
    }

    @Test
    fun `first non-empty activity wins`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities>
                  <Activity Sport="Running"><Lap><Track/></Lap></Activity>
                  <Activity Sport="Running"><Lap><Track>
                    <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                    <Trackpoint><Position><LatitudeDegrees>36.001</LatitudeDegrees><LongitudeDegrees>117.001</LongitudeDegrees></Position></Trackpoint>
                  </Track></Lap></Activity>
                </Activities>
                """
            )
        )
        assertEquals(2, track.points.size)
    }

    @Test
    fun `coordinates are stored without any transform`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities><Activity Sport="Running"><Lap><Track>
                  <Trackpoint><Position><LatitudeDegrees>36.667662</LatitudeDegrees><LongitudeDegrees>117.027707</LongitudeDegrees></Position></Trackpoint>
                  <Trackpoint><Position><LatitudeDegrees>36.668</LatitudeDegrees><LongitudeDegrees>117.028</LongitudeDegrees></Position></Trackpoint>
                </Track></Lap></Activity></Activities>
                """
            )
        )
        assertEquals(36.667662, track.points[0].lat, 0.0)
        assertEquals(117.027707, track.points[0].lng, 0.0)
    }

    @Test
    fun `malformed xml throws identifiable exception`() {
        val error = assertFailsWith<TrackImportException> {
            TcxCodec.parse("""<TrainingCenterDatabase><Activities><Activity><Lap><Track><Trackpoint>""")
        }
        assertEquals(TrackImportException.Reason.MALFORMED_XML, error.reason)
    }

    @Test
    fun `falls back to loose points when there is no Lap container`() {
        // 点直接挂在 Activity 下、没有 Lap/Track 容器时，以前会解析成空路线。
        val track = TcxCodec.parse(
            tcx(
                """
                <Track>
                  <Trackpoint><Position><LatitudeDegrees>36.667662</LatitudeDegrees><LongitudeDegrees>117.027707</LongitudeDegrees></Position></Trackpoint>
                  <Trackpoint><Position><LatitudeDegrees>36.668</LatitudeDegrees><LongitudeDegrees>117.028</LongitudeDegrees></Position></Trackpoint>
                </Track>
                """
            )
        )
        assertEquals(2, track.points.size)
        assertEquals(36.667662, track.points[0].lat, 0.0)
        assertEquals(117.027707, track.points[0].lng, 0.0)
    }

    @Test
    fun `container points win over loose points`() {
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities><Activity>
                  <Trackpoint><Position><LatitudeDegrees>1.0</LatitudeDegrees><LongitudeDegrees>1.0</LongitudeDegrees></Position></Trackpoint>
                  <Lap><Track>
                    <Trackpoint><Position><LatitudeDegrees>36.667662</LatitudeDegrees><LongitudeDegrees>117.027707</LongitudeDegrees></Position></Trackpoint>
                    <Trackpoint><Position><LatitudeDegrees>36.668</LatitudeDegrees><LongitudeDegrees>117.028</LongitudeDegrees></Position></Trackpoint>
                  </Track></Lap>
                </Activity></Activities>
                """
            )
        )
        assertEquals(2, track.points.size)
        assertEquals(36.667662, track.points[0].lat, 0.0)
    }

    @Test
    fun `created time is not taken from another activity`() {
        // 被选中的第一个 Activity 没有 <Time>，第二个有；创建时间不能借用第二个活动的时间。
        val track = TcxCodec.parse(
            tcx(
                """
                <Activities>
                  <Activity Sport="Running"><Lap><Track>
                    <Trackpoint><Position><LatitudeDegrees>36.0</LatitudeDegrees><LongitudeDegrees>117.0</LongitudeDegrees></Position></Trackpoint>
                    <Trackpoint><Position><LatitudeDegrees>36.001</LatitudeDegrees><LongitudeDegrees>117.001</LongitudeDegrees></Position></Trackpoint>
                  </Track></Lap></Activity>
                  <Activity Sport="Running"><Lap><Track>
                    <Trackpoint><Time>2023-11-14T22:13:20Z</Time><Position><LatitudeDegrees>35.0</LatitudeDegrees><LongitudeDegrees>116.0</LongitudeDegrees></Position></Trackpoint>
                    <Trackpoint><Position><LatitudeDegrees>35.001</LatitudeDegrees><LongitudeDegrees>116.001</LongitudeDegrees></Position></Trackpoint>
                  </Track></Lap></Activity>
                </Activities>
                """
            )
        )
        assertEquals(2, track.points.size)
        assertEquals(36.0, track.points[0].lat, 1e-9)
        // 选中容器没有时间 → 回退到「当前时间」，不能是第二个活动里的 2023-11-14。
        assertTrue(
            track.createdAt >= 1_767_225_600_000L,
            "创建时间不应取自其它活动：${track.createdAt}",
        )
    }
}
