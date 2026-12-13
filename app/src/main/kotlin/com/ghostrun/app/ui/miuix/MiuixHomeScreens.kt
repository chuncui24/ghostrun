package com.ghostrun.app.ui.miuix

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.home.ColorOsEntry
import com.ghostrun.app.home.ColorOsSettings
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.home.EnvironmentChecker
import com.ghostrun.app.home.HyperOsEntry
import com.ghostrun.app.home.HyperOsSettings
import com.ghostrun.app.service.LiveUpdate
import com.ghostrun.app.ui.scope.rememberScopeProcessActions
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.navigationBarsPadding

/**
 * 通用圆形返回键：正常粗细的圆形箭头按钮。
 */
@Composable
internal fun MiuixCircularBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        // 不能复用页面内容的 layerBackdrop：按钮自己就在采样层里，会形成自采样递归，
        // RenderThread 在 MiBackgroundBlurBlend 里直接栈溢出（SIGSEGV）。
        backdrop = null,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
            contentDescription = "返回",
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * 状态色：所有页面共用，保证提示语义一致。
 *
 * 这是唯一一份状态色映射。之前并存 `miuixStatusColor`（OK=0xFF34C759 / ERROR=0xFFFF453A /
 * WARN=0xFFFFB020）和本函数（OK=0xFF4CD964 / ERROR=0xFFFF6A60 / WARN=0xFFFFC044）两套，
 * 首页状态卡的图标和列表里的状态点用的是不同绿色/红色，同一屏出现两种语义色。
 */
internal fun miuixStatusAccent(status: EnvStatus): Color = when (status) {
    EnvStatus.OK -> GhostStatusColors.success
    EnvStatus.ERROR -> GhostStatusColors.danger
    EnvStatus.WARN, EnvStatus.PENDING -> GhostStatusColors.warning
}

/** 状态图标：提示类图标放在文字前面（leading），不要做成被裁切的大装饰。 */
internal fun miuixStatusGlyph(status: EnvStatus): ImageVector = when (status) {
    EnvStatus.OK -> MiuixIcons.Symbol.Ok.toImageVector()
    EnvStatus.ERROR -> MiuixIcons.Symbol.Close1.toImageVector()
    EnvStatus.WARN, EnvStatus.PENDING -> Icons.Filled.WarningAmber
}

/** 状态提示图标：紧跟状态文字，尺寸与标题一致。 */
@Composable
private fun StatusInlineIcon(status: EnvStatus, sizeDp: Int = 20) {
    Icon(
        imageVector = miuixStatusGlyph(status),
        contentDescription = null,
        tint = miuixStatusAccent(status),
        modifier = Modifier.size(sizeDp.dp),
    )
}

/**
 * 首页：运行环境自检。
 *
 * 全部使用 Miuix 原生组件，不再手搓卡片：
 * - 标题/副标题由 Scaffold 的 [TopAppBar] 负责（大标题随滚动折叠），页面里不再画 32sp 标题；
 * - 状态卡是 [Card]：展示整体结论与版本，不再堆设备型号/诊断细节；
 * - 自检项是 [BasicComponent]（标题 + 副说明 + 左侧状态点），行高/字号/分隔线与设置页一致；
 * - 重新检测只保留顶栏右上角的刷新按钮，页面内不再放重复入口。
 */
@Composable
internal fun MiuixHomeScreen(
    checks: List<EnvCheck>,
    onOpenPermissionGuide: () -> Unit,
    scrollConnection: NestedScrollConnection? = null,
    scrollState: ScrollState = rememberScrollState(),
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 24.dp,
    /** 状态卡的附加 modifier（miuix-nav 的 navTransitionSource 无缝过渡源）。 */
    statusCardModifier: Modifier = Modifier,
    /** 权限引导行的附加 modifier（同上，权限页的 Expansion 源）。 */
    permissionRowModifier: Modifier = Modifier,
) {
    // 「可选」检查项（HyperOS 省电策略这类只能手动确认的系统开关）不进入首页自检列表，
    // 也不参与整体结论：它们不是强制授权，只是提升后台存活率的建议，留在权限引导里说明即可。
    val requiredChecks = checks.filter { !it.optional }
    val summary = summaryStatus(requiredChecks)
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val heroBg = when (summary) {
        EnvStatus.OK -> if (dark) Color(0xFF17351F) else Color(0xFF1B3A2B)
        EnvStatus.ERROR -> if (dark) Color(0xFF3A1F22) else Color(0xFF3A1F22)
        EnvStatus.WARN, EnvStatus.PENDING -> if (dark) Color(0xFF332C18) else Color(0xFF37301C)
    }
    val heroTitle = when (summary) {
        EnvStatus.OK -> "已就绪"
        EnvStatus.ERROR -> "需处理"
        EnvStatus.WARN, EnvStatus.PENDING -> "待完善"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (scrollConnection != null) {
                    Modifier.nestedScroll(scrollConnection)
                } else {
                    Modifier
                },
            )
            .miuixScrollEndHaptic()
            .miuixPageVerticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .padding(top = topPadding + 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().then(statusCardModifier),
            colors = CardDefaults.defaultColors(color = heroBg, contentColor = Color.White),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusInlineIcon(status = summary, sizeDp = 22)
                    Text(
                        text = heroTitle,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "GhostRun " + BuildConfig.VERSION_NAME,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            requiredChecks.forEach { check ->
                BasicComponent(
                    // 标题带结论值，副标题给可操作的原因（root uid / 框架版本 / 未授权原因等）。
                    // 之前只显示 value，detail 被整段丢掉，用户看到「未授权」却不知道下一步做什么。
                    title = check.label + " · " + check.value,
                    summary = check.detail,
                    startAction = { StatusDot(check.status) },
                )
            }
        }

        ScopeProcessCard()

        Card(modifier = Modifier.fillMaxWidth()) {
            BasicComponent(
                title = "权限引导",
                summary = "按顺序完成定位、模拟位置与框架授权",
                modifier = permissionRowModifier,
                onClick = onOpenPermissionGuide,
                endActions = { MiuixChevron() },
            )
        }
    }
}

