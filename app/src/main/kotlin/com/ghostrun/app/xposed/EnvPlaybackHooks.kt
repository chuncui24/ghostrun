package com.ghostrun.app.xposed

import android.net.wifi.ScanResult
import android.os.SystemClock
import android.telephony.gsm.GsmCellLocation
import android.util.Log
import com.ghostrun.core.env.EnvCell
import com.ghostrun.core.env.EnvSpoofMode
import com.ghostrun.core.env.EnvWifiAp
import com.ghostrun.core.env.EnvWire

/**
 * #161：Wi-Fi / 基站环境回放器（运行在目标进程内）。
 *
 * 载荷由 GhostRun 服务按「当前路线位置」用 `EnvPlayback.resolve` 插值好后下发，
 * 经 `StepProvider` bundle / `RemotePreferences` 到达这里；这里只负责把 core 快照
 * 还原成 Android 的 [ScanResult] / `CellInfo` / `CellLocation` 对象。
 *
 * 模式语义：
 * - `OFF`：透传目标 App 真实扫描结果；
 * - `BLIND`：空扫描 / 空基站（全盲）；
 * - `PLAYBACK`：回放下发快照；没有快照时回退 `BLIND`，绝不凭空伪造 BSSID / CellIdentity。
 */
internal object EnvPlaybackHooks {

    private const val TAG = "GhostRunEnvPlayback"
    private const val STALE_MS = 15_000L

    /** 未收到任何载荷时的安全默认：清空致盲（与旧版行为一致，不泄露真实环境）。 */
    @Volatile
    private var mode: EnvSpoofMode = EnvSpoofMode.BLIND

    @Volatile
    private var updatedAtMs: Long = 0L

    @Volatile
    private var wifis: List<EnvWifiAp> = emptyList()

    @Volatile
    private var cells: List<EnvCell> = emptyList()

    @Volatile
    private var lastCellBuildWarnAt: Long = 0L

    /** 由模块同步线程调用：空载荷回退 `BLIND`（不漏真实扫描）。 */
    fun applyWire(raw: String?) {
        if (raw.isNullOrBlank()) {
            mode = EnvSpoofMode.BLIND
            updatedAtMs = System.currentTimeMillis()
            wifis = emptyList()
            cells = emptyList()
            return
        }
        val wire = EnvWire.decode(raw) ?: run {
            mode = EnvSpoofMode.BLIND
            updatedAtMs = System.currentTimeMillis()
            wifis = emptyList()
            cells = emptyList()
            return
        }
        mode = wire.mode
        updatedAtMs = wire.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        wifis = wire.wifis
        cells = wire.cells
    }

    fun resolveMode(): EnvSpoofMode {
        val m = mode
        if (m == EnvSpoofMode.OFF) return EnvSpoofMode.OFF
        if (m == EnvSpoofMode.PLAYBACK) {
            if (wifis.isEmpty() && cells.isEmpty()) return EnvSpoofMode.BLIND
            if (System.currentTimeMillis() - updatedAtMs > STALE_MS) return EnvSpoofMode.BLIND
        }
        return m
    }

    fun buildWifiScanResults(): List<ScanResult>? {
        if (resolveMode() != EnvSpoofMode.PLAYBACK) return null
        val list = wifis
        if (list.isEmpty()) return null
        val out = ArrayList<ScanResult>(list.size)
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        list.forEach { w ->
            val sr = runCatching {
                ScanResult::class.java.getDeclaredConstructor().newInstance()
            }.getOrNull() ?: return@forEach
            @Suppress("DEPRECATION")
            run {
                sr.SSID = w.ssid
                sr.BSSID = w.bssid
                sr.frequency = w.frequency
                sr.level = w.rssi.coerceIn(-99, -20)
                sr.timestamp = nowNanos
            }
            out.add(sr)
        }
        return out
    }

