package com.ghostrun.app.xposed

import android.hardware.SensorManager
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

/**
 * #75：罗盘航向伪装（`SensorManager.getOrientation` 兜底）。
 *
 * 主路径是把 `TYPE_ROTATION_VECTOR` / `TYPE_MAGNETIC_FIELD` 的 SensorEvent 就地改写
 * （见 [GhostRunSensorProxy]）；但仍有两条常见路径改不到：
 * - App 用 `TYPE_GAME_ROTATION_VECTOR`（纯陀螺仪，没有绝对北）拼旋转矩阵；
 * - App 从加速度计 + 磁力计自己算 `getRotationMatrix()`，再交给 `getOrientation()`。
 * 这里在 `getOrientation` 出口统一把 azimuth 覆盖成模拟航向，等于给所有
 * 「先算矩阵再解算方向」的 SDK 兜底。
 *
 * 只在模拟运行/暂停期间覆盖；停止后完全透传真实传感器。
 */
internal object CompassHook {

    private const val TAG = "GhostRunCompass"

    fun install(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        var count = 0
        try {
            for (method in SensorManager::class.java.declaredMethods) {
                if (method.name != "getOrientation") continue
                if (!java.lang.reflect.Modifier.isStatic(method.modifiers)) continue
                val params = method.parameterTypes
                if (params.size != 2) continue
                if (params[0] != FloatArray::class.java || params[1] != FloatArray::class.java) continue
                hookFn(method, "sensor.getOrientation", object : XposedInterface.Hooker {
                    override fun intercept(chain: XposedInterface.Chain): Any? {
                        val result = chain.proceed()
                        if (SensorHub.isCompassActive) {
                            val values = chain.args.getOrNull(1) as? FloatArray
                            if (values != null && values.isNotEmpty()) {
                                // SensorManager.getOrientation 内部是 Math.atan2(...)，
                                // values[0]（azimuth）单位是弧度、取值 [-π, π]；
                                // 而 SensorHub.currentBearing 是角度、取值 [0, 360)。
                                // 直接写角度会让目标 App 解析出数千至上万度航向，罗盘疯狂乱转。
                                // 先折算成 (-180, 180] 再转弧度，量纲才对得上。
                                //
                                // 注意：TYPE_ORIENTATION 传感器事件的 values[0] 本身就是角度，
                                // 那条路径（GhostRunSensorProxy）不需要也不能做这个转换。
                                val deg = SensorHub.currentBearing
                                // 异常值兜底：NaN/Infinity 直接透传真实结果，不写入事件。
                                if (deg.isFinite()) {
                                    val signedDeg = if (deg > 180f) deg - 360f else deg
                                    values[0] = Math.toRadians(signedDeg.toDouble()).toFloat()
                                }
                            }
                        }
                        return result
                    }
                })
                count++
            }
            Log.i(TAG, "getOrientation hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install getOrientation hook failed", t)
        }
    }
}
