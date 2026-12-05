# GhostRun：Miuix vs Material3（M3E）可行性调研

> 调研日期：2026-11-21（Asia/Shanghai）。工作目录：`study/miuix-ui-study`。
> 硬约束：本次未修改主项目 `app/src` 下任何 Kotlin/XML/build 文件；所有产物只写在本目录。
> 标注规则：`[S#]` = 外部来源（URL 见文末）；`[L#]` = 主项目本地文件:行（路径前缀见文末）；`[E]` = 工程估算/推论，非外部事实。**每条结论均带来源**。

---

## 0. 一句话结论

Miuix 是社区维护、Apache-2.0、面向 Compose Multiplatform 的 HyperOS 风格 UI 库，**能用于 Android Compose，但不是小米官方组件库**；它不依赖完整 Material3，理论上可与 M3E 共存，但当前稳定版 0.9.4 绑定 JetBrains Compose 1.12.0，而 GhostRun 已用 Compose BOM 2026.11.01（Compose 1.13 / material3 1.5.0），**版本错位 + 实验性 API 是最大风险**。结论：建议以 flavor 做 A/B 共存，先用首页做 PoC，不做整体替换。[S1][S5][S9][S10][L1][L2][E]

---

## 1. miuix 是什么 / 谁维护 / 能否用于 Android Compose

| 项 | 结论 | 来源 |
|---|---|---|
| 项目身份 | GitHub `compose-miuix-ui/miuix`，定位 “A UI library for Compose Multiplatform”，遵循 Xiaomi HyperOS Design Guidelines 的**社区实现** | [S1][S3] |
| 是否小米官方 | **未确认**：官方 README/POM 只声明仓库与开发者组织，未见小米公司署名或授权声明；第三方资料明确称“不等同于小米官方 HyperOS UI 组件库”。未检索到小米官方同名开源组件库 | [S1][S5][S25] |
| 维护者 | GitHub 组织 `compose-miuix-ui`；发布作者账号 `YuKongA`；Maven developer id `compose-miuix-ui`，group `top.yukonga.miuix.kmp` | [S1][S5][S7] |
| 许可证 | Apache License 2.0 | [S5][S26] |
| 支持平台 | Android / iOS / macOS / Desktop(JVM) / WasmJs / Js | [S1][S2] |
| Android 可用性 | **可以**。官方给出 Android-only 坐标 `top.yukonga.miuix.kmp:miuix-ui-android:<version>`，普通 Android Compose 项目在 `dependencies{}` 直接引入即可 | [S2] |
| Maven 核心坐标 | `top.yukonga.miuix.kmp:miuix-ui-android:0.9.4`；可选 `miuix-preference-android` / `miuix-icons-android` / `miuix-glass-android` 等 | [S2][S4] |
| 最新稳定版 | **0.9.4**（2026-09-20，GitHub release 非 prerelease）；Maven 元数据最新上传为 0.9.5-beta03（2026-11-21，预发布） | [S4][S7] |
| 稳定性声明 | README/快速开始均标注 “experimental, APIs may change without notice” | [S1][S2] |
| 与 Xiaomi “MIUIX” 关系 | 未确认：若用户指小米系统内闭源 MIUI/HyperOS 控件，本调研**没有**可验证的公开 Maven/API；若指本仓库，则是社区库。需用户给出截图或包名才能进一步判定 | [S1][S25] |

**短代码片段（<=20 行）：Android-only 接入方式（仅示意，不写回主项目）**

```kotlin
dependencies {
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
    // 可选：设置页偏好项、扩展图标
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.4")
}
```
来源：[S2]。

---

## 2. 兼容性矩阵（决定可行性的核心）

