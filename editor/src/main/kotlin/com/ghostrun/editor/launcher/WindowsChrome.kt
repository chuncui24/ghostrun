package com.ghostrun.editor.launcher

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Window

/**
 * Win11 无边框窗口的 DWM 效果：
 * - `DWMWA_WINDOW_CORNER_PREFERENCE`：系统圆角；
 * - `DWMWA_SYSTEMBACKDROP_TYPE = DWMSBT_MAINWINDOW`：Mica 材质（Win11 22H2+，build 22621+）；
 * - `DwmExtendFrameIntoClientArea(-1)`：把 Mica 铺到整个客户区。
 *
 * Win10 / 关闭透明效果时这些调用会失败，调用方直接用不透明底色兜底。
 */
private interface DwmApi : Library {
    fun DwmSetWindowAttribute(hwnd: Pointer, attribute: Int, value: Pointer, size: Int): Int
    fun DwmExtendFrameIntoClientArea(hwnd: Pointer, margins: Pointer): Int
}

private val dwmApi: DwmApi? by lazy {
    runCatching { Native.load("dwmapi", DwmApi::class.java) }.getOrNull()
}

private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
private const val DWMWA_BORDER_COLOR = 34
private const val DWMWA_SYSTEMBACKDROP_TYPE = 38
private const val DWMWCP_ROUND = 2
private const val DWMSBT_MAINWINDOW = 2

/** COLORREF 是 0x00BBGGRR；启动器 PanelBorder (#2E3342) 的暗色，避免 Win11 默认亮边。 */
private const val BORDER_COLOR = 0x0042332E
private const val COLOR_NONE = 0xFFFFFFFE.toInt()

internal fun Window.applyWindows11Mica(): Boolean {
    if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) return false
    val api = dwmApi ?: return false
    return runCatching {
        val hwnd = Native.getWindowID(this)
        if (hwnd == 0L) return@runCatching false
        val handle = Pointer(hwnd)

        // 深色标题栏/边框 + 圆角 + 去掉系统边框（我们自绘 1px 描边）。
        api.DwmSetWindowAttribute(handle, DWMWA_USE_IMMERSIVE_DARK_MODE, Memory(4).apply { setInt(0L, 1) }, 4)
        api.DwmSetWindowAttribute(handle, DWMWA_WINDOW_CORNER_PREFERENCE, Memory(4).apply { setInt(0L, DWMWCP_ROUND) }, 4)
        api.DwmSetWindowAttribute(handle, DWMWA_BORDER_COLOR, Memory(4).apply { setInt(0L, COLOR_NONE) }, 4)

        // Mica 铺满整个客户区。负边距 = 玻璃片效果。
        val margins = Memory(16).apply { repeat(4) { setInt(it.toLong() * 4L, -1) } }
        api.DwmExtendFrameIntoClientArea(handle, margins)
        val backdrop = api.DwmSetWindowAttribute(
            handle,
            DWMWA_SYSTEMBACKDROP_TYPE,
            Memory(4).apply { setInt(0L, DWMSBT_MAINWINDOW) },
            4,
        )
        backdrop == 0
    }.onFailure {
        println("win11 mica failed: ${it.message ?: it.javaClass.simpleName}")
    }.getOrDefault(false)
}

/** 只需要系统圆角、不需要 Mica 时的轻量版本。 */
internal fun Window.applyWindows11RoundedCorners() {
    if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) return
    val api = dwmApi ?: return
    runCatching {
        val hwnd = Native.getWindowID(this)
        if (hwnd == 0L) return@runCatching
        val handle = Pointer(hwnd)
        api.DwmSetWindowAttribute(
            handle,
            DWMWA_WINDOW_CORNER_PREFERENCE,
            Memory(4).apply { setInt(0L, DWMWCP_ROUND) },
            4,
        )
        api.DwmSetWindowAttribute(
            handle,
            DWMWA_BORDER_COLOR,
            Memory(4).apply { setInt(0L, BORDER_COLOR) },
            4,
        )
    }.onFailure {
        println("win11 corners failed: ${it.message ?: it.javaClass.simpleName}")
    }
}

