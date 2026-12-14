package com.ghostrun.app.ui.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.data.UpdateChecker
import com.ghostrun.app.data.UpdateChecker.UpdateCheckResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 「检查更新」的三套皮肤共用状态与文案（阶段 2，2026-12-13）。
 *
 * 为什么单独抽一层：Miuix / MD3E / COUI 的关于页各自有弹窗与行型，
 * 但「什么时候查、查到什么、怎么描述结果」三件事完全一样，放在这里只写一遍，
 * 三套皮肤只负责把 [UpdateCheckCopy] 画成自己的弹窗。
 *
 * 约束（与 [UpdateChecker] 一致）：只在用户主动点「检查更新」时联网，
 * 不做开机自检、不轮询、不下载 APK、不自动安装。
 */
enum class UpdateCheckPhase { IDLE, CHECKING, FINISHED }

@Stable
class UpdateCheckState internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var phase by mutableStateOf(UpdateCheckPhase.IDLE)
        private set

    /**
     * 最近一次结果。
     *
     * [dismiss] 只把阶段打回 IDLE、**不清空**结果：弹窗退场动画期间还要拿它渲染文案，
     * 清空会闪成空框。下一次 [check] 开始时才置空。
     */
    var result by mutableStateOf<UpdateCheckResult?>(null)
        private set

    private var job: Job? = null

    val isChecking: Boolean get() = phase == UpdateCheckPhase.CHECKING

    /** 用户主动触发一次检查；上一次还在跑时直接忽略，避免连点打爆 GitHub 限流。 */
    fun check() {
        if (job?.isActive == true) return
        job = scope.launch {
            phase = UpdateCheckPhase.CHECKING
            result = null
            val version = UpdateChecker.localVersionName(context)
            result = UpdateChecker.check(version)
            phase = UpdateCheckPhase.FINISHED
        }
    }

    fun dismiss() {
        job?.cancel()
        job = null
        phase = UpdateCheckPhase.IDLE
    }
}

@Composable
fun rememberUpdateCheckState(): UpdateCheckState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) { UpdateCheckState(context, scope) }
}

/**
 * 结果弹窗要显示的文案。
 *
 * [releaseUrl] 非空时弹窗给「取消 / 前往下载」两个动作；为空（已是最新 / 失败）
 * 只留一个「知道了」，三套皮肤据此决定要不要画第二个按钮。
 */
data class UpdateCheckCopy(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val releaseUrl: String?,
)

/** 更新日志最多显示这么多字符：弹窗正文可滚动，这里只兜住异常超长的正文。 */
private const val NOTES_MAX_CHARS = 1200

/** 更新日志小节标题；和「当前版本」行一起构成弹窗正文。 */
private const val NOTES_HEADING = "更新内容"

/** Release 正文按端分节（`## Android 端` / `## Android 更新日志`），手机端只显示 Android 那节。 */
private val ANDROID_SECTION_RE = Regex("^#{1,6}\\s*(?:android|安卓)", RegexOption.IGNORE_CASE)
private val MARKDOWN_HEADING_RE = Regex("^#{1,6}\\s*")
private val MARKDOWN_BULLET_RE = Regex("^[-*+]\\s+")
private val MARKDOWN_LINK_RE = Regex("\\[([^\\]]+)]\\([^)]*\\)")
private val MARKDOWN_BARE_URL_RE = Regex("<https?://[^>]+>")
/** 条目尾部的 `（[68c38f6](commit 链接)）`：整段丢掉，不留 sha。 */
private val TRAILING_COMMIT_LINK_RE = Regex("[（(]\\[[^\\]]*]\\([^)]*\\)[）)]\\s*$")
/** 「完整对比：链接」这类行在弹窗里没有意义，整行丢弃。 */
private val COMPARE_LINE_RE = Regex("^\\**完整对比\\**")
/** 兜底：正文里剩下的裸 URL 一律清掉，弹窗只显示文字。 */
private val RAW_URL_RE = Regex("https?://\\S+")
private val HORIZONTAL_RULE_RE = Regex("^(?:-{3,}|\\*{3,}|_{3,})$")

