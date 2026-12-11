package com.ghostrun.editor.launcher

import java.io.File
import java.io.PrintStream
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 启动日志兜底 + 两段式落盘。
 *
 * 背景：jpackage 打的 exe 在没有 console 时，真实崩溃堆栈只写到 stderr 就丢了，用户只看到 launcher
 * 那句误导性的 "Failed to launch JVM"。实测发现真正崩溃（如 Skiko UnsatisfiedLinkError）其实是打到
 * **stderr** 的，只是没人接、没落盘——甚至 Compose 内部 composition error 也不走
 * Thread.UncaughtExceptionHandler。因此最可靠的兜底是：**在 main 第一行就把 stderr/stdout tee 到文件**，
 * 这样任何打到标准流的堆栈（无论来自哪个线程、是否被框架吞）都会留痕。
 *
 * 落盘分两段：
 *  1. **启动阶段（未确认拉起）**：写系统盘临时目录（`%TEMP%\GhostRun\launcher-startup.log`，
 *     Linux `${java.io.tmpdir}/GhostRun/launcher-startup.log`）—— 一定可写，第一时间留痕。
 *     环境变量 `GHOSTRUN_LOG_FILE` 可强制指定。
 *  2. **启动成功后 [promoteToLogDir]**：切到编辑器自己的日志目录 `<ghostrun.home>/logs/launcher.log`，
 *     之后的日志落回程序内，便于用户查找。
 *
 * 另保留 [install]（UncaughtExceptionHandler，覆盖普通后台线程）与 [launch]（main 外层 try/catch）。
 * 所有写日志动作失败都吞掉，绝不反过来把启动搞崩。
 */
object LauncherCrashLog {

    private val stampFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    @Volatile private var logFile: File? = null
    @Volatile private var originErr: PrintStream = System.err
    @Volatile private var originOut: PrintStream = System.out
    private val lock = Any()
    private val fileLock = Any()

    /** 单个日志文件上限：超过就轮转成 .1。 */
    private const val MAX_LOG_BYTES = 8L * 1024 * 1024

    /** main() 第一行调用：确定早期日志文件并安装 tee。幂等。 */
    fun bootstrap() {
        synchronized(lock) {
            if (logFile != null) return
            val f = resolveStartupFile()
            logFile = f
            f?.parentFile?.let { if (!it.exists()) runCatching { it.mkdirs() } }
            originErr = System.err
            originOut = System.out
            val tee = TeePrintStream(f)
            System.setErr(tee)
            System.setOut(tee)
            f?.let { printHeader("启动", it) }
        }
    }

    /**
     * 启动成功后调用：把日志目标切换到 `<home>/logs/launcher.log`（程序自己的目录）。
     * 也顺带迁移提示一行到新文件。
     */
    fun promoteToLogDir(home: File) {
        synchronized(lock) {
            val dir = File(home, "logs").apply { mkdirs() }
            // 安装目录（如 Program Files）普通用户只读：写不进去就留在启动期的临时文件，
            // 不要为了「换个好看的位置」把日志丢掉。
            if (!dir.isDirectory || !dir.canWrite()) {
                originErr.println("[GhostRun] 日志目录不可写，继续使用：" + (logFile?.absolutePath ?: "(无)"))
                return
            }
            val target = File(dir, "launcher.log")
            val prev = logFile
            logFile = target
            (System.err as? TeePrintStream)?.retarget(target)
            (System.out as? TeePrintStream)?.retarget(target)
            printHeader("启动成功，日志切换到编辑器目录", target)
            prev?.let { originErr.println("[GhostRun] 启动日志已切换：" + target.absolutePath + "（早期日志：" + it.absolutePath + "）") }
        }
    }

    /** 早期日志文件：优先 GHOSTRUN_LOG_FILE，其次系统临时目录（保证可写）。 */
    private fun resolveStartupFile(): File? {
        System.getenv("GHOSTRUN_LOG_FILE")?.takeIf { it.isNotBlank() }?.let { return File(it) }
        val tmp = System.getProperty("java.io.tmpdir") ?: "."
        val f = File(File(tmp, "GhostRun"), "launcher-startup.log")
        f.parentFile?.let { if (!it.exists()) runCatching { it.mkdirs() } }
        return if (f.parentFile?.canWrite() == true) f else File(tmp, "GhostRun-launcher-startup.log")
    }

