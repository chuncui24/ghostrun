package com.ghostrun.app.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.ghostrun.app.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 悬浮迷你控制球（阶段 2，2026-12-13）。
 *
 * 为什么需要：模拟跑起来后用户会切到运动 App 看轨迹，想暂停/停止就得回 GhostRun。
 * 这里在**其他应用上层**挂一个 52dp 的小球，生命周期跟随 [MockLocationService]：
 * - 点按：暂停 / 继续（与实况通知上的按钮等价）；
 * - 长按 0.7 秒：停止模拟（与通知里的「停止」等价）；
 * - 按住拖动：可停在屏幕任意位置，位置落盘，下次沿用。
 *
 * 约束：
 * - 必须用户显式授权「显示在其他应用上层」（`SYSTEM_ALERT_WINDOW`），没有权限时直接退出；
 * - 不持有自己的前台通知，模拟服务停止时这里同步 `stopSelf()`，不留后台常驻；
 * - 只在模拟运行期间存在，不做开机自启 / 常驻悬浮窗。
 */
class FloatingBallService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var ball: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    /** 最近一次模拟进度，用于决定小球图标与「模拟已结束」的自动退出。 */
    private var paused = false
    private var sawRunning = false

    /** 长按已触发停止时，抬手不再当作一次点按。 */
    private var longPressFired = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!canDrawOverlays(this)) {
            Log.w(TAG, "overlay permission missing; floating ball not shown")
            stopSelf()
            return
        }
        if (!attachBall()) {
            stopSelf()
            return
        }
        observeProgress()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 设置页可能在服务运行中关掉开关：收到刷新意图时按偏好自停。
        if (!SettingsStore(this).floatingBall || !canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        removeBall()
        super.onDestroy()
    }

    // ---------- 悬浮球 ----------

    private fun attachBall(): Boolean {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val size = dp(52)
        val view = TextView(this).apply {
            text = "Ⅱ"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(232, 42, 98, 214))
                setStroke(dp(2), Color.argb(110, 255, 255, 255))
            }
            elevation = dp(6).toFloat()
        }
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val maxX = resources.displayMetrics.widthPixels - size
        val maxY = resources.displayMetrics.heightPixels - size
        val layout = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, maxX - dp(12)).coerceIn(0, maxX.coerceAtLeast(0))
            y = prefs.getInt(KEY_Y, maxY / 2).coerceIn(0, maxY.coerceAtLeast(0))
        }
        return try {
            wm.addView(view, layout)
            windowManager = wm
            ball = view
            params = layout
            bindTouch(view)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "add floating ball failed", t)
            false
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindTouch(view: View) {
        val stopRunnable = Runnable {
            longPressFired = true
            sendAction(MockLocationService.ACTION_STOP)
            stopSelf()
        }
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        view.setOnTouchListener { _, event ->
            val layout = params ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = layout.x
                    startY = layout.y
                    dragging = false
                    longPressFired = false
                    handler.postDelayed(stopRunnable, LONG_PRESS_MS)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > dp(6) || abs(dy) > dp(6))) {
                        dragging = true
                        handler.removeCallbacks(stopRunnable)
                    }
                    if (dragging) {
                        val size = dp(52)
                        val maxX = resources.displayMetrics.widthPixels - size
                        val maxY = resources.displayMetrics.heightPixels - size
                        layout.x = (startX + dx.toInt()).coerceIn(0, maxX.coerceAtLeast(0))
                        layout.y = (startY + dy.toInt()).coerceIn(0, maxY.coerceAtLeast(0))
                        runCatching { windowManager?.updateViewLayout(ball, layout) }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(stopRunnable)
                    if (!dragging) {
                        savePosition(layout.x, layout.y)
                        if (!longPressFired && event.actionMasked == MotionEvent.ACTION_UP) {
                            togglePause()
                        }
                    } else {
                        savePosition(layout.x, layout.y)
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun togglePause() {
        sendAction(if (paused) MockLocationService.ACTION_RESUME else MockLocationService.ACTION_PAUSE)
    }

    private fun sendAction(action: String) {
        val intent = Intent(this, MockLocationService::class.java).setAction(action)
        runCatching { startService(intent) }
            .onFailure { Log.w(TAG, "send $action failed", it) }
    }

    private fun observeProgress() {
        scope.launch {
            MockLocationService.progress.collect { snapshot ->
                if (snapshot.running) sawRunning = true
                // 模拟停止 / 自然跑完：不留悬浮球。
                if (sawRunning && !snapshot.running) {
                    stopSelf()
                    return@collect
                }
                if (paused != snapshot.paused) {
                    paused = snapshot.paused
                    ball?.text = if (paused) "▶" else "Ⅱ"
                }
            }
        }
    }

    private fun removeBall() {
        val view = ball ?: return
        runCatching { windowManager?.removeView(view) }
        ball = null
        params = null
    }

    private fun savePosition(x: Int, y: Int) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_X, x)
            .putInt(KEY_Y, y)
            .apply()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    companion object {
        private const val TAG = "GhostRunFloating"
        private const val PREFS_NAME = "ghostrun_floating_ball"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"
        private const val LONG_PRESS_MS = 700L

        /** 用户是否已授予「显示在其他应用上层」。 */
        fun canDrawOverlays(context: Context): Boolean = try {
            Settings.canDrawOverlays(context)
        } catch (_: Throwable) {
            false
        }

        /** 模拟开始 / 续跑时调用：开关打开且已授权才启动，失败静默（不影响模拟本身）。 */
        fun startIfEnabled(context: Context) {
            if (!SettingsStore(context).floatingBall) return
            if (!canDrawOverlays(context)) {
                Log.i(TAG, "floating ball enabled but overlay permission missing")
                return
            }
            runCatching {
                context.startService(Intent(context, FloatingBallService::class.java))
            }.onFailure { Log.w(TAG, "start floating ball failed", it) }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, FloatingBallService::class.java))
            }
        }

        /**
         * 设置页切换 / App 回前台时调用：按当前偏好与模拟运行态对齐悬浮球。
         *
         * 用户去系统设置授权后返回 App，这里会补一次启动，不需要再手动切开关。
         */
        fun refresh(context: Context) {
            val running = MockLocationService.progress.value.running
            if (running && SettingsStore(context).floatingBall && canDrawOverlays(context)) {
                startIfEnabled(context)
            } else {
                stop(context)
            }
        }

        /** 拉起系统的「显示在其他应用上层」授权页。 */
        fun requestOverlayPermission(context: Context) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
                .onFailure { Log.w(TAG, "open overlay settings failed", it) }
        }
    }
}
