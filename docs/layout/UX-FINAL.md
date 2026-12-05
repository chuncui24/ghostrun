# GhostRun UX FINAL（单一真源）

> 状态：v1 合并稿，2026-11-21。
> 来源：ux-v2.md / ux-v3.md / ux-v4.md / ready-vs-todo.md / research-runlink.md / research-lsposed-scope.md / research-libxposed-origin.md / naming-conventions.md。
> 原则：本文件是 UX 唯一真源；之后的 UI 改动先改这里，再改代码。

---

## 0. 项目前提

| 项 | 值 | 说明 |
|---|---|---|
| 项目 | GhostRun | 重写的模拟定位 / 路线跑步工具 |
| 工作区 | D:/Agent_All/DSH_Tinker_折腾 | Windows 路径 |
| UI 库 | Miuix（top.yukonga.miuix.kmp:miuix-ui-android:0.9.4） | 核心 UI 体系（MIUI / HyperOS 风格），主构建变体为 miuix；原 Material3 (m3e) 仅作为过渡/回退基线 |
| 主交付产物 | app-miuix-debug.apk | `cmd /c build.cmd assembleMiuixDebug` |
| minSdk | 31（Android 12，规划下探至 26/Android 8.0） | 当前卡点为 TestProvider ProviderProperties 约束；后续增加版本分支即可支持 Android 8.0（Miuix 原生支持 API 24+，无需开 Material 线） |
| compileSdk / targetSdk | 37 | Compose BOM 与 AGP 要求 |
| 坐标约定 | 全链路 WGS-84 | GCJ-02 只在接高德底图那一步转换 |
| 构建 | build.cmd | 不直接调用 gradlew.bat，避免 JDK 25 问题 |

---

## 1. 总信息架构

底部导航固定三项：

```
首页      路径      设置
概览      路线      全局配置
```

- 原「模拟」页取消：模拟是某条路线的二级动作，不是独立一级入口。
- 原「工具」页取消：导入/导出放入路径列表页；录制放入路径列表页；路线校验放入设置页。
- 二级页面不使用 TopAppBar，只保留一个 48dp 窄条：`← 返回 + 当前路径名`。

---

## 2. 首页：环境概览

风格参考 LSPosed Daemon 概览页：顶部大状态卡 + 下面信息行 + 底部按钮。

```
┌───────────────────────────────┐
│  GhostRun                     │
│                               │
│  ┌─────────────────────────┐  │
│  │  可用                    │  │
│  │  环境检查 7/7 通过       │  │
│  │              (大对勾)    │  │
│  └─────────────────────────┘  │
│                               │
│  root            uid=0(root)  │
│  LSPosed         2.1.1-it     │
│  模块启用        已启用        │
│  作用域          已勾选        │
│  模拟位置权限    已授予        │
│  定位权限        已授予        │
│  前台服务        可启动        │
│                               │
│  [ 一键修复 ]  [ 重新检测 ]    │
└───────────────────────────────┘
```

### 2.1 自检项

| 检查 | 判定方式 | 不通过时动作 |
|---|---|---|
| root | 路径无关四法并试：`su -c id`、`/proc/self/status` Uid、magisk/ksud 包、`/data/adb/` 可读性 | 显示未 root，提示可能影响能力 |
| LSPosed 激活 | `XposedBridge.getXposedVersion()` 或服务 binder 是否连上 | 提示安装/激活 LSPosed |
| **模块启用** | LSPosed 管理器是否勾选 GhostRun 模块 | 提示去管理器启用；只 approve scope 不够 |
| 作用域 | `XposedService.getScope()` 是否包含目标包 | 调 `requestScope()` |
| 模拟位置权限 | `AppOpsManager.OPSTR_MOCK_LOCATION` | 跳开发者选项 |
| 定位权限 | `checkSelfPermission` | 跳应用权限页 |
| 前台服务 | Manifest 声明 + 权限检查 | 跳应用信息页 |

大状态卡可点开查看完整七项明细。

---

## 3. 路径页一级：路线列表

```
┌───────────────────────────────┐
│  路径        ＋新建  录制  ⋯   │
├───────────────────────────────┤
│  晨跑 · 2.4 km · 闭环      ⌄  │
│  ───────────────────────────  │
│      [ 路线编辑 ]             │
│      [ 开始模拟 ]             │
│      [ 重命名 ] [ 删除 ]      │
├───────────────────────────────┤
│  操场跑道 · 400 m · 开环    ⌄  │
│  ...                          │
└───────────────────────────────┘
```

- `＋新建`：创建空白路线，进入路线编辑。
- `录制`：入口预留，归属路径页。
- `⋯`：导入 / 导出，归属路径页。
- 路线卡片展开后显示二级动作：路线编辑 / 开始模拟 / 重命名 / 删除。

---

## 4. 路线编辑页（二级）

```
┌───────────────────────────────┐
│  ← 返回        晨跑           │
├───────────────────────────────┤
│  地图 / 画布  weight(1f)      │
│  · 点地图加点                  │
│  · 点首点弹「闭合路线」        │
├───────────────────────────────┤
│  工具条  撤销 · 清空 · 示例跑道 │
├───────────────────────────────┤
│  轨迹处理  加密 · 圆角 · 平滑   │
└───────────────────────────────┘
```

### 4.1 地图策略

| 阶段 | 方案 | 状态 |
|---|---|---|
| A | 编辑页接高德在线底图，能缩放，需联网，零协议风险 | ✅ 已确认：本轮只做 A |
| B | 编辑完截图存 app 私有目录给模拟页用，不能缩放 | ⏸ 本轮不做 |
| C | 可缩放离线瓦片：OSM/osmdroid 或高德瓦片缓存 | ⏸ 本轮不做 |

