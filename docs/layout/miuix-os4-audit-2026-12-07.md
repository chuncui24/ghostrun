# GhostRun × Miuix / HyperOS 4 设计审计

- 日期：2026-12-07
- 审计对象：`app/src/main/kotlin/com/ghostrun/app/ui/miuix/` 及 OOBE / Scope 中的 Miuix 界面
- 审计方式：逐文件静态审查 + Miuix `v0.9.5-rc05` 源码比对 + `docs/layout/UX-FINAL.md` 对照
- 说明：本轮只做审计，未修改任何源文件；未运行真机截图和 Compose 布局测试

## 0. 结论

**版本结论：通过。** 五个 Miuix 模块全部为 `0.9.5-rc05`，这是当前 GitHub Releases 的 Latest（2026-12-06 发布），不存在“还在用旧版”的问题。

补充：rc05 的更新重点之一就是重做 glass buttons / search hints / text fields 的 Monet 默认配色，并调整 `surfaceContainerHigh` 的明暗层次。项目里自绘的胶囊、搜索框和 13dp 内边距按钮不会自动吃到这些默认值更新，所以“升级到 rc05”不等于“自动获得 rc05 的最新设计”。

**设计结论：部分通过，不能称为“全量 OS4”。**

- 壳层已经是 OS4：`GlassNavigationBar`、`GlassTopAppBar`、`GlassDialog`、`GlassDropdownPreference`、Monet 动态取色、Squircle 均已接入。
- 内容层仍有大量 OS3 / 自绘 / Material 痕迹：手搓搜索框、普通 `TabRow`、Material 图标、硬编码字号、可点击 Card 伪装按钮。
- 发现 **4 个 P0 硬伤**，集中在按钮规格、伪按钮反馈、带图标胶囊居中、触控目标四类。
- 另有 7 个 P1、10 个 P2，主要是字体、图标、搜索、弹窗对齐、语义色、底部操作条、圆角、死代码。

**一句话：依赖最新，OS4 壳层已上车，但内容层仍是 OS4 / OS3 / 自绘混合，不能称为全量 OS4。**

## 1. 审计范围

| 文件 | 行数 | 说明 |
|---|---:|---|
| `AMapTrackView.kt` | 516 | 地图容器、缩放控件 |
| `LocationSearchHelper.kt` | 72 | 定位搜索辅助 |
| `MainScreen.kt` | 957 | 主壳、顶栏、底栏、转场 |
| `MiuixAboutScreen.kt` | 401 | 关于页 |
| `MiuixDialogs.kt` | 248 | 通用弹窗 |
| `MiuixHomeScreens.kt` | 539 | 首页 |
| `MiuixOs4.kt` | 472 | OS4 组件封装 |
| `MiuixRouteRecordScreen.kt` | 557 | 路线录制 |
| `MiuixRouteScreens.kt` | 811 | 路线列表 / 编辑 / 详情 |
| `MiuixSettingsScreen.kt` | 1129 | 设置页 |
| `MiuixSimulateScreen.kt` | 735 | 模拟页 |
| `MiuixOobeContent.kt` | 794 | OOBE 内容 |
| `MiuixScopeSelector.kt` | 190 | 作用域选择 |

合计约 7000 行。`MainScreen` 和 `MiuixSettingsScreen` 是重点，后者含约 220 行不可达的旧 About 实现。

## 2. 官方基准（v0.9.5-rc05）

| 组件 | 官方规格 | 项目现状 |
|---|---|---|
| `ButtonDefaults` | 最小 40dp 高、最小 58dp 宽、圆角 16dp、内边距水平 16dp / 垂直 13dp | 项目未使用，`MiuixOs4Button` 默认 44dp、水平 13dp |
| `GlassDialogButtonDefaults` | 50dp 高、最小宽 0dp、圆角 16dp、水平 24dp、内容居中、`Role.Button`、有按压反馈 | 项目封装默认 44dp / 13dp；调用点 38–50dp 混用 |
| `Card`（clickable） | 默认 `PressFeedbackType.None`、`showIndication=false`，本身不是按钮 | 被用来做 `MiuixOs4Pill`，无反馈、无按钮角色 |
| `SearchBar.InputField` | 胶囊形、45dp 高、17sp、默认 `surfaceContainerHigh` | 手搓 44dp、14dp 圆角、13sp、8% 背景 |
| `IconButtonDefaults` | 40dp × 40dp | 多处 16–22dp 点击区 |
| `GlassTabRow` | 40dp 高、胶囊、TabGap 12dp、水平 16dp / 垂直 6dp、文字居中 | 使用 OS3 `TabRow`，42dp、12dp 圆角 |
| `TextStyles` | 11 / 13 / 14 / 16 / 17 / 18 / 20 / 24 / 32sp | 出现 12 / 15 / 22 / 26 / 35 / 38sp 等字阶外字号 |

官方源码：

