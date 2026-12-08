package com.ghostrun.core.io

import com.ghostrun.core.geo.Geo
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackPoint
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.xml.parsers.SAXParser
import javax.xml.parsers.SAXParserFactory

/** 支持的导入格式。 */
enum class TrackFormat { GPX, TCX }

/**
 * 导入失败的可识别异常（issue #72）。
 *
 * 与「解析成功但轨迹不可用（空轨迹 / 单点）」区分开：后者返回 [Track]，由调用方用
 * [Track.isUsable] 拒绝；[TrackImportException] 只用于「这份文件根本读不出轨迹」，
 * 绝不能在畸形输入下静默返回空路线——那会走到「注入默认坐标」的反模式。
 */
class TrackImportException(
    val reason: Reason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Reason {
        /** 输入为空（空白文本 / 0 字节文件）。 */
        EMPTY_INPUT,

        /** 超过 [TrackImport.MAX_IMPORT_BYTES] 上限。 */
        FILE_TOO_LARGE,

        /** 扩展名与内容都认不出是 GPX / TCX。 */
        UNSUPPORTED_FORMAT,

        /** XML 本身畸形（未闭合标签、非法字符等）。 */
        MALFORMED_XML,
    }
}

/**
 * GPX / TCX 导入的统一入口（docs/lan-sync-plan.md §4 / issue #72）。
 *
 * - 格式解析：优先用调用方给的 [TrackFormat]；否则按文件名扩展名；再否则按内容嗅探。
 * - 坐标系：GPX / TCX 一律视为 **WGS-84**，这里不做任何转换，直接存 WGS-84；
 *   展示层才用 `core.geo.CoordTransform` 转 GCJ-02（AGENTS §3.1）。
 * - 非法坐标（NaN / 越界 / (0,0)）按 [TrackJsonCodec.isValidCoordinate] 同款规则剔除。
 * - 空轨迹 / 单点不报错，返回 `Track.isUsable() == false` 的结果，由调用方拒绝导入。
 */
object TrackImport {

    /** 导入文件上限：10 MB。 */
    const val MAX_IMPORT_BYTES: Int = 10 * 1024 * 1024

    /**
     * 解析 GPX / TCX 文本。
     *
     * @param format 已知格式；为 null 时按 [fileName] 扩展名或内容嗅探。
     * @param fileName 原始文件名（只用来取扩展名和兜底路线名，可为 null）。
     * @throws TrackImportException 输入为空 / 超大 / 格式未知 / XML 畸形。
     */
    fun parse(
        text: String,
        format: TrackFormat? = null,
        fileName: String? = null,
    ): Track {
        // 字符数已经超过上限时，UTF-8 字节数一定也超过（每个 UTF-16 char 至少占 1 字节）。
        if (text.length > MAX_IMPORT_BYTES) {
            throw TrackImportException(
                TrackImportException.Reason.FILE_TOO_LARGE,
                "文件超过 ${MAX_IMPORT_BYTES / 1024 / 1024}MB 上限",
            )
        }
        if (text.isBlank()) {
            throw TrackImportException(TrackImportException.Reason.EMPTY_INPUT, "文件内容为空")
        }

        val resolved = format ?: formatForFileName(fileName) ?: sniffFormat(text)
        if (resolved == null) {
            throw TrackImportException(
                TrackImportException.Reason.UNSUPPORTED_FORMAT,
                "无法识别格式，仅支持 .gpx / .tcx",
            )
        }
        val fallbackName = fallbackName(fileName, resolved)
        return when (resolved) {
            TrackFormat.GPX -> GpxCodec.parse(text, fallbackName)
            TrackFormat.TCX -> TcxCodec.parse(text, fallbackName)
        }
    }

    /**
     * 解析 GPX / TCX 原始字节（App 读文件用这个重载，能按真实字节数卡 10MB 上限）。
     *
     * @throws TrackImportException 超大 / 空文件 / 格式未知 / XML 畸形。
     */
    fun parse(
        bytes: ByteArray,
        format: TrackFormat? = null,
        fileName: String? = null,
    ): Track {
        if (bytes.size > MAX_IMPORT_BYTES) {
            throw TrackImportException(
                TrackImportException.Reason.FILE_TOO_LARGE,
                "文件超过 ${MAX_IMPORT_BYTES / 1024 / 1024}MB 上限",
            )
        }
        if (bytes.isEmpty()) {
            throw TrackImportException(TrackImportException.Reason.EMPTY_INPUT, "文件内容为空")
        }
        return parse(String(bytes, Charsets.UTF_8), format, fileName)
    }

