package com.ghostrun.app.xposed

import android.app.AppOpsManager
import android.content.ContentResolver
import android.location.Location
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import io.github.libxposed.api.XposedInterface
import com.ghostrun.core.env.EnvSpoofMode
import java.lang.reflect.Method
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * 目标进程内的隐蔽性补漏（阶段 1，2026-12-13）。
 *
 * 三件事，全部只在「模拟运行中」生效，停模拟立即透传：
 *
 * 1. **锁定定位源**（[installWifiScanHooks] / [installCellHooks] / [installBleHooks] /
 *    [installRawGnssHooks]）：现有 WiFi Hook 只伪装「未连 WiFi」，没有拦扫描结果，
 *    内嵌的高德/百度/腾讯定位 SDK 会拿真实周边 WiFi/基站/BLE 把位置拉回真实地点或判作弊。
 *    这里统一在目标进程内清空扫描结果、压制原始 GNSS 观测与导航电文。
 *    可通过 [sourceLockEnabled] 整体关闭（默认开）。
 *
 * 2. **抹除 Mock 痕迹**（[installMockTraceHooks]）：`Location.isMock()` 之外，
 *    `AppOpsManager`（OP_MOCK_LOCATION）、`Settings.Secure`（mock_location）、
 *    `Location.extras` 里的 mock 键同样会暴露 TestProvider 注入。
 *
 * 3. **加固壳延迟补装**（[LateArmHooks]）：国内校园跑 App 多带梆梆/360/爱加密/乐固壳，
 *    真实 DEX 与地图 SDK 在 `attachBaseContext` 之后才动态解壳，只在 `onPackageReady`
 *    装一次会漏勾。这里在 1.5s / 5s / 15s / 45s 分段重装（hook id 稳定，框架原子替换）。
 *
 * **明确不做**：不 Hook `Class.forName`（国内加固 App 会启动即崩）；调用栈清洗只覆盖
 * `Throwable` / `Thread.getStackTrace`（见 [installStackCleanerHooks]），不动 ClassLoader。
 */
internal object StealthHooks {

    private const val TAG = "GhostRunStealth"

    /** `AppOpsManager.OP_MOCK_LOCATION` 的历史值，SDK 里是 @hide，直接写字面量。 */
    private const val OP_MOCK_LOCATION = 58

    /** 定位源锁定总开关：关掉后扫描/基站/BLE/原始 GNSS 全部透传。 */
    @Volatile
    var sourceLockEnabled: Boolean = true

    /** 被我们吞掉注册请求的回调：对应的 unregister 必须一起吞掉，否则 App 侧抛 IllegalArgumentException。 */
    private val swallowedMeasurements = ConcurrentHashMap.newKeySet<Any>()
    private val swallowedNavMessages = ConcurrentHashMap.newKeySet<Any>()

    // 暂停也算「伪装仍在生效」：只用 isRunning 判定会在用户点暂停的瞬间
    // 把 Wi-Fi 扫描、基站、Mock 标记全部透给目标 App（见 SensorHub.isSpoofActive）。
    private fun simulating(): Boolean = SensorHub.isSpoofActive

    private fun sourceLockActive(): Boolean = sourceLockEnabled && SensorHub.isSpoofActive

    private fun idFor(prefix: String, method: Method): String =
        prefix + "#" + method.name + "(" + method.parameterTypes.joinToString(",") { it.name } + ")"

    private fun hooker(block: (XposedInterface.Chain) -> Any?): XposedInterface.Hooker =
        object : XposedInterface.Hooker {
            override fun intercept(chain: XposedInterface.Chain): Any? = block(chain)
        }

    /**
     * 原始类型返回值不能喂 `null`：框架会把 hook 结果直接交给调用方拆箱，
     * `boolean` / `int` 方法返回 null 会抛 NullPointerException。
     * 按方法真实的返回类型给一个「无害默认值」，不要按方法名逐个赌签名。
     */
    private fun Method.primitiveDefault(): Any? = when (returnType) {
        java.lang.Boolean.TYPE -> true
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        java.lang.Float.TYPE -> 0f
        java.lang.Double.TYPE -> 0.0
        java.lang.Character.TYPE -> '\u0000'
        java.lang.Byte.TYPE -> 0.toByte()
        java.lang.Short.TYPE -> 0.toShort()
        else -> null
    }

