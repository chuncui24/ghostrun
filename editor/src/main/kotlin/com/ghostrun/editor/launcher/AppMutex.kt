package com.ghostrun.editor.launcher

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString

/**
 * 安装器握手用的命名互斥量（与 `ghostrun-editor.iss` 的 `AppMutex` 同名）。
 *
 * 为什么需要：安装器靠 `AppMutex` 判断「应用是否还在跑」。应用把窗口收进托盘后
 * 窗口不可见，Restart Manager 枚举不到顶层窗口，Inno 就可能检测不到实例，
 * 覆盖安装时直接撞上被 JVM 占用的 exe / jar，报「文件正在使用」。
 *
 * 持有这个互斥量后，安装器能可靠发现实例并提示用户先退出。
 * 句柄不主动关闭：进程退出时由系统释放，JVM 崩溃也不会留下死锁。
 */
object AppMutex {

    /** 必须与 ghostrun-editor.iss 里的 `AppMutex=` 完全一致。 */
    const val NAME = "GhostRunEditorSingleInstance"

    private interface Kernel32 : Library {
        fun CreateMutexW(lpMutexAttributes: Pointer?, bInitialOwner: Boolean, lpName: WString?): Pointer?
    }

    private var handle: Pointer? = null

    /** 创建并持有互斥量；非 Windows 或失败时静默跳过（不影响启动）。 */
    fun acquire() {
        if (handle != null) return
        if (!System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)) return
        try {
            val kernel32 = Native.load("kernel32", Kernel32::class.java)
            // bInitialOwner=true：本进程即持有者；lpName 用 WString 走宽字符 API。
            handle = kernel32.CreateMutexW(null, true, WString(NAME))
        } catch (t: Throwable) {
            System.err.println("创建 AppMutex 失败：${t.message ?: t.javaClass.simpleName}")
        }
    }
}