注意：高德协议不允许抓缓存瓦片用于离线；OSM/ODbL 允许非商用缓存但国内数据略弱。

### 4.2 闭环交互

删掉常驻「闭环/开环」开关。闭环改成画布内交互：

1. 点数 >= 3 时，首点圆点变亮。
2. 点首点后，在首点上方弹一个自绘气泡按钮「闭合路线」。
3. 点按钮后 `track.loop = true`，画出末点到首点的半透明回程虚线。
4. 已闭合时按钮文案改为「取消闭合」。

在 Miuix + 高德地图中，点数 >= 3 时点击首点（20m 阈值内）直接切换闭环状态，地图立即更新首尾闭合折线与起点标记，避免弹出复杂气泡遮挡地图视野。

### 4.3 轨迹处理

保留：加密 / 圆角 / 平滑 / 简化。
参数暂写死：加密 5m、圆角 6m/45°、平滑 6m/3m、简化 2m。
按钮反馈显示 `N -> M 点`。

---

## 5. 开始模拟页（二级）

```
┌───────────────────────────────┐
│  ← 返回        晨跑           │
├───────────────────────────────┤
│  运行中                       │
│  里程      步数     步频  用时 │
│  128.4m    214     171   02:14│
├───────────────────────────────┤
│  [速度][步频][步幅][联动]      │
│  速度  ───────●────────        │
│  2.80 m/s  (10.1 km/h)        │
├───────────────────────────────┤
│  [ 启动模拟 ]    [ 停止 ]      │
└───────────────────────────────┘
```

- 模拟页纯净：不显示点位列表。
- 默认参数 tab：速度。
- 4 个 tab 共用同一份 `SimulationConfig`，切换只换显示，不重置值。
- 单 tab 内只有一个大滑条，占满整行宽度，便于手指操作。

### 5.1 参数 tab 内容

| tab | 内容 | 说明 |
|---|---|---|
| 速度 | 目标速度滑条 | 非线性 1.6 次幂映射，沿用 core 的 speedFromSlider/sliderFromSpeed |
| 步频 | 基准步频滑条 | 120–200 spm |
| 步幅 | 步幅滑条 | 0.5–1.5 m/步 |
| 联动 | 开关 + 比例 + 降级说明 | 本轮先占位；✅ 已确认：步频模式下也支持联动 |

### 5.2 无限跑

- 无限跑做成开关，默认关。
- 关闭时显示圈数滑条，跑完自动停，显示第 N 圈 / 共 M 圈。
- 开启时隐藏圈数滑条，跑到终点自动回起点继续，只显示累计里程。
- 内部先用 `Int.MAX_VALUE` 传给 core 的 loopCount，不改 core。

---

## 6. 全局速度上限

- 位置：设置页「安全」一节。
- 默认值：5.0 m/s（约 18 km/h）。
- 范围：1.0–12.0 m/s；保留 0 = 不限给高级用户，但 UI 默认不展示 0。
- 作用范围：传统速度模式、步频模式、联动模式全都受它约束。
- 实现：复用 core 的 `SimulationConfig.maxSpeedMps` + `clampSpeed()`。

---

## 7. 后台、墓碑与恢复

| 情况 | 行为 |
|---|---|
| 按 Home / Activity 缓存 | Service 继续跑，回来显示最新进度 |
| Activity 被销毁（墓碑） | Service 继续，Activity 重建后从 SharedPreferences 读最新进度 |
| 进程被杀 | START_STICKY 重启服务，从上次落盘进度继续，不跳默认坐标 |
| 服务也被杀 | 无注入，位置回到真实位置，是安全降级 |

现有机制：独立 HandlerThread + 5 秒落盘 + START_STICKY + restoreOrLoadConfig。
✅ 已确认：本轮不做通知栏停止按钮，也不做「已从上次位置恢复」提示；先把核心 UX 和联动做完。

---

## 8. 真实跑步联动

调研结论来自 `research-runlink.md`。

### 8.1 传感器

- `TYPE_STEP_DETECTOR` 优先，`TYPE_STEP_COUNTER` 兜底。
- Android 10+ 需要 `ACTIVITY_RECOGNITION` 权限。
- 原项目 detector 用 event.values[0]，counter 用差分；我们沿用这个思路。

### 8.2 比例语义

- 采用**乘数语义**：真实跑 1 米 -> 模拟推进 `ratio` 米。
- `ratio = 2` 即「跑一圈顶两圈」，符合用户直觉。
- 范围 0.5–3.0，默认 1.0，滑条。
- 不使用原项目的门槛语义（原项目 ratio=0.5 才相当于跑一圈顶两圈，反直觉）。

### 8.3 换算与推进

- 步数 -> 距离：`meters = steps / stepsPerMeter = steps * strideMeters`。
- 不引入新的 stepsPerMeter 概念，和 core 的 `strideMeters` 统一。
- 攒够推进距离后，**while 循环补完所有可推进帧**（不照抄原项目每次事件最多一帧）。
- 所有推进后的速度仍要经过全局速度上限 `clampSpeed()`。

### 8.4 原项目缺陷不照抄

| 缺陷 | 我们的处理 |
|---|---|
| 无超时兜底 | ✅ 已确认：30 秒无步数时自动切回传统速度模拟，并提示已降级 |
| 无降级 | ✅ 已确认：无传感器或无权限时禁用联动按钮并提示去授权；传统模拟仍可用 |
| 每次事件最多推进一帧 | 改成 while 循环补完 |

