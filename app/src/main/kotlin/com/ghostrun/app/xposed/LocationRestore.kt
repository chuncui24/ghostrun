package com.ghostrun.app.xposed

import android.location.Location
import android.os.Build
import java.util.Collections
import java.util.WeakHashMap

/**
 * 停止模拟时原位回滚被改写过的缓存 `Location` 对象。
 *
 * 仅在 `Location` 的当前经纬度仍等于我们写入的假坐标时才回滚，
 * 避免覆盖模拟停止后系统新写入的真实坐标。
 */
internal object LocationRestore {

    private data class Snapshot(
        val origLat: Double,
        val origLng: Double,
        val origAlt: Double,
        val origBearing: Float,
        val origSpeed: Float,
        val origAccuracy: Float,
        val origVerticalAccuracy: Float,
        val origSpeedAccuracy: Float,
        val origBearingAccuracy: Float,
        val spoofedLat: Double,
        val spoofedLng: Double,
    )

    private val records = Collections.synchronizedMap(WeakHashMap<Location, Snapshot>())

    fun recordAndRewrite(
        loc: Location,
        lat: Double,
        lng: Double,
        alt: Double,
        bearing: Float,
        speed: Float,
        accuracy: Float,
    ) {
        synchronized(records) {
            if (!records.containsKey(loc)) {
                records[loc] = Snapshot(
                    origLat = loc.latitude,
                    origLng = loc.longitude,
                    origAlt = loc.altitude,
                    origBearing = loc.bearing,
                    origSpeed = loc.speed,
                    origAccuracy = loc.accuracy,
                    origVerticalAccuracy = loc.verticalAccuracyMeters,
                    origSpeedAccuracy = loc.speedAccuracyMetersPerSecond,
                    origBearingAccuracy = loc.bearingAccuracyDegrees,
                    spoofedLat = lat,
                    spoofedLng = lng,
                )
            } else {
                val prev = records[loc]!!
                records[loc] = prev.copy(spoofedLat = lat, spoofedLng = lng)
            }
        }
        loc.latitude = lat
        loc.longitude = lng
        loc.altitude = alt
        loc.bearing = bearing
        loc.speed = speed
        loc.accuracy = accuracy
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val m = Location::class.java.getMethod("setMock", Boolean::class.javaPrimitiveType)
                m.invoke(loc, false)
            }
        }
    }

    fun restoreAll() {
        synchronized(records) {
            val it = records.entries.iterator()
            while (it.hasNext()) {
                val (loc, snap) = it.next()
                if (kotlin.math.abs(loc.latitude - snap.spoofedLat) < 1e-6 &&
                    kotlin.math.abs(loc.longitude - snap.spoofedLng) < 1e-6
                ) {
                    loc.latitude = snap.origLat
                    loc.longitude = snap.origLng
                    loc.altitude = snap.origAlt
                    loc.bearing = snap.origBearing
                    loc.speed = snap.origSpeed
                    loc.accuracy = snap.origAccuracy
                    loc.verticalAccuracyMeters = snap.origVerticalAccuracy
                    loc.speedAccuracyMetersPerSecond = snap.origSpeedAccuracy
                    loc.bearingAccuracyDegrees = snap.origBearingAccuracy
                }
                it.remove()
            }
        }
    }
}