- https://github.com/compose-miuix-ui/miuix/blob/v0.9.5-rc05/miuix-glass/src/commonMain/kotlin/top/yukonga/miuix/kmp/glass/GlassDialogButton.kt
- https://github.com/compose-miuix-ui/miuix/blob/v0.9.5-rc05/miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/basic/Button.kt
- https://github.com/compose-miuix-ui/miuix/blob/v0.9.5-rc05/miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/basic/Card.kt
- https://github.com/compose-miuix-ui/miuix/blob/v0.9.5-rc05/miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/basic/SearchBar.kt
- https://github.com/compose-miuix-ui/miuix/blob/v0.9.5-rc05/miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/basic/IconButton.kt
- https://github.com/compose-miuix-ui/miuix/blob/v0.9.5-rc05/miuix-glass/src/commonMain/kotlin/top/yukonga/miuix/kmp/glass/GlassTabRow.kt

## 3. P0：会直接影响观感 / 可用性的硬伤

### P0-1 按钮规格不统一，且项目文档写错官方内边距

**证据**

- `MiuixOs4.kt:73-107` 封装 `GlassDialogButton`：默认 `minHeight=44.dp`、`minWidth=0.dp`、`insideMargin=PaddingValues(horizontal=13.dp)`、`cornerRadius=16.dp`。
- 实际调用高度分散：
  - OOBE 状态卡：38dp（`MiuixOobeContent.kt:274`）
  - 首页 Guide 卡：40dp（`MiuixHomeScreens.kt:544`）
  - 录制 / 模拟 / 首页默认：44dp
  - 作用域选择：46dp（`MiuixScopeSelector.kt:168`）
  - 路线卡片：50dp（`MiuixRouteScreens.kt:263`）
  - 弹窗动作：50dp（`MiuixOs4.kt:139/148/169`）
- `UX-FINAL.md:1349` 把 `ButtonDefaults` 的内边距写成“水平 13dp”；官方是水平 16dp / 垂直 13dp。
- `UX-FINAL.md:1353` 要求“保存按钮 40dp、inside 13dp”，与代码默认 44dp 也不一致。

**影响**

同一个 App 里出现 38 / 40 / 44 / 46 / 50 五种按钮高度，且 38 和 46 都不符合 Miuix 的 40dp 或 Glass 的 50dp 基准；在并排按钮和底部操作条上，高度差会被肉眼直接看到。文档写错后，后续改动会继续复制错误值。

**建议**

- 页面内普通按钮统一 `MiuixTheme` 的 `Button`（40dp，16/13 内边距）。
- 弹窗动作统一 `GlassDialogButton`（50dp，24 水平内边距）。
- 地图页若确实需要 44dp 紧凑玻璃按钮，单独命名为 `MapActionButton`，明确“地图特例”，不要复用 `GlassDialogButton` 默认值。
- 删除 38 / 46 两个高度；`MiuixOobeContent.kt:274`、`MiuixScopeSelector.kt:168` 优先改 50。
- 修正 `UX-FINAL.md:1349` 和 `:1353`。

### P0-2 `MiuixOs4Pill` 是可点击 Card 伪按钮，没有按压反馈 / 按钮角色 / 禁用视觉

**证据**

- `MiuixOs4.kt:311-321`：
  - 使用 `Card(onClick = onClick, ...)`；
  - 未传 `pressFeedbackType`；
  - 未传 `showIndication`；
  - `Card` 的 clickable 重载默认 `PressFeedbackType.None`、`showIndication=false`。
- `UX-FINAL.md:1037-1041` 明确要求“按钮只用 Miuix 官方组件，不要再用可点击 Card 伪装按钮”。

**影响**

“跟随 / 标准图 / 保存 / 取消”这些胶囊点击时没有下沉或高亮反馈，用户会怀疑没点中；TalkBack 也不一定会把它读成按钮；禁用态只是颜色变淡，没有禁用语义。

**建议**

- 首选改成 `Button` 或 `GlassButton` 的紧凑变体。
- 若保留 Card，至少显式设置 `pressFeedbackType = PressFeedbackType.Sink`、`showIndication = true`，并补 `Modifier.semantics { role = Role.Button; if (!enabled) disabled() }`。
- `onClick` 在禁用时传 `null`，不要只改颜色。

### P0-3 带图标胶囊的内容没有整体居中

**证据**

- `MiuixOs4.kt:323-340`：有 `icon` 时 `Row` 用 `Arrangement.spacedBy(6.dp)`，没有 `fillMaxWidth`，没有 `Arrangement.Center`。
- `Card` 的 `widthIn(min = 104.dp)` 产生的多余宽度全部留在右侧。
- 实测约束：
  - `FollowLocationPill`（`MiuixRouteRecordScreen.kt:431`）：内容约 84dp，卡片 104dp；图标 + 文字整组左偏约 10dp。
  - `MapLayerTogglePill`（`MiuixRouteScreens.kt:827`）：内容约 98dp，卡片 104dp；文字中心比卡片中心右偏约 9dp，整组左偏约 3dp。
