package com.ghostrun.core.io

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/**
 * GPX 解析（docs/lan-sync-plan.md §4 / issue #72）。
 *
 * 支持的结构：
 * - `<gpx><trk><name>…</name><trkseg><trkpt lat="…" lon="…"><ele>…</ele><time>…</time></trkpt>…`
 * - 没有 `<trk>` 时退回 `<rte><rtept lat lon>`（部分规划软件只写路线点）；
 * - 一个文件里有多条 `<trk>` 时取**第一条有有效点的轨迹**，不把多条活动拼成一条；
 * - `<time>` 不逐点保存（`TrackPoint` 没有时间字段），只用第一个有效点的时刻作为 `Track.createdAt`。
 *
 * 坐标系：GPX 规范是 WGS-84，这里**不做任何转换**。
 */
object GpxCodec {

    fun parse(text: String, fallbackName: String = "GPX 路线"): Track {
        val handler = GpxHandler()
        TrackImportXml.parseXml(text, handler)

        val usingRoute = handler.trackPoints.isEmpty()
        val points = if (usingRoute) handler.routePoints else handler.trackPoints
        val name = (if (usingRoute) handler.routeName else handler.trackName)
            ?: handler.metadataName
            ?: fallbackName

        return TrackImportXml.buildTrack(
            id = Track.defaultId(),
            name = name,
            points = points,
            // 时间必须跟着「被选中的那个容器」走：以前用文件级 firstTime，
            // 文件里先出现 <rte> 再出现 <trk> 时，导入的路线会拿到另一条路线的时间。
            createdAt = if (usingRoute) handler.routeTimeMillis else handler.trackTimeMillis,
        )
    }

    private class SegmentBuffer {
        val points = ArrayList<TrackPoint>()
        var name: String? = null

        /** 本容器里第一个有效点的时间；不与文件内其它容器共享。 */
        var firstTimeMillis: Long? = null
    }

    private class GpxHandler : DefaultHandler() {

        private val path = ArrayList<String>()
        private val trkBuffers = ArrayList<SegmentBuffer>()
        private val rteBuffers = ArrayList<SegmentBuffer>()

        var trackPoints: List<TrackPoint> = emptyList()
            private set
        var routePoints: List<TrackPoint> = emptyList()
            private set
        var trackName: String? = null
            private set
        var routeName: String? = null
            private set
        var metadataName: String? = null
            private set

        /** 被选中的 <trk> / <rte> 容器各自的创建时间。 */
        var trackTimeMillis: Long? = null
            private set
        var routeTimeMillis: Long? = null
            private set

        private var inPoint = false
        private var pointIsRoute = false
        private var curLat: String? = null
        private var curLng: String? = null
        private var curAlt: String? = null
        private var curTime: String? = null

        private var captureTag: String? = null
        private var captureTarget: String? = null
        private val capturedText = StringBuilder()

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes,
        ) {
            val tag = tagName(localName, qName)
            path.add(tag)
            val parent = if (path.size >= 2) path[path.size - 2] else null

            when (tag) {
                "trk" -> trkBuffers.add(SegmentBuffer())
                "rte" -> rteBuffers.add(SegmentBuffer())

                "trkpt" -> beginPoint(attributes, route = false)
                "rtept" -> beginPoint(attributes, route = true)

                "name" -> when {
                    path.contains("metadata") -> beginCapture("name", "metadataName")
                    parent == "trk" -> beginCapture("name", "trackName")
                    parent == "rte" -> beginCapture("name", "routeName")
                }

                // 只收 trkpt / rtept 的直接子元素，避免扩展块里同名标签把值覆盖掉。
                "ele" -> if (parent == "trkpt" || parent == "rtept") {
                    beginCapture("ele", "alt")
                }

                "time" -> if (parent == "trkpt" || parent == "rtept") {
                    beginCapture("time", "time")
                }
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = tagName(localName, qName)

            if (captureTag == tag) {
                val captured = capturedText.toString().trim()
                when (captureTarget) {
                    "metadataName" -> if (metadataName.isNullOrBlank()) metadataName = captured
                    "trackName" -> trkBuffers.lastOrNull()?.let { if (it.name.isNullOrBlank()) it.name = captured }
                    "routeName" -> rteBuffers.lastOrNull()?.let { if (it.name.isNullOrBlank()) it.name = captured }
                    "alt" -> if (inPoint) curAlt = captured
                    "time" -> if (inPoint) curTime = captured
                }
                captureTag = null
                captureTarget = null
                capturedText.setLength(0)
            }

            when (tag) {
                "trkpt", "rtept" -> {
                    if (inPoint && pointIsRoute == (tag == "rtept")) finishPoint()
                }

                "trk" -> {
                    val buffer = trkBuffers.removeAt(trkBuffers.lastIndex)
                    if (trackPoints.isEmpty() && buffer.points.isNotEmpty()) {
                        trackPoints = buffer.points
                        trackName = buffer.name
                        trackTimeMillis = buffer.firstTimeMillis
                    }
                }

                "rte" -> {
                    val buffer = rteBuffers.removeAt(rteBuffers.lastIndex)
                    if (routePoints.isEmpty() && buffer.points.isNotEmpty()) {
                        routePoints = buffer.points
                        routeName = buffer.name
                        routeTimeMillis = buffer.firstTimeMillis
                    }
                }
            }

            if (path.isNotEmpty()) path.removeAt(path.lastIndex)
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (captureTag != null) capturedText.append(ch, start, length)
        }

        private fun beginPoint(attributes: Attributes, route: Boolean) {
            val hasBuffer = if (route) rteBuffers.isNotEmpty() else trkBuffers.isNotEmpty()
            if (!hasBuffer) {
                inPoint = false
                return
            }
            inPoint = true
            pointIsRoute = route
            curLat = attributes.getValue("lat")
            curLng = attributes.getValue("lon")
            curAlt = null
            curTime = null
        }

        private fun finishPoint() {
            val point = TrackImportXml.createPoint(curLat, curLng, curAlt)
            if (point != null) {
                val buffer = if (pointIsRoute) rteBuffers.lastOrNull() else trkBuffers.lastOrNull()
                buffer?.points?.add(point)
                // 只记本容器里第一个「有效点」的时间，作为这条路线的创建时间。
                if (buffer != null && buffer.firstTimeMillis == null) {
                    buffer.firstTimeMillis = TrackImportXml.parseTimeMillis(curTime)
                }
            }
            inPoint = false
            curLat = null
            curLng = null
            curAlt = null
            curTime = null
        }

        private fun beginCapture(tag: String, target: String) {
            captureTag = tag
            captureTarget = target
            capturedText.setLength(0)
        }

        private fun tagName(localName: String?, qName: String?): String {
            val raw = localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty()
            return raw.substringAfter(':').lowercase()
        }
    }
}