/**
 * 首页「作用域进程」卡片（issue #33）。
 *
 * 停止和启动都直接作用于当前生效的作用域目标：
 * - 停止：`su -c am force-stop` 批量结束全部进程，避免停止模拟后目标 App 仍在前台、
 *   下一秒读到真实坐标造成“瞬移”；
 * - 启动：优先打开云职体育（未安装/不在作用域时取第一个可启动目标），
 *   模拟运行中打开才会读到模拟位置。
 */
@Composable
private fun ScopeProcessCard() {
    val actions = rememberScopeProcessActions()
    val primary = actions.primary
    Card(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = "强制关闭目标应用",
            summary = if (actions.targetCount == 0) {
                "未选择目标应用，请先在 设置 → 目标应用管理 勾选"
            } else {
                "一键关闭 ${actions.targetCount} 个已选运动 App（需 Root）；停止模拟后防止定位跳回被检测"
            },
            endActions = {
                MiuixOs4Button(
                    text = if (actions.busy) "处理中" else "停止",
                    onClick = actions.forceStopAll,
                    enabled = !actions.busy && actions.targetCount > 0,
                    minWidth = 0.dp,
                )
            },
        )
        HorizontalDivider()
        BasicComponent(
            title = "打开目标应用",
            summary = primary?.let {
                "启动「${it.label}」；建议先开始模拟再打开它"
            } ?: "目标应用列表为空，请先在设置里勾选",
            endActions = {
                MiuixOs4Button(
                    text = if (actions.busy) "处理中" else "启动",
                    onClick = actions.launchPrimary,
                    enabled = !actions.busy && primary != null,
                    minWidth = 0.dp,
                )
            },
        )
    }
}

/** 状态圆点：放在 [BasicComponent] 的 startAction 里，尺寸跟随行高。 */
@Composable
private fun StatusDot(status: EnvStatus) {
    Box(
        modifier = Modifier
            .size(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(miuixStatusAccent(status)),
        )
    }
}

/** 行尾 chevron：统一颜色与尺寸，避免每处各写一份。 */
@Composable
internal fun MiuixChevron() {
    Icon(
        imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.size(20.dp),
    )
}

/**
 * 二级页面：权限引导。
 *
 * 信息层级：页头 → 核心权限 → HyperOS 系统设置（仅小米系设备）→ 增强能力（可选）。
 * 状态提示统一为「图标在文字前」+ 状态色，不再用裸文本或右侧大图标。
 *
 * 「应用信息 / 开发者选项」这类纯跳转入口不放这里（属于系统设置页的职责），
 * 但 HyperOS 的省电策略 / 自启动 / 后台弹出界面是系统级保活开关，
 * 不跳过去手动打开，模拟服务会被系统清掉，所以单列一组。
 */