    /** 按扩展名判断格式；不认识返回 null（交给内容嗅探）。 */
    fun formatForFileName(fileName: String?): TrackFormat? {
        val name = fileName?.trim().orEmpty()
        if (name.isEmpty()) return null
        val ext = name.substringAfterLast('/').substringAfterLast('\\')
            .substringAfterLast('.', missingDelimiterValue = "")
            .lowercase()
        return when (ext) {
            "gpx" -> TrackFormat.GPX
            "tcx" -> TrackFormat.TCX
            else -> null
        }
    }

    /**
     * 内容嗅探：看 XML 根元素而不是扩展名，兼容网盘 / 聊天软件改过名的文件。
     *
     * 只扫开头一小段，避免为嗅探把 10MB 文件整体 lowercase 一遍。
     */
    fun sniffFormat(text: String): TrackFormat? {
        val head = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            .take(2048)
            .lowercase()
        return when {
            head.contains("<gpx") -> TrackFormat.GPX
            head.contains("<trainingcenterdatabase") || head.contains("<tcx") -> TrackFormat.TCX
            else -> null
        }
    }

    private fun fallbackName(fileName: String?, format: TrackFormat): String {
        val base = fileName?.trim().orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBeforeLast('.', missingDelimiterValue = "")
            .trim()
        if (base.isNotEmpty()) return base
        return when (format) {
            TrackFormat.GPX -> "GPX 路线"
            TrackFormat.TCX -> "TCX 路线"
        }
    }
}

/**
 * GPX / TCX 共用的 XML 与点位工具。
 *
 * 用 JDK 自带的 `javax.xml.parsers`（Android 与桌面 JVM 都可用），不引入第三方 XML 库。
 * 能关的外部实体特性就关，个别特性在当前解析器不支持时静默跳过（Android Expat 不认
 * `disallow-doctype-decl`，但也不会去拉外部 DTD）。
 */
internal object TrackImportXml {

    /** 首尾距离小于该值视为闭环（GPX / TCX 本身没有 loop 标记，只能靠几何推断）。 */
    const val LOOP_CLOSE_TOLERANCE_METERS: Double = 10.0

    fun parseXml(text: String, handler: DefaultHandler) {
        try {
            // 手机 / 运动健康 App 导出的 UTF-8 文件可能带 BOM；StringReader 不会像
            // 字节流那样自动识别 BOM，Xerces 会把它当成 prolog 里的非法内容。
            newSaxParser().parse(InputSource(StringReader(text.trimStart('\uFEFF'))), handler)
        } catch (e: TrackImportException) {
            throw e
        } catch (e: Exception) {
            throw TrackImportException(
                TrackImportException.Reason.MALFORMED_XML,
                "XML 解析失败：" + (e.message ?: e.javaClass.simpleName),
                e,
            )
        }
    }

    private fun newSaxParser(): SAXParser {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = true
        runCatching {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        runCatching {
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        }
        runCatching {
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        runCatching {
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        return factory.newSAXParser()
    }

    /**
     * 把 lat / lon / ele 原始文本变成 [TrackPoint]；任何一项不合法就返回 null（该点剔除）。
     */
    fun createPoint(latText: String?, lngText: String?, altText: String?): TrackPoint? {
        val lat = latText?.trim()?.toDoubleOrNull() ?: return null
        val lng = lngText?.trim()?.toDoubleOrNull() ?: return null
        if (!TrackJsonCodec.isValidCoordinate(lat, lng)) return null
        val alt = altText?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
        return TrackPoint(lat, lng, alt)
    }

    /** ISO-8601 时间 → epoch 毫秒；缺失 / 非法返回 null。 */
    fun parseTimeMillis(raw: String?): Long? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .recoverCatching { Instant.parse(value).toEpochMilli() }
            .recoverCatching {
                LocalDateTime.parse(value).atZone(ZoneOffset.UTC).toInstant().toEpochMilli()
            }
            .getOrNull()
    }

    /**
     * 组装最终 [Track]。
     *
     * - 空 / 单点：原样返回（`isUsable()` 为 false），由调用方拒绝；
     * - 闭环：首尾距离 <= [LOOP_CLOSE_TOLERANCE_METERS] 且至少 3 个点；否则按开环，
     *   避免模拟器把开环路线首点追加到末尾、凭空多出一段跳跃；
     * - createdAt：优先用文件里第一个有效点的 `<time>`，没有就用当前时间。
     */
    fun buildTrack(
        id: String,
        name: String,
        points: List<TrackPoint>,
        createdAt: Long?,
    ): Track {
        val loop = points.size >= 3 &&
            Geo.distanceMeters(points.first().toGeo(), points.last().toGeo()) <=
            LOOP_CLOSE_TOLERANCE_METERS
        return Track(
            id = id,
            name = name.trim().ifBlank { "未命名路线" },
            points = points,
            loop = loop,
            createdAt = createdAt ?: System.currentTimeMillis(),
        )
    }
}
