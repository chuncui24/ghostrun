package com.ghostrun.editor.backup

import com.ghostrun.core.io.BackupSettings
import com.ghostrun.core.io.GhostRunBackup
import com.ghostrun.core.io.TrackJsonCodec
import com.ghostrun.core.route.Track
import com.ghostrun.core.route.TrackLibrary
import com.ghostrun.core.route.TrackPoint
import com.ghostrun.editor.launcher.LauncherSettings
import com.ghostrun.editor.launcher.LauncherSettingsStore
import com.ghostrun.editor.map.AmapWebConfig
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 桌面端备份数据层：导出 / 读取 / 恢复 / 重置 / 清除，以及凭证排除。
 */
class EditorBackupStoreTest {

    private lateinit var root: File
    private lateinit var dataDir: File
    private lateinit var settingsFile: File
    private lateinit var store: EditorBackupStore

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("ghostrun-editor-backup-").toFile()
        dataDir = File(root, "data")
        settingsFile = File(root, "launcher.properties")
        store = EditorBackupStore(dataDir, appVersion = "1.0.4", settingsFile = settingsFile)
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun track(id: String, name: String): Track = Track(
        id = id,
        name = name,
        points = listOf(
            TrackPoint(36.667662, 117.027707),
            TrackPoint(36.668000, 117.028100),
        ),
        loop = false,
        createdAt = 1765000000000L,
    )

    private fun writeTrack(id: String): File {
        val dir = File(dataDir, "tracks").apply { mkdirs() }
        return File(dir, "$id.json").also { TrackJsonCodec.encodeToFile(track(id, "路线 $id"), it) }
    }

    private fun saveSettings(settings: LauncherSettings) {
        LauncherSettingsStore.save(settingsFile, settings)
    }

    @Test
    fun `export and read round trips settings and library`() {
        saveSettings(
            LauncherSettings(
                apiPort = 9010,
                webPort = 9011,
                autoStart = true,
                closeToTray = true,
                amapKey = "amap-key",
                amapSecurityJsCode = "amap-secret",
            ),
        )
        writeTrack("t1")

        val backup = store.createBackup()
        assertEquals(1, backup.library.tracks.size)
        assertEquals("t1", backup.library.tracks.first().id)
        // apiPort / webPort / syncPort / autoStart / closeToTray / language 共 6 项。
        assertEquals(6, backup.settings.size)

        val target = File(root, "GhostRun-backup-20261209-1740.json")
        store.exportBackup(target)
        assertTrue(target.isFile)

        val read = store.readBackup(target)
        assertEquals("1.0.4", read.appVersion)
        assertEquals(9010, read.settings.ints["apiPort"])
        assertEquals(9011, read.settings.ints["webPort"])
        assertEquals(true, read.settings.booleans["autoStart"])
        assertEquals(true, read.settings.booleans["closeToTray"])
        assertEquals("t1", read.library.tracks.single().id)
    }

    @Test
    fun `backup does not contain amap credentials`() {
        saveSettings(
            LauncherSettings(
                apiPort = 8787,
                webPort = 8788,
                amapKey = "should-not-leak",
                amapSecurityJsCode = "also-not-leak",
            ),
        )
        val exported = File(root, "backup.json")
        store.exportBackup(exported)

        val backup = store.createBackup()
        // strings 里只允许出现 language（界面语言），不能有任何凭证类字段。
        assertEquals(setOf("language"), backup.settings.strings.keys)
        val text = exported.readText(Charsets.UTF_8)
        assertFalse(text.contains("should-not-leak"))
        assertFalse(text.contains("also-not-leak"))
        assertFalse(text.contains("amapKey"))
    }

    @Test
    fun `restore settings keeps current amap credentials`() {
        saveSettings(
            LauncherSettings(
                apiPort = 8787,
                webPort = 8788,
                autoStart = false,
                closeToTray = false,
                amapKey = "mine-key",
                amapSecurityJsCode = "mine-secret",
            ),
        )
        val backup = GhostRunBackup(
            settings = BackupSettings(
                ints = mapOf("apiPort" to 9100, "webPort" to 9101),
                booleans = mapOf("autoStart" to true),
            ),
        )

        store.restore(backup, restoreSettings = true, restoreTracks = false)

        val restored = LauncherSettingsStore.load(settingsFile)
        assertEquals(9100, restored.apiPort)
        assertEquals(9101, restored.webPort)
        assertTrue(restored.autoStart)
        assertEquals("mine-key", restored.amapKey)
        assertEquals("mine-secret", restored.amapSecurityJsCode)
    }