    fun install(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        installWifiScanHooks(hookFn)
        installCellHooks(hookFn)
        installMiuiBlurLocationHooks(hookFn)
        installBleHooks(hookFn)
        installRawGnssHooks(hookFn)
        installMockTraceHooks(hookFn)
        installStackCleanerHooks(hookFn)
    }

    /**
     * 调用栈清洗：`Throwable.getStackTrace()` 与 `Thread.getStackTrace()` 剔除模块/LSPosed 帧。
     * 只在模拟运行期生效；绝不 Hook `Class.forName`。
     */
    private fun installStackCleanerHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        val prefixes = arrayOf(
            "io.github.libxposed",
            "de.robv.android.xposed",
            "org.lsposed",
            "com.ghostrun.app.xposed",
        )
        fun cleanFrames(frames: Array<StackTraceElement>?): Array<StackTraceElement>? {
            if (frames == null || frames.isEmpty()) return frames
            val filtered = frames.filter { el ->
                val cls = el.className
                prefixes.none { cls.startsWith(it) }
            }
            return if (filtered.size == frames.size) frames else filtered.toTypedArray()
        }
        var count = 0
        for (clazz in arrayOf(Throwable::class.java, Thread::class.java)) {
            for (method in clazz.declaredMethods) {
                if (method.name != "getStackTrace" || method.parameterTypes.isNotEmpty()) continue
                try {
                    hookFn(
                        method,
                        idFor("stealth.stack.${clazz.simpleName}", method),
                        hooker { chain ->
                            val raw = chain.proceed()
                            if (!simulating()) return@hooker raw
                            @Suppress("UNCHECKED_CAST")
                            cleanFrames(raw as? Array<StackTraceElement>) ?: raw
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook ${clazz.simpleName}.getStackTrace failed: " + t.message)
                }
            }
        }
        Log.i(TAG, "stack cleaner hooks installed: $count")
    }

    // ------------------------------------------------------------------
    // 1. 锁定定位源
    // ------------------------------------------------------------------

    /** `WifiManager.getScanResults()` -> 空列表：真实周边 AP 不再泄露给目标 App。 */
    private fun installWifiScanHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in WifiManager::class.java.declaredMethods) {
                if (method.name != "getScanResults" || method.parameterTypes.isNotEmpty()) continue
                try {
                    hookFn(
                        method,
                        idFor("stealth.wifi", method),
                        hooker { chain ->
                            if (!sourceLockActive()) return@hooker chain.proceed()
                            when (EnvPlaybackHooks.resolveMode()) {
                                EnvSpoofMode.OFF -> chain.proceed()
                                EnvSpoofMode.PLAYBACK ->
                                    EnvPlaybackHooks.buildWifiScanResults() ?: Collections.emptyList<Any>()
                                else -> Collections.emptyList<Any>()
                            }
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook WifiManager.getScanResults failed: " + t.message)
                }
            }
            Log.i(TAG, "wifi scan lock hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install wifi scan hooks failed", t)
        }
    }

