package com.ghostrun.app

import android.Manifest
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

        // #26：清理上次被划卡/强杀后残留的 TestProvider。
        // 判定在后台线程里做：只有 MockLocationService 确实不在运行时才清，
        // 墓碑重建 / 模拟运行中切回都不会误伤（见 LocationLeakGuard 的说明）。
        // 清理确实发生时弹 toast 告知用户（回调已在主线程）。
        com.ghostrun.app.location.LocationLeakGuard.clearStaleIfServiceDead(this) { cleared ->
            if (cleared) {
                Toast.makeText(this, "已清理上次残留的模拟定位", Toast.LENGTH_SHORT).show()
            }
        }

        // 冷启动就由通知点进来：把「打开模拟页」事件交给 ViewModel，交给主壳消费。
        viewModel.handleIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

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
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // 从设置页回来后重新检查权限，并同步后台服务最新进度
        viewModel.refreshPermissions()
        viewModel.syncProgressFromPrefs()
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
        viewModel.flushPendingConfig()
        super.onStop()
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

        private val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.ACTIVITY_RECOGNITION,
        )
    }
}
