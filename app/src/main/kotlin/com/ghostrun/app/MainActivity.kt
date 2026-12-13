package com.ghostrun.app

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ghostrun.app.ui.GhostRunRoot
import com.ghostrun.app.ui.splash.SplashLaunchPolicy

/**
 * 主界面宿主 Activity。
 *
 * issue #24 之后只剩三件事：
 *  1. 权限申请（Activity Result API）——结果转发给 [MainViewModel]；
 *  2. 跳系统设置（模拟位置 / 应用详情）——需要 Activity 上下文；
 *  3. 把 `uiState` 交给 [GhostRunRoot] 渲染。
 *
 * 状态与业务动作全部在 [MainViewModel]：旋转屏幕、切深色、系统回收重建都不会丢编辑态。
 */
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            viewModel.onPermissionResult(result.values.all { it })
        }

    /** 真实跑步联动所需的「身体活动」权限，单独申请避免覆盖整体权限结果。 */
    private val activityRecognitionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onActivityRecognitionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 低性能模式：冷启动第一帧就把窗口刷新率上限应用到 30Hz（见 PerformanceMode）。
        com.ghostrun.app.ui.PerformanceMode.applyWindowRate(this)

        // 隐身：冷启动第一帧就应用，避免任务先在最近任务里露出、再被移掉。
        applyRecentsVisibility(viewModel.uiState.value.hideInRecents)

        // #26：清理上次被划卡/强杀后残留的 TestProvider。
        // 判定在后台线程里做：只有 MockLocationService 确实不在运行时才清，
        // 墓碑重建 / 模拟运行中切回都不会误伤（见 LocationLeakGuard 的说明）。
        // 清理确实发生时弹 toast 告知用户（回调已在主线程）。
        com.ghostrun.app.location.LocationLeakGuard.clearStaleIfServiceDead(this) { cleared ->
            if (cleared) {
                Toast.makeText(this, "已清理上次残留的模拟定位", Toast.LENGTH_SHORT).show()
            }
        }

        // 冷启动就由通知点进来：先判断是否跳过开屏动画（handleIntent 会清掉 extra，必须在之前读取）。
        val skipSplashOnLaunch = SplashLaunchPolicy.shouldSkipOnCreate(
            launchToSimulate = intent?.getBooleanExtra(EXTRA_OPEN_SIMULATE, false) == true,
            showOobe = viewModel.uiState.value.showOobe,
        )
        viewModel.handleIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            // 隐身开关即时生效：excludeFromRecents 是任务级标记，运行期也能改。
            // 关掉之后要等下一次进最近任务才恢复，不需要重建 Activity。
            LaunchedEffect(state.hideInRecents) {
                applyRecentsVisibility(state.hideInRecents)
            }

            // 模拟启动时发现缺「身体活动」权限：ViewModel 发事件，Activity 负责拉起系统弹窗。
            LaunchedEffect(Unit) {
                viewModel.activityPermissionRequest.collect {
                    activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                }
            }

            GhostRunRoot(
                state = state,
                actions = viewModel,
                onRequestPermission = ::requestPermissions,
                onRequestMockPermission = ::openMockSettings,
                skipSplashOnLaunch = skipSplashOnLaunch,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // 从设置页回来后重新检查权限，并同步后台服务最新进度
        viewModel.refreshPermissions()
        viewModel.syncProgressFromPrefs()
        // 设置页可能刚切过低性能模式，回前台再兜一次窗口刷新率。
        com.ghostrun.app.ui.PerformanceMode.applyWindowRate(this)
        // 悬浮控制球：设置页可能刚授权「显示在其他应用上层」，回前台按运行态补齐。
        com.ghostrun.app.service.FloatingBallService.refresh(this)
        // 前台挂上电脑主动同步的长轮询；onStop 会停，避免后台空转
        viewModel.startSyncCommandListener()
        // 隐身：个别 ROM 在进程重启/任务重建后会丢任务级标记，回前台再兜一次。
        applyRecentsVisibility(viewModel.uiState.value.hideInRecents)
    }

    /**
     * 已在栈里时点通知（singleTop + CLEAR_TOP）：不会再走 onCreate，
     * 这里补一次意图处理，保证「模拟中 → 点实况通知 → 回到模拟页」。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIntent(intent)
    }

    override fun onStop() {
        viewModel.stopSyncCommandListener()
        viewModel.flushPendingConfig()
        super.onStop()
    }

    /**
     * 隐身：把当前任务从「最近任务」里加上/去掉。
     *
     * 用 `ActivityManager.AppTask#setExcludeFromRecents`（公开 API 21+）而不是
     * `Activity#setExcludeFromRecents`——后者在 android.jar 里是 @hide，编译期取不到，
     * 别再改回去（改了会直接 `Unresolved reference`）。
     *
     * 按 `taskId` 精确匹配自己的任务：`getAppTasks()` 返回本应用的全部任务，
     * 顺序不保证，取第一个会误伤。
     */
    private fun applyRecentsVisibility(hidden: Boolean) {
        runCatching {
            getSystemService(ActivityManager::class.java)
                ?.appTasks
                ?.firstOrNull { it.taskInfo?.taskId == taskId }
                ?.setExcludeFromRecents(hidden)
        }
    }

    private fun requestPermissions() {
        permissionLauncher.launch(REQUIRED_PERMISSIONS)
    }

    /**
     * 跳到开发者选项，让用户把 GhostRun 设为模拟位置应用。
     *
     * 这是原项目「必须手动选模拟位置 App」的痛点，系统限制绕不过去，只能把引导做顺滑。
     */
    private fun openMockSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Throwable) {
            // 个别 ROM 没有这个入口，退回应用详情页
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + packageName),
                    ),
                )
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        /**
         * Service → UI 的状态广播 action。
         *
         * 和 MockLocationService 里的同名常量必须一致，改一处必须同步改另一处。
         * 广播接收器在 MainViewModel 里注册。
         */
        const val ACTION_SIM_STATE = "com.ghostrun.app.SIM_STATE"
        const val EXTRA_RUNNING = "running"
        const val EXTRA_PAUSED = "paused"
        const val EXTRA_DISTANCE = "distance"
        const val EXTRA_STEPS = "steps"
        const val EXTRA_CADENCE = "cadence"
        const val EXTRA_LOOP_INDEX = "loop_index"
        const val EXTRA_HEART_RATE = "heart_rate"

        /**
         * 通知点进来时带这个 extra：主壳消费后切到「路径 → 模拟」。
         *
         * 之前通知只发裸 Intent，Activity 复用栈时会停在默认的首页 tab，
         * 用户看到的是「点实况通知回到首页」。
         */
        const val EXTRA_OPEN_SIMULATE = "com.ghostrun.app.extra.OPEN_SIMULATE"

        // 只申请「必需」的定位权限。通知、身体活动属于非必要权限，各自在需要时
        // （OOBE / 联动模式首次启动）单独申请，不塞进这一次性弹窗里强制用户全部同意。
        private val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    }
}