- 文字单独看也不是稳定居中：两字“跟随”约 +2dp，三字“标准图”约 +9dp，随字数漂移。
- 说明：修完“整组居中”后，带前导图标的文字本身会自然右移约（图标 18 + 间距 6）/2 = 12dp，这是 Miuix `Button` 的正常光学布局。若验收标准是“文字自身必须居中”，需要改用 `Box`：图标绝对定位在起始侧，`Text` 单独 `fillMaxWidth().textAlign(Center)`。

**影响**

这正是实机上“胶囊文字看起来偏左 / 偏右”“最后一笔像被裁”的来源之一。无图标的“保存 / 取消”是居中的，有图标的反而不居中，观感不一致。

**建议**

```kotlin
Row(
    modifier = Modifier
        .fillMaxHeight()
        .defaultMinSize(minWidth = minWidth) // 与 Card 的 minWidth 一致，别只给无图标分支
        .padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
) { ... }
```

关键是让 `Row` 自己达到 `minWidth`，而不是让 `Card` 比 `Row` 宽；这样图标 + 文字整组会居中，也不会出现 `fillMaxWidth` 在兄弟 Row 里吃掉剩余宽度、把顶栏撑满的问题。`Card` 的 `widthIn(min = minWidth)` 可以保留，或改成固定宽度。

### P0-4 多个触控目标低于 Miuix 40dp 基准

**证据**

- OOBE “跳过引导”：13sp + 垂直 6dp，约 30dp（`MiuixOobeContent.kt:79-87`）。
- OOBE “重新检测”：13sp + 垂直 4dp，约 26dp（`MiuixOobeContent.kt:357-365`）。
- 路线编辑搜索图标：18dp clickable（`MiuixRouteScreens.kt:549-555`）。
- 路线编辑清除图标：16dp clickable（`MiuixRouteScreens.kt:580-586`）。
- 作用域删除图标：22dp clickable（`MiuixScopeSelector.kt:94-100`）。

**影响**

低于 40dp 的触控目标在手指操作时容易点不中；这也是 Miuix `IconButtonDefaults` 明确要求 40dp 的原因。

**建议**

- 图标动作统一用 `IconButton`（40dp）或 `Modifier.minimumInteractiveComponentSize()`。
- 文字动作统一用 `TextButton`（最小 40dp 高）。
- 保留 18/16/22dp 的图标视觉尺寸，但点击区必须扩到 40dp。

## 4. P1：明显偏离 Miuix / OS4 语言

### P1-1 字体系统大面积绕过 `MiuixTheme.textStyles`

**证据**

- Miuix 目录约 69 个 `Text`，只有约 11 处使用 `textStyles`，其余直接写 `fontSize`。
- 出现字号：11 / 12 / 13 / 14 / 15 / 16 / 18 / 22 / 24 / 26 / 35 / 38sp。
- Miuix 字阶只覆盖 11 / 13 / 14 / 16 / 17 / 18 / 20 / 24 / 32；12 / 15 / 22 / 26 / 35 / 38 属字阶外。
- 典型：`MiuixAboutScreen.kt:237` 用 38sp；`MiuixSettingsScreen.kt:465` 用 35sp（旧 About 死代码）；`MiuixOobeContent.kt:216` 用 26sp；`AMapTrackView.kt:217` 用 22sp；`MiuixAboutScreen.kt:286` 用 15sp；大量 12sp 辅助文字。
- 按钮字阶也偏离：`MiuixOs4Pill` 用 14sp（`MiuixOs4.kt:353`），官方 `Button` 文本用 17sp `button` 字阶；这也是“按钮不像 Miuix”的来源之一。

**影响**

同一个页面里 12/13/14/15/16 五种接近的字号混用，行高、字重、基线都不一致；Miuix 的排版节奏被打破，实机上会出现“字体大小忽大忽小”的感觉。

**建议**

- 正文统一 `body1` / `body2` / `paragraph`，辅助文字统一 `footnote1` / `footnote2`。
- 标题统一 `title1`–`title4`；品牌大数字（35/38）保留但收敛为一个 `GhostDisplayTextStyle`，不要散落。
- 删除 12/15/22/26 等中间档，就近映射到 13/16/24。
- 修正 `UX-FINAL.md:1349` 的字号/内边距描述。

### P1-2 图标语言主要是 Material，而不是 Miuix Symbol

**证据**

- Material icon import 48 行，约 29 个不同图标；Miuix Symbol 仅 6 处：
  - `AMapTrackView.kt:198` Add
  - `MainScreen.kt:546` Refresh
  - `MiuixRouteScreens.kt:200/205` Rename/Delete
  - `MiuixRouteScreens.kt:641/652` Undo
- 关键位置仍是 Material：
  - 底栏 `MainScreen.kt:799/803/807` Home/Map/Settings
  - 返回 `MiuixAboutScreen.kt:197`、`MiuixRouteScreens.kt:1002` ArrowBack
  - 搜索/清除 `MiuixRouteScreens.kt:550/581` Search/Close
  - Chevron `MiuixHomeScreens.kt:275`、`MiuixSettingsScreen.kt:596`、`MiuixAboutScreen.kt:290`

**影响**

