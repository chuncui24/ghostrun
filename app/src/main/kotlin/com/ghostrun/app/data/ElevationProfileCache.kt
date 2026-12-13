package com.ghostrun.app.data

import android.content.Context
import android.util.Log
import com.ghostrun.core.geo.GeoPoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * 海拔剖面本地缓存（离线 DEM 兜底，2026-12-13）。
 *
 * 背景：`OpenMeteoElevationClient` 需要联网，离线时路线只能退回平海拔，
 * 跑山地路线会完全没有爬升。这里把**上一次成功拉到的采样海拔**
 * 按「采样点指纹」落盘，第二次跑同一条路线（或同一几何）时直接复用：
 * - 指纹由 `ElevationSampler.sampleTrack()` 的经纬度（5 位小数）算出，
 *   轨迹点任何一处变动都会换 key，不会把旧路线的剖面套到新路线上（AGENTS §3.4）；
 * - 最多保留 [MAX_ENTRIES] 条，最近使用的排最前，超出淘汰最旧的；
 * - 所有读写都在调用方（海拔请求线程）执行，绝不上主线程；
 * - 读写失败只写日志并返回 null，行为回退到「联网拉 / 平海拔」，不崩。
 */
object ElevationProfileCache {

    private const val TAG = "GhostRunElevationCache"

    private const val FILE_NAME = "elevation-profiles.json"

    /** 最多缓存几条路线；每条最多 100 个 double，体积可忽略。 */
    private const val MAX_ENTRIES = 6

    /**
     * 采样点指纹：经纬度固定 5 位小数（约 1 m）串起来取 hash + 点数。
     *
     * 用固定 Locale，避免小数点被本地化（逗号）后跨语言环境对不上。
     */
    fun fingerprint(samples: List<GeoPoint>): String {
        if (samples.isEmpty()) return ""
        val builder = StringBuilder(samples.size * 16)
        for (point in samples) {
            builder.append(String.format(Locale.US, "%.5f,%.5f;", point.lat, point.lng))
        }
        return Integer.toHexString(builder.toString().hashCode()) + "-" + samples.size
    }

    /** 读取命中指纹的海拔序列；没有缓存 / 文件损坏 / 含非有限值时返回 null。 */
    fun load(context: Context, key: String): List<Double>? {
        if (key.isEmpty()) return null
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.isFile) return null
            val entries = JSONObject(file.readText()).optJSONArray("entries") ?: return null
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                if (entry.optString("key") != key) continue
                val array = entry.optJSONArray("samples") ?: return null
                val samples = ArrayList<Double>(array.length())
                for (j in 0 until array.length()) {
                    val value = array.optDouble(j, Double.NaN)
                    if (!value.isFinite()) return null
                    samples.add(value)
                }
                return samples.ifEmpty { null }
            }
            null
        } catch (t: Throwable) {
            Log.w(TAG, "read cache failed: ${t.message}")
            null
        }
    }

    /** 写入一条缓存（最近使用排最前，最多 [MAX_ENTRIES] 条）。 */
    fun save(context: Context, key: String, samples: List<Double>) {
        if (key.isEmpty() || samples.isEmpty()) return
        if (samples.any { !it.isFinite() }) return
        try {
            val file = File(context.filesDir, FILE_NAME)
            val entries = JSONArray()
            entries.put(
                JSONObject()
                    .put("key", key)
                    .put("savedAt", System.currentTimeMillis())
                    .put("samples", JSONArray(samples)),
            )
            // 保留其它路线的旧缓存（最多 MAX_ENTRIES 条），同 key 的旧记录被新记录顶掉。
            if (file.isFile) {
                runCatching {
                    val old = JSONObject(file.readText()).optJSONArray("entries") ?: return@runCatching
                    for (i in 0 until old.length()) {
                        if (entries.length() >= MAX_ENTRIES) break
                        val entry = old.optJSONObject(i) ?: continue
                        if (entry.optString("key") == key) continue
                        entries.put(entry)
                    }
                }
            }
            val payload = JSONObject().put("entries", entries).toString()
            // 先写临时文件再 rename，避免写到一半被系统杀掉留下半个 JSON。
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(payload)
            if (!tmp.renameTo(file)) {
                file.writeText(payload)
                tmp.delete()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "write cache failed: ${t.message}")
        }
    }
}
