package com.ghostrun.app.data

import android.content.Context
import android.net.Uri
import com.ghostrun.core.io.BackupSettings
import com.ghostrun.core.io.BackupCodec
import com.ghostrun.core.io.GhostRunBackup
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.io.TrackJsonCodec
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * 「备份与恢复」的数据层：把 SharedPreferences + 路线库打包成一份 [GhostRunBackup]，
 * 以及把备份写回磁盘。UI 只负责文件选择（SAF）与弹窗，所有落盘规则都在这里。
 *
 * 设计边界（与截图里的说明一致）：
 * - 备份**不含**：模拟运行状态、定位残留、TestProvider 残留、权限与 LSPosed 开关、缓存。
 *   这些是瞬时状态或系统层面，恢复后应保持「当前设备真实状态」，不能拿旧快照覆盖。
 * - 备份**含**：全部用户设置（配速 / 心率 / GNSS / WiFi / 通知 / 隐身 / 注入作用域 / 外观偏好）
 *   + 完整路线库（含每条路线的 profile 与当前选中项）。
 * - 备份**不含**设备级凭证（高德 Web Key / securityJsCode）：它们与包名 + SHA1 绑定，
 *   换设备后无效，也不该散落到下载目录；重置设置也不清它们。
 *
 * 恢复 / 重置的刷新由 [com.ghostrun.app.MainViewModel.reloadFromPreferences] 负责，
 * 这里只管写入，不碰 UI 状态。
 */
class BackupStore(context: Context) {