Material Filled 图标的线重、圆角和视觉体积与 OS4 的细线 Symbol 不一致；同一屏幕上会出现“粗图标 + 细图标”混排。底栏三个图标尤其明显，直接决定第一眼是否像 HyperOS。

**建议**

- 优先替换：底栏 Home/Map/Settings、返回 Back、搜索 Search、清除 Close、ChevronForward、Layers、Location、Refresh。
- 保留确实没有对应 Symbol 的图标（如 BatterySaver / PictureInPictureAlt），但集中到一个 `FallbackIcons` 映射，避免到处混用。
- 官方图标集：https://compose-miuix-ui.github.io/miuix/guide/icons

### P1-3 搜索框不是 Miuix `SearchBar`

**证据**

- `MiuixRouteScreens.kt:537-588` 手搓搜索框：
  - 高度 44dp（`:533`）
  - 圆角 14dp（`:543`）
  - 字号 13sp（`:566`）
  - 背景 `onSurface.copy(alpha = 0.08f)`（`:554`）
  - 18dp / 16dp clickable 图标（`:549-555`、`:580-586`）
- 官方 `SearchBar.InputField`：胶囊、45dp 高、17sp、默认 `surfaceContainerHigh`、默认前导 Search 图标。

**影响**

搜索框是路线编辑页最显眼的输入控件，现在的 14dp 圆角 + 13sp 让它看起来像 Material 1.0 的搜索框，而不是 Miuix。触控目标也不达标。

**建议**

- 改用 `SearchBar.InputField`，保留外部玻璃面板。
- 若要全 OS4 搜索体验，评估 `GlassSearchOverlay`；但它是全屏 overlay，不一定适合当前内联布局。
- 至少把 14dp 圆角改成胶囊、字号 17sp、背景 `surfaceContainerHigh`、触控 40dp。

### P1-4 弹窗正文对齐不一致

**证据**

- `MiuixDialogs.kt:190-196` 确认弹窗正文居中。
- `MiuixRouteRecordScreen.kt:544-554` 放弃录制弹窗正文居中。
- `MiuixRouteRecordScreen.kt:482-493` 保存录制弹窗说明文字没有 `textAlign`，默认左对齐。

**影响**

两个相邻的录制弹窗，一个居中一个左对齐；用户会觉得“同一套弹窗排版在变”。

**建议**

- 短正文统一 `TextAlign.Center`；长列表/许可文本统一左对齐，并在组件层区分 `messageAlign`。
- `MiuixDialogs` 提供 `bodyAlign` 参数，避免每个调用点各写一套。

### P1-5 次级文字用 `copy(alpha=...)` 代替语义色

**证据**

- `MiuixRouteRecordScreen.kt:296,457`
- `MiuixSimulateScreen.kt:180,410-423,541-546,651,740`
- `MiuixRouteScreens.kt:512,572,741,757,771`

大量 `onBackground.copy(alpha=0.6/0.55/0.42/0.65/0.72)`，而不是 `onSurfaceVariantSummary` / `onSurfaceVariantActions`。在 Monet 动态色和深色模式下，手动 alpha 的对比度不稳定。

**建议**

- 说明文字统一 `onSurfaceVariantSummary`；可操作次级文字统一 `onSurfaceVariantActions`。
- 状态色单独走语义色 helper，不要用 alpha 模拟层级。

### P1-6 底部操作条与项目自己的规范冲突

**证据**

- `UX-FINAL.md:1420-1423` §46.1：凡是承载按钮的操作条一律用实心面板。
- `MiuixOs4.kt:429-434` 注释也重复了这条规则。
- 实际三个地图页底部都用了 `MiuixGlassPanel`，且内含按钮：
  - `MiuixRouteScreens.kt:605-609`
  - `MiuixRouteRecordScreen.kt:233-238`
  - `MiuixSimulateScreen.kt:225-228,287-290`
- `MiuixMapPanel` 定义在 `MiuixOs4.kt:438`，全仓库 0 调用。

**影响**

要么规范过时，要么代码违规；现在两者同时存在。透明玻璃上的按钮对比度低，实机上容易“底部太虚”，也与 §46.1 的动机（保证按钮可读）相矛盾。

**建议**

- 明确产品决策：
  - 若坚持 OS4 玻璃观感：修改 §46.1，允许“玻璃操作条 + 实心按钮”，但按钮必须有足够对比度和按压反馈。
  - 若坚持可读性：把三个底部面板换成 `MiuixMapPanel` 实心面板。
- 删除未被调用的 `MiuixMapPanel`，或真正使用它。

### P1-7 `TabRow` 仍是 OS3 基础组件，不是 `GlassTabRow`

**证据**

- `MiuixHomeScreens.kt:128-145` `CleanMiuixTabRow`：42dp 高、12dp 圆角、透明容器。
- `MiuixSimulateScreen.kt:295` 仍在使用 `CleanMiuixTabRow`。
- 官方 `GlassTabRow`：40dp 高、胶囊（半径 height/2）、TabGap 12dp、水平 16dp / 垂直 6dp、文字居中、按压 overlay。
- 路线编辑页已移除 TabRow（`MiuixRouteScreens.kt:174-179` 注释确认），因此只剩模拟页还在用 OS3 版本。

