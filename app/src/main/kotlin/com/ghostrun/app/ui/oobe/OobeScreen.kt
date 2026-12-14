package com.ghostrun.app.ui.oobe

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.graphics.Color
import com.ghostrun.app.data.AppThemeMode
import com.ghostrun.app.data.AppUiTheme
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.root.RootChecker
import com.ghostrun.app.ui.m3e.M3eTheme
import com.ghostrun.app.ui.miuix.GhostMiuixTextStyles
import com.ghostrun.app.xposed.XposedManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

/** 两套 UI 共用的引导页数据快照。 */
data class OobeUiModel(
    val step: OobeStep,
    val index: Int,
    val total: Int,
    val check: OobeCheck?,
    val skipped: Boolean,
    val refreshing: Boolean,
    /** 完成页汇总：所有带检查的步骤 + 当前结果。 */
    val summary: List<Pair<OobeStep, OobeCheck>>,
    /** 仍未完成的必需项数量。 */
    val requiredMissing: Int,
    /** 应用内界面缩放（dp）；欢迎页的显示大小入口实时预览。 */
    val uiScale: Float = 1f,
    /** 应用内字体缩放（sp）。 */
    val fontScale: Float = 1f,
)

/** 引导页的全部交互入口；两套 UI 只负责摆按钮，不自己实现业务。 */
class OobeActions(
    val primary: () -> Unit,
    val secondary: () -> Unit,
    val next: () -> Unit,
    val back: () -> Unit,
    val quit: () -> Unit,
    val refresh: () -> Unit,
    /** Miuix 的分组式 OOBE 需要直接触发任意一步的动作，而不是只触发当前 step。 */
    val runAction: (OobeActionKind) -> Unit = {},
    /** 欢迎页「显示大小」：应用内界面缩放（dp）。 */
    val onUiScaleChange: (Float) -> Unit = {},
    /** 欢迎页「字体大小」：应用内字体缩放（sp）。 */
    val onFontScaleChange: (Float) -> Unit = {},
)

/**
 * 首次启动引导（OOBE）宿主（issue #30）。
 *
 * 一次性流程：由 `SettingsStore.oobeCompleted` 控制只出现一次，
 * 设置页可以重新进入（重新进入不复位任何配置，只重放引导）。
 *
 * 设计取舍（对应 issue #30 的「待确认」）：
 * 1. 一次性 + 设置可重入：完成后写标记，不再主动打扰；
 * 2. 允许全部跳过：root / LSPosed 只标记为可选，必需项（模拟位置 / 定位 / 通知）未完成时
 *    只在完成页提示，不阻断进入主界面——基础模拟定位缺任何一项都跑不起来，
 *    但把用户锁死在引导页更糟（比如模拟位置权限需要去系统设置里操作）；
 * 3. 两套主题都实现：共用 [OobeUiModel]，只在 `MiuixOobeContent` / `M3eOobeContent` 里换皮。
 *
 * 页面是独立于主壳（三 tab + NavDisplay）的整屏 surface：不参与主壳转场，
 * 因此不会触发 UX-FINAL §28 的跨页 alpha 问题。
 */
