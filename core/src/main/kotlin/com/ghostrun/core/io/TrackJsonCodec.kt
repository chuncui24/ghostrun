package com.ghostrun.core.io

import com.ghostrun.core.env.EnvJson
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.route.TrackProfile
import com.ghostrun.core.sim.PathJitterSide
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 路线 JSON 编解码。
 *
 * 兼容 fuckschoolrun / GoGoGo 的共享路线格式，这样编辑器导出的路线
 * 可以直接被手机端导入，反之亦然。
 *
 * 坐标字段刻意写成双份（bd09 + wgs84）：手机端注入必须用 WGS-84，
 * 地图展示用 BD-09。只存一份会在转换时引入误差。
 */
data class TrackLibraryDecodeResult(
    val library: TrackLibrary,
    val totalEntries: Int,
    val parsedEntries: Int,
    val invalidEntries: Int,
)

object TrackJsonCodec {

    const val FORMAT_VERSION = 1

    fun encode(track: Track, stripEnvAnchors: Boolean = false): String =
        encodeObject(track, stripEnvAnchors).toString(2)

    /** 把单条路线编码成 JSONObject（供单条 encode 与库 encode 复用）。 */
    fun encodeObject(track: Track, stripEnvAnchors: Boolean = false): JSONObject {
        val root = JSONObject()
        root.put("formatVersion", FORMAT_VERSION)
        root.put("id", track.id)
        root.put("name", track.name)
        root.put("loop", track.loop)
        root.put("createdAt", track.createdAt)
        root.put("pointCount", track.points.size)
        root.put("lengthMeters", track.lengthMeters())

        val arr = JSONArray()
        for (p in track.points) {
            val o = JSONObject()
                .put("wgsLat", p.lat)
                .put("wgsLng", p.lng)
                .put("alt", p.alt)
            // 环境锚点稀疏挂在点上：没有锚点的旧数据编码结果与以前逐字节一致。
            // stripEnvAnchors = 导出 / 分享时的隐私选项：剥离 BSSID 与基站标识。
            val env = p.env
            if (!stripEnvAnchors && env != null && !env.isEmpty()) {
                o.put("env", EnvJson.encodeAnchor(env))
            }
            arr.put(o)
        }
        root.put("points", arr)
        // 路线级模拟参数：只有带了 profile 才写，且只写有值的字段。
        // 旧数据（无 profile）编码结果与以前逐字节一致。
        track.profile?.let { profile ->
            val p = JSONObject()
            profile.loopCount?.let { p.put("loopCount", it) }
            profile.pathJitterMeters?.let { p.put("pathJitterMeters", it) }
            profile.pathJitterSide?.let { p.put("pathJitterSide", it.name) }
            profile.altitudeJitterMeters?.let { p.put("altitudeJitterMeters", it) }
            profile.gnssSatelliteJitterRatio?.let { p.put("gnssSatelliteJitterRatio", it) }
            root.put("profile", p)
        }
        return root
    }

    /**
     * 解析路线。
     *
     * 字段名做了大量别名兼容，因为上游工具的导出格式并不统一：
     * 点坐标可能是 bdLat/bdLng、lat/lng、latitude/longitude、gpsLat/gpsLng。
     */
    fun decode(json: String): Track = decodeObject(JSONObject(json.stripBom()))

    /** 去掉 UTF-8 BOM：Windows 记事本等工具存过的文件会带，`JSONObject` 不认。 */
    private fun String.stripBom(): String = if (startsWith("\uFEFF")) substring(1) else this

    /** 从 JSONObject 解析单条路线。 */
    fun decodeObject(root: JSONObject): Track {
        val points = when (val raw = root.opt("points")) {
            is JSONArray -> decodePoints(raw)
            else -> throw IllegalArgumentException("missing or invalid 'points' array")
        }

        return Track(
            id = root.optStringOrNull("id").orEmpty().ifBlank { Track.defaultId() },
            name = root.optStringOrNull("name").orEmpty().ifBlank { "未命名路线" },
            points = points,
            loop = root.optBoolean("loop", true),
            createdAt = root.optLong("createdAt", 0L),
            profile = decodeProfile(root),
        )
    }

    fun decodeFile(file: File): Track = decode(file.readText(Charsets.UTF_8))

    /**
     * 原子写盘：先写同目录临时文件，再原子改名覆盖。
     *
     * 直接 `file.writeText()` 时，进程被杀 / 磁盘满 / 请求被中断都会留下半截 JSON；
     * 而读侧（[decodeFile] 的调用方）一律把解析失败当成「这条路线不存在」，
     * 于是用户会看到路线凭空消失且没有任何提示。临时文件 + ATOMIC_MOVE 保证
     * 目标文件要么是旧的完整内容，要么是新的完整内容。
     */
    fun encodeToFile(track: Track, file: File) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeText(encode(track), Charsets.UTF_8)
            try {
                java.nio.file.Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                // 少数文件系统不支持原子改名：退化成普通覆盖（仍然先写完整临时文件）
                java.nio.file.Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
    }

    /**
     * 编码多路线库。
     *
     * 结构：`{"version":1,"activeTrackId": <id|null>, "tracks":[<单条 track 对象>...]}`。
     * 每条 track 复用 [encodeObject] 的同构字段，单条与库共用一套点位格式。
     */
    fun encodeLibrary(library: TrackLibrary, stripEnvAnchors: Boolean = false): String {
        val root = JSONObject()
        root.put("version", FORMAT_VERSION)
        if (library.activeTrackId != null) {
            root.put("activeTrackId", library.activeTrackId)
        } else {
            root.put("activeTrackId", JSONObject.NULL)
        }
        val arr = JSONArray()
        for (t in library.tracks) {
            arr.put(encodeObject(t, stripEnvAnchors))
        }
        root.put("tracks", arr)
        return root.toString(2)
    }