**影响**

模拟页顶部“参数 / 地图”切换是 OS3 的 12dp 圆角块，与下面的 OS4 玻璃面板不是同一代设计语言。

**建议**

- 改用 `GlassTabRow(tabs, selectedIndex, onSelect, backdrop = mapBackdrop)`。
- 如果背景是实心 Card，可传 `backdrop = null`，仍能获得 OS4 胶囊形状和按压反馈，只是没有模糊。

## 5. P2：一致性、死代码与文档偏差

### P2-1 圆角体系碎片化

实际出现的半径：14 / 16 / 18 / 20 / 22 / 23dp。

- 搜索框 14dp（`MiuixRouteScreens.kt:543`）
- 标准 Card 16dp（Miuix 默认）
- 主题预览 18dp（`MiuixSettingsScreen.kt:1064`）
- AboutCard 20dp（`MiuixAboutScreen.kt:257`）
- About 图标底 22dp（`MiuixAboutScreen.kt:224`）
- 玻璃面板 23dp（`MiuixOs4.kt:379`）

**建议**

建立 `GhostShapes`：16dp 用于卡片/按钮，20dp 用于大玻璃卡，23dp 只用于地图浮层，18/22 收敛到 16/20。不要让每个页面自己定圆角。

### P2-2 About 页与自身规范偏差

- `UX-FINAL.md:1062` 要求右侧说明文字用 `onSurfaceVariantActions` + `body2`（14sp）。
- 实际 `MiuixAboutScreen.kt:283-287` 用 `onSurfaceVariantSummary` + 15sp。

**建议**：统一为 `body2` + `onSurfaceVariantActions`，或反向更新规范；不要两边不一致。

### P2-3 About 双实现 / 死代码

- `MiuixSettingsScreen.kt:179-181` 的 `stage=6` 分支实际不可达；“关于”行直接 `onOpenAbout` 到独立 `MiuixRoute.About`（`:296-302`）。
- `MiuixSettingsScreen.kt:323,485-546` 的 `HyperOsAboutFlowHero` / `AboutScreen` 是另一套旧版式，约 220 行。
- `MiuixSimulateScreen.kt:37` 未使用 `androidx.compose.ui.window.Dialog`。
- `MiuixRouteRecordScreen.kt:54`、`MiuixDialogs.kt:34` 未使用 `OverlayDialog`。

**建议**：删除不可达的 About 旧实现和未使用 import；只保留一个 About 入口。

### P2-4 Card 内仍有 `HorizontalDivider`

- `UX-FINAL.md:960` 说 Miuix 卡片靠行内边距分隔，不画 `HorizontalDivider`。
- 实际 `MiuixHomeScreens.kt:497`、`MiuixOobeContent.kt:367` 仍在 Card 内使用。

**建议**：删除分隔线，用间距和分组标题分隔；若确需分隔，改用 `BasicComponent` 自带的分隔规则。

### P2-5 模拟页胶囊布局与文档相反

- `UX-FINAL.md:1490-1491` 要求第二行改成“左对齐 + 尾部占位”。
- 实际 `MiuixSimulateScreen.kt:191-208` 仍是 `Spacer(weight(1f))` + 右对齐；`MiuixRouteRecordScreen.kt:212-227` 同版式。

**建议**：二选一，代码改左对齐或文档改回右对齐；不要留下“文档说左、代码做右”。

### P2-6 地图缩放控件用文字 `−` 代替 Miuix 图标

- `AMapTrackView.kt:214-219`：缩小符号是 `Text("−")`，22sp；上方是 18dp `Symbol.Add` 图标。
- 两者光学重量、基线、点击反馈不一致。

**建议**：用 Miuix Symbol 的 Remove/Minus 图标；若库中没有，用同线重的矢量路径，不要用字体字符。

### P2-7 状态色重复且是 iOS 调色板

- `MiuixHomeScreens.kt:100-103` `miuixStatusAccent` 定义 OK `0xFF34C759` / ERROR `0xFFFF453A` / WARN `0xFFFFB020`，注释称“唯一一份”。
- `MiuixRouteRecordScreen.kt:193-200,274`、`MiuixSimulateScreen.kt:179,689` 仍直接写同值颜色。
- 这三个值是 iOS 系统色，不是 HyperOS 语义色；深色模式也没有对应变体。

**建议**：抽出 `GhostStatusColors`，所有状态（OK/ERROR/WARN/IDLE）统一取色；若要 OS4，换成 HyperOS 的语义绿/红/橙，并提供 dark 变体。

### P2-8 自绘玻璃面板绕过 squircle 与官方 Glass 材质

- 全局 `LocalSquircleEnabled provides true`（`MainScreen.kt:783`）。
- 但 `MiuixGlassPanel` 用 `.clip(RoundedCornerShape)`（`MiuixOs4.kt:383-389`），`MiuixOs4Pill` 的 `border` 用 `RoundedCornerShape(16.dp)`（`:318`）。
- 它们与官方 `Card` / `GlassCard` 的 squircle 轮廓在连续曲率上会有细微差异。
- `MiuixGlassPanel` 还是自绘 `textureBlur` + 12dp shadow，不是官方 `GlassPanel` 的材质参数。

