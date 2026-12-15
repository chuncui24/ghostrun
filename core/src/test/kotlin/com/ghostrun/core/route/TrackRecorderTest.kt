package com.ghostrun.core.route

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.geo.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackRecorderTest {

    @Test
    fun rejectsMockAndInvalidCoordinatesWithoutUpdatingLocation() {
        val recorder = TrackRecorder()
        recorder.start(nowMs = 1_000L)

        // 模拟坐标必须被拒绝，即使处于录制中也绝不进入轨迹或预览点
        val mockDecision = recorder.onSample(
            RecordedLocationSample(
                lat = 39.9087,
                lng = 116.3975,
                accuracyMeters = 5.0,
                timestampMs = 2_000L,
                isMock = true,
            ),
        )
        assertEquals(SampleDecision.REJECTED_MOCK, mockDecision)

        // (0,0) 与超界经纬度必须被拒绝
        assertEquals(
            SampleDecision.REJECTED_INVALID_COORDINATE,
            recorder.onSample(RecordedLocationSample(0.0, 0.0, accuracyMeters = 5.0, timestampMs = 3_000L)),
        )
        assertEquals(
            SampleDecision.REJECTED_INVALID_COORDINATE,
            recorder.onSample(RecordedLocationSample(95.0, 116.0, accuracyMeters = 5.0, timestampMs = 4_000L)),
        )

        val snap = recorder.snapshot(nowMs = 5_000L)
        assertEquals(0, snap.points.size)
        assertEquals(1, snap.rejectedMockCount)
        assertNull(snap.currentLocation)
    }

    @Test
    fun filtersLowAccuracyDistanceThresholdAndGpsJumps() {
        val recorder = TrackRecorder(
            TrackRecorderConfig(
                maxAccuracyMeters = 20.0,
                minPointDistanceMeters = 5.0,
                minJumpGuardDistanceMeters = 60.0,
                maxJumpSpeedMps = 15.0,
            ),
        )
        recorder.start(nowMs = 10_000L)

        val p0 = GeoPoint(39.9087, 116.3975, 45.0)
        assertEquals(
            SampleDecision.ACCEPTED,
            recorder.onSample(RecordedLocationSample(p0.lat, p0.lng, p0.alt, accuracyMeters = 6.0, timestampMs = 10_000L)),
        )

        // 低精度点（> 20m）应被过滤
        val pLowAcc = Geo.offset(p0, 12.0, 90.0)
        assertEquals(
            SampleDecision.REJECTED_LOW_ACCURACY,
            recorder.onSample(RecordedLocationSample(pLowAcc.lat, pLowAcc.lng, accuracyMeters = 35.0, timestampMs = 11_000L)),
        )

        // 过近点（< 5m）应忽略不落点
        val pClose = Geo.offset(p0, 2.0, 90.0)
        assertEquals(
            SampleDecision.IGNORED_TOO_CLOSE,
            recorder.onSample(RecordedLocationSample(pClose.lat, pClose.lng, accuracyMeters = 5.0, timestampMs = 12_000L)),
        )

        // 1 秒跳变 200 米（200 m/s > 15 m/s）应判定为 GPS 跳变丢弃
        val pJump = Geo.offset(p0, 200.0, 90.0)
        assertEquals(
            SampleDecision.REJECTED_JUMP,
            recorder.onSample(RecordedLocationSample(pJump.lat, pJump.lng, accuracyMeters = 5.0, timestampMs = 13_000L)),
        )

        // 正常移动 10 米（~3.3 m/s）应采纳
        val p1 = Geo.offset(p0, 10.0, 90.0)
        assertEquals(
            SampleDecision.ACCEPTED,
            recorder.onSample(RecordedLocationSample(p1.lat, p1.lng, accuracyMeters = 5.0, timestampMs = 14_000L)),
        )

        val snap = recorder.snapshot(nowMs = 15_000L)
        assertEquals(2, snap.points.size)
        assertEquals(1, snap.rejectedLowAccuracyCount)
        assertEquals(1, snap.rejectedJumpCount)
        assertTrue(snap.totalDistanceMeters in 9.5..10.5)
        assertEquals(5_000L, snap.activeElapsedMillis)
    }

    @Test
    fun pauseExcludesPausedDurationAndSuggestsLoopWhenClosingBack() {
        val recorder = TrackRecorder(
            TrackRecorderConfig(
                minPointDistanceMeters = 4.0,
                autoLoopThresholdMeters = 25.0,
            ),
        )

        // 未开始录制前：更新预览定位但不记录点
        assertEquals(
            SampleDecision.IGNORED_NOT_RECORDING,
            recorder.onSample(RecordedLocationSample(39.9087, 116.3975, accuracyMeters = 6.0, timestampMs = 1_000L)),
        )
        assertEquals(0, recorder.snapshot().points.size)

        recorder.start(nowMs = 10_000L)
        val p0 = GeoPoint(39.9087, 116.3975)
        val p1 = Geo.offset(p0, 30.0, 0.0)
        val p2 = Geo.offset(p1, 30.0, 90.0)
        val p3 = Geo.offset(p0, 8.0, 180.0) // 距离起点 8m <= 25m

        assertEquals(SampleDecision.ACCEPTED, recorder.onSample(RecordedLocationSample(p0.lat, p0.lng, accuracyMeters = 5.0, timestampMs = 10_000L)))
        assertEquals(SampleDecision.ACCEPTED, recorder.onSample(RecordedLocationSample(p1.lat, p1.lng, accuracyMeters = 5.0, timestampMs = 20_000L)))

        recorder.pause(nowMs = 25_000L)
        assertEquals(
            SampleDecision.IGNORED_NOT_RECORDING,
            recorder.onSample(RecordedLocationSample(p2.lat, p2.lng, accuracyMeters = 5.0, timestampMs = 35_000L)),
        )

        recorder.resume(nowMs = 50_000L)
        assertEquals(SampleDecision.ACCEPTED, recorder.onSample(RecordedLocationSample(p2.lat, p2.lng, accuracyMeters = 5.0, timestampMs = 55_000L)))
        assertEquals(SampleDecision.ACCEPTED, recorder.onSample(RecordedLocationSample(p3.lat, p3.lng, accuracyMeters = 5.0, timestampMs = 65_000L)))

        val snap = recorder.snapshot(nowMs = 70_000L)
        assertEquals(RecordingPhase.RECORDING, snap.phase)
        assertEquals(4, snap.points.size)
        // 活跃时段：10_000..25_000 (15s) + 50_000..70_000 (20s) = 35s
        assertEquals(35_000L, snap.activeElapsedMillis)
        assertTrue(snap.suggestLoop)

        val built = recorder.buildTrack(name = "操场测试", id = "rec-1", createdAt = 70_000L)
        assertTrue(built.loop)
        assertTrue(built.isUsable())
        assertEquals("操场测试", built.name)

        val openBuilt = recorder.buildTrack(name = "开放测试", loop = false)
        assertFalse(openBuilt.loop)
    }
    @Test
    fun stopKeepsPointsInStoppedStateUntilReset() {
        val recorder = TrackRecorder()
        recorder.start(nowMs = 1_000L)
        val p0 = GeoPoint(39.9087, 116.3975)
        val p1 = Geo.offset(p0, 30.0, 0.0)
        assertEquals(SampleDecision.ACCEPTED, recorder.onSample(RecordedLocationSample(p0.lat, p0.lng, accuracyMeters = 5.0, timestampMs = 1_000L)))
        assertEquals(SampleDecision.ACCEPTED, recorder.onSample(RecordedLocationSample(p1.lat, p1.lng, accuracyMeters = 5.0, timestampMs = 10_000L)))
        recorder.stop(nowMs = 20_000L)
        val snap = recorder.snapshot(nowMs = 30_000L)
        assertEquals(RecordingPhase.STOPPED, snap.phase)
        assertEquals(2, snap.points.size)
        recorder.reset()
        assertEquals(RecordingPhase.IDLE, recorder.snapshot().phase)
        assertEquals(0, recorder.snapshot().points.size)
    }

}