| 维度 | Miuix 0.9.4 / 上游 | GhostRun 现状 | 判定 | 来源 |
|---|---|---|---|---|
| Kotlin | 仓库 Kotlin 2.4.21；POM 依赖 kotlin-stdlib 2.4.20 | 2.4.21 | **兼容**（版本同级） | [S5][S8][L3] |
| AGP / Gradle | 上游仓库 AGP 9.5.2；0.9.4 Gradle Module 元数据由 Gradle 9.7.1 生成 | AGP 9.1.1 / Gradle 9.3.1 | **未确认**：AAR 无插件强绑定，但生成工具链更新；需实构验证 | [S6][S8][L3] |
| compileSdk / targetSdk | 上游未公开最低要求；**未确认** | 37 / 37 | 未确认；低风险 | [L3] |
| minSdk | `miuix-blur` = 33；`miuix-glass` = 24（低于 33 退化为不透明），**核心 miuix-ui 的 minSdk 未确认** | 31 | 核心可用待验证；**不要引入 blur/glass**，否则要 manifest override 且拿不到模糊效果 | [S2][S24][L3] |
| Compose | 0.9.4 依赖 JetBrains Compose foundation 1.12.0；其 POM 再依赖 `androidx.compose.foundation:foundation-android:1.12.0` | BOM 2026.11.01 → Compose 1.13.x / AndroidX foundation 1.13.x | **高风险未确认**：Gradle 会把 AndroidX foundation 提升到 1.13.x，但 JetBrains wrapper 仍是 1.12.0，混图需 PoC 验证 | [S5][S9][S10][L3] |
| 是否依赖 material3 | **不依赖完整 material3**；仅 runtime 依赖 `org.jetbrains.compose.material3:material3-window-size-class(-android):1.12.0-alpha03`，POM 无 `androidx.compose.material3:material3` | material3 1.5.0 | 依赖层面可共存；主题/视觉层面需隔离 | [S5][S6][L3] |
| Compose Compiler | Kotlin Compose plugin 2.4.21（上游） | Kotlin compose plugin 2.4.21 | 兼容 | [S8][L3] |
| 主题 | `MiuixTheme` + `ThemeController`（Colors 含 primary/onBackground/surfaceContainer 等） | `GhostRunTheme` 包 `MaterialTheme`，用 M3 `colorScheme` | 可嵌套但**不是一比一**；四级状态色需重新映射 | [S11][L1] |

**短代码片段（<=20 行）：主题包一层的最小写法（示意）**

```kotlin
@Composable
fun GhostRunMiuixTheme(content: @Composable () -> Unit) {
    val controller = remember { ThemeController(ColorSchemeMode.System) }
    MiuixTheme(controller = controller, content = content)
}
```
来源：[S11]；对照现状 [L1]。

---

## 3. miuix 核心组件体系与当前 M3E 映射

组件总览来自官方文档：[S3]。当前 UI 文件清单来自本地 [L2][L4][L5][L6][L7]。

| 当前 M3E 用法 | Miuix 等价 | 替换难度 | 主要风险 | 来源 |
|---|---|---|---|---|
| `MaterialTheme` / `GhostRunTheme`（亮/暗） | `MiuixTheme` + `ThemeController(System)` | 中 | token 名不同；M3/Miuix 需选一个根 | [S11][L1] |
| `Scaffold(bottomBar=...)` | `Scaffold(topBar/bottomBar/floatingActionButton/floatingToolbar/snackbarHost)` | 低-中 | Overlay 弹层必须由 Miuix Scaffold 提供宿主 | [S12][L2] |
| `NavigationBar` + `NavigationBarItem`（首页/路径/设置） | `NavigationBar` + `NavigationBarItem`；另有 `FloatingNavigationBar` | 低 | `icon` 直接传 ImageVector，可沿用现有图标 | [S13][S21][L2] |
| `Card` / `Card(onClick=...)` | `Card`（`onClick` + `pressFeedbackType`） | 低 | content 是 `ColumnScope`，行内布局要重写 | [S14][L4] |
| `Button` / `OutlinedButton` | `Button(colors=ButtonDefaults.buttonColorsPrimary())` / `buttonColors()`；`TextButton` | 中 | **无 OutlinedButton 直接对应**，描边观感需自定义 | [S15][L4] |
| `Icon(imageVector=..., tint=...)` | `Icon(imageVector=..., tint=...)` | 低 | `MiuixIcons` 可选但非必须 | [S21][L4] |
| `Slider(value,onValueChange)` | 同名 `Slider(value,onValueChange)`，另有 `VerticalSlider`/`RangeSlider` | 低-中 | 包名/参数默认值不同，需核对 `valueRange` | [S16][L6] |
| `PrimaryTabRow { Tab(...) }` | `TabRow(tabs, selectedTabIndex, onTabSelected)` / `TabRowWithContour` | 中 | API 形态不同：从 slot 变为 `List<String>` + 回调 | [S17][L6] |
| `FilterChip`（`RouteInfoBar` / `SettingsPanel` 中实际使用） | **无直接等价**；可用 `Button`/`TextButton` 或 `CheckboxPreference` / `OverlayDropdownMenu` | 中-高 | 交互语义（选中态）需自行实现 | [S3][L8][L9] |
| 设置项（当前为占位页） | `BasicComponent`、`SwitchPreference`、`SliderPreference` | 中 | 需引入 `miuix-preference-android` | [S3][S22][L9] |
| Dialog / Popup（当前代码未使用） | `OverlayDialog` / `WindowDialog` / `OverlayListPopup` / `OverlayDropdownMenu` | 中-高 | Overlay 版**必须**在 Miuix `Scaffold` 内，否则不渲染 | [S18][S3] |
| List（无标准 M3 List） | 也没有 `List`；用 `BasicComponent` / `Card` / Preference 组合 | 中 | 需按设计系统重排信息层级 | [S3][S22] |
| 手绘路线 `Canvas` + `pointerInput` | **无等价也不需要**：继续用 foundation Canvas | 低（保留） | 与 Miuix 无耦合，勿重写 | [L7] |
| 气泡类控件 | `FloatingActionButton`（圆悬浮）、`FloatingToolbar`（50.dp 胶囊容器）、`Tooltip`（带 caret 气泡）、`GlassFloatingActionButton` | 中 | **没有名为 BubbleButton 的组件**；若指特定 MIUI 控件则「未确认」，需截图/包名 | [S19][S20][S23][S3] |

