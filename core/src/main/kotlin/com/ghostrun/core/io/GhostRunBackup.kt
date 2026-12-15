package com.ghostrun.core.io

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import org.json.JSONArray
import org.json.JSONObject

/**
 * GhostRun 全量备份负载：一份可以直接落盘成 JSON 文件的应用快照。
 *
 * 只承载「用户可迁移的东西」：
 * - [settings]：SharedPreferences 里除运行状态、路线库以外的全部键值（设置、外观偏好、注入作用域）；
 * - [library]：完整路线库（含每条路线的 profile 与当前选中项）。
 *
 * 刻意不包含：模拟运行状态（里程 / 步数 / running / paused / 实时帧）、TestProvider 注册、
 * 权限授权与 LSPosed 开关、缓存。这些要么是瞬时状态，要么属于系统 / 框架层面，
 * 跨设备恢复没有意义（见 AGENTS.md §3.3「绝不注入默认坐标」）。
 */
data class GhostRunBackup(
    val schema: Int = SCHEMA_VERSION,
    val appVersion: String = "",
    val createdAt: Long = 0L,
    val settings: BackupSettings = BackupSettings(),
    val library: TrackLibrary = TrackLibrary(),
    /**
     * 解码器对路线库完整性的记录。默认值表示「调用方直接构造，未经过备份解析」；
     * [BackupCodec.decode] 会按 JSON 实际内容填写。绝不能把缺失、损坏与合法空库混为一谈。
     */
    val libraryIntegrity: BackupLibraryIntegrity = BackupLibraryIntegrity(),
) {
    /** 一份完全没有内容的备份（用于识别空文件 / 读到别人的 JSON）。 */
    fun isEmpty(): Boolean = settings.isEmpty() && library.tracks.isEmpty()

    companion object {
        /** 当前编码格式版本。只增不改语义：新版本字段向下兼容，旧版本解码时按缺省处理。 */
        const val SCHEMA_VERSION = 1

        /** 文件内的应用标识，解码时用来挡住「把别的 JSON 当备份导入」。 */
        const val APP_TAG = "GhostRun"
    }
}

/** 一份备份里路线库的原始条目统计（P1-11）。 */
data class BackupLibraryIntegrity(
    val present: Boolean = true,
    val declaredEntries: Int = 0,
    val parsedEntries: Int = 0,
    val invalidEntries: Int = 0,
) {
    /** 条目数与成功解码数吻合才可整体恢复。 */
    val complete: Boolean
        get() = present && invalidEntries == 0 && parsedEntries == declaredEntries
}

/**
 * 类型化的 SharedPreferences 快照。
 *
 * SharedPreferences 的值只有 String / Int / Long / Float / Boolean / StringSet 六种，
 * 分开存才能原样写回；`JSONObject.put` 对 Int 与 Long 的处理不一致，混存会在恢复时丢位宽。
 */
data class BackupSettings(
    val strings: Map<String, String> = emptyMap(),
    val ints: Map<String, Int> = emptyMap(),
    val longs: Map<String, Long> = emptyMap(),
    val floats: Map<String, Float> = emptyMap(),
    val booleans: Map<String, Boolean> = emptyMap(),
    val stringSets: Map<String, List<String>> = emptyMap(),
) {
    val size: Int
        get() = strings.size + ints.size + longs.size + floats.size + booleans.size + stringSets.size

    fun isEmpty(): Boolean = size == 0
}

/**
 * 备份 JSON 编解码。
 *
 * 文件结构（UTF-8、缩进 2 空格，方便用户自己打开检查 / 手工改）：
 * ```json
 * {
 *   "app": "GhostRun",
 *   "schema": 1,
 *   "version": "0.6.10",
 *   "createdAt": 1765273200000,
 *   "settings": {
 *     "string": { "pacing_mode": "CADENCE" },
 *     "int": { "loops": 3 },
 *     "long": {},
 *     "float": { "speed": 2.8 },
 *     "boolean": { "hide_in_recents": false },
 *     "stringSet": { "scope_preset_targets": ["com.example"] }
 *   },
 *   "library": { "version": 1, "activeTrackId": "…", "tracks": [ … ] }
 * }
 * ```
 *
 * 解码是「严格入口、宽松字段」：不是 GhostRun 备份 / schema 比当前新 → 直接抛
 * [IllegalArgumentException]（调用方转成「备份文件不兼容」提示）；单个设置键类型不认识
 * → 跳过该键，不影响其余内容。
 */
object BackupCodec {

    /** 备份文件 / 编码后内容的大小上限（两端读取时都按这个拒收）。 */
    const val MAX_BACKUP_BYTES: Long = 16L * 1024 * 1024

    /** 一份备份能容纳的路线条数上限（两端恢复时都按这个拒收）。 */
    const val MAX_TRACKS: Int = 4096

