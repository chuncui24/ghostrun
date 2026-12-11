package com.ghostrun.editor.launcher

import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.StandardOpenOption
import kotlin.concurrent.thread

/**
 * 单实例：第二次双击不再起第二个服务，而是通知已有实例打开浏览器。
 *
 * 「是否已有实例」用**文件锁**判定，IPC 用固定回环端口（8799）带握手校验。
 *
 * 为什么不能只靠端口：8799 被别的程序占用时端口握手必然失败，旧实现据此
 * 「降级为允许双实例」——两个进程同时起服务、同时写同一份数据目录，
 * 叠加编辑器「读整条 → 改 → 写整条」的写盘逻辑，会直接丢路线。
 * 文件锁是跨进程的可靠判据，端口只负责传指令。只监听 127.0.0.1。
 */
object SingleInstance {

    private const val PORT = 8799
    private const val MAGIC = "ghostrun-editor"
    private const val OK = "$MAGIC-ok"
    private const val LOCK_FILE_NAME = "ghostrun-editor.instance.lock"

    private var lockChannel: FileChannel? = null
    private var lock: FileLock? = null

    /**
     * @return true 表示本进程继续作为主实例运行；false 表示已有实例接管，应直接退出。
     */
    fun acquire(onCommand: (String) -> Unit): Boolean {
        val fileLock = acquireFileLock()

        // 明确拿不到锁：已经有实例在跑。文件锁是权威判据——
        // 端口握手失败只说明 IPC 通道没通（8799 被占用 / 已有实例还没起好监听），
        // 不代表没有实例。返回 !notifyExisting() 会在握手失败时返回 true，
        // 反而启动第二个进程去写同一份数据目录，直接违背文件锁防双开的初衷。
        // 通知不上就安静退出，用户再点一次即可。
        if (fileLock == false) {
            notifyExisting()
            return false
        }

        val server = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("127.0.0.1", PORT), 4)
            }
        } catch (_: Exception) {
            null
        }

        if (server != null) {
            startIpcServer(server, onCommand)
            return true
        }

        // 端口被占。持有文件锁 = 我们就是唯一实例，只是没有 IPC 通道；
        // 锁机制不可用时才退回端口握手（旧行为）。
        return if (fileLock == true) true else !notifyExisting()
    }

    /**
     * @return true = 本进程持有锁；false = 别的进程持有；null = 锁机制不可用。
     */
    private fun acquireFileLock(): Boolean? = try {
        // 锁文件必须放用户私有目录：java.io.tmpdir 在多用户 Linux 上是共享的，
        // A 用户持有的锁会让 B 用户永远起不来（且 B 完全没有提示）。
        val dir = lockDir()
        val f = File(dir, LOCK_FILE_NAME)
        val ch = FileChannel.open(
            f.toPath(),
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
        )
        val l = ch.tryLock()
        if (l == null) {
            ch.close()
            false
        } else {
            lockChannel = ch
            lock = l
            true
        }
    } catch (_: Throwable) {
        null
    }

    /**
     * 锁文件所在目录：跟着启动器设置走（Windows %APPDATA%\GhostRun、
     * Linux $XDG_CONFIG_HOME/GhostRun），都是当前用户私有。
     * 取不到时退回临时目录——宁可多用户互相干扰，也不能完全放弃防双开。
     */
    private fun lockDir(): File = runCatching {
        LauncherSettingsStore.file().parentFile ?: throw IllegalStateException("no parent")
    }.getOrElse {
        File(System.getProperty("java.io.tmpdir") ?: ".").absoluteFile
    }

    private fun startIpcServer(server: ServerSocket, onCommand: (String) -> Unit) {
        thread(isDaemon = true, name = "ghostrun-ipc") {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 2000
                        val line = socket.getInputStream().bufferedReader().readLine() ?: return@use
                        if (!line.startsWith(MAGIC)) return@use
                        socket.getOutputStream().apply {
                            write("$OK\n".toByteArray())
                            flush()
                        }
                        onCommand(line.removePrefix(MAGIC).trim())
                    }
                } catch (_: Exception) {
                    // 单次连接失败不影响后续
                }
            }
        }
    }

    /** 通知已有实例；对方应答正确才返回 true。 */
    private fun notifyExisting(): Boolean = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", PORT), 800)
            socket.soTimeout = 1500
            socket.getOutputStream().apply {
                write("$MAGIC open\n".toByteArray())
                flush()
            }
            socket.getInputStream().bufferedReader().readLine()?.trim() == OK
        }
    } catch (_: Exception) {
        false
    }
}
