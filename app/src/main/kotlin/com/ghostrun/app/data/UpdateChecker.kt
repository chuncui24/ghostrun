package com.ghostrun.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * 内置更新检查（阶段 2，2026-12-13）。
 *
 * 对标 LocationInfo 的做法：直接问 GitHub Releases API，命中就直接给下载页，
 * 不依赖任何第三方 SDK、不需要账号、也没有后台常驻。
 *
 * 设计约束：
 * - **只在用户主动点「检查更新」时联网**，不做开机自检、不做轮询；
 * - 首选 GitHub Releases API；被限流 / 被墙时回退仓库根目录的 `update.json`
 *   （jsDelivr → raw.githubusercontent，维护者发版时同步该文件）；
 * - 只读版本号 / 下载页 / 更新说明，不下载 APK、不自动安装；
 * - 版本比较按 [compareVersion] 的语义化规则，预发布后缀（`-beta`）视为低于正式版；
 * - 网络失败 / JSON 异常一律返回 [UpdateCheckResult.Failed]，不抛给 UI。
 */
object UpdateChecker {

    private const val TAG = "GhostRunUpdate"

    /** 仓库 `owner/name`，与 README 里的 Releases 地址保持一致。 */
    const val REPO = "chuncui24/ghostrun"

    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"

    /** Releases 页面，备用源里没写 url 时用它。 */
    private const val RELEASES_URL = "https://github.com/$REPO/releases"

    /**
     * `/releases/latest` 会 302 到具体 tag。这条链不经过 API，不受 api.github.com 的限流影响，
     * 服务器直连可达时优先于静态文件兜底。
     */
    private const val LATEST_RELEASE_PAGE = "$RELEASES_URL/latest"