---

## 9. LSPosed 作用域接入

结论来自 `research-lsposed-scope.md` 和 `research-libxposed-origin.md`。

- libxposed 是独立 org，Apache-2.0；LSPosed 是它的下游实现方。
- 依赖：`io.github.libxposed:api:102.0.0`（compileOnly）。
- Manifest 声明 ContentProvider：authority = `<包名>.XposedService`，类用 `io.github.libxposed.service.XposedProvider`。
- Application 早期调用 `XposedServiceHelper.registerListener()`，只调一次。
- 通过 `XposedService.requestScope(listOf(目标包), callback)` 请求作用域。
- 用户确认走 LSPosed 通知栏 Approve / Deny / Never Ask。
- **最大坑**：approve 只写 scope，不 enable 模块；模块未 enable 时照样不注入。
- 版本要对齐：LSPosed 本地 checkout 是 libxposed 100 世代（5 态 callback），服务 AIDL 是 102 世代（2 态）。

---

## 10. 设置页

| 区块 | 内容 |
|---|---|
| 安全 | 全局速度上限 |
| 路线检查 | (0,0) 点、境外点、跳变 > 50m、重复点 |
| GNSS | 卫星数抖动、路径抖动、海拔抖动 |
| 配速 | 默认模式、步频/速度换算说明 |
| 外观 | 主题、是否显示诊断信息（预留） |

---

## 11. 已明确清单

| # | 事项 | 状态 |
|---|---|---|
| 1 | 导航三项 | 已定 |
| 2 | 路径页两级 | 已定 |
| 3 | 二级页去 TopAppBar | 已定 |
| 4 | 首页概览风格 | 已定 |
| 5 | 闭环画布自绘交互 | 已定 |
| 6 | 无限跑开关 | 已定 |
| 7 | 全局速度上限 | 已定 |
| 8 | 联动比例乘数语义 | 已定 |
| 9 | 步数换算用 strideMeters | 已定 |
| 10 | 联动缺陷不照抄 | 已定 |
| 11 | LSPosed scope 接入方案 | 已定 |
| 12 | UI 库选型：Miuix 作为主 UI 体系替代 M3E | 已定（主交付变体 miuixDebug） |

---

## 12. 界面确认状态

所有未决项已在 Agent 界面确认，结果见第 13 节。文档正文已同步回填。
---

## 13. 界面确认结果（2026-11-21）

| 问题 | 选择 | 落地位置 |
|---|---|---|
| 地图方案 | 先只做阶段 A | §4.1 |
| 联动 30 秒无步数 | 自动切回传统速度模拟 | §8.4 |
| 无传感器/无权限 | 禁用联动按钮并提示去授权 | §8.4 |
| 步频模式联动 | 支持 | §5.1 |
| 通知栏停止按钮 / 已恢复提示 | 都不做 | §7 |
| 无限跑内部实现 | UI 传 Int.MAX_VALUE，core 不改 | §5.2 |

### 13.1 实现约束补充

1. 地图阶段 A 意味着：路线编辑页接高德在线底图，能缩放，需联网；不做截图，不做离线瓦片。
2. 联动超时后自动切回传统速度模拟时，必须给用户一个明确提示，避免用户以为仍在真实联动。
3. 无传感器或无 `ACTIVITY_RECOGNITION` 权限时，传统模拟仍可用，但联动按钮禁用并显示授权提示。
4. 步频模式支持联动：联动开启后，真实传感器给步数，速度/步频滑条按原有规则变灰。
5. 通知栏停止按钮和已恢复提示本轮不做，但不要删除现有 PendingIntent 回主页能力。
6. 无限跑用 `Int.MAX_VALUE` 传给 core，不改 core；实现后观察 `loopIndex` 是否溢出。
---

## 14. 实现进度记录

### 14.1 第一步：可跑壳（2026-11-21 完成）

已完成：

1. **底部导航改成三项**：首页 / 路径 / 设置，移除一级「模拟」「工具」入口。
2. **首页概览壳**：大状态卡 + 七行自检项 + 一键修复 / 重新检测；root / LSPosed / 模块启用 / 作用域显示「待接入」，定位权限、模拟位置权限、前台服务为真实检测或声明校验。
3. **路径页保留现有 RouteDrawScreen**：所有加点、撤销、轨迹处理、启停回调未改。
4. **无定位权限时只在路径页显示申请入口**：首页和设置仍可进入。
5. **设置页先占位**：明确写明下一步会接入全局速度上限、路线检查和 GNSS 参数。

新增/修改文件：

| 文件 | 变化 |
|---|---|
| `app/ui/MainScreen.kt` | 三项导航 + 页面分发 + 首页自检数据刷新 |
| `app/ui/HomeCheckScreen.kt` | 新增首页概览壳 |
| `app/home/EnvironmentChecker.kt` | 新增自检数据源，先接权限类检测，其他项标记待接入 |

验证：

```
cmd /c build.cmd :app:compileDebugKotlin   -> BUILD SUCCESSFUL
cmd /c build.cmd check                     -> BUILD SUCCESSFUL
core: OK (143 tests)  editor: OK (9 tests)  lint: pass
```

说明：编译 sub-agent 卡住，已按用户要求停止并改由 lead 本地执行；完整检查结果如上。
---

## 15. 真机反馈修复（2026-11-21）

### 15.1 用户反馈

1. 模拟位置 AppOps 检测不正常。
2. 路径页没有落实「以选择路径为主」的思路。
3. 6 个点加密后自动变成约 100 个点。
4. 点位太多后无法按到下方模拟开关。