    @Test
    fun `restore library replaces existing track files`() {
        writeTrack("old")
        val backup = GhostRunBackup(
            library = TrackLibrary(
                tracks = listOf(track("new-a", "A"), track("new-b", "B")),
            ),
        )

        store.restore(backup, restoreSettings = false, restoreTracks = true)

        val ids = store.readLibrary().tracks.map { it.id }.sorted()
        assertEquals(listOf("new-a", "new-b"), ids)
        assertFalse(File(dataDir, "tracks/old.json").exists())
    }

    @Test
    fun `export aborts when a route file cannot be decoded`() {
        writeTrack("ok")
        File(File(dataDir, "tracks"), "broken.json").writeText("{not json", Charsets.UTF_8)
        val target = File(root, "broken-export.json")

        val error = assertFailsWith<IllegalStateException> { store.exportBackup(target) }

        assertTrue(error.message.orEmpty().contains("读取失败"), "应提示是哪条路线读不出来")
        assertFalse(target.exists(), "导出失败时不能留下缺数据的备份文件")
    }

    @Test
    fun `restore does not apply settings when route library cannot be replaced`() {
        saveSettings(LauncherSettings(apiPort = 9001))
        // 用一个「同名文件」挡住数据目录创建，让路线库恢复必定失败。
        val blockedData = File(root, "blocked-data").apply { writeText("not a directory") }
        val failingStore = EditorBackupStore(blockedData, settingsFile = settingsFile)
        val backup = GhostRunBackup(
            settings = BackupSettings(ints = mapOf("apiPort" to 9222)),
            library = TrackLibrary(tracks = listOf(track("x", "X"))),
        )

        assertFailsWith<Throwable> {
            failingStore.restore(backup, restoreSettings = true, restoreTracks = true)
        }

        // 路线库没换成，设置也不能生效：不能留下「端口已改、路线还是旧的」的半恢复状态。
        assertEquals(9001, LauncherSettingsStore.load(settingsFile).apiPort)
    }

    @Test
    fun `restore only settings leaves track files untouched`() {
        writeTrack("keep")
        val backup = GhostRunBackup(
            settings = BackupSettings(ints = mapOf("apiPort" to 9200)),
            library = TrackLibrary(tracks = listOf(track("replacement", "R"))),
        )

        store.restore(backup, restoreSettings = true, restoreTracks = false)

        assertEquals(9200, LauncherSettingsStore.load(settingsFile).apiPort)
        assertTrue(File(dataDir, "tracks/keep.json").exists())
    }

    @Test
    fun `reset settings keeps library and credentials`() {
        saveSettings(
            LauncherSettings(
                apiPort = 8899,
                webPort = 8900,
                autoStart = true,
                closeToTray = true,
                amapKey = "keep-key",
                amapSecurityJsCode = "keep-secret",
            ),
        )
        writeTrack("keep")

        store.resetSettings()

        val reset = LauncherSettingsStore.load(settingsFile)
        assertEquals(LauncherSettings().apiPort, reset.apiPort)
        assertEquals(LauncherSettings().webPort, reset.webPort)
        assertFalse(reset.autoStart)
        assertFalse(reset.closeToTray)
        assertEquals("keep-key", reset.amapKey)
        assertEquals("keep-secret", reset.amapSecurityJsCode)
        assertTrue(File(dataDir, "tracks/keep.json").exists())
    }

    @Test
    fun `clear all data removes settings library and amap runtime config`() {
        saveSettings(LauncherSettings(amapKey = "k", amapSecurityJsCode = "s"))
        writeTrack("gone")
        val amapFile = AmapWebConfig.runtimeFile(dataDir).also {
            it.parentFile?.mkdirs()
            it.writeText("AMAP_WEB_KEY=k\n", Charsets.ISO_8859_1)
        }
        assertTrue(amapFile.exists())

        store.clearAllData()

        assertFalse(settingsFile.exists())
        assertFalse(amapFile.exists())
        assertFalse(File(dataDir, "tracks/gone.json").exists())
        assertTrue(store.readLibrary().tracks.isEmpty())
    }

    @Test
    fun `read backup rejects non ghostrun json`() {
        val foreign = File(root, "foreign.json").also { it.writeText("""{"hello":"world"}""") }
        val e = assertFailsWith<IllegalArgumentException> { store.readBackup(foreign) }
        assertTrue(e.message.orEmpty().contains("不是 GhostRun 备份"))
    }

    @Test
    fun `desktop setting count ignores android only keys`() {
        val backup = GhostRunBackup(
            settings = BackupSettings(
                strings = mapOf("pacing_mode" to "CADENCE"),
                ints = mapOf("apiPort" to 8787, "loops" to 3),
                booleans = mapOf("closeToTray" to true, "hide_in_recents" to false),
            ),
        )
        assertEquals(2, EditorBackupStore.desktopSettingCount(backup))
    }
}
