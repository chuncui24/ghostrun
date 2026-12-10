package com.ghostrun.app.ui.common

/**
 * 法律文档的内容块。
 *
 * 只保留三种最基础的排版语义（标题 / 段落 / 项目符号），三套主题各自决定字号、
 * 行高、间距与配色；内容本身不携带任何主题信息。
 */
sealed interface LegalBlock {
    data class Heading(val text: String) : LegalBlock
    data class Paragraph(val text: String) : LegalBlock
    data class Bullets(val items: List<String>) : LegalBlock
}

/**
 * 「关于」页里的一份法律文档。
 *
 * [id] 同时是路由 / 设置阶段映射的稳定键，[title] 直接用作二级页标题。
 */
data class LegalDocument(
    val id: String,
    val title: String,
    val summary: String,
    val updated: String,
    val blocks: List<LegalBlock>,
)

/**
 * GhostRun 的四份法律文档：用户协议、免责声明、隐私政策、开源代码声明。
 *
 * **文案唯一真源**放在这里，三套主题只负责排版（Miuix 玻璃顶栏、MD3E M3eSubPage、
 * COUI CouiSettingsSubPage），改文案不需要动任何主题代码。
 *
 * 内容口径以项目现状为准：
 * - 本地优先、无账号、无统计上报（见 README「纯本地」与 AndroidManifest 权限注释）；
 * - GPL-3.0，重写自 Acooldog/fuckschoolrun（fork 自 ZCShou/GoGoGo）；
 * - 运行依赖 Root + LSPosed，仅供合法合规的学习研究与调试。
 */
object GhostRunLegal {
    const val UPDATED = "2026-12-10"
    const val ISSUES_URL = "https://github.com/chuncui24/ghostrun/issues"
    const val REPO_URL = "https://github.com/chuncui24/ghostrun"

    val terms = LegalDocument(
        id = "terms",
        title = "用户协议",
        summary = "使用本软件前请阅读",
        updated = UPDATED,
        blocks = listOf(
            h("一、协议范围"),
            p(
                "本协议是你与 GhostRun 开发者（以下称“我们”）之间关于使用 GhostRun 客户端" +
                    "（Android 应用以及 Windows / Linux 桌面编辑器，以下合称“本软件”）的约定。" +
                    "安装、启动或以任何方式使用本软件，即表示你已阅读并同意本协议；如不同意，请停止使用并卸载。",
            ),
            h("二、软件说明"),
            p(
                "本软件是一款在本地运行的路线编排与运行环境辅助工具：桌面编辑器用于绘制、管理路线，" +
                    "Android 端通过模拟定位与 LSPosed 注入，把按秒生成的位置、步频与心率数据提供给" +
                    "由你自行选择的目标应用。本软件不提供账号体系、云端代跑或任何在线服务。",
            ),
            h("三、使用前提"),
            p(
                "使用本软件需要你自备兼容的 Android 设备，并自行开启开发者选项、授予模拟位置权限；" +
                    "完整的注入能力还需要解锁、Root 与 LSPosed 环境。上述操作可能影响设备保修、系统稳定性" +
                    "与数据安全，应由你自行判断并承担相应后果。",
            ),
            h("四、合法使用"),
            p(
                "本软件仅供合法合规的开发、调试、学习与研究使用。你不得将其用于考试、比赛、体测等" +
                    "需要真实运动数据的场景，不得用于作弊、代跑代练、伪造记录、绕过平台规则、牟利或" +
                    "其他违法违规用途。",
            ),
            h("五、开源许可"),
            p(
                "本软件以 GNU General Public License v3.0（GPL-3.0）发布，完整源码见 GitHub 仓库。" +
                    "你可以依照 GPL-3.0 运行、研究、修改与再分发本软件；再分发时须保留许可证与版权声明，" +
                    "并按 GPL-3.0 提供对应源码。",
            ),
            h("六、知识产权"),
            p(
                "GhostRun 的名称、图标与界面设计归开发者所有；第三方组件、字体与地图服务的权利归" +
                    "各自权利人，具体见《开源代码声明》。GPL-3.0 授予的许可不包含商标授权。",
            ),
            h("七、免责与责任限制"),
            p(
                "本软件按“现状”提供，不对可用性、准确性、兼容性或模拟结果被第三方接受作出任何保证。" +
                    "因使用或无法使用本软件导致的账号处罚、成绩作废、数据丢失、设备损坏或其他损失，" +
                    "由你自行承担；在法律允许的范围内，我们不承担间接、附带或惩罚性赔偿责任。",
            ),
            h("八、协议变更与终止"),
            p(
                "我们可能随版本更新调整本协议，更新后的文本会在应用内展示，继续使用即视为接受。" +
                    "不同意变更时，你可以停止使用并卸载本软件。你违反本协议或法律法规时，" +
                    "我们可停止提供支持与更新。",
            ),
            h("九、适用法律与争议解决"),
            p(
                "本协议适用中华人民共和国法律。因本协议产生的争议，双方应先友好协商；" +
                    "协商不成的，提交开发者所在地有管辖权的人民法院解决。",
            ),
            h("十、联系我们"),
            p("如对本协议有疑问，可通过 GitHub Issues 联系我们：$ISSUES_URL"),
        ),
    )