    /**
     * 解码多路线库。
     *
     * - 根含 `tracks` 数组：逐条解析，非法条目跳过；
     * - 否则若像单条路线（含 `points`）：包成只含一条的库（兼容旧版 `track_json` 迁移）；
     * - 空白输入返回空库。
     */
    fun decodeLibrary(json: String): TrackLibrary = decodeLibraryChecked(json).library

    /**
     * 与 [decodeLibrary] 同一套宽松解析，但把原始条目数、成功数与失败数交回调用方。
     *
     * 备份必须用这个入口：普通路线列表可以跳过一条坏路线，但备份若静默少一条，
     * 恢复时就会把本地整库换成残缺副本（P1-11）。调用方按 [invalidEntries] 决定拒绝。
     */
    fun decodeLibraryChecked(json: String): TrackLibraryDecodeResult {
        if (json.isBlank()) return TrackLibraryDecodeResult(TrackLibrary(), 0, 0, 0)
        val root = JSONObject(json.stripBom())

        val tracksArr = root.optJSONArray("tracks")
        if (tracksArr != null) {
            val tracks = ArrayList<Track>(tracksArr.length())
            var parsed = 0
            var invalid = 0
            for (i in 0 until tracksArr.length()) {
                val o = tracksArr.optJSONObject(i)
                if (o == null) {
                    invalid++
                    continue
                }
                try {
                    tracks.add(decodeObject(o))
                    parsed++
                } catch (_: Throwable) {
                    // 普通列表仍跳过损坏条目；计数交给严格调用方判断。
                    invalid++
                }
            }
            // 缺失或 JSONObject.NULL 都视为未选中；Android 的 optString 会把 NULL 读成 "null"。
            val active = root.optStringOrNull("activeTrackId")?.takeIf { it.isNotBlank() }
            return TrackLibraryDecodeResult(
                TrackLibrary(tracks, active).normalized(),
                totalEntries = tracksArr.length(),
                parsedEntries = parsed,
                invalidEntries = invalid,
            )
        }

        // 兼容：整体就是一个单条路线对象
        val single = decodeObject(root)
        return TrackLibraryDecodeResult(TrackLibrary(listOf(single), single.id), 1, 1, 0)
    }

    private fun decodePoints(arr: JSONArray): List<TrackPoint> {
        val out = ArrayList<TrackPoint>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val lat = firstDouble(o, "wgsLat", "gpsLat", "latitude", "lat", "bdLat")
            val lng = firstDouble(o, "wgsLng", "gpsLng", "longitude", "lng", "bdLng")
            if (lat == null || lng == null) continue
            if (!isValidCoordinate(lat, lng)) continue
            val env = o.optJSONObject("env")?.let { runCatching { EnvJson.decodeAnchor(it) }.getOrNull() }
            out.add(TrackPoint(lat, lng, o.optDouble("alt", 0.0), env))
        }
        return out
    }

    /**
     * 解析路线级模拟参数（PR-A）。
     *
     * 兼容策略，原则是「坏字段不拖垮整条路线」：
     * - 没有 `profile` 字段（旧数据）或不是对象 → `null`（完全用全局设置）；
     * - 单个字段缺失 / 类型不对 / 非法枚举名 / 非有限数 → 该字段 `null`（该项回退全局）；
     * - 全部字段都无效时仍返回 `TrackProfile()`，调用方用 [TrackProfile.isEmpty] 判断即可。
     */
    private fun decodeProfile(root: JSONObject): TrackProfile? {
        val obj = root.optJSONObject("profile") ?: return null
        val side = obj.optStringOrNull("pathJitterSide")
            ?.let { name -> PathJitterSide.entries.firstOrNull { it.name == name } }
        return TrackProfile(
            loopCount = obj.optFiniteDouble("loopCount")?.toInt(),
            pathJitterMeters = obj.optFiniteDouble("pathJitterMeters"),
            pathJitterSide = side,
            altitudeJitterMeters = obj.optFiniteDouble("altitudeJitterMeters"),
            gnssSatelliteJitterRatio = obj.optFiniteDouble("gnssSatelliteJitterRatio"),
        )
    }

    /** 读取一个有限双精度值：缺失、null、类型错误、NaN/Inf 一律返回 null。 */
    private fun JSONObject.optFiniteDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    private fun firstDouble(o: JSONObject, vararg keys: String): Double? {
        for (k in keys) {
            if (o.has(k) && !o.isNull(k)) {
                val v = o.optDouble(k, Double.NaN)
                if (!v.isNaN()) return v
            }
        }
        return null
    }

    /**
     * 坐标合法性检查。
     *
     * 这是需求 1「路线录制点偏移到 (0,0)」的防线：录制逻辑一旦出错，
     * 会写出 (0,0) 这种点，导入时必须挡住，否则模拟会从大西洋开始跑。
     */
    fun isValidCoordinate(lat: Double, lng: Double): Boolean {
        if (lat.isNaN() || lng.isNaN()) return false
        if (lat < -90.0 || lat > 90.0) return false
        if (lng < -180.0 || lng > 180.0) return false
        // (0,0) 是几内亚湾，真实路线不可能落在这里
        if (Math.abs(lat) < 1e-6 && Math.abs(lng) < 1e-6) return false
        return true
    }
}