    /**
     * 备用更新源：GitHub API 被限流 / 被墙时读取仓库根目录的 `update.json`。
     *
     * 为什么不用 GitHub API 镜像：jsDelivr 只能代理仓库文件，代理不了 API；
     * 因此 `update.json` 由发版流水线自动生成（scripts/update-manifest.py 从本次
     * Release 的 Android 更新日志取 notes），客户端按顺序回退。
     * 国内 jsDelivr 的不同入口可达性差别很大，所以三个 host 都列上，谁通用谁。
     */
    private val BACKUP_UPDATE_JSON_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/$REPO@main/update.json",
        "https://fastly.jsdelivr.net/gh/$REPO@main/update.json",
        "https://gcore.jsdelivr.net/gh/$REPO@main/update.json",
        "https://raw.githubusercontent.com/$REPO/main/update.json",
    )

    private const val TIMEOUT_MS = 10_000

    /** 补更新日志用的短超时：这条链只在发布页兜底后跑，别让弹窗等太久。 */
    private const val NOTES_FETCH_TIMEOUT_MS = 4_000

    sealed interface UpdateCheckResult {
        /** 已是最新（或远端版本不比本地新）。 */
        data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckResult

        /** 有新版本。[releaseUrl] 是 Releases 页面，[notes] 是更新说明原文（可能为空）。 */
        data class UpdateAvailable(
            val currentVersion: String,
            val latestVersion: String,
            val releaseUrl: String,
            val notes: String,
        ) : UpdateCheckResult

        /** 网络失败 / 解析失败 / GitHub 限流。[message] 直接可展示。 */
        data class Failed(val message: String) : UpdateCheckResult
    }

    /**
     * 拉取最新 release 并与 [currentVersion] 比较。
     *
     * @param currentVersion 本地 versionName，可带 `-build.xxx` 后缀（build.gradle.kts 会加）。
     */
    suspend fun check(currentVersion: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val normalizedCurrent = currentVersion.substringBefore('-').trim()
            val failures = mutableListOf<String>()

            // 1. 首选 GitHub Releases API（信息最全，带 Release 正文）。
            try {
                return@withContext resultFromReleaseJson(JSONObject(fetch(API_URL)), normalizedCurrent)
            } catch (t: Throwable) {
                Log.w(TAG, "github api update check failed: ${t.message}")
                failures += "API：${t.message ?: t.javaClass.simpleName}"
            }

            // 2. 发布页重定向（不经过 api.github.com，不吃 API 限流）。
            try {
                val tag = fetchLatestTagFromReleasePage()
                val version = tag.removePrefix("v")
                Log.i(TAG, "update check via release page succeeded: $tag")
                // 发布页只有版本号，没有正文；有新版本时去 update.json 补同一版本的
                // 纯文本日志，否则弹窗只能显示「本次更新内容请前往 Releases 页面查看」。
                val notes = if (compareVersion(version, normalizedCurrent) > 0) {
                    updateJsonNotes(version)
                } else {
                    ""
                }
                return@withContext compareResult(
                    normalizedCurrent,
                    version,
                    "$RELEASES_URL/tag/$tag",
                    notes,
                )
            } catch (t: Throwable) {
                Log.w(TAG, "release page update check failed: ${t.message}")
                failures += "发布页：${t.message ?: t.javaClass.simpleName}"
            }

            // 3. 回退仓库根目录的 update.json（jsDelivr → raw.githubusercontent）。
            for (url in BACKUP_UPDATE_JSON_URLS) {
                try {
                    val result = resultFromUpdateJson(JSONObject(fetch(url)), normalizedCurrent)
                    if (result != null) {
                        Log.i(TAG, "update check fallback succeeded: $url")
                        return@withContext result
                    }
                    failures += "${hostOf(url)}：没有版本字段"
                } catch (t: Throwable) {
                    Log.w(TAG, "update.json fallback failed: $url (${t.message})")
                    failures += "${hostOf(url)}：${t.message ?: t.javaClass.simpleName}"
                }
            }

            // 4. 所有源都失败：把每个源的原因带回去，别再只甩一句 API 限流。
            UpdateCheckResult.Failed(failures.joinToString("；"))
        }

    private fun hostOf(url: String): String =
        runCatching { URL(url).host }.getOrDefault(url)

    /**
     * 读取 `/releases/latest` 的 302 Location，从 `/releases/tag/<tag>` 里拿 tag。
     *
     * 手动跟随重定向而不用 [HttpURLConnection.instanceFollowRedirects]：
     * 需要保留原始 Location 里的 tag（URL 编码、`v` 前缀都要原样）。
     */
    private fun fetchLatestTagFromReleasePage(): String {
        var url = LATEST_RELEASE_PAGE
        repeat(5) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "text/html")
                setRequestProperty("User-Agent", "GhostRun-UpdateCheck")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("重定向缺少 Location")
                    url = if (location.startsWith("http")) {
                        location
                    } else {
                        URL(URL(url), location).toString()
                    }
                    return@repeat
                }
                if (code in 200..299) {
                    val tag = Regex("/releases/tag/([^/?#]+)").find(url)?.groupValues?.get(1)
                        ?: throw IllegalStateException("发布页未指向具体版本")
                    return URLDecoder.decode(tag, "UTF-8")
                }
                val hint = if (code == 404) "没有找到发布记录" else "HTTP $code"
                throw IllegalStateException(hint)
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("发布页重定向次数过多")
    }

    /** 解析 GitHub Releases API 的 `latest` 响应。字段缺失按失败处理，交给备用源。 */
    private fun resultFromReleaseJson(json: JSONObject, current: String): UpdateCheckResult {
        val tag = json.optString("tag_name", "").removePrefix("v").trim()
        if (tag.isBlank()) throw IllegalStateException("远端没有可用的发布版本")
        val url = json.optString("html_url", RELEASES_URL).ifBlank { RELEASES_URL }
        val notes = json.optString("body", "").trim()
        return compareResult(current, tag, url, notes)
    }

    /**
     * 解析备用 `update.json`：`{ "version": "0.6.1", "url": "...", "notes": "..." }`。
     *
     * 文件里没有可用版本号时返回 null（换下一个源），不把空版本当成「已是最新」。
     */
    private fun resultFromUpdateJson(json: JSONObject, current: String): UpdateCheckResult? {
        val tag = json.optString("version", "").removePrefix("v").trim()
        if (tag.isBlank()) return null
        val url = json.optString("url", RELEASES_URL).trim().ifBlank { RELEASES_URL }
        val notes = json.optString("notes", "").trim()
        return compareResult(current, tag, url, notes)
    }

    /**
     * 依次尝试备用 update.json 源，取与 [version] 完全一致的那份 notes。
     *
     * 版本不一致宁可返回空串：宁可让弹窗提示去 Releases 看，也不能把旧版本的日志
     * 挂到新版本号下面。全部源都失败同样返回空串，不影响「发现有新版本」这个结论。
     */
    private fun updateJsonNotes(version: String): String {
        for (url in BACKUP_UPDATE_JSON_URLS) {
            try {
                val json = JSONObject(fetch(url, NOTES_FETCH_TIMEOUT_MS))
                val notes = notesForVersion(
                    remoteVersion = json.optString("version", ""),
                    notes = json.optString("notes", ""),
                    version = version,
                )
                if (notes.isNotEmpty()) {
                    Log.i(TAG, "release notes fallback succeeded: $url")
                    return notes
                }
            } catch (t: Throwable) {
                Log.w(TAG, "release notes fallback failed: $url (${t.message})")
            }
        }
        return ""
    }

    /** 从 update.json 字段里取与 [version] 匹配的 notes；版本对不上返回空串。 */
    internal fun notesForVersion(remoteVersion: String, notes: String, version: String): String =
        if (remoteVersion.trim().removePrefix("v").trim() == version) notes.trim() else ""

    private fun compareResult(
        current: String,
        latest: String,
        releaseUrl: String,
        notes: String,
    ): UpdateCheckResult = if (compareVersion(latest, current) > 0) {
        UpdateCheckResult.UpdateAvailable(current, latest, releaseUrl, notes)
    } else {
        UpdateCheckResult.UpToDate(current, latest)
    }

    /** 读取本机 versionName（不含 `-build.*` 后缀）。 */
    fun localVersionName(context: Context): String = try {
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            ?.substringBefore('-')
            ?.trim()
            .orEmpty()
    } catch (t: Throwable) {
        Log.w(TAG, "read versionName failed: ${t.message}")
        ""
    }

    /**
     * 语义化版本比较：按 `.` 分段逐段比数字，缺省段视为 0。
     *
     * 预发布后缀（`-beta` / `-rc1`）排在同数字的正式版之前，
     * 即 `1.2.0-beta` < `1.2.0`。
     */
    fun compareVersion(a: String, b: String): Int {
        val aCore = a.substringBefore('-').trim()
        val bCore = b.substringBefore('-').trim()
        val aParts = aCore.split('.').map { it.toIntOrNull() ?: 0 }
        val bParts = bCore.split('.').map { it.toIntOrNull() ?: 0 }
        val size = maxOf(aParts.size, bParts.size)
        for (i in 0 until size) {
            val av = aParts.getOrElse(i) { 0 }
            val bv = bParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        val aPre = a.substringAfter('-', "").trim()
        val bPre = b.substringAfter('-', "").trim()
        return when {
            aPre.isEmpty() && bPre.isEmpty() -> 0
            aPre.isEmpty() -> 1 // 正式版 > 预发布
            bPre.isEmpty() -> -1
            else -> aPre.compareTo(bPre)
        }
    }

    private fun fetch(url: String, timeoutMs: Int = TIMEOUT_MS): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "GhostRun-UpdateCheck")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val hint = when (code) {
                    403 -> "GitHub 访问受限（可能触发限流），稍后再试"
                    404 -> "没有找到发布记录"
                    else -> "HTTP $code"
                }
                throw IllegalStateException(hint)
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
