package com.ghostrun.editor.sync

import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.core.sync.SyncTrackMeta
import com.ghostrun.core.sync.TrackFingerprint
import com.ghostrun.core.sync.TrackSyncPlanner
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * 起一个带路线库的 [SyncServer]，走真实 HTTP 验证 C2 的数据面：
 * 鉴权、列表、单条读取、乐观锁（baseHash 过期 → 409）。
 */
class SyncTrackApiTest {

    private var server: SyncServer? = null
    private val dataDir: File = Files.createTempDirectory("ghostrun-sync-tracks").toFile()

    @After
    fun tearDown() {
        server?.close()
        dataDir.deleteRecursively()
    }

    private fun track(id: String, name: String, points: Int = 3): Track = Track(
        id = id,
        name = name,
        points = List(points) { TrackPoint(24.78 + it * 0.0001, 113.59) },
        loop = false,
        createdAt = 1_700_000_000_000L,
    )

    private fun startServer(
        pairing: SyncPairing,
        onCommandResult: (String, String) -> Unit = { _, _ -> },
    ): SyncServer {
        val s = SyncServer(
            preferredPort = 0,
            pairing = pairing,
            deviceName = "TEST-PC",
            version = "0.0.0-test",
            tracks = SyncTrackStore(dataDir),
            stateProvider = { JSONObject().put("tracks", 0) },
            onCommandResult = onCommandResult,
        )
        s.start()
        server = s
        return s
    }

    private fun newPairing(): SyncPairing {
        val file = Files.createTempFile("ghostrun-sync-api", ".properties").toFile()
        file.delete()
        return SyncPairing(file)
    }

    private data class Response(val code: Int, val json: JSONObject)

    private fun call(
        port: Int,
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
        readTimeoutMs: Int = 3000,
    ): Response {
        val conn = (URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 3000
            readTimeout = readTimeoutMs
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            token?.let { setRequestProperty(SyncServer.TOKEN_HEADER, it) }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Response(code, runCatching { JSONObject(text) }.getOrElse { JSONObject() })
        } finally {
            conn.disconnect()
        }
    }

    private fun pair(port: Int, pairing: SyncPairing): String {
        val pin = pairing.openPairing()
        val resp = call(
            port,
            "POST",
            "/api/pair",
            """{"pin":"$pin","deviceId":"device-api-1","deviceName":"Pixel"}""",
        )
        assertEquals(200, resp.code)
        return resp.json.optString("token")
    }

    private fun putBody(baseHash: String?, track: Track): String {
        val obj = JSONObject().put("track", JSONObject(TrackJsonCodec.encode(track)))
        if (baseHash != null) obj.put("baseHash", baseHash)
        return obj.toString()
    }

    @Test
    fun `未带令牌时列表和单条都被拒`() {
        val s = startServer(newPairing())
        assertEquals(401, call(s.boundPort, "GET", "/api/sync/tracks").code)
        assertEquals(401, call(s.boundPort, "GET", "/api/sync/tracks/t1").code)
        assertEquals(
            401,
            call(s.boundPort, "PUT", "/api/sync/tracks/t1", putBody(null, track("t1", "路线"))).code,
        )
    }

    @Test
    fun `写入后列表和单条都能读到同一指纹`() {
        val pairing = newPairing()
        val s = startServer(pairing)
        val token = pair(s.boundPort, pairing)
        val track = track("t1", "操场十圈")

        val put = call(s.boundPort, "PUT", "/api/sync/tracks/t1", putBody(null, track), token)
        assertEquals(200, put.code)
        val hash = put.json.optString("hash")
        assertEquals(TrackFingerprint.of(track), hash)

        val list = call(s.boundPort, "GET", "/api/sync/tracks", token = token)
        assertEquals(200, list.code)
        val arr = list.json.optJSONArray("tracks")
        assertEquals(1, arr.length())
        val meta = arr.optJSONObject(0)
        assertEquals("t1", meta.optString("id"))
        assertEquals("操场十圈", meta.optString("name"))
        assertEquals(3, meta.optInt("pointCount"))
        assertEquals(hash, meta.optString("hash"))

        val single = call(s.boundPort, "GET", "/api/sync/tracks/t1", token = token)
        assertEquals(200, single.code)
        assertEquals(hash, single.json.optString("hash"))
        val decoded = TrackJsonCodec.decodeObject(single.json.optJSONObject("track"))
        assertEquals(track.name, decoded.name)
        assertEquals(track.points.size, decoded.points.size)
    }

    @Test
    fun `baseHash 过期返回 409 且不覆盖磁盘内容`() {
        val pairing = newPairing()
        val s = startServer(pairing)
        val token = pair(s.boundPort, pairing)
        val original = track("t1", "原始")
        val first = call(s.boundPort, "PUT", "/api/sync/tracks/t1", putBody(null, original), token)
        assertEquals(200, first.code)
        val oldHash = first.json.optString("hash")

        // 电脑端本地又改了一版
        val newer = track("t1", "电脑上改过")
        val second = call(s.boundPort, "PUT", "/api/sync/tracks/t1", putBody(oldHash, newer), token)
        assertEquals(200, second.code)
        val newHash = second.json.optString("hash")
        assertTrue(newHash != oldHash)

        // 手机拿旧基线再推：应 409，且返回当前指纹
        val stale = track("t1", "手机上改过")
        val conflict = call(s.boundPort, "PUT", "/api/sync/tracks/t1", putBody(oldHash, stale), token)
        assertEquals(409, conflict.code)
        assertEquals("conflict", conflict.json.optString("error"))
        assertEquals(newHash, conflict.json.optString("hash"))

        val read = call(s.boundPort, "GET", "/api/sync/tracks/t1", token = token)
        val decoded = TrackJsonCodec.decodeObject(read.json.optJSONObject("track"))
        assertEquals("电脑上改过", decoded.name)
    }