    /** 基站：`getAllCellInfo` / `getNeighboringCellInfo` -> 空，`getCellLocation` -> null；含小米模糊定位。 */
    private fun installCellHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in TelephonyManager::class.java.declaredMethods) {
                if (method.parameterTypes.isNotEmpty()) continue
                val mode = when (method.name) {
                    "getAllCellInfo", "getNeighboringCellInfo" -> 1
                    "getCellLocation" -> 2
                    "getBlurryCellInfos" -> 1 // 小米 HyperOS 模糊定位（若存在于该类）
                    else -> 0
                }
                if (mode == 0) continue
                try {
                    hookFn(
                        method,
                        idFor("stealth.cell", method),
                        hooker { chain ->
                            if (!sourceLockActive()) return@hooker chain.proceed()
                            val envMode = EnvPlaybackHooks.resolveMode()
                            if (envMode == EnvSpoofMode.OFF) return@hooker chain.proceed()
                            when (mode) {
                                // 基站列表（getAllCellInfo / getNeighboringCellInfo / MIUI 模糊基站）
                                1 -> if (envMode == EnvSpoofMode.PLAYBACK) {
                                    EnvPlaybackHooks.buildCellInfoList() ?: Collections.emptyList<Any>()
                                } else {
                                    Collections.emptyList<Any>()
                                }
                                // getCellLocation：回放时按主服务小区构造 GsmCellLocation，拿不到则 null
                                else -> if (envMode == EnvSpoofMode.PLAYBACK) {
                                    EnvPlaybackHooks.buildCellLocation()
                                } else {
                                    null
                                }
                            }
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook TelephonyManager." + method.name + " failed: " + t.message)
                }
            }

            // 小米把模糊定位放在独立类里，类不存在就跳过（不是错误）。
            val miuiClass = runCatching {
                Class.forName("android.telephony.MiuiTelephonyManager")
            }.getOrNull()
            if (miuiClass != null) {
                for (method in miuiClass.declaredMethods) {
                    if (method.name != "getBlurryCellInfos" || method.parameterTypes.isNotEmpty()) continue
                    try {
                        hookFn(
                            method,
                            idFor("stealth.cell.miui", method),
                            hooker { chain ->
                                if (!sourceLockActive()) return@hooker chain.proceed()
                                when (EnvPlaybackHooks.resolveMode()) {
                                    EnvSpoofMode.OFF -> chain.proceed()
                                    EnvSpoofMode.PLAYBACK ->
                                        EnvPlaybackHooks.buildCellInfoList() ?: Collections.emptyList<Any>()
                                    else -> Collections.emptyList<Any>()
                                }
                            },
                        )
                        count++
                    } catch (t: Throwable) {
                        Log.w(TAG, "hook MiuiTelephonyManager.getBlurryCellInfos failed: " + t.message)
                    }
                }
            }
            Log.i(TAG, "cell lock hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install cell hooks failed", t)
        }
    }

    /**
     * 小米 HyperOS 的模糊定位管理器（geoshift 提到的 `MiuiBlurLocationManager`）。
     *
     * 它和 `MiuiTelephonyManager.getBlurryCellInfos` 是两条独立通道：
     * 前者返回模糊后的 `Location`，部分国内 App 会直接用它做粗定位。
     * 类不存在（非小米 / 旧版本）就静默跳过，不算失败。
     */
    private fun installMiuiBlurLocationHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        val classNames = listOf(
            "android.location.MiuiBlurLocationManager",
            "miui.location.MiuiBlurLocationManager",
        )
        var count = 0
        for (className in classNames) {
            val clazz = runCatching { Class.forName(className) }.getOrNull() ?: continue
            for (method in clazz.declaredMethods) {
                val returnsLocation = method.name == "getLastLocation" ||
                    method.name == "getLastLocationWithIntent"
                // 只吞返回 void 的注册方法：若方法有返回值（token/request 对象），
                // 返回 null 可能让调用方 NPE。
                val isRequest = method.returnType == Void.TYPE && (
                    method.name.startsWith("requestLocationUpdates") ||
                        method.name.startsWith("requestBlurLocation")
                    )
                if (!returnsLocation && !isRequest) continue
                try {
                    hookFn(
                        method,
                        idFor("stealth.miui.blur", method),
                        hooker { chain ->
                            if (!sourceLockActive()) return@hooker chain.proceed()
                            // 模糊定位同样属于「真实周边环境」，模拟期间一律抹掉。
                            null
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook $className.${method.name} failed: " + t.message)
                }
            }
        }
        if (count > 0) Log.i(TAG, "miui blur location hooks installed: $count")
    }

    /** BLE：`BluetoothLeScanner.startScan(...)` 直接吞掉，不产生真实扫描。 */
    private fun installBleHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            val scanner = runCatching {
                Class.forName("android.bluetooth.le.BluetoothLeScanner")
            }.getOrNull() ?: run {
                Log.i(TAG, "BluetoothLeScanner not present, skip BLE lock")
                return
            }
            var count = 0
            for (method in scanner.declaredMethods) {
                if (method.name != "startScan") continue
                try {
                    hookFn(
                        method,
                        idFor("stealth.ble", method),
                        hooker { chain ->
                            if (!sourceLockActive()) return@hooker chain.proceed()
                            // 部分 ROM 的 startScan 重载返回 int 状态码，返回 null 会拆箱崩溃。
                            method.primitiveDefault()
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook BluetoothLeScanner.startScan failed: " + t.message)
                }
            }
            Log.i(TAG, "BLE lock hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install BLE hooks failed", t)
        }
    }

    /**
     * 原始 GNSS 观测 / 导航电文：注册请求直接吞掉，并记住回调，
     * 让 App 后续的 unregister 也走空操作（否则系统抛「未注册」异常）。
     */
    private fun installRawGnssHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in LocationManager::class.java.declaredMethods) {
                val isMeasure = method.name == "registerGnssMeasurementsCallback" ||
                    method.name == "unregisterGnssMeasurementsCallback"
                val isNav = method.name == "registerGnssNavigationMessageCallback" ||
                    method.name == "unregisterGnssNavigationMessageCallback"
                if (!isMeasure && !isNav) continue
                val registering = method.name.startsWith("register")
                val swallowed = if (isMeasure) swallowedMeasurements else swallowedNavMessages
                try {
                    hookFn(
                        method,
                        idFor("stealth.gnss", method),
                        hooker { chain ->
                            if (!sourceLockActive()) return@hooker chain.proceed()
                            // 回调参数在所有重载里都在最后一位（前面是 Executor / Handler）。
                            val callback = chain.args.lastOrNull()
                            if (registering) {
                                if (callback != null) swallowed.add(callback)
                                // registerGnssMeasurementsCallback 的 boolean / Criteria 重载
                                // 分别返回 boolean / int，返回 null 会拆箱崩溃。
                                return@hooker method.primitiveDefault()
                            }
                            if (callback != null && swallowed.remove(callback)) return@hooker null
                            chain.proceed()
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook LocationManager." + method.name + " failed: " + t.message)
                }
            }
            Log.i(TAG, "raw GNSS lock hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install raw GNSS hooks failed", t)
        }
    }

    // ------------------------------------------------------------------
    // 2. Mock 痕迹抹除
    // ------------------------------------------------------------------

    private fun installMockTraceHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        installAppOpsHooks(hookFn)
        installSecureSettingsHooks(hookFn)
        installLocationExtrasHooks(hookFn)
    }

    /** `AppOpsManager.checkOp*` 命中 OP_MOCK_LOCATION / "mock_location" 一律报 MODE_DEFAULT。 */
    private fun installAppOpsHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            val names = setOf("checkOp", "checkOpNoThrow", "unsafeCheckOp", "checkOpUnchecked")
            for (method in AppOpsManager::class.java.declaredMethods) {
                if (method.name !in names) continue
                // 只处理返回 int 的查询型重载；noteOp 之类语义是「记录并返回」，
                // 改它会让系统记账失真，这里一律不碰。
                if (method.returnType != Int::class.javaPrimitiveType) continue
                try {
                    hookFn(
                        method,
                        idFor("stealth.appops", method),
                        hooker { chain ->
                            if (!simulating()) return@hooker chain.proceed()
                            val opInt = chain.args.firstOrNull { it is Int } as? Int
                            val opName = chain.args.firstOrNull { it is String } as? String
                            val isMockOp = opInt == OP_MOCK_LOCATION ||
                                opName == "mock_location" ||
                                opName == "android:mock_location"
                            if (!isMockOp) return@hooker chain.proceed()
                            AppOpsManager.MODE_DEFAULT
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook AppOpsManager." + method.name + " failed: " + t.message)
                }
            }
            Log.i(TAG, "AppOps mock-trace hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install AppOps hooks failed", t)
        }
    }

    /** `Settings.Secure.getString/getInt(ContentResolver, "mock_location")` -> "0" / 0。 */
    private fun installSecureSettingsHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in Settings.Secure::class.java.declaredMethods) {
                if (method.name != "getString" && method.name != "getInt") continue
                val params = method.parameterTypes
                if (params.size < 2) continue
                if (params[0] != ContentResolver::class.java) continue
                val returnsInt = method.returnType == Int::class.javaPrimitiveType
                try {
                    hookFn(
                        method,
                        idFor("stealth.secure", method),
                        hooker { chain ->
                            if (!simulating()) return@hooker chain.proceed()
                            val key = chain.args.getOrNull(1) as? String
                                ?: return@hooker chain.proceed()
                            if (key != "mock_location") return@hooker chain.proceed()
                            if (returnsInt) 0 else "0"
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook Settings.Secure." + method.name + " failed: " + t.message)
                }
            }
            Log.i(TAG, "Settings.Secure mock-trace hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install Settings.Secure hooks failed", t)
        }
    }

    /** `Location.getExtras()`：返回一份去掉 mock 键的副本（不改动系统持有的原对象）。 */
    private fun installLocationExtrasHooks(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            var count = 0
            for (method in Location::class.java.declaredMethods) {
                if (method.name != "getExtras" || method.parameterTypes.isNotEmpty()) continue
                try {
                    hookFn(
                        method,
                        idFor("stealth.extras", method),
                        hooker { chain ->
                            val result = chain.proceed()
                            if (!simulating()) return@hooker result
                            val extras = result as? Bundle ?: return@hooker result
                            val dirty = extras.containsKey("mockLocation") ||
                                extras.containsKey("isMock") ||
                                extras.containsKey("mockProvider")
                            if (!dirty) return@hooker result
                            val sanitized = Bundle(extras)
                            sanitized.remove("mockLocation")
                            sanitized.remove("isMock")
                            sanitized.remove("mockProvider")
                            sanitized
                        },
                    )
                    count++
                } catch (t: Throwable) {
                    Log.w(TAG, "hook Location.getExtras failed: " + t.message)
                }
            }
            Log.i(TAG, "Location extras mock-trace hooks installed: $count")
        } catch (t: Throwable) {
            Log.e(TAG, "install Location extras hooks failed", t)
        }
    }
}

