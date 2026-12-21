package com.ghostrun.app.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.data.SettingsStore
import com.ghostrun.app.xposed.ScopeTargets

/**
 * 跨进程运动状态与步数提供者。
 * 供 LSPosed 模块（在目标进程如 com.yunzhi.tiyu 中）低延迟、跨沙箱获取 GhostRun 的实时模拟步数、步频与运行状态。
 */
class StepProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    /**
     * 按方法名校验调用方权限：
     * - `METHOD_GET_SIM_STATE`：仅允许本应用及当前 `ScopeTargets.effective(store)` 内的目标；
     *   用户取消授权的预设/自定义应用一律拒绝，不再无条件放行预设包名。
     * - `METHOD_GET_SCOPE_TARGETS`：额外允许已被取消的预设包名拿到空列表（`targets=[]`），
     *   避免模块把拒绝误判为 Provider 不可用而回退到编译期预设。
     *
     * 调用方为 null 时（极少数 ROM 不给 attribution）一律拒绝。
     */
    private fun isCallerAllowed(method: String, ctx: Context, caller: String?): Boolean {
        val effective = ScopeTargets.effective(SettingsStore(ctx))
        return when (method) {
            METHOD_GET_SCOPE_TARGETS -> ScopeTargets.isCallerAllowedForScopeQuery(
                caller = caller,
                selfPackage = ctx.packageName,
                effectiveTargets = effective,
            )
            else -> ScopeTargets.isCallerAllowedForSimState(
                caller = caller,
                selfPackage = ctx.packageName,
                effectiveTargets = effective,
            )
        }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val bundle = Bundle()
        val ctx = context ?: return bundle
        val caller = callingPackage
        val allowed = try {
            isCallerAllowed(method, ctx, caller)
        } catch (_: Throwable) {
            false
        }
        if (!allowed) {
            // Provider 是 exported 的（目标进程里的 LSPosed 模块要跨沙箱读它），
            // 不做调用方校验就等于把「用户正在用模拟定位」广播给全机任何应用。
            if (method == METHOD_GET_SIM_STATE) {
                // 显式标明被拒（区别于进程未起/Provider 不可用），阻止模块回退 RemotePreferences/Settings.Global。
                bundle.putBoolean(KEY_DENIED, true)
            }
            android.util.Log.w(TAG, "rejected call($method) from $caller")
            return bundle
        }
        val prefs = ctx.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)

        when (method) {
            METHOD_GET_SIM_STATE -> {
                val store = SettingsStore(ctx)
                val running = prefs.getBoolean(SettingsStore.KEY_RUNNING, false)
                val paused = prefs.getBoolean(SettingsStore.KEY_PAUSED, false)
                val steps = prefs.getLong(SettingsStore.KEY_STEPS, 0L)
                // 实时步频走运行态键；KEY_CADENCE 是用户配置的基准步频，不能拿来当实时值
                val cadence = prefs.getFloat(SettingsStore.KEY_LIVE_CADENCE, 0f)
                // 实时速度走运行态键：KEY_SPEED 是用户配置的目标速度，
                // CADENCE / LINKED / 限速态下与实际注入的 Location.speed 不一致，
                // 模块据此合成的 $GPRMC 速度也就跟着错。
                val speed = if (running) prefs.getFloat(SettingsStore.KEY_LIVE_SPEED, 0f) else 0f
                val heartRate = prefs.getInt(SettingsStore.KEY_HEART_RATE, 0)

                bundle.putBoolean("running", running)
                bundle.putBoolean("paused", paused)
                bundle.putLong("steps", steps)
                bundle.putFloat("cadence", cadence)
                bundle.putFloat("speed", speed)
                bundle.putInt("heart_rate", heartRate)
                bundle.putString("hr_strategy", store.heartRateStrategy.name)
                bundle.putString("hr_profile", store.heartRateProfile.name)
                bundle.putString("wifi_block", store.wifiBlockMode.name)
                // #161：环境回放载荷（当前路线位置解析后的 Wi-Fi/基站快照），模块据此回放。
                bundle.putString("env_wire", prefs.getString(SettingsStore.KEY_ENV_WIRE, "") ?: "")
                // 状态最后刷新时刻：GhostRun 进程活着但服务被杀时，prefs 里的 running 会
                // 一直是 true，模块据此把过期状态按「已停止」处理，避免幽灵模拟。
                bundle.putLong("updated_at", prefs.getLong(SettingsStore.KEY_SIM_UPDATED_AT, 0L))

                // #75：目标 App 的 GNSS/罗盘伪装需要和注入 Location 同一帧的数据。
                // 坐标用 long 位模式传（Bundle 的 getFloat 会让 39°N 附近产生 ~1m 误差）。
                bundle.putLong("frame_lat_bits", prefs.getLong(SettingsStore.KEY_FRAME_LAT_BITS, 0L))
                bundle.putLong("frame_lng_bits", prefs.getLong(SettingsStore.KEY_FRAME_LNG_BITS, 0L))
                bundle.putFloat("frame_alt", prefs.getFloat(SettingsStore.KEY_FRAME_ALT, 0f))
                bundle.putFloat("frame_bearing", prefs.getFloat(SettingsStore.KEY_FRAME_BEARING, 0f))
                bundle.putInt("satellites", prefs.getInt(SettingsStore.KEY_FRAME_SATELLITES, 0))
                bundle.putFloat("hdop", prefs.getFloat(SettingsStore.KEY_FRAME_HDOP, 0f))
                bundle.putFloat("accuracy", prefs.getFloat(SettingsStore.KEY_FRAME_ACCURACY, 0f))
                bundle.putInt("signal_quality", prefs.getInt(SettingsStore.KEY_FRAME_SIGNAL_QUALITY, 0))
                bundle.putBoolean("fixed", prefs.getBoolean(SettingsStore.KEY_FRAME_FIXED, false))
            }

            // #29：把「生效作用域目标集合」下发给模块，模块在 onPackageReady 里判断
            // 当前包名是否在其中，从而支持用户自定义的包名（不框死预设列表）。
            METHOD_GET_SCOPE_TARGETS -> {
                val store = SettingsStore(ctx)
                val effective = ScopeTargets.effective(store)
                // 最小权限：非本应用仅返回自身是否在授权列表，避免向单一目标 App 枚举其他配置包名；
                // 对已被取消勾选的预设包名返回空列表并置 configured，阻止模块回退预设。
                val visibleTargets = when {
                    caller == ctx.packageName -> ArrayList(effective)
                    caller != null && caller in effective -> arrayListOf(caller)
                    else -> ArrayList()
                }
                bundle.putStringArrayList("targets", visibleTargets)
                // 回传「用户是否显式配置过」。注意：配置为空（一个都不选）时 targets 是空列表，
                // 但 configured=true，模块不能把空列表当成「Provider 不可用」而回退预设。
                bundle.putBoolean("configured", store.scopeConfigured)
            }
        }
        return bundle
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        // 不能用 const：BuildConfig.APPLICATION_ID 不是编译期常量。
        val AUTHORITY: String = BuildConfig.APPLICATION_ID + ".step_provider"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY")
        const val METHOD_GET_SIM_STATE = "get_sim_state"

        /** #29：查询生效作用域目标集合（返回 `targets` 列表 + `configured` 标志）。 */
        const val METHOD_GET_SCOPE_TARGETS = "get_scope_targets"
        const val KEY_DENIED = "denied"

        private const val TAG = "GhostRunStepProvider"
    }
}