    val disclaimer = LegalDocument(
        id = "disclaimer",
        title = "免责声明",
        summary = "使用风险与责任边界",
        updated = UPDATED,
        blocks = listOf(
            h("一、非官方声明"),
            p(
                "GhostRun 是独立的第三方开源项目，与任何校园跑平台、运动健康平台、手机厂商或学校" +
                    "均无隶属、合作或授权关系，也未获得上述机构的背书或认可。",
            ),
            h("二、用途限定"),
            p(
                "本软件仅用于合法的技术学习、开发调试与功能研究，不构成对任何平台规则、赛事规程" +
                    "或法律法规的规避建议。",
            ),
            h("三、数据真实性"),
            p(
                "模拟的位置、步频、心率与轨迹均为算法合成数据，不代表你的真实运动情况，" +
                    "不得用于医疗诊断、健康评估、保险理赔、赛事成绩等依赖真实数据的场景。",
            ),
            h("四、平台与账号风险"),
            p(
                "使用本软件可能违反目标应用的服务条款，导致运动记录无效、账号被警告或封禁、" +
                    "活动资格被取消等后果。是否使用、如何使用由你自行决定，相关风险与后果由你承担。",
            ),
            h("五、设备与环境风险"),
            p(
                "Root、解锁 Bootloader、LSPosed 注入等操作可能影响设备稳定性、系统升级、保修与" +
                    "安全策略，也可能导致数据丢失。请在操作前自行备份，并确认了解相关风险。",
            ),
            h("六、无担保"),
            p(
                "本软件不保证在所有机型、系统版本、目标应用版本上可用，也不保证运行不中断、无错误。" +
                    "因系统升级、目标应用更新导致的功能失效，我们不承担恢复义务。",
            ),
            h("七、责任限制"),
            p(
                "在法律允许的最大范围内，开发者不对因使用或无法使用本软件造成的任何直接、间接、" +
                    "附带或后果性损失承担责任。",
            ),
            h("八、第三方内容"),
            p(
                "本软件内使用的高德地图服务、MiSans 字体及其他第三方组件由其提供方负责，" +
                    "相关使用受各自服务条款与许可协议约束。",
            ),
        ),
    )

    val privacy = LegalDocument(
        id = "privacy",
        title = "隐私政策",
        summary = "本地数据、权限与网络说明",
        updated = UPDATED,
        blocks = listOf(
            h("一、概述"),
            p(
                "GhostRun 采用本地优先设计：不需要注册账号，不会把你的运动数据上传到开发者服务器，" +
                    "也不集成广告、统计分析或崩溃上报服务。",
            ),
            h("二、本机保存的数据"),
            p(
                "以下数据仅保存在你的设备上（应用私有目录与 DataStore）：路线与轨迹（坐标点、名称、配置）；" +
                    "设置项（配速、心率、GNSS 噪声、外观等）；运行日志与模拟状态（用于排查问题）；" +
                    "你主动导出的备份文件（写入你选择的位置）。卸载应用会删除应用私有目录内的数据，" +
                    "已导出的备份文件需你自行删除。",
            ),
            h("三、权限与用途"),
            b(
                "位置（精确 / 粗略）：模拟定位、录制真实轨迹。",
                "身体活动 / 计步：在联动模式下读取步数传感器。",
                "通知：前台服务提示与实况通知。",
                "前台服务（位置类型）：保证模拟在后台持续运行。",
                "网络与网络 / WiFi 状态：加载高德地图与地点搜索；反检测功能读取 WiFi 开关状态。",
                "模拟位置：在开发者选项中授权后写入模拟坐标。",
                "WRITE_SECURE_SETTINGS：通过 adb 主动授权后，写入本应用自己的跨进程状态串，供 LSPosed 模块读取。",
                "后台进程结束：没有 Root 时用于停止作用域应用的后台进程。",
                "包可见性（queries）：仅查询预设目标应用与系统设置入口，不申请全量应用列表权限。",
            ),
            h("四、网络访问与第三方服务"),
            p(
                "应用内的网络请求仅用于高德地图 JS API 的地图瓦片与地点搜索；这些请求由高德 SDK 发出，" +
                    "可能携带网络状态、设备标识等信息，适用高德开放平台的隐私政策。我们不接收、不存储这些请求内容。",
            ),
            h("五、数据共享与转让"),
            p(
                "我们不会出售、出租或以其他方式向第三方提供你的数据。仅在以下情形可能涉及数据流出：" +
                    "你主动导出或分享备份文件；你主动在 GitHub Issues 中提交日志或截图；" +
                    "法律法规要求或司法机关依法调取。",
            ),
            h("六、你的权利"),
            p(
                "你可以随时在应用内修改或删除路线、清理数据，或直接卸载应用；也可以在系统设置中撤回权限。" +
                    "撤回定位、计步等权限后，相关功能将不可用。",
            ),
            h("七、未成年人"),
            p(
                "本软件面向具备相应技术能力的用户，不面向 14 周岁以下儿童。" +
                    "若你未满 14 周岁，请在监护人陪同下阅读本政策并决定是否使用。",
            ),
            h("八、数据安全"),
            p(
                "本地数据受 Android 应用沙箱保护，但任何存储方式都无法保证绝对安全。" +
                    "请自行保护设备解锁凭证与导出的备份文件。",
            ),
            h("九、政策更新"),
            p(
                "本政策可能随功能变化更新，更新后的文本会在应用内展示。" +
                    "若涉及重大变更，我们会在应用内或仓库公告中提示。",
            ),
            h("十、联系我们"),
            p("如对本政策有疑问或希望行使相关权利，可通过 GitHub Issues 联系我们：$ISSUES_URL"),
        ),
    )

