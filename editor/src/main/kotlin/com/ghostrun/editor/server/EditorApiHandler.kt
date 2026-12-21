package com.ghostrun.editor.server

import com.ghostrun.core.env.EnvAnchorTransfer
import com.ghostrun.core.geo.CoordTransform
import com.ghostrun.core.geo.GeoPoint
import com.ghostrun.core.io.TrackImport
import com.ghostrun.core.io.TrackImportException
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.editor.launcher.LauncherCrashLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 编辑器业务 API。
 *
 * 坐标系约定（和桌面版一致）：
 * - **API 层一律用 GCJ-02**（高德坐标，前端地图直接显示）
 * - **存盘时转 WGS-84**（注入系统定位必须用）
 * - **读盘时转回 GCJ-02**
 *
 * 端点一览：
 *   GET    /api/health              健康检查
 *   GET    /api/config              前端需要的配置（key 是否就绪等）
 *   GET    /api/tracks              路线列表
 *   POST   /api/tracks              新建路线
 *   POST   /api/import              导入 GPX / TCX（body: {fileName, content}）
 *   GET    /api/tracks/{id}         取一条路线
 *   PUT    /api/tracks/{id}         更新路线
 *   DELETE /api/tracks/{id}         删除路线
 *   POST   /api/tracks/{id}/points  追加点
 *   DELETE /api/tracks/{id}/points  一次清空全部点
 *   DELETE /api/tracks/{id}/points/{index}  删点
 *   PUT    /api/tracks/{id}/points/{index}  移点
 *   GET    /api/demo               示例路线
 */
/**
 * [amapResolver] 由调用方注入：必须与 StaticSite 用同一个解析器，
 * 否则 `/api/config` 说「地图已就绪」而页面里注入的却是空 Key（反之亦然）。
 * 不传时退回只读运行时文件 + local.properties（单测用）。
 *
 * [desktopLogProvider] / [onRequestPhoneLogs] 供 /api/logs 端点使用（#117）。
 */