/**
 * Release 正文是 Markdown（`## 分端标题`、`**加粗**`、`- 列表`、`[文字](链接)`），
 * 弹窗只能画纯文本，这里做一次轻量降级：
 * - 只保留 Android 那一节，桌面端日志和 APK 用户无关；
 * - 去掉 `**` / 反引号 / 行内链接，列表项换成「· 」；
 * - 条目尾部的 commit 链接 `（[sha](链接)）` 整段丢掉（不留 sha），「完整对比」行整行丢弃，
 *   其余裸 URL 也清掉，弹窗里不出现 GitHub 链接；
 * - 丢掉 `---` 分隔线和 `>` 引用（发版说明末尾的产物清单，弹窗里没意义）。
 *
 * 备用源 `update.json` 的 `notes` 已经是纯文本，过一遍这个函数结果不变（幂等）。
 */
internal fun plainReleaseNotes(raw: String): String {
    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val scope = run {
        val start = lines.indexOfFirst { ANDROID_SECTION_RE.containsMatchIn(it.trimStart()) }
        if (start < 0) {
            lines
        } else {
            val rest = lines.drop(start + 1)
            val end = rest.indexOfFirst { it.trimStart().startsWith("## ") }
            if (end < 0) rest else rest.take(end)
        }
    }

    val converted = scope.mapNotNull { line ->
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> ""
            trimmed.startsWith(">") -> null
            HORIZONTAL_RULE_RE.matches(trimmed) -> null
            COMPARE_LINE_RE.containsMatchIn(trimmed) -> null
            MARKDOWN_HEADING_RE.containsMatchIn(trimmed) ->
                plainInline(trimmed.replaceFirst(MARKDOWN_HEADING_RE, ""))
            else -> {
                val bullet = MARKDOWN_BULLET_RE.find(trimmed)
                if (bullet == null) {
                    plainInline(trimmed)
                } else {
                    "· " + plainInline(trimmed.substring(bullet.range.last + 1))
                }
            }
        }
    }

    // 连续空行折叠成一个，首尾不留空白；列表项之间仍按原文的分行显示。
    val collapsed = mutableListOf<String>()
    for (line in converted) {
        if (line.isEmpty() && (collapsed.isEmpty() || collapsed.last().isEmpty())) continue
        collapsed += line
    }
    return collapsed.joinToString("\n").trim()
}

/** 行内 Markdown 去标记：链接留文字、裸 URL 丢掉、`**` / 反引号 / 删除线去掉。 */
private fun plainInline(text: String): String = text
    .replace(TRAILING_COMMIT_LINK_RE, "")
    .replace(MARKDOWN_LINK_RE, "${'$'}1")
    .replace(MARKDOWN_BARE_URL_RE, "")
    .replace(RAW_URL_RE, "")
    .replace("**", "")
    .replace("__", "")
    .replace("~~", "")
    .replace("`", "")
    .trim()

/** 超长正文按行截断，尽量不在句子中间断开。 */
private fun clampNotes(notes: String): String {
    if (notes.length <= NOTES_MAX_CHARS) return notes
    val head = notes.take(NOTES_MAX_CHARS)
    val lastBreak = head.lastIndexOf('\n')
    val body = if (lastBreak > NOTES_MAX_CHARS / 2) head.substring(0, lastBreak) else head
    return body.trimEnd() + "…"
}

fun updateCheckCopy(result: UpdateCheckResult): UpdateCheckCopy = when (result) {
    is UpdateCheckResult.UpToDate -> UpdateCheckCopy(
        title = "已是最新版本",
        message = "当前版本 v${result.currentVersion}，远端最新发布为 v${result.latestVersion}。",
        confirmLabel = "知道了",
        releaseUrl = null,
    )

    is UpdateCheckResult.UpdateAvailable -> UpdateCheckCopy(
        title = "发现新版本 v${result.latestVersion}",
        message = buildString {
            append("当前版本 v${result.currentVersion}。")
            val notes = clampNotes(plainReleaseNotes(result.notes))
            if (notes.isEmpty()) {
                // 发布页跳转这条兜底链只拿得到版本号，没有正文：别让弹窗只剩一行版本号。
                append("\n\n本次更新内容请前往 Releases 页面查看。")
            } else {
                append("\n\n$NOTES_HEADING\n")
                append(notes)
            }
        },
        confirmLabel = "前往下载",
        releaseUrl = result.releaseUrl,
    )

    is UpdateCheckResult.Failed -> UpdateCheckCopy(
        title = "检查更新失败",
        message = buildString {
            append("所有更新源都没能返回版本信息。")
            val detail = result.message.trim()
            if (detail.isNotEmpty()) {
                append("\n\n")
                append(if (detail.length > 160) detail.take(160) + "…" else detail)
            }
            append("\n\n请检查网络或稍后再试。")
        },
        confirmLabel = "知道了",
        releaseUrl = null,
    )
}
