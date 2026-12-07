package com.ghostrun.app.xposed

/**
 * 注入作用域的编译期预设（纯 app 侧常量，**不依赖 libxposed**）。
 *
 * 为什么单独拆出来：`GhostRunModule` 继承 `io.github.libxposed.api.XposedModule`，
 * 而 libxposed 是 `compileOnly` —— 普通 App 进程里根本不存在这个类。
 * 之前 UI / Provider 直接读 `GhostRunModule.PRESET_TARGETS`，只要触发类初始化就
 * `NoClassDefFoundError: io.github.libxposed.api.XposedModule`，
 * 表现为「打开 OOBE / 作用域页直接闪退」（实例：Release 包 2026-12-07 13:54）。
 *
 * 规则：**app 进程可执行的代码只准读本对象**；`GhostRunModule` 里的同名字段只做转发，
 * 供目标进程（有 libxposed）使用。
 */
object PresetTargets {

    /** 用户指定的核心目标包名：云职体育 / 云智体育 */
    const val TARGET_YUNZHI = "com.yunzhi.tiyu"

    /** 预设常见运动打卡应用列表 */
    val PRESET_TARGETS = listOf(
        TARGET_YUNZHI,
        "com.lptyu.tanke",      // 步道乐跑
        "com.keep.keep",        // Keep
        "com.yuedong.sport",    // 悦动圈
        "com.codoon.gps",       // 咕咚
    )
}