### 15.2 修复内容

| 问题 | 修复 | 文件 |
|---|---|---|
| AppOps 检测不稳 | 改为「AppOps 或实测 addTestProvider」双通道；实测用临时 provider `ghostrun_mock_probe`，不碰 GPS/NETWORK | `app/location/MockLocationPermission.kt` |
| 首页与启动闸门不一致 | 首页 EnvironmentChecker 与 MainActivity 启动前检查都改用同一个 helper | `EnvironmentChecker.kt`、`MainActivity.kt` |
| 路径页不是选择路径为主 | 改成一级路径列表 → 二级「路线编辑 / 开始模拟」 | `ui/RouteFlowScreens.kt`、`ui/MainScreen.kt` |
| 点位太多挡住模拟按钮 | 模拟页与编辑页分离；模拟页不再显示点位列表，启动/停止固定在页面底部 | `ui/RouteFlowScreens.kt` |
| 加密点数暴涨 | 画布比例从 1px=1m 改成 1px=0.5m；加密步长从 5m 提高到 20m，圆角/平滑/简化参数同步放宽 | `ui/RouteCanvas.kt`、`ui/RouteFlowScreens.kt` |

### 15.3 当前路径页结构

```
路径 Tab
  └─ 一级：路径列表
       ├─ 路线编辑（画布 + 工具条 + 轨迹处理，无模拟按钮）
       └─ 开始模拟（状态四宫格 + 参数 tab + 固定启停）
```

闭环交互仍按 UX-FINAL：点数 >=3 时点首点切换闭合；本轮先用「点击首点」直接切换，后续再升级为自绘气泡按钮。

### 15.4 验证

```
cmd /c build.cmd :app:compileDebugKotlin --no-daemon -> BUILD SUCCESSFUL
cmd /c build.cmd assembleDebug --no-daemon            -> BUILD SUCCESSFUL
```

新 APK：`app/build/outputs/apk/debug/app-debug.apk`。
---

## 16. Miuix PoC（2026-11-21）

### 16.1 目标

仅验证 Miuix 在当前 GhostRun 工程里的可行性：依赖能否解析、Compose 版本能否共存、首页和底导换成 Miuix 后观感如何。
不改业务逻辑，不做全量迁移。

### 16.2 实施

| 项 | 内容 |
|---|---|
| flavor | 新增 `ui` flavor：`m3e` / `miuix` |
| 依赖 | `miuixImplementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")` |
| m3e 源集 | 原 `MainScreen.kt` 移到 `app/src/m3e/kotlin/...` |
| miuix 源集 | 新增 `app/src/miuix/kotlin/com/ghostrun/app/ui/MainScreen.kt` |
| Miuix PoC 范围 | `MiuixTheme` + `Scaffold` + `NavigationBar` + 首页概览；路径/设置页在 miuix flavor 里显示占位 |
| 共用逻辑 | EnvironmentChecker / MockLocationPermission / Service / Store 全部保持 main 源集不动 |

### 16.3 验证

```
cmd /c build.cmd :app:compileM3eDebugKotlin :app:compileMiuixDebugKotlin --no-daemon
BUILD SUCCESSFUL

cmd /c build.cmd assembleM3eDebug assembleMiuixDebug --no-daemon
BUILD SUCCESSFUL
```

产物：