补充发现：主项目还存在 `RouteDrawScreen.kt`(441 行)、`SettingsPanel.kt`(204 行)、`RouteInfoBar.kt`(99 行)、`SimStatusCard.kt` 等文件，但全仓 grep 只命中各自声明处，**当前未接入 MainScreen**；设置页实际仍是 `PlaceholderScreen`。若后续启用这些文件，迁移范围会扩大。[L2][L8][L9][L10]

---

## 4. 用户核心问题：同样功能在 miuix 下是什么样？

### 4.1 功能对照表

| 页面/功能 | 当前实现（M3E） | Miuix 下形态 | 一比一？ | 难度 | 来源 |
|---|---|---|---|---|---|
| 全局主题亮/暗 | `isSystemInDarkTheme` 选择 M3 colorScheme | `ThemeController(ColorSchemeMode.System)` | 行为一致、API 不同 | 中 | [L1][S11] |
| 主壳 3 项底部导航 | M3 `Scaffold`+`NavigationBar` | Miuix `Scaffold`+`NavigationBar` | 基本一比一 | 低 | [L2][S12][S13] |
| 权限门（无定位权限只挡路径页） | Column+Text+Button | Column+Text+`Button` | 一比一 | 低 | [L2][S15] |
| 首页大状态卡 | M3 `Card`+Row+Icon+状态色 | Miuix `Card`+`Icon`+`MiuixTheme.colorScheme` | 结构一比一，四级色需重映射 | 中 | [L4][S14][S21] |
| 首页检查项列表（可点击 Card） | `Card(onClick)`×N | `Card(onClick, pressFeedbackType)`×N | 基本一比一 | 低-中 | [L4][S14] |
| 首页「一键修复/重新检测」 | Button + OutlinedButton | Button(primary) + Button(secondary) | **不完全**：描边样式不同 | 中 | [L4][S15] |
| 路线列表展开卡 + 新建/编辑/模拟/清空 | Card(onClick) + 多按钮 | Card(onClick) + Button/TextButton | 基本一比一 | 低-中 | [L5][S14][S15] |
| 路线编辑画布 + 撤销/清空/示例/加密圆角平滑简化 | foundation Canvas + OutlinedButton 组 | Canvas **原样保留**；按钮换 Miuix Button | 画布一比一，按钮重写 | 中 | [L5][L7][S15] |
| 模拟页状态四宫格 + 运行/停止 | Card + StatusCell + Button/OutlinedButton | Card + Text + Button(primary/secondary) | 基本一比一 | 低-中 | [L5][S14][S15] |
| 模拟页 4 个 Tab（速度/步频/步幅/联动） | `PrimaryTabRow` + `Tab` slot | `TabRow(tabs=listOf(...), onTabSelected=...)` | **重写** | 中 | [L5][S17] |
| 模拟页参数滑条 | M3 `Slider` + 自定义 BigParamSlider | Miuix `Slider`，BigParamSlider 可保留 | 一比一（换 import） | 低 | [L5][S16] |
| 未授权模拟位置提示 | Text(error色) + OutlinedButton | Text(`MiuixTheme.colorScheme.error`) + TextButton | 语义一比一 | 低-中 | [L5][S11] |
| 设置页 | 占位 `PlaceholderScreen` | 若用 `BasicComponent`/`SwitchPreference` 是**新做**而非迁移 | 不适用 | - | [L2][S22][S3] |
| Popup/Dialog | 当前无 | `OverlayDialog` 需 Miuix Scaffold 宿主；`WindowDialog` 不依赖 | 新增能力，非迁移 | 中-高 | [S18][S3] |
| 气泡/浮动操作 | 当前仅旧 `RouteDrawScreen` 用 M3 FAB | `FloatingActionButton` / `FloatingToolbar` | 形态接近 | 中 | [L10][S19][S20] |

