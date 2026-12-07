package com.ghostrun.app.ui.oobe

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.ui.graphics.vector.ImageVector
import com.ghostrun.app.home.EnvStatus

/**
 * 首次启动引导（OOBE）的步骤与内容模型（issue #30）。
 *
 * 这里是整套引导的**唯一真源**：页面顺序、文案、是否必需、主/次操作都由 [OobeSteps.all] 决定，
 * Miuix 与 MD3E 两套 UI 只负责渲染，不在各自文件里另写一份步骤表。
 * 新增/调整步骤只改这一处，两套主题自动同步。
 */
enum class OobeStepId {
    WELCOME,
    ROOT,
    LSPOSED,
    MOCK_LOCATION,
    LOCATION,
    FOREGROUND,
    ACTIVITY_RECOGNITION,
    WRITE_SECURE,
    LEAK_NOTICE,
    FINISH,
}

/** 步骤上可执行的动作；由 [OobeScreen] 统一分派，两套 UI 只拿标签。 */
enum class OobeActionKind {
    NONE,
    REQUEST_ROOT,
    REQUEST_SCOPE,
    OPEN_LSPOSED,
    OPEN_DEV_OPTIONS,
    REQUEST_LOCATION,
    REQUEST_NOTIFICATIONS,
    REQUEST_ACTIVITY,
    COPY_ADB,
    GRANT_VIA_ROOT,
    FINISH,
}

/**
 * 一步引导。
 *
 * @param required 是否为「基础模拟定位」的必需项；只在完成页汇总与文案上体现，
 *   **不阻止**用户继续（issue #30 待确认 2：允许跳过）。
 * @param checkTitle 非空表示这一步由环境检查驱动，页面会显示状态卡；
 *   null 表示纯说明页（欢迎 / 定位残留告知）。
 * @param bullets 「为什么需要 / 怎么做」的要点，最多 3 条，别写成段落。
 */
data class OobeStep(
    val id: OobeStepId,
    val title: String,
    val subtitle: String,
    val required: Boolean = false,
    val checkTitle: String? = null,
    val bullets: List<String> = emptyList(),
    val icon: ImageVector = Icons.AutoMirrored.Filled.DirectionsRun,
    val primaryLabel: String? = null,
    val primaryAction: OobeActionKind = OobeActionKind.NONE,
    val secondaryLabel: String? = null,
    val secondaryAction: OobeActionKind = OobeActionKind.NONE,
    val nextLabel: String? = null,
)

/** 单个检查项的结果（三态 + 一句可操作的原因）。 */
data class OobeCheck(
    val status: EnvStatus,
    val value: String,
    val detail: String,
)

object OobeSteps {

