package com.ghostrun.editor.launcher

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 启动兜底：把未捕获异常写成一个**可发现的** crash.log，并打印路径到 stderr。
 *
 * 背景：jpackage 打的 exe 在 JVM 真正起来之前 / Compose 初始化阶段崩溃时，launcher 只会弹
 * 一句误导性的 "Failed to launch JVM"，真实异常（如 Skiko 的 UnsatisfiedLinkError）无处可查。
 * 这里在 [install] 时注册默认未捕获异常处理器，并在 [launch] 里包一层 try/catch，
 * 任何早期崩溃都会落盘，避免下次还要靠猜（JDK 版本 / 架构 / 路径……）。
 *
 * 日志位置（按优先级，取第一个可写目录）：
 *  1. 环境变量 `GHOSTRUN_CRASH_LOG` 指定的文件；
 *  2. 用户数据目录：Windows `%LOCALAPPDATA%\GhostRun\launcher-crash.log`；
 *     Linux 缺省 `$XDG_DATA_HOME/GhostRun/launcher-crash.log`（或 `~/.local/share/...`）；
 *  3. 回退：`${ghostrun.home}/launcher-crash.log`（jpackage 安装目录，可能只读，最后才用）；
 *  4. 再回退：系统临时目录 `${java.io.tmpdir}/ghostrun-launcher-crash.log`。
 *
 * 写日志本身失败也绝不抛出（吞掉），避免兜底代码反过来把启动搞崩。
 */
object LauncherCrashLog {

    private val stampFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** 解析 crash.log 的目标文件；找不到可写位置时返回 null。 */
    fun resolveFile(): File? {
        System.getenv("GHOSTRUN_CRASH_LOG")?.takeIf { it.isNotBlank() }?.let { return File(it) }

        val candidates = buildList {
            userDataDir()?.let { add(File(it, "launcher-crash.log")) }
            val home = System.getProperty("ghostrun.home")
            if (!home.isNullOrBlank()) add(File(home, "launcher-crash.log"))
            add(File(System.getProperty("java.io.tmpdir") ?: ".", "ghostrun-launcher-crash.log"))
        }
        for (f in candidates) {
            val dir = f.parentFile
            if (dir != null && !dir.exists()) runCatching { dir.mkdirs() }
            if (dir == null || dir.canWrite()) return f
        }
        return null
    }

    private fun userDataDir(): File? {
        val os = System.getProperty("os.name").orEmpty()
        if (os.contains("Windows", ignoreCase = true)) {
            val lad = System.getenv("LOCALAPPDATA")
            return if (lad.isNullOrBlank()) null else File(lad, "GhostRun")
        }
        val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
        val base = xdg?.let { File(it) } ?: File(System.getProperty("user.home"), ".local/share")
        return File(base, "GhostRun")
    }

    /** 把异常（含环境诊断）追加写入 crash.log，并返回文件路径（写失败返回 null）。 */
    fun write(t: Throwable, context: String): File? {
        val f = resolveFile() ?: return null
        val sw = StringWriter()
        PrintWriter(sw).use { pw ->
            pw.println("==== GhostRun 编辑器启动失败 ====")
            pw.println("时间      : " + LocalDateTime.now().format(stampFmt))
            pw.println("触发点    : " + context)
            pw.println("OS        : " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")")
            pw.println("Java      : " + System.getProperty("java.version") + " / " + System.getProperty("java.vendor"))
            pw.println("java.home : " + System.getProperty("java.home"))
            pw.println("cwd       : " + File(".").absolutePath)
            pw.println("home 属性 : " + System.getProperty("ghostrun.home"))
            pw.println("jpackage  : " + System.getProperty("jpackage.app-path"))
            pw.println("异常      : " + t.javaClass.name + ": " + (t.message ?: ""))
            pw.println("---- stack trace ----")
            t.printStackTrace(pw)
            pw.println()
        }
        return try {
            f.parentFile?.let { if (!it.exists()) it.mkdirs() }
            f.appendText(sw.toString(), Charsets.UTF_8)
            f
        } catch (_: Throwable) {
            null
        }
    }

    /** 注册默认未捕获异常处理器；用于 Compose/AWT 事件线程上抛出的异常。 */
    fun install() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, t ->
            val path = write(t, "uncaught in thread [" + thread.name + "]")
            System.err.println("GhostRun 启动/运行崩溃，详情见：" + (path?.absolutePath ?: "（日志写入失败）"))
            prev?.uncaughtException(thread, t)
        }
    }

    /** 在 run() 外面包一层；早期同步崩溃时落盘并返回非零退出码。 */
    fun launch(context: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            val path = write(t, context)
            System.err.println("GhostRun 启动失败，详情见：" + (path?.absolutePath ?: "（日志写入失败）"))
            System.err.println(t.javaClass.name + ": " + (t.message ?: ""))
            kotlin.system.exitProcess(1)
        }
    }
}