### 4.2 页面结构草图（ASCII）

**主壳（当前 MainScreen 结构 → Miuix）** [L2][S12][S13]

```
MiuixTheme(ThemeController(System))
└─ Scaffold
   ├─ bottomBar: NavigationBar
   │   └─ [首页] [路径] [设置]  (NavigationBarItem ×3)
   └─ content(paddingValues)
       └─ Box when(currentPage) { 0→Home / 1→路径门控 / 2→占位 }
```

**首页 HomeCheckScreen → Miuix** [L4][S14][S15]

```
Column(verticalScroll, padding=16dp)
├─ Card                      // 大状态卡
│   └─ Row: Text(状态) + Text(统计) + Icon(tint=状态色)
├─ Card(onClick) × N         // 检查项
│   └─ Row: Icon + [Text(标题)/Text(详情)] + Text(值)
└─ Row
    ├─ Button(primary)       // 一键修复
    └─ Button(secondary)     // 重新检测（原 OutlinedButton）
```

**路径页三阶段 → Miuix** [L5][L7][S17]

```
RouteList:  Column → [新建/导入导出] → Card(onClick=展开)
                     → [路线编辑/开始模拟/清空]
RouteEditor: Column → Row(返回+标题) → Box(RouteCanvas 原样)
                     → Row(撤销/清空/示例) → Row(加密/圆角/平滑/简化)
RouteSimulate: Column → Row(返回+标题) → Card(四宫格)
                     → TabRow(速度/步频/步幅/联动) → Card(Slider)
                     → [去授权] → Row([启动模拟][停止])
```

**设置页（当前占位 → 若启用 SettingsPanel）** [L2][L9][S22][S16]

```
Column(padding=16dp)
├─ Text("配速")
├─ Row: [步频优先] [速度优先]   // 原 FilterChipLike，需自造选中态
├─ SliderRow(速度) / SliderRow(步频) / SliderRow(步幅)
└─ ...（圈数/最大速度/GNSS 参数）
```

### 4.3 归类

- **一比一迁移**：`Canvas` 手绘与投影逻辑 [L7]；底部三项导航行为 [L2][S13]；Card/Icon/Slider/Button 基础交互 [S14][S21][S16][S15]；权限门与 Service/Store 状态层（不改代码）[L2]。
- **需要重写**：主题包装与四级状态色映射 [L1][S11]；`PrimaryTabRow{Tab}` → `TabRow(tabs,onTabSelected)` [L5][S17]；`OutlinedButton` 观感 [S15]；`FilterChip` 选中态 [L8][L9]；弹窗宿主结构 [S18]。
- **不建议迁移**：`miuix-blur`/`miuix-glass`（minSdk 31 拿不到模糊、需 override）[S24][L3]；手绘 Canvas（无收益）[L7]；material-icons-extended 全套替换（Miuix Icon 接受 ImageVector，无需换）[S21][L3]；全量 big-bang 替换 [E]。

---

## 5. 迁移策略建议

### 5.1 A/B 双 UI 共存

**可行，推荐 flavor 而非运行时开关。** 依据：两库都是 Compose，依赖可并存；Miuix 与 Material 各有主题容器，按 flavor 只挂一个根即可避免主题互踩 [S1][S11][L1][E]。Overlay 弹层只允许出现在 Miuix Scaffold 内，因此 A/B 切换粒度应是**整页/整壳**，不是组件级混搭 [S12][S18]。

**短代码片段（<=20 行）：flavor 依赖示意（仅建议，不写回主项目）**

