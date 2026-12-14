package com.ghostrun.app.ui.common

import com.ghostrun.app.data.UpdateChecker
import com.ghostrun.app.data.UpdateChecker.UpdateCheckResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新弹窗文案：Release 正文是 Markdown，必须降级成用户看得懂的纯文本，
 * 而且只留 Android 那一节（0.7.5 之前弹窗直接把 `update.json` 的维护说明原样显示）。
 */
class PlainReleaseNotesTest {

    @Test
    fun keepsAndroidSectionAndDropsDesktopSection() {
        val body = """
            ## Android 端

            - **隐蔽性**：新增 `StealthHooks`
            - 修复见 [PR #127](https://github.com/chuncui24/ghostrun/pull/127)

            ## 桌面端（Windows x64 编辑器）

            - 只改编辑器
        """.trimIndent()

        val notes = plainReleaseNotes(body)

        assertTrue(notes.startsWith("· 隐蔽性：新增 StealthHooks"))
        assertTrue(notes.contains("· 修复见 PR #127"))
        assertFalse(notes.contains("只改编辑器"))
        assertFalse(notes.contains("##"))
        assertFalse(notes.contains("**"))
    }

    @Test
    fun plainNotesStayUnchanged() {
        val notes = "· 更新检查：API 限流时改走发布页与镜像兜底\n· 修复：提示不再遮挡轨迹"
        assertEquals(notes, plainReleaseNotes(notes))
    }

    @Test
    fun dropsCommitLinksCompareLineAndUrls() {
        val body = """
            同一个 GitHub Release：Android APK 与 Windows 安装器。

            ## Android 更新日志

            - fix(app): 修复备份与同步（[68c38f6](https://github.com/chuncui24/ghostrun/commit/68c38f6)）
            - 修复见 [PR #127](https://github.com/chuncui24/ghostrun/pull/127)

            **完整对比**：[v0.7.5...v0.8.0](https://github.com/chuncui24/ghostrun/compare/v0.7.5...v0.8.0)

            ## 桌面端更新日志（Windows）

            - fix(editor): 只改编辑器
        """.trimIndent()

        val notes = plainReleaseNotes(body)

        assertEquals("· fix(app): 修复备份与同步\n· 修复见 PR #127", notes)
        assertFalse(notes.contains("github.com"))
        assertFalse(notes.contains("完整对比"))
        assertFalse(notes.contains("68c38f6"))
        assertFalse(notes.contains("同一个 GitHub Release"))
        assertFalse(notes.contains("只改编辑器"))
    }

    @Test
    fun messageShowsUpdateLogSection() {
        val copy = updateCheckCopy(
            UpdateCheckResult.UpdateAvailable(
                currentVersion = "0.7.4",
                latestVersion = "0.7.5",
                releaseUrl = "https://example.com/releases/latest",
                notes = "## Android 端\n\n- 一句话更新内容",
            ),
        )

        assertEquals("发现新版本 v0.7.5", copy.title)
        assertEquals("当前版本 v0.7.4。\n\n更新内容\n· 一句话更新内容", copy.message)
    }

    @Test
    fun messagePointsToReleasesWhenNotesMissing() {
        val copy = updateCheckCopy(
            UpdateCheckResult.UpdateAvailable(
                currentVersion = "0.7.4",
                latestVersion = "0.7.5",
                releaseUrl = "https://example.com/releases/latest",
                notes = "",
            ),
        )

        assertTrue(copy.message.contains("当前版本 v0.7.4。"))
        assertTrue(copy.message.contains("前往 Releases 页面查看"))
    }

    @Test
    fun updateJsonNotesOnlyUsedForMatchingVersion() {
        val notes = "· 环境伪装改下拉单选\n· 贴路按里程等距采样"

        assertEquals(notes, UpdateChecker.notesForVersion("0.9.0", notes, "0.9.0"))
        // update.json 里带 v 前缀 / 首尾空白也要认
        assertEquals(notes, UpdateChecker.notesForVersion(" v0.9.0 ", " $notes ", "0.9.0"))
        // 版本对不上宁可不显示，也不能把旧日志挂到新版本号下面
        assertEquals("", UpdateChecker.notesForVersion("0.8.0", "· 旧日志", "0.9.0"))
    }
}