@Composable
fun OobeScreen(
    uiTheme: AppUiTheme,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    monetEnabled: Boolean = false,
    themeKeyColor: Int = 0,
    themePaletteStyle: String = "TonalSpot",
    themeColorSpec: String = "SPEC_2025",
    /** 应用内界面缩放（dp）；欢迎页可调，调完立即生效。 */
    uiScale: Float = 1f,
    /** 应用内字体缩放（sp）。 */
    fontScale: Float = 1f,
    onUiScaleChange: (Float) -> Unit = {},
    onFontScaleChange: (Float) -> Unit = {},
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val steps = OobeSteps.all

    // 旋转屏幕不把用户打回第一步；检查结果会由 LaunchedEffect 重新跑一遍。
    var index by rememberSaveable { mutableStateOf(0) }
    var checks by remember { mutableStateOf<Map<OobeStepId, OobeCheck>>(emptyMap()) }
    var skipped by remember { mutableStateOf<Set<OobeStepId>>(emptySet()) }
    var refreshing by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableIntStateOf(0) }

    fun refresh() {
        refreshTick++
    }

    LaunchedEffect(refreshTick) {
        refreshing = true
        checks = withContext(Dispatchers.IO) { OobeChecks.evaluate(context) }
        refreshing = false
    }

    // 从系统设置 / 权限弹窗返回时自动重新检测：用户不需要找刷新按钮。
    // 首帧的 ON_RESUME 会紧跟首次 LaunchedEffect，跳过它避免重复跑一遍 root 探测。
    var firstResume by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (firstResume) firstResume = false else refresh()
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refresh() }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refresh() }
    val activityLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refresh() }

    fun advance() {
        val step = steps[index.coerceIn(0, steps.lastIndex)]
        if (step.checkTitle != null && checks[step.id]?.status != EnvStatus.OK) {
            // 没达成也允许继续；记下「已跳过」，完成页如实展示，不假装成功。
            skipped = skipped + step.id
        }
        if (index >= steps.lastIndex) onFinished() else index++
    }

    fun back() {
        if (index > 0) index--
    }

    fun run(kind: OobeActionKind) {
        when (kind) {
            OobeActionKind.NONE -> Unit

            OobeActionKind.REQUEST_ROOT, OobeActionKind.GRANT_VIA_ROOT -> RootChecker.requestRoot { ok ->
                scope.launch {
                    Toast.makeText(
                        context,
                        if (ok) "已获得 root 授权" else "未获得 root 授权，可稍后在设置里重试",
                        Toast.LENGTH_SHORT,
                    ).show()
                    refresh()
                }
            }

            OobeActionKind.REQUEST_SCOPE -> {
                // #41：申请的是「预设勾选 + 自定义」的生效集合，不是写死的云职体育单包。
                val targets = com.ghostrun.app.xposed.ScopeTargets
                    .effective(com.ghostrun.app.data.SettingsStore(context))
                if (targets.isEmpty()) {
                    Toast.makeText(context, "先在下方选择要注入的目标 App", Toast.LENGTH_LONG).show()
                } else {
                    XposedManager.requestScope(targets.toList()) { ok, message ->
                        scope.launch {
                            Toast.makeText(
                                context,
                                if (ok) "作用域已生效（${targets.size} 个目标）" else (message ?: "作用域申请未通过"),
                                Toast.LENGTH_LONG,
                            ).show()
                            refresh()
                        }
                    }
                }
            }

            OobeActionKind.OPEN_LSPOSED -> openLsposedManager(context)
            OobeActionKind.OPEN_DEV_OPTIONS -> openDeveloperOptions(context)

            OobeActionKind.REQUEST_LOCATION -> locationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )

            OobeActionKind.REQUEST_NOTIFICATIONS -> notificationLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS,
            )

            OobeActionKind.REQUEST_ACTIVITY -> activityLauncher.launch(
                Manifest.permission.ACTIVITY_RECOGNITION,
            )

            OobeActionKind.COPY_ADB -> copyAdbCommand(context)
            OobeActionKind.FINISH -> onFinished()
        }
    }

    BackHandler { back() }

    val safeIndex = index.coerceIn(0, steps.lastIndex)
    val step = steps[safeIndex]
    val summary = steps.mapNotNull { s -> checks[s.id]?.let { s to it } }
    val model = OobeUiModel(
        step = step,
        index = safeIndex,
        total = steps.size,
        check = checks[step.id],
        skipped = step.id in skipped,
        refreshing = refreshing,
        summary = summary,
        requiredMissing = steps.count { it.required && checks[it.id]?.status != EnvStatus.OK },
        uiScale = uiScale,
        fontScale = fontScale,
    )
    val actions = OobeActions(
        primary = { run(step.primaryAction) },
        secondary = { run(step.secondaryAction) },
        next = ::advance,
        back = ::back,
        quit = onFinished,
        refresh = ::refresh,
        runAction = { kind -> run(kind) },
        onUiScaleChange = onUiScaleChange,
        onFontScaleChange = onFontScaleChange,
    )

    when (uiTheme) {
        AppUiTheme.MIUIX -> {
            val paletteActive = monetEnabled || themeKeyColor != 0
            val colorSchemeMode = when (themeMode) {
                AppThemeMode.SYSTEM -> if (paletteActive) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
                AppThemeMode.LIGHT -> if (paletteActive) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
                AppThemeMode.DARK,
                AppThemeMode.AMOLED -> if (paletteActive) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
            }
            val keyColor = if (themeKeyColor != 0) Color(themeKeyColor) else null
            val paletteStyle = remember(themePaletteStyle) {
                runCatching { ThemePaletteStyle.valueOf(themePaletteStyle) }
                    .getOrDefault(ThemePaletteStyle.TonalSpot)
            }
            val colorSpec = remember(themeColorSpec) {
                if (themeColorSpec.endsWith("2021")) ThemeColorSpec.Spec2021 else ThemeColorSpec.Spec2025
            }
            val controller = remember(colorSchemeMode, keyColor, paletteStyle, colorSpec) {
                ThemeController(
                    colorSchemeMode = colorSchemeMode,
                    keyColor = keyColor,
                    paletteStyle = paletteStyle,
                    colorSpec = colorSpec,
                )
            }
            MiuixTheme(controller = controller, textStyles = GhostMiuixTextStyles) {
                MiuixOobeContent(model = model, actions = actions)
            }
        }

        AppUiTheme.MD3E -> {
            val dark = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK, AppThemeMode.AMOLED -> true
            }
            M3eTheme(
                dark = dark,
                monet = monetEnabled,
                keyColor = themeKeyColor,
                paletteStyle = themePaletteStyle,
                colorSpec = themeColorSpec,
                amoled = themeMode == AppThemeMode.AMOLED,
                skin = com.ghostrun.app.ui.m3e.M3eSkin.MD3E,
            ) {
                M3eOobeContent(model = model, actions = actions)
            }
        }

        AppUiTheme.COUI -> {
            val dark = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK, AppThemeMode.AMOLED -> true
            }
            // COUI 有自己独立的引导页版式，不再套 M3eOobeContent。
            com.ghostrun.app.ui.coui.CouiScope(dark = dark) {
                com.ghostrun.app.ui.coui.CouiOobeContent(model = model, actions = actions)
            }
        }
    }
}

/** 开发者选项；个别 ROM 没有这个入口时回退到应用详情页。 */
private fun openDeveloperOptions(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
    } catch (_: Throwable) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + context.packageName),
                ),
            )
        }
    }
}

/** 打开 LSPosed 管理器；未安装时给出明确提示，不静默失败。 */
private fun openLsposedManager(context: Context) {
    val pm = context.packageManager
    val intent = listOf("org.lsposed.manager", "io.github.lsposed.manager")
        .firstNotNullOfOrNull { pkg -> runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() }
    if (intent == null) {
        Toast.makeText(context, "未检测到 LSPosed 管理器", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, "打开 LSPosed 管理器失败", Toast.LENGTH_SHORT).show() }
}

/** 复制步频发布所需的 adb 命令（只读操作，直接写系统剪贴板）。 */
private fun copyAdbCommand(context: Context) {
    val command = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("GhostRun adb", command))
    Toast.makeText(context, "已复制 adb 命令", Toast.LENGTH_SHORT).show()
}
