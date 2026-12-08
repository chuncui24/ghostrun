package com.ghostrun.editor.launcher

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * 单实例：第二次双击不再起第二个服务，而是通知已有实例打开浏览器。
 *
 * 用固定回环端口做 IPC（8799），并带握手校验，避免把端口被别的程序占用时误判成"已有实例"。
 * 只监听 127.0.0.1。
 */
object SingleInstance {

    private const val PORT = 8799
    private const val MAGIC = "ghostrun-editor"
    private const val OK = "$MAGIC-ok"

    /**
     * @return true 表示本进程继续作为主实例运行；false 表示已有实例接管，应直接退出。
     */
    fun acquire(onCommand: (String) -> Unit): Boolean {
        val server = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("127.0.0.1", PORT), 4)
            }
        } catch (_: Exception) {
            null
        }

        if (server == null) {
            // 端口被占：先确认对方是不是自己人，是就让它干活，否则照常起服务（降级为允许双实例）
            return !notifyExisting()
        }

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
        return true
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