    private val context = context.applicationContext
    private val prefs = this.context.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)

    // ---------- 导出 ----------

    /** 生成一份当前快照。路线库直接从 `tracks_json` 读，避免与 ViewModel 的内存态脱节。 */
    fun createBackup(appVersion: String, stripEnvAnchors: Boolean = false): GhostRunBackup {
        val raw = prefs.getString(SettingsStore.KEY_TRACKS_JSON, null).orEmpty()
        // 区分「合法的空库」和「解析失败」：以前解析失败会静默降级成空库，
        // 导出的备份显示成功、实际一条路线都没有，恢复后用户以为数据被吞了。
        val library = if (raw.isBlank()) {
            TrackLibrary()
        } else {
            val checked = runCatching { TrackJsonCodec.decodeLibraryChecked(raw) }.getOrElse { e ->
                throw IOException("路线库解析失败，已中止导出：${e.message ?: e.javaClass.simpleName}")
            }
            if (checked.invalidEntries > 0 || checked.parsedEntries != checked.totalEntries) {
                throw IOException(
                    "路线库不完整，已中止导出：共 ${checked.totalEntries} 条，成功 ${checked.parsedEntries} 条，损坏 ${checked.invalidEntries} 条",
                )
            }
            checked.library
        }

        val builder = SettingsBuilder()
        for ((key, value) in prefs.all) {
            // 导出与预览/恢复共用同一套过滤（运行态、路线库、凭证、设备级显示偏好），
            // 否则 ui_theme / ui_scale / font_scale 会进备份，而恢复时又被跳过，
            // 预览里还会把它们算成「可恢复设置」。
            if (isProtectedKey(key)) continue
            when (value) {
                is String -> builder.strings[key] = value
                is Int -> builder.ints[key] = value
                is Long -> builder.longs[key] = value
                is Float -> builder.floats[key] = value
                is Boolean -> builder.booleans[key] = value
                is Set<*> -> builder.stringSets[key] = value.filterIsInstance<String>()
                // 其它类型（理论上不存在）跳过：宁可少一项，也不让一次备份失败。
            }
        }

        return GhostRunBackup(
            appVersion = appVersion,
            createdAt = System.currentTimeMillis(),
            settings = builder.build(),
            library = if (stripEnvAnchors) library.stripEnvAnchors() else library,
        )
    }

    /** 把备份写到 SAF 目标文件。UTF-8 纯文本 JSON，覆盖已有内容。 */
    fun exportBackup(uri: Uri, backup: GhostRunBackup): Result<Unit> = runCatching {
        val bytes = BackupCodec.encode(backup).toByteArray(StandardCharsets.UTF_8)
        // 导出前校验：否则会产出「能导出却读不回来」的备份 —— 读取端限制 16 MB、
        // 恢复端限制 4096 条（见 BackupCodec.validateForRestore）。bytes 就是要写盘的
        // 内容，校验的就是它本身。
        BackupCodec.validateForRestore(backup, bytes.size.toLong())?.let {
            throw IOException(it)
        }
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("无法打开备份文件写入流")
        stream.use { it.write(bytes) }
    }

    // ---------- 导入 ----------

    /** 读取并校验一份备份；失败时返回「不可能恢复」的原因（给弹窗直接展示）。 */
    fun readBackup(uri: Uri): Result<GhostRunBackup> = runCatching {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开备份文件")
        var total = 0L
        val text = stream.use { input ->
            // 备份是纯文本设置 + 路线，正常几十 KB；挡掉误选的大文件，避免 OOM。
            // 不用 InputStream.readNBytes：它到 Android 33 才进系统 API，minSdk 31 会崩。
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > MAX_BACKUP_BYTES) {
                    throw IOException("备份文件超过 ${MAX_BACKUP_BYTES / 1024 / 1024} MB，不是有效的 GhostRun 备份")
                }
                out.write(buffer, 0, n)
            }
            String(out.toByteArray(), StandardCharsets.UTF_8)
        }
        val backup = BackupCodec.decode(text)
        // 读回后整体校验（含条数）：在恢复预览阶段就拦下超限备份，
        // 而不是等用户勾好设置、开始恢复才在中途失败。
        BackupCodec.validateForRestore(backup, total)?.let {
            throw IOException(it)
        }
        backup
    }

    /**
     * 把备份写回 SharedPreferences。
     *
     * @param restoreSettings 是否恢复设置（会先清掉当前的全部「用户设置」键，再写入备份值，
     *   否则旧键残留会让恢复结果变成两份配置的混合体）。
     * @param restoreTracks 是否替换路线库（含当前选中项与兼容用的单条 `track_json`）。
     *
     * 恢复设置时**跳过设备级显示偏好**（界面风格、显示大小、字体大小）：
     * 这些是当前设备的显示习惯，跨设备恢复不应该把正在用 COUI / MD3E 的用户
     * 瞬间踢回 Miuix，也不该把另一台机器的 DPI / 字号放大带过来。
     * 其它外观偏好（主题明暗、主题色、配色风格）照常恢复。
     */
    fun restore(backup: GhostRunBackup, restoreSettings: Boolean, restoreTracks: Boolean): Result<Unit> =
        runCatching {
            if (!restoreSettings && !restoreTracks) return@runCatching
            if (restoreTracks) {
                BackupCodec.validateLibraryForRestore(backup)?.let { throw IllegalArgumentException(it) }
            }

            // 与保存任务、同步共享同一把锁：整库替换不能在它们写盘的中途插入。
            synchronized(SYNC_LOCK) {
                val editor = prefs.edit()
                // 只有备份里真有本平台认识的设置时才替换。桌面备份只含端口/语言等
                // 安卓不认识的键：若照样「先清空再写入」，本机步频/步幅/主题会被清空，
                // 而那些桌面键安卓又读不到，等于白白重置用户设置。
                val hasRecognizable = recognizableSettingCount(backup) > 0
                if (restoreSettings && hasRecognizable) {
                    for (key in userSettingKeys()) {
                        editor.remove(key)
                    }
                    writeSettings(editor, backup.settings)
                }
                if (restoreTracks) {
                    val lib = backup.library.normalized()
                    editor.putString(SettingsStore.KEY_TRACKS_JSON, TrackJsonCodec.encodeLibrary(lib))
                    val active = lib.activeTrackId
                    if (active != null) {
                        editor.putString(SettingsStore.KEY_ACTIVE_TRACK_ID, active)
                    } else {
                        editor.remove(SettingsStore.KEY_ACTIVE_TRACK_ID)
                    }
                    val activeTrack = lib.activeTrack
                    if (activeTrack != null) {
                        editor.putString(SettingsStore.KEY_TRACK_JSON, TrackJsonCodec.encode(activeTrack))
                    } else {
                        editor.remove(SettingsStore.KEY_TRACK_JSON)
                    }
                }
                if (!editor.commit()) throw IOException("设置写入失败")
                // 路线库被整库替换：递增 invalidate 世代，让此前捕获旧快照、仍在排队的
                // 保存任务落盘前直接作废，避免把恢复前的库覆盖回来。
                if (restoreTracks) LibraryWriteCoordinator.noteReplacedLocked()
            }
        }

    // ---------- 重置 ----------

    /**
     * 「重置设置」：只清用户设置键，路线库与 OOBE 完成状态保留。
     *
     * 保留 `ui_theme` 的理由同 [restore]；保留 `oobe_completed` 是因为它是「是否看过了」
     * 的体验状态，重置设置后没必要再强制看一遍引导（想重看有「首次启动引导」入口）。
     */
    fun resetSettings(): Result<Unit> = runCatching {
        val editor = prefs.edit()
        for (key in userSettingKeys()) {
            if (key in KEEP_ON_RESET) continue
            editor.remove(key)
        }
        if (!editor.commit()) throw IOException("设置重置失败")
    }

    /** 「清除全部本地数据」：设置 + 路线库 + 运行态 + 电脑配对一起清空（等同于首次安装后的状态）。 */
    fun clearAllData(): Result<Unit> = runCatching {
        synchronized(SYNC_LOCK) {
            // 高德凭证属于本机环境配置，与本类「不随恢复覆盖、不随重置清除」的约定一致：
            // 清空后必须原样写回，否则用户还得重新申请 / 填写 Key。
            val credentials = CREDENTIAL_KEYS.mapNotNull { key ->
                prefs.getString(key, null)?.let { key to it }
            }
            if (!prefs.edit().clear().commit()) throw IOException("本地数据清除失败")
            if (credentials.isNotEmpty()) {
                val editor = prefs.edit()
                for ((key, value) in credentials) editor.putString(key, value)
                if (!editor.commit()) throw IOException("本地数据清除失败")
            }
            // 配对信息与同步基线在另一个 prefs（ghostrun_sync）：只清本 prefs 的话，
            // 界面显示「已解绑/全新状态」，磁盘里却还留着旧基线与令牌，
            // 清空后再次拉取会把电脑端未变化的旧路线当成「已同步」跳过。
            SyncStore(context).clearAll()
            // 路线库已清空：作废旧快照，避免排队中的保存任务把已清空的库写回来。
            LibraryWriteCoordinator.noteReplacedLocked()
        }
    }

    // ---------- 内部 ----------

    /** 当前 SharedPreferences 里属于「用户可迁移设置」的键（排除运行态、路线库与凭证）。 */
    private fun userSettingKeys(): List<String> =
        prefs.all.keys.filter { !isProtectedKey(it) }

    private fun writeSettings(editor: android.content.SharedPreferences.Editor, settings: BackupSettings) {
        // 备份文件是外部输入：只放行真正的「用户设置」键。
        // 以前无条件写回所有键，一份构造过的备份可以覆写本机高德 Key、注入
        // running=true 脏状态、篡改路线库，或把断网标记带到别的设备上。
        for ((key, value) in settings.strings) if (isRecognizable(key)) editor.putString(key, value)
        for ((key, value) in settings.ints) if (isRecognizable(key)) editor.putInt(key, value)
        for ((key, value) in settings.longs) if (isRecognizable(key)) editor.putLong(key, value)
        for ((key, value) in settings.floats) if (isRecognizable(key)) editor.putFloat(key, value)
        for ((key, value) in settings.booleans) if (isRecognizable(key)) editor.putBoolean(key, value)
        for ((key, value) in settings.stringSets) if (isRecognizable(key)) editor.putStringSet(key, value.toSet())
    }

    /** 收集过程中的可变容器；[build] 时拷贝成不可变 Map 交给 [BackupSettings]。 */
    private class SettingsBuilder {
        val strings = LinkedHashMap<String, String>()
        val ints = LinkedHashMap<String, Int>()
        val longs = LinkedHashMap<String, Long>()
        val floats = LinkedHashMap<String, Float>()
        val booleans = LinkedHashMap<String, Boolean>()
        val stringSets = LinkedHashMap<String, List<String>>()

        fun build() = BackupSettings(
            strings = strings.toMap(),
            ints = ints.toMap(),
            longs = longs.toMap(),
            floats = floats.toMap(),
            booleans = booleans.toMap(),
            stringSets = stringSets.toMap(),
        )
    }

    companion object {
        /** 备份文件读取上限：16 MB。与桌面端共用 core 常量，避免两端漂移。 */
        private const val MAX_BACKUP_BYTES = BackupCodec.MAX_BACKUP_BYTES

        /**
         * 运行态键：属于 Service / 定位帧的瞬时数据，备份没有意义。
         * 与 [SettingsStore] 的常量一一对应；新增运行态键时记得同步。
         */
        private val RUNTIME_KEYS = setOf(
            SettingsStore.KEY_DISTANCE,
            SettingsStore.KEY_STEPS,
            SettingsStore.KEY_RUNNING,
            SettingsStore.KEY_PAUSED,
            SettingsStore.KEY_HEART_RATE,
            SettingsStore.KEY_LINK_STATUS,
            SettingsStore.KEY_FRAME_LAT_BITS,
            SettingsStore.KEY_FRAME_LNG_BITS,
            SettingsStore.KEY_FRAME_ALT,
            SettingsStore.KEY_FRAME_BEARING,
            SettingsStore.KEY_FRAME_SATELLITES,
            SettingsStore.KEY_FRAME_HDOP,
            SettingsStore.KEY_FRAME_ACCURACY,
            SettingsStore.KEY_FRAME_SIGNAL_QUALITY,
            SettingsStore.KEY_FRAME_FIXED,
            // 运行态独立键（与用户设置键分离后新增）
            SettingsStore.KEY_SIM_TRACK_JSON,
            SettingsStore.KEY_LIVE_CADENCE,
            SettingsStore.KEY_SIM_DISTANCE_IN_LOOP,
            SettingsStore.KEY_SIM_LOOP_INDEX,
            // 状态最后刷新时刻。漏掉它会被当成「用户设置」进备份快照，
            // 恢复一份旧备份后 updated_at 变成历史时间戳，模块的过期判定
            // （ageMs > STALE_STATE_MS）会立刻把模拟误判为「已停止」。
            SettingsStore.KEY_SIM_UPDATED_AT,
            // #161：当前帧下发到目标进程的环境回放载荷（含实时 Wi-Fi / 基站快照），属于运行态，不进备份。
            SettingsStore.KEY_ENV_WIRE,
            // 迁移标记：内部状态，不是用户设置，不该进备份快照。
            SettingsStore.KEY_RUNTIME_KEYS_MIGRATED,
            // 下面四个是 MockLocationService 的 private 常量（模拟计时与心率惯性），
            // 字面量必须与那边保持一致：漏掉它们会被当成「用户设置」备份/恢复。
            "elapsed_ms",
            "hr_core",
            "hr_drift",
            "hr_active_sec",
            // WifiRootController 的状态键（同样是那边 private 常量）：
            // 漏排会让「我们关过 WiFi」「关之前是开的」这两个标记随备份泄露，
            // 恢复后 restoreIfLeftover 可能在别的设备上误还原 WiFi。
            "wifi_disabled_by_us",
            "wifi_prior_enabled",
            // P0-9 新增的实时速度键（SettingsStore.KEY_LIVE_SPEED）。
            "live_speed",
        )

        /** 路线库键：由 [GhostRunBackup.library] 单独承载，不混进设置快照。 */
        private val LIBRARY_KEYS = setOf(
            SettingsStore.KEY_TRACK_JSON,
            SettingsStore.KEY_TRACKS_JSON,
            SettingsStore.KEY_ACTIVE_TRACK_ID,
        )

        /** 重置设置时保留的键（理由见 [resetSettings]）。 */
        private val KEEP_ON_RESET = setOf(
            SettingsStore.KEY_UI_THEME,
            SettingsStore.KEY_OOBE_COMPLETED,
        )

        /**
         * 设备级显示偏好：界面风格、显示大小、字体大小。
         *
         * 和 `ui_theme` 同一类语义——「这台设备看着舒服」的缩放值，跨设备恢复
         * 不应该把另一台机器的 DPI / 字号习惯带过来（小屏调大的值到大屏会显得巨大）。
         * 因此不进备份、不随恢复覆盖、也不随「重置设置」清掉。
         */
        private val DEVICE_PREFERENCE_KEYS = setOf(
            SettingsStore.KEY_UI_THEME,
            SettingsStore.KEY_UI_SCALE,
            SettingsStore.KEY_FONT_SCALE,
        )

        /**
         * 设备级凭证（高德 Web Key / securityJsCode）：不进备份、不随恢复覆盖、不随重置清除。
         *
         * 理由：Key 与包名 + SHA1 绑定，换设备后用别人的 Key 也不生效；把它写进导出文件
         * 只会把凭证散落到下载目录。用户要换 Key 走「地图与高德 Key」页的入口。
         * 键名与 [com.ghostrun.app.ui.map.AmapRuntimeConfig] 内部常量保持一致。
         */
        private val CREDENTIAL_KEYS = setOf(
            "amap_web_key",
            "amap_web_security_code",
        )

        /**
         * 桌面端专属设置键（端口、托盘、界面语言等）。
         *
         * 桌面备份 `EditorBackupStore.createBackup()` 会写入这些键，但安卓端根本没有
         * 同名设置。若把它们当成「本机可恢复设置」，跨端导入时会先清空手机上的
         * 步频 / 步幅 / 主题等用户设置，再把这 6 个安卓不认识的键写进去 —— 结果本机
         * 设置全部回到默认值。这些键对本平台既不可读也不可写，必须排除。
         * 与桌面端写入键一一对应；桌面新增设置键时要同步这里。
         */
        private val DESKTOP_ONLY_KEYS = setOf(
            "apiPort", "webPort", "syncPort", "autoStart", "closeToTray", "language",
        )

        /**
         * 备份里「本平台可识别、可恢复」的设置项数量。
         *
         * 预览（是否显示 / 默认勾选「恢复设置」）与执行（restore 是否真的替换设置）
         * 必须共用这一份判断，否则会出现「界面说有设置、恢复却清空本机」的不一致。
         * 只统计既不属于受保护键、也不是桌面专属键的项。
         */
        fun recognizableSettingCount(backup: GhostRunBackup): Int {
            val s = backup.settings
            return s.strings.keys.count { isRecognizable(it) } +
                s.ints.keys.count { isRecognizable(it) } +
                s.longs.keys.count { isRecognizable(it) } +
                s.floats.keys.count { isRecognizable(it) } +
                s.booleans.keys.count { isRecognizable(it) } +
                s.stringSets.keys.count { isRecognizable(it) }
        }

        private fun isRecognizable(key: String): Boolean =
            !isProtectedKey(key) && key !in DESKTOP_ONLY_KEYS

        /**
         * 绝不允许从外部备份文件写入、也不该进备份快照的键。
         *
         * 备份文件是外部输入：只放行真正的「用户设置」键。否则一份构造过的备份可以
         * 覆写本机高德 Key、注入 `running=true` 脏状态、篡改路线库，或把断网标记
         * 带到别的设备上。
         */
        private fun isProtectedKey(key: String): Boolean =
            key in RUNTIME_KEYS ||
                key in LIBRARY_KEYS ||
                key in CREDENTIAL_KEYS ||
                key in DEVICE_PREFERENCE_KEYS
    }
}