    val openSource = LegalDocument(
        id = "opensource",
        title = "开源代码声明",
        summary = "GPL-3.0 与第三方组件许可",
        updated = UPDATED,
        blocks = listOf(
            h("一、许可类型"),
            p(
                "GhostRun 以 GNU General Public License v3.0（GPL-3.0）发布。" +
                    "许可证全文见仓库根目录的 LICENSE 文件，或访问 https://www.gnu.org/licenses/gpl-3.0.html 。",
            ),
            h("二、源码获取"),
            p(
                "完整源码托管在 GitHub：$REPO_URL 。每个发行版对应该 tag 的源码；" +
                    "通过其他渠道获得本软件时，你可以向分发者索取对应源码。",
            ),
            h("三、来源与致谢"),
            p(
                "GhostRun 重写自 Acooldog/fuckschoolrun，后者 fork 自 ZCShou/GoGoGo，均以 GPL-3.0 发布。" +
                    "我们保留原项目的版权声明，并在 README 中致谢。",
            ),
            h("四、你享有的自由"),
            p(
                "在遵守 GPL-3.0 的前提下，你可以自由运行、研究、修改与再分发本软件。" +
                    "再分发本软件或其衍生作品时，须继续以 GPL-3.0 授权、保留版权与许可声明，并提供完整对应源码。",
            ),
            h("五、无担保"),
            p(
                "依 GPL-3.0 第 15–17 条，本软件不提供任何明示或默示担保；" +
                    "因使用本软件产生的风险由使用者承担。",
            ),
            h("六、第三方组件"),
            b(
                "Miuix（Apache-2.0）：HyperOS 风格 Compose 组件。",
                "COUI-Kit（MPL-2.0）：ColorOS 17 风格 Compose 组件。",
                "AndroidX / Jetpack Compose（Apache-2.0）。",
                "Kotlin / kotlinx.coroutines（Apache-2.0）。",
                "JetBrains Compose Multiplatform（Apache-2.0）。",
                "material-color-utilities（Apache-2.0）。",
                "libxposed API / service（Apache-2.0）。",
                "LSPosed（GPL-3.0）：运行环境注入框架。",
                "高德地图 JS API / SDK：高德开放平台服务条款。",
                "MiSans 字体：小米 MiSans 字体知识产权许可协议（免费商用）。",
            ),
            h("七、商标"),
            p(
                "GhostRun 的名称、图标与品牌标识不在 GPL-3.0 的授权范围内。" +
                    "分发修改版时请更换名称与图标，避免与他人混淆或暗示官方认可。",
            ),
            h("八、相关链接"),
            p(
                "GPL-3.0：https://www.gnu.org/licenses/gpl-3.0.html ；" +
                    "COUI-Kit：https://github.com/ItosEO/COUI-Kit ；" +
                    "LSPosed：https://github.com/LSPosed/LSPosed ；" +
                    "MiSans 许可：https://hyperos.mi.com/font-download/",
            ),
        ),
    )

    /** 「关于」页按这个顺序展示，也是各主题设置阶段 12–15 的映射顺序。 */
    val documents: List<LegalDocument> = listOf(terms, disclaimer, privacy, openSource)

    fun byId(id: String): LegalDocument? = documents.firstOrNull { it.id == id }
}

private fun h(text: String): LegalBlock = LegalBlock.Heading(text)

private fun p(text: String): LegalBlock = LegalBlock.Paragraph(text)

private fun b(vararg items: String): LegalBlock = LegalBlock.Bullets(items.toList())
