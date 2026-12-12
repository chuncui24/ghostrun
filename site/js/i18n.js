/**
 * Bilingual (Simplified Chinese / English) dictionary for GhostRun official website.
 */

export const TRANSLATIONS = Object.freeze({
  zh: {
    pageTitle: 'GhostRun — 可编排的 Android 路线模拟工具 · 跨平台桌面路线编辑器',
    skipLink: '跳到正文',
    navAria: '主导航',
    menuOpen: '菜单',
    navFeatures: '核心能力',
    navLab: '仿真实验室',
    navArch: '双端协作',
    navDownload: '下载与获取',
    navQuickstart: '五步上手',
    navFaq: '常见问题',
    langToggleAria: '切换语言为英文',
    themeToDark: '切换到深色模式',
    themeToLight: '切换到浅色模式',
    githubLabel: 'GitHub',

    heroBadge: '开源免费 · GPL-3.0 · Android 12+ & Windows / Linux',
    heroTitle: '把跑步，变成一段可编排的轨迹',
    heroSubtitle:
      '在高德底图上画好路线或导入 GPX / TCX，通过局域网 6 位 PIN 一键同步到手机，按真实生理节律输出模拟定位、步频、心率与卫星信号。',
    heroCtaPrimary: '下载最新版本',
    heroCtaGithub: 'GitHub 源码',
    heroCtaQuickstart: '五步上手',
    heroDisclaimer: '仅供合法合规的开发、调试、学习与研究使用，请勿用于作弊或违法违规用途。',

    stageIslandText: 'GhostRun 运行中 · WGS-84 ↔ GCJ-02',
    stagePauseMotion: '暂停动画',
    stageResumeMotion: '恢复动画',
    stageMetricPace: '实时配速',
    stageMetricCadence: '步频注入',
    stageMetricHr: '生理心率',
    stageMetricGnss: 'GNSS 卫星',

    featuresEyebrow: '核心能力',
    featuresTitle: '从坐标纠偏到生理动力学，每一层都经得起推敲',
    featuresDesc: 'core / editor / app 三模块协作，不依赖假传感器，不写死兜底坐标，默认数据纯本地存储。',

    feat1Title: '步频第一性变量 & 真实跑步联动',
    feat1Body:
      '严格遵循速度 = 步频 / 60 × 步幅，通过 LSPosed 模块以 40 Hz 向已授权目标应用分发合成步数与加速度；支持真实跑步联动，按实际步频推进虚拟路线。',
    feat2Title: '四阶段生理心率动力学模型',
    feat2Body:
      '针对 Health Connect 的心率拦截采用「静息 → 起步爬升 → 稳态与心血管漂移 → 跑后恢复」曲线模型，叠加呼吸性窦性心律不齐与高斯微扰，告别死板直线。',
    feat3Title: 'GNSS 卫星、罗盘与反闪回保活',
    feat3Body:
      '仿真卫星数量与横向/海拔微幅抖动，同步 NMEA 与行进朝向；前台保活加异常恢复不断线，无有效路线时拒绝注入，彻底杜绝默认坐标跳回。',
    feat4Title: '高德地图编辑器 & GPX / TCX',
    feat4Body:
      '浏览器高德底图支持拖点画线、途经点编辑、一键闭环与圆角平滑，自动完成 WGS-84（存储/注入）与 GCJ-02（展示）双坐标系转换。',
    feat5Title: '局域网 6 位 PIN 双向同步',
    feat5Body:
      '电脑端与手机端通过 6 位 PIN 码一次配对长期复用，局域网内一键推送或拉取路线；除加载地图与地点搜索外不联网，无需注册账号。',
    feat6Title: 'HyperOS 4 深度适配 & 三套皮肤',
    feat6Body:
      '支持小米实况通知与超级岛二选一、最近任务隐身即时生效，以及 Miuix、MD3E（含动态配色与 AMOLED）、COUI 三套原生界面风格。',

    labEyebrow: '交互实验室',
    labTitle: '亲手调节参数，实时观察生理曲线与三套原生皮肤',
    labDesc: '左侧曲线直接复刻 core/sim/HeartRateModel.kt 真实动力学参数；右侧展示三套可切换原生主题。',

    simTitle: '生理心率 & 配速仿真器',
    simCadenceLabel: '基准步频',
    simStrideLabel: '步幅',
    simProfileLabel: '体质预设',
    simProfileStandard: '一般体质 (STANDARD)',
    simProfileLow: '体质较弱 (LOW_FITNESS)',
    simJitterLabel: '启用 RSA 呼吸波动与生理微扰',
    simKpiSpeed: '计算速度',
    simKpiPace: '目标配速',
    simKpiSteady: '稳态心率',
    simKpiDrift: '漂移增量',
    simKpiRecovery: '恢复终点',
    simChartCaption: '15 分钟完整仿真（1 分钟静息 → 11 分钟跑步 → 3 分钟恢复），鼠标悬停或点击曲线可查看任意时刻数值。',

    skinTitle: '三套内置原生皮肤预览',
    skinMiuix: 'Miuix · HyperOS 4',
    skinMd3e: 'MD3E · Material 3',
    skinCoui: 'COUI · ColorOS 17',
    skinAmoledLabel: 'AMOLED 纯黑背景',
    skinPreviewCaption: '基于仓库真实设计 Token 渲染的交互预览（可在设置 → 外观中随时切换）。',
    skinMockTitle: '校园环线 · 闭环模拟',
    skinMockStatus: '模拟运行中 · 14 颗卫星',
    skinMockIsland: '超级岛实时进度 · 第 1/2 圈',
    skinMockBtn: '暂停模拟',

    archEyebrow: '双端协作',
    archTitle: '桌面画线，手机模拟，局域网无缝衔接',
    archDesc: '电脑端负责高德底图编排与路线库管理，Android 端通过前台服务与 LSPosed 作用域向目标应用精准输出。',
    archCaption: 'GhostRun 双端协作架构：PC 高德地图编辑器通过局域网 6 位 PIN 同步或 GPX/TCX 传给 Android 端，再经模拟服务与 LSPosed 模块输出。',

    dlEyebrow: '下载与获取',
    dlTitle: '选择你的平台安装包',
    dlDesc: '自动同步 GitHub Releases 最新版本；所有正式包均附带 SHA256SUMS.txt 校验文件。',
    dlLatestLabel: '最新版本',
    dlChecksums: '下载 SHA256SUMS.txt',
    dlReleaseNotes: '查看 Release 更新日志',
    dlRecommendedBadge: '推荐你的设备',
    dlAndroidTitle: 'Android 12+ (API 31)',
    dlAndroidDesc: 'arm64-v8a Release 安装包（含三套皮肤与 LSPosed 模块）。',
    dlAndroidBtn: '下载 APK',
    dlWinX64Title: 'Windows x64',
    dlWinX64Desc: '解压即用的绿色桌面启动器与高德路线编辑器（含裁剪 JRE）。',
    dlWinX64Btn: '下载 win-x64.zip',
    dlWinArmTitle: 'Windows ARM64',
    dlWinArmDesc: 'Snapdragon X / Win11 26H1 ARM64 设备专用包（避免误下 x64 报错 #96）。',
    dlWinArmBtn: '下载 win-arm64.zip',
    dlLinuxTitle: 'Linux x64 (本地构建)',
    dlLinuxDesc: 'Linux 桌面版不在 Release 中提供，请在本地运行 make editor-linux 打包。',
    dlLinuxCopy: '复制命令',
    dlLinuxCopied: '已复制',
    dlSecurityBanner:
      '官方包唯一来源：github.com/chuncui24/ghostrun/releases。本项目不上架任何应用商店，请勿安装其他来源的同名包；自行构建请使用自己的签名 keystore。',

    qsEyebrow: '五步上手',
    qsTitle: '从安装到首次模拟，五分钟走完',
    qsDesc: '更详细的构建参数、密钥申请与安全边界说明请查阅仓库文档。',
    qsStep1Title: '1. 安装与首次引导',
    qsStep1Desc: '安装 APK 后按引导授予位置、通知与后台保活权限，并在开发者选项中将 GhostRun 设为「选择模拟位置信息应用」。',
    qsStep2Title: '2. 填入高德 Web Key',
    qsStep2Desc: '前往高德开放平台申请 Web 端（JS API）Key 与安全密钥 securityJsCode（不绑包名与 SHA1），分别填入手机与电脑端设置。',
    qsStep3Title: '3. 启用 LSPosed 作用域',
    qsStep3Desc: '在 LSPosed 中激活 GhostRun 模块并勾选目标应用，回到 App「设置 → 注入作用域」核对状态后重启目标应用。',
    qsStep4Title: '4. 画线或局域网同步',
    qsStep4Desc: '在手机直接画线/录制/导入 GPX/TCX，或打开桌面编辑器画线后通过 6 位 PIN 码在局域网内一键推送到手机。',
    qsStep5Title: '5. 启动模拟与实时微调',
    qsStep5Desc: '选择路线并设定步频、步幅与心率预设后开始模拟，可通过通知栏、HyperOS 实况通知或超级岛随时暂停与停止。',
    qsDocCredentials: '高德 Key 与签名说明 (CREDENTIALS.md)',
    qsDocSecurity: '安全边界与隐私说明 (SECURITY.md)',
    qsDocAgents: '开发与协作规范 (AGENTS.md)',

    faqEyebrow: '常见问题与限制',
    faqTitle: '动手前先看这几条，少踩 90% 的坑',
    faqToggleExpand: '展开全部',
    faqToggleCollapse: '收起全部',
    faqQ1: 'Android 端需要什么系统版本和 Root 环境？',
    faqA1: '仅支持 Android 12+（minSdk 31）。基础模拟定位依赖系统模拟位置权限；步频、Health Connect 心率、GNSS 与罗盘注入依赖 Root + LSPosed 模块作用域；真实跑步联动需要授予 ACTIVITY_RECOGNITION 权限。',
    faqQ2: 'Windows on ARM64 设备打开编辑器报 "Failed to launch JVM" 怎么办？',
    faqA2: '这是误用了 x64 安装包导致的已知问题（issue #96）。Snapdragon X 系列或 Windows 11 26H1 ARM64 设备必须下载 GhostRunEditor-*-win-arm64.zip。',
    faqQ3: '为什么高德地图显示白屏或无法搜索地点？',
    faqA3: '地图走 WebView JS API v2.0，必须同时填写「Web 端 Key」和「安全密钥 securityJsCode」（历史遗留的 AMAP_KEY 已不再使用）。由于不绑包名和 SHA1，换签名或自行编译无需重新申请 Key。',
    faqQ4: '局域网同步安全吗？数据会上传到云端吗？',
    faqA4: 'GhostRun 无需注册账号，路线、设置与日志全部仅保存在本地。局域网同步使用 8790 端口明文 HTTP + 6 位 PIN 码与同步令牌校验，请仅在可信的个人局域网内使用（详见 SECURITY.md）。',
    faqQ5: '如何自行编译或构建 Linux 桌面编辑器？',
    faqA5: '请使用 JDK 21（不要用 JDK 25，Gradle 9.3.1 会报版本解析错误）。Windows 运行 build.cmd，Linux/macOS 运行 make check。Linux 桌面编辑器在本地执行 make editor-linux（需 libgl1、libx11-6、libxext6、libxrender1、fontconfig、xdg-utils）。',
    faqQ6: '为什么 Release 里没有 32 位 Android (armeabi-v7a) 安装包？',
    faqA6: '为控制发版体积，官方 Release 仅提供 arm64-v8a 包。如确需 32 位支持，可在本地运行 build.cmd release（Windows）或 ./gradlew :app:assembleRelease 自行打包。',

    footerDisclaimerTitle: '合法合规与免责声明',
    footerDisclaimerBody:
      'GhostRun 仅供合法合规的软件开发、调试、学习与研究使用。严禁用于任何作弊、绕过平台规则或其他违法违规用途；使用本软件产生的一切后果由使用者自行承担。',
    footerLicense: '基于 GPL-3.0 开源协议发布 · 重写自 Acooldog/fuckschoolrun → ZCShou/GoGoGo。',
    footerThirdParty:
      '第三方组件保留各自许可：Miuix、COUI-Kit (MPL-2.0)、LSPosed、libxposed、高德地图 JS API。HyperOS、ColorOS、Material 3 与高德分别为各自权利人所有，本项目与之无隶属或背书关系。',
    footerRepo: 'GitHub 仓库',
    footerReleases: 'Releases 下载',
    footerIssues: '反馈 Issue',
    footerSecurity: '安全上报',
    footerContributors: '贡献者名单',
  },
  en: {
    pageTitle: 'GhostRun — Programmable Android Route Simulator & Desktop Route Editor',
    skipLink: 'Skip to main content',
    navAria: 'Primary navigation',
    menuOpen: 'Menu',
    navFeatures: 'Features',
    navLab: 'Sim Lab',
    navArch: 'Architecture',
    navDownload: 'Download',
    navQuickstart: 'Quickstart',
    navFaq: 'FAQ',
    langToggleAria: 'Switch language to Chinese',
    themeToDark: 'Switch to dark mode',
    themeToLight: 'Switch to light mode',
    githubLabel: 'GitHub',

    heroBadge: 'Open Source · GPL-3.0 · Android 12+ & Windows / Linux',
    heroTitle: 'Turn every run into a programmable route',
    heroSubtitle:
      'Draw routes on AMap or import GPX / TCX on desktop, sync to your phone over LAN with a 6-digit PIN, and stream physically consistent GPS, cadence, heart rate, and GNSS signals.',
    heroCtaPrimary: 'Download Latest',
    heroCtaGithub: 'View on GitHub',
    heroCtaQuickstart: '5-Step Setup',
    heroDisclaimer:
      'For lawful development, debugging, learning, and research only. Do not use for cheating or violating platform rules.',

    stageIslandText: 'GhostRun Active · WGS-84 ↔ GCJ-02',
    stagePauseMotion: 'Pause animation',
    stageResumeMotion: 'Resume animation',
    stageMetricPace: 'Live Pace',
    stageMetricCadence: 'Cadence',
    stageMetricHr: 'Heart Rate',
    stageMetricGnss: 'GNSS Sats',

    featuresEyebrow: 'Capabilities',
    featuresTitle: 'Physically consistent from coordinates to physiology',
    featuresDesc:
      'Built across core / editor / app modules with zero fake sensors, zero fallback coordinates, and local-only storage.',

    feat1Title: 'Cadence-First Physics & Linked Running',
    feat1Body:
      'Enforces v = cadence / 60 × stride and dispatches 40 Hz synthetic step/acceleration events to authorized target apps via LSPosed, or links virtual progress to your real cadence.',
    feat2Title: '4-Phase Physiological Heart-Rate Model',
    feat2Body:
      'Health Connect interception follows rest → inertia rise → steady state with cardiovascular drift → recovery, layered with RSA breathing waves and Gaussian noise.',
    feat3Title: 'GNSS Satellites, Compass & Anti-Snapback',
    feat3Body:
      'Simulates satellite counts, lateral/altitude jitter, NMEA sentences, and heading. Foreground keep-alive prevents drops and refuses injection without a valid route.',
    feat4Title: 'AMap Route Editor & GPX / TCX',
    feat4Body:
      'Browser-based AMap editor supports drag-to-draw, waypoints, one-click loop closure, corner smoothing, and automatic WGS-84 ↔ GCJ-02 coordinate conversion.',
    feat5Title: 'LAN 6-Digit PIN Two-Way Sync',
    feat5Body:
      'Pair desktop and phone once with a 6-digit PIN to push or pull routes over LAN. No accounts, no cloud tracking—network is used only for map tiles and search.',
    feat6Title: 'HyperOS 4 Integration & 3 Native Skins',
    feat6Body:
      'Supports Xiaomi Live Notification / Super Island, instant excludeFromRecents toggle, and switchable Miuix, MD3E (Material You + AMOLED), and COUI themes.',

    labEyebrow: 'Interactive Lab',
    labTitle: 'Tune parameters and inspect live physiology & native skins',
    labDesc:
      'The chart runs the exact parameters from core/sim/HeartRateModel.kt; the right panel previews all three built-in UI skins.',

    simTitle: 'Physiological Heart-Rate & Pace Lab',
    simCadenceLabel: 'Base Cadence',
    simStrideLabel: 'Stride Length',
    simProfileLabel: 'Fitness Profile',
    simProfileStandard: 'Standard (STANDARD)',
    simProfileLow: 'Low Fitness (LOW_FITNESS)',
    simJitterLabel: 'Enable RSA breathing wave & physiological jitter',
    simKpiSpeed: 'Speed',
    simKpiPace: 'Target Pace',
    simKpiSteady: 'Steady HR',
    simKpiDrift: 'Drift Gain',
    simKpiRecovery: 'End Recovery',
    simChartCaption:
      '15-minute simulation (1m rest → 11m run → 3m recovery). Hover or tap along the curve to inspect exact values.',

    skinTitle: '3 Built-In Native Skins',
    skinMiuix: 'Miuix · HyperOS 4',
    skinMd3e: 'MD3E · Material 3',
    skinCoui: 'COUI · ColorOS 17',
    skinAmoledLabel: 'AMOLED Pure Black',
    skinPreviewCaption: 'Interactive token preview matching in-app themes (switch anytime in Settings → Appearance).',
    skinMockTitle: 'Campus Loop · Closed Track',
    skinMockStatus: 'Simulating · 14 GNSS Sats',
    skinMockIsland: 'Super Island · Lap 1 of 2',
    skinMockBtn: 'Pause Simulation',

    archEyebrow: 'Dual-Device Workflow',
    archTitle: 'Plan on desktop, simulate on Android, sync over LAN',
    archDesc:
      'Desktop handles AMap route authoring and library management; Android streams mock location and LSPosed hooks to authorized apps.',
    archCaption:
      'GhostRun dual-device architecture: PC AMap editor syncs routes via 6-digit LAN PIN or GPX/TCX to Android, which feeds MockLocation and LSPosed.',

    dlEyebrow: 'Downloads',
    dlTitle: 'Get the right build for your device',
    dlDesc: 'Synced with GitHub Releases. Every official release includes SHA256SUMS.txt checksums.',
    dlLatestLabel: 'Latest Release',
    dlChecksums: 'Download SHA256SUMS.txt',
    dlReleaseNotes: 'Release Notes',
    dlRecommendedBadge: 'Recommended',
    dlAndroidTitle: 'Android 12+ (API 31)',
    dlAndroidDesc: 'arm64-v8a Release APK with all 3 UI skins and LSPosed module.',
    dlAndroidBtn: 'Download APK',
    dlWinX64Title: 'Windows x64',
    dlWinX64Desc: 'Portable desktop launcher & AMap route editor (bundled trimmed JRE).',
    dlWinX64Btn: 'Download win-x64.zip',
    dlWinArmTitle: 'Windows ARM64',
    dlWinArmDesc: 'Dedicated build for Snapdragon X / Win11 ARM64 (avoids x64 JVM error #96).',
    dlWinArmBtn: 'Download win-arm64.zip',
    dlLinuxTitle: 'Linux x64 (Local Build)',
    dlLinuxDesc: 'Not shipped in Releases; build locally with make editor-linux.',
    dlLinuxCopy: 'Copy command',
    dlLinuxCopied: 'Copied',
    dlSecurityBanner:
      'Official packages are distributed ONLY via github.com/chuncui24/ghostrun/releases. Never install from third-party app stores; self-builders must use their own keystore.',

    qsEyebrow: '5-Step Quickstart',
    qsTitle: 'From install to first simulation in five minutes',
    qsDesc: 'See repository docs for full build instructions, key setup, and security boundaries.',
    qsStep1Title: '1. Install & Onboarding',
    qsStep1Desc: 'Install the APK, grant location/notification/keep-alive permissions, and select GhostRun as your mock location app in Developer Options.',
    qsStep2Title: '2. Add AMap Web Key',
    qsStep2Desc: 'Create a Web (JS API) Key and securityJsCode at lbs.amap.com (no package/SHA1 binding needed) and paste them into Phone & Desktop settings.',
    qsStep3Title: '3. Enable LSPosed Scope',
    qsStep3Desc: 'Activate the GhostRun module in LSPosed, check your target app, verify scope status inside GhostRun Settings, and restart the target app.',
    qsStep4Title: '4. Author or Sync Routes',
    qsStep4Desc: 'Draw, record, or import GPX/TCX on phone—or author on GhostRunEditor and push over LAN with a 6-digit PIN.',
    qsStep5Title: '5. Start & Control Live',
    qsStep5Desc: 'Pick a route, set cadence/stride/HR profile, and start. Pause or stop anytime from notifications or HyperOS Super Island.',
    qsDocCredentials: 'AMap Key & Signing (CREDENTIALS.md)',
    qsDocSecurity: 'Security Boundaries (SECURITY.md)',
    qsDocAgents: 'Contributor Guide (AGENTS.md)',

    faqEyebrow: 'FAQ & Limits',
    faqTitle: 'Good to know before you start',
    faqToggleExpand: 'Expand all',
    faqToggleCollapse: 'Collapse all',
    faqQ1: 'What Android version and Root setup are required?',
    faqA1: 'Android 12+ (minSdk 31) is required. Mock location needs Developer Options; cadence, Health Connect heart rate, GNSS, and compass injection require Root + LSPosed; Linked Running requires ACTIVITY_RECOGNITION.',
    faqQ2: 'Why does Windows on ARM64 show "Failed to launch JVM"?',
    faqA2: 'This happens when running the x64 zip on ARM64 hardware (issue #96). Snapdragon X / Windows 11 ARM64 devices must use GhostRunEditor-*-win-arm64.zip.',
    faqQ3: 'Why is the map blank or location search failing?',
    faqA3: 'Maps use AMap WebView JS API v2.0, which requires BOTH the Web JS API Key and securityJsCode. Changing signing keys does not require re-applying.',
    faqQ4: 'Is LAN sync secure? Is any data uploaded?',
    faqA4: 'GhostRun has no accounts and stores everything locally. LAN sync uses cleartext HTTP on port 8790 guarded by a 6-digit PIN and sync token—use only on trusted local networks (see SECURITY.md).',
    faqQ5: 'How do I build from source or package for Linux?',
    faqA5: 'Use JDK 21 (not JDK 25). Run build.cmd on Windows or make check on Linux/macOS. Build the Linux desktop editor locally with make editor-linux (requires libgl1, libx11-6, libxext6, libxrender1, fontconfig, xdg-utils).',
    faqQ6: 'Is there a 32-bit Android (armeabi-v7a) build?',
    faqA6: 'Official Releases ship arm64-v8a only. You can build dual-ABI locally via build.cmd release (Windows) or ./gradlew :app:assembleRelease.',

    footerDisclaimerTitle: 'Compliance & Legal Disclaimer',
    footerDisclaimerBody:
      'GhostRun is provided strictly for lawful software development, debugging, learning, and research. Do not use it for cheating, bypassing platform rules, or any unlawful purpose; users assume all responsibility.',
    footerLicense: 'Licensed under GPL-3.0 · Rewritten from Acooldog/fuckschoolrun → ZCShou/GoGoGo.',
    footerThirdParty:
      'Third-party components retain their respective licenses: Miuix, COUI-Kit (MPL-2.0), LSPosed, libxposed, and AMap JS API. HyperOS, ColorOS, Material 3, and AMap belong to their respective owners with no affiliation or endorsement.',
    footerRepo: 'GitHub Repo',
    footerReleases: 'Releases',
    footerIssues: 'Issues',
    footerSecurity: 'Security',
    footerContributors: 'Contributors',
  },
});

export function resolveInitialLang(storedLang) {
  return storedLang === 'en' ? 'en' : 'zh';
}

export function t(lang, key) {
  const dict = TRANSLATIONS[lang] ?? TRANSLATIONS.zh;
  return dict[key] ?? TRANSLATIONS.zh[key] ?? key;
}