    private fun printHeader(tag: String, f: File) {
        val t = "==== GhostRun 启动 ===="
        val buildInfo = "时间=" + LocalDateTime.now().format(stampFmt) +
            " OS=" + System.getProperty("os.name") + " " + System.getProperty("os.version") +
            " (" + System.getProperty("os.arch") + ")" +
            " Java=" + System.getProperty("java.version") +
            " java.home=" + System.getProperty("java.home") +
            " home=" + System.getProperty("ghostrun.home") +
            " cwd=" + File(".").absolutePath
        runCatching {
            f.appendText(t + "\n[" + tag + "] " + buildInfo + "\n", Charsets.UTF_8)
        }
    }

    /** 把一条带环境诊断的异常追加进当前日志文件。返回文件路径（失败返回 null）。 */
    fun write(t: Throwable, context: String): File? {
        val f = logFile ?: resolveStartupFile()
        val sw = StringWriter()
        PrintWriter(sw).use { pw ->
            pw.println("==== GhostRun 编辑器崩溃 ====")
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
            f?.parentFile?.let { if (!it.exists()) it.mkdirs() }
            f?.appendText(sw.toString(), Charsets.UTF_8)
            f
        } catch (_: Throwable) {
            null
        }
    }

    /** 注册默认未捕获异常处理器；用于 AWT/后台线程上抛出的异常（Compose composition 吞掉的那类靠 tee 兜）。 */
    fun install() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, t ->
            write(t, "uncaught in thread [" + thread.name + "]")
            originErr.println("[GhostRun] 崩溃，详情见：" + (logFile?.absolutePath ?: "（日志写入失败）"))
            prev?.uncaughtException(thread, t)
        }
    }

    /** main 外层包一层；早期同步崩溃时落盘并返回非零退出码。 */
    fun launch(context: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            write(t, context)
            originErr.println("[GhostRun] 启动失败，详情见：" + (logFile?.absolutePath ?: "（日志写入失败）"))
            originErr.println(t.javaClass.name + ": " + (t.message ?: ""))
            kotlin.system.exitProcess(1)
        }
    }

    /** 当前日志文件（供 UI / 诊断显示）。 */
    fun currentLogFile(): File? = logFile

    /**
     * 把写到标准流的字节同时转发到**原始 stderr**（jpackage launcher / 控制台仍能看到）+ 当前日志文件。
     * 统一转 stderr：崩溃堆栈本来就是往 stderr 打的，这样最不丢信息。
     */
    /**
     * 把写到标准流的字节同时转发到**原始 stderr**（jpackage launcher / 控制台仍能看到）+ 当前日志文件。
     * 统一转 stderr：崩溃堆栈本来就是往 stderr 打的，这样最不丢信息。
     */
    private class TeePrintStream(file: File?) : PrintStream(originErr, true, Charsets.UTF_8.name()) {

        @Volatile private var target: File? = file
        /** 长连接写入：以前每次 write 都 appendText 开关一次文件，高频日志下既慢又容易互相踩。 */
        @Volatile private var stream: java.io.FileOutputStream? = openStream(file)

        /**
         * 落盘一律写**原始字节**，不做 String 转换。
         *
         * 以前 write(b: Int) 把单个字节强转成 UTF-8 字符串：一个汉字是 3 个字节，
         * 逐字节写入时每一步都解不出完整字符，中文直接碎成乱码。
         * 按字节写就不会有这个问题——分块边界不影响结果。
         */
        private fun sinkBytes(bytes: ByteArray, off: Int, len: Int) {
            val s = stream ?: return
            synchronized(fileLock) {
                runCatching {
                    if (rotateIfNeeded()) return@runCatching
                    s.write(bytes, off, len)
                    s.flush()
                }
            }
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            originErr.write(b, off, len) // 保留原始输出
            sinkBytes(b, off, len)
        }

        override fun write(b: Int) {
            originErr.write(b)
            sinkBytes(byteArrayOf(b.toByte()), 0, 1)
        }

        /** 超过上限就把当前文件改名成 .1 再重开，避免日志无限增长把磁盘撑满。 */
        private fun rotateIfNeeded(): Boolean {
            val f = target ?: return false
            if (!f.isFile || f.length() < MAX_LOG_BYTES) return false
            runCatching {
                stream?.close()
                val backup = File(f.parentFile, f.name + ".1")
                backup.delete()
                f.renameTo(backup)
                stream = openStream(f)
            }
            return true
        }

        fun retarget(f: File) {
            synchronized(fileLock) {
                runCatching { stream?.close() }
                target = f
                stream = openStream(f)
            }
        }

        private fun openStream(f: File?): java.io.FileOutputStream? = runCatching {
            f?.parentFile?.mkdirs()
            f?.let { java.io.FileOutputStream(it, true) }
        }.getOrNull()
    }
}
