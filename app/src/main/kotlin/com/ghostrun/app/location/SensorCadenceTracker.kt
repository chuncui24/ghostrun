package com.ghostrun.app.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * 真实跑步步频追踪（LINKED 模式）。
 *
 * - 首选 [Sensor.TYPE_STEP_DETECTOR]（每次落脚一个事件），设备没有时回退
 *   [Sensor.TYPE_STEP_COUNTER]（累计步数做差，全部时间戳记为当前时刻）。
 * - 监听注册到调用方传入的 [looper]（Service 的 HandlerThread），
 *   与模拟 tick 同线程，[stepTimestamps] 无需加锁。
 * - 步频 = 最近 5 秒窗口内步数 / 时间跨度；超过 [idleTimeoutSec] 没有新步
 *   视为静止返回 null，由上层决定是否回落到配置步频。
 *
 * 所有 sensor 调用 try/catch，单次失败只记日志，不影响模拟主流程。
 */
class SensorCadenceTracker(
    context: Context,
    looper: Looper,
    idleTimeoutSec: Double = 3.0,
) {

    private val appContext = context.applicationContext
    private val sensorManager: SensorManager? = runCatching {
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }.getOrNull()
    private val handler = Handler(looper)
    private val idleTimeoutMs = idleTimeoutSec * 1000.0
    private var registeredType: Int = -1
    private var lastTelemetryAt: Long = 0L

    /** 最近的步时间戳队列（elapsedRealtime 毫秒），读取时只保留 5 秒窗口。 */
    private val stepTimestamps = ArrayDeque<Long>()

    /** STEP_COUNTER 首个事件只记基线（累计值是开机以来的总数，不能当增量）。 */
    private var counterLastTotal = 0L
    private var counterPrimed = false

    /** 传感器是否注册成功；start() 成功后为 true。 */
    var sensorAvailable: Boolean = false

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            try {
                val now = SystemClock.elapsedRealtime()
                when (event.sensor?.type) {
                    Sensor.TYPE_STEP_DETECTOR -> stepTimestamps.addLast(now)

                    Sensor.TYPE_STEP_COUNTER -> {
                        val total = event.values?.get(0)?.toLong() ?: return
                        if (!counterPrimed) {
                            counterPrimed = true
                            counterLastTotal = total
                            return
                        }
                        val delta = total - counterLastTotal
                        counterLastTotal = total
                        // 传感器重置（重启/清零）时 delta < 0，只重设基线不补步
                        if (delta > 0) {
                            repeat(delta.toInt()) { stepTimestamps.addLast(now) }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "onSensorChanged failed", t)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /**
     * 注册步数传感器。
     *
     * @return ACTIVITY_RECOGNITION 未授予、无可用传感器或注册失败时返回 false。
     */
    fun start(): Boolean {
        return try {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACTIVITY_RECOGNITION,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                Log.w(TAG, "start refused: ACTIVITY_RECOGNITION not granted")
                return false
            }
            val sm = sensorManager
            if (sm == null) {
                Log.w(TAG, "start refused: SensorManager unavailable")
                return false
            }
            val target = sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
                ?: sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            if (target == null) {
                Log.w(TAG, "start refused: no step detector/counter on device")
                return false
            }
            val ok = sm.registerListener(
                listener,
                target,
                SensorManager.SENSOR_DELAY_NORMAL,
                handler,
            )
            if (!ok) {
                Log.w(TAG, "start refused: registerListener failed type=" + target.type)
                return false
            }
            sensorAvailable = true
            registeredType = target.type
            Log.i(TAG, "started, sensor type=" + target.type)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "start failed", t)
            sensorAvailable = false
            false
        }
    }

    /**
     * 当前实时步频（步/分）。
     *
     * - 清掉超过 5000ms 的旧时间戳；
     * - 队列空 → null；
     * - 最后一步距今超过 idleTimeoutSec → null（静止）；
     * - 否则 步数 × 60000 / 时间跨度（跨度下限 1000ms），夹到 0..300。
     */
    fun currentCadenceSpm(): Double? {
        return try {
            val now = SystemClock.elapsedRealtime()
            while (stepTimestamps.isNotEmpty() && now - stepTimestamps.first() > WINDOW_MS) {
                stepTimestamps.removeFirst()
            }
            val cadence: Double? = when {
                stepTimestamps.isEmpty() -> null
                now - stepTimestamps.last() > idleTimeoutMs -> null
                else -> {
                    val span = (now - stepTimestamps.first()).coerceAtLeast(1000L)
                    (stepTimestamps.size * 60000.0 / span).coerceIn(0.0, 300.0)
                }
            }
            // 遥测：每 ~2s 打一条真实步频，便于 logfox 验证是否随强度变化
            if (now - lastTelemetryAt >= 2000L) {
                lastTelemetryAt = now
                val age = if (stepTimestamps.isEmpty()) -1L else now - stepTimestamps.last()
                Log.i(
                    TAG,
                    String.format(
                        Locale.US,
                        "cadence=%.1f stepsInWin=%d lastStepAgeMs=%d sensorType=%d",
                        cadence ?: 0.0,
                        stepTimestamps.size,
                        age,
                        registeredType,
                    ),
                )
            }
            cadence
        } catch (t: Throwable) {
            Log.w(TAG, "currentCadenceSpm failed", t)
            null
        }
    }

    /** 注销监听（幂等，可重复调用）。 */
    fun stop() {
        try {
            sensorManager?.unregisterListener(listener)
        } catch (t: Throwable) {
            Log.w(TAG, "stop failed", t)
        }
        sensorAvailable = false
        counterPrimed = false
        stepTimestamps.clear()
    }

    companion object {
        private const val TAG = "GhostRunCadence"

        /** 步时间戳滑动窗口：5 秒。 */
        private const val WINDOW_MS = 5000L
    }
}