class EditorApiHandler(
    private val dataDir: File,
    private val amapResolver: (() -> com.ghostrun.editor.map.AmapWebConfig)? = null,
    private val desktopLogProvider: () -> File? = { LauncherCrashLog.currentLogFile() },
    private val onRequestPhoneLogs: (() -> Boolean)? = null,
) : ApiHandler {

    private val tracksDir = File(dataDir, "tracks")

    /**
     * 路线目录是否可用。
     *
     * `mkdirs()` 失败（权限 / 磁盘满 / 路径被文件占住）时以前会被静默忽略，
     * 接着 `listFiles()` 返回 null、列表接口返回空库——用户看到「路线全没了」
     * 却没有任何解释。这里把失败变成明确的启动期错误。
     */
    private val tracksDirReady: Boolean = tracksDir.isDirectory || tracksDir.mkdirs()

    /**
     * 每条路线一把锁：写操作都是「读整条 → 改 → 写整条」，
     * 并发请求（前端连点加点 / 连删点）会各自读到同一份旧快照再互相覆盖，
     * 表现为静默丢点。锁把同一条路线的写串行化。
     */
    private val trackLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private fun <T> withTrackLock(id: String, block: () -> T): T =
        synchronized(trackLocks.getOrPut(id) { Any() }) { block() }

    /** 桌面/手机日志读取（#117）。 */
    private val logStore = EditorLogStore(dataDir)

    override fun handle(method: String, path: String, body: String): ApiResponse {
        // 查询串只用于导出选项（stripEnv=1），路由匹配仍按纯路径。
        val routePath = path.substringBefore('?')
        val query = path.substringAfter('?', "")
        val stripEnv = query.split('&').any {
            it.equals("stripEnv=1", ignoreCase = true) || it.equals("stripEnv=true", ignoreCase = true)
        }
        if (!tracksDirReady && routePath.startsWith("tracks")) {
            return ApiResponse.error("路线目录不可用：${tracksDir.absolutePath}")
        }
        val segs = routePath.split('/').filter { it.isNotEmpty() }
        return try {
            when {
                method == "GET" && routePath == "health" ->
                    ApiResponse.ok("""{"ok":true,"service":"ghostrun-editor"}""")

                method == "GET" && routePath == "config" ->
                    handleConfig()

                method == "GET" && routePath == "amap-config" ->
                    handleAmapConfig()

                method == "PUT" && routePath == "amap-config" ->
                    handleSaveAmapConfig(body)

                method == "GET" && routePath == "tracks" ->
                    handleListTracks()

                // GET /api/tracks/export  导出全部路线库（GhostRun JSON，WGS-84）；?stripEnv=1 剥离环境锚点
                method == "GET" && routePath == "tracks/export" ->
                    handleExportLibrary(stripEnv)

                method == "POST" && routePath == "tracks" ->
                    handleCreateTrack(body)

                // POST /api/import  GPX / TCX 导入（issue #72）
                method == "POST" && routePath == "import" ->
                    handleImport(body)

                segs.size >= 2 && segs[0] == "tracks" && segs[1] == "demo" && method == "GET" ->
                    handleDemo()

                // POST /api/tracks/{id}/densify   插值加密
                segs.size >= 3 && segs[0] == "tracks" && segs[2] == "densify" && method == "POST" ->
                    handleDensify(segs[1], body)

                // POST /api/tracks/{id}/round     圆角化
                segs.size >= 3 && segs[0] == "tracks" && segs[2] == "round" && method == "POST" ->
                    handleRound(segs[1], body)

                // POST /api/tracks/{id}/smooth    圆角 + 加密一步到位
                segs.size >= 3 && segs[0] == "tracks" && segs[2] == "smooth" && method == "POST" ->
                    handleSmooth(segs[1], body)

                segs.size >= 2 && segs[0] == "tracks" -> handleTrackById(method, segs, body, stripEnv)

                segs.isNotEmpty() && segs[0] == "logs" -> handleLogs(method, segs)

                else -> ApiResponse.notFound("no route for $method /$routePath")
            }
        } catch (e: IllegalArgumentException) {
            ApiResponse.badRequest(e.message ?: "bad request")
        } catch (e: Exception) {
            ApiResponse.error(e.message ?: e.javaClass.simpleName)
        }
    }

    // ---------- config ----------

    private fun handleConfig(): ApiResponse {
        // local.properties 在项目根目录，不在 dataDir 的父目录
        val rootDir = findProjectRoot()
        val webCfg = amapResolver?.invoke()
            ?: com.ghostrun.editor.map.AmapWebConfig.resolve(rootDir, dataDir)
        val o = JSONObject()
        o.put("ok", true)
        o.put("mapReady", webCfg.isComplete())
        o.put("dataDir", dataDir.absolutePath)
        // 不把 key 本身发给前端，只告诉它地图是否可用
        o.put("mapProvider", if (webCfg.isComplete()) "amap" else "none")
        return ApiResponse.ok(o.toString())
    }

    /** 只返回是否配置，不回传 key / securityJsCode 明文。 */
    private fun handleAmapConfig(): ApiResponse =
        ApiResponse.ok(amapConfigJson(
            amapResolver?.invoke()
                ?: com.ghostrun.editor.map.AmapWebConfig.resolve(findProjectRoot(), dataDir),
        ).toString())

    private fun handleSaveAmapConfig(body: String): ApiResponse {
        val src = parseBody(body)
        val key = src.optString("key")
        val securityCode = src.optString("securityCode")
        if (key.isBlank() || securityCode.isBlank()) {
            return ApiResponse.badRequest("Key 和 securityJsCode 都不能为空")
        }
        val saved = com.ghostrun.editor.map.AmapWebConfig.save(dataDir, key, securityCode)
        return ApiResponse.ok(amapConfigJson(saved).toString())
    }

    private fun amapConfigJson(cfg: com.ghostrun.editor.map.AmapWebConfig): JSONObject =
        JSONObject()
            .put("ok", true)
            .put("keyConfigured", cfg.key.isNotBlank())
            .put("securityConfigured", cfg.securityJsCode.isNotBlank())
            .put("keySuffix", if (cfg.key.length >= 4) cfg.key.takeLast(4) else "")

    /** 从 dataDir 向上找包含 local.properties 的目录。 */
    private fun findProjectRoot(): java.io.File {
        var dir: java.io.File? = dataDir
        repeat(6) {
            if (dir == null) return@repeat
            if (java.io.File(dir, "local.properties").exists()) return dir
            dir = dir.parentFile
        }
        return dataDir
    }

    // ---------- 路线列表 ----------

    private fun handleListTracks(): ApiResponse {
        val arr = JSONArray()
        // 解析失败的文件以前直接跳过，用户只会看到「路线少了几条」而没有任何线索。
        // 这里把坏文件名一起回给前端，让它能明确提示。
        val corrupt = JSONArray()
        tracksDir.listFiles { f -> f.isFile && f.extension == "json" }
            ?.sortedBy { it.name }
            ?.forEach { f ->
                try {
                    // 读盘是 WGS-84，转成 GCJ-02 给前端
                    val t = TrackJsonCodec.decodeFile(f)
                    arr.put(trackSummary(t, f.nameWithoutExtension))
                } catch (e: Exception) {
                    corrupt.put(f.name)
                    java.util.logging.Logger.getLogger("GhostRunEditor")
                        .warning("坏路线文件已跳过：${f.absolutePath}（${e.message}）")
                }
            }
        return ApiResponse.ok(
            JSONObject().put("tracks", arr).put("corrupt", corrupt).toString(),
        )
    }

    /** 导出全部路线库：读盘（WGS-84）原样 encodeLibrary，下载为 ghostrun-tracks.json；可选择剥离环境锚点。 */
    private fun handleExportLibrary(stripEnv: Boolean = false): ApiResponse {
        val tracks = mutableListOf<Track>()
        tracksDir.listFiles { f -> f.isFile && f.extension == "json" }
            ?.sortedBy { it.name }
            ?.forEach { f ->
                try {
                    tracks.add(TrackJsonCodec.decodeFile(f))
                } catch (_: Exception) {
                    // 坏文件跳过
                }
            }
        val lib = TrackLibrary(tracks).normalized()
        return ApiResponse.download(TrackJsonCodec.encodeLibrary(lib, stripEnvAnchors = stripEnv), "ghostrun-tracks.json")
    }

    private fun trackSummary(t: Track, fileName: String): JSONObject {
        val o = JSONObject()
        o.put("id", t.id)
        o.put("name", t.name)
        o.put("fileName", fileName)
        o.put("pointCount", t.points.size)
        o.put("lengthMeters", t.lengthMeters())
        o.put("loop", t.loop)
        o.put("envAnchorCount", t.envAnchorCount())
        o.put("createdAt", t.createdAt)
        return o
    }

    // ---------- 单条路线 ----------

    private fun handleTrackById(method: String, segs: List<String>, body: String, stripEnv: Boolean = false): ApiResponse {
        val id = segs[1]

        // GET /api/tracks/{id}/export  导出单条（GhostRun JSON，WGS-84）；?stripEnv=1 剥离环境锚点
        if (segs.size >= 3 && segs[2] == "export" && method == "GET") {
            val t = loadTrack(id) ?: return ApiResponse.notFound("track $id not found")
            val safe = sanitizeFileName(t.name.ifBlank { id })
            return ApiResponse.download(TrackJsonCodec.encode(t, stripEnvAnchors = stripEnv), "ghostrun-$safe.json")
        }

        // points 子资源（写操作要加锁）
        if (segs.size >= 3 && segs[2] == "points") {
            return withTrackLock(id) { handlePoints(method, id, segs, body) }
        }

        return when (method) {
            "GET" -> {
                val t = loadTrack(id) ?: return ApiResponse.notFound("track $id not found")
                ApiResponse.ok(trackJson(toDisplay(t)))
            }
            "PUT" -> withTrackLock(id) {
                // 前端发来的是 GCJ-02，存盘必须转成 WGS-84
                val incoming = TrackJsonCodec.decode(body)
                // profile 只在 App 端导入时写入，前端不懂这个字段、也不会回传：
                // 直接用 decode 的结果覆盖会把路线级模拟参数（圈数/抖动）悄悄擦掉。
                val existing = loadTrack(id)
                val converted = fromDisplay(
                    incoming.copy(id = id, profile = incoming.profile ?: existing?.profile),
                )
                // #161：网页端不认识 env 字段，整包 PUT 会把它擦掉；入参没带锚点时
                // 从旧路线迁移到最近的新航点，保留已采集的环境锚点。
                val merged = if (existing != null && converted.points.none { it.env != null }) {
                    converted.copy(
                        points = EnvAnchorTransfer.transferAnchors(existing.points, converted.points),
                    )
                } else {
                    converted
                }
                saveTrack(id, merged)
                ApiResponse.ok(trackJson(toDisplay(merged)))
            }
            "DELETE" -> withTrackLock(id) {
                val f = trackFile(id)
                if (!f.exists()) return@withTrackLock ApiResponse.notFound("track $id not found")
                // 文件被占用（编辑器/杀软/同步盘）时 delete() 返回 false，
                // 以前照样回 deleted:true，用户以为删掉了、刷新又出现。
                if (!f.delete() && f.exists()) {
                    return@withTrackLock ApiResponse.error("删除失败：文件被占用（${f.name}）")
                }
                ApiResponse.ok("""{"deleted":true}""")
            }
            else -> ApiResponse.badRequest("unsupported method $method")
        }
    }

    // ---------- 点操作 ----------

    private fun handlePoints(method: String, id: String, segs: List<String>, body: String): ApiResponse {
        val track = loadTrack(id) ?: return ApiResponse.notFound("track $id not found")
        val display = toDisplay(track)
        val pts = display.points.toMutableList()

        // DELETE /api/tracks/{id}/points  一次清空全部点。
        // 前端以前是逐点 DELETE：N 个点 = N 次「读整条 + 写整条」，几千点时界面要卡几分钟，
        // 而且中途任何一次失败都会被前端吞掉，最后仍提示「已清空」——实际是半清空状态。
        if (method == "DELETE" && segs.size == 3) {
            val cleared = display.copy(points = emptyList())
            saveTrack(id, fromDisplay(cleared))
            return ApiResponse.ok(trackJson(cleared))
        }

        // POST /api/tracks/{id}/points  追加一个或多个点
        if (method == "POST" && segs.size == 3) {
            val arr = when (val raw = org.json.JSONTokener(body).nextValue()) {
                is JSONArray -> raw
                is JSONObject -> JSONArray().put(raw)
                else -> return ApiResponse.badRequest("body must be a point or array of points")
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lat = o.optDouble("lat", Double.NaN)
                val lng = o.optDouble("lng", Double.NaN)
                if (lat.isNaN() || lng.isNaN()) continue
                if (!TrackJsonCodec.isValidCoordinate(lat, lng)) continue
                pts.add(TrackPoint(lat, lng, o.optDouble("alt", 0.0)))
            }
            saveTrack(id, fromDisplay(display.copy(points = pts)))
            return ApiResponse.ok(trackJson(display.copy(points = pts)))
        }

        // /api/tracks/{id}/points/{index}
        if (segs.size >= 4) {
            val idx = segs[3].toIntOrNull()
                ?: return ApiResponse.badRequest("index must be an integer")

            // POST = 在 idx 处插入一个点（idx ∈ [0, size]，=size 即追加到末尾）
            if (method == "POST") {
                if (idx !in 0..pts.size) return ApiResponse.notFound("insert index $idx out of range (0..${pts.size})")
                val o = org.json.JSONTokener(body).nextValue() as? JSONObject
                    ?: return ApiResponse.badRequest("body must be a point object")
                val lat = o.optDouble("lat", Double.NaN)
                val lng = o.optDouble("lng", Double.NaN)
                if (lat.isNaN() || lng.isNaN() || !TrackJsonCodec.isValidCoordinate(lat, lng)) {
                    return ApiResponse.badRequest("invalid coordinates")
                }
                pts.add(idx, TrackPoint(lat, lng, o.optDouble("alt", 0.0)))
                saveTrack(id, fromDisplay(display.copy(points = pts)))
                return ApiResponse.ok(trackJson(display.copy(points = pts)))
            }

            if (idx !in pts.indices) return ApiResponse.notFound("point index $idx out of range")

            when (method) {
                "PUT" -> {
                    val o = org.json.JSONTokener(body).nextValue() as? JSONObject
                        ?: return ApiResponse.badRequest("body must be a point object")
                    val lat = o.optDouble("lat", Double.NaN)
                    val lng = o.optDouble("lng", Double.NaN)
                    if (lat.isNaN() || lng.isNaN() || !TrackJsonCodec.isValidCoordinate(lat, lng)) {
                        return ApiResponse.badRequest("invalid coordinates")
                    }
                    // 移点时保留该航点原有的环境锚点，避免拖一下就丢锚点。
                    pts[idx] = TrackPoint(lat, lng, o.optDouble("alt", 0.0), env = pts[idx].env)
                    saveTrack(id, fromDisplay(display.copy(points = pts)))
                    return ApiResponse.ok(trackJson(display.copy(points = pts)))
                }
                "DELETE" -> {
                    pts.removeAt(idx)
                    saveTrack(id, fromDisplay(display.copy(points = pts)))
                    return ApiResponse.ok(trackJson(display.copy(points = pts)))
                }
                else -> return ApiResponse.badRequest("unsupported method $method")
            }
        }

        return ApiResponse.badRequest("bad points path")
    }

    // ---------- 几何处理 ----------

    /**
     * 插值加密。
     * body: {"stepMeters":5, "keepOriginal":true}
     */
    private fun handleDensify(id: String, body: String): ApiResponse = withTrackLock(id) {
        val track = loadTrack(id) ?: return@withTrackLock ApiResponse.notFound("track $id not found")
        val o = parseBody(body)
        val step = o.optDouble("stepMeters", 5.0)
        val keep = o.optBoolean("keepOriginal", true)

        val display = toDisplay(track)
        // stepMeters 由调用方给：下限由 TrackGeometry 兜住（极小值会 OOM），
        // 这里再挡掉非有限数，避免 NaN 走进几何运算。
        if (!step.isFinite()) return@withTrackLock ApiResponse.badRequest("stepMeters 必须是非负有限数")
        val result = com.ghostrun.core.route.TrackGeometry.densify(display, step, keep)
        saveTrack(id, fromDisplay(result))

        val meta = JSONObject()
            .put("op", "densify")
            .put("stepMeters", step)
            .put("before", display.points.size)
            .put("after", result.points.size)
        ApiResponse.ok(trackJson(result, meta))
    }

    /**
     * 圆角化。
     * body: {"radiusMeters":6, "minAngleDeg":45}
     */
    private fun handleRound(id: String, body: String): ApiResponse = withTrackLock(id) {
        val track = loadTrack(id) ?: return@withTrackLock ApiResponse.notFound("track $id not found")
        val o = parseBody(body)
        val radius = o.optDouble("radiusMeters", 6.0)
        val minAngle = o.optDouble("minAngleDeg", 45.0)
        if (!radius.isFinite() || !minAngle.isFinite()) {
            return@withTrackLock ApiResponse.badRequest("radiusMeters / minAngleDeg 必须是有限数")
        }

        val display = toDisplay(track)
        val result = com.ghostrun.core.route.TrackGeometry.roundCorners(display, radius, minAngle)
        saveTrack(id, fromDisplay(result))

        val meta = JSONObject()
            .put("op", "round")
            .put("radiusMeters", radius)
            .put("minAngleDeg", minAngle)
            .put("before", display.points.size)
            .put("after", result.points.size)
            .put("lenBefore", display.lengthMeters())
            .put("lenAfter", result.lengthMeters())
        ApiResponse.ok(trackJson(result, meta))
    }

    /**
     * 圆角 + 加密一步到位。
     * body: {"radiusMeters":6, "stepMeters":3}
     */
    private fun handleSmooth(id: String, body: String): ApiResponse = withTrackLock(id) {
        val track = loadTrack(id) ?: return@withTrackLock ApiResponse.notFound("track $id not found")
        val o = parseBody(body)
        val radius = o.optDouble("radiusMeters", 6.0)
        val step = o.optDouble("stepMeters", 3.0)
        if (!radius.isFinite() || !step.isFinite()) {
            return@withTrackLock ApiResponse.badRequest("radiusMeters / stepMeters 必须是有限数")
        }

        val display = toDisplay(track)
        val result = com.ghostrun.core.route.TrackGeometry.smooth(display, radius, step)
        saveTrack(id, fromDisplay(result))

        val meta = JSONObject()
            .put("op", "smooth")
            .put("radiusMeters", radius)
            .put("stepMeters", step)
            .put("before", display.points.size)
            .put("after", result.points.size)
        ApiResponse.ok(trackJson(result, meta))
    }

    /** body 为空或非法时返回空对象，避免整个请求挂掉。 */
    private fun parseBody(body: String): JSONObject = try {
        if (body.isBlank()) JSONObject()
        else org.json.JSONTokener(body).nextValue() as? JSONObject ?: JSONObject()
    } catch (_: Exception) {
        JSONObject()
    }

    // ---------- 导入 GPX / TCX ----------

    /**
     * body: `{"fileName":"晨跑.gpx","content":"<?xml ..."}`
     *
     * 前端把文件读成文本再发过来；解析统一走 core 的 [TrackImport]，
     * 和 App 端同一套规则（WGS-84 原样入库、非法坐标剔除、10MB 上限）。
     */
    private fun handleImport(body: String): ApiResponse {
        val src = parseBody(body)
        val fileName = src.optString("fileName").trim().ifBlank { "GPX/TCX" }
        val content = src.optString("content")
        val imported = try {
            TrackImport.parse(content, fileName = fileName)
        } catch (e: TrackImportException) {
            return ApiResponse.badRequest(e.message ?: "导入失败")
        }

        if (!imported.isUsable()) {
            return ApiResponse.badRequest(
                "「" + imported.name + "」有效点不足 2 个，或轨迹长度不足 1 米，无法导入。",
            )
        }

        // 导入文件里的 id 可能和现有路线重名；统一换成本地新 id 再落盘。
        val track = imported.copy(id = Track.defaultId())
        saveTrackFile(sanitizeFileName(track.id), track)
        // 存盘是 WGS-84，回给前端显示用 GCJ-02。
        return ApiResponse.created(trackJson(toDisplay(track)))
    }

    // ---------- 新建 / 示例 ----------

    private fun handleCreateTrack(body: String): ApiResponse {
        val src = if (body.isBlank()) {
            JSONObject().put("name", "未命名路线").put("points", JSONArray())
        } else {
            org.json.JSONTokener(body).nextValue() as? JSONObject
                ?: return ApiResponse.badRequest("body must be an object")
        }
        val name = src.optString("name").ifBlank { "未命名路线" }
        val loop = src.optBoolean("loop", true)

        val track = Track(
            id = Track.defaultId(),
            name = name,
            points = emptyList(),
            loop = loop,
            createdAt = System.currentTimeMillis(),
        )
        val fileName = sanitizeFileName(track.id)
        saveTrackFile(fileName, track)
        return ApiResponse.created(
            JSONObject().put("id", track.id).put("fileName", fileName).toString(),
        )
    }

    private fun handleDemo(): ApiResponse {
        // 示例：济南某处 200m 半径闭环，WGS-84 生成，转 GCJ-02 给前端
        val centerWgs = GeoPoint(36.667662, 117.027707, 55.0)
        val centerGcj = CoordTransform.wgs84ToGcj02(centerWgs)
        val demo = Track.loopAround("示例跑道", centerGcj, radiusMeters = 200.0, id = "demo")
        return ApiResponse.ok(trackJson(demo))
    }

    // ---------- 存取与坐标转换 ----------

    private fun loadTrack(id: String): Track? {
        val f = trackFile(id)
        if (!f.exists()) return null
        return try {
            TrackJsonCodec.decodeFile(f)
        } catch (_: Exception) {
            null
        }
    }

    private fun trackFile(id: String): File {
        val trimmed = id.trim()
        if (trimmed == "." || trimmed == ".." || trimmed.isEmpty()) {
            throw IllegalArgumentException("invalid track id")
        }
        // 约定名只是「提示」，不能直接采信：sanitizeFileName 是多对一映射，
        // 例如 id `a b` 与 `a_b` 都会落成 a_b.json。备份恢复时前者占 a_b.json、
        // 后者被挤到 a_b-2.json；若约定名存在就直接返回，删除/编辑 `a_b` 会误伤
        // `a b` 的文件（返回 200 却删错路线）。所以约定名命中时也必须核对文件内
        // 的真实 id，不符就按内容全目录查找；都找不到才退回约定名（新建场景）。
        val direct = File(tracksDir, sanitizeFileName(trimmed) + ".json")
        val file = if (direct.isFile && fileHasTrackId(direct, trimmed)) {
            direct
        } else {
            findFileByTrackId(trimmed) ?: direct
        }
        val basePath = tracksDir.canonicalFile.toPath()
        val targetPath = file.canonicalFile.toPath()
        if (!targetPath.startsWith(basePath)) {
            throw IllegalArgumentException("invalid track id")
        }
        return file
    }

    /** 文件存在且可解析，且文件内的路线 id 恰为 [id]（约定名快路径的真实性校验）。 */
    private fun fileHasTrackId(file: File, id: String): Boolean {
        val track = runCatching { TrackJsonCodec.decodeFile(file) }.getOrNull() ?: return false
        return track.id == id
    }

    /**
     * 扫目录按 track.id 找真实文件。
     *
     * 与 SyncTrackStore.readAll() 的口径一致：同一 id 出现在多个文件里时
     * 只认文件名排序最前的那份。
     */
    private fun findFileByTrackId(id: String): File? {
        val files = tracksDir.listFiles { f ->
            f.isFile && f.extension.equals("json", ignoreCase = true)
        } ?: return null
        for (f in files.sortedBy { it.name }) {
            val t = runCatching { TrackJsonCodec.decodeFile(f) }.getOrNull() ?: continue
            if (t.id == id) return f
        }
        return null
    }

    /**
     * 先写临时文件再原子替换：网页编辑与手机同步并发时，
     * 直接覆写可能让对方读到半截 JSON。
     */
    private fun saveTrack(id: String, track: Track) {
        writeAtomically(track, trackFile(id))
    }

    private fun writeAtomically(track: Track, target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        TrackJsonCodec.encodeToFile(track, tmp)
        try {
            java.nio.file.Files.move(
                tmp.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Throwable) {
            java.nio.file.Files.move(
                tmp.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun saveTrackFile(fileName: String, track: Track) {
        TrackJsonCodec.encodeToFile(track, trackFile(fileName))
    }

    /** 文件名安全化：只留字母数字点横线下划线，剥离前导点并限制长度。 */
    private fun sanitizeFileName(s: String): String =
        s.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trimStart('.')
            .take(64)
            .ifBlank { "track" }

    /** 存盘用：GCJ-02 → WGS-84。 */
    private fun fromDisplay(t: Track): Track = t.copy(
        points = t.points.map { p ->
            val wgs = CoordTransform.gcj02ToWgs84(GeoPoint(p.lat, p.lng, p.alt))
            TrackPoint(wgs.lat, wgs.lng, wgs.alt, env = p.env)
        },
    )

    /** 显示用：WGS-84 → GCJ-02。 */
    private fun toDisplay(t: Track): Track = t.copy(
        points = t.points.map { p ->
            val gcj = CoordTransform.wgs84ToGcj02(GeoPoint(p.lat, p.lng, p.alt))
            TrackPoint(gcj.lat, gcj.lng, gcj.alt, env = p.env)
        },
    )

    /** 转成给前端的 JSON（点已是 GCJ-02）。 */
    private fun trackJson(t: Track, meta: JSONObject? = null): String {
        val root = JSONObject()
        root.put("id", t.id)
        root.put("name", t.name)
        root.put("loop", t.loop)
        root.put("createdAt", t.createdAt)
        root.put("lengthMeters", t.lengthMeters())
        root.put("envAnchorCount", t.envAnchorCount())
        val arr = JSONArray()
        for (p in t.points) {
            val po = JSONObject().put("lat", p.lat).put("lng", p.lng).put("alt", p.alt)
            if (p.env != null) po.put("env", true)
            arr.put(po)
        }
        root.put("points", arr)
        // profile 原样回给前端：PUT 时带回来才不会把路线级模拟参数擦掉
        // （服务端 PUT 另有「用已有 profile 兜底」的合并逻辑，这里是让前端也能看到）。
        t.profile?.let { profile ->
            val p = JSONObject()
            profile.loopCount?.let { p.put("loopCount", it) }
            profile.pathJitterMeters?.let { p.put("pathJitterMeters", it) }
            profile.pathJitterSide?.let { p.put("pathJitterSide", it.name) }
            profile.altitudeJitterMeters?.let { p.put("altitudeJitterMeters", it) }
            profile.gnssSatelliteJitterRatio?.let { p.put("gnssSatelliteJitterRatio", it) }
            root.put("profile", p)
        }
        if (meta != null) root.put("_meta", meta)
        return root.toString()
    }

    // ---------- 日志查看与导出 ----------

    private fun handleLogs(method: String, segs: List<String>): ApiResponse {
        return when {
            method == "GET" && segs.size == 1 -> {
                val desktop = logStore.readDesktopTail(desktopLogProvider())
                val phoneLogs = logStore.listPhoneLogs()
                val desktopJson = JSONObject()
                    .put("available", desktop.available)
                    .put("fileName", desktop.fileName)
                    .put("path", desktop.path)
                    .put("sizeBytes", desktop.sizeBytes)
                    .put("updatedAt", desktop.updatedAt)
                    .put("totalLines", desktop.totalLines)
                    .put("truncated", desktop.truncated)
                    .put("lines", JSONArray(desktop.lines))
                val phoneArr = JSONArray()
                for (m in phoneLogs) {
                    phoneArr.put(
                        JSONObject()
                            .put("id", m.id)
                            .put("deviceId", m.deviceId)
                            .put("deviceName", m.deviceName)
                            .put("appVersion", m.appVersion)
                            .put("capturedAt", m.capturedAt)
                            .put("savedAt", m.savedAt)
                            .put("lineCount", m.lineCount)
                            .put("sizeBytes", m.sizeBytes),
                    )
                }
                ApiResponse.ok(
                    JSONObject()
                        .put("ok", true)
                        .put("desktop", desktopJson)
                        .put("phoneLogs", phoneArr)
                        .put("canRequestPhoneLogs", onRequestPhoneLogs != null)
                        .toString(),
                )
            }

            method == "GET" && segs.size == 3 && segs[1] == "desktop" && segs[2] == "export" -> {
                val file = desktopLogProvider()
                val text = logStore.readDesktopFull(file)
                    ?: return ApiResponse.notFound("desktop log not found")
                val name = file?.name?.takeIf { it.isNotBlank() } ?: "ghostrun-desktop.log"
                ApiResponse.download(text, name, "text/plain; charset=utf-8")
            }

            method == "POST" && segs.size == 3 && segs[1] == "phone" && segs[2] == "pull" -> {
                val triggered = onRequestPhoneLogs?.invoke() ?: false
                ApiResponse.ok(
                    JSONObject()
                        .put("ok", true)
                        .put("triggered", triggered)
                        .toString(),
                )
            }

            method == "DELETE" && segs.size == 2 && segs[1] == "phone" -> {
                val removed = logStore.clearPhoneLogs()
                ApiResponse.ok(JSONObject().put("ok", true).put("removed", removed).toString())
            }

            method == "GET" && segs.size == 3 && segs[1] == "phone" -> {
                val entry = logStore.getPhoneLog(segs[2])
                    ?: return ApiResponse.notFound("phone log not found")
                ApiResponse.ok(
                    JSONObject()
                        .put("ok", true)
                        .put("id", entry.meta.id)
                        .put("deviceId", entry.meta.deviceId)
                        .put("deviceName", entry.meta.deviceName)
                        .put("appVersion", entry.meta.appVersion)
                        .put("capturedAt", entry.meta.capturedAt)
                        .put("savedAt", entry.meta.savedAt)
                        .put("lineCount", entry.meta.lineCount)
                        .put("sizeBytes", entry.meta.sizeBytes)
                        .put("content", entry.content)
                        .toString(),
                )
            }

            method == "GET" && segs.size == 4 && segs[1] == "phone" && segs[3] == "export" -> {
                val entry = logStore.getPhoneLog(segs[2])
                    ?: return ApiResponse.notFound("phone log not found")
                ApiResponse.download(
                    entry.content,
                    "ghostrun-phone-${entry.meta.id}.log",
                    "text/plain; charset=utf-8",
                )
            }

            method == "DELETE" && segs.size == 3 && segs[1] == "phone" -> {
                val deleted = logStore.deletePhoneLog(segs[2])
                if (!deleted) ApiResponse.notFound("phone log not found")
                else ApiResponse.ok(JSONObject().put("ok", true).put("id", segs[2]).toString())
            }

            else -> ApiResponse.notFound("no route for $method /${segs.joinToString("/")}")
        }
    }
}