    val all: List<OobeStep> = listOf(
        OobeStep(
            id = OobeStepId.WELCOME,
            title = "欢迎使用 GhostRun",
            subtitle = "GhostRun 用模拟定位驱动虚拟路线，把跑步轨迹「跑」进系统里。" +
                "接下来会按顺序带你完成首次配置，绝大多数步骤都能跳过。",
            bullets = listOf(
                "基础模拟定位只需要「定位权限 + 模拟位置权限」两项",
                "Root / LSPosed / 步频权限属于增强能力，不授权也能用基础功能",
                "所有授权都在系统里完成，GhostRun 不上传任何数据",
            ),
            icon = Icons.AutoMirrored.Filled.DirectionsRun,
            nextLabel = "开始配置",
        ),
        OobeStep(
            id = OobeStepId.ROOT,
            title = "Root 授权",
            subtitle = "KernelSU / Magisk 用户可以把 root 权限授予 GhostRun，" +
                "用于免重启的底层注入、特权系统操作，以及自动补齐步频所需的系统权限。",
            checkTitle = "root 状态",
            bullets = listOf(
                "没有 root 不影响基础模拟定位，只影响增强能力",
                "授权弹窗由 KernelSU / Magisk 弹出，点「允许」即可",
            ),
            icon = Icons.Filled.Security,
            primaryLabel = "申请授权",
            primaryAction = OobeActionKind.REQUEST_ROOT,
        ),
        OobeStep(
            id = OobeStepId.LSPOSED,
            title = "LSPosed 模块与作用域",
            subtitle = "把 GhostRun 模块在 LSPosed 中启用，并把目标运动 App 加入作用域，" +
                "步频、传感器与心率注入才能生效。",
            checkTitle = "LSPosed 与作用域",
            bullets = listOf(
                "需要设备已安装并激活 LSPosed 框架",
                "模块勾选后如果状态仍未变化，重启手机或重启目标 App 再回来检查",
                "作用域申请会在通知栏弹出，点「同意」即可加入",
            ),
            icon = Icons.Filled.Layers,
            primaryLabel = "申请作用域",
            primaryAction = OobeActionKind.REQUEST_SCOPE,
            secondaryLabel = "打开 LSPosed 管理器",
            secondaryAction = OobeActionKind.OPEN_LSPOSED,
        ),
        OobeStep(
            id = OobeStepId.MOCK_LOCATION,
            title = "模拟位置权限",
            subtitle = "Android 要求用户亲手在开发者选项里选中「模拟位置应用」，" +
                "这一步只能由你完成，任何 App 都无法自动设置。",
            required = true,
            checkTitle = "模拟位置",
            bullets = listOf(
                "打开开发者选项 → 找到「选择模拟位置信息应用」→ 选中 GhostRun",
                "如果找不到该项，先在「关于手机」里连点版本号开启开发者选项",
            ),
            icon = Icons.Filled.EditLocationAlt,
            primaryLabel = "打开开发者选项",
            primaryAction = OobeActionKind.OPEN_DEV_OPTIONS,
        ),
        OobeStep(
            id = OobeStepId.LOCATION,
            title = "定位权限",
            subtitle = "用于地图定位、路线绘制与录制真实轨迹。请选择「使用应用时允许」并开启精确位置。",
            required = true,
            checkTitle = "ACCESS_FINE_LOCATION",
            bullets = listOf(
                "选择「模糊位置」会导致轨迹偏移，路线无法对齐",
                "授予后返回本页会自动重新检测，无需手动刷新",
            ),
            icon = Icons.Filled.LocationOn,
            primaryLabel = "授予定位权限",
            primaryAction = OobeActionKind.REQUEST_LOCATION,
        ),
        OobeStep(
            id = OobeStepId.FOREGROUND,
            title = "前台服务与通知",
            subtitle = "模拟运行时 GhostRun 需要常驻前台服务持续注入位置；" +
                "通知权限只影响状态通知是否可见，不授予也能正常模拟。",
            // 通知权限是非必要权限：不把它算成「必需」，也不把未授予标成错误。
            required = false,
            checkTitle = "通知权限",
            bullets = listOf(
                "前台服务类型已在 Manifest 声明为 location，无需额外授权",
                "通知权限只用于显示「正在模拟」状态，不会推送其他内容",
            ),
            icon = Icons.Filled.NotificationsActive,
            primaryLabel = "授予通知权限",
            primaryAction = OobeActionKind.REQUEST_NOTIFICATIONS,
        ),
        OobeStep(
            id = OobeStepId.ACTIVITY_RECOGNITION,
            title = "身体活动权限",
            subtitle = "「真实跑步联动」要读取系统步数传感器来驱动虚拟路线，" +
                "需要「身体活动」权限；不用联动模式可以跳过。",
            checkTitle = "ACTIVITY_RECOGNITION",
            bullets = listOf(
                "未授权时联动模式会回退为固定配速",
                "只读取步数与活动状态，不读取其他健康数据",
            ),
            icon = Icons.AutoMirrored.Filled.DirectionsWalk,
            primaryLabel = "授予权限",
            primaryAction = OobeActionKind.REQUEST_ACTIVITY,
        ),
        OobeStep(
            id = OobeStepId.WRITE_SECURE,
            title = "步频发布权限",
            subtitle = "向目标 App 发布步频状态需要 WRITE_SECURE_SETTINGS。" +
                "没有它，跨进程步频通道会退化为只读传感器，部分场景步频不准。",
            checkTitle = "WRITE_SECURE_SETTINGS",
            bullets = listOf(
                "推荐：用一次 adb 命令授予，重启不失效",
                "已获得 root 时也可以直接点下方按钮自动授权",
            ),
            icon = Icons.Filled.Tune,
            primaryLabel = "复制 adb 命令",
            primaryAction = OobeActionKind.COPY_ADB,
            secondaryLabel = "用 Root 授权",
            secondaryAction = OobeActionKind.GRANT_VIA_ROOT,
        ),
        OobeStep(
            id = OobeStepId.LEAK_NOTICE,
            title = "关于定位残留",
            subtitle = "如果 GhostRun 被从最近任务划掉或被系统强杀，系统里的模拟定位可能短暂残留，" +
                "表现为其它 App 定位失败。",
            checkTitle = "残留清理",
            bullets = listOf(
                "重新打开 GhostRun 会自动清除上次残留，不需要手动处理（#26）",
                "正常点「停止模拟」会立即注销 provider，不会残留",
                "只有 force-stop 这种 SIGKILL 场景只能靠下次启动兜底",
            ),
            icon = Icons.Filled.WarningAmber,
        ),
        OobeStep(
            id = OobeStepId.FINISH,
            title = "配置完成",
            subtitle = "下面是当前运行环境的检查结果。之后可以随时在「设置 → 首次启动引导」重新跑一遍。",
            icon = Icons.Filled.CheckCircle,
            nextLabel = "进入 GhostRun",
        ),
    )

    fun indexOf(id: OobeStepId): Int = all.indexOfFirst { it.id == id }
}
