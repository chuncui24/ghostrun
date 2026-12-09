package com.ghostrun.app.ui.coui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.ScrollState
import com.ghostrun.app.BuildConfig
import com.ghostrun.app.home.EnvCheck
import com.ghostrun.app.home.EnvStatus
import com.ghostrun.app.ui.scope.rememberScopeProcessActions
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/**
 * COUI 首页：LargeTopAppBar 的「GhostRun」大标题 + 状态结论卡 + 自检分组。
 *
 * 版式全部交给 COUI-Kit：`Scaffold` 负责顶栏采样与安全区，`Group` / `Item` 负责卡片与行，
 * 页面自己不再算圆角、内边距和按压反馈。
 */
@Composable
internal fun CouiHomeScreen(
    checks: List<EnvCheck>,
    onRecheck: () -> Unit,
    onOpenPermissionGuide: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
) {
    val requiredChecks = checks.filter { !it.optional }
    val summary = when {
        requiredChecks.isEmpty() -> EnvStatus.PENDING
        requiredChecks.any { it.status == EnvStatus.ERROR } -> EnvStatus.ERROR
        requiredChecks.any { it.status == EnvStatus.WARN || it.status == EnvStatus.PENDING } -> EnvStatus.WARN
        else -> EnvStatus.OK
    }
    val statusColor = when (summary) {
        EnvStatus.OK -> CouiStatus.success
        EnvStatus.ERROR -> CouiStatus.error
        else -> CouiStatus.warning
    }
    val heroTitle = when (summary) {
        EnvStatus.OK -> "已就绪"
        EnvStatus.ERROR -> "需处理"
        else -> "待完善"
    }
    val heroDesc = when (summary) {
        EnvStatus.OK -> "权限、框架与定位能力都已就位，可以直接开始模拟。"
        EnvStatus.ERROR -> "存在阻塞项，未处理前无法正常模拟。请先完成权限引导。"
        else -> "基础能力可用，但仍有部分项未配置，建议补全后再模拟。"
    }
    val okCount = requiredChecks.count { it.status == EnvStatus.OK }

    CouiPageScaffold(
        title = "GhostRun",
        large = true,
        actions = {
            CouiTopBarAction(Icons.Filled.Refresh, "重新检测", onRecheck)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .couiVerticalScroll(scrollState)
                .padding(bottom = 112.dp),
        ) {
            Group(footer = "GhostRun ${BuildConfig.VERSION_NAME} · $okCount / ${requiredChecks.size} 项通过") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CouiPageDefaults.rowPadding, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Icon(
                            imageVector = when (summary) {
                                EnvStatus.OK -> Icons.Filled.CheckCircle
                                EnvStatus.ERROR -> Icons.Filled.Error
                                else -> Icons.Filled.Warning
                            },
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        CouiText(
                            text = heroTitle,
                            kind = CouiTextKind.SheetTitle,
                            color = CouiTheme.colorScheme.onSurface,
                        )
                    }
                    CouiText(
                        text = heroDesc,
                        kind = CouiTextKind.ItemSummary,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            CouiPrimaryButton(
                text = "权限引导",
                onClick = onOpenPermissionGuide,
                modifier = Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.horizontalMargin),
            )

            Group(title = "自检结果") {
                if (requiredChecks.isEmpty()) {
                    Item(title = { CouiText(text = "正在检测…", kind = CouiTextKind.ItemTitle) })
                } else {
                    requiredChecks.forEachIndexed { index, check ->
                        if (index > 0) Divider()
                        Item(
                            title = { CouiText(text = check.label, kind = CouiTextKind.ItemTitle) },
                            summary = { CouiText(text = check.value, kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
                            trailing = {
                                CouiItemValue(
                                    text = when (check.status) {
                                        EnvStatus.OK -> "通过"
                                        EnvStatus.ERROR -> "异常"
                                        EnvStatus.WARN -> "建议处理"
                                        EnvStatus.PENDING -> "待检测"
                                    },
                                    color = check.status.couiColor,
                                )
                            },
                        )
                    }
                }
            }

            ScopeProcessGroup()

            Group {
                Item(
                    icon = {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = CouiTheme.colorScheme.accent,
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                        )
                    },
                    title = { CouiText(text = "权限与环境", kind = CouiTextKind.ItemTitle) },
                    summary = { CouiText(text = "按顺序完成定位、模拟位置与框架授权", kind = CouiTextKind.ItemSummary, color = CouiTheme.colorScheme.onSurfaceVariant) },
                    trailing = { CouiChevron() },
                    onClick = onOpenPermissionGuide,
                )
            }

            CouiText(
                text = "GhostRun 需要定位、悬浮窗与 LSPosed 框架才能完成位置模拟；本页只做环境结论与入口，诊断细节在设置页。",
                kind = CouiTextKind.GroupFooter,
                color = CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
            )
        }
    }
}

/** 状态 → 颜色。 */
internal val EnvStatus.couiColor: androidx.compose.ui.graphics.Color
    get() = when (this) {
        EnvStatus.OK -> CouiStatus.success
        EnvStatus.ERROR -> CouiStatus.error
        EnvStatus.WARN, EnvStatus.PENDING -> CouiStatus.warning
    }

/**
 * 作用域进程（issue #33）：与 Miuix / MD3E 首页同文案、同动作。
 * 停止用于模拟退出后切断目标进程，启动用于模拟运行中拉起主目标。
 */
@Composable
private fun ScopeProcessGroup() {
    val actions = rememberScopeProcessActions()
    val primary = actions.primary
    Group(title = "作用域进程") {
        Item(
            title = { CouiText(text = "强制停止作用域应用", kind = CouiTextKind.ItemTitle) },
            summary = {
                CouiText(
                    text = if (actions.targetCount == 0) {
                        "作用域为空，先在 设置 → 注入作用域 勾选目标"
                    } else {
                        "结束 ${actions.targetCount} 个目标的全部进程（需 root）"
                    },
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailing = {
                CouiTextButton(
                    text = if (actions.busy) "处理中" else "停止",
                    onClick = actions.forceStopAll,
                    enabled = !actions.busy && actions.targetCount > 0,
                    danger = true,
                )
            },
        )
        Divider()
        Item(
            title = { CouiText(text = "启动作用域应用", kind = CouiTextKind.ItemTitle) },
            summary = {
                CouiText(
                    text = primary?.let { "打开「${it.label}」；模拟运行中才会读到模拟位置" }
                        ?: "作用域里没有可启动的目标",
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailing = {
                CouiTextButton(
                    text = if (actions.busy) "处理中" else "启动",
                    onClick = actions.launchPrimary,
                    enabled = !actions.busy && primary != null,
                )
            },
        )
    }
}
