package com.ghostrun.core.io

import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import org.xml.sax.helpers.DefaultHandler

/**
 * TCX 解析（docs/lan-sync-plan.md §4 / issue #72）。
 *
 * 支持的结构：
 * - `<TrainingCenterDatabase><Activities><Activity><Lap><Track><Trackpoint>`
 *   `<Time>` / `<Position><LatitudeDegrees>` / `<LongitudeDegrees>` / `<AltitudeMeters>`
 * - `<Courses><Course><Name>` 这种课程文件也能读（同样按 `<Track><Trackpoint>` 收点）；
 * - 一个 Activity 的多个 Lap（间歇跑）按顺序拼成同一条路线；
 * - 多个 Activity / Course 时取**第一个有有效点的容器**，不把两次活动拼成一条；
 * - 没有 `<Position>` 的 Trackpoint（暂停、心率采样）直接跳过；
 * - `<Time>` 不逐点保存（`TrackPoint` 没有时间字段），只取第一个有效点的时间作为 `Track.createdAt`。
 *
 * 坐标系：TCX 规范是 WGS-84，这里**不做任何转换**。
 */
object TcxCodec {

    fun parse(text: String, fallbackName: String = "TCX 路线"): Track {
        val handler = TcxHandler()
        TrackImportXml.parseXml(text, handler)

        // 没有 <Lap>/<Course> 容器时，点是直接挂在根下的（looseBuffer）。
        // 以前只读 handler.points，这种 TCX 会解析成空路线。
        val usingLoose = handler.points.isEmpty()
        val points = handler.points.ifEmpty { handler.loosePoints }
        val name = handler.name ?: fallbackName

        return TrackImportXml.buildTrack(
            id = Track.defaultId(),
            name = name,
            points = points,
            // 时间跟着「被选中的容器」走：多个 Activity/Course 时不能拿文件里
            // 另一条活动的时间当本路线的创建时间。
            createdAt = if (usingLoose) handler.looseTimeMillis else handler.timeMillis,
        )
    }

    private class SegmentBuffer {
        val points = ArrayList<TrackPoint>()
        var name: String? = null

        /** 本容器里第一个有效点的时间；不与文件内其它容器共享。 */
        var firstTimeMillis: Long? = null
    }

    private class TcxHandler : DefaultHandler() {

        private val path = ArrayList<String>()
        private val containers = ArrayList<SegmentBuffer>()
        private val looseBuffer = SegmentBuffer()

        var points: List<TrackPoint> = emptyList()
            private set
        /** 不在任何 <Lap>/<Course> 容器里的游离点；points 为空时兜底用。 */
        val loosePoints: List<TrackPoint> get() = looseBuffer.points
        var name: String? = null
            private set

        /** 被选中的容器 / 游离点缓冲各自的创建时间。 */
        var timeMillis: Long? = null
            private set
        var looseTimeMillis: Long? = null
            private set

        private var inPoint = false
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
            attributes: org.xml.sax.Attributes?,
        ) {
            val tag = tagName(localName, qName)
            path.add(tag)
            val parent = if (path.size >= 2) path[path.size - 2] else null

            when (tag) {
                "activity", "course" -> containers.add(SegmentBuffer())

                "trackpoint" -> beginPoint()

                "name" -> if (parent == "course") beginCapture("name", "courseName")

                "latitudedegrees" -> if (inPoint && parent == "position") {
                    beginCapture("latitudedegrees", "lat")
                }

                "longitudedegrees" -> if (inPoint && parent == "position") {
                    beginCapture("longitudedegrees", "lng")
                }

                "altitudemeters" -> if (inPoint && parent == "trackpoint") {
                    beginCapture("altitudemeters", "alt")
                }

                "time" -> if (inPoint && parent == "trackpoint") {
                    beginCapture("time", "time")
                }
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = tagName(localName, qName)

            if (captureTag == tag) {
                val captured = capturedText.toString().trim()
                when (captureTarget) {
                    "courseName" -> containers.lastOrNull()?.let {
                        if (it.name.isNullOrBlank()) it.name = captured
                    }
                    "lat" -> if (inPoint) curLat = captured
                    "lng" -> if (inPoint) curLng = captured
                    "alt" -> if (inPoint) curAlt = captured
                    "time" -> if (inPoint) curTime = captured
                }
                captureTag = null
                captureTarget = null
                capturedText.setLength(0)
            }

            when (tag) {
                "trackpoint" -> if (inPoint) finishPoint()

                "activity", "course" -> {
                    val buffer = containers.removeAt(containers.lastIndex)
                    if (points.isEmpty() && buffer.points.isNotEmpty()) {
                        points = buffer.points
                        name = buffer.name
                        timeMillis = buffer.firstTimeMillis
                    }
                }
            }

            if (path.isNotEmpty()) path.removeAt(path.lastIndex)
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (captureTag != null) capturedText.append(ch, start, length)
        }

        /**
         * 只有位于 `<Track>` 里的 `<Trackpoint>` 才算轨迹采样；
         * CoursePoint（转弯提示）等其他元素一律忽略。
         */
        private fun beginPoint() {
            if (!path.any { it == "track" }) {
                inPoint = false
                return
            }
            inPoint = true
            curLat = null
            curLng = null
            curAlt = null
            curTime = null
        }

        private fun finishPoint() {
            val point = TrackImportXml.createPoint(curLat, curLng, curAlt)
            if (point != null) {
                val target = containers.lastOrNull() ?: looseBuffer
                target.points.add(point)
                // 只记本容器里第一个有效点的时间，作为这条路线的创建时间。
                if (target.firstTimeMillis == null) {
                    target.firstTimeMillis = TrackImportXml.parseTimeMillis(curTime)
                }
                if (target === looseBuffer) {
                    looseTimeMillis = looseBuffer.firstTimeMillis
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