    @Test
    fun `baseHash 指向不存在的路线时按冲突处理`() {
        val pairing = newPairing()
        val s = startServer(pairing)
        val token = pair(s.boundPort, pairing)
        val resp = call(
            s.boundPort,
            "PUT",
            "/api/sync/tracks/ghost",
            putBody("deadbeef", track("ghost", "幽灵路线")),
            token,
        )
        assertEquals(409, resp.code)
        assertEquals("", resp.json.optString("hash"))
    }

    @Test
    fun `路径 id 与路线 id 不一致时拒收`() {
        val pairing = newPairing()
        val s = startServer(pairing)
        val token = pair(s.boundPort, pairing)
        val resp = call(
            s.boundPort,
            "PUT",
            "/api/sync/tracks/other",
            putBody(null, track("t1", "路线")),
            token,
        )
        assertEquals(400, resp.code)
        assertEquals("invalid_track", resp.json.optString("error"))
        assertEquals(0, call(s.boundPort, "GET", "/api/sync/tracks", token = token).json.optJSONArray("tracks").length())
    }

    @Test
    fun `读取不存在的路线返回 404`() {
        val pairing = newPairing()
        val s = startServer(pairing)
        val token = pair(s.boundPort, pairing)
        val resp = call(s.boundPort, "GET", "/api/sync/tracks/nope", token = token)
        assertEquals(404, resp.code)
        assertEquals("track_not_found", resp.json.optString("error"))
    }

    /**
     * 端到端模拟手机侧一轮同步：列表 → 规划 → 推送 → 再规划不再重复；
     * 电脑改过之后，手机拿旧基线拉取能拿到新内容。
     */
    @Test
    fun `首次推送后不重复，电脑改过后能按基线拉取`() {
        val pairing = newPairing()
        val s = startServer(pairing)
        val token = pair(s.boundPort, pairing)
        val phoneTrack = track("t1", "手机录的")

        fun remoteMeta(): List<SyncTrackMeta> {
            val list = call(s.boundPort, "GET", "/api/sync/tracks", token = token)
            val arr = list.json.optJSONArray("tracks")
            return (0 until arr.length()).map { i ->
                val o = arr.optJSONObject(i)
                SyncTrackMeta(o.optString("id"), o.optString("name"), o.optString("hash"), o.optInt("pointCount"))
            }
        }

        fun localMeta(t: Track) = listOf(
            SyncTrackMeta(t.id, t.name, TrackFingerprint.of(t), t.points.size),
        )

        val baselines = mutableMapOf<String, String>()

        // 首次：电脑空、手机有 → 推送
        val firstPlan = TrackSyncPlanner.plan(localMeta(phoneTrack), remoteMeta(), baselines)
        assertEquals(1, firstPlan.pushes.size)
        val firstPut = call(
            s.boundPort,
            "PUT",
            "/api/sync/tracks/t1",
            putBody(null, phoneTrack),
            token,
        )
        assertEquals(200, firstPut.code)
        baselines[phoneTrack.id] = firstPut.json.optString("hash")

        // 第二次：两端一致 → 什么都不做
        val secondPlan = TrackSyncPlanner.plan(localMeta(phoneTrack), remoteMeta(), baselines)
        assertTrue(secondPlan.isEmpty)

        // 电脑端改过 → 手机拿旧基线应拉取
        val editedOnPc = track("t1", "电脑改过")
        val pcPut = call(
            s.boundPort,
            "PUT",
            "/api/sync/tracks/t1",
            putBody(baselines["t1"], editedOnPc),
            token,
        )
        assertEquals(200, pcPut.code)
        val thirdPlan = TrackSyncPlanner.plan(localMeta(phoneTrack), remoteMeta(), baselines)
        assertEquals(1, thirdPlan.pulls.size)

        val pulled = call(s.boundPort, "GET", "/api/sync/tracks/t1", token = token)
        val decoded = TrackJsonCodec.decodeObject(pulled.json.optJSONObject("track"))
        assertEquals("电脑改过", decoded.name)
    }

    @Test
    fun `电脑发起的同步命令经长轮询交给手机并回报结果`() {
        val pairing = newPairing()
        val received = java.util.concurrent.atomic.AtomicReference<JSONObject>()
        val reported = java.util.concurrent.atomic.AtomicReference<String?>()
        val s = startServer(pairing) { _, summary -> reported.set(summary) }
        val token = pair(s.boundPort, pairing)

        val poller = Thread {
            received.set(
                call(
                    s.boundPort,
                    "GET",
                    "/api/sync/commands?wait=5",
                    token = token,
                    readTimeoutMs = 10_000,
                ).json,
            )
        }
        poller.start()
        Thread.sleep(300)
        val id = s.requestSync("pull")
        poller.join(12_000)

        val command = received.get()?.optJSONObject("command")
        assertEquals(id, command?.optString("id"))
        assertEquals("pull", command?.optString("mode"))

        val result = call(
            s.boundPort,
            "POST",
            "/api/sync/commands/$id/result",
            """{"ok":true,"summary":"已从电脑拉取 2 条"}""",
            token,
        )
        assertEquals(200, result.code)
        assertEquals("已从电脑拉取 2 条", reported.get())
    }

    @Test
    fun `未带令牌不能取同步命令`() {
        val s = startServer(newPairing())
        assertEquals(401, call(s.boundPort, "GET", "/api/sync/commands?wait=0").code)
    }
}