- `app/build/outputs/apk/m3e/debug/app-m3e-debug.apk`
- `app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

### 16.4 结论

Compose 1.12/1.13 混图在编译阶段**未炸**，PoC 可安装。接下来需要真机对比首页视觉与交互流畅度，再决定是否继续迁移。

### 16.5 已知警告

- Miuix PoC 的 HelpOutline 图标使用旧 `Icons.Filled.HelpOutline`，有 deprecated 警告，不影响编译。
- 原有 `Slider` 旧重载仍有 deprecated 警告。
---

## 17. UI 库决策确认（2026-11-21 确认，2026-11-24 全面落地）

- **正式决策**：项目 UI 正式转向 **Miuix (`top.yukonga.miuix.kmp`)**，作为唯一的演进主 UI 体系；原有 `m3e` flavor 封存保留为回退基线。
- **落地范围**：
  - 首页：LSPosed daemon 风格的紧凑自检状态卡 + 二级权限引导列表（`MiuixHomeScreens.kt`）；
  - 路径列表：Miuix 卡片风格，直观呈现路线里程、点数、闭环状态与二级操作（`MiuixRouteScreens.kt`）；
  - 路线编辑：全屏高德地图底图 + 所有途经点标记 + 浮动 Miuix 圆形返回钮与悬浮轨迹处理工具条；
  - 开始模拟：纯净全屏地图 + 悬浮实时状态四宫格 + 参数 Tab + 动态实时定位点 + 悬浮启停按钮（`MiuixSimulateScreen.kt`）。
- **打包验证**：`assembleMiuixDebug` 为日常出包与验收标准，产物位于 `app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`。
---

## 18. APK 包体排查（2026-11-21，只排查未改代码）

- 详细笔记：`study/apk-size/apk-size-notes.md`
- 子报告：`study/apk-size/anatomy.md`、`study/apk-size/dependencies.md`

结论：包体大不是 Miuix 导致。高德 native `.so` 约 55.4 MB，占 APK 42.4%；dex 约 65–69 MB，其中 `material-icons-extended` 是主要来源。Miuix flavor 仅增加约 3.36 MB。

后续优先级：先 ABI 裁剪，再替换 material-icons-extended，最后做 release R8 / shrinkResources。本轮不实施。

## 19. Miuix 路径页 + 模拟页实现（2026-11-24）

### 19.1 用户反馈与落地

| 反馈 | 落地 |
|---|---|
| 首页不够实用，权限自检只显示状态 | `MiuixHomeScreen` 改为只读：大状态卡 + 信息行 + 重新检测；所有跳转移除 |
| 引导授予权限列表拆到二级界面 | 新增 `MiuixPermissionGuideScreen`：定位权限 / 模拟位置权限 / 应用信息 / 开发者选项，每项独立「去授权/打开」按钮 |
| 写路径页和模拟页 | 新增 `MiuixRouteListScreen` + `MiuixRouteEditorScreen` + `MiuixSimulateScreen`，全部在 `app/src/miuix` 源集 |
| 模拟页要全屏地图 + 悬浮控件 | `MiuixSimulateScreen` 用 `AMapTrackView` 全屏铺底；顶部悬浮返回/状态，底部悬浮四宫格 + Tab + 滑条 + 启停；隐藏底导 |

### 19.2 新增文件（miuix flavor）

| 文件 | 职责 |
|---|---|
| `app/src/miuix/.../ui/AMapTrackView.kt` | 高德 MapView 封装；WGS-84→GCJ-02 显示、点击 GCJ-02→WGS-84 回写、生命周期 |
| `app/src/miuix/.../ui/MiuixHomeScreens.kt` | 首页只读自检 + 二级权限引导页 |
| `app/src/miuix/.../ui/MiuixRouteScreens.kt` | 路径列表 + 全屏地图编辑页 |
| `app/src/miuix/.../ui/MiuixSimulateScreen.kt` | 全屏地图模拟页 + 悬浮控件 |
| `app/src/miuix/.../ui/MainScreen.kt` | 重写主壳：首页/路径/设置 + 权限引导 + 路径三级状态 |

### 19.3 关键行为

- 坐标：Track 存 WGS-84；画到高德转 GCJ-02；点击地图回写先转 WGS-84。
- 闭环：点数 >=3 时点首点切换闭环（20m 阈值）。
- 编辑页悬浮工具条：撤销 / 清空 / 示例 / 加密(20m) / 圆角(10m) / 平滑(12m,6m) / 简化(8m)。
- 模拟页悬浮参数：速度 / 步频 / 步幅 / 联动（占位），切 Tab 不丢值。
- 路径编辑页与模拟页隐藏底部导航，把整屏留给地图。

### 19.4 验证

```
cmd /c build.cmd :app:compileMiuixDebugKotlin --no-daemon -> BUILD SUCCESSFUL
cmd /c build.cmd assembleMiuixDebug --no-daemon            -> BUILD SUCCESSFUL
```

产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`。

### 19.5 已知警告

- `LocalLifecycleOwner` 与 `Icons.Filled.HelpOutline` 有 deprecated 警告，不影响编译。
- 联动 tab 仍是占位，真实跑步联动尚未实现。

## 20. 首页状态紧凑排列 + 路径途经点 + 模拟定位点与圆形返回键（2026-11-24）

### 20.1 用户反馈与落地

| 反馈项 | 落地实现 |
|---|---|
| 首页“只显示状态”像 LSPosed daemon 那样紧凑排列，只用键值对从上到下排列 | `MiuixHomeScreen` 改为单一卡片紧凑排布：头部展示 GhostRun 状态与标签，下方自上而下整齐罗列状态键值对行（绿色正常/红色需处理/灰色待接入）；消除之前 7 个笨重卡片堆叠，底部简洁提供「权限引导」与「重新检测」按钮 |
| 路径编辑时补上除起点闭环外的其他路径点 | `AMapTrackView` 补齐所有途经点（中间节点）的渲染，使用专属设计的蓝白节点标记（`MarkerIconFactory.getWaypointDot`），起点为绿底白字「起」、终点为红底白字「终」；加点与编辑全程清晰可见每个节点位置 |
| 返回键美化为正常粗细的圆形箭头按钮 | 全局封装 `MiuixCircularBackButton`（40dp 表面圆钮 + `Icons.AutoMirrored.Filled.ArrowBack`），应用于路径编辑页、模拟页及二级权限引导页，替代原有宽矩形文字按钮 |
| 路径模拟界面补上目前模拟所在的的定位点 | `AMapTrackView` 增加 `currentLocation` 渲染，呈现蓝白光晕定位点；`MockLocationService` 增加 `currentLocation` StateFlow 并在每秒 tick 刷新；Activity 与 `Track.pointAtDistance` 联动实时将坐标推至地图 |
| 优化地图视角跳动 | `AMapTrackView` 增加镜头状态记忆，只在路线初次加载或切换路线时居中对齐，加点或模拟定位点行进时不再强行跳转视角 |

### 20.2 验证与产物

- `:core:test` 143 tests 全部通过
- `:app:compileMiuixDebugKotlin` BUILD SUCCESSFUL
- `:app:compileM3eDebugKotlin` BUILD SUCCESSFUL
- `assembleMiuixDebug` BUILD SUCCESSFUL
- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

## 21. 兼容性延伸规划：放宽至 Android 8.0（2026-11-24）

- **决策背景**：照顾 Android 7 ~ 12 阶段大量存量可解 Bootloader（BL）、支持 root / LSPosed 模块的玩家设备，后续规划将最低兼容版本放宽至 **Android 8.0（API 26）**。
- **UI 选型定调**：
  - 实测 Miuix 官方 AAR 的 `minSdkVersion = 24`（Android 7.0），向下兼容性完全覆盖 Android 8.0+。
  - **维持单一 Miuix 架构演进，不另开 Material Design 维护分支**，避免成倍维护成本与功能分叉。