```kotlin
// app/build.gradle.kts（建议形态，未实施）
android { flavorDimensions += "ui"; productFlavors {
    create("m3e")   { dimension = "ui" }
    create("miuix") { dimension = "ui" }
} }
dependencies {
    "miuixImplementation"("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
}
```
来源：[E]（结合 [L3] 现有依赖位置与 [S2] 的坐标）。

- 目录建议：`src/main` 放状态/Service/Store/route core；`src/m3e/kotlin` 与 `src/miuix/kotlin` 各放一套 `MainScreen` 等同名 Composable；入口只调用同名函数 [E]。
- 编译开关（`BuildConfig` if）也可行，但两套 Composable 会同时进包，依赖冲突面更大，不如 flavor 干净 [E]。
- 母工程 `settings.gradle.kts` 已含 mavenCentral/镜像，坐标可解析 [L11]。

### 5.2 最小 PoC 选哪一页

**推荐首页 `HomeCheckScreen`，不是设置页。**

| 理由 | 来源 |
|---|---|
| 首页只有 Card/Row/Icon/Text/Button/OutlinedButton，165 行，无 Canvas、无弹层、无 Tab | [L4] |
| 能验证主题（四级状态色映射）、Card 交互、主/次按钮观感三个最大视觉差异点 | [L4][S11][S14][S15] |
| 设置页当前是占位 `PlaceholderScreen`，仅两句 Text，验证价值低 | [L2] |
| 真实 `SettingsPanel.kt` 存在但**未接入**，拿它做 PoC 会顺带引入 FilterChip/Preference 新决策 | [L9][L8][S3] |

PoC 范围：flavor + 依赖 + `MiuixTheme` + 首页，底部导航可顺手换成 Miuix `NavigationBar` 以验证宿主结构 [L2][S13][E]。

### 5.3 工作量与风险（工程估算）

| 工作项 | 估算 | 假设/说明 | 来源 |
|---|---|---|---|
| 依赖解析 + flavor + 首页 PoC | 0.5–1 人日 | 1 名熟悉 Compose 的工程师；含 `dependencyInsight` 排包 | [E] |
| 主题与四级状态色映射 | 0.5 人日 | 若接受近似色可更短 | [E][L4] |
| 主壳 + 首页 + 路径列表/模拟页 | 2–4 人日 | 不含业务状态改造 | [E][L2][L5] |
| 路径编辑页按钮组 + Tab/FilterChip 重写 | 1–2 人日 | Canvas 保持不动 | [E][L5][L7] |
| 弹层/设置页（若启用） | 1–3 人日 | 取决于是否要 Preference 体系 | [E][L9][S3] |
| **全量 UI 迁移合计** | **5–10 人日 + 20% 风险缓冲** | 未含真机兼容测试与视觉走查 | [E] |

风险排序（高→低）：① Compose 1.12/1.13 混图导致编译或运行异常 [S5][S9][L3]；② 实验性 API 变更 [S1][S2]；③ 主题 token/状态色视觉回归 [S11][L4]；④ Overlay 弹层宿主要求 [S18]；⑤ minSdk 31 与 blur/glass 陷阱 [S24][L3]；⑥ 上游 AGP/Gradle 工具链更新 [S6][S8][L3]。

---

## 6. 资料少 / 未确认清单

| 事项 | 状态 | 还缺什么 | 已核查来源 |
|---|---|---|---|
| 小米官方是否维护/授权 Miuix | 未确认 | 小米官方公告、官方仓库或包名 | [S1][S5][S25] |
| 核心 `miuix-ui-android` 的 minSdk | 未确认 | 解包 AAR 的 manifest 或上游 build-logic 配置 | [S2][S24] |
| AGP 9.1.1 / Gradle 9.3.1 能否稳定消费 0.9.4 AAR | 未确认 | 实构一次（PoC） | [S6][S8][L3] |
| Compose 1.12 wrapper + 1.13 AndroidX 混图是否可运行 | 未确认 | `dependencyInsight` + 真机 smoke test（API 31 / 37） | [S5][S9][S10][L3] |
| `material3-window-size-class:1.12.0-alpha03` 与 BOM 2026.11.01 是否冲突 | 未确认 | `./gradlew :app:dependencies` 解析结果 | [S5][L3] |
| compileSdk 上游最低要求 | 未确认 | 上游 build-logic / CI 配置 | [S8] |
| 用户所说“气泡按钮”的精确定义 | 未确认 | 截图或目标控件包名/设计稿 | [S19][S20][S23] |
| 旧 `RouteDrawScreen`/`SettingsPanel` 是否计划重新接入 | 未确认 | 产品决策；当前代码无调用点 | [L2][L8][L9][L10] |

