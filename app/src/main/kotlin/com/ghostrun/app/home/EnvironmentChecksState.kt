package com.ghostrun.app.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.ghostrun.app.xposed.XposedManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * 首页自检的可观察状态（三套主题共用）。
 *
 * 冷启动时 LSPosed 的 binder 是**异步** bind 的：`Application.onCreate` 里注册监听之后，
 * 通常要等几百毫秒才走到 `onServiceBind`。如果只在首次组合时跑一遍
 * [EnvironmentChecker.checkAll]，这一次几乎必然早于 bind 完成 —— 界面就一直停在
 * 「LSPosed 未连接 / 模块启用未启用 / 作用域未连接」，必须点刷新才恢复。
 *
 * 这里跟着 [XposedManager.serviceConnected] 走：服务连上、掉线都会自动重检一次，
 * 用户不需要手动刷新。
 */
class EnvironmentChecksState internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
) {

    private val state = mutableStateOf<List<EnvCheck>>(emptyList())

    /** 当前自检结果；首次检测返回前为空列表。 */
    val checks: List<EnvCheck> get() = state.value

    /** 检测序号：只有最新一次请求的结果允许落到界面。 */
    private val sequence = AtomicInteger(0)

    /**
     * 立刻重检一次。
     *
     * 并发调用时按调用顺序取最后一次结果：冷启动时「先发起的检测」（还没连上）常常比
     * 「服务连上后发起的检测」更晚返回，不设序号会把已经变绿的结果又盖回未连接。
     */
    fun recheck() {
        val request = sequence.incrementAndGet()
        scope.launch {
            val result = withContext(Dispatchers.IO) { EnvironmentChecker(context).checkAll() }
            if (request == sequence.get()) state.value = result
        }
    }
}

/**
 * 组合内取一份自检状态，并自动跟随 LSPosed 服务连接状态重检。
 *
 * `StateFlow` 在订阅时会立刻回放当前值，所以首帧那次检测就是由这套收集发起的：
 * - 服务还没连上 → 先出一版「未连接」的诚实结果；
 * - 之后 bind 完成、或服务掉线 → 自动再检一次，界面自己变绿/变黄。
 */
@Composable
fun rememberEnvironmentChecksState(): EnvironmentChecksState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(context, scope) {
        EnvironmentChecksState(context.applicationContext, scope)
    }

    LaunchedEffect(state) {
        XposedManager.serviceConnected.collect { state.recheck() }
    }

    return state
}