**建议**：评估官方 `GlassPanel` / `GlassSurface`；若继续自绘，至少统一使用 `squircleSurface` 轮廓，并把 blur/shadow 参数收进一个 `GhostGlassTokens`。

### P2-9 所有 GlassDialog 都传 `backdrop = null`

- `MiuixAboutScreen.kt:377`
- `MiuixDialogs.kt:186,228`
- `MiuixRouteRecordScreen.kt:478,540`
- `MiuixSimulateScreen.kt:673`

6 个 `GlassDialog` 调用全部传 `backdrop = null`。

按 Miuix 语义，`backdrop=null` 时 `GlassDialog` 使用不透明 `containerColor`，不是真正的背景模糊。项目注释解释这是为避免页面 layerBackdrop 自采样导致 RenderThread 栈溢出，属于工程折衷。

**影响**：弹窗是“OS4 形状 + 不透明底”，不是 OS4 实时玻璃；与底栏/顶栏的真实模糊不是同一材质。

**建议**：如果性能允许，给弹窗单独建一个不含弹窗自身的 backdrop；否则在规范中明确“弹窗使用不透明 OS4 容器色”，避免被误认为全量玻璃。

### P2-10 顶栏 progressive blur 被自绘 band 替代

- `MainScreen.kt:993`、`MiuixAboutScreen.kt:188` 均 `progressiveBlur = false`。
- 改用自绘 `MiuixOs4TopBlurBand`（`MiuixOs4.kt:204+`）。
- `UX-FINAL.md:1448-1455` 解释：库内 progressiveBlur 依赖滚动判定，外部 ScrollState 下不生效。

**结论**：这是功能替代，不是纯官方实现；视觉上可接受，但要在规范中标注为“项目兼容层”，不要写成“完全使用官方 OS4”。

## 6. 已符合 / 做得好的部分

- 五个 Miuix 模块统一 `0.9.5-rc05`（`app/build.gradle.kts:164-170`），没有版本分裂。
- Monet 动态取色映射正确（`MainScreen.kt:419-424`），Squircle 全局开启。
- 主壳使用 `GlassNavigationBar`（`MainScreen.kt:796-820`）、`GlassTopAppBar`（`:985-1009`）、`GlassIconButton`（`:1000`），底栏/顶栏有真实 layerBackdrop。
- 对话框统一 `GlassDialog`（`MiuixDialogs.kt:182` 等），删除类使用 Destructive role（`MiuixRouteScreens.kt:312-320`）。
- 设置页 preference 体系走官方 `SwitchPreference` / `SliderPreference` / `GlassDropdownPreference`（`MiuixSettingsScreen.kt:1159-1185`）。
- About 页主体走 `GlassTopAppBar` + `GlassCard` + `BasicComponent`（`MiuixAboutScreen.kt:181-298`）。
- 路线卡片 50dp、Dialog 动作 50dp、默认 `IconButton` 40dp 的位置符合 Glass / Miuix 规格。
- 无图标胶囊（保存/取消）文字居中；`MiuixOs4Pill` 的 14sp 字号和 20sp 行高消除了“最后一笔被裁”。

## 7. 修复顺序

### 第一批（P0，建议先做）

1. 统一按钮 token：页面 40dp / 16×13；弹窗 50dp / 24；删除 38、46。
2. 把 `MiuixOs4Pill` 从 Card 改成真按钮，或补齐 `Sink` 反馈 + `Role.Button` + 禁用语义。
3. 带图标胶囊 `Row` 改 `defaultMinSize(minWidth)` + `Arrangement.Center`；修 104dp 内容偏移（不要用 `fillMaxWidth`，会吃掉兄弟 Row 的剩余宽度）。
4. 所有图标/文字动作触控区 ≥40dp。
5. 修 `UX-FINAL.md:1349` / `:1353` 的错误内边距。

### 第二批（P1，统一设计语言）

6. 搜索框换 `SearchBar.InputField`（45dp / 17sp / 胶囊 / `surfaceContainerHigh`）。
7. 模拟页 `TabRow` 换 `GlassTabRow`。
8. 底栏/返回/搜索/Chevron 换 Miuix Symbol。
9. 字体全面迁移到 `textStyles`；12/15/22/26 就近映射。
10. 弹窗正文统一 `TextAlign.Center`（长列表除外）。
11. 次级文字换 `onSurfaceVariantSummary/Actions`。

### 第三批（P2，清理与规范）

12. 底部操作条二选一：实心 `MiuixMapPanel` 或修改 §46.1 允许玻璃 + 实心按钮。
13. 圆角收敛到 16/20/23 三档。
14. 删除旧 About 实现（约 300 行）和未使用 import。
15. 状态色抽 helper，换 HyperOS 语义色 + dark 变体。
16. 评估官方 `GlassPanel` / squircle 轮廓，减少自绘玻璃参数漂移。

## 8. 验收清单