    /**
     * 校验一份备份是否在「导出后可被恢复」的范围内。
     *
     * 导出端用它在写文件前拦截超限内容 —— 否则会产出「能导出却读不回来」的备份：
     * 读取端限制 [MAX_BACKUP_BYTES]，恢复端限制 [MAX_TRACKS]。恢复端也应在改动本机
     * 数据前调用，避免先改了设置、再因路线超限抛错留下半状态。
     *
     * @param encodedBytes 编码后 UTF-8 字节数；导出端可传 `encode(backup)` 的字节数，
     *   恢复端可传已读文件的字节数。传 null 时只校验条数。
     * @return 不可恢复的原因；null 表示通过。
     */
    fun validateForRestore(backup: GhostRunBackup, encodedBytes: Long?): String? {
        if (backup.library.tracks.size > MAX_TRACKS) {
            return "备份里的路线过多（${backup.library.tracks.size} 条，上限 $MAX_TRACKS 条）"
        }
        if (encodedBytes != null && encodedBytes > MAX_BACKUP_BYTES) {
            return "备份文件超过 ${MAX_BACKUP_BYTES / 1024 / 1024} MB"
        }
        return null
    }

    fun encode(backup: GhostRunBackup): String {
        val root = JSONObject()
        root.put("app", GhostRunBackup.APP_TAG)
        root.put("schema", backup.schema)
        root.put("version", backup.appVersion)
        root.put("createdAt", backup.createdAt)

        val settings = JSONObject()
        settings.put("string", backup.settings.strings.toStringJsonObject())
        settings.put("int", backup.settings.ints.toIntJsonObject())
        settings.put("long", backup.settings.longs.toLongJsonObject())
        settings.put("float", backup.settings.floats.toFloatJsonObject())
        settings.put("boolean", backup.settings.booleans.toBooleanJsonObject())
        val stringSets = JSONObject()
        for ((key, values) in backup.settings.stringSets) {
            stringSets.put(key, JSONArray(values))
        }
        settings.put("stringSet", stringSets)
        root.put("settings", settings)

        // 路线库直接内嵌为对象：复用 TrackJsonCodec 的字段格式（含 profile），
        // 用户打开备份文件时看到的路线结构与 `tracks_json` 完全一致。
        root.put("library", JSONObject(TrackJsonCodec.encodeLibrary(backup.library)))
        return root.toString(2)
    }

    /**
     * 解码备份。
     *
     * @throws IllegalArgumentException 不是 JSON、不是 GhostRun 备份、或 schema 版本比当前新。
     */
    fun decode(json: String): GhostRunBackup {
        val root = try {
            // 带 UTF-8 BOM 的文件（Windows 记事本存过）直接喂给 JSONObject 会报「不是 JSON」
            JSONObject(json.removePrefix("\uFEFF"))
        } catch (e: Throwable) {
            throw IllegalArgumentException("不是有效的 JSON 文件", e)
        }

        val app = root.optString("app", "")
        if (app.isBlank()) {
            throw IllegalArgumentException("不是 GhostRun 备份（缺少应用标识）")
        }
        if (app != GhostRunBackup.APP_TAG) {
            throw IllegalArgumentException("不是 GhostRun 备份（应用标识为 $app）")
        }

        val schema = root.optInt("schema", 0)
        if (schema <= 0) {
            throw IllegalArgumentException("备份缺少 schema 版本")
        }
        if (schema > GhostRunBackup.SCHEMA_VERSION) {
            throw IllegalArgumentException("备份来自更新的 GhostRun（schema=$schema）")
        }

        val settingsRoot = root.optJSONObject("settings")
        val settings = if (settingsRoot == null) BackupSettings() else decodeSettings(settingsRoot)

        val libraryRoot = root.optJSONObject("library")
        var integrity = BackupLibraryIntegrity(present = false)
        val library = if (libraryRoot == null || (!libraryRoot.has("tracks") && !libraryRoot.has("points"))) {
            // 空对象 / 缺字段的 library 当空库：不要掉进 TrackJsonCodec 的「单条路线」兼容分支，
            // 那条分支对空对象会抛 missing points（旧备份或手工删字段都可能出现）。
            // 但这里同时记 present=false：缺失的路线库绝不能当成用户真的空库去整体恢复。
            integrity = BackupLibraryIntegrity(present = false)
            TrackLibrary()
        } else {
            val checked = try {
                TrackJsonCodec.decodeLibraryChecked(libraryRoot.toString())
            } catch (e: Throwable) {
                integrity = BackupLibraryIntegrity(present = true, invalidEntries = 1)
                null
            }
            if (checked == null) {
                TrackLibrary()
            } else {
                integrity = BackupLibraryIntegrity(
                    present = true,
                    declaredEntries = checked.totalEntries,
                    parsedEntries = checked.parsedEntries,
                    invalidEntries = checked.invalidEntries,
                )
                checked.library
            }
        }

        return GhostRunBackup(
            schema = schema,
            appVersion = root.optString("version", ""),
            createdAt = root.optLong("createdAt", 0L),
            settings = settings,
            library = library,
            libraryIntegrity = integrity,
        )
    }

