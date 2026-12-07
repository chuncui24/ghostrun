package com.ghostrun.core.route

import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.sim.PathJitterSide
import com.ghostrun.core.sim.SimulationConfig
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * PR-A：路线级模拟参数 [TrackProfile] 的编解码与合并规则。
 *
 * 覆盖 docs/lan-sync-plan.md §3.4 的验收项：旧 JSON 兼容、往返一致、
 * 部分字段回退、非法值不抛异常。
 */
class TrackProfileTest {

    private val fullProfile = TrackProfile(
        loopCount = 3,
        pathJitterMeters = 1.5,
        pathJitterSide = PathJitterSide.LEFT,
        altitudeJitterMeters = 0.9,
        gnssSatelliteJitterRatio = 0.42,
    )

    private fun sampleTrack(profile: TrackProfile?) = Track(
        id = "t-profile",
        name = "带参数的路线",
        points = listOf(
            TrackPoint(36.667662, 117.027707, 55.0),
            TrackPoint(36.668000, 117.028100, 56.0),
        ),
        loop = true,
        createdAt = 1_700_000_000_000L,
        profile = profile,
    )

    private val globalConfig = SimulationConfig(
        loopCount = 1,
        pathJitterMeters = 0.6,
        pathJitterSide = PathJitterSide.SYMMETRIC,
        altitudeJitterMeters = 0.4,
        gnssSatelliteJitterRatio = 0.18,
    )

    // ---------- 兼容性 ----------

    @Test
    fun `legacy json without profile decodes to null`() {
        val legacy = """{"id":"old","name":"旧路线","points":[{"lat":36.0,"lng":117.0}]}"""
        assertNull(TrackJsonCodec.decode(legacy).profile)
    }

    @Test
    fun `track without profile does not write profile field`() {
        val root = TrackJsonCodec.encodeObject(sampleTrack(null))
        assertFalse(root.has("profile"))
        assertFalse(TrackJsonCodec.encode(sampleTrack(null)).contains("\"profile\""))
    }

    // ---------- 往返 ----------

    @Test
    fun `single track round trip keeps profile`() {
        val decoded = TrackJsonCodec.decode(TrackJsonCodec.encode(sampleTrack(fullProfile)))
        assertEquals(fullProfile, decoded.profile)
    }

    @Test
    fun `library round trip keeps profile`() {
        val library = TrackLibrary(tracks = listOf(sampleTrack(null), sampleTrack(fullProfile)), activeTrackId = "t-profile")
        val decoded = TrackJsonCodec.decodeLibrary(TrackJsonCodec.encodeLibrary(library))
        assertEquals(2, decoded.tracks.size)
        assertNull(decoded.tracks[0].profile)
        assertEquals(fullProfile, decoded.tracks[1].profile)
        assertEquals("t-profile", decoded.activeTrackId)
    }

    @Test
    fun `partial profile round trips as partial`() {
        val partial = TrackProfile(loopCount = 5, pathJitterSide = PathJitterSide.RIGHT)
        val decoded = TrackJsonCodec.decode(TrackJsonCodec.encode(sampleTrack(partial)))
        assertEquals(partial, decoded.profile)
    }

    @Test
    fun `encode writes only non null fields`() {
        val obj = TrackJsonCodec.encodeObject(sampleTrack(TrackProfile(loopCount = 2))).getJSONObject("profile")
        assertEquals(1, obj.length())
        assertEquals(2, obj.getInt("loopCount"))
    }

    // ---------- 合并（逐项回退） ----------

    @Test
    fun `applyTo overrides only provided fields`() {
        val merged = TrackProfile(pathJitterMeters = 1.2).applyTo(globalConfig)
        assertEquals(1.2, merged.pathJitterMeters, 1e-9)
        assertEquals(globalConfig.loopCount, merged.loopCount)
        assertEquals(globalConfig.pathJitterSide, merged.pathJitterSide)
        assertEquals(globalConfig.altitudeJitterMeters, merged.altitudeJitterMeters, 1e-9)
        assertEquals(globalConfig.gnssSatelliteJitterRatio, merged.gnssSatelliteJitterRatio, 1e-9)
    }

    @Test
    fun `applyTo full profile replaces all five fields`() {
        val merged = fullProfile.applyTo(globalConfig)
        assertEquals(3, merged.loopCount)
        assertEquals(1.5, merged.pathJitterMeters, 1e-9)
        assertEquals(PathJitterSide.LEFT, merged.pathJitterSide)
        assertEquals(0.9, merged.altitudeJitterMeters, 1e-9)
        assertEquals(0.42, merged.gnssSatelliteJitterRatio, 1e-9)
        // 其它字段不受影响
        assertEquals(globalConfig.strideMeters, merged.strideMeters, 1e-9)
        assertEquals(globalConfig.tickMillis, merged.tickMillis)
    }

    @Test
    fun `empty profile returns the same config instance`() {
        assertTrue(TrackProfile().isEmpty())
        assertSame(globalConfig, TrackProfile().applyTo(globalConfig))
    }

    @Test
    fun `invalid values fall back to global without throwing`() {
        val bad = TrackProfile(
            loopCount = 0,
            pathJitterMeters = -1.0,
            altitudeJitterMeters = Double.NaN,
            gnssSatelliteJitterRatio = 2.0,
        )
        val merged = bad.applyTo(globalConfig)
        assertEquals(globalConfig.loopCount, merged.loopCount)
        assertEquals(globalConfig.pathJitterMeters, merged.pathJitterMeters, 1e-9)
        assertEquals(globalConfig.altitudeJitterMeters, merged.altitudeJitterMeters, 1e-9)
        assertEquals(globalConfig.gnssSatelliteJitterRatio, merged.gnssSatelliteJitterRatio, 1e-9)
    }

    // ---------- 解码容错 ----------

    @Test
    fun `profile that is not an object decodes to null`() {
        val json = """{"points":[{"lat":36.0,"lng":117.0}],"profile":5}"""
        assertNull(TrackJsonCodec.decode(json).profile)
    }

    @Test
    fun `empty profile object decodes to empty profile`() {
        val json = """{"points":[{"lat":36.0,"lng":117.0}],"profile":{}}"""
        val profile = TrackJsonCodec.decode(json).profile
        assertTrue(profile != null && profile.isEmpty())
    }

    @Test
    fun `wrongly typed fields fall back to null per field`() {
        val json = """{"points":[{"lat":36.0,"lng":117.0}],
            "profile":{"loopCount":"abc","pathJitterMeters":true,
            "pathJitterSide":"NOPE","altitudeJitterMeters":null}}"""
        val profile = TrackJsonCodec.decode(json).profile
        assertTrue(profile != null)
        assertNull(profile!!.loopCount)
        assertNull(profile.pathJitterMeters)
        assertNull(profile.pathJitterSide)
        assertNull(profile.altitudeJitterMeters)
    }

    @Test
    fun `non finite numbers decode to null`() {
        val json = """{"points":[{"lat":36.0,"lng":117.0}],"profile":{"gnssSatelliteJitterRatio":"NaN"}}"""
        assertNull(TrackJsonCodec.decode(json).profile?.gnssSatelliteJitterRatio)
    }

    @Test
    fun `decoded profile survives json object reuse`() {
        val json = TrackJsonCodec.encodeObject(sampleTrack(fullProfile))
        assertEquals(fullProfile, TrackJsonCodec.decodeObject(JSONObject(json.toString())).profile)
    }
}
