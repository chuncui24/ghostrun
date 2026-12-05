package com.ghostrun.editor.map

import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import javafx.scene.web.WebEngine
import javafx.scene.web.WebView
import netscape.javascript.JSObject

/**
 * 高德地图桥接。
 *
 * 职责：
 * - 把 Kotlin 的轨迹数据推给 JS 画线
 * - 把 JS 的点击/视图变化回调给 Kotlin
 * - 管理 WebView 的生命周期
 *
 * 坐标约定：**全部用 GCJ-02**（高德坐标系）。
 * 编辑器里用户看到、点到的都是 GCJ-02；保存时再用 core 的
 * CoordTransform 转成 WGS-84 存盘，因为注入系统定位必须用 WGS-84。
 */
class AmapBridge(
    private val config: AmapWebConfig,
    private val onMapClick: (lat: Double, lng: Double) -> Unit,
    private val onViewChanged: (lat: Double, lng: Double, zoom: Double) -> Unit,
    private val onMapReady: () -> Unit,
) {
    private var engine: WebEngine? = null
    private var bridgeObj: Any? = null
    private var httpServer: MapHttpServer? = null

    /** 地图是否已就绪（可以推数据了）。 */
    @Volatile
    var ready: Boolean = false
        private set

    /**
     * 创建 WebView 并加载地图页面。
     *
     * 必须在 JavaFX Application Thread 上调用。
     */
    fun createWebView(width: Double, height: Double): WebView {
        val view = WebView()
        view.prefWidth = width
        view.prefHeight = height
        val eng = view.engine
        engine = eng

        // 诊断：把 JS 控制台消息打到 Java 控制台
        eng.setOnAlert { event ->
            println("[AmapBridge/JS alert] ${event.data}")
        }
        eng.setOnError { event ->
            println("[AmapBridge/JS error] ${event.exception?.message ?: event.toString()}")
        }
        eng.locationProperty().addListener { _, _, newLoc ->
            println("[AmapBridge] location -> $newLoc")
        }
        eng.loadWorker.stateProperty().addListener { _, old, new ->
            println("[AmapBridge] load state: $old -> $new")
            when (new) {
                javafx.concurrent.Worker.State.SUCCEEDED -> {
                    attachBridge(eng)
                    // 主动探一下页面状态
                    probePage(eng)
                }
                javafx.concurrent.Worker.State.FAILED ->
                    println("[AmapBridge] page load failed: ${eng.loadWorker.exception?.message}")
                javafx.concurrent.Worker.State.RUNNING ->
                    println("[AmapBridge] page running")
                else -> Unit
            }
        }
        eng.loadWorker.exceptionProperty().addListener { _, _, ex ->
            if (ex != null) println("[AmapBridge] load exception: ${ex.message}")
        }

        // 用本地 HTTP 服务加载页面。
        // loadContent() 的内存页面被 WebKit 禁止加载外部 <script src>，
        // 高德 loader.js 因此永远不执行；真实 URL 没有这个限制。
        val html = MapPageHtml.render(config.key, config.securityJsCode)
        println("[AmapBridge] loading html (${html.length} chars), key configured=${config.isComplete()}")

        val srv = MapHttpServer(html)
        val url = srv.start()
        httpServer = srv
        println("[AmapBridge] local server at $url")
        eng.load(url)
        return view
    }

    /** 页面加载后主动查一下 JS 侧状态。 */
    private fun probePage(eng: WebEngine) {
        try {
            fun q(expr: String): String = try {
                eng.executeScript(expr)?.toString() ?: "null"
            } catch (t: Throwable) {
                "ERR:${t.message}"
            }

            println("[AmapBridge] --- probe ---")
            println("[AmapBridge] typeof AMap            = ${q("typeof AMap")}")
            println("[AmapBridge] typeof window.ghostrunApi = ${q("typeof window.ghostrunApi")}")
            println("[AmapBridge] typeof window.__log      = ${q("typeof window.__log")}")
            println("[AmapBridge] typeof window.__amapLoadState = ${q("typeof window.__amapLoadState")}")
            println("[AmapBridge] __amapLoadState          = ${q("window.__amapLoadState")}")
            println("[AmapBridge] __amapLoadError          = ${q("window.__amapLoadError")}")
            println("[AmapBridge] scripts count            = ${q("document.scripts.length")}")
            println("[AmapBridge] log el exists            = ${q("!!document.getElementById('log')")}")
            println("[AmapBridge] log text len             = ${q("(document.getElementById('log')||{textContent:''}).textContent.length")}")
            println("[AmapBridge] log text                 = <<${q("(document.getElementById('log')||{textContent:''}).textContent")}>>")
            println("[AmapBridge] AMapLoader               = ${q("typeof window.AMapLoader")}")
            println("[AmapBridge] loader global keys       = ${q("Object.keys(window).filter(function(k){return /amap|AMap/i.test(k)}).join(',')")}")
            println("[AmapBridge] err text                 = ${q("(document.getElementById('err')||{textContent:''}).textContent")}")
            println("[AmapBridge] securityJsCode set       = ${q("(window._AMapSecurityConfig||{}).securityJsCode ? 'yes' : 'no'")}")
        } catch (t: Throwable) {
            println("[AmapBridge] probe failed: ${t.message}")
        }
    }

    /**
     * 页面加载成功后，把 Kotlin 对象挂到 window 上。
     *
     * JSObject.allowPublicAccess 必须开，否则 JS 调不到 Kotlin 方法。
     */
    private fun attachBridge(eng: WebEngine) {
        try {
            val win = eng.executeScript("window") as? JSObject ?: return
            val bridge = Bridge()
            bridgeObj = bridge
            win.setMember("ghostrun", bridge)
            ready = true
            println("[AmapBridge] bridge attached")
        } catch (t: Throwable) {
            println("[AmapBridge] attach failed: ${t.message}")
        }
    }

    /** 把轨迹推给 JS 画线。坐标必须是 GCJ-02。 */
    fun pushTrack(track: Track) {
        val eng = engine ?: return
        if (!ready) return
        try {
            val json = TrackJsonCodec.encode(track)
            // JS 侧收到后解析 points[].lat/lng 当 GCJ-02 用
            eng.executeScript("window.ghostrunApi && window.ghostrunApi.setTrack(" + jsQuote(json) + ")")
        } catch (t: Throwable) {
            println("[AmapBridge] pushTrack failed: ${t.message}")
        }
    }

    /** 设置地图视图。 */
    fun setView(lat: Double, lng: Double, zoom: Double) {
        val eng = engine ?: return
        if (!ready) return
        try {
            eng.executeScript("window.ghostrunApi && window.ghostrunApi.setView($lat, $lng, $zoom)")
        } catch (t: Throwable) {
            println("[AmapBridge] setView failed: ${t.message}")
        }
    }

    /** 清空轨迹。 */
    fun clearTrack() {
        val eng = engine ?: return
        if (!ready) return
        try {
            eng.executeScript("window.ghostrunApi && window.ghostrunApi.clearTrack()")
        } catch (_: Throwable) {
        }
    }

    /** 查询当前视图，返回 GCJ-02 坐标和缩放。 */
    fun getView(): Triple<Double, Double, Double>? {
        val eng = engine ?: return null
        if (!ready) return null
        return try {
            val raw = eng.executeScript("window.ghostrunApi && window.ghostrunApi.getView()") as? String
                ?: return null
            // 简单解析 {"lat":x,"lng":y,"zoom":z}
            val lat = Regex("\"lat\"\\s*:\\s*(-?[\\d.]+)").find(raw)?.groupValues?.get(1)?.toDoubleOrNull()
            val lng = Regex("\"lng\"\\s*:\\s*(-?[\\d.]+)").find(raw)?.groupValues?.get(1)?.toDoubleOrNull()
            val zoom = Regex("\"zoom\"\\s*:\\s*(-?[\\d.]+)").find(raw)?.groupValues?.get(1)?.toDoubleOrNull()
            if (lat != null && lng != null && zoom != null) Triple(lat, lng, zoom) else null
        } catch (_: Throwable) {
            null
        }
    }

    /** 页面卸载时调用。 */
    fun dispose() {
        ready = false
        bridgeObj = null
        engine = null
        try {
            httpServer?.close()
        } catch (_: Throwable) {
        }
        httpServer = null
    }

    /** JS 调用的回调入口。 */
    inner class Bridge {
        fun onMapClick(lat: Double, lng: Double) {
            onMapClick(lat, lng)
        }

        fun onViewChanged(lat: Double, lng: Double, zoom: Double) {
            onViewChanged(lat, lng, zoom)
        }

        fun onMapReady() {
            ready = true
            onMapReady()
        }
    }

    companion object {
        /** 把字符串转成 JS 字面量（处理引号和反斜杠）。 */
        fun jsQuote(s: String): String {
            val sb = StringBuilder(s.length + 16)
            sb.append('"')
            for (c in s) {
                when (c) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    '<' -> sb.append("\\u003c")
                    '>' -> sb.append("\\u003e")
                    '&' -> sb.append("\\u0026")
                    else -> sb.append(c)
                }
            }
            sb.append('"')
            return sb.toString()
        }
    }
}