    /**
     * 仅当用户要恢复路线库时使用：缺失路线库或存在损坏条目都直接给出原因。
     * 合法空库返回 null（是否清空由用户明确勾选并提示）。
     */
    fun validateLibraryForRestore(backup: GhostRunBackup): String? {
        val i = backup.libraryIntegrity
        if (!i.present) return "备份里没有路线库，不能恢复路线"
        if (i.invalidEntries > 0 || i.parsedEntries != i.declaredEntries) {
            return "备份里的路线库不完整：共 ${i.declaredEntries} 条，成功 ${i.parsedEntries} 条，损坏 ${i.invalidEntries} 条，不能整体恢复"
        }
        return null
    }

    private fun decodeSettings(root: JSONObject): BackupSettings {
        val strings = root.optJSONObject("string").toStringMap()
        val ints = root.optJSONObject("int").toIntMap()
        val longs = root.optJSONObject("long").toLongMap()
        val floats = root.optJSONObject("float").toFloatMap()
        val booleans = root.optJSONObject("boolean").toBooleanMap()
        val stringSets = root.optJSONObject("stringSet").toStringSetMap()
        return BackupSettings(
            strings = strings,
            ints = ints,
            longs = longs,
            floats = floats,
            booleans = booleans,
            stringSets = stringSets,
        )
    }

    /** 空 / 缺失的字段组一律当空 Map，不抛错（旧版本备份可能没有某一类值）。 */
    private fun JSONObject?.toStringMap(): Map<String, String> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (key in keys()) {
            out[key] = optString(key, "")
        }
        return out
    }

    private fun JSONObject?.toIntMap(): Map<String, Int> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (key in keys()) {
            // 类型不对时跳过该键：坏一个键不能拖垮整份备份。
            if (opt(key) is Number) out[key] = optInt(key)
        }
        return out
    }

    private fun JSONObject?.toLongMap(): Map<String, Long> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, Long>()
        for (key in keys()) {
            if (opt(key) is Number) out[key] = optLong(key)
        }
        return out
    }

    private fun JSONObject?.toFloatMap(): Map<String, Float> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, Float>()
        for (key in keys()) {
            if (opt(key) is Number) out[key] = optDouble(key).toFloat()
        }
        return out
    }

    private fun JSONObject?.toBooleanMap(): Map<String, Boolean> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, Boolean>()
        for (key in keys()) {
            if (opt(key) is Boolean) out[key] = optBoolean(key)
        }
        return out
    }

    private fun JSONObject?.toStringSetMap(): Map<String, List<String>> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        for (key in keys()) {
            val arr = optJSONArray(key) ?: continue
            val values = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val v = arr.opt(i)
                if (v is String) values.add(v)
            }
            out[key] = values
        }
        return out
    }

    private fun Map<String, String>.toStringJsonObject(): JSONObject {
        val out = JSONObject()
        for ((key, value) in this) out.put(key, value)
        return out
    }

    private fun Map<String, Int>.toIntJsonObject(): JSONObject {
        val out = JSONObject()
        for ((key, value) in this) out.put(key, value)
        return out
    }

    private fun Map<String, Long>.toLongJsonObject(): JSONObject {
        val out = JSONObject()
        for ((key, value) in this) out.put(key, value)
        return out
    }

    private fun Map<String, Float>.toFloatJsonObject(): JSONObject {
        val out = JSONObject()
        for ((key, value) in this) out.put(key, value.toDouble())
        return out
    }

    private fun Map<String, Boolean>.toBooleanJsonObject(): JSONObject {
        val out = JSONObject()
        for ((key, value) in this) out.put(key, value)
        return out
    }
}

/** 备份里可能带的一条路线数量上限保护（防止有人手工塞入超长数组）。 */
internal const val GHOSTRUN_BACKUP_MAX_TRACKS = BackupCodec.MAX_TRACKS

/** 供 App 层预览用的摘要（不解码全量数据也能显示）。 */
data class BackupPreview(
    val createdAt: Long,
    val appVersion: String,
    val trackCount: Int,
    val settingCount: Int,
    val schema: Int,
)

/** 从一条 [GhostRunBackup] 生成预览摘要。 */
fun GhostRunBackup.toPreview(): BackupPreview = BackupPreview(
    createdAt = createdAt,
    appVersion = appVersion,
    trackCount = library.tracks.size.coerceAtMost(GHOSTRUN_BACKUP_MAX_TRACKS),
    settingCount = settings.size,
    schema = schema,
)
