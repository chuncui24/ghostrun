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

/** Release 说明正文最多显示这么多字符，超出截断，避免长说明把弹窗撑满整屏。 */
private const val NOTES_MAX_CHARS = 400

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
            val notes = result.notes.trim()
            if (notes.isNotEmpty()) {
                append("\n\n")
                append(if (notes.length > NOTES_MAX_CHARS) notes.take(NOTES_MAX_CHARS) + "…" else notes)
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
