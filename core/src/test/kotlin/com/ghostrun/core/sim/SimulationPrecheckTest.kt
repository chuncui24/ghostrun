package com.ghostrun.core.sim

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SimulationPrecheckTest {

    private val cleanTrack = Track(
        id = "clean",
        name = "操场",
        points = listOf(
            TrackPoint(36.667662, 117.027707),
            TrackPoint(36.667862, 117.027707),
            TrackPoint(36.667862, 117.027957),
        ),
        loop = true,
    )

    @Test
    fun `clean track and normal config produce no issues`() {
        val cfg = SimulationConfig(
            pacingMode = PacingMode.CADENCE,
            baseCadenceSpm = 172.0,
            strideMeters = 0.85,
            maxSpeedMps = 5.0,
        )
        val report = SimulationPrecheck.inspect(cleanTrack, cfg)
        assertTrue(report.isClean)
        assertFalse(report.hasBlockingErrors)
        assertFalse(report.hasWarnings)
    }

    @Test
    fun `unusable track produces blocking error`() {
        val emptyTrack = cleanTrack.copy(points = listOf(TrackPoint(36.667662, 117.027707)))
        val report = SimulationPrecheck.inspect(emptyTrack, SimulationConfig(maxSpeedMps = 5.0))
        assertTrue(report.hasBlockingErrors)
        assertFalse(report.isClean)
    }

    @Test
    fun `detects dirty track points and config warnings`() {
        val dirtyTrack = Track(
            id = "dirty",
            name = "异常路线",
            points = listOf(
                TrackPoint(0.0, 0.0),
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.667662, 117.027707),
                TrackPoint(36.669500, 117.027707),
                TrackPoint(48.8566, 2.3522),
            ),
            loop = false,
        )
        val cfg = SimulationConfig(
            pacingMode = PacingMode.SPEED,
            targetSpeedMps = 6.0,
            strideMeters = 0.85,
            maxSpeedMps = 5.0,
            gnssSatelliteJitterRatio = 0.0,
            pathJitterMeters = 0.0,
        )
        val report = SimulationPrecheck.inspect(dirtyTrack, cfg)
        assertFalse(report.hasBlockingErrors)
        assertTrue(report.hasWarnings)
        assertTrue(report.issues.size >= 6)
    }

    @Test
    fun `uncapped slider top is 12 mps and triggers high speed warning above 5 mps`() {
        val uncapped = SimulationConfig(
            pacingMode = PacingMode.SPEED,
            targetSpeedMps = 6.0,
            maxSpeedMps = 0.0,
        )
        assertEquals(12.0, SimulationConfig.DEFAULT_UNCAPPED_SPEED_MPS, 1e-9)
        assertEquals(12.0, uncapped.speedFromSlider(1.0), 1e-9)
        val report = SimulationPrecheck.inspect(cleanTrack, uncapped)
        assertTrue(report.hasWarnings)
        assertTrue(report.issues.any { it.title.contains("未开启全局限速") })
    }

    @Test
    fun `slow walk config does not trigger cadence mismatch warning`() {
        val cfg = SimulationConfig(
            pacingMode = PacingMode.SPEED,
            targetSpeedMps = 1.2,
            strideMeters = 0.95,
            maxSpeedMps = 0.0,
        )
        val report = SimulationPrecheck.inspect(cleanTrack, cfg)
        assertFalse(report.issues.any { it.title == "步频与速度不匹配" })
    }

    @Test
    fun `absurd cadence config triggers cadence mismatch warning`() {
        // 250 步/分配 0.4 m 步幅：速度仅 1.67 m/s，合理步频上界约 240 步/分，明显不匹配
        val cfg = SimulationConfig(
            pacingMode = PacingMode.CADENCE,
            baseCadenceSpm = 250.0,
            strideMeters = 0.4,
        )
        val report = SimulationPrecheck.inspect(cleanTrack, cfg)
        assertTrue(report.issues.any { it.title == "步频与速度不匹配" })
    }

    @Test
    fun `linked mode skips static cadence and speed warnings but keeps stride check`() {
        val cfg = SimulationConfig(
            pacingMode = PacingMode.LINKED,
            baseCadenceSpm = 250.0,
            strideMeters = 0.4,
            maxSpeedMps = 0.0,
        )
        val report = SimulationPrecheck.inspect(cleanTrack, cfg)
        assertFalse(report.hasBlockingErrors)
        assertFalse(report.issues.any { it.title == "步频与速度不匹配" })
        assertFalse(report.issues.any { it.title == "未开启全局限速且配速偏高" })
        // stride 范围检查保持不变
        assertTrue(report.issues.any { it.title == "步幅超出常见跑步范围" })
    }
}