说明：Miuix **不是闭源**，文档（VitePress 中英 + Dokka）与源码都公开 [S1][S2]；真正缺失的是“小米官方关系”“核心 minSdk”“与本项目新 Compose 工具链的共存验证”。

---

## 7. 来源索引

**外部来源**

- [S1] https://github.com/compose-miuix-ui/miuix/blob/main/README.md
- [S2] https://github.com/compose-miuix-ui/miuix/blob/main/docs/zh_CN/guide/getting-started.md
- [S3] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/index.md
- [S4] https://repo1.maven.org/maven2/top/yukonga/miuix/kmp/miuix-ui-android/maven-metadata.xml
- [S5] https://repo1.maven.org/maven2/top/yukonga/miuix/kmp/miuix-ui-android/0.9.4/miuix-ui-android-0.9.4.pom
- [S6] https://repo1.maven.org/maven2/top/yukonga/miuix/kmp/miuix-ui-android/0.9.4/miuix-ui-android-0.9.4.module
- [S7] https://github.com/compose-miuix-ui/miuix/releases/tag/v0.9.4 ；预发布 https://github.com/compose-miuix-ui/miuix/releases/tag/v0.9.5-beta03
- [S8] https://github.com/compose-miuix-ui/miuix/blob/main/gradle/libs.versions.toml
- [S9] https://repo1.maven.org/maven2/org/jetbrains/compose/foundation/foundation-android/1.12.0/foundation-android-1.12.0.pom
- [S10] https://m3.material.io/blog/compose-material-3-is-stable
- [S11] https://github.com/compose-miuix-ui/miuix/blob/main/docs/guide/theme.md
- [S12] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/scaffold.md
- [S13] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/navigationbar.md
- [S14] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/card.md
- [S15] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/button.md
- [S16] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/slider.md
- [S17] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/tabrow.md
- [S18] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/overlaydialog.md
- [S19] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/floatingactionbutton.md
- [S20] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/floatingtoolbar.md
- [S21] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/icon.md
- [S22] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/basiccomponent.md
- [S23] https://github.com/compose-miuix-ui/miuix/blob/main/docs/components/basic/tooltip.md
- [S24] https://github.com/compose-miuix-ui/miuix/blob/main/docs/guide/glass.md
- [S25] https://github.com/limczhh/miuix-skill （第三方说明“非小米官方库”，仅用于消歧）
- [S26] https://github.com/compose-miuix-ui/miuix/blob/main/LICENSE

**本地来源**（路径相对主项目根目录 `D:\Agent_All\DSH_Tinker_折腾`）

- [L1] `app/src/main/kotlin/com/ghostrun/app/ui/theme/Theme.kt:15-20`
- [L2] `app/src/main/kotlin/com/ghostrun/app/ui/MainScreen.kt:81-108,132-175,183-199`
- [L3] `gradle/libs.versions.toml:1-20,36-42`；`app/build.gradle.kts:1-16,66-83`；`gradle.properties:10`
- [L4] `app/src/main/kotlin/com/ghostrun/app/ui/HomeCheckScreen.kt:58-148,151-165`
- [L5] `app/src/main/kotlin/com/ghostrun/app/ui/RouteFlowScreens.kt:36-99,217-334,349-360`
- [L6] `app/src/main/kotlin/com/ghostrun/app/ui/RouteFlowScreens.kt:14,265-269,350-360`
- [L7] `app/src/main/kotlin/com/ghostrun/app/ui/RouteCanvas.kt:45-91,96-155`
- [L8] `app/src/main/kotlin/com/ghostrun/app/ui/RouteInfoBar.kt:8,62-72`
- [L9] `app/src/main/kotlin/com/ghostrun/app/ui/SettingsPanel.kt:30-60,176-189`
- [L10] `app/src/main/kotlin/com/ghostrun/app/ui/RouteDrawScreen.kt:47,71-80`
- [L11] `settings.gradle.kts:18-26`

> [E] 表示本报告基于上述事实的工程判断/估算，不是外部权威结论；落地前请以 PoC 为准。