- **实施要点**：仅需在底层 `TestProviderManager.kt` 增加 API 31 前后双分支，UI 层代码保持零变更。
## 22. Root (su) 与 LSPosed (API 102) 完整实装与 com.yunzhi.tiyu 目标包接入（2026-11-24）

### 22.1 需求与设计落地

1. **Root 探测与授权申请**：
   - 编写 `RootChecker.kt`，支持路径无关 `su -c id` 提权校验与 Root 管理器识别（Magisk / KernelSU / APatch / 常规 su）。
   - 提供异步 `requestRoot()`，在自检页与权限引导页联动触发授权请求。
2. **libxposed API 102 架构实装**：
   - 依赖对齐 Maven Central 最新正式版：`io.github.libxposed:api:102.0.0` (compileOnly) 与 `io.github.libxposed:service:102.0.0` (implementation)。
   - 声明 `XposedProvider`（authority 为 `com.ghostrun.app.XposedService`）与 API 102 元数据。
   - 配置双初始化入口：`assets/xposed_init` 与 `META-INF/xposed/java_init.list`，绑定 `com.ghostrun.app.xposed.GhostRunModule`。
   - `GhostRunApp` 在启动时单次注册 `XposedManager.init()` 监听框架连接。
3. **作用域与目标应用内置**：
   - 针对目标 Hook 包名 **`com.yunzhi.tiyu`**（云职体育），在 `res/values/arrays_xposed.xml` 中静态内置 `xposed_scope`。
   - `XposedManager` 封装 `getScope()` 查询与 `requestScope(listOf("com.yunzhi.tiyu"))` 动态快捷申请（触发系统通知栏快捷 Approve）。
4. **自检与引导页全联动**：
   - `EnvironmentChecker.kt` 全面对接真实数据，首页自检七项（Root、LSPosed、模块启用、作用域、定位权限、模拟权限、前台服务）全部脱离占位符。
   - 二级权限引导页新增 Root 授权与作用域申请卡片，点击即可发起提权与 LSPosed 授权。

### 22.2 验证与产物

- `cmd /c build.cmd :app:compileMiuixDebugKotlin --no-daemon`：BUILD SUCCESSFUL
- `cmd /c build.cmd assembleMiuixDebug --no-daemon`：BUILD SUCCESSFUL
- AAPT 验证：`array/xposed_scope` 包含 `com.yunzhi.tiyu`，xposedmodule / xposedminversion(102) / java_init.list 完备。
- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

## 23. LSPosed 作用域双重宣告修正、系统返回拦截、Material You 徽章卡片与路径编辑增强（2026-11-24）

### 23.1 核心修复与优化

1. **LSPosed 推荐作用域与模块兼容修正**：
   - **根因分析**：LSPosed 管理器在旧世代协议中校验 `xposedminversion`，若大于其安装框架版本（93）会被判定为需要更新框架而拒绝生效；此外，现代化 libxposed 要求 `META-INF/xposed/scope.list`、`module.prop`、`java_init.list`。
   - **双轨对齐实装**：
     - Manifest 中 `xposedminversion` 调谐为 `93`，确保所有 LSPosed 1.8/1.9/JingMatrix/I小xt 管理器均无缝识别并推荐默认勾选；
     - 新建 `META-INF/xposed/scope.list`（包含 `com.yunzhi.tiyu`）；
     - 新建 `META-INF/xposed/module.prop`（配置 `minApiVersion=100`, `targetApiVersion=102`）；
     - 新建 `META-INF/xposed/java_init.list`（注册 `com.ghostrun.app.xposed.GhostRunModule`）；
     - 最终 APK 产物中现代资源列表与传统元数据同时并存，双重保障生效。

2. **系统返回手势（BackHandler）拦截实装**：
   - 主壳 `MainScreen.kt` 引入 `androidx.activity.compose.BackHandler`。
   - 在二级权限引导页、路径编辑页、模拟定位页等子页面时，侧滑返回或按系统返回键平滑逐级回退至上级页面，消除之前直接退出到桌面退出应用的缺陷。

3. **首页状态卡片重构（Material You 徽章 + 键值对换行 + 设备环境）**：
   - **移除竖排文字与数字统计胶囊**：消除排版挤压换行，精简视觉噪音。
   - **Material You 12瓣波浪徽章**：编写 `MaterialYouScallopBadge`，在卡片右上角呈现 Android 12+ 质感波浪徽章，内置勾（正常）或叉（异常）。
   - **键值对换行缩进**：键作为标题置于首行，值（含状态指示点与详情说明）另起一行保持相同缩进排版，清晰美观。
   - **环境信息输出**：顶部明确展示 GhostRun 版本（`v1.0.0-debug`）、设备品牌型号（`Build.MANUFACTURER` + `Build.MODEL`）及 Android 版本与 API Level。

4. **路径编辑页增强（保存键 + 模糊搜索框 + 高德缩放按钮避让）**：
   - **保存按钮**：顶部操作栏右侧新增「保存」高亮按钮，点击确认路线保存并平滑回退至路线列表。
   - **模糊搜索框**：顶部嵌入搜索栏，接入 `LocationSearchHelper`，支持经纬度坐标解析与高德 `GeocodeSearch` 地名/POI 模糊搜索，搜索后镜头自动平滑平移至目标区域。
   - **高德地图缩放控件避让**：通过 `aMap.uiSettings.zoomPosition = ZOOM_POSITION_RIGHT_CENTER` 将地图 +/- 控件固定在屏幕右侧中部，彻底避免被底部浮动操作面板遮挡。