@Composable
internal fun MiuixPermissionGuideScreen(
    checks: List<EnvCheck>,
    onRequestLocation: () -> Unit,
    onRequestMock: () -> Unit,
    onRecheck: () -> Unit = {},
    topPadding: Dp = 0.dp,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .miuixScrollEndHaptic()
            .miuixPageVerticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = topPadding + 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "按顺序完成下列授权，GhostRun 才能正常使用定位模拟与注入能力。" +
                "标「可选」的项只影响后台存活与稳定性，不设置也能正常模拟。",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        GuideSection(title = "核心权限") {
            GuideCard(
                icon = Icons.Filled.Info,
                title = "定位权限",
                detail = "精确定位权限，用于显示当前位置、绘制路线与录制真实轨迹。",
                status = statusOf(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
                statusText = statusText(checks, EnvironmentChecker.ID_LOCATION_PERMISSION),
                actionText = "去授予",
                onAction = onRequestLocation,
            )
            GuideCard(
                icon = Icons.Filled.Settings,
                title = "模拟位置权限",
                detail = "开发者选项 → 选择模拟位置应用 → GhostRun。",
                status = statusOf(checks, EnvironmentChecker.ID_MOCK_PERMISSION),
                statusText = statusText(checks, EnvironmentChecker.ID_MOCK_PERMISSION),
                actionText = "去设置",
                onAction = onRequestMock,
            )
        }

        if (HyperOsSettings.isHyperOs()) {
            GuideSection(title = "HyperOS 4 系统设置（可选）") {
                GuideCard(
                    icon = Icons.Filled.BatterySaver,
                    title = "省电策略",
                    detail = "设为「无限制」，避免息屏后模拟服务被系统清理。路径：应用信息 → 省电策略。",
                    status = statusOf(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                    statusText = statusText(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                    actionText = "去设置",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.BATTERY_SAVER) },
                )
                GuideCard(
                    icon = Icons.Filled.Autorenew,
                    title = "自启动",
                    detail = "允许开机或进程被清理后由系统拉起，模拟中断后可自动恢复。",
                    status = null,
                    statusText = "手动确认",
                    actionText = "去开启",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.AUTOSTART) },
                )
                GuideCard(
                    icon = Icons.Filled.PictureInPictureAlt,
                    title = "后台弹出页面",
                    detail = "HyperOS 的「后台弹出界面」开关，后台拉起界面时需要；按系统实际文案为准。",
                    status = null,
                    statusText = "手动确认",
                    actionText = "去开启",
                    optional = true,
                    onAction = { HyperOsSettings.open(context, HyperOsEntry.BACKGROUND_POPUP) },
                )
            }
        }

        if (ColorOsSettings.isColorOs()) {
            var liveStatus by remember { mutableStateOf(LiveUpdate.status(context)) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                liveStatus = LiveUpdate.status(context)
            }
            val fluidStatus = when (liveStatus) {
                LiveUpdate.Status.GRANTED -> EnvStatus.OK
                LiveUpdate.Status.DENIED -> EnvStatus.PENDING
                LiveUpdate.Status.UNSUPPORTED -> null
            }
            val fluidStatusText = when (liveStatus) {
                LiveUpdate.Status.GRANTED -> "已开启"
                LiveUpdate.Status.DENIED -> "待开启"
                LiveUpdate.Status.UNSUPPORTED -> "需 Android 16+"
            }
            val fluidDetail = when (liveStatus) {
                LiveUpdate.Status.GRANTED -> "已开启：模拟与录制时将自动以流体云胶囊与卡片展示。"
                LiveUpdate.Status.DENIED -> "在系统通知设置中允许本应用的「流体云 / 实时活动」，模拟与录制才会显示胶囊。"
                LiveUpdate.Status.UNSUPPORTED -> "需要 Android 16（ColorOS 16+）才能接入开放流体云通道；低版本将使用普通常驻通知。"
            }
            GuideSection(title = "ColorOS 系统设置（可选）") {
                GuideCard(
                    icon = Icons.Filled.Notifications,
                    title = "流体云 / 实况通知",
                    detail = fluidDetail,
                    status = fluidStatus,
                    statusText = fluidStatusText,
                    actionText = "去设置",
                    optional = true,
                    onAction = { ColorOsSettings.open(context, ColorOsEntry.FLUID_CLOUD) },
                )
                GuideCard(
                    icon = Icons.Filled.BatterySaver,
                    title = "耗电管理",
                    detail = "设为「允许完全后台行为」，避免息屏后模拟服务被系统清理。",
                    status = statusOf(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                    statusText = statusText(checks, EnvironmentChecker.ID_BATTERY_UNRESTRICTED),
                    actionText = "去设置",
                    optional = true,
                    onAction = { ColorOsSettings.open(context, ColorOsEntry.BATTERY) },
                )
                GuideCard(
                    icon = Icons.Filled.Autorenew,
                    title = "允许自启动",
                    detail = "允许进程被系统清理后自动恢复模拟与通知状态。",
                    status = null,
                    statusText = "手动确认",
                    actionText = "去开启",
                    optional = true,
                    onAction = { ColorOsSettings.open(context, ColorOsEntry.AUTOSTART) },
                )
            }
        }

        GuideSection(title = "增强能力（可选）") {
            GuideCard(
                icon = Icons.Filled.Security,
                title = "Root 权限",
                detail = "用于更稳定地模拟步数、心率及自动授权（非必选，无 Root 也能模拟定位）。",
                status = statusOf(checks, EnvironmentChecker.ID_ROOT),
                statusText = statusText(checks, EnvironmentChecker.ID_ROOT),
                actionText = "申请授权",
                onAction = {
                    com.ghostrun.app.root.RootChecker.requestRoot { ok ->
                        Toast.makeText(
                            context,
                            if (ok) "已获得 Root 授权" else "未获得 Root 授权（可在 Magisk 里手动允许）",
                            Toast.LENGTH_LONG,
                        ).show()
                        onRecheck()
                    }
                },
            )
            GuideCard(
                icon = Icons.Filled.Layers,
                title = "目标应用授权",
                detail = "向 LSPosed 申请对「设置 → 目标应用管理」中勾选的运动 App 生效。",
                status = statusOf(checks, EnvironmentChecker.ID_SCOPE),
                statusText = statusText(checks, EnvironmentChecker.ID_SCOPE),
                actionText = "申请加入",
                onAction = {
                    val targets = com.ghostrun.app.xposed.ScopeTargets.effective(
                        com.ghostrun.app.data.SettingsStore(context),
                    )
                    if (targets.isEmpty()) {
                        android.widget.Toast.makeText(
                            context,
                            "未选择目标应用，请先在 设置 → 目标应用管理 里勾选",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        com.ghostrun.app.xposed.XposedManager.requestScope(targets.toList()) { ok, message ->
                            // 回调来自 LSPosed 的 binder 线程，Toast 与重检都要回主线程
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                Toast.makeText(
                                    context,
                                    if (ok) "作用域已授权，目标应用重启后生效" else (message ?: "申请失败"),
                                    Toast.LENGTH_LONG,
                                ).show()
                                onRecheck()
                            }
                        }
                    }
                },
            )
            GuideCard(
                icon = Icons.Filled.RestartAlt,
                title = "功能即时生效（热重载）",
                detail = "更新 GhostRun 后点击此项，无需重启运动 App 即可刷新模块功能（需框架支持）。",
                status = null,
                statusText = "API 102",
                actionText = "立即重载",
                onAction = {
                    com.ghostrun.app.xposed.XposedManager.hotReloadRunningTargets { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                },
            )
        }
    }
}