- [ ] 所有按钮高度 ∈ {40dp, 50dp}，无 38/44/46。
- [ ] 所有胶囊图标 + 文字整体居中，104dp 内左右留白差 ≤1dp。
- [ ] 所有可点击目标 ≥40dp；TalkBack 读作 Button。
- [ ] 搜索框为 45dp / 17sp / 胶囊 / `surfaceContainerHigh`。
- [ ] 模拟页 Tab 为 `GlassTabRow` 40dp 胶囊。
- [ ] Miuix 页面无 Material Filled 图标（保留项有统一 fallback 映射）。
- [ ] 所有 `Text` 使用 `MiuixTheme.textStyles` 或 `GhostDisplayTextStyle`。
- [ ] 弹窗正文对齐一致；短正文居中，长列表左对齐。
- [ ] 状态色只从 `GhostStatusColors` 取。
- [ ] 底部操作条与 `UX-FINAL.md` §46.1 一致。
- [ ] `MiuixMapPanel` 有调用或删除。
- [ ] `MiuixSettingsScreen` 无不可达 stage 6 / 旧 About。

## 9. 备注

- 本轮是静态审计，未在真机上逐页截图；P0-3 的偏移量由布局约束计算，建议修完后用 360dp / 411dp 两种宽度各截一张图复核。
- 审计阶段未改动源码，避免覆盖仓库中已有的未提交改动（`app/build.gradle.kts`、`XposedManager.kt` 等）；后续修复见第 10 节。
- Miuix 最新版核实地址：https://github.com/compose-miuix-ui/miuix/releases

## 10. 本轮修复记录（2026-12-07）

审计之后已按“该修的修”落地两批可安全修改项，源码不再是审计时的原样。

### 已修

- [x] `MiuixOs4Button` 改用官方 `GlassDialogButtonDefaults`：50dp 高、水平 24dp 内边距、16dp 圆角；删除 OOBE / 作用域 / 引导卡上 38/40/44/46dp 的手写高度。
- [x] `MiuixOs4Pill` 从可点击 `Card` 改为官方 `Button`：保留 `Role.Button`、按压 indication、禁用色与禁用语义；Row 使用 `Arrangement.Center`，图标 + 文字作为整体居中；默认高度从 44dp 降到 40dp。
- [x] 路线编辑页手搓搜索框替换为官方 `InputField`：45dp 胶囊、17sp、默认 Search / Clear 图标与清除按钮。
- [x] 模拟页 `CleanMiuixTabRow` 替换为官方 `GlassTabRow`：40dp 胶囊、12dp gap、文字居中、按压反馈；旧封装已删除。
- [x] OOBE「跳过引导 / 重新检测」从 13sp 可点击 `Text` 改为 `TextButton`，40dp 最小触控高度。
- [x] 作用域选择器删除图标从 22dp `clickable` 改为 40dp `IconButton`。
- [x] 录制页保存弹窗说明文字补 `TextAlign.Center`，与放弃弹窗一致。
- [x] 录制 / 模拟 / 设置页若干次级文字从 `onBackground.copy(alpha)` 改为 `onSurfaceVariantSummary`；About 右侧 value 改 `body2 + onSurfaceVariantActions`。
- [x] About 返回 / Chevron、共享返回键改用 Miuix Symbol `Back` / `ChevronForward`。
- [x] 底栏 Home / Map / Settings、顶栏 Back、路径页 Recording / Add 改用 Miuix Symbol。
- [x] 首页/设置 Chevron、首页状态 OK/Error、弹窗成功勾选改用 Miuix Symbol；Warning 没有 1:1 图标，保留 Material 避免语义错。
- [x] 模拟页第二行高度从 44dp 收到 40dp；右对齐保留，`UX-FINAL.md` §48.3 已同步为“weight 占位 + 右对齐”，代码与文档一致。
- [x] 底部操作条最终采用“玻璃面板 + 实心/tonal 按钮”；`UX-FINAL.md` §46.1 已同步，未再强制实心 `MiuixMapPanel`。
- [x] 删除无调用点的 `MiuixMapPanel`，连同 `Card` / `CardDefaults` import。
- [x] 状态色集中到 `MiuixTokens.kt` 的 `GhostStatusColors`，首页自检、OOBE、录制、模拟不再各写一套裸色值。
- [x] 圆角收敛到 `GhostShapes` 三档：控件 16dp、大卡片 20dp、地图浮层 23dp；ThemePreview 18dp 和 About 图标底 22dp 已并入 20dp。

### 未修

- [ ] 字体系统全量迁移（仍有 12/15/22/26/35/38sp 字阶外字号）。
- [ ] 剩余 Material Filled 图标：首页 Warning / 权限引导、设置分类图标等；Miuix Symbol 没有 1:1 的 Warning，不能硬换。
- [ ] 6 个 `GlassDialog` 的 `backdrop = null`（退化为不透明，不是真模糊）。
- [ ] `MiuixGlassPanel` / 自绘玻璃 vs 官方 `GlassPanel`；`MiuixOs4TopBlurBand` vs 官方 `progressiveBlur`。
- [ ] 地图缩放“−”仍是 22sp 文字；Miuix Symbol 没有对应的 Minus，硬换会变成删除语义。
- [ ] `MiuixSettingsScreen` 不可达旧 About 实现、Card 内 `HorizontalDivider` 清理。