### 23.2 验证与产物
- `cmd /c build.cmd assembleMiuixDebug --no-daemon`：BUILD SUCCESSFUL
- AAPT 验证：`META-INF/xposed/scope.list`、`module.prop`、`java_init.list` 与 Manifest 93 完备打包。
- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

## 24. 动态速度滑块联动 Core、路线全生命周期持久化与误触闭合修复（2026-11-24）

### 24.1 核心修复与改进

1. **速度/步频/步幅滑条动态作用于 Core 模拟器**：
   - **根因分析**：
     1. `MockLocationService` 仅在 `ACTION_START` 时从 Intent 解析速度，运行中未接收动态配置变更；
     2. 默认 `pacingMode` 为 `CADENCE`，`TrackSimulator` 速度公式优先根据步频推导，直接修改 `targetSpeedMps` 而不同步切换 `pacingMode` 或未同步 `baseCadenceSpm` 时 Core 速度不发生变化；
     3. `TrackSimulator.updateConfig()` 未重置当前 `cadence` 目标。
   - **实施对齐**：
     - `MockLocationService` 新增 `ACTION_UPDATE_CONFIG`，在运行时接收动态速度、步频、步幅；
     - `MainActivity.updateConfig()` 在运行中实时发送 ForegroundService intent，驱动 `MockLocationService` 和 `TrackSimulator.updateConfig()`；
     - `MiuixSimulateScreen` 在速度/步频/步幅 Tab 滑块滑动时双向同步 `PacingMode` 和对应互推导值；
     - `TrackSimulator.updateConfig()` 立即重设 `cadence` 与 `cadenceTarget`，滑块拖动瞬间速度无延迟响应。

2. **路线持久化存储（SharedPreferences / TrackStore）**：
   - **根因**：原先 `trackState` 仅保存在 Activity 内存，冷启动重置为默认空列表，用户绘制路线无法留存。
   - **实施**：
     - 在 `SettingsStore` 中增加 `trackJson` 存取属性；
     - `MainActivity.onCreate()` 时自动反序列化 `trackJson` 恢复路线；
     - 在加点、清空、闭环切换、删点、处理、生成示例时均自动写入落盘，确保路线完全持久化。

3. **最后一点误连起始点 / 误触发闭环彻底修复**：
   - **根因**：
     1. 默认 `trackState` 的 `loop` 字段被错误硬编码为 `true`；导致新画路线只要超过 2 点就会自动连回起点；
     2. `onMapClick` 闭合判断仅有距离第一点 <20m 条件，在路线较短或密集点位时极易与最后一点误判重叠触发。
   - **实施**：
     - 新建路线默认 `loop = false`（开放路线）；
     - 底部操作栏新增显式「闭环 / 已闭环」切换按钮，用户可一键决定是否闭合；
     - `onMapClick` 判定增加防护：必须离最后一点 >25m 且离第一点 <=12m 才会触发闭合，在末尾连续加点绝不误连首点。

### 24.2 验证与自动侧载
- `:core:test` 143 项单测全部 PASS；
- `assembleMiuixDebug` 成功出包；
- 自动通过无线 ADB 流式推送到目标设备 `10.0.1.93:5555`，`pm path com.ghostrun.app` 校验安装成功；
- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

## 25. 目标应用步数与运动传感器（SensorManager）全面 Hook 实装（2026-11-24）

### 25.1 根因与机制澄清

- **权限与接口澄清**：通过 `dumpsys package com.yunzhi.tiyu` 证实，目标应用已获批 `android.permission.ACTIVITY_RECOGNITION` 与 `BODY_SENSORS`，但 Google Health Connect 权限（`READ_HEALTH_DATA_IN_BACKGROUND` 等）未开启，其核心运动计步完全依赖 Android 系统的 `SensorManager`（包括 `TYPE_STEP_COUNTER`、`TYPE_STEP_DETECTOR`、`TYPE_ACCELEROMETER`）。
- **传感器无数据根因**：
  1. 之前 `GhostRunModule.kt` 仅作为模块声明与连接骨架，内部尚未正式编写 Hook 拦截逻辑；
  2. 模拟运动时手机通常静止置于桌面，底层硬件 Sensor Hub 不会产生物理中断触发 `onSensorChanged` 事件；
  3. 缺乏 GhostRun 与目标进程之间的低延迟跨沙箱步数共享通道。

### 25.2 解决方案实施

1. **跨进程运动状态共享通道 `StepProvider`**：
   - 编写 `com.ghostrun.app.provider.StepProvider`（authority: `com.ghostrun.app.step_provider`），暴露 `get_sim_state` 方法；
   - `MockLocationService` 每秒推进一步时同步将当前总步数 `stepCount`、步频 `cadenceSpm`、速度及运行状态落入状态库，供目标进程即时拉取。
2. **全套 SensorManager Hook 与主动事件分发**：
   - 在 `GhostRunModule.onPackageReady()` 中拦截 `SensorManager.registerListener` 与 `unregisterListener`（全重载版本）；
   - 识别运动传感器（步数计 19、步数检出 18、三轴加速度 1），透明替换为 `GhostRunSensorProxy` 代理；
   - **静止状态主动事件泵（SensorHub）**：目标进程内常驻微量分发线程，在 GhostRun 模拟运行期间定时生成系统级 `SensorEvent`：
     - `TYPE_STEP_COUNTER`：精准写入 Core 演算的累计步数；
     - `TYPE_STEP_DETECTOR`：按步频周期性注入单步脉冲；
     - `TYPE_ACCELEROMETER`：按实时步频生成真实人体步态重力共振波形（垂直与横向加速度波）。

