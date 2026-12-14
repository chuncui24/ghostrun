package com.ghostrun.app.data

import com.ghostrun.core.io.BackupSettings
import com.ghostrun.core.io.GhostRunBackup
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 跨端导入的「本机可识别设置」判定（排查报告第 5 项）。
 *
 * 桌面备份只含端口 / 托盘 / 语言等桌面专属键；若把它们当成可恢复设置，
 * 安卓恢复时会先清空本机设置再写入这些读不到的键，导致步频 / 主题等回到默认值。
 */
class BackupStoreRecognizableTest {

    /** 复刻桌面端 EditorBackupStore.createBackup() 写出的 6 个键。 */
    private fun desktopBackup() = GhostRunBackup(
        settings = BackupSettings(
            ints = linkedMapOf(
                "apiPort" to 8790, "webPort" to 8788, "syncPort" to 8791,
            ),
            booleans = linkedMapOf(
                "autoStart" to true, "closeToTray" to false,
            ),
            strings = linkedMapOf("language" to "zh"),
        ),
    )

    @Test
    fun `desktop-only backup has zero recognizable settings`() {
        assertEquals(0, BackupStore.recognizableSettingCount(desktopBackup()))
    }

    @Test
    fun `phone settings are recognizable`() {
        val backup = GhostRunBackup(
            settings = BackupSettings(
                ints = linkedMapOf("cadence" to 175, "loops" to 3),
                strings = linkedMapOf("pacing_mode" to "CADENCE"),
                booleans = linkedMapOf("hide_in_recents" to true),
            ),
        )
        assertEquals(4, BackupStore.recognizableSettingCount(backup))
    }

    @Test
    fun `mixed backup counts only phone settings`() {
        val backup = GhostRunBackup(
            settings = BackupSettings(
                ints = linkedMapOf(
                    "cadence" to 175,   // 本机可识别
                    "apiPort" to 8790,  // 桌面专属，忽略
                    "webPort" to 8788,  // 桌面专属，忽略
                ),
                strings = linkedMapOf("language" to "zh"), // 桌面专属，忽略
            ),
        )
        assertEquals(1, BackupStore.recognizableSettingCount(backup))
    }

    @Test
    fun `protected keys never count as recognizable`() {
        // 运行态 / 设备显示偏好即便出现在备份里也不算可恢复设置。
        val backup = GhostRunBackup(
            settings = BackupSettings(
                booleans = linkedMapOf("running" to true),
                floats = linkedMapOf("ui_scale" to 1.3f),
                ints = linkedMapOf("cadence" to 175),
            ),
        )
        assertEquals(1, BackupStore.recognizableSettingCount(backup))
    }
}