/**
 * 加固壳延迟补装：真实 DEX / 地图 SDK 在 `attachBaseContext` 之后才解壳，
 * 只在 `onPackageReady` 装一次会漏勾。
 *
 * 所有 installer 都用稳定 hook id（方法名 + 参数类型），重复安装时框架原子替换旧 hook，
 * 所以重复调用是安全的；`armed` 只保证每一代模块只排一次。
 */
internal object LateArmHooks {

    private const val TAG = "GhostRunStealth"

    private val DELAYS_MS = longArrayOf(1_500L, 5_000L, 15_000L, 45_000L)

    @Volatile
    private var armed = false

    private val handler: Handler by lazy { Handler(Looper.getMainLooper()) }

    fun arm(installer: () -> Unit) {
        if (armed) return
        armed = true
        for (delay in DELAYS_MS) {
            handler.postDelayed({
                runCatching { installer() }
                    .onFailure { Log.w(TAG, "late arm reinstall failed: " + it.message) }
            }, delay)
        }
        Log.i(TAG, "late arm scheduled: " + DELAYS_MS.joinToString())
    }

    /** 热重载新代接管后允许重新排一次（旧代的 delayed 任务不会再进新代）。 */
    fun reset() {
        armed = false
    }
}

/**
 * 缺失 Hook 入口名单。
 *
 * 反射 Hook 在部分 ROM / 加固壳上会找不到方法或注册失败；逐条 warn 在 logcat 里
 * 很难一眼看出「这台机器到底少了几条」。这里按 hook id 去重收集，安装结束后
 * 用一行汇总写进日志，用户导诊断时能直接定位兼容性问题。
 */
internal object HookReport {

    private const val MAX_IDS = 40
    private val failed = LinkedHashSet<String>()

    fun recordFailure(id: String) {
        synchronized(failed) {
            if (failed.size < MAX_IDS) failed.add(id)
        }
    }

    fun logSummary(tag: String) {
        val list = synchronized(failed) { failed.toList() }
        if (list.isEmpty()) {
            Log.i(tag, "hook summary: all entries installed")
        } else {
            Log.w(tag, "hook summary: missing ${list.size} -> " + list.joinToString(", "))
        }
    }
}