### 25.3 验证与自动部署
- `compileMiuixDebugKotlin` / `assembleMiuixDebug` 编译通过；
- 无线 ADB 自动流式安装到设备 `10.0.1.93:5555`，`Success`；
- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

## 26. 跨沙箱通信升级（Settings.Global 无权限通道）与 40Hz 步频动态合成（2026-11-24）

### 26.1 根因深度定位
1. **Android 11+ 包可见性限制 (Package Visibility)**：
   - 目标应用 `com.yunzhi.tiyu` 的 targetSdkVersion 为 30，在其清单未显式配置 `<queries>` 的情况下，直接通过 `ContentResolver.call` 访问 `content://com.ghostrun.app.step_provider` 会被系统拦截并报错 `Unknown authority com.ghostrun.app.step_provider`。
2. **低频分发无法满足计步算法需求**：
   - 原 1Hz (1000ms) 事件派发无法形成人体跑步加速度波形，现代运动 SDK 依靠 20~50Hz 采样滤波检测冲击峰值；且单步脉冲 (TYPE_STEP_DETECTOR) 需严格按照真实步频周期发射。
3. **libxposed 代理参数替换机制**：
   - `chain.proceed()` 透传原始参数，必须调用 `chain.proceed(newArgs)` 并增加防自身重复代理过滤，才能确保目标应用的 `registerListener` 正确挂接到 `GhostRunSensorProxy`。

### 26.2 解决方案落地
1. **零权限全局 IPC 通道 (`Settings.Global`)**：
   - GhostRun 主应用通过 Root 提权自动获批 `WRITE_SECURE_SETTINGS` 权限；
   - `MockLocationService` 在每帧计算时将实时步数、步频、配速及运行状态以轻量逗号分隔格式写入全局系统属性 `ghostrun_sim_state`；
   - 注入到目标进程的 `GhostRunModule (SensorHub)` 优先从 `Settings.Global` 读取，该接口对系统中所有应用完全开放读取，不受任何沙箱及包可见性阻断；同时保留 ContentProvider 作为备用通道。
2. **高保真 40Hz (25ms) 运动传感器物理模拟泵**：
   - 垂直与横向三轴跑步波形：X 轴左右摆动 ($1.6\sin(\theta/2)$)、Y 轴前后摆动 ($2.2\cos(\theta)$)、Z 轴垂直触地冲击 ($9.8 + 4.2\sin(\theta)$)；
   - 动态步频脉冲发生器：根据当前设定步频精准计算步间隔周期 ($60000 / \text{cadence}$ ms)，按期触发 `TYPE_STEP_DETECTOR`；
   - 步数计数器 (`TYPE_STEP_COUNTER`)：与 GhostRun 主引擎保持原子级绝对步数同步。
3. **稳健反射构造器适配**：
   - `SensorEventFactory` 动态探测 4 参数、1 参数及无参系统构造器，完美兼容 Android 12~15 (HyperOS)。

### 26.3 真机实测验证
- 目标设备：`10.0.1.93:5555` (小米 15 / HyperOS 2.0)；
- 目标包名：`com.yunzhi.tiyu`；
- Logcat 实测抓包验证（PID 29680）：
  - `SensorManager hooks installed successfully, hooked 6 methods`；
  - `SensorHub background worker thread started`；
  - `Synced via Settings.Global: running=true, steps=150, cadence=174.0`；
  - `Intercepted registerListener for motion sensor: type=1, name=lsm6dsv Accelerometer Non-wakeup`；
- 安装验证：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk` 自动部署成功。

---

## 27. Health Connect 穿戴设备心率智能拦截与生理拟合模型（2026-11-24）

### 27.1 背景与风险
- **目标 App 强依赖心率**：在清单声明并要求 `android.permission.health.READ_HEART_RATE`；
- **真实手环流向**：实机验证确认 `com.mi.health`（小米运动健康）持有 `WRITE_HEART_RATE`，静坐模拟时会向 Health Connect 写入静息心率（60~72 bpm）；
- **风控核心痛点**：高配速（4'30''~5'30''）+ 静息心率形成典型生理倒挂，极易被高校防作弊系统判定为作弊。

### 27.2 智能拦截架构（方案 2）
- 详见研究笔记：`docs/research-health-connect-heart-rate.md`；
- **双向拦截与指纹保真**：在 LSPosed Hook 目标 App 对 Health Connect 查询时，先放行获取系统原生结果；若包含米环真实静息心率，原地保留 `dataOrigin`（`com.mi.health`）与时间戳指纹，仅将 `beatsPerMinute` 替换为拟合的运动心率；若无心率且为智能模式则透传空列表，避免无外设穿帮。

### 27.3 拟合模型要点
- **稳态心率映射**：$HR_{steady}(v, c) = 142 + 18(v - 2.5) + 0.15(c - 160)$；
- **起跑滞后**：一阶惯性爬升，$\tau_{rise} \approx 50\text{ s}$；
- **心血管漂移**：8分钟后线性缓升（约 $2.4\text{ bpm / 10min}$）；
- **呼吸性窦性心律不齐（RSA）与高斯噪声**：叠加 $3.2\text{ s}$ 呼吸周期波动与 $\sigma = 1.0\text{ bpm}$ 微扰；
- **后续规划**：Core 模块增加 `HeartRateModel.kt`，Xposed 模块拦截 Health Connect 调用，并在 UI 增加心率策略开关。