### 验证

- `:app:compileDebugKotlin`：通过。
- `:app:assembleRelease`（`build.cmd release-v8a`）：通过，产物 `app/build/outputs/apk/release/app-arm64-v8a-release.apk`，25,607,900 bytes（约 24.42 MB），SHA-256 `FD173ACE1F85558ACD0EDEDA6B73354CD9A6CF545177FF2ED39295E385961D6D`。
- 未做真机/模拟器截图验收：当前 `adb devices` 无设备。

## 11. OOBE 重设计：HyperOS 风格（2026-12-07）

### 结论

Miuix 官方没有现成的 OOBE / Onboarding 页面或组件。完整拉取 `compose-miuix-ui/miuix` 仓库后，`example` 模块只有 `MainPage` / `SettingsPage` / `AboutPage` / `ComponentPage` / `GlassPage` 等通用组件页；检索 `Oobe|OOBE|Onboarding|Welcome|FirstRun|Intro` 无页面级命中。因此不能直接引用官方模板，只能在官方组件上自建。

### 新版式（参考 HyperCeiler 内置的原生 OOBE）

HyperCeiler 2.11.171 的 APK 里带了一套 `fan.provision`（HyperOS 原生 Provision）OOBE。拆包后的关键规格：启动页 90dp 品牌图标 + 320x45 字标 + 70dp 圆形下一步 + 全屏奶油白→粉→长春花蓝渐变；详情页 56dp 顶栏（40dp 返回）、70dp 预览图、32sp 居中标题、14sp 副标题、底部 50dp 主按钮（最大 336dp、16dp 圆角）；完成页 90dp 图标 + 字标 + 24sp 状态 + 50dp 按钮。原生 OOBE 没有进度条。

`MiuixOobeContent.kt` 已从“10 步逐页换皮”改成原版的 5 页流程，不再保留每步状态卡和 `N / M` 页数：

- 启动页：固定奶油白→粉→长春花蓝渐变、104dp 品牌图标、32sp `GhostRun` 字标、70dp 黑色 60% 圆 + 白色 31×22 箭头；没有顶栏、进度条、说明段落和要点列表；圆钮用 `Column(horizontalAlignment = CenterHorizontally)` + 权重块底部居中，不再左对齐。
- 权限设置：56dp 顶栏（40dp 返回）、70dp 预览图、32sp `title1` 居中标题、14sp `body2` 副标题；权限项合并为两组 56dp 列表行，行右侧只放状态图标，整行轻触直接触发 `OobeActions.runAction(step.primaryAction/secondaryAction)`；底部 50dp 主按钮（最大 336dp）+ 40dp「跳过」。
- 注入作用域：同一套详情模板 + `MiuixScopeSelector(showRequestButton = true)`，下一步前刷新检查。
- 协议与声明：同一套详情模板 + 说明卡 + 40dp 复选框；未勾选时「下一步」禁用，保留「跳过」。
- 完成页：96dp 品牌图标 + `GhostRun` 32sp 字标 + 24sp 状态 + 50dp「开始使用」；不再堆放检查汇总卡。
- 返回：每页顶部返回 + 系统返回按页回退；完成页不再提供返回。
- 动效：页面切换 220ms 淡入 / 140ms 淡出。

### 规范

- 标题使用 Miuix `title1`（32sp），完成页状态 `title2`（24sp），正文 `body1` / `body2`，注释 `footnote1` / `footnote2`；OOBE 不新增字阶外字号。
- 所有按钮仍走 `MiuixOs4Button` / 官方 `TextButton` / `IconButton`；主按钮 50dp，文字按钮与返回键 40dp，触控目标不低于 40dp。
- 启动页圆形下一步 70dp、35dp 圆角，是官方 `IconButton` 的尺寸变体，不是自绘按钮；箭头用 `ic_oobe_arrow.xml` 复刻原版 31×22 路径。
- 不再使用进度条和 `N / M` 页数；原版 OOBE 没有这两项。
- 启动页固定浅色原生渐变，不随深色主题降级；进入该页时通过 `OobeSystemBars` 强制深色状态栏/导航栏图标，离开后按 Miuix 主题恢复。
- 权限页需要跨 step 触发动作，因此 `OobeActions` 新增 `runAction: (OobeActionKind) -> Unit`；M3e / Coui 不受影响。

### 验证

- `:app:compileDebugKotlin`：通过。
- `build.cmd release-v8a`：通过，APK 25,627,008 bytes（约 24.44 MB），SHA-256 `68308B914DD494CACB8B3778B04AD3C823391537CACB5F8223598F60F97B2686`。
- 未做真机截图验收：当前无 adb 设备；建议在 360dp / 411dp 两种宽度各跑一次首次启动，重点看启动页圆钮是否水平居中、权限行 56dp 是否被文字撑高、底部固定条是否遮挡内容。