    fun buildCellInfoList(): List<Any>? {
        if (resolveMode() != EnvSpoofMode.PLAYBACK) return null
        val list = cells
        if (list.isEmpty()) return null
        val out = ArrayList<Any>(list.size)
        for (c in list) {
            val info = buildCellInfo(c)
            if (info != null) out.add(info)
        }
        if (out.isEmpty() && list.isNotEmpty()) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastCellBuildWarnAt > 10_000L) {
                lastCellBuildWarnAt = now
                Log.w(TAG, "failed to construct fake CellInfo from ${list.size} anchors")
            }
            return null
        }
        return out
    }

    fun buildCellLocation(): Any? {
        if (resolveMode() != EnvSpoofMode.PLAYBACK) return null
        val serving = cells.firstOrNull {
            it.registered && (it.type == "GSM" || it.type == "WCDMA")
        } ?: return null
        val lac = serving.lac ?: return null
        val cid = serving.cid?.toInt() ?: return null
        return runCatching {
            val loc = GsmCellLocation()
            // Android 公开 SDK 里 getter 可见、setter 是 @hide，用反射写入 lac / cid。
            runCatching {
                GsmCellLocation::class.java
                    .getMethod("setLac", Int::class.javaPrimitiveType)
                    .invoke(loc, lac)
            }
            runCatching {
                GsmCellLocation::class.java
                    .getMethod("setCid", Int::class.javaPrimitiveType)
                    .invoke(loc, cid)
            }
            runCatching {
                GsmCellLocation::class.java.getDeclaredField("mLac").apply { isAccessible = true }.set(loc, lac)
            }
            runCatching {
                GsmCellLocation::class.java.getDeclaredField("mCid").apply { isAccessible = true }.set(loc, cid)
            }
            loc
        }.getOrNull()
    }

    private fun buildCellInfo(c: EnvCell): Any? = when (c.type) {
        "LTE" -> buildLte(c)
        "GSM" -> buildGsm(c)
        "WCDMA" -> buildWcdma(c)
        else -> null
    }

    private fun buildLte(c: EnvCell): Any? {
        val identity = constructIdentity(
            "android.telephony.CellIdentityLte",
            intArrayOf(c.mcc ?: 0, c.mnc ?: 0, c.cid?.toInt() ?: -1, c.pci ?: -1, c.lac ?: -1, c.arfcn ?: 0, 0, 0),
        ) ?: return null
        val signal = constructSignalStrength(
            "android.telephony.CellSignalStrengthLte",
            intArrayOf(c.dbm, c.dbm, -1, Int.MAX_VALUE, 0),
            mapOf("mRsrp" to c.dbm, "mRssi" to c.dbm, "mRsrq" to -1),
        ) ?: return null
        return wrapCellInfo("android.telephony.CellInfoLte", "mCellIdentityLte", identity, "mCellSignalStrengthLte", signal, c.registered)
    }

    private fun buildGsm(c: EnvCell): Any? {
        val identity = constructIdentity(
            "android.telephony.CellIdentityGsm",
            intArrayOf(c.mcc ?: 0, c.mnc ?: 0, c.lac ?: -1, c.cid?.toInt() ?: -1, c.arfcn ?: 0, c.pci ?: 0),
        ) ?: return null
        val signal = constructSignalStrength(
            "android.telephony.CellSignalStrengthGsm",
            intArrayOf(c.dbm, 99, 0),
            mapOf("mRssi" to c.dbm, "mBitErrorRate" to 99, "mTimingAdvance" to 0),
        ) ?: return null
        return wrapCellInfo("android.telephony.CellInfoGsm", "mCellIdentityGsm", identity, "mCellSignalStrengthGsm", signal, c.registered)
    }

    private fun buildWcdma(c: EnvCell): Any? {
        val identity = constructIdentity(
            "android.telephony.CellIdentityWcdma",
            intArrayOf(c.mcc ?: 0, c.mnc ?: 0, c.lac ?: -1, c.cid?.toInt() ?: -1, c.pci ?: -1, c.arfcn ?: 0, 0, 0),
        ) ?: return null
        val signal = constructSignalStrength(
            "android.telephony.CellSignalStrengthWcdma",
            intArrayOf(c.dbm, 99, c.dbm, 0),
            mapOf("mRssi" to c.dbm, "mRscp" to c.dbm, "mEcNo" to 0, "mBitErrorRate" to 99),
        ) ?: return null
        return wrapCellInfo("android.telephony.CellInfoWcdma", "mCellIdentityWcdma", identity, "mCellSignalStrengthWcdma", signal, c.registered)
    }

    /**
     * 从全 int 参数的构造器里挑参数最多的一个（不同 Android 版本构造器签名不同：
     * 有 4/5 参数的旧签名，也有带 ARFCN / 带宽的新签名），按参数个数截取前缀默认值。
     */
    private fun constructIdentity(className: String, args: IntArray): Any? = runCatching {
        val cls = Class.forName(className)
        val ctors = cls.declaredConstructors
            .filter { ctor ->
                ctor.parameterTypes.isNotEmpty() &&
                    ctor.parameterTypes.all { it == Integer.TYPE } &&
                    ctor.parameterTypes.size <= args.size
            }
            .sortedByDescending { it.parameterTypes.size }
        for (ctor in ctors) {
            val actual = args.copyOf(ctor.parameterTypes.size).map { it as Any }.toTypedArray()
            val inst = runCatching {
                ctor.isAccessible = true
                ctor.newInstance(*actual)
            }.getOrNull()
            if (inst != null) return@runCatching inst
        }
        null
    }.getOrNull()

    private fun constructSignalStrength(
        className: String,
        ctorArgs: IntArray,
        fields: Map<String, Int>,
    ): Any? = runCatching {
        val cls = Class.forName(className)
        // 优先无参构造 + 反射写字段（getDbm() 直接读 mRsrp/mRssi 等字段）
        val noArg = cls.declaredConstructors.firstOrNull { it.parameterTypes.isEmpty() }
        if (noArg != null) {
            noArg.isAccessible = true
            val inst = noArg.newInstance()
            var wrote = false
            for ((name, value) in fields) {
                if (setField(inst, name, value)) wrote = true
            }
            if (wrote) return@runCatching inst
        }
        val intCtor = cls.declaredConstructors
            .filter { it.parameterTypes.isNotEmpty() && it.parameterTypes.all { p -> p == Integer.TYPE } && it.parameterTypes.size <= ctorArgs.size }
            .sortedByDescending { it.parameterTypes.size }
            .firstOrNull()
        if (intCtor != null) {
            intCtor.isAccessible = true
            val actual = ctorArgs.copyOf(intCtor.parameterTypes.size).map { it as Any }.toTypedArray()
            return@runCatching intCtor.newInstance(*actual)
        }
        null
    }.getOrNull()

    private fun wrapCellInfo(
        className: String,
        identityField: String,
        identity: Any,
        signalField: String,
        signal: Any,
        registered: Boolean,
    ): Any? = runCatching {
        val cls = Class.forName(className)
        val noArg = cls.declaredConstructors.firstOrNull { it.parameterTypes.isEmpty() } ?: return@runCatching null
        noArg.isAccessible = true
        val info = noArg.newInstance()
        if (!setField(info, identityField, identity)) return@runCatching null
        if (!setField(info, signalField, signal)) return@runCatching null
        setField(info, "mRegistered", registered)
        setField(info, "mTimeStamp", SystemClock.elapsedRealtimeNanos())
        setField(info, "mTimeStampType", 2) // TIMESTAMP_TYPE_ELAPSED_REALTIME_NANOS
        info
    }.getOrNull()

    private fun setField(obj: Any, name: String, value: Any?): Boolean {
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            val field = runCatching { cls!!.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                return runCatching {
                    field.isAccessible = true
                    field.set(obj, value)
                    true
                }.getOrDefault(false)
            }
            cls = cls.superclass
        }
        return false
    }
}