/** 分组容器：标题 + 一张 Miuix Card，组内用库内 HorizontalDivider 分隔。 */
@Composable
private fun GuideSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

/** 单条引导：图标标题说明 + 状态（图标前置）+ Miuix 主色按钮。 */
@Composable
private fun GuideCard(
    icon: ImageVector,
    title: String,
    detail: String,
    status: EnvStatus?,
    statusText: String,
    actionText: String,
    optional: Boolean = false,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = detail,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 12.sp,
                )
            }
        }
        HorizontalDivider(color = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.08f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (status != null) {
                    // 可选项目用中性灰提示图标：橙色警告只留给真正需要处理的必选项。
                    Icon(
                        imageVector = if (optional && status != EnvStatus.OK) {
                            Icons.Filled.Info
                        } else {
                            miuixStatusGlyph(status)
                        },
                        contentDescription = null,
                        tint = if (optional && status != EnvStatus.OK) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else {
                            miuixStatusAccent(status)
                        },
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = if (optional) "可选 · " + statusText else statusText,
                    color = if (optional && status != EnvStatus.OK) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    } else {
                        status?.let { miuixStatusAccent(it) }
                            ?: MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    fontSize = 13.sp,
                )
            }
            MiuixOs4Button(
                text = actionText,
                onClick = onAction,
                role = if (optional) {
                    top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Normal
                } else {
                    top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary
                },
            )
        }
    }
}

private fun statusText(checks: List<EnvCheck>, id: String): String =
    checks.firstOrNull { it.id == id }?.value ?: "未知"

private fun statusOf(checks: List<EnvCheck>, id: String): EnvStatus =
    checks.firstOrNull { it.id == id }?.status ?: EnvStatus.PENDING

private fun summaryStatus(checks: List<EnvCheck>): EnvStatus = when {
    // 环境检测还没回来时列表是空的：空列表不能让 any{} 落进 else，否则冷启动第一帧
    // 会直接绿卡报「已就绪」，哪怕定位与模拟权限全缺（MD3E / COUI 侧都有这一条）。
    checks.isEmpty() -> EnvStatus.PENDING
    checks.any { it.status == EnvStatus.ERROR } -> EnvStatus.ERROR
    checks.any { it.status == EnvStatus.PENDING || it.status == EnvStatus.WARN } -> EnvStatus.PENDING
    else -> EnvStatus.OK
}
