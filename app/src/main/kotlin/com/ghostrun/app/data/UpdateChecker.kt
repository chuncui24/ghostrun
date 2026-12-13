package com.ghostrun.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 内置更新检查（阶段 2，2026-12-13）。
 *
 * 对标 LocationInfo 的做法：直接问 GitHub Releases API，命中就直接给下载页，
 * 不依赖任何第三方 SDK、不需要账号、也没有后台常驻。
 *
 * 设计约束：
 * - **只在用户主动点「检查更新」时联网**，不做开机自检、不做轮询；
 * - 只读 `tag_name` / `html_url` / `body`，不下载 APK、不自动安装；
 * - 版本比较按 [compareVersion] 的语义化规则，预发布后缀（`-beta`）视为低于正式版；
 * - 网络失败 / JSON 异常一律返回 [UpdateCheckResult.Failed]，不抛给 UI。
 */
object UpdateChecker {

    private const val TAG = "GhostRunUpdate"

    /** 仓库 `owner/name`，与 README 里的 Releases 地址保持一致。 */
    const val REPO = "chuncui24/ghostrun"

    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"

    private const val TIMEOUT_MS = 10_000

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
            try {
                val json = JSONObject(fetch(API_URL))
                val tag = json.optString("tag_name", "").removePrefix("v").trim()
                if (tag.isBlank()) {
                    return@withContext UpdateCheckResult.Failed("远端没有可用的发布版本")
                }
                val url = json.optString("html_url", "https://github.com/$REPO/releases")
                val notes = json.optString("body", "").trim()
                if (compareVersion(tag, normalizedCurrent) > 0) {
                    UpdateCheckResult.UpdateAvailable(normalizedCurrent, tag, url, notes)
                } else {
                    UpdateCheckResult.UpToDate(normalizedCurrent, tag)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "update check failed: ${t.message}")
                UpdateCheckResult.Failed(t.message ?: t.javaClass.simpleName)
            }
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

    private fun fetch(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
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
