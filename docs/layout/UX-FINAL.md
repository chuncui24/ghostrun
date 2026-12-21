# GhostRun UX FINAL（单一真源）

> 状态：v1 合并稿，2026-11-21。
> 来源：ux-v2.md / ux-v3.md / ux-v4.md / ready-vs-todo.md / research-runlink.md / research-lsposed-scope.md / research-libxposed-origin.md / naming-conventions.md。
> 原则：本文件是 UX 唯一真源；之后的 UI 改动先改这里，再改代码。
> 构建状态（2026-12-06 更新）：`m3e` / `miuix` productFlavors 已移除，两套 UI 合并为同一 App 内的可切换主题（默认 Miuix）。下文各历史章节中的验证命令与产物路径已改写为当前无 flavor 写法；原记录来自旧 flavor 时期。
> 地图状态（2026-12-07 更新）：Android 地图已从原生高德 SDK 改为 `WebView + 高德 JS API 2.0`，组件名 `AMapTrackView` → `TrackMapView`；下文提到“原生 MapView / AMapTrackView”的段落描述的是历史实现，当前迁移细节见 [amap-webview-migration-assessment.md](../amap-webview-migration-assessment.md) 第 5 章。

---

## 0. 项目前提

| 项 | 值 | 说明 |
|---|---|---|
| 项目 | GhostRun | 重写的模拟定位 / 路线跑步工具 |
| 工作区 | 仓库根目录（克隆到任意本地路径） | 示例命令中统一写作 `<仓库根目录>` |
| UI 库 | Miuix + MD3E 双主题（默认 Miuix，完整实现；MD3E 为 Material3 简版），依赖 `miuix-ui-android:0.9.5-rc04` 与 `compose.material3` | 同一 App 内按 `SettingsStore.uiTheme` 切换，已无 flavor |
| 主交付产物 | app-arm64-v8a-release.apk / app-arm64-v8a-debug.apk | `build.cmd release-v8a` / `build.cmd apk-v8a` |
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

**贴路（`RoadSnapper`）必须满足三条**：

- 取点按里程等距（约 50m 一个，上限 200 个），间距过稀会让 OSRM 在途经点之间「抄近路」，把整条路线改写（实机踩过 10.3km → 18.5km、2389 点 → 597 点）；
- OSRM 单次请求有坐标上限，按 100 个一批请求，相邻批次共享 1 个点再拼接几何；
- 结果长度必须落在原路线的 0.75~1.35 倍之间，超出即拒绝并提示「贴路结果偏差过大，已保留原路线」，绝不静默覆盖用户路线。

### 4.4 路线渲染可读性（方向必须可读）

单色单笔的折线看不出「往哪走」，密集路线会糊成一团。现行规则（`app/src/main/assets/map/map-core.js` + `android-map.html`）：

- **方向箭头**：沿 `linePoints()` 按里程等距采样，画白色 V 形 chevron（16px，深色描边），朝向取该段方位角；数量按每 140m 一个估算并夹在 5~10 个，保证镜头 fit 后屏幕上疏密稳定。闭环补的那一段也要有箭头（采样走 `linePoints()` 而不是 `track.points`）。
- **起终点徽标**：20px 圆形 + 2px 白边，绿「起」/红「终」。10px 尺寸下 5px 的字根本读不出来，别再缩回去。
- **尺寸真源**：`MARKER_SPECS` 的 `size` 必须与 `.gr-badge` / `.gr-arrow` 的 CSS 尺寸一致，否则高德按包围盒居中会整体偏移。
- 箭头只是视觉提示，不参与点击命中；两个引擎（高德 / Leaflet 兜底）共用同一份 HTML，新增标记不要再各写一份。

### 4.5 编辑页「不保存不落盘」

编辑页里的任何动作（加点、撤销、清空、加密/圆角/平滑/简化/贴路、载入示例、手绘）都只改内存，**不写盘**：

- 进入编辑页时 `beginRouteEdit()` 记下整库快照，期间所有改动只标脏（`MainViewModel.commitOrDeferLibrary`）；
- 点「保存」→ `endRouteEdit(commit = true)` 落盘；点返回/系统手势 → 先弹「保存 / 不保存 / 继续编辑」，选「不保存」才 `endRouteEdit(commit = false)` 回滚到快照（新建的草稿路线也随之消失）；
- 三套皮肤共用同一条约定：编辑页收到 `exitPromptTick` 递增就弹窗，未确认前不 pop、不落盘；
- 判断「有没有未保存的改动」用 `track != 进入时的 track`，不要另外维护 dirty 布尔，否则撤销回原样后会误报。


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

### 5.3 弯道减速与直道均速补偿

- 位置：设置页「配速」一节（无限跑/默认圈数之后）。
- **弯道与起停减速**（`speedProfileEnabled`，默认开）：按曲率过弯降速并保留起步/终点平滑坡道，步频随速度同比例缩放；关闭后按严格设定配速匀速推进。
- **直道均速补偿**（`speedProfileCompensate`，默认开，仅开启弯道减速时显示）：在直道小幅补偿速度系数（上限 1.35×），使多弯道路线全圈平均速度接近设定目标。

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
| 隐身 | 最近任务（多任务界面）不显示本应用（§51） |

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
| 12 | UI 库选型：Miuix 作为主 UI 体系替代 M3E | 已定；2026-12-06 起改为单 App 双主题（Miuix 默认 + MD3E 可切换） |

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
| 源集（历史） | 当时新增 `ui` flavor：`m3e` / `miuix`；2026-12-06 已移除，统一迁入 `app/src/main/.../ui/{m3e,miuix}/` |
| 依赖（历史） | 当时 Miuix 依赖只进入单一 flavor；现为普通 `implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc04")` |
| m3e 源码 | 原 `app/src/m3e/kotlin/.../MainScreen.kt` → 现 `app/src/main/.../ui/m3e/MainScreen.kt` |
| miuix 源码 | 现 `app/src/main/kotlin/com/ghostrun/app/ui/miuix/MainScreen.kt` |
| Miuix PoC 范围（历史） | 当时仅首页概览；现已覆盖首页/路径/设置/权限引导/模拟/录制全部页面 |
| 共用逻辑 | EnvironmentChecker / MockLocationPermission / Service / Store 全部保持 main 源集不动 |

### 16.3 验证

```
cmd /c build.cmd :app:compileDebugKotlin --no-daemon
BUILD SUCCESSFUL

cmd /c build.cmd apk-v8a
BUILD SUCCESSFUL
```

产物：

- `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`
- `app/build/outputs/apk/release/app-arm64-v8a-release.apk`

### 16.4 结论

Compose 1.12/1.13 混图在编译阶段**未炸**，PoC 可安装。接下来需要真机对比首页视觉与交互流畅度，再决定是否继续迁移。

### 16.5 已知警告

- Miuix PoC 的 HelpOutline 图标使用旧 `Icons.Filled.HelpOutline`，有 deprecated 警告，不影响编译。
- 原有 `Slider` 旧重载仍有 deprecated 警告。
---

## 17. UI 库决策确认（2026-11-21 确认，2026-11-24 全面落地）

- **正式决策（历史）**：项目 UI 转向 **Miuix (`top.yukonga.miuix.kmp`)**；2026-12-06 起与 MD3E 合并为同一 App 内的可切换主题（默认 Miuix），入口在「设置 → 外观 → 界面风格」。
- **落地范围**：
  - 首页：LSPosed daemon 风格的紧凑自检状态卡 + 二级权限引导列表（`MiuixHomeScreens.kt`）；
  - 路径列表：Miuix 卡片风格，直观呈现路线里程、点数、闭环状态与二级操作（`MiuixRouteScreens.kt`）；
  - 路线编辑：全屏高德地图底图 + 所有途经点标记 + 浮动 Miuix 圆形返回钮与悬浮轨迹处理工具条；
  - 开始模拟：纯净全屏地图 + 悬浮实时状态四宫格 + 参数 Tab + 动态实时定位点 + 悬浮启停按钮（`MiuixSimulateScreen.kt`）。
- **打包验证**：`build.cmd apk-v8a`（Debug）/ `build.cmd release-v8a`（Release，R8 + 资源裁剪）为日常出包与验收标准，产物位于 `app/build/outputs/apk/{debug,release}/app-arm64-v8a-{debug,release}.apk`。
---

## 18. APK 包体排查（2026-11-21，只排查未改代码）

- 详细笔记：`study/apk-size/apk-size-notes.md`
- 子报告：`study/apk-size/anatomy.md`、`study/apk-size/dependencies.md`

结论：包体大不是 Miuix 导致。高德 native `.so` 约 55.4 MB，占 APK 42.4%；dex 约 65–69 MB，其中 `material-icons-extended` 是主要来源。Miuix 旧 flavor 时期实测仅增加约 3.36 MB（2026-11-21 数据）。2026-12-06 起 Release 开启 R8 + 资源裁剪 + `.so` 压缩后，arm64 包由 94.30 MB 降至 27.04 MB。

后续优先级：先 ABI 裁剪，再替换 material-icons-extended，最后做 release R8 / shrinkResources。本轮不实施。

## 19. Miuix 路径页 + 模拟页实现（2026-11-24）

### 19.1 用户反馈与落地

| 反馈 | 落地 |
|---|---|
| 首页不够实用，权限自检只显示状态 | `MiuixHomeScreen` 改为只读：大状态卡 + 信息行 + 重新检测；所有跳转移除 |
| 引导授予权限列表拆到二级界面 | 新增 `MiuixPermissionGuideScreen`：定位权限 / 模拟位置权限 / 应用信息 / 开发者选项，每项独立「去授权/打开」按钮 |
| 写路径页和模拟页 | 新增 `MiuixRouteListScreen` + `MiuixRouteEditorScreen` + `MiuixSimulateScreen`，现位于 `app/src/main/kotlin/com/ghostrun/app/ui/miuix/` |
| 模拟页要全屏地图 + 悬浮控件 | `MiuixSimulateScreen` 用 `AMapTrackView` 全屏铺底；顶部悬浮返回/状态，底部悬浮四宫格 + Tab + 滑条 + 启停；隐藏底导 |

### 19.2 新增文件（现位于 `ui/miuix` 包）

| 文件 | 职责 |
|---|---|
| `app/src/main/.../ui/miuix/AMapTrackView.kt` | 高德 MapView 封装；WGS-84→GCJ-02 显示、点击 GCJ-02→WGS-84 回写、生命周期 |
| `app/src/main/.../ui/miuix/MiuixHomeScreens.kt` | 首页只读自检 + 二级权限引导页 |
| `app/src/main/.../ui/miuix/MiuixRouteScreens.kt` | 路径列表 + 全屏地图编辑页 |
| `app/src/main/.../ui/miuix/MiuixSimulateScreen.kt` | 全屏地图模拟页 + 悬浮控件 |
| `app/src/main/.../ui/miuix/MainScreen.kt` | 重写主壳：首页/路径/设置 + 权限引导 + 路径三级状态 |

### 19.3 关键行为

- 坐标：Track 存 WGS-84；画到高德转 GCJ-02；点击地图回写先转 WGS-84。
- 闭环：点数 >=3 时点首点切换闭环（20m 阈值）。
- 编辑页悬浮工具条：撤销 / 清空 / 示例 / 加密(20m) / 圆角(10m) / 平滑(12m,6m) / 简化(8m)。
- 模拟页悬浮参数：速度 / 步频 / 步幅 / 联动（占位），切 Tab 不丢值。
- 路径编辑页与模拟页隐藏底部导航，把整屏留给地图。

### 19.4 验证

```
cmd /c build.cmd :app:compileDebugKotlin --no-daemon -> BUILD SUCCESSFUL
cmd /c build.cmd apk-v8a            -> BUILD SUCCESSFUL
```

产物：`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`。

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

- `build.cmd`（check）全部单测通过（core 191 + editor 9）
- `:app:compileDebugKotlin` BUILD SUCCESSFUL
- `build.cmd apk-v8a` BUILD SUCCESSFUL
- 产物：`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`

## 21. 兼容性延伸规划：放宽至 Android 8.0（2026-11-24）

- **决策背景**：照顾 Android 7 ~ 12 阶段大量存量可解 Bootloader（BL）、支持 root / LSPosed 模块的玩家设备，后续规划将最低兼容版本放宽至 **Android 8.0（API 26）**。
- **UI 选型定调**：
  - 实测 Miuix 官方 AAR 的 `minSdkVersion = 24`（Android 7.0），向下兼容性完全覆盖 Android 8.0+。
  - **维持单一 Miuix 架构演进，不另开 Material Design 维护分支**（历史决策；2026-12-06 起 MD3E 作为同一 App 内的简版主题共存，不再是独立 flavor 或维护分支），避免成倍维护成本与功能分叉。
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

- `cmd /c build.cmd :app:compileDebugKotlin --no-daemon`：BUILD SUCCESSFUL
- `cmd /c build.cmd apk-v8a`：BUILD SUCCESSFUL
- AAPT 验证：`array/xposed_scope` 包含 `com.yunzhi.tiyu`，xposedmodule / xposedminversion(102) / java_init.list 完备。
- 产物：`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`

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
- `cmd /c build.cmd apk-v8a`：BUILD SUCCESSFUL
- AAPT 验证：`META-INF/xposed/scope.list`、`module.prop`、`java_init.list` 与 Manifest 93 完备打包。
- 产物：`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`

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
- `build.cmd apk-v8a` 成功出包；
- 自动通过无线 ADB 流式推送到目标设备 `10.0.1.93:5555`，`pm path com.ghostrun.app` 校验安装成功；
- 产物：`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`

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
- `:app:compileDebugKotlin` / `build.cmd apk-v8a` 编译通过；
- 无线 ADB 自动流式安装到设备 `10.0.1.93:5555`，`Success`；
- 产物：`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk`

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
- 安装验证：`app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` 自动部署成功。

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



## 28. 全屏页面转场重写：消除「返回动画控件堆叠」（2026-12-05）

### 28.1 症状
把系统动画速度调慢后，一级页 ↔ 二级页的推入/返回过程中，**两页的文字、卡片、按钮同时可见且互相透视**（不是并排，是叠在同一块区域里），观感像控件堆叠。

### 28.2 真因（两条，缺一不可）
1. **页面自己没有不透明背景**：各页面根布局都是 `Column(Modifier.fillMaxSize().verticalScroll(...))`，只有外层 `MainScreen` 的容器 Box 有背景。转场期间两页同时在树里，上层页面的空白区域是透明的，下层页面的文字会直接透上来。
2. **转场用了跨页 alpha**：`routeTransition` 里入场页 `fadeIn(initialAlpha=…)`、退场页 `fadeOut(…)`，中间任意一帧两页都是半透明，必然出现双层文字。动画放慢后被放大成「堆叠」。

### 28.3 现行规则（改转场前必须遵守）
- **每个页面必须自带不透明底**：`Modifier.fillMaxSize().graphicsLayer{…}.background(MiuixTheme.colorScheme.background)`。背景写在 `graphicsLayer` 之后，预测性返回的缩小/圆角裁剪才会连背景一起缩放。
- **禁止跨页 alpha**：全屏页之间只允许位移（`slideInHorizontally` / `slideOutHorizontally`），不允许 `fadeIn` / `fadeOut` 参与转场。
- **按「谁盖住谁」显式定层**：
  | 方向 | 入场页 | 退场页 | `targetContentZIndex` |
  |---|---|---|---|
  | 一级 → 二级 | 右侧整幅推入 | 让出 1/4 屏视差 | `1f`（二级页在上） |
  | 二级 → 一级（返回） | 从 -1/4 视差回位 | 整幅滑出屏外 | `-1f`（父页压到下层） |
  | 一级 tab 互切 | 从 ±0.14W 盖上来 | 反向让 0.14W | `1f` |
- **时序**：进入 260 ms、返回 240 ms、tab 200 ms，统一 `SinOutEasing`。底部导航条见 §29：它**不参与布局**，收起 180 ms / 出现 220 ms，只做纯位移。
- **预测性返回**：手势缩放的 `progress` 只允许作用于「当前页」和「正在退出的二级页」；入场页必须固定 0，否则入场页也会跟着缩小/变淡。手势提交后 `progress` 用 200 ms 平滑归零，不再 `snapTo(0f)`（否则退出页会从 0.9x 直接弹回 1x）。

### 28.4 代码位置
`app/src/main/kotlin/com/ghostrun/app/ui/miuix/MainScreen.kt`：`routeTransition()`、`AnimatedContent` 内容包装、`PredictiveBackHandler` 附近的归位逻辑。

## 29. 底栏与页面转场的时序解耦（2026-12-05）

### 29.1 症状
一级页 ↔ 二级页切换时，底部导航条收起很"慢"：新页面像是要先等它收完；有时还会在它快收完的时候整块往下**跳一下**，观感是动画畸形 + 布局跳动。

### 29.2 真因：底栏被当成"布局的一部分"在动画
Miuix `Scaffold` 是 `SubcomposeLayout`，`contentPadding` 的底部取值是：

```
bottom = if (bottomBar 的 placeable 为空) contentWindowInsets.bottom else bottomBar 的测量高度
```

（见 `ScaffoldKt` 里 `contentPadding$1$1` 的赋值处。）原来底栏包在 `AnimatedVisibility` 里，于是：

| 阶段 | 底栏测量高度 | 页面看到的底部 padding |
|---|---|---|
| 退出动画进行中（`slideOutVertically` 只改绘制偏移） | 仍是 `H` | 仍是 `H` → 页面被挤在 `H` 以上，新页面"要等它收完" |
| 退出动画结束的那一帧（内容被移出组合） | `0` | `H → 0` 突变，而页面转场（260/240 ms）尚未结束 → 整块重排，就是那下"往下跳" |

另外 `220 ms` 的收起时长比进入二级页的 `260 ms` 短不了多少，两段动画同屏竞争，观感上是"底栏拖着页面"。

### 29.3 现行硬规则（改底栏前必须遵守）
- **底栏必须常驻组合，高度恒定**。禁止用 `AnimatedVisibility` / `if (visible)` 控制底栏的进出——那会让 `Scaffold` 的 `contentPadding` 突变。
- **隐藏只做绘制位移**：`Modifier.graphicsLayer { translationY = size.height * progress }`，进度用 `animateFloatAsState` 驱动（`0f` 显示 / `1f` 收起）。不透明度不必再动，滑出屏幕即不可见。
- **底部留白按路由给，不按底栏当前状态给**（写在 `AnimatedContent` 每个页面的包装 Box 上）：
  | 页面 | 底部 padding |
  |---|---|
  | 一级页（`TopTab`） | `paddingValues.calculateBottomPadding()`（恒定 = 底栏高度，含导航栏安全区） |
  | 二级页（`isDetail`） | `systemBars ∪ displayCutout` 的底部（与"没有 bottomBar"时 Scaffold 的取值一致） |
  这样转场期间两页各自高度稳定，**不会因为底栏高度变化而重排**。
- **时序**：收起 180 ms、出现 220 ms，`SinOutEasing`。收起必须在进入二级页（260 ms）结束前完成，避免两段动画互相拖拽。
- 外层容器只用 `padding(top/start/end)`，**不要再对整棵内容树 `padding(paddingValues)`**（那会把底栏高度重新耦合回布局）。

### 29.4 代码位置
`app/src/main/kotlin/com/ghostrun/app/ui/miuix/MainScreen.kt`：`bottomBarProgress`、`Scaffold(bottomBar = …)` 里的 `NavigationBar(modifier = Modifier.graphicsLayer{…})`、内容 Box 的 `padding(start/top/end)`、`AnimatedContent` 内容包装的 `padding(bottom = …)`。

## 30. 设置子页手势返回与主壳返回栈对齐（2026-12-06）

### 30.1 症状
在设置页点分类进入子页（配速 / 心率 / GNSS 仿真噪声 / 反检测 / 外观）后：
- 点子页左上角返回箭头 → 正确回到设置主页；
- 系统手势返回（侧滑）→ 直接跳到首页，跨过了设置主页这一层。

### 30.2 真因：子页 stage 在主壳视野之外
`MiuixSettingsScreen` 用 `remember { mutableIntStateOf(0) }` 在自己内部维护 `stage`，子页与主页对外都只是 `MiuixRoute.TopTab(2)`。主壳的 `PredictiveBackHandler` 只按 `currentRoute` 决策，`TopTab` 分支执行 `selectedPage = 0`，于是手势返回直接去首页；而子页的返回箭头只改自己的 `stage`。**同一个"返回"有两套状态、两条路径**。

### 30.3 现行硬规则
- 设置子页 `stage` 必须提升到 `MainScreen`，与 `selectedPage` / `pathStage` 同级；`MiuixSettingsScreen` 只接收 `stage` 和 `onStageChange`，不再自己 `remember`。
- 主壳 `performBack()` 的 `TopTab` 分支先判 `settingsStage > 0`：先退回设置主页，只有 `settingsStage == 0` 才回首页。子页返回箭头同样调用 `onStageChange(0)`，**两条路径共用同一状态**。
- 切换一级 tab 时必须显式 `settingsStage = 0`：原来靠 `MiuixSettingsScreen` 离开组合自动清 `remember`，提升后没有这个隐式行为了，漏掉会导致从设置子页切走再回来仍停在子页。
- **手势提交后必须复位 `backProgress`**：设置子页退回设置主页时顶层路由不变，`LaunchedEffect(currentRoute)` 不会触发；不显式 `animateTo(0f)` 的话，页面会残留预测性返回的缩小 / 圆角 / 位移状态。
- 其他路由（`PermissionGuide` / `RouteEditor` / `Simulate` / `RouteRecord`）的返回分支不动，保持原有逐级回退行为。

### 30.4 代码位置
`MainScreen.kt`：`settingsStage`、`selectTopTab()`、`performBack()`、`PredictiveBackHandler` 提交分支；`MiuixSettingsScreen.kt`：签名与 `onBack` / `onOpenCategory`。

## 31. 首页按 LSPosed 首屏重做（2026-12-06）

### 31.1 目标
参照用户提供的高德/LSPosed 风格首屏截图，整体重排首页，而不是局部调色。保留全部既有功能与回调：环境自检列表、显示诊断信息开关、权限引导、重新检测。

### 31.2 版式与视觉规格
| 区块 | 规格 |
|---|---|
| 背景 | 深色模式纯黑 `#000000`、浅色模式纯白 `#FFFFFF`；20 dp 水平边距，顶部 26 dp |
| 标题 | `GhostRun` 32 sp Medium + `运行环境` 14 sp 次级色，两行 |
| 状态卡 | 22 dp 圆角、150 dp 高；按 `summaryStatus` 取深绿 `#1B3A2B` / 深红 `#3A1F22` / 深琥珀 `#37301C`；左侧 22 sp 粗体状态词 + 版本 + 设备 + Android/API；右侧 108 dp 环形勾/叉/叹号，`offset(x=18.dp)` 让卡片边缘裁切 |
| 信息卡 | 22 dp 圆角、深色 `#1C1C1E` / 浅色 `#F2F2F7`、20 dp 内边距；键 16 sp 粗体主色、值 14 sp 次级色带 7 dp 状态圆点、诊断详情 12 sp 三级色；组间 22 dp |
| 操作区 | 开关独占一行卡片；`权限引导` / `重新检测` 改为行式入口（16 sp + chevron），不再用并排实心按钮 |
| 底栏 | 浮动胶囊：16 dp 左右边距、28 dp 圆角、深色 `#1C1C1E`；选中项浅色圆底 `#3A3A3C`，图标与文字同时高亮蓝 `#4A9EFF` |

### 31.3 硬规则
- 深色/浅色都要可用：用 `MiuixTheme.colorScheme.background.luminance()` 判定，不要只写死深色。
- 底栏仍遵守 §29：**常驻组合、高度恒定、只靠 translationY 隐藏**。改为胶囊后不得退回 `AnimatedVisibility`，否则 padding 突变会重现。
- Compose 里 `forEach` lambda 不能直接调 Composable，胶囊单项抽成 `PillNavItem()` 显式调用。
- `Check/CheckCircle` 等 Miuix 图标沿用原有导入，未引入新依赖。

### 31.4 代码位置
`MiuixHomeScreens.kt`：`MiuixHomeScreen()`、`OversizedStatusBadge()`、`HomeActionRow()`；`MainScreen.kt`：`Scaffold(bottomBar = …)` 胶囊底栏与 `PillNavItem()`。

## 32. 权限引导重做、OS4 原生底栏与关于页（2026-12-06）

### 32.1 底栏：禁止自制，直接用 MIUIX 原生组件
> **已被 §36.1 取代**：`FloatingNavigationBar` 不是 OS4 玻璃材质，底栏现用 `miuix-glass` 的 `GlassNavigationBar`。本节以下内容仅作历史记录。

自制胶囊（`PillNavItem` + 手写 Row/背景/圆角）已删除。当时实现：

```kotlin
FloatingNavigationBar {
    FloatingNavigationBarItem(selected = …, onClick = …, icon = …, label = …)
}
```

- `FloatingNavigationBar` / `FloatingNavigationBarItem` 来自 `top.yukonga.miuix.kmp.basic`，就是库内 OS4 悬浮底栏，配色/动效/图标动画全部走库实现。
- 外层仍包一个常驻 `Box(Modifier.graphicsLayer { translationY = size.height * bottomBarProgress })`，§29 的「高度恒定、只做位移」规则不变。

### 32.2 状态提示图标规范
- 旧版把 108 dp 的环形状态图标放在状态卡右侧并被卡片裁切，警告态呈现为「一个大感叹号浮在右边」，不符合提示规范。
- 现在 `StatusInlineIcon()` 把图标放在状态文字**前面**、尺寸 20 dp（引导页状态行 16 dp），完整可见。
- 三种状态语义统一由 `miuixStatusAccent()` / `miuixStatusGlyph()` 提供：OK 绿勾、ERROR 红叉、WARN/PENDING 黄叹号；首页状态卡、权限页状态行共用同一套色与图标。

### 32.3 权限引导页信息层级
页头（MIUIX `IconButton` 返回 + 标题 + 说明）→ 三个分组卡片：核心权限 / 系统入口 / 增强能力（可选）。
- 分组用 `Card` + MIUIX `HorizontalDivider`；单条图标放进浅色圆角底；操作按钮用 MIUIX `Button` + `ButtonDefaults.buttonColorsPrimary()`。
- 状态行 = 前置状态图标 + 状态文字（状态色），不用裸值文本。

### 32.4 关于页
设置主页新增「关于」入口（`stage = 6`），复用 `SettingsSubPage` 外壳与 §30 已修复的返回栈：手势返回与左上角按钮都回设置主页。内容含应用名、完整版本号、简要说明，以及「权限引导」「应用信息」两个入口；从关于页打开权限引导后返回，仍停在关于页。

### 32.5 代码位置
`MainScreen.kt`：`FloatingNavigationBar` 底栏、`MiuixSettingsScreen(onOpenPermissionGuide = …)`；`MiuixHomeScreens.kt`：`miuixStatusAccent()` / `miuixStatusGlyph()` / `StatusInlineIcon()`、`MiuixPermissionGuideScreen()`、`GuideSection()`、`GuideCard()`；`MiuixSettingsScreen.kt`：`stage = 6`、`AboutScreen()`。

## 33. Miuix 设计规范整体落地 + MD3E 独立套件（2026-12-06 第二轮）

用户反馈四条：①弹窗是「原生安卓样子」；②底栏下方一大片空白、不像 OS4 悬浮底栏；③顶部深色区块没有 MIUI 的按压/折叠动画；④切到 MD3E 后设置页只剩一个主题切换。本轮全部按库规范重做。

### 33.1 弹窗一律走 `OverlayDialog`，禁止 `androidx.compose.ui.window.Dialog`
- `Dialog` 是系统窗口：遮罩是平铺半透明、圆角/边距/进出动画全靠自绘，拼出来就是「原生弹窗」。
- 现在统一用 `top.yukonga.miuix.kmp.overlay.OverlayDialog`：`windowDimming` 遮罩、squircle 面板、MIUI 进出场动效、`DialogDefaults` 的 12/24dp 内外边距，全部与系统弹窗一致。
- 封装在 `ui/miuix/MiuixDialogs.kt`：`MiuixOptionDialog`（单选，选项行用 `BasicComponent` + `RadioButton`）、`MiuixConfirmDialog`、`MiuixInputDialog`、`MiuixDialogActions`（横排两键）、`MiuixDialogActionStack`（三键以上竖排）。
- 已迁移：设置页选择器、路线重命名/删除、录制保存/放弃、模拟预检查。**新增弹窗不要再写 `Dialog + Card`。**

### 33.2 底栏空白：`FloatingNavigationBar` 已自带底部安全区
`defaultWindowInsetsPadding = true` 时它会按手势条/三键导航算好底部间距（系统 ≤16dp 给 24dp，否则 12dp + 系统高度）。外面再包一层 `windowInsetsPadding(WindowInsets.navigationBars)` 就是**双倍**，底栏被顶到离屏幕底一大截，中间留白——这就是用户看到的那片空白。现在只保留库自己的计算。

### 33.3 顶部标题：交给 Scaffold 的 `TopAppBar`
- 一级 tab 用 `TopAppBar(title, largeTitle, subtitle, scrollBehavior = MiuixScrollBehavior())`：滚动时大标题收起、小标题淡入，就是 MIUI 的折叠动画；页面里不再自己画 32sp 标题。
- 设置子页用 `SmallTopAppBar` + `navigationIcon` 返回键，页面里不再画返回头（否则两条标题、两套层级）。
- 折叠需要内容侧配合：每个可滚动页面都要接 `Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)`。
- 切路由时要把 `scrollBehavior.state.heightOffset/contentOffset` 归零，否则从已折叠页切过去新页一进来就是收起态。
- 顶部留白和底部留白一样**按页面**施加（一级页 = TopAppBar 高度，二级页 = 状态栏高度），否则进出二级页时整块布局会突然上移。

### 33.4 首页卡片：`Card` + `PressFeedbackType.Sink`
`Card` 的按压反馈默认是 `None`。要 MIUI 那种「按住缩一下」必须显式传 `pressFeedbackType = PressFeedbackType.Sink`（`onClick` 也要给，否则不可按压）。自绘 `Box.background(...)` 永远不会有这个反馈。

### 33.5 列表行：`BasicComponent` 是唯一行组件
设置项、分类入口、自检行、操作入口全部换成 `BasicComponent(title, summary, startAction, endActions, onClick)`，行高/字号/内边距/按压反馈与系统设置页一致。自绘 `Row + clickable + 15sp/12sp` 的手搓行不要再加。

### 33.6 MD3E 是独立套件，不是「换皮」
- `ui/m3e/M3eDesign.kt`：自己的 `ColorScheme`（浅/深）、`Shapes`（24/30dp）、`M3eCard`/`M3eRow`/`M3ePillButton`/`M3eLargeHeader`/`M3eIconButton`/`M3eSectionLabel`。
- `ui/m3e/M3eHomeScreen.kt`：双色大标题 + tonal 状态大卡 + 分区标签 + 药丸按钮。
- `ui/m3e/M3eSettingsScreen.kt`：**完整六类设置**（配速/心率/GNSS/反检测/外观/关于），与 Miuix 侧功能等价；单选弹窗用 MD3 `AlertDialog`（那是 MD3 规范，不是系统原生样式）。
- `ui/m3e/M3eRouteListScreen.kt`：多路线列表 + 重命名/删除。
- `ui/m3e/MainScreen.kt`：自己的悬浮药丸底栏（不是 Material `NavigationBar` 的整条贴底样式）。
- 转场同样**禁止跨页 alpha**：用 `slideInHorizontally` 位移，不用 `fadeIn/fadeOut`。

## 34. 转场/底栏/弹窗第三轮修正（2026-12-06 实机反馈）

### 34.1 内容必须穿透到悬浮底栏下面
用户反馈「悬浮底栏下面还有空白截断区，内容没有穿透到底下」。根因是外层把整块内容按底栏高度往上抬了。
现在：
- Scaffold 的内容区**不加任何底部 padding**，页面铺满整屏（含底栏下方）；
- 每个一级页自己给滚动内容补底部留白（`bottomPadding = 104.dp`），最后一项能滑到胶囊上面；
- 二级页（地图/编辑/模拟/录制/权限引导）自己做 `statusBarsPadding().navigationBarsPadding()`，
  不再依赖外层统一 padding。

### 34.2 标题栏属于页面自己
上一轮把 `TopAppBar` 放在 Scaffold 的 `topBar` 槽里，导致切页时**标题瞬间被新页顶掉**，
旧页的大标题凭空消失（录屏里能逐帧看到）。现在每个页面是：

```kotlin
Column {
    TopAppBar(...)   // 或 SmallTopAppBar + 返回键
    内容
}
```

标题栏跟着页面一起滑，`SmallTopAppBar` 的返回键也只属于那个页面。

### 34.3 预测返回按 `NavTransitions.MiuixDefault` 的标准
官方几何（miuix-nav `NavTransitions.kt`）：
- 进入/离开的顶层页：`translationX = -d * width`（整幅位移，线性，跟手 1:1）；
- 被覆盖页：`translationX = -0.25 * width * coverProgress`，`alpha = 1 - 0.1 * coverProgress`；
- 圆角裁剪与暗色遮罩是独立的效果层（`enableCornerClip` / `dimAmount`），不属于转场本身。

本项目实现：
- 手势中把**返回目标页**真的渲染在当前页下面（共用一级页提升到 MainScreen 的 `ScrollState`，
  所以手势里看到的位置和松手后一致），加 `0.55 * (1-p)` 的黑色遮罩；
- 当前页 `translationX = p * width` + `28dp * p` 圆角裁剪，**不改 alpha**；
- 提交时 `skipNextTransition = true` 直接落位（页面已在屏幕外，再播一次转场会闪）；
  取消时 `folmeSpring` 弹回。
- 进度只在 `graphicsLayer` 里读（`derivedStateOf` 只订阅「是否跟手」），拖动时不重组整棵树。

### 34.4 单选设置改行内下拉
设置页的「默认配速模式 / 体质预设 / 拦截策略 / 抖动方向 / 界面风格 / 主题外观」不再弹居中对话框，
改成 `MiuixDropdownRow`：行尾当前值 + 下拉箭头，点击在**该行下方**弹出选项列表
（`OverlayListPopup` + `ListPopupColumn` + `BasicComponent`），选中项右侧打勾。
这是 MIUI 设置页的标准形态，也是参考视频里 `TopAppBar Style` 的交互。

### 34.5 新建路线必须「确定」才落库
点「新建」只是开一个**草稿**（`draftTrackId`）：编辑页点「确定/保存」才算建好；
直接返回时若草稿还没画点就把它删掉，路线列表里不再留一条空的「新路线」。
Miuix 与 MD3E 两套都按这个语义实现。

### 34.6 MD3E 补齐
- `M3ePillButton` / `M3eIconButton`：Surface 的 content 会被 `propagateMinConstraints` 撑满，
  Row/Box 必须 `fillMaxSize()` + 居中对齐，否则文字贴左上角（用户截图反馈）。
- 路径编辑页改用 `AMapTrackView`（与 Miuix 侧同一套高德地图），不再是只有线条的自绘 `RouteCanvas`；
  页头加「确定」按钮。
- 一级页同样让内容穿透底栏，末尾补 96dp 空白。

## 35. 转场方向、下拉弹层与主题预览（2026-12-06 第四轮）

### 35.1 返回转场方向写反了
> **转场几何已被 §36.5 取代**：现在只让一页动，旧页不再左移 1/4 屏，也不再 alpha 0.9。本节保留历史修正记录。

之前 pop 写成「父页从 -1 屏滑入 + 上层页只走 1/4」，看起来像父页从左边撞进来。
按 `NavTransitions.MiuixDefault` 修正为：

| 方向 | 进入页 | 退出页 |
|---|---|---|
| 前进 | `+width -> 0` | `0 -> -width/4`，alpha `1 -> 0.9` |
| 返回 | `-width/4 -> 0` | `0 -> +width` |

预测返回手势的几何本来就与之一致，不需要另写一套。

### 35.2 MD3E 转场「新页从自己身上滑过去」
`AnimatedContent` 的解构参数里已经有 `stage`，但渲染设置页时用的是外层 `settingsStage`，
导致**正在退出的那一页也被渲染成新页面**。必须用解构出来的 `stage`。
另外 MD3E 的 `rank` 要同时算 tab / pathStage / settingsStage，返回时才会真的反向播。

### 35.3 下拉弹层（对齐 Miuix Gallery）
- 选项**只放标题**，单行紧凑；详细说明留在该行的 subtitle 里，不在弹层重复；
- `alignment = PopupPositionProvider.Align.End`：弹层右对齐到该行；
- `enableWindowDim = false`：下拉不压暗背景；
- 选中项文字用主色 + 行尾打勾。

### 35.4 文字和下拉箭头必须留间距
`DropdownArrowEndAction(modifier = Modifier.padding(start = 8.dp))`，否则箭头贴着文字。

### 35.5 卡片内不要行分割线
Miuix 的卡片靠**行内边距**分隔，不画 `HorizontalDivider`（Basic Component 规范图就是这个）。
设置页 17 条、首页 2 条、路径列表 1 条全部删除。弹窗底部按钮之间的细线是弹窗 chrome，保留。

### 35.6 主题明暗改成预览卡
「主题外观」不再是下拉：两张 112dp 高的缩略页面卡（浅色/深色）+「跟随系统」开关。
选中项 2dp 主色描边 + 文字主色；跟随系统打开时两张卡置灰（alpha 0.55）且不可点。

## 36. OS4 玻璃底栏、Miuix 原生 preference 与「只有一页在动」的转场（2026-12-06 第五轮）

用户提供的实机截图/录屏暴露四类问题：①设置页整页纯白、控件之间没有灰底分隔，滑块/下拉叠在一起；②路径列表的操作按钮是透明 TextButton，实机上只剩文字且「重命名」折行；③MD3E 编辑页的绿色「确定」被 Surface 撑到 3/4 屏，直接盖住路线标题；④转场时旧页左移 1/4 屏被裁掉标题，两页各露一半，出现接缝和重影。

### 36.1 底栏必须是 miuix-glass 的 `GlassNavigationBar`
`FloatingNavigationBar` 只是悬浮胶囊，不是 OS4 玻璃材质。改用：

```kotlin
val backdrop = rememberLayerBackdrop()
Scaffold(bottomBar = {
    GlassNavigationBar(
        items = listOf(GlassNavigationItem(icon, label), …),
        selectedIndex = selectedPage,
        onSelect = { selectTopTab(it) },
        backdrop = backdrop,
        visible = !hideBottomBar,
    )
}) {
    Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface)) { … }
}
```

- `backdrop` 的 `layerBackdrop` 必须加在页面内容 Box 上、且放在 `background(...)` **之前**，玻璃才能采样到「页面底色 + 内容」；不要把底栏自己录进去。
- 收起/展开交给 `visible`，它自带 OS4 的缩放/淡出/模糊动画；不要再手写 `translationY` 进度。
- `defaultWindowInsetsPadding = true` 已含手势条安全区，外面不要再加 `navigationBarsPadding`。
- `miuix-blur` AAR 声明 minSdk 33，本应用 minSdk 31：`AndroidManifest.xml` 必须保留 `<uses-sdk tools:overrideLibrary="top.yukonga.miuix.kmp.blur" />`，33 以下自动退化为不透明材质。

### 36.2 页面底色用 `surface`，卡片用 `surfaceContainer`
Miuix 的 token：`background` = 纯白、`surface` = `#F7F7F7`、`surfaceContainer` = 纯白（深色反之）。之前整页用 `background`，白页 + 白卡 = 控件糊成一片。
现在 `Scaffold(containerColor = surface)`、每页 `TopAppBar(color = surface)`、页面转场容器 `.background(surface)`；`Card` 默认就是 `surfaceContainer`，不再逐页改卡片颜色。

### 36.3 设置行一律用 `miuix-preference` 官方组件
- `SliderPreference` 取代「`BasicComponent` + `bottomAction { Slider }`」手写组合；
- `SwitchPreference` 取代「`BasicComponent` + `Switch`」；
- `OverlayDropdownPreference` 取代 `MiuixDropdownRow`（`OverlayListPopup` + `ListPopupColumn` 手写弹层）。
官方组件会自己算行高、内边距、浮层背景/圆角/阴影和上下翻转，不会再出现「下拉选项透明地盖在下一行滑块上」。

### 36.4 路径卡操作按钮：2×2 OS4 玻璃按钮
4 个等宽透明 `TextButton` 在 360dp 屏上每格只有约 70dp，减掉内边距后放不下「重命名」。
改成两行两列、每个 `Modifier.weight(1f)` 的 `GlassDialogButton`（包在 `MiuixOs4Button` 里）：主操作（编辑）用 `Primary` 主色实心，其余用 `Normal` 的 tonal 半透明灰底，删除用 `Destructive`。每个按钮都有可见容器，标签 `maxLines = 1`。不再用 basic `Button` 的 `buttonColorsPrimary()` / `buttonColors()` 实心蓝灰块。

### 36.5 转场：只让一页动，旧页原地不动
旧实现前进时把旧页左移 `width/4` + `alpha 0.9`，返回时让父页从 `-width/4` 回位 —— 旧页标题被裁掉、两页各露一半，且 alpha 0.9 会透出下层内容。

| 场景 | 进入页 | 退出页 |
|---|---|---|
| 进二级页 / 设置子页 | `+width -> 0` | 不动（`ExitTransition.None`） |
| 返回 | 不动（`EnterTransition.None`，已在下面） | `0 -> +width` |
| 一级页切 Tab | `±width/8 -> 0` | 不动 |

- 任何转场都禁止 `fadeIn/fadeOut` 和 `targetAlpha < 1`（§28）。
- 预测返回：目标页**原地、原色**铺在下面，不再压 `0.45 * (1-p)` 黑遮罩（白底会被压成灰幕）；当前页 `p * width` 右移 + `28dp * p` 圆角裁剪 + `1 - 0.04p` 轻缩放 + `16dp * p` 阴影，和 OS4 的卡片式返回一致。目标页不做 `-width/4` 位移，避免标题被裁。
- 提交时 `skipNextTransition = true` 直接落位；取消时 `folmeSpring` 回弹。

### 36.6 MD3E 编辑页「确定」必须显式限宽
`Material3 Surface` 在 Row 里会被最大宽度撑开。调用处必须 `Modifier.width(88.dp)`，标题 `maxLines = 1 + Ellipsis`；否则「确定」会盖住路线名。

### 36.7 代码位置
`MainScreen.kt`：`GlassNavigationBar`、`rememberLayerBackdrop`、`LocalMiuixBackdrop`、`routeTransition`；`MiuixOs4.kt`：`MiuixOs4Button` / `MiuixOs4DialogActions` / `MiuixOs4DialogActionStack`；`MiuixSettingsScreen.kt`：`SettingsPickerRow`（`GlassDropdownPreference`）/ `SettingsSwitchRow` / `SettingsSliderItem`；`MiuixRouteScreens.kt`：`RowActionButton`；`RouteFlowScreens.kt`：MD3E 编辑页页头。

### 36.8 MD3E 编辑页整体沉浸，按钮悬浮贴底
MD3E 的 `RouteEditorScreen` 不再把两排操作按钮当作 `Column` 的独立行（那样会把地图压短、按钮落在页面白底上）。现在整页是 `Box`：地图从状态栏后面铺满，页头与底部操作条都用 `zIndex` 叠在 `AMapTrackView` 上。

- 页头：`M3eMainScreen` 对 `path == 1` 不再统一加 `statusBarsPadding`，由编辑页页头自己加；标题用 `surface.copy(alpha = 0.86f)` 的胶囊，避免文字直接压在地图注记上；「确定」保持 `88.dp` 限宽。
- 底部：操作条 `align(BottomCenter)`，左右/底部 12dp、两行间距 8dp，按钮用 `M3ePillButton`，次操作 `surface.copy(alpha = 0.92f)` 半透明白底、主操作「已闭环」保持主色；`processingNote` 的 `Card` 放在同一浮层按钮上方。
- 这样 MD3E 编辑页和 Miuix 编辑页一样是地图沉浸式，顶部不再有空白色页头带，底部按钮悬浮附着在画面下方。

## 37. Miuix 主题控件全面 OS4 化（2026-12-06 第六轮）

用户实机截图指出：路径页 2×2 蓝/灰块、模拟前检查弹窗底部的纯文字「返回调整 / 仍要启动」、重命名弹窗的「取消 / 确定」都不是 Miuix 样式；预测返回时目标页被压成灰色也不对。本轮把 Miuix 主题的控件层统一到 `miuix-glass`。

### 37.1 按钮只用 Miuix 官方组件
- 白色卡片和弹窗内部的动作按钮统一走 `MiuixOs4Button` → `GlassDialogButton`：`Normal` 用 tonal 半透明灰底，`Primary` 用主题色实心，`Destructive` 用错误色文字。路径卡、模拟页、录制页、权限引导都覆盖。
- 压在地图上的编辑页底部操作条改成一个 Miuix `Card`：撤销/清空用 `IconButton` + Miuix `Undo`/`Delete` 图标，闭环/示例用 `TextButton`，路线处理用 `CleanMiuixTabRow`（`TabRow`）单选；不再用 `GlassCard` 伪造的整排大胶囊按钮。
- 地图底图切换用 Miuix `Button`（`ButtonDefaults.buttonColors()`），不再用可点击 `Card` 伪装按钮。
- 不再直接使用 basic `Button` / `TextButton` 的实心蓝灰块或纯文字按钮。

### 37.2 弹窗只用 `GlassDialog`
- `MiuixConfirmDialog`、`MiuixInputDialog`、模拟前检查、保存录制、退出录制全部改为 `GlassDialog`。
- 底部动作改为横向两个 `GlassDialogButton`（取消 tonal + 确认主色/删除色），或三个以上动作时竖排 `GlassDialogButton`；不再用 `HorizontalDivider` + `TextButton` + `VerticalDivider` 拼「MIUI 旧版文字按钮条」。
- 输入框用 `GlassTextField`，跟随弹窗的半透明材质，不再用 basic `TextField`。
- `GlassDialog` / `GlassIconButton` / `GlassDropdownPreference` 在页面内部统一传 `backdrop = null`：它们本身就在 `MainScreen` 的 `layerBackdrop` 采样范围内，再采样同一份内容会形成自采样递归，RenderThread 在 `MiBackgroundBlurBlend` 里直接 SIGSEGV 栈溢出。`LocalMiuixBackdrop` 只给页面外的 `GlassNavigationBar` 用。

### 37.3 其他控件
- 设置页单选行改用 `GlassDropdownPreference`，弹层是根 Scaffold 托管的 OS4 玻璃浮层；`SwitchPreference` / `SliderPreference` 继续用 `miuix-preference` 官方实现（库内没有对应的 Glass 版本）。
- 悬浮在地图上的返回键改用 `GlassIconButton`，不再手写 `Box + CircleShape + background`。
- 顶栏内的普通 `IconButton` 保留 Miuix 原生实现：OS4 顶栏图标是裸图标 + 按压反馈，不套玻璃圆底。

### 37.4 关于页对齐 Miuix 官方 `AboutPage`
对照官方参考 App（`top.yukonga.miuix.uitest`）的 `AboutPage.kt` 后，关于页从「44dp Info 图标 + 普通 Card + 自绘设置行」改成官方形态：

- 顶部居中 88dp 白色圆角 App 图标（官方同款无阴影白底，内部 64dp 主题色图标），下方 35sp 粗体应用名，再下方 `v版本名 (versionCode)`；图标和文字随页面滚动，不单独压成一张卡片。
- 内容分三张 `GlassCard`，行统一用 `miuix-preference` 的 `ArrowPreference`，由库自带右侧 chevron，不再自绘 `SettingsCategoryRow` 的 ChevronRight：
  - 项目源码 / 问题反馈（`github.com/chuncui24/ghostrun`）；
  - 权限引导 / 应用信息（应用信息跳系统 `ACTION_APPLICATION_DETAILS_SETTINGS`）；
  - 开源许可（GPL-3.0）/ LSPosed 框架。
- 右侧说明文字用 `MiuixTheme.colorScheme.onSurfaceVariantActions`、`body2` 字号；所有外部链接走 `LocalUriHandler`。
- 关于页仍停在设置 `stage = 6` 子页内，顶部「关于」小标题与返回栈不变；不另起一套 Scaffold 路由。

### 37.5 App 图标与关于页共用同一个「跑步」图形
- 新增 `res/drawable/ic_directions_run.xml`（24dp 矢量，Material Icons `DirectionsRun` 跑步人形路径），关于页 88dp 白色圆角容器内用 `painterResource` 画 64dp 版本，tint 跟随 `MiuixTheme.colorScheme.primary`（浅色默认 `#3482FF`）。
- 启动器图标不再用系统 `ic_menu_mylocation`：`res/drawable/ic_launcher_foreground.xml` 复用同一跑步 path，按 adaptive icon 108dp 画布 `group scale 0.62` 居中；`mipmap-anydpi-v26/ic_launcher.xml` 为白底 + 该前景，`mipmap-anydpi-v33/ic_launcher.xml` 再加 `monochrome` 版本供 Android 13 主题图标。
- `AndroidManifest.xml` 的 `android:icon` / `android:roundIcon` 都指向 `@mipmap/ic_launcher`。改图标时只改 `ic_directions_run.xml` 与 `ic_launcher_foreground.xml` 的 path，不再维护两套图形。

### 37.6 编辑页 / 模拟页底部控件统一（2026-12-06 第七轮）
用户截图指出编辑页底部 8 个整排大按钮「不是 Miuix」、模拟页参数区又是另一套 4 个 tab，两页不统一。现在统一成同一套 Miuix 组件语言：

- **撤销 / 清空**：`IconButton` + `MiuixIcons.Symbol.Undo` / `Delete`，不再用文字大胶囊。图标库使用官方 `miuix-icons-symbol-android`，与 Miuix 0.9.5-rc04 同版本。
- **闭环 / 示例**：Miuix `TextButton`；闭环激活时用 `ButtonDefaults.textButtonColorsPrimary()`。
- **路线处理**：加密 / 圆角 / 平滑 / 简化合并为一个 `CleanMiuixTabRow`（底层是 Miuix `TabRow`），和模拟页的速度 / 步频 / 步幅 / 联动使用同一个封装、同一套 42dp 高度 / 12dp 圆角 / 9dp 间距。
- **容器**：编辑页底部操作条包在一个 Miuix `Card` 内；模拟页参数卡也使用 `Card`，两页视觉层级一致。不再出现「一排 4 个整宽大按钮」。
- **主操作**：编辑页「保存」与模拟页「开始模拟 / 继续模拟」都用 `MiuixOs4Button` 的 `Primary`，尺寸语义一致。
- **地图底图切换**：`MapLayerTogglePill` 改用 Miuix `Button`，编辑页 / 模拟页 / 录制页共用同一个组件，不再用 clickable `Card`。
- **玻璃控件 backdrop**：页面内部的撤销/清空等只使用普通 Miuix 按钮，不套玻璃；页面内玻璃返回键 / 弹窗仍 `backdrop = null`，避免自采样递归崩溃。

### 37.7 编辑 / 模拟 / 录制顶栏 A3、玻璃面板与地图缩放（2026-12-06 第八轮）
用户先选参考方案 A，随后决定把返回键「合并起来」——最终采用 A3：返回键、标题摘要、保存/搜索/底图全部收进同一张玻璃面板。参考图见 `docs/layout/refs/topbar-a3-merged.png`。

- **统一 A3 顶栏**：三个地图页共用同一套结构——`MiuixCircularBackButton` 在面板第一行最左侧，18sp 粗标题 + 11sp 路线/状态摘要；面板左右各留 12dp，圆角 23dp。编辑页第一行右侧放 36dp `MiuixOs4Button`「保存」，第二行是搜索框 + `MapLayerTogglePill`；模拟页第一行右侧放底图切换；录制页第二行放底图 + 跟随。
- **玻璃面板**：新增 `MiuixOs4.kt` 的 `MiuixGlassPanel`，内部仍是官方 `GlassCard`。`GlassCard` 默认只画极淡的 translucent fill，直接铺在 AMap 上几乎不可见，因此外层补主题色半透明渐变（92% → 78% surface）、1dp 高光边和 10dp 阴影；`GlassCard` 自身 fill 设透明，避免叠两层。页面内不复用 `LocalMiuixBackdrop`，不会触发 `MiBackgroundBlurBlend` 自采样递归。
- **编辑页底部**：撤销 / 清空、闭环 / 示例、处理 TabRow 全部收进同一张 `MiuixGlassPanel`，不再是一排散落的实心大胶囊。撤销/清空不再写 `processingNote`，左下角不会出现「已撤销上一步 / 路线已清空」提示。
- **录制页底部合并**：里程/用时/点数/精度 + 提示文案 + 1dp 分隔线 + 开始/暂停/继续/重录/保存按钮全部收进同一张 `MiuixGlassPanel`；按钮不再悬浮在卡片外。
- **模拟页**：顶栏改成 A3 单行面板（返回 + 路线模拟 + 路线名/状态 + 底图）；底部实时数据卡与参数卡都换成 `MiuixGlassPanel`。
- **地图缩放**：高德自带白色方形缩放键通过 `uiSettings.isZoomControlsEnabled = false` 隐藏；`MiuixMapZoomControl` 是右侧垂直居中的 46dp 宽玻璃胶囊，23dp 圆角、上下两个 46dp `IconButton`、中间 1dp 分隔线。放大用 `MiuixIcons.Symbol.Add`，缩小用 `Text("−")`：Miuix Symbol 里的 `Remove1` 是「退出」、`Remove2` 是圈减、`ZoomOut` 是斜向缩放箭头，都不符合「−」语义，因此不再硬套图标。
- **实机验收**：已在 Xiaomi 15 Pro（Android 17）上逐页截图确认：
  - 编辑页：面板深色半透明、地图透出；返回键/标题/保存同一基线；搜索框、底图、玻璃底栏和缩放胶囊均可见。
  - 模拟页：顶栏单行 A3，底部两张玻璃卡，缩放胶囊无遮挡。
  - 录制页：顶栏两行（返回 + 状态 / 底图 + 跟随），底部数据和控制合并为一张玻璃卡，开始录制按钮在卡内。
- 待观察：玻璃面板用的是「半透明渐变 + 边框 + 阴影」，不是真正的 backdrop blur；因为页面内不能复用页面采样源。若后续要真模糊，需要给 AMap 单独准备一份不包含 Compose 覆盖层的 Backdrop。

### 37.8 远端同步、Miuix rc05、首页精简与 MD3E 路由合并（2026-12-06 第九轮）

- **远端同步**：`chuncui24/ghostrun` 的 `main` 从 `c11aa36` 前进到 `283de35`，内容集中在 Editor 去 JavaFX 化、通用 Launcher + jpackage、CI actions v5 与文档；`app/` 下 UI 代码没有变化。用 PortableGit 执行 `fetch` + `pull --rebase --autostash`，本地未提交改动完整保留，当前 HEAD 为 `283de35`。
- **Miuix 版本**：`miuix-ui-android`、`miuix-preference-android`、`miuix-glass-android`、`miuix-icons-symbol-android` 从 `0.9.5-rc04` 升到 `0.9.5-rc05`。rc05 带来 Monet 动态取色、`BottomSheet` / `GlassDialog` 配色与动效、`GlassBottomSheet` 标题模糊；破坏性变更移除 `AddWithCircleBottom` 和 `GlassBottomSheetDefaults.ProgressiveBlurRampDistance`，项目未使用。升级后编译通过，Miuix 首页真机可用。
- **首页精简（两套主题同步）**：移除「显示诊断信息」开关、重复的「重新检测」行、hero 里的设备型号 / Android 版本、诊断详情卡。Miuix 首页把刷新入口放到顶栏右上角 `Refresh` 图标按钮；MD3E 首页放在标题右侧圆形刷新按钮。首页只保留状态结论、版本、自检列表和权限引导。`SettingsStore.showHomeDiagnostics` 与主壳对应参数已删除。
- **MD3E 路径编辑 / 模拟**：`RouteFlowScreens.kt` 重写为全屏 `AMapTrackView` + 单顶栏 `Surface` + 单底栏 `Surface`。编辑页顶部一张面板放返回、标题、路线摘要、保存、地点/坐标搜索、底图、加点提示；底部一张面板放撤销 / 清空、闭环 / 示例、加密 / 圆角 / 平滑 / 简化。搜索使用 `LocationSearchHelper`，结果直接移动地图相机。模拟页补上地图、实时 `currentLocation`、卫星图切换、暂停 / 继续 / 停止；顶部一张面板，底部一张面板放实时数据、参数 Tab、滑条和授权提示。
- **MD3E 状态栏沉浸**：主壳 `statusBarsPadding` 条件从仅 `path == 1` 扩展到 `path == 1 || path == 2`，编辑和模拟页自己用 `statusBarsPadding` 处理状态栏。
- **MD3E 停止模拟**：模拟页停止动作改为同时复位 `running` / `paused`，不再残留「已停止但仍显示运行中」的状态。
- **实机验收**：Xiaomi 15 Pro（Android 17）上确认 MD3E 首页、编辑页地图 / 单顶栏 / 单底栏、模拟页地图 / 当前位置蓝点 / 里程步数心率更新 / 停止后进程存活；Miuix rc05 首页右上刷新与精简自检正常。
- **待办**：设置页「诊断开关位于首页」的文案修改晚于当前安装包，最终 release 需在文案修改后重建；Miuix 路由编辑 / 模拟在 rc05 下尚未重新实机验收。

### 37.9 页面转场空白修复（2026-12-06 第十轮）

用户实机录像里，从设置主页进入子页 / 从子页退回首页时，会闪过一帧只剩底栏的纯黑页面。根因是 `AnimatedContent` 的 `ExitTransition.None` / `EnterTransition.None` 在部分情况下会让旧页或目标页在转场开始瞬间就退出组合，而另一页仍在滑动，于是露出外层纯黑背景。

- **Miuix**：前进/切 Tab 时，旧页改为 `slideOutHorizontally(spec) { 1 }`，只做 1px 位移，既让退出动画真正运行到目标页盖满，又在视觉上保持原地；返回时目标页改为 `slideInHorizontally(spec) { 1 }`，保证起始帧就绘制在旧页下方。这样三处转场都始终至少有一张不透明页面在屏幕上。
- **关键坑**：把退出偏移写成 `0` 时，Compose 会把这个 `slideOut` 当成“已经完成”，旧页在目标页滑入前就被移除，转场开头会露出一帧黑底；必须留 1px 的非零位移。
- **预测返回手势**：跟手位移只能作用于 `backSourceRoute`（发起手势的旧页），不能再用 `route == currentRoute`。`performBack()` 后目标页会成为 current，如果继承 `p≈1` 的 `translationX`，第一帧会被推出屏幕；提交时也不能先 `snapTo(0)` 再切路由，否则旧页会先闪回全屏。正确顺序是 `performBack()` → `backProgress.snapTo(0f)` → 清空 `backSourceRoute`；取消手势则弹性回位。
- **手势返回的底栏**：`visible` 在跟手期间按 `backTarget.isDetail` 判断，从二级页回一级页时底栏随目标页一起出现，不等到松手后突然弹一下。
- **MD3E**：同一套几何同步修改。
- **验收**：`build.cmd check` 通过；重点回归 Miuix 设置主页 ↔ 外观、设置 ↔ 首页，以及 MD3E 路径编辑 ↔ 模拟。

### 37.10 手势返回松手闪屏修复（2026-12-06 第十一轮）

只有**手势（预测性）返回**会闪，按钮返回和普通点击转场正常。实机 121fps 录屏逐帧看：手势提交那一帧，旧页（外观）被画回原位整屏铺满 1 帧，随后才切到目标页 —— 不是黑帧，是「旧页弹回」。

- **根因**：旧页在提交瞬间还有两层绘制来源 —— `AnimatedContent` 的退出内容，以及 `graphicsLayer` 里由 `backProgress` 决定的位移。只要在换页完成前把进度归零（或清掉 `backSourceRoute`），旧页那一帧就会回到 `translationX = 0` 并盖住目标页。
- **修复**：
  1. 提交时先 `backProgress.animateTo(1f)`，把当前页滑到完全出屏，再切路由；这样换页那一帧旧页已经在屏幕外。
  2. 新增 `hiddenRoute`：提交前记下旧页，命中它的内容整层 `alpha = 0f`，直到 `delay(320)` 后才放开。即使 `AnimatedContent` 还把旧内容留在合成里一帧、或者进度被复位，也不会盖住目标页。
  3. 预览铺底页（`RouteHost(backTarget)`）与底栏 `visible` 都加上 `backSourceRoute == currentRoute` 条件：提交后源页已不是 current，预览页直接交给 `AnimatedContent` 的新内容，不再多画一份。
- **关键坑**：不能只靠「先 `performBack()` 再 `snapTo(0f)`」—— 同一协程里没有挂起，但 `AnimatedContent` 换页那一帧仍会画出旧内容；必须让旧页在换页前就已经不可见。
- **验收**：`build.cmd check` 通过；release `0.6.0-build.20261206-2036` 实机手势返回（外观 → 设置、设置 → 首页）无闪帧，用户确认已修复。

## 38. OS4 样式变量与 token 体系（2026-12-07 第十二轮）

此前 MD3E 的状态色、字号、间距、圆角散落在各屏的硬编码里：同一个「警告色」在两个文件里各写一次 `0xFFFFB020`，同一个 14sp SemiBold 出现四次。改一个值要全仓搜，且两套主题之间必然漂移。本轮把它们收敛成 token。

### 38.1 唯一真源

`app/src/main/kotlin/com/ghostrun/app/ui/m3e/M3eTokens.kt` 是 MD3E 样式变量的**唯一真源**，四个 object 各管一类：

| object | 管什么 | 备注 |
|---|---|---|
| `M3eStatus` | 状态色 `success` / `warning` / `error` / `neutral` | 明暗双值，`@Composable get()` 按 `M3eTheme` 的 `dark` 取值 |
| `M3eType` | 字体（字号 + 字重 + 可选行高/字距） | 页面文字一律 `LocalTextStyle.current.merge(token)` |
| `M3eSpace` | 间距 `dN` = `N.dp` | padding / spacedBy / Spacer |
| `M3eRadius` | 圆角 `card`=24dp / `hero`=28dp / `chip`=12dp | Material `M3eShapes` 的 8/12/18/24/30dp 保持原样，不重复定义 |

**状态色必须按 `M3eTheme` 的 `dark` 取值，不能用 `isSystemInDarkTheme()`**：用户手动锁定浅色时系统可能正好是深色，跟系统会取错一整套色（`M3eDesign.kt:141-143` 有注释）。

### 38.2 关键坑：`bodyLarge` 不能映射成 token

把字体表传给 `MaterialTheme` 时，**不要映射 `bodyLarge`**。

`MaterialTheme` 会把 `LocalTextStyle` 设成 `typography.bodyLarge`（已反编译 material3 1.5.0 确认：`MaterialThemeKt` 调 `Typography.getBodyLarge`）。而 MD3E 各屏的 `Text` 一律写成 `LocalTextStyle.current.merge(token)` —— 也就是说 **`bodyLarge` 是所有页面文字的「底」**。库默认 `bodyLarge` = 16sp / Normal / **lineHeight 24sp** / **letterSpacing 0.5sp**（`TypographyTokens.getBodyLarge` 字节码：16、24.0、0.5）。

一旦把它换成 token（例如 16sp Medium、无行高、无字距），会连带改掉**每一处**页面文字继承来的行高与字距：36sp 大标题的行高被放开、13sp 列表行变矮 —— 正是「布局跳变」。

正确做法（`M3eTokens.kt` 的 `M3eTypography`）：

1. **不映射 `bodyLarge`**，保持库默认 → 页面文字渲染与改动前逐像素一致；
2. 其余角色用「库默认 + token 覆盖」`MaterialDefaultTypography.xxx.merge(token)` 合成，token 只覆盖它显式声明的字号 / 字重 / 字距，库默认的行高与字距原样保留 → Material 内置组件（对话框标题/正文、按钮、输入框）跟着走 MD3E 字阶，又不会因为丢掉行高而撑坏排版。

净效果：对话框标题仍是 24sp + 32sp 行高、正文仍是 14sp + 20sp 行高，只有按钮字重按字阶从 Medium 变 SemiBold。

### 38.3 「数值不变」怎么验收

token 化的硬约束是**数值一个不改**，避免布局跳变。验收不靠肉眼，用脚本对比改动前后本文件内 `N.sp` / `N.dp` 字面量的多重集（含 token 定义）：

- 任何数值**不得新增**（新增只允许是 brief 明确要求的大屏限宽 560dp / 840dp）；
- 任何数值**不得整体消失**（消失说明某处被漏改或改错）；
- 每个减少量必须与替换处数逐项吻合。

`RouteFlowScreens.kt` 本轮结果：11sp −7、12dp −5、14sp −4、8.dp −3、4.dp −3、12.sp −2、10.dp/16.dp/18.sp/28.dp/6.dp 各 −1，无新增数值。

刻意**保留**为裸数值的三类：elevation（`tonalElevation` / `shadowElevation`）、图标尺寸（`Modifier.size(16.dp)` 等）、Canvas 绘制几何（速度曲线的 `4.dp.toPx()` / `strokeWidth` 等，曲线几何不允许变）。

### 38.4 代码位置

- token 定义：`ui/m3e/M3eTokens.kt`
- 主题壳（明暗 + Monet + `LocalM3eDark`）：`ui/m3e/M3eDesign.kt:129-151`
- 已 token 化的页面：`ui/m3e/` 全目录 + `ui/RouteFlowScreens.kt` 的模拟页与共享私有组件
  （`M3eMapPanel` / `M3eMapLayerChip` / `M3eStat` / `M3eParamSlider` / `M3eSpeedCurve`）
- 未 token 化（后续项）：`RouteFlowScreens.kt` 的**编辑页** `RouteEditorScreen` + `M3eSearchField`

## 39. Monet 动态取色、miuix-nav 转场与 MD3E 补齐（2026-12-07 第十二轮）

### 39.1 Monet 动态取色

设置 → 外观新增「Monet 动态取色」开关，**默认启用**，两套主题都支持。

- 唯一真源：`SettingsStore.monetEnabled`（`data/SettingsStore.kt:247-250`，默认 `true`）
- Miuix：`ui/miuix/MainScreen.kt:322-324` 把 `AppThemeMode` × `monetEnabled` 映射成 `ColorSchemeMode.MonetSystem / MonetLight / MonetDark / System / Light / Dark`
- MD3E：`M3eTheme(dark, monet)` 里 `!monet` 用固定的 `M3eLightColors` / `M3eDarkColors`，否则 `dynamicLightColorScheme(context)` / `dynamicDarkColorScheme(context)`
- 开关入口：Miuix 设置 → 外观；MD3E 设置页外观分组

### 39.2 miuix-nav 转场

Miuix 主题改用 miuix-nav 的 `NavDisplay` + `NavTransitions` 取代手写 `AnimatedContent` / `PredictiveBackHandler`，含两处 Expansion 无缝过渡与大屏限宽。**转场几何的唯一真源仍是本文档 §28 / §29 / §36.5**，本轮未改写它们。

### 39.3 MD3E 补齐：录制页、对话框套件、模拟页对齐

- **录制页**（新增 `ui/m3e/M3eRouteRecordScreen.kt`）：参数表与 `MiuixRouteRecordScreen` 逐个对齐，页面只画状态 + 转发点击；业务链路（`MainActivity` + `RouteRecordingService`）零改动。MD3E 不再需要「回 Miuix 界面录制」。
  - 退出路径全覆盖：顶栏返回 / 放弃退出 / 系统返回手势 / 保存都落到 `onStopRecording` 或 `onSaveRecordedTrack`，最终由 `RouteRecordingService.shutdownRecording()` 收尾（停 `MockLocationService` + `TestProviderManager.unregister()` + `resetSimPersistedFlags()`）。
  - 无兜底坐标：`initialCameraTarget` 初始为 `null`。
- **对话框套件**（新增 `ui/m3e/M3eDialogs.kt`）：`M3eConfirmDialog` / `M3eInputDialog` / `M3eSingleChoiceDialog`，共用同一套外壳（`M3eRadius.hero` + 标题 SemiBold + token），需要第三个动作时用 `extraActionLabel`。路线删除确认 / 重命名、录制保存 / 放弃退出、设置页选择器全部改用它（净减 276 行）。
- **模拟页对齐**：`RouteSimulateScreen` 及其共享私有组件的硬编码改走 token；新增 `M3eType.panelTitle`（18sp Bold）/ `captionSmall`（11sp）/ `captionSmallEmphasis`（11sp Medium）/ `M3eRadius.chip`（12dp）。
- **暗色窗口**：新增 `app/src/main/res/values-night/themes.xml`，parent 换成 `android:Theme.Material.NoActionBar`，避免暗色模式下冷启动闪白。**不加任何颜色覆盖项**，App 配色仍由 Compose 决定。

### 39.4 依赖版本（唯一真源：`app/build.gradle.kts`）

miuix 全家桶统一 `0.9.5-rc05`：`miuix-ui-android`、`miuix-preference-android`、`miuix-glass-android`、`miuix-nav-android`、`miuix-icons-symbol-android`。升级时必须**整套同版本**升级。

### 39.5 待人工实机验收

以下几项本轮只做到编译通过 + 逻辑核对，**需要实机确认**：

1. `values-night` 的暗色闪白是否真的消失；
2. MD3E 主题下完整录制流程（开始 → 结束 → 轨迹出现在路线列表）；
3. MD3E 主题下完整模拟流程；
4. 预测性返回的跟手观感（MD3E 侧 `PredictiveBackHandler`）；
5. 大屏（平板/折叠屏）下 840dp 内容限宽与 560dp 悬浮底栏限宽的实际留白；
6. 三个对话框的实际排版，尤其「存并编辑 / 保存 / 取消」三动作的按钮顺序；
7. Monet 开关在两套主题下的取色效果。

### 39.6 已知遗留

- `MiuixRouteRecordScreen` 的 `exitPromptTick` 处理与 MD3E 改前同款（只看 `tick > 0`），退出录制页后计数不归零，**第二次进入录制页会立刻弹「退出路径录制？」**。MD3E 侧已改为「只对计数变化作出反应」，Miuix 侧未改（不在本轮范围）。
- `ui/m3e/M3eHomeScreen.m3eStatusColor` 的 OK/ERROR 用 `colorScheme.primary` / `colorScheme.error`，而 `ui/m3e/M3ePermissionGuideScreen` 的同名函数用 `M3eStatus.success` / `M3eStatus.error` —— 同一状态在两页语义色不一致。
- `M3eSettingsScreen` 的 `Slider` 重载弃用告警（既有，非本轮引入）。


---

## 40. 关于页重做与权限引导收敛（2026-12-07）

### 40.1 权限引导只留「核心 + 增强」

- MD3E 与 Miuix 两套权限引导页都删掉「系统入口（应用信息 / 开发者选项）」分组，信息层级收敛为 **核心权限 → 增强能力（可选）**。理由：这两个入口属于系统设置页的职责，列在引导页里会稀释主线优先级。
- 权限引导的唯一入口保留在首页状态卡：Miuix `MiuixHomeScreen` 状态卡、MD3E `M3eHomeScreen` 状态卡。关于页不再放权限引导入口。

### 40.2 MD3E 关于页（形态对齐 SukiSU Nova）

- 顶部整宽 hero 卡：`M3eRadius.hero` 圆角 + `colorScheme.primaryContainer` 底色，左上白色圆角图标块（启动器前景 `ic_launcher_foreground`，与桌面图标一致），底部 34sp 应用名（`M3eType.hero`）+ 版本号（`M3eType.body`）。中间留 56dp 呼吸区，名字沉在色块下部。
- 下方两组卡片：`应用`（应用信息 / 开源许可 / LSPosed 框架，带图标行）、`链接`（在 GitHub 查看源码 / 提交问题反馈，纯文字行）。
- 页脚保留应用简介与构建时间（`caption`），不再重复版本号卡片。
- Miuix 关于页同步删除「权限引导」行，两套主题的关于页信息层级一致。

### 40.3 转场现状（「无缝动画在各个领域」的边界）

- **已统一**：MD3E 全站页面级切换走同一个 `AnimatedContent`（`ui/m3e/MainScreen.kt:275-312`，260ms 单页位移 + 退出 1px 保活），覆盖首页 / 路线 / 设置 / 六个设置子页 / 编辑 / 模拟 / 录制；返回手势由 `PredictiveBackHandler` 驱动 4% 缩放 + 28dp 圆角。
- **未覆盖**：① 共享元素（首页状态卡 → 模拟页、路线卡 → 编辑页）未接 `SharedTransitionLayout`；② 平级 tab 切换复用同一套水平位移，未按 Material 规范改 fade-through；③ 对话框沿用 Material 默认动效，未统一曲线。这三项属于独立改造，不在本轮范围。

---

## 41. HyperOS 4 适配：系统设置入口、权限收敛与实况通知（2026-12-07）

### 41.1 权限引导新增「HyperOS 4 系统设置」

- 仅小米系设备（`Build.MANUFACTURER` / `BRAND` = Xiaomi / Redmi / POCO）展示，其他品牌不出现，避免无意义入口。
- 三张卡：**省电策略 → 无限制**、**自启动**、**后台弹出页面**；位置在「核心权限」之后、「增强能力」之前。§40 收敛后的层级不变，只是为 HyperOS 补一层保活开关。
- 跳转三级回退：官方 action → 具体组件（`com.miui.powerkeeper/.ui.HiddenAppsConfigActivity`、`com.miui.securitycenter/.permcenter.autostart.AutoStartManagementActivity`、`.permcenter.permissions.PermissionsEditorActivity`）→ 应用信息页。全部包在 try/catch，ROM 精简安全中心时也不会「点了没反应」。
- 状态：省电策略用 `PowerManager.isIgnoringBatteryOptimizations()` 真实检测（HyperOS「无限制」会同步到电池优化白名单），并作为 `EnvironmentChecker.ID_BATTERY_UNRESTRICTED` 进入首页状态卡（仅小米设备）；自启动 / 后台弹出界面没有公开读取 API，统一显示「需手动确认」，不谎报已开启。
- Manifest 增加 `com.miui.securitycenter` / `com.miui.powerkeeper` 的 `<queries>`（Android 11+ 包可见性），这不是权限。
- 代码：`home/HyperOsSettings.kt`；两套 UI 改动分别在 `MiuixHomeScreens.kt` 与 `M3ePermissionGuideScreen.kt`。

### 41.2 权限收敛（Manifest）

- 删 `CHANGE_WIFI_STATE`：代码从未调用；SYSTEM_OFF 走 su/svc，读 WiFi 状态只需要 `ACCESS_WIFI_STATE`。
- 保留（均有实际调用）：`ACCESS_FINE/COARSE_LOCATION`（定位）、`ACTIVITY_RECOGNITION`（LINKED 计步）、`FOREGROUND_SERVICE(_LOCATION)`、`POST_NOTIFICATIONS`、`WAKE_LOCK`、`ACCESS_MOCK_LOCATION`、`WRITE_SECURE_SETTINGS`、`INTERNET` / `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE`（地图与网络状态）。
- 新增 `POST_PROMOTED_NOTIFICATIONS`（API 36.1，普通权限；不声明系统不会提升实况通知）。

### 41.3 实况通知（Android 16 QPR2+ / API 36.1）

- 能力判断：`LiveUpdate.isSupported()` = `SDK_INT >= 36` && `SDK_INT_FULL >= VERSION_CODES_FULL.BAKLAVA_1` && `NotificationManager.canPostPromotedNotifications()`。低于 36.1 或用户关闭时完全退回 `NotificationCompat`。
- `MockLocationService`（模拟定位）：运行/暂停态使用 `Notification.ProgressStyle`（进度 = 当前圈 `progressInLoop`，0..1000）+ `setRequestPromotedOngoing(true)` + `setShortCriticalText`（如 `1.2km`，≤7 字符）；文案带总里程与步频，每 3s 刷一次；操作区「暂停/继续」「停止」（PendingIntent 回服务）。
- `RouteRecordingService`（真实路径录制）：录制/暂停态用不确定进度 `setProgressIndeterminate(true)`，短文本「录制中」，操作区同上。
- 通知小图标换成自绘单色矢量：`ic_stat_run` / `ic_stat_record`；动作图标 `ic_stat_pause` / `ic_stat_play` / `ic_stat_stop`。
- 不接小米私有「焦点通知 / 超级岛」：那需要小米审批 + `miui.focus.param` 私有字段；AOSP 实况通知在 HyperOS 4 上是否上岛由系统决定，代码不依赖厂商接口。

### 41.4 待人工实机验收

1. HyperOS 4 上三个入口能否直达对应开关（组件名可能又改）；
2. 省电策略设为无限制后，首页「省电策略」是否从待确认变绿；
3. 实况通知是否在状态栏胶囊 / 锁屏出现，暂停 / 停止按钮是否生效；
4. 若 HyperOS 4 未开放 AOSP 实况通知，确认普通通知仍正常（降级路径）。

## 42. 首次启动引导（OOBE，issue #30）（2026-12-07 第十四轮）

首次安装后按顺序完成权限 / 作用域配置，完成一次后不再主动弹出；**设置页始终可以重新进入**（「设置 → 首次启动引导」）。

### 42.1 产品取舍（回答 issue #30 的「待确认」）

| 问题 | 结论 |
|---|---|
| 一次性还是可重入 | 一次性（`SettingsStore.oobeCompleted` 落盘）+ 设置页可重入；重入只重放引导，不复位任何配置 |
| 是否强制完成 root / LSPosed | **不强制**。两项标为「增强能力」，必需项只有模拟位置 / 定位 / 通知；必需项未完成也允许进入主界面，完成页如实提示「还有 N 项必需配置未完成」 |
| 两套主题 | 两套都实现，共用同一份步骤模型与检查结果，只在 Miuix / MD3E 的 content 层换皮 |

### 42.2 页面结构

固定 10 步，顺序 = 依赖顺序（先 root/框架，再系统授权，最后说明与汇总）：

```
欢迎 → Root → LSPosed+作用域 → 模拟位置* → 定位* → 前台服务/通知* → 身体活动 → WRITE_SECURE_SETTINGS → 定位残留说明 → 完成汇总
```

（* = 必需项）

每页统一版式：

- 顶部：`首次启动引导` + 右侧「跳过引导」（退出整条引导并落盘完成标记）；
- 进度：`第 N / 10 步`（必需项追加 `· 必需项`）+ 10 段进度条；
- 正文：56dp 圆角图标 → 26sp 标题 → 14sp 说明 → **状态卡**（状态图标 + 结论 + 一句可操作的原因 + 本步动作按钮）→ 要点卡（最多 3 条）→ 次动作（如「打开 LSPosed 管理器」）；
- 底部：`上一步`（首步隐藏）+ `下一步`（末步为「进入 GhostRun」）。

规则：

- **下一步永远可用**：没达成也允许继续，但会把该步记入「已跳过」，完成页不伪装成功；
- 状态检查复用 `EnvironmentChecker`（与首页自检同一口径），另补通知权限 / `ACTIVITY_RECOGNITION` / `WRITE_SECURE_SETTINGS`；
- 从系统设置或权限弹窗返回时自动重新检测（`LifecycleEventEffect(ON_RESUME)`），不需要手动刷新；
- WRITE_SECURE_SETTINGS 提供「复制 adb 命令」与「用 Root 授权」两条路，命令用等宽字体展示。

### 42.3 与 #26 / #29 的关系

- **#26（残留清理）**：引导只做「告知」（第 9 步），不重复实现清理；文案与 `LocationLeakGuard` 的实际判定一致（服务存活则不清、已退出才清）。
- **#29/#41（作用域预设 + 自定义）**：`OobeChecks.lsposedCheck()` 已改用 `ScopeTargets.effective(store)`，与首页自检、设置页「注入作用域」同一口径；OOBE 的 LSPOSED 步骤内嵌选择器，申请时提交的是当前生效集合而不是写死的云职体育。

### 42.4 代码位置（#24 重构后的接入点）

- 步骤模型与文案（唯一真源）：`ui/oobe/OobeModel.kt`
- 实时检查：`ui/oobe/OobeChecks.kt`
- 流程宿主（状态机 / 权限请求 / root / 作用域 / 剪贴板）：`ui/oobe/OobeScreen.kt`
- 两套 UI：`ui/oobe/MiuixOobeContent.kt` / `ui/oobe/M3eOobeContent.kt`
- 首启判定：`MainViewModel` 初始化时 `showOobe = !settings.oobeCompleted`，`MainUiState.showOobe` 驱动；
- 整屏切换：`ui/GhostRunRoot.kt` 在 `GhostRunTheme` 内用 `if (state.showOobe)` 替换主壳；
- 设置重入：`SettingsActions.onOpenOobe`（两套设置页共用），Miuix / M3e 设置主页各一行「首次启动引导」。

### 42.5 硬规则

- **引导页是独立整屏**，不进主壳 `NavDisplay` / `AnimatedContent`，所以不触发 §28 的跨页 alpha 限制；
- 两套主题只允许在 content 层分叉，**步骤顺序、文案、检查口径必须在 `OobeModel` / `OobeChecks` 里保持唯一**，禁止在 UI 文件里各写一份；
- 新增步骤只改 `OobeSteps.all`，进度条与完成页汇总会自动跟着变。

---

## 43. 路线编辑按钮规范化、撤销提示状态机与关于页流动背景（2026-12-07 第十五轮）

用户实机截图指出四条：①编辑页按钮不像 Miuix；②关于页没有 HyperOS 3/4 的流动背景；③撤销后「可撤销」提示还留在屏幕上；④预览点数 11sp 太小、很难发现。

### 43.1 按钮回到 Miuix 官方规格

Miuix `ButtonDefaults` 的实测值（`miuix-ui-android-0.9.5-rc05` 字节码）：`minWidth = 58dp`、`minHeight = 40dp`、`cornerRadius = 16dp`、`insideMargin = 水平 16dp、垂直 13dp`。`GlassDialogButtonDefaults` 则是 `minHeight = 50dp`、`cornerRadius = 16dp`、`insideMargin = 水平 24dp`。此前编辑页把 `TextButton` 压到 34dp 高、`insideMargin = 0`，`MapLayerTogglePill` 改成 20dp 圆角 / 34dp 高 / 10dp 内边距，底部还同时挂了 3 个 primary 实心块（已闭环 / 平滑 / 应用），既不符合尺寸规范，也没有主次层级。

- **路线处理四项**改成 `Button` 分段选择：未选透明底、选中 `secondaryContainer` 软底（与 `CleanMiuixTabRow` 的选中态同色），仍支持再点一次取消；「应用」是全页唯一的 `buttonColorsPrimary()` 实心主操作。
- **闭环 / 已闭环、示例**回到 `Button` / `TextButton` 官方默认尺寸；撤销 / 清空继续用 `IconButton` 与 Miuix Symbol 图标。
- **保存按钮与地图上的 `MiuixOs4Button`** 统一走官方 `GlassDialogButtonDefaults`：50dp 高、水平 24dp 内边距、16dp 圆角；不再手写 40dp / 13dp。
- **`MapLayerTogglePill`** 改为 40dp 高、16dp 圆角、水平 16dp 内边距；不再 20dp 圆角 / 34dp 高 / 10dp 内边距。

### 43.2 撤销提示改成随状态实时计算

- 提示文案里不再写死「可撤销」；渲染时按 `undoStack.isNotEmpty()` 追加，栈空即自动消失。
- 撤销后文案改为「已撤销一步」；清空 / 应用 / 闭环 / 示例 / 保存 / 搜索各自写准确结果。
- 清空与撤销都会把处理预览的选择复位（`pendingProcess = -1`），避免清空后还挂着上一轮的「平滑 65 → 257 点」。
- 地图加点不再保留上一条提示，避免「已撤销一步」一直留在屏幕上。

### 43.3 预览点数放大

预览从 11sp 提到 14sp，数字用 15sp 主色 SemiBold，并和「应用」放在同一行左侧；这是点「应用」前唯一需要看的结果。

### 43.4 关于页 HyperOS 流动背景

- `AboutScreen` 顶部新增 `HyperOsAboutFlowHero`：28dp 圆角卡，Canvas 画 4 个径向渐变光团（主题色 + 青 / 紫 / 粉），`rememberInfiniteTransition` 18s 线性相位驱动位置与半径缓慢流动；底部用 `surface` 渐变收口，和下方 GlassCard 衔接。
- 88dp 白底圆角 App 图标 + 35sp 应用名 + 版本号叠在流动层上；图标块补 12dp 阴影与 1dp 描边。
- 明暗两套底色：浅色走「白 + 低透明度光团」，深色走「深蓝黑 + 高透明度光团」，文字颜色跟随 `MiuixTheme`。

## 44. 权限「可选」分层、路线卡二级动作与模拟启动弹窗（2026-12-07 第十六轮）

实机反馈三条：①首页「省电策略 · 手动确认」橙点像是在逼用户授权；②路径卡的「重命名 / 删除」还是大块实心按钮，不像 Miuix；③路线模拟里点「开始模拟」没反应，拖动速度条后才补弹确认窗。

### 44.1 手动确认类系统开关改为「可选」

- `EnvCheck` 新增 `optional` 字段；HyperOS 省电策略 `optional = true`。首页自检列表过滤掉可选项，整体结论（已就绪 / 待完善）也不再看它们，避免一个永远只能「手动确认」的系统开关把首页拖黄。
- Miuix 与 MD3E 两套首页同步过滤；权限引导的 HyperOS 组标题改成「（可选，不强制授权）」，`GuideCard` / `M3eGuideRow` 增加 `optional`：状态点改中性灰 + 「可选 ·」前缀，动作按钮降为 Normal（非主色）。
- OOBE 的「前台服务与通知」`required = false`：通知未授予只记 WARN「未授予（可选）」，不再当错误。
- `REQUIRED_PERMISSIONS`（MainActivity）与 `ESSENTIAL_PERMISSIONS`（MainViewModel）只保留定位两项；通知、身体活动各自在 OOBE / 联动模式首次启动时单独申请，`permissionGranted` 也只由定位决定。

### 44.2 路线卡：重命名 / 删除改为 Miuix 图标按钮

- 展开后四个动作放同一条水平线：左侧「编辑 / 模拟」继续用实心玻璃按钮（按权重占满左侧空间，主操作不变），右侧用 Miuix `IconButton` + Symbol 图标：重命名 `Symbol.Rename`（主色）、删除 `Symbol.Delete`（错误色），22dp 图标 + 40dp 触控区，不再占一整行、也不和主按钮抢视觉。

### 44.3 「开始模拟」点击无响应

- 根因在状态观察链：`precheckReport` 只在 `lastReport.value?.let {}` 内部被读，而 `lastReport` 为 null 时该块根本不执行；`SideEffect` 里的读取不构成组合期 observer。点击写入 `precheckReport` 后没有任何作用域被失效，所以不会重组 —— 直到拖动速度条带来无关重组，才把 `SideEffect` 跑起来补弹窗。
- 修复：组合期直接以 `precheckReport?.let` 作为门控（写入即失效、当帧重组）；`precheckVisible` 单独控制 `show`，`onDismissFinished` 清空 `report`，保留 GlassDialog 完整的进出场动画。

## 45. LSPosed API 102 模块热重载（2026-12-07 第十七轮）

目标：模块 APK 更新后不再要求用户重启目标应用（云职体育），由支持 libxposed API 102 的框架（LSPosed 2.x）在目标进程内换入新一代模块代码。

### 45.1 触发面

- `META-INF/xposed/module.prop` 的 `minApiVersion` 提到 102（`setId` / 热重载回调都是 API 102 起），并增加 `autoHotReload=true`：安装更新后框架自动请求热重载；是否放行仍由旧代码的 `onHotReloading()` 决定。
- 权限引导 → 增强能力 → 「模块热重载」：`XposedService.getRunningTargets()` 取已注入进程，逐个 `hotReloadModule()`；Toast 汇总成功 / 失败 / 不支持 / 进程已退出。Miuix、MD3E、COUI 三套皮肤同一入口、同一文案。
- 手动入口只负责「请求重载」，不负责配置下发；配置仍走 StepProvider / Settings.Global 实时读取。

### 45.2 模块侧（目标进程）

- 所有 hook 使用稳定 id（方法名 + 参数类型），新代以同 id 注册时由框架原子替换旧 hook。
- `onHotReloading`（旧代码）：先把被代理的 `SensorManager` 注册还原成原始监听器（unregister 代理 → 用原采样参数 register 原始 listener），停掉 `SensorHub` 工作线程并 join，清空代理与注册表；再把运行状态 + 注册描述打包成 classloader-neutral 的 `ArrayList`（框架/应用对象 + 基本类型），交给 `setSavedInstanceState()`，返回 `true`。
- `onHotReloaded`（新代码）：显式 `unhook()` 旧 hook 列表 → 按保存的包名重装 Sensor / WiFi / Health Connect hooks → 恢复运行状态 → 用新代 `GhostRunSensorProxy` 重新注册到原 `SensorManager`（先移除还原的原始监听器，避免双份回调）→ 按需重启工作线程。
- 这样旧代对象不会残留在系统/应用类里（代理已移除、线程已停止），新代继续接管已经注册过的传感器监听。

### 45.3 边界

- libxposed 只允许「恰好一个 Java 入口类」的模块热重载；GhostRun 只有 `GhostRunModule` 一个入口，满足条件。
- 框架 API < 102 时服务回调 `UNSUPPORTED`，UI 明确提示；不做降级为「重启目标应用」的自动操作。
- 目标进程在重载期间死亡时回调 `PROCESS_DIED`，只计入失败汇总，不自动重试。

## 46. 底部操作条材质与处理按钮去透明（2026-12-07 第十八轮，晚间修订）

实机截图反馈：路线编辑页压在地图上的底部面板「太虚」，点名的部位是面板里的按钮——四个处理项里未选按钮是透明底，地图直接透上来；「应用」在未选处理项时是 disabled primary 的浅色块，叠在半透明玻璃上几乎看不出形状。

### 46.1 底部操作面板：最终保留玻璃 + 实心按钮

- 曾新增 `MiuixOs4.kt` 的 `MiuixMapPanel`（Miuix `Card`、`surface` 不透明底、16dp 圆角），但实机反馈它在地图上像一块「死白方块」，最终回退到 `MiuixGlassPanel`；该函数已无调用并删除。
- 最终规则：**操作条允许使用玻璃面板**，但按钮本身必须是不透明或 tonal 实底，且与地图有足够对比度；禁止整排透明按钮直接压在玻璃上。
- 三个地图页的底部操作条统一保持 `MiuixGlassPanel` + 实心/tonal 按钮；顶栏信息浮层同样用玻璃。

### 46.2 处理按钮不再用透明底

- 未选：`ButtonDefaults.buttonColors()`（`secondaryVariant` 实底 + `onSecondaryVariant` 文字），尺寸仍是 ButtonDefaults 的 58/40/16/13。
- 选中：`secondaryContainer` 底 + `onBackground` 文字 + `SemiBold`，与 `TabRow` 选中态同色同字色。
- 「应用」仍是全页唯一的 `buttonColorsPrimary()` 实心主操作；未选处理项时按 Miuix 标准走 disabled primary。
- 闭环 / 示例 / 撤销 / 清空保持不变（Button 默认色、TextButton、IconButton），因为它们在实心 Card 上本来就可读。

### 46.3 顺带

- `MainScreen.kt` 的 `categoryRowModifier` 是普通 `(Int) -> Modifier` 回调，里面直接读 `MiuixTheme.colorScheme` 会触发 composable 调用错误；改为在组合期先取 `categoryContainerColor` 再传入。

## 47. 顶栏按钮尺寸/字体、全局 OS4 渐变模糊、关于页与转场统一（2026-12-07 第十九轮）

实机反馈五条：①右上角「标准图」字体显示不正常；②右上角按钮太小、和其它按钮不一样；③关于页要按 Miuix 标准版式；④所有界面下滑后顶部没有 OS4 渐变模糊；⑤所有界面都要无缝衔接过渡动画。逐条对应如下。

### 47.1 地图页顶栏：胶囊控件统一成 `MiuixOs4Pill`

- 新增 `MiuixOs4.kt` 的 `MiuixOs4Pill`：40dp 高、最小宽度（`minWidth`）、`surfaceContainer`/主题色实底、1dp 描边，内容 = 18dp 图标 + 14sp/20sp 单行文字（`softWrap = false`、`overflow = Clip`，不再出现省略号把汉字裁掉半截）；圆角 16dp、无阴影。
- 根因：`MapLayerTogglePill` 之前是 Miuix `Button` + `height(44dp)` + `insideMargin(vertical = 0)`，三个字被挤成两个半；同行的「保存」走 `GlassDialogButton` 没有最小宽度，两个字被裁。两者都换成 `MiuixOs4Pill`。
- `FollowLocationPill` 同步换成 `MiuixOs4Pill`（96dp 最小宽度），与返回键、底图胶囊同高同圆角（16dp），选中态用 `primary 14%` 底 + `primary` 文字。
- 模拟页顶栏由「单行：返回 + 标题 + 两个胶囊」改成「两行：返回 + 标题 / 空白 + 底图 + 跟随」，录制页原本就是两行，三个地图页现在结构一致。

### 47.2 全局 OS4 顶部渐变模糊：`MiuixOs4TopBlurBand`

- 新增 `MiuixOs4TopBlurBand(backdrop, height = 顶栏高度 + 26dp)`：`Modifier.progressiveTextureBlur(backdrop, RectangleShape, ProgressiveBlur.Top.copy(startFraction = 0.52f, curve = 0.62f), blurRadius = 26f)` + surface 四段渐隐遮罩，就是 HyperOS 4 / Miuix 的 progressive blur 带。
- 与库内 `GlassTopAppBar(progressiveBlur = true)` 的区别：库内带子只在「内容已滚动 AND 大标题折叠进度 > 0」时出现，列表页滚动状态来自外部 `ScrollState`、`expandable = false` 的二级页更是判不到；实机表现为「滑了但顶部还是平的」。自定义带子不依赖滚动判定，内容一钻进带子就被糊住。
- `MiuixTabPage` 与 `MiuixAboutScreen` 都把 `progressiveBlur` 关掉，避免两层带子叠加发灰；`backdrop` 仍传给 `GlassIconButton`。
- 地图页（原生 `AMapTrackView`）Compose 采样不到，继续用 `MiuixMapTopScrim` 的同色渐变压暗，视觉与列表页一致。

### 47.3 关于页按 Miuix Gallery 版式重做

- Hero：88dp 白底圆角图标（22dp 圆角、58dp 主题色跑步图标）+ 38sp/44sp 粗体应用名 + 16sp 版本号，上下各留 44dp / 40dp 呼吸区，卡片从屏幕中段才开始。
- 两张 `GlassCard`（20dp 圆角、`surface 74%` 半透明，渐变背景透得出来），每张两行 `BasicComponent`：标题 17sp 半粗、右侧 15sp 次要色值 + 20dp chevron，按压水波由库提供。
- 原 `ArrowPreference` + 两行副标题的 preference 版式、`AboutEndText` 一并删除。

### 47.4 转场：所有二级页统一 Expansion

- `entry<MiuixRoute.RouteRecord>` 从默认 `ghostRunSlide` 改成 `expansionTransition`，录制页与编辑/模拟/权限/关于/设置子页一致。
- 路径列表「模拟」按钮补 `navTransitionSource(MiuixRoute.Simulate, corners 16dp, sourceKey = "routeSimulate")`，点按钮进模拟页时从按钮胶囊扩展开场。
- 一级 tab 切换沿用 NavDisplay 容器上的 fade-through（220ms alpha 0.35→1、260ms scale 0.97→1），`replace` 没有转场，这是唯一入口。**（已废弃，见 §50：整页 alpha 会让切 tab 时闪一层灰白）**

## 48. 渐变压字、编辑按钮转场源、模拟页胶囊（2026-12-07 第二十轮）

实机又反馈三条：①权限引导页顶部渐变把说明文字糊住了；②路径页「编辑」按钮的无缝动画不像「模拟」那样从按钮扩展开场，要重构；③模拟页右上角两个胶囊仍有问题。逐条如下。

### 48.1 渐变带不再压字：高度 = 栏高 + `clipToBounds`

- 根因一：上一轮把带子做成 `barHeight + 26.dp`，而页面正文的 `topPadding` 只有 `barHeight`（+12dp 内边距）。带子比栏高 26dp，等于直接压在第一段正文上。
- 根因二：`progressiveTextureBlur` 走 `drawBackdrop`，为了让 `blurRadius` 边缘不失真会把采样层向外扩一圈（`padding ≈ blurRadius`），模糊结果本身会溢出节点边界；带子高度对的时候它仍会往下漏 ~10~26dp。
- 修法：`MiuixTabPage` / `MiuixAboutScreen` 的带子高度改成严格等于 `barHeight`；`MiuixOs4TopBlurBand` 里在 `progressiveTextureBlur` **之前**加 `Modifier.clipToBounds()`，把溢出的模糊裁回带子矩形。
- 结果：静止时带子只覆盖顶栏自身区域（下面是纯背景，看不见任何东西）；页面上滑时内容钻进带子才被糊住，仍是 OS4 的 progressive blur 观感，但首屏正文永远清晰。

### 48.2 「编辑」按钮的无缝动画：源必须挂在按钮上

- 根因：`navTransitionSource` 的规则是「同一路由有多个源时，被按下的那个源获胜」，但整张路线卡上挂了 `MiuixRoute.RouteEditor` 的源，覆盖了按钮的触控区——按下「编辑」时被标记为按下的是**整张卡**，于是编辑页从整张卡扩开，和「模拟」（源只挂在按钮上）不一致。
- 修法：卡片不再挂任何转场源（卡片只负责切换当前路线，不导航）；`MiuixRouteListScreen` 新增 `editButtonModifier` 参数，挂到「编辑」按钮上，`MainScreen` 传入 `navTransitionSource(MiuixRoute.RouteEditor, containerColor = surfaceContainer, corners 16dp, sourceKey = "routeEdit")`。
- 「编辑 / 模拟」两个按钮现在都是 `weight(1f)` 等宽、50dp 高、16dp 圆角，从各自的胶囊扩展开场，动画起点与按压位置一致。

### 48.3 模拟页胶囊：不透明 toned 底、去阴影、左对齐

- 半透明底是真凶：选中态原来是 `primary.copy(alpha = 0.14f)`，半透明填充会把 `Card`（`squircleSurface`）底下的阴影透出来，浅色玻璃面板上就变成一块发灰的脏色，「跟随」实机看起来又暗又糊。
- 改成 `lerp(surfaceContainerHigh, primary, 0.20f)` 的**不透明**调和色 + `primary` 文字；未选中仍是 `surfaceContainerHigh` + `onSurface`。
- 去掉胶囊的 `shadow`：40dp 高的小胶囊，阴影扩散区和相邻胶囊叠在一起，看起来像两个按钮互相压住。
- 尺寸：`minWidth` 96 → 104dp，左右内边距 14 → 16dp，图标 18dp + 间距 6dp + 三个 14sp 汉字 ≈ 98dp，留 6dp 余量，不再贴边。
- 布局：模拟页第二行最终采用「weight 占位 + 右对齐」，与路线编辑页「搜索框占满 + 胶囊收在右端」一致；胶囊不再挤在标题下方，也不再贴左。编辑页底图胶囊去掉 `height(40.dp)` 的覆盖，和返回键、跟随胶囊同为 40dp。

---

## 49. LSPosed 作用域选择 UI（#29 / #41，2026-12-07 第十五轮）

### 49.1 入口与层级

- **设置页**新增第 7 个分类「注入作用域」（stage = 7），排在「反检测（WiFi）」和「外观」之间；Miuix 与 MD3E/COUI 两套设置主页都有这一行，子页复用同一套返回栈（§30）。
- **OOBE 第 3 步（LSPOSED）** 的状态卡下面直接嵌同一个选择器；用户勾完目标就能在本页点「申请作用域」，不用再跳设置页。
- 页面标题：Miuix `miuixSettingsStageTitle(7) = "注入作用域"`；MD3E `M3eSubPage(title = "注入作用域")`。

### 49.2 内容结构（两套主题一致）

1. **预设目标**：`GhostRunModule.PRESET_TARGETS` 的 5 个预设逐个开关，标题用中文名、副标题显示包名。列表由 `ScopePresets` 从后端常量自动生成，后端加预设不需要改 UI。
2. **自定义包名**：手动输入 + 「添加」；已添加项右侧有删除按钮。格式校验走 `ScopeTargets.isValidPackageName()`（每段字母开头、段长 ≤63、总长 ≤255），重复包名直接拒绝。
3. **实际作用域**：读 `XposedManager.activeScopeList`，显示 LSPosed 当前 scope 数量与包名；「覆盖情况」标注已覆盖 / 未覆盖的目标。
4. **申请作用域**：按钮把「预设勾选 ∪ 自定义」整体交给 `XposedManager.requestScope()`，失败/未连接给出原因；服务未连接时按钮置灰，并提示先在 LSPosed 里启用模块。

### 49.3 默认值与空集语义（关键决策）

- **首次未配置时显示预设全选**。这与后端回退语义一致（`scopeConfigured=false` → 预设全部生效）；如果 UI 显示全不选，会和实际注入行为不符，是把用户当傻子。
- 用户第一次勾选/取消/添加时写 `SettingsStore.scopeConfigured=true`；此后**空集就是「一个都不注入」**，不再回退预设。
- 用户取消全部目标时，OOBE / 首页自检显示「未选择目标」，不会假报「已生效」。

### 49.4 已安装检测的现实边界

`pm.getPackageInfo(pkg, 0)` 在 Android 11+ 受包可见性过滤：没有在 `<queries>` 里声明的包会查不到。当前 manifest 只声明了 5 个预设，所以自定义包名的检测结果**只能作为参考**，文案写成「未检测到安装（可能未安装，或受包可见性限制）」，不阻断添加、也不谎报「未安装」。若以后要枚举全量应用，再单独评估 `QUERY_ALL_PACKAGES`（issue #41 已注明不在本轮引入）。

### 49.5 代码位置

- 共享状态/校验/申请：`ui/scope/ScopeContract.kt`（`rememberScopeEditorState()` / `ScopePresets` / `scopePackageError()`）
- Miuix 渲染：`ui/scope/MiuixScopeSelector.kt`
- MD3E / COUI 渲染：`ui/scope/M3eScopeSelector.kt`
- 设置入口：`ui/miuix/MiuixSettingsScreen.kt` / `ui/m3e/M3eSettingsScreen.kt`（stage 7）
- OOBE 嵌入：`ui/oobe/MiuixOobeContent.kt` / `ui/oobe/M3eOobeContent.kt`（仅 `OobeStepId.LSPOSED`）
- 自检口径：`home/EnvironmentChecker.scopeCheck()` 与 `ui/oobe/OobeChecks.lsposedCheck()` 都改用 `ScopeTargets.effective(store)`

### 49.6 硬规则

- 作用域读写只经过 `SettingsStore` + `ScopeTargets.effective()`，两套 UI 不各算一份；新增预设只改 `GhostRunModule.PRESET_TARGETS`（中文名可在 `ScopeContract` 的 `PRESET_LABELS` 补）。
- 「从未配置」与「配置为空」必须分开（`scopeConfigured`），任何只看集合是否为空的实现都会把「取消全选」变成「全选」。
- `StepProvider` 的 `get_scope_targets` 返回空 `targets` 列表是合法结果；模块只在拿不到 `targets` 键时才回退编译期预设。

---

## 50. 一级 tab 切换：去掉整页 alpha，改用 Miuix 官方 pager 动效（2026-12-07 第二十一轮）

实机录屏反馈：Miuix 主题下切底栏 tab 会「闪一下」。把 720×1600@30fps 的录屏逐帧导出后可见：点「设置」之后约 200ms 内，屏幕上一直是新页面，但所有文字、图标、卡片都只有约 35% 不透明度，像蒙了一层灰白，再慢慢恢复正常；点回「首页」同样。不是掉帧，是整页真的被调了 alpha。

### 50.1 根因

- `MainScreen` 在 `NavDisplay` 的 modifier 上挂了 `graphicsLayer { alpha = tabFade.value; scaleX/scaleY = tabScale.value }`。`selectTopTab()` 走 `nav.replace()` 时把 `tabFade` snap 到 0.35 再 animate 回 1（220ms），`tabScale` 从 0.97 回 1（260ms）。
- `NavDisplay` 下面是 `Box.background(surface)`，整层 alpha = 0.35 等于把整页按 35% 叠在页面底色上：文字、卡片、深色状态卡全部褪成灰白，看起来就是闪一下。这条也违反 §28「全屏页之间禁止跨页 alpha」——只是这次 alpha 加在容器上而不是转场里，绕过了原来的检查。
- 动机是 `replace` 不改变 `backStack.lastIndex`、库里 `animateTopTo` 不会重启，tab 切换本来没有转场；用整页 alpha 去「补动效」方向错了。

### 50.2 修法

1. **删掉整页 alpha / scale 假转场**：`tabFade`、`tabScale`、`tabSwitchTick` 与 `NavDisplay` 上的 `graphicsLayer` 全部移除。删掉之后是瞬切，实机反馈「不闪了，但动画也没了」——瞬切太生硬，所以继续做第 4 条。
2. **顶栏状态和 `ScrollState` 一起活过 `replace`**：`MiuixScrollBehavior` / `TopAppBarState` 原本是 `MiuixTabPage` 内部 `remember` 的，切走即丢；而三个 `ScrollState` 是提升在 `MainScreen` 的。切回一个已经滚过的 tab，第一帧是「大标题完全展开 + 正文已经滚上去」，下一帧才塌下去——这是另一次跳动。现在 `MainScreen` 给三个 tab 各建一份 `MiuixScrollBehavior(rememberTopAppBarState())`，通过 `MiuixTabPage` 的新参数 `scrollBehavior` 传入；二级页不传，仍是页面自己 new 一份。
3. **顶栏高度也跟着 tab 记**：`barHeight` 是 `onSizeChanged` 量出来的，新页面第一帧是 0，正文会先画到屏幕顶端（压在栏底/大标题上），下一帧才落到栏下。三个 tab 各记一份 `MutableIntState`（`barHeightState` 参数），首帧用的就是该 tab 上次量到的高度。
4. **切页动效改用 Miuix 官方的 pager 方案**（用户要求「用 miuix 自带的」）：三个 tab 不再各占一个 NavDisplay 条目，合成一个 `MiuixRoute.Tabs`；条目内是 `HorizontalPager` + `PagerState.springAnimateToPage(page)`（`top.yukonga.miuix.kmp.utils`，miuix 文档里「点击 tab / 导航项」的标准动效），`userScrollEnabled = false`（只由 tab 点击驱动，不抢内容的横向手势）。三页并排、各自不透明底，位移归 pager，全程没有 alpha。为什么不能直接用 `NavTransitions.MiuixDefault`：NavDisplay 的转场挂在 `backStack.lastIndex` 上，切 tab 既不 push 也不 pop（`replace` 不改 index），预设转场根本不会触发；要触发就得让 tab 进栈累积，会破坏「非首页 tab 返回回首页」的语义。

### 50.3 代码位置

- `app/src/main/kotlin/com/ghostrun/app/ui/miuix/MainScreen.kt`：删除 `tabFade / tabScale / tabSwitchTick` 与 `NavDisplay` 的 `graphicsLayer`；新增 `home/route/settingsScrollBehavior`、`home/route/settingsBarHeightPx`；`MiuixTabPage` 增加 `scrollBehavior` / `barHeightState` 两个可选参数（默认 null = 原行为，二级页不受影响）。
- 同上文件：`MiuixRoute.TopTab` 换成 `MiuixRoute.Tabs`（单个条目），`selectedTopTab` 提升成独立 state（不再进 backStack）；`RouteHost` 的 `MiuixRoute.Tabs` 分支里是 `rememberPagerState` + `HorizontalPager`，`LaunchedEffect(selectedTopTab)` 调 `springAnimateToPage`。

### 50.4 硬规则

- 一级 tab 之间不做任何整页 alpha / 缩放；要加切页动效只能作用在「非背景的内容层」，且不能出现半透明页面叠半透明页面。
- 页面内部 `remember` 的滚动 / 顶栏状态，只要对应的 `ScrollState` 已经提升到主壳，就必须一起提升。
- 一级 tab 的切页动效只走 pager：`selectedTopTab` 是唯一真源，pager 的 `currentPage` 由它驱动；不要再给 tab 外层补 `AnimatedContent` / `animateFloat` 的位移（会和 pager 自己的 spring 打架，出现双重位移）。
- 三个 tab 必须常驻在同一个 pager 里才算「切页」；只要它们还是 NavDisplay 的三个条目，`replace` 就不会有转场，只能瞬切或加 alpha（后者就是 §28 禁止的闪白）。

---

## 51. 隐身：最近任务不显示本应用（2026-12-07 第二十二轮）

设置页新增「隐身」分类（stage 8），里面只有一个开关：**最近任务不显示**。

### 51.1 语义与边界

- 只做「最近任务（多任务 / 最近应用）里不留本应用的卡片」，也就是应用在后台不可见；不做 `FLAG_SECURE`（截图/缩略图照常），也不做「切后台即 finish」。
- 默认关闭，关掉立即恢复默认行为（下一次进最近任务就能看到卡片，不需要重启）。
- 通知栏、前台服务（模拟定位 / 录制）、计步与注入都不受影响。通知栏要藏只能在系统通知设置里手动关「前台服务通知」，App 内做不到，说明文案里已写明。

### 51.2 实现

- 落盘：`SettingsStore.hideInRecents`（key `hide_in_recents`，默认 `false`）→ `MainUiState.hideInRecents` → `SettingsState.hideInRecents`；动作走 `MainUiActions.onHideInRecentsChange` → `MainViewModel` 落盘。
- 应用：`MainActivity.applyRecentsVisibility()` 在 `ActivityManager.getAppTasks()` 里按 `taskId` 找到自己的任务，调 `AppTask.setExcludeFromRecents(bool)`。`onCreate` 先同步应用一次（避免第一帧在最近任务里露出），Compose 里 `LaunchedEffect(state.hideInRecents)` 负责开关即时生效，`onResume` 再兜一次（个别 ROM 进程重启后会丢任务级标记）。
- **不能用 `Activity#setExcludeFromRecents`**：android-37 的 `android.jar` 里它是 @hide，编译直接 `Unresolved reference`；`ActivityManager.AppTask#setExcludeFromRecents` 才是公开 API（API 21+）。
- `getAppTasks()` 的顺序不保证，必须按 `taskInfo?.taskId == taskId` 精确匹配；取第一个会误伤本应用的其他任务。

### 51.3 代码位置

- `app/src/main/kotlin/com/ghostrun/app/data/SettingsStore.kt`：`hideInRecents` + `KEY_HIDE_IN_RECENTS`。
- `app/src/main/kotlin/com/ghostrun/app/MainActivity.kt`：`applyRecentsVisibility()`、`onCreate` 与 `LaunchedEffect` 两处调用。
- `app/src/main/kotlin/com/ghostrun/app/ui/settings/SettingsContract.kt`、`MainUiState.kt`、`MainViewModel.kt`、`ui/GhostRunRoot.kt`：字段与动作透传。
- 三套 UI：`ui/miuix/MiuixSettingsScreen.kt`（stage 8 + `StealthSection`）、`ui/coui/CouiSettingsScreen.kt`（`COUI_SETTINGS_STAGE_STEALTH = 8` + `CouiStealthSection`）、`ui/m3e/M3eSettingsScreen.kt`（stage 8 + `M3eStealthSection`）。

### 51.4 硬规则

- 隐身只作用于 Activity 任务：不要为了「更彻底」去 `finishAndRemoveTask()` 或改 `MockLocationService` 的 `stopWithTask`，那会把模拟定位的常驻行为一起改坏。
- 开关必须能开能关并即时生效：只写清单 `android:excludeFromRecents="true"` 做不到可切换，不要走静态清单。
- 新增分类 stage 时三套 UI 的编号保持一致（Miuix / COUI / M3E 都是 8）；Miuix 还要同步 `miuixSettingsStageTitle` 与 `MiuixRoute.SettingsPage.rank`，漏了标题会退化成「设置」。
- 三套 UI 的开关文案要求一致：都说清「只在最近任务里消失，通知栏/模拟不受影响」。


---

## 52. 注入作用域转场补源 + 权限面审计（2026-12-07 第二十三轮）

### 52.1 「注入作用域」为什么是硬切

- 根因：`SettingsHome` 里「注入作用域」这行 `SettingsCategoryRow` 漏了 `modifier = categoryRowModifier(7)`，其余分类行（1/2/3/4/8/5）都挂了。没有 `navTransitionSource(MiuixRoute.SettingsPage(7), …)`，这一行就没有 Expansion 源，点进去只能是默认硬切。
- 修法：补回 `modifier = categoryRowModifier(7)`。`MainScreen.kt` 的 `categoryRowModifier` 已按 stage 生成源与圆角（stage 1 上圆角、stage 5 下圆角、其余 0），stage 7 位于卡片中部，圆角 0 正确。
- 硬规则：`SettingsHome` 里每一行分类只要 `onOpenCategory(n)`，就必须同时挂 `categoryRowModifier(n)`；`About` 行对应 `aboutRowModifier`。新增分类行漏挂 = 该行硬切，且不会有任何编译报错。

### 52.2 权限面审计：那页里哪些是本应用声明的

实机（HyperOS 4）权限页列出的 短信 / 发送彩信 / 读取剪贴板 / 写入剪贴板 / 获取设备动作与方向 / 获取应用列表 / 媒体音量控制 / 桌面快捷方式 / 锁屏显示 / 后台弹出界面 / 动态壁纸服务 / 链式启动管理，**没有一条是本应用声明的权限**。

- `aapt2 dump permissions` 对 `app-arm64-v8a-release.apk` 与 debug 包结果完全一致：共 **13 条** + AndroidX 自动合并的 `com.ghostrun.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`。全历史 `git log -S"SEND_SMS"` / `-S"READ_SMS"` 零命中。
- 上述条目是 HyperOS 的 **AppOps / 系统级开关**：页面对所有应用都显示，状态是系统默认值（蓝勾＝默认允许、红叉＝默认禁止），与 App 是否声明无关。清单里既没有对应 `uses-permission`，也没有可删的目标。
- 其中「获取设备动作与方向」「媒体音量控制」这类会被点亮，是因为高德 SDK 读传感器、部分路径碰媒体音量——属于依赖行为，除非换掉依赖，否则删不掉。

### 52.3 13 条权限与用途

| 权限 | 用途 |
| --- | --- |
| INTERNET | 高德瓦片、地点搜索 |
| ACCESS_NETWORK_STATE | 高德 SDK 网络状态 |
| ACCESS_WIFI_STATE | 反检测（WiFi）读 `wm.isWifiEnabled`（`util/WifiRootController.kt`） |
| ACCESS_FINE_LOCATION / ACCESS_COARSE_LOCATION | 模拟定位（核心） |
| ACTIVITY_RECOGNITION | LINKED 模式计步（`location/SensorCadenceTracker.kt`，只注册 TYPE_STEP_DETECTOR / TYPE_STEP_COUNTER） |
| FOREGROUND_SERVICE / FOREGROUND_SERVICE_LOCATION | 模拟定位 / 录制常驻前台服务 |
| POST_NOTIFICATIONS | 前台服务通知 |
| POST_PROMOTED_NOTIFICATIONS | Android 16 实况通知（`service/LiveUpdate.kt`） |
| WAKE_LOCK | `MockLocationService` / `RouteRecordingService` 的 PARTIAL_WAKE_LOCK |
| ACCESS_MOCK_LOCATION | 开发者选项里授权模拟位置 |
| WRITE_SECURE_SETTINGS | 跨进程状态串（`Settings.Global`），供 LSPosed 模块兜底读取 |

### 52.4 硬规则

- 不要用 `tools:node="remove"` 去「删」根本不存在的权限：清单合并器会为每一条刷 `no other declaration present` warning，lint 还会报 `PermissionImpliesUnsupportedChromeOsHardware`（本轮试过，7 个 error 直接打断 `check`）。
- 权限页要「变干净」只能靠不声明 + 不调用；需要某个能力（剪贴板一键复制、传感器、媒体音量）就得接受对应条目出现。新增权限必须同步本节的表。

## 53. Miuix OOBE 改为 HyperOS 风格（2026-12-07）

### 53.1 现状与结论

Miuix 官方仓库没有独立的 OOBE / Onboarding 页面或组件：`example` 模块只有 `MainPage` / `SettingsPage` / `AboutPage` / `ComponentPage` / `GlassPage` 等通用组件页，检索 `Oobe|OOBE|Onboarding|Welcome|FirstRun|Intro` 无页面级命中。因此不能照搬官方模板，只能在官方组件上自建。

### 53.2 新结构（参考 HyperCeiler 内置原生 OOBE）

HyperCeiler 2.11.171 的 APK 内含 HyperOS 原生 `fan.provision` OOBE。拆包规格：启动页 90dp 图标 + 320x45 字标 + 70dp 圆形下一步 + 全屏奶油白→粉→长春花蓝渐变；详情页 56dp 顶栏（40dp 返回）、70dp 预览图、32sp 居中标题、14sp 副标题、50dp 主按钮（最大 336dp）；完成页 90dp 图标 + 字标 + 24sp 状态 + 50dp 按钮；原生 OOBE 无进度条。

`app/src/main/kotlin/com/ghostrun/app/ui/oobe/MiuixOobeContent.kt` 不再把 10 个步骤逐页换皮，而是按原版 5 页流程重排：

- 启动页：固定奶油白→粉→长春花蓝渐变、104dp 品牌图标、32sp `GhostRun` 字标、70dp 黑色 60% 圆（白色 31×22 箭头）；没有顶栏、进度条、说明段落和要点列表。
- 权限设置：56dp 顶栏（40dp 返回）、70dp 预览图、32sp `title1` 居中标题、14sp `body2` 副标题；权限项合并为两组 56dp 列表行，行右侧只放状态图标，整行轻触触发对应授权动作；底部 50dp 主按钮（最大 336dp）+ 40dp「跳过」。
- 注入作用域：同一套详情模板 + `MiuixScopeSelector`；作用域申请仍走官方组件，底部「下一步」。
- 协议与声明：同一套详情模板 + 说明卡 + 40dp 复选框；未勾选时「下一步」禁用，仍保留「跳过」。
- 完成页：96dp 品牌图标 + `GhostRun` 32sp 字标 + 24sp 状态 + 50dp「开始使用」；不再堆放检查汇总卡。
- 页面切换 220ms 淡入 / 140ms 淡出；返回由每页顶部返回键和系统返回共同承担，完成页不再提供返回。

### 53.3 硬规则

- OOBE 标题只用 Miuix `title1`（32sp）；完成页状态用 `title2`（24sp）；正文 `body1` / `body2`；说明 `footnote1` / `footnote2`。不要手写 26/35/38sp。
- 主按钮 50dp、文字按钮与顶部返回 40dp；启动页圆形下一步 70dp / 35dp 圆角，必须用官方 `IconButton`，不要自绘。
- 不再恢复进度条；原版没有页数，OOBE 也不再显示 `N / M`。
- 启动页固定浅色原生渐变，不随深色主题降级；字体与圆钮用固定深色/黑色，进入该页时强制深色状态栏图标，离开后恢复主题对应图标。
- 真机验收至少覆盖 360dp / 411dp 两种宽度：启动页圆钮是否居中、权限行 56dp 是否被文字撑高、底部固定条是否遮挡内容。

## 54. 路线编辑按钮统一到模拟页胶囊语言（2026-12-07 第二十一轮）

实机截图指出路线编辑页底部仍是 Miuix 方形按钮：撤销/清空是裸 `IconButton`，闭环/示例是 `Button`/`TextButton`，四个处理项是标准 `Button`，和模拟页底部的「胶囊 Tab + 50dp 主按钮」不是一套语言。本轮统一如下：

- 新增 `MiuixOs4IconPill`：40dp 方形胶囊、16dp 圆角、1dp 描边、`surfaceContainerHigh` 底，撤销/清空改用它，不再用裸 `IconButton`。
- 闭环/示例改 `MiuixOs4Pill`：40dp 高、16dp 圆角、单行居中；闭环选中态用主题色实心，其余用 `surfaceContainerHigh`。
- 四个处理项改 `MiuixOs4Pill` 等宽排布：未选深色底 + 常规文字，选中主题色实心 + `onPrimary` 文字；仍支持再点一次取消选择。
- 「应用」改为 50dp 全宽主色胶囊，对齐模拟页「开始模拟」；提示文案独立成行，不再和按钮挤在同一行。
- 顶部「保存」「标准图」原本已是 `MiuixOs4Pill`，保持不变。

## 55. 无缝（Expansion）动效统一：时长、曲线、源覆盖（2026-12-07 第二十四轮）

实机反馈「无缝动画的速率和曲率各不相同」。在 AVD（`GhostRun_API37_x86_64`，1080×2400 / 420dpi）
上给 `NavTransition.transformEntry` 加临时埋点，用 `logcat -s GRNav` 读 driver 的 `settle.elapsedMillis`，
实测出两类问题（不是库的锅）：

1. **同一个「返回」有两种时长**：顶栏返回按钮 = Programmatic tween，345ms；系统返回键 / 边缘返回手势 =
   Commit 弹簧，`stiffness = 146` 时实测 697ms。用户感知就是「有的快有的慢」，且曲线也不一样。
2. **少数入口没挂 `navTransitionSource`**：`RouteRecord`（路径页顶栏「录制轨迹」）与 `RouteEditor`
   （顶栏「+」、路线空态「还没有路线」）找不到源时，`NavExpansionPreset` 会整页回退到
   `NavTransitions.MiuixDefault`（整幅横滑 + 25% 视差），和 Expansion 完全是两套。

修法：

- `MainScreen.kt` 唯一动效令牌 `ghostRunNavMotion`：
  - `programmatic = Tween(340ms, CubicBezierEasing(0.2f, 0f, 0f, 1f))`；
  - `commit / cancel = Spring(dampingRatio = 1f, stiffness = 640f)`。
  - 640 是实测反推的：k=320→486ms、k=1200→244ms、k=640→327ms，与 tween 的 340ms 对齐。
    统一后实测：顶栏返回 357ms / 系统返回 327ms / 边缘手势 290ms（差异 ≤ 2 帧）。
  - 所有 `NavTransitions.expansion(...)` 显式传这个 motion，不允许某个 entry 单独调。
- 唯一圆角令牌 `ghostRunExpansionCorners = NavTransitionCorners(GhostShapes.control)`、
  `ghostRunExpansionRadius = GhostShapes.control`；权限行、七行分类、关于行、路线卡「编辑 / 模拟」、
  顶栏两个玻璃圆钮、`expansion()` 的 `cornerRadius` 全部同一组圆角。
- 补源：路径页顶栏「录制轨迹」→ `RouteRecord`（`routeRecord`）、顶栏「+」→ `RouteEditor`
  （`routeCreate`）、路线空态整行 → `RouteEditor`（`routeCreateEmpty`）；
  `MiuixRouteListScreen` 新增 `createRouteModifier` 参数。
- 首页状态卡**不挂源**：那张 `Card` 没有 `onClick`、不导航，挂了也永远不会成为 pressed source。
- 硬规则：**任何二级页入口都必须挂源**；没有源的 push 会在库里退化成滑动，时长怎么调都对不上。
- 仍未覆盖：录制页「存并编辑」（按钮在 `MiuixDialogActionStack` 里，没有 modifier 入口）、
  通知栏冷启动直接进模拟页（没有按压源）。这两条如实保留为已知边界。

AVD 测试备忘：`emulator -avd GhostRun_API37_x86_64`；`screenrecord` 在该镜像上帧率不稳（2–25fps），
**测时长以 driver 埋点为准，不靠数帧**；埋点代码测完必须删掉。

## 56. Monet 取色默认关闭（2026-12-07）

- `SettingsStore.monetEnabled` 默认值从 `true` 改为 `false`（key `monet_enabled` 不存在时读 false）。
- `MainUiState.monetEnabled`、`OobeScreen(monetEnabled = …)` 的默认值同步改为 `false`。
- 需要壁纸取色的用户仍在「设置 → 外观 → 动态取色（Monet）」手动打开。

## 57. 无缝转场第三轮：压平「外观 / 注入作用域」的观感差（2026-12-07）

实机反馈「设置里注入作用域、外观这两行的无缝动画比别的行快，不够优雅」。用 `transformEntry` 埋点
（`logcat -s GRNav` 读 `settle.elapsedMillis`）逐行量了设置主页 8 行：配速 365 / 心率 373 / GNSS 372 /
反检测 370 / 隐身 364 / 注入作用域 373 / 外观 373 / 关于 373ms，`phase` 全是 `Programmatic`、
起始 `depth` 全是 -0.9727 ——**时长和几何完全一致，问题不在“某一行被单独调快”**。

真正的差别在曲线形状 + 页面内容：

- 旧的 `cubic-bezier(0.2, 0, 0, 1)` 前段极陡：约 90ms 就走完 70% 位移、150ms 接近到位。
- 「外观」「注入作用域」这类页面内容少、没有滑块的位移去“拖住”节奏，观感就是开头一下子弹开；
  而配速 / 心率 / GNSS 这些页面的滑块和数值在入场时还在动，主观上就被读成“更慢更稳”。

修法（只改唯一动效令牌，所有入口一起变）：

- `programmatic = Tween(460ms, CubicBezierEasing(0.4f, 0f, 0.2f, 1f))`——标准缓动，整段 460ms 都在位移，
  不会出现「前 90ms 已到位、后面只是等结束」。
- `commit / cancel = Spring(dampingRatio = 1f, stiffness = 360f)`——按 460ms 反推
  （146≈700ms / 640≈330ms 两档都实测过，观感分别是“返回拖”“返回冲”）。
- 复测（同机同法）：8 行 push 476 / 486 / 490 / 489 / 490 / 491 / 490 / 491ms；顶栏返回 489ms；
  系统返回 / 边缘手势同为 Commit 弹簧 ≈ 490ms。三条路径 ≤ 2ms 差。

AVD 备忘补充：本机同时跑两台模拟器时 `emulator-5556/5558` 会间歇性掉线，`screenrecord` 帧率仍不可靠；
**测时长只认 driver 埋点**，埋点用完必须删（本轮已在出包前清掉 `NavProbe` / `LoggingNavTransition`）。

## 58. SukiSU Nova 主题设置移植 + MiSans 字体（2026-12-07）

- 设置入口统一为「主题设置」：MD3E 设置首页第 6 行、Miuix 设置首页第 6 行；COUI 仍由设置页顶部主题项进入。
- 设置项口径与 SukiSU Nova v3.0.0-r1 对齐：
  - 主题模式：跟随系统 / 浅色 / 深色 / 纯黑 AMOLED；AMOLED 只作用于 MD3E，Miuix 映射为官方 Dark。
  - 主题色：自动 + 15 个种子色（红/粉/紫/深紫/靛蓝/蓝/青/蓝绿/绿/黄/琥珀/橙/棕/蓝灰/樱粉）。
  - 配色风格：TonalSpot / Neutral / Vibrant / Expressive / Rainbow / FruitSalad / Monochrome / Fidelity / Content。
  - 色彩标准：SPEC_2021 / SPEC_2025；SPEC_2025 仅对前四种风格生效，其余自动回退 2021。
  - Monet：关闭且未选主题色时使用设计绿 `#2C6A4B`；开启时跟随系统壁纸。
- 取色管线：直接使用 `material-color-utilities:6.1.0` 构造 `DynamicScheme`（`SchemeTonalSpot` 等），
  再映射成 Compose `ColorScheme`；**不再依赖 material-kolor 5.0.1**。原因：5.0.1 的
  `com.materialkolor.scheme.DynamicScheme` 与 Miuix 依赖的 6.x
  `com.materialkolor.dynamiccolor.DynamicScheme` 同 classpath 冲突，选主题色/开 Monet 会 `ClassNotFoundException`。
  迁移后 MD3E（自建管线）与 Miuix（ThemeController）共用 6.1.0，二者都正常。
- MiSans VF 打包在 `res/font/misans_vf.ttf`（20,093,424 B，wght 150–700）。`GhostFonts` 用
  `FontVariation.weight` 声明 Thin/Light/Normal/Medium/SemiBold/Bold 六档，不打包十个静态字重。
  `M3eTypography`、`CouiDesign`、`GhostRunTheme`、`GhostMiuixTextStyles` 全部换成 MiSans；
  Miuix 用 `TextStyles` 14 角色逐一替换，避免漏回系统字体。
- 许可：`assets/licenses/MiSans.txt` 存协议全文；MD3E / Miuix / COUI 的「关于」页均新增
  「MiSans 字体 / 小米」入口，点击打开 MiSans 协议 PDF。
- 验收基线（AVD `GhostRun_API37_x86_64`，release arm64-v8a）：MD3E 浅色设计绿、深色红色 + AMOLED、
  Miuix 深色红色均正常；release APK 44,093,637 B（含字体压缩后 14.4 MB）。

## 59. Miuix OOBE 切页「背景闪烁」修复（2026-12-08 第二十五轮）

### 59.1 症状

Miuix 主题下，OOBE 五页之间切换时整屏先暗一下再亮回来：深色模式里权限页 ↔ 作用域页最明显，浅色的欢迎页 → 权限页像闪了一次；OOBE 收尾点「开始使用」进主壳也会整屏压黑一瞬。用户录屏（1080×2400、深色）逐帧可见转场中两页同时半透明，下层页面的文字、按钮直接透上来。

### 59.2 真因

同一类错误的第三次出现（前两次见 §28、§50）：**全屏页之间用了跨页 alpha，而且整屏底色画在会被 alpha 影响的那一层里**。

- `ui/oobe/MiuixOobeContent.kt` 的页面 `AnimatedContent` 用 `fadeIn(220) togetherWith fadeOut(140)`；每页 `Box` 自带的 `background(surface)`、欢迎页渐变也跟着一起淡入淡出。两页同时半透明时合成 alpha < 1，窗口黑底透上来，整屏亮度先掉再回升。
- `ui/GhostRunRoot.kt` 的 `oobeSwitch` 对两张不透明整屏同样 `fadeIn + fadeOut`，进入 / 退出 OOBE 时同样整屏压黑。

模拟器实测（1080×2400 / Android 17 / 深色 / 30 fps 逐帧）：欢迎页 → 权限页转场时左侧纯背景亮度 227 → 126 → 83 → 53 单调下滑，约 0.5 s；不是两页位移，是整屏被调了 alpha。

### 59.3 修法

- **OOBE 内部页**：屏幕底色提到 `AnimatedContent` 外面，单独一层 `Box.background(MiuixTheme.colorScheme.surface)`；转场从跨页 alpha 改为**位移**——前进时新页整幅从右推入、旧页 1px 原地（`targetContentZIndex = 1f`），返回时旧页整幅滑出、目标页 1px 垫底（`-1f`），260 / 240 ms。任何一帧都至少有一张不透明页盖满屏幕。
- **OOBE ↔ 主壳**：旧屏不再 `fadeOut`，改 `slideOutHorizontally { 1 }` 保持不透明；新屏 320 ms 淡入压在旧屏上（`targetContentZIndex = 1f`）。转场全程窗口黑底不参与合成，不会再出现整屏变暗。
- 位移用 1px 而不是 0px：0px 退出会被 Compose 当成「已完成」提前移除（§37.9 的老坑）。

### 59.4 验收

- 模拟器重新录屏：欢迎页 → 权限页改为一整块不透明页从右推入，左侧背景亮度 227 →（一帧）→ 25，没有中间灰阶；点「开始使用」退场全程背景亮度恒定 21，没有塌陷。
- `build.cmd check` 通过（编译 + 单测 + lint）；`build.cmd release-v8a` 产出 `0.6.0-build.20261208-0127`，28.44 MB，仅 arm64-v8a。

## 60. COUI 全面回归 COUI-Kit 标准（2026-12-08 第二十四轮）

### 60.1 问题定位

上一版 `ui/coui` 是「COUI 配色 + M3 布局」的近似实现：自定义 `CouiType` / `CouiDimen` / `CouiGroup` / `CouiRow` / `CouiDivider` / `CouiChip` / `CouiDialogPanel`，圆角、行高、字阶、按压反馈全部手写；没有 `ProvideCouiMenuBackdrop`，所以 Dialog / BottomSheet 永远拿不到 COUI 模糊材质；地图浮层用 `CouiTheme.colorScheme.card`（深色模式为 10% 白）当底色，在真实地图上就是半透明，截图里的「步频 / 步幅 / 联动」和底栏按钮看起来像没有背景。

### 60.2 本轮结构（全部改为官方组件）

- **页面骨架**：`CouiPageScaffold` = COUI `Scaffold` + `TopAppBar` / `LargeTopAppBar`。首页、路径、设置一级页用大标题；二级页、权限引导、OOBE 用普通顶栏 + 返回。正文只消费 `padding`，不再自己算状态栏。
- **列表与设置**：`ui/coui` 的自定义卡片/行全部删除，统一 `Group` / `Item` / `Divider` / `Footer`。设置分类页用 `CouiCategoryRow`（官方 `Item` + 24dp 图标 + 右侧 `CouiChevron`）；开关用 `CouiSwitchRow`（`Item` + 官方 `Switch` + `couiButtonFeedback` 整行点击），滑条用 `CouiSliderRow`（官方 `Slider`），枚举用 `CouiPickerRow`（官方 `BottomSheet` + `Item` + 勾选）。
- **路径列表**：每条路线只留一行 `Item` 摘要；点击弹出官方 `BottomSheet`，里面用「模拟这条路线」主按钮 + `Group`（编辑 / 重命名 / 删除）。不再在卡片里塞四个按钮。
- **弹窗**：`CouiConfirmDialog` 用官方 `Dialog`（`visible` 常驻、材质 + 窗口源）；重命名用官方 `InputDialog`（`TextFieldState`、下划线输入、键盘避让）；选择用 `SingleChoiceDialog` / `BottomSheet`。所有弹窗都在 `CouiScope` 的 `ProvideCouiMenuBackdrop` 下，API 33+ 自动获取模糊材质。
- **地图三页**：顶部统一 `CouiMapTopBar`（返回 / 标题 / 状态副标题 / 行尾动作）；底部统一 `CouiMapPanel`。`CouiMapPanel` 底色改为不透明的 `colorScheme.surface`，API 34+ 用 `couiShadow`，31–33 用普通 `shadow`；外圈加 0.6dp 凝光描边。搜索改为 COUI 面板 + 官方 `UnderlinedTextField`；处理方式和模拟参数用 `CouiSegmentedControl`（API 34+ 官方 `SegmentedControl`，31–33 回退同语言胶囊按钮组）；滑条、开关全部官方组件。
- **录制保存**：保存不再是三按钮弹窗，改为官方 `BottomSheet`：名称 `UnderlinedTextField`、闭环官方 `Switch`、「保存」在面板头、「保存并进入编辑」为面板内的次按钮。退出确认也用 `BottomSheet`（去保存 / 继续录制 / 放弃退出）。

### 60.3 从 FusionUpdater 2.4.0 学到的 COUI 细节

- 其 `CouiStrokeParams` 的凝光参数：`edgeAlpha` 深色 0.22 / 浅色 0.20，`edgeWidth` 约 1.9–2.0 px，`shadowFadeIn` 0.02 / 0.10，并额外绘制随光照方向的细描边；`FusionDialogCouiScaleX` 用弹性缩放而不是 Material 的淡入。
- 结论：浮层不能只靠「半透明 card + 大阴影」，必须有**不透明底 + 细描边 + 足够柔和的投影**。本轮 `CouiMapPanel` 按这个结论重做；官方 Dialog / BottomSheet 的弹性与材质直接交给 COUI-Kit，不再复制 FusionUpdater 的私有动画类。
- 低版本（API 31–33）不强行上 RuntimeShader：`SegmentedControl`、`TopAppBarButton`、`NavigationBar`、`Fab` 全部门控，31–33 用同语言的填色/胶囊回退；避免在低版本用反射调私有渲染器。

### 60.4 涉及文件

- 重写：`ui/coui/CouiDesign.kt`、`CouiHomeScreen.kt`、`CouiRouteListScreen.kt`、`CouiRouteEditorScreen.kt`、`CouiRouteSimulateScreen.kt`、`CouiRouteRecordScreen.kt`、`CouiSettingsScreen.kt`、`CouiPermissionGuideScreen.kt`、`CouiOobeContent.kt`。
- 保留：`CouiMainScreen.kt` 的页面路由、预测性返回、COUI `NavigationBar`（API 34+）；仅去掉页面级 `statusBarsPadding`，低版本胶囊底栏底色改 `surface`。

### 60.5 验收口径

- `build.cmd check`：编译 + 单测 + lint 全绿。
- `build.cmd release-v8a`：`app-arm64-v8a-release.apk`。
- 真机截图复核项：深色模式地图页按钮不再透出地图；ScrollView 顶部不被大标题遮挡；Dialog / BottomSheet 在 API 33+ 有模糊、31–32 为实色；底栏切换时页面内容不被底部安全区裁切。

### 60.6 视觉验收修正（2026-12-08 深夜，底栏与路径列表方案已被 §61 修正）

- 大标题顶栏接入 `exitUntilCollapsedScrollBehavior`，正文改为「先让出 Scaffold 内边距、再滚动」，避免滚动时正文透到 40sp 大标题后面；`useCouiBlur=false` + 顶栏背板，收起后为实心 18sp 紧凑栏。
- ~~官方 `NavigationBar` 在本项目窗口源下会算成黑玻璃，改用同视觉语言的实心胶囊底栏~~：黑玻璃的真因是底栏没有放进 COUI `Scaffold` 的 `bottomBar` 槽位，拿不到 `LocalCouiBackdrop`；§57 已改回官方底栏。
- 顶栏动作/返回图标显式使用 `onSurface` 着色，修复深色模式下图标不可见。
- 路线列表移除与主按钮重复的顶栏「录制/新建」图标；编辑器保存从 68dp 实心按钮改为无底色文字动作，副标题压缩为「名称 · 点数 · 距离」，搜索底部面板增加「卫星底图」开关。
- 首页状态卡标题从 40sp 降为 18sp，并把圆点换成 24dp 状态图标；OOBE 步骤标题降为 18sp，退出/跳过改为无底色文字动作。

## 61. COUI 官方底栏、权限按钮与三套 OOBE/路径对齐（2026-12-08 第二十六轮）

### 61.1 用户反馈

- 权限引导右侧仍是「已完成 / 去授予」上下两行裸文字，没有按钮容器，操作感不成立。
- COUI 底栏是自定义胶囊，不是 COUI 自己的 `NavigationBar`。
- COUI 与 MD3E 的 OOBE、路径页要和 Miuix 用同一套页面结构与交互，不再各写一套近似布局。

### 61.2 底栏

- 在 `CouiMainScreen` 最外层加 COUI `Scaffold`，底栏放进 `bottomBar` 槽位；官方 `Scaffold` 会在栏位内注入 `ProvideCouiBackdrop`，这是 `NavigationBar` 不变成黑玻璃的前提。
- API 34+ 直接使用官方 `NavigationBar` + `CouiFloatingRenderer` + `CouiIcons`，不再自绘白/灰胶囊；API 31–33 因为 `RuntimeShader` 不可用才保留同结构的实色兜底。
- 新增 `io.github.itoseo:coui-icons:17.0.0` 依赖；底栏图标改用 `CouiIcons.Filled.Grid / Location / Setting`。

### 61.3 权限引导

- `CouiGuideItem` 改为 `Item` + `title / summary / trailing`：说明和状态留在左侧 summary，trailing 放真正的 COUI `Button`。
- 必需项用 `Primary`，可选项用 `Secondary`；行尾不再是裸文字。
- 状态行带图标与语义色，整行不再承担点击，避免「文字像按钮、按钮却不存在」。

### 61.4 路径页

- COUI 和 MD3E 都改成 Miuix 的结构：标题栏只放「新建 / 录制」图标动作；每条路线一张卡；点击卡片只切换当前路线；仅当前路线在卡内展开「编辑 / 模拟 + 重命名 / 删除」。
- 删除 COUI 原本的路线操作 `BottomSheet`，也删除 MD3E 每张卡都常驻的四段连接式按钮组。

### 61.5 OOBE

- COUI 与 MD3E 的 OOBE 都从「10 个步骤逐页翻」改成与 Miuix 相同的五页：启动 → 权限设置 → 注入作用域 → 协议与声明 → 完成。
- 权限页把基础权限和增强能力分组展示，点行执行对应系统动作，返回后自动 `refresh`；作用域页复用 `ScopeEditorState`，COUI 侧新增 `CouiScopeSelector`（预设目标 `Switch` 行 + 自定义包名 `Item` + 申请按钮）。
- 页面转场改为同 Miuix 的不透明横向位移，不做跨页 alpha，避免整屏闪黑。

### 61.6 真机闪退修复

- 用户反馈 COUI 引导点「下一步」进入作用域页、以及打开路径页时闪退。
- 根因是正文误用了只能放在顶栏作用域内的 `TopAppBarButton`：`CouiTopBarAction` 内部就是它，组合时会执行 `checkNotNull(LocalCouiToolbarBackdrop.current ?: LocalCouiBackdrop.current)`，正文位置没有顶栏 backdrop，直接抛异常。
- 影响点：路径卡展开后的「重命名 / 删除」、`CouiScopeSelector` 分组标题的「+」与自定义目标删除。
- 修复：这些正文动作统一改用 `CouiIconButton`（40dp 圆形、不依赖 backdrop）；`CouiTopBarAction` 只保留在 `CouiHomeScreen` 的顶栏动作槽，`CouiDesign.kt` 只保留定义。
- 规则：`TopAppBarButton` / `CouiTopBarAction` 只能出现在 `TopAppBar` 或 COUI `Scaffold` 的顶栏槽位；正文、卡片、分组头一律用 `CouiIconButton` 或带 `backdrop` 的显式组件。

### 61.7 验收

- `build.cmd check` 全绿。
- `build.cmd release-v8a` 产出 `app-arm64-v8a-release.apk`，28.48 MB，仅 arm64-v8a。
- 为避免再次把本机拖到卡死，本轮未反复启动模拟器；底栏结构按官方 Demo `Scaffold` + `NavigationBar` 源码对齐，发布前仍建议在真机复查底栏玻璃、权限按钮宽度与 OOBE 五页滚动。


## 62. COUI 全量标准审计（路径顶栏、正文动作、模拟页）

### 62.1 路径页顶栏

- 右上角不再用正文的 `CouiIconButton` 冒充顶栏动作，改为 API 34+ 官方 `TopAppBarButton`（项目封装 `CouiTopBarAction`），低版本才回退 40dp 圆形按钮。
- 动作顺序与 Miuix 对齐：先「录制轨迹」，间隔 10dp，再「新建路线」。
- 从路径页进入录制前，如果模拟正在运行或暂停，先 `onStop()`；否则模拟服务会和真实 GPS 录制抢会话。这一条与 Miuix 路径页一致。
- 空状态卡片整行可点，直接进入新建路线；不再只是说明文字。
- 卡内「重命名 / 删除」改用 COUI 官方 `Pen / Delete` 图标，继续使用正文安全的 `CouiIconButton`。

### 62.2 正文动作

- 删除自定义 `CouiTopBarTextAction`：它只是一个可点击 `Box`，没有官方按钮的按压反馈、语义和最小触控区。
- 路线编辑页「保存」改为面板内 `CouiPrimaryButton`，最小宽度 76dp，与 Miuix 主色胶囊一致。
- OOBE「跳过」改为官方透明 `Button`（`CouiTextButton`）。
- 行尾箭头、返回、添加、删除、重命名统一改用 `CouiIcons` 官方图标；COUI 图标库确实没有的领域图标（如录制圆点、地图/卫星、心率、电池）才保留 Material 图标。
- `CouiPageScaffold` 不再给顶栏垫整块不透明背景，也不再强制 `useCouiBlur = false`；顶栏重新走 COUI `Scaffold` 的默认容器色与原生渐进模糊，大标题滚动时才有 ColorOS 的玻璃渐变。

### 62.3 模拟页补齐

- 增加「跟随当前位置」状态：默认跟随，地图手势拖动后自动关闭；与 Miuix 的 `followLocation` 行为一致。
- 开始模拟前执行 `SimulationPrecheck`：无问题时直接启动；有警告时弹出 COUI 官方 Dialog，说明「仍要启动 / 返回调整」；有阻塞错误时只能返回调整。
- 顶部面板同时保留底图切换与跟随按钮，两个动作都在右上角，不再只有底图切换。

### 62.4 编辑页行为对齐

- 地图点击闭环条件改为 Miuix 的规则：未闭环、点到首点 12m 内、且距末点超过 25m 才闭合；已闭环时再点首点不会误触解除闭环。
- 撤销、清空、示例、闭环等几何变更后清空当前处理段选择，避免预览停留在旧线段。
- 顶栏副标题补上「闭环」标记，和 Miuix 的路线摘要字段一致。

### 62.5 验收

- `build.cmd check` 全绿。
- 规则：顶栏动作只用 `CouiTopBarAction` / 官方 `TopAppBarButton`；正文动作不得复用顶栏按钮；正文图标按钮继续用不依赖 backdrop 的 `CouiIconButton`。

## 63. 关于页按 COUI Demo 重做

- 结构改为 Demo About 的「品牌 Hero + 版本信息 Group」：顶部 248dp 大圆角品牌卡，内部是白色应用图标块、34sp `GhostRun` 字标、`校园跑辅助 · ColorOS 17` 副标、版本胶囊。
- Demo 的 Hero 用 MediaPlayer 播放品牌动画；GhostRun 没有对应视频资产，因此用 COUI 原生 `Canvas` 画淡色跑道虚线、`CouiShape(28dp, 3f)` 裁切、蓝色渐变背景，保持同层级但不伪造品牌素材。
- Hero 下方新增「版本信息」Group，使用 `Item + CouiItemValue` 的非可点击偏好行：应用版本、COUI 组件、设计基线、构建时间、应用包名。对应 Demo 里的 `DemoPreference`。
- 原有功能全部保留，并拆成「应用」「开源与反馈」两个 Group：应用信息、开源许可、LSPosed、GitHub 源码、问题反馈，均继续可点。
- 关于页不再追加「本页只做设置」的通用脚注；`CouiSettingsSubPage` 增加 `showFooterNote` 开关，只对关于页关闭。

## 64. 修复 OOBE 结束误跳路线模拟

- 现象：曾经从实况通知进入过路线模拟后，重新走 OOBE，点「开始使用」主壳第一次组合就跳到路线模拟。
- 根因：`openSimulateTick` 是全局一次性事件计数。OOBE 显示时主壳没有组合，没有消费者；通知入口已经把 tick +1，等 `showOobe` 变 false，三套主壳的 `LaunchedEffect(openSimulateTick)` 在首次组合时把历史 tick 当新事件消费。
- 修复：`MainViewModel.handleIntent` 在 `showOobe` 为 true 时只清掉 `EXTRA_OPEN_SIMULATE`、不累加 tick；`onOpenOobe` 与 `onFinishOobe` 都把 tick 清零。OOBE 期间的通知入口被吞掉，引导结束一定落在首页；非 OOBE 场景点通知仍会进路线模拟。
- 同步补充 `MainUiState.openSimulateTick` 的语义注释，避免后续主壳再把「首次组合时的旧 tick」当事件。

## 65. 通知样式二选一：实况通知 / 小米超级岛（2026-12-08 第二十七轮）

### 65.1 设置入口

- 设置首页新增「通知」分类（stage 9），三套 UI（Miuix / MD3E / COUI）同层级；子页只有一项「通知样式」。
- `SettingsStore.notificationStyle` 落盘（`notification_style`，默认 `LIVE_UPDATE`），`MainUiState` / `SettingsState` / `SettingsActions` 全链路透传（与 `hideInRecents` 同一条管线）。
- 选「实况通知」：走 Android 16 QPR2+ `Notification.ProgressStyle`（系统绘制卡片）；系统不支持或用户关闭了实况通知时退化为普通常驻通知。
- 选「小米超级岛」：走 `miui.focus.param` 焦点通知；`pushIsland()` 在非超级岛模式下会主动 `HyperIsland.cancel()`，返回时不再残留上一轮的岛卡片。
- 运行中切换样式：设置页发一次 `ACTION_UPDATE_CONFIG`，Service 读到 `notificationStyle` 变化后立刻重发通知（`syncNotificationMode()`），不等下一次 tick；其余配置更新不会反复重发，避免滑条拖动时刷屏。

### 65.2 超级岛卡片对齐实况通知

- 标题统一为 `GhostRun`，正文改成「`模拟中 · 0.02km · 步幅 1.15m`」，与实况通知「应用名 + 一行状态」的层级一致；不再用「GhostRun 模拟定位」这种把状态写进标题的写法。
- 底部两列提示从「状态 / 里程」改成「步频 / 速度」；加上正文里的里程、步幅，四类指标（步频、步幅、速度、里程）在岛卡片上全部可见。实况通知卡片由系统排版，正文只保留「状态 · 里程 · 步频」，步幅 / 速度不硬塞。
- 暂停 / 停止按钮图标按系统操作键的视觉重量重画：暂停条 2.6dp 宽 × 12dp 高，停止方块 9.6dp（2dp 圆角）。旧版 4×14 白条与 12×12 实心方块在岛卡片里会被放大成巨型白块。
- 速度口径与模拟器一致：`clampSpeed(speedForCadence(cadence) * linkRatio)`，LINKED 模式才乘联动比例。

### 65.3 验收

- `build.cmd check` 全绿。
- 真机：切到「小米超级岛」后状态栏只出现一张岛卡片，正文四类指标齐全，按钮与录音卡片同尺寸；切回「实况通知」后岛立即消失，恢复系统实况卡片。

## 66. 超级岛按钮对齐系统秒表 + 卡片品牌图标（2026-12-08 第二十八轮）

### 66.1 按钮改成「圆底 + 白色图形」

- 实机反馈：上一轮把字形缩到 2.6dp，系统仍按按钮控件尺寸整块放大，最后得到「大块白」——说明系统把 `actions[]` 引用的 Notification.Action 图标当作完整按钮素材绘制，图标里没画底色就没有按钮边界。
- 现在在图标里直接画圆形底：暂停 / 继续是深灰圆底（`#4D4D4D`）+ 白色双竖条 / 三角，停止是品牌蓝圆底（`#3482FF`）+ 白色圆角方块，形态与系统秒表卡片一致。
- 仍走方式一（`miui.focus.actions` Bundle + Notification.Action），不改 `actionIntent`，不引入 exported Receiver/Service，点击链路保持 `PendingIntent.getService`。

### 66.2 展开卡片换成秒表同款模板（头像在左上角）

- 之前卡片是模板 9（文本组件 2 + 识别图形组件 1 + 按钮组件 2）：识别图形的槽位在右上角、只有 24dp，左上角天然是空的，塞不进品牌图标。
- 现在改用模板 12「IM 图文组件 + 按钮组件 1」：左侧 48dp 圆头像（`chatInfo.picProfile`，映射 `R.mipmap.ic_launcher`），右侧圆形按钮，和系统秒表卡片同一结构。
- 四类指标重新分配：标题 =「模拟中 · 74步/分」，副标题 =「5m · 3.8km/h · 步幅85cm」；`hintInfo` 两列与 `baseInfo` 一起移除，避免旧版模板的槽位干扰。
- 第一版把四个数值塞进一行，实机在「3.7km/h」后被系统截断；按钮两侧的文字区只有约 150dp，所以拆成「状态+步频」「里程+速度+步幅」，步幅改用 cm 省宽度。

### 66.3 验收

- 真机：展开卡片左侧出现 GhostRun 品牌图标；暂停 / 停止为灰 / 蓝圆形按钮，与秒表卡片同一视觉语言。
- 点击继续 / 暂停 / 停止仍能正常驱动 Service。

## 67. 路径录制接入超级岛 + 退出确认重复弹出（2026-12-08 第二十九轮）

### 67.1 录制也尊从「通知样式」

- `RouteRecordingService` 以前无条件走 `Notification.ProgressStyle` 实况通知，设置里选「小米超级岛」对录制不生效。
- 现在 `buildNotification` 的 `live` 增加 `notificationStyle == LIVE_UPDATE` 门控；`updateNotification` 每次重读设置并调用 `syncIsland()`：
  - 选超级岛且处于录制 / 暂停：前台保留普通常驻通知（系统要求），另发 id=2001 的岛卡片；
  - 其余情况：`HyperIsland.cancel()`，不残留上一轮的岛。
- 岛卡片沿用模板 12：头像 + 「录制中 · 420m」+「128点 · 12:34」，按钮打 `RouteRecordingService` 的暂停 / 停止；停止或销毁时撤岛。
- `HyperIsland` 内部抽成通用 `Card`，模拟与录制共用 `post()` / `buildParams()`，不再各写一套 JSON。

### 67.2 退出录制确认框重复弹出

- 根因：`MiuixRouteRecordScreen` 的 `LaunchedEffect(exitPromptTick)` 只看 `tick > 0`；外层计数退出后不归零，第二次进入录制页首次组合就弹框。
- 改为记录 `lastPromptTick`，只在计数「变化」时弹（MD3E / COUI 已是此写法）。

### 67.3 验收

- 设置选「小米超级岛」→ 开始录制，状态栏只出现岛卡片（头像 + 里程 + 点数 / 用时 + 暂停 / 停止）。
- 录制中点「放弃退出」退回列表，再次进入录制页不再自动弹「退出路径录制？」。

## 68. 路径页 GPX / TCX 导入（issue #72，2026-12-08）

### 68.1 入口

- MIUIX / MD3E / COUI 三套主题的路径页顶栏都新增「导入」图标，顺序统一为 **导入 → 录制 → 新建**：
  - MIUIX：`GlassTopAppBar` 的第一个 `GlassIconButton`（`Icons.Filled.FileOpen`）；
  - MD3E：`M3eLargeHeader` 的 `trailing` 第一个 `M3eIconButton`；
  - COUI：`CouiPageScaffold` 的 `actions` 第一个 `CouiTopBarAction`。
- 图标描述统一为「导入 GPX / TCX」，不写进正文按钮区，避免路径卡动作行继续变长。

### 68.2 交互

1. 点「导入」→ Storage Access Framework `OpenDocument`（`arrayOf("*/*")`，GPX 常被文件提供方报成 `application/octet-stream`，不能只筛 XML）；
2. 读取显示名（`OpenableColumns.DISPLAY_NAME`）→ 按扩展名判定，扩展名不认识再按根元素嗅探；
3. 解析在 `Dispatchers.IO`，主线程只收结果；
4. 成功后弹确认框：路线名、文件内有效点数、长度；有效点 < 2 或长度 < 1 m 时给出错误色提示并禁用「导入」；
5. 确认框内提供开关「写入当前全局模拟参数」（默认开）：把当前 `SimulationConfig` 的圈数 / 轨迹抖动 / 海拔抖动 / 卫星抖动写进 `Track.profile`；关掉则 `profile = null`，走全局设置；
6. 确认后追加为新路线并选中，不覆盖当前路线。

### 68.3 主题弹窗规范

导入流程里的「确认框」和「导入失败」**不能三套主题共用 Material3 `AlertDialog`**（实机反馈：MIUIX / COUI 会弹成 Material 风格的居中卡片，不符合各自设计规范）。按当前主题分别渲染：

- **MIUIX**：`MiuixTheme` + `GlassDialog`（标题居中、`MiuixDialogActions` 底部玻璃按钮，取消 tonal / 确认主色）；失败提示只保留「知道了」一个主按钮。`GlassDialog` 默认 `renderInRootScaffold`，弹窗必须组合在根 `Scaffold` 的 content 内（放在 `Scaffold` 外会拿不到 OS4 玻璃浮层容器，表现为「点了没弹窗」）。
- **COUI**：官方 `com.itos.coui.dialog.Dialog`（COUI 弹窗材质 / API 33+ 模糊），自定义内容用 `ColumnScope` 插槽；确认框底部「取消 / 导入」，失败提示用单按钮「知道了」。
- **MD3E**：保持 Material3 `AlertDialog`，并沿用 `M3eDialogs` 的圆角与标题字重规范。

主题样式通过 `rememberTrackImportAction(..., dialogStyle = ...)` 显式传入，不靠全局主题猜测；后续新增主题必须补齐自己的弹窗实现。

### 68.4 边界与错误

- 文件 > 10MB 直接拒绝（读取时按真实字节数卡上限，`TrackImport.MAX_IMPORT_BYTES`）；
- 畸形 XML 弹「导入失败」对话框并带原因，**绝不静默返回空路线**；错误文案带原始文件名，便于确认选错文件还是解析问题；
- 部分手机 / 运动健康 App 导出的 UTF-8 GPX 带 BOM，解析前统一剥离，避免 SAX 报「prolog 中有非法内容」；
- 空轨迹 / 单点返回不可用 `Track`，由确认框拒绝导入（与「解析失败」区分）；
- GPX / TCX 一律 WGS-84 原样入库，不做转换；闭环由首尾距离 <= 10 m 推断，避免开环路线被模拟器补首点产生跳跃。

### 68.5 验收

- 三套主题路径页顶栏都能看到「导入」；选一个 .gpx / .tcx 能落成新路线并自动选中；
- MIUIX / COUI 的确认框与失败提示必须分别呈现为 GlassDialog / 官方 COUI Dialog，不出现 Material3 AlertDialog；
- 导入后 `TrackJsonCodec` 往返不丢点、不丢 `profile`；
- 10MB 以上文件、畸形 XML、空轨迹分别给出对应错误，不出现兜底坐标。

## 69. 地图玻璃面板文字可读性（2026-12-08 第三十轮）

### 69.1 反馈

实机截图圈出的四处小字都看不清（深色主题 + 夜间地图）：

- 路线模拟顶栏：「2026\1120 户外骑行 · 运行中」；
- 速度曲线右侧读数「1.03 m/s · 3.7 km/h」；
- 速度滑条行数值「1.02 m/s」；
- 路线编辑底部提示「点选处理方式后按「应用」生效」，以及撤销/清空图标按钮。

### 69.2 根因

- 玻璃面板模糊分支只有 surface 50%→40%，夜间底图透上来把面板混成中灰；实测白字约 3.5:1，
  主题色（#2F7AEE 一类的饱和蓝）只有 1.3~2:1。
- 主题色是为实心按钮设计的，直接当小字颜色放在玻璃上；`onSurfaceVariantSummary` 是低强调色，
  叠玻璃后进一步掉对比度。

### 69.3 改动

- `MiuixGlassPanel` 不透明度：模糊分支 72%→60%，无模糊分支 88%→78%。地图仍透得出来，
  但面板明确落在 surface 一侧，白字/主题色小字才有稳定底。
- 新增两个玻璃文字 token（`MiuixOs4.kt`）：
  - `miuixGlassSecondary()` = `onSurface` 72%，替代玻璃上的 `onSurfaceVariantSummary`；
  - `miuixGlassAccent()` = `primary` 按 surface 明暗向 `onSurface` 混合（深色 62% / 浅色 45%），
    深色提亮、浅色压深，色相不变。
- 模拟页：状态行与速度曲线读数 11sp→12sp，颜色换 accent/secondary；滑条数值 15sp Medium accent；
  统计标签 12sp secondary。
- 编辑页：提示行换 accent；未选处理方式时的说明行换 secondary；预览点数换 accent；
  底图/跟随胶囊的选中内容色换 accent。
- 录制页：状态行、提示行、统计标签同步；`MiuixOs4IconPill` 次级图标内容色提到 `onSurface` 90%，
  避免「撤销/清空像没画出来」。

### 69.4 验收

- 深色主题 + 夜间地图下，四处小字不再发灰，取样对比度 ≥ 4.5:1；标题/数值 ≥ 7:1。
- 浅色主题不反向翻车：主题色小字压深后仍能读，玻璃面板继续透出地图。
- 玻璃质感保留：模糊、1dp 高光边、12dp 投影三层不变。

## 70. 路径列表长按拖拽排序（2026-12-08 第三十一轮）

### 70.1 需求

路径页希望支持长按卡片调整顺序，或用等效方案。三套皮肤（MIUIX / MD3E / COUI）都要有，且不能破坏
「当前路线展开动作行」的布局。

### 70.2 实现

- 数据层：`TrackLibrary.move(from,to)` 只改顺序、不动 `activeTrackId`；`MainViewModel.onMoveTrack`
  更新 `tracks` 并写 `tracks_json`。
- 共用组件 `ui/common/RouteReorder.kt`：普通 `Column + verticalScroll` 里做高度测量 + 结构位移，
  不换 LazyColumn（换了会打乱选中卡展开动作行的过渡和滚动位置记忆）。
- 长按 500ms 触感 + 抬起 1.03；拖动时被拖卡跟手，其余卡片按「被拖卡高度 + 间距」让位；
  拖到上下 72dp 边缘按帧自动滚动。
- 三套列表接入：Miuix 间距 12dp、MD3E `M3eSpace.d10`、COUI 间距 0；底部说明改为「长按卡片可拖动排序…」。

### 70.3 实机反馈与修正

首版实机视频暴露两个问题，已修：

1. **松手跳动**：首版在 `endDrag` 立刻清掉拖拽状态，再异步等 `StateFlow` 换顺序；于是先弹回原位、
   下一帧再跳到新位，肉眼是抖两下。现在列表顺序由 `RouteReorderState.items` 自己持有，松手后先用
   190ms 把卡片滑到落点（`FastOutSlowInEasing`），动画结束才同步改本地顺序 + 回调 ViewModel，
   顺序变化和位移归零在同一帧完成，不再跳。
2. **下滑不跟手/不换位**：首版用「被拖卡中心 vs 其它卡中心」判断目标，当前路线卡展开后很高，
   下滑要把中心拖过下一张卡的中心，触发距离接近一屏。现在改成「当前顶边离哪个落点最近」，
   落点按移动后的顺序算（下滑 `tops[to] + h[to] - h[from]`），阈值只和相邻卡高度有关，上下一致。
3. 顺带修正自动滚动的视口高度：原来 `onSizeChanged` 挂在 `verticalScroll` 内侧，测到的是内容总高，
   永远进不了边缘区；改用 `ScrollState.viewportSize`。

### 70.4 验收

- 长按后上下拖动都跟手；目标变化时其余卡片平滑让位，不闪回。
- 松手后卡片滑入落点，无二次跳动；顺序落盘，重进页面保持。
- 当前路线跟着 id 走，换位后仍是同一条，不会切成别的路线。
- 拖到边缘能自动滚动；不拖动时列表滚动、点击进编辑/模拟均不受影响。

### 70.5 回滞与模拟器实测

- 落点判定加 14dp 回滞：已换到相邻位后，目标不会因为手指在临界点抖动而反复切换；
  首次离开原位不设回滞，避免把「下滑要拖很远」的问题带回来。
- 模拟器（COUI、5 条路线、当前路线展开成高卡）实测：向上拖 160~420px、向下拖 200px
  都能换位；松手后卡片滑入落点，逐帧（10fps）看按钮 Y 值只有一次连续位移，无二次跳。
- `adb input draganddrop` 的长按前位移会被吞掉，测下滑阈值要用 `motionevent DOWN` →
  800ms → 分段 `MOVE` → `UP`，否则会误判为「拖了但没换位」。

## 71. 作用域进程控制与停止保护（2026-12-09 第三十二轮）

### 71.1 需求

issue #33：模拟页退出时弹窗选择是否杀掉 LSPosed 作用域进程，避免停止模拟后目标 App 还活着、
真实定位一恢复就被它看到坐标从模拟点跳回真实点（“瞬移”）；首页 diag 同时提供强制停止 / 启动作用域应用；
模拟开始后提供一键打开目标应用。

### 71.2 实现

- 新增 `xposed/ScopeProcessController.kt`：`forceStop` 走 `su -c am force-stop` 批量杀进程，
  无 root 时降级 `ActivityManager.killBackgroundProcesses` 并如实返回“前台可能仍在运行”；
  `launch` 走 `PackageManager.getLaunchIntentForPackage`，无 launcher 时回退 root `monkey -p`。
  包名先过 `[A-Za-z0-9._]` 白名单再拼 shell，非法项跳过。
- Manifest：新增 `KILL_BACKGROUND_PROCESSES`（降级通道）；`<queries>` 增加 MAIN/LAUNCHER intent，
  自定义作用域包名也能被 `getLaunchIntentForPackage` 解析，不申请 QUERY_ALL_PACKAGES。
- 三套首页（MIUIX / MD3E / COUI）都加「作用域进程」卡：
  - 「强制停止作用域应用」：结束全部生效目标，需 root；
  - 「启动作用域应用」：优先云职体育，否则取第一个可启动目标。
- 三套模拟页在 `running || paused` 时显示「打开目标应用」：模拟跑起来后再拉起目标，才能读到模拟位置。
- 停止/退出统一走 `requestStop(exitAfter)`：
  - 点「停止模拟」→ 弹窗选「结束进程并停止」或「仅停止模拟」；
  - 返回/退出模拟页 → 弹窗选「结束进程并退出」或「仅停止退出」；
  - 点遮罩 = 取消，留在模拟页。
- 顺序固定为：先 `forceStop`（await 完成后）再 `onStop`。反过来的话，服务先 unregister，
  目标 App 会先拿到真实坐标，杀进程已经来不及。

### 71.3 边界

- 无 root：只能结束目标 App 的后台进程；前台进程杀不掉，弹窗和 Toast 都明确说明降级。
- 作用域为空：弹窗仍可退出，Toast 提示先去 设置 → 注入作用域 勾选目标。
- 目标未安装 / 没有 launcher activity：停止照常（`am force-stop` 不要求包可见），启动会返回失败原因。

### 71.4 验收

- 运行中在模拟页点停止 / 返回：弹窗出现；选「结束进程」后目标 App 进程消失，再启动时从真实位置开始，
  不会出现模拟点 → 真实点的坐标跳变。
- 选「仅停止」：模拟服务停止，页面行为与旧版一致。
- 首页「作用域进程」卡能停止全部目标、能拉起主目标；作用域为空时按钮置灰并给出提示。
- 模拟运行中「打开目标应用」可见；未启动时不显示，避免打开后看到真实定位误判模拟失效。

## 72. 关于页新增四份法律文档（2026-12-10 第三十三轮）

用户给的参考截图是一页只有四行的「用户协议 / 免责声明 / 隐私政策 / 开源代码声明」，
要求手机端关于页按这个口径补齐。落点是**三套主题的关于页各加一组「法律信息」**，
点行进入全文页；四份文档共用一份内容真源，排版各走自己的规范，不跨体系混搭。

### 72.1 内容真源

- 新增 `app/src/main/kotlin/com/ghostrun/app/ui/common/LegalDocuments.kt`：
  `GhostRunLegal` 持有四份 `LegalDocument`（id / title / summary / updated / blocks），
  内容块只有 `Heading` / `Paragraph` / `Bullets` 三种。id 固定为 terms、disclaimer、
  privacy、opensource。
- 文案口径按应用现状写：本地优先、无账号、无统计上报；GPL-3.0 与上游来源；
  Root + LSPosed 风险；高德地图是唯一网络访问；权限逐条对应 AndroidManifest。
- 「关于」页的四行直接遍历 `GhostRunLegal.documents` 生成，改文案只动这个文件。

### 72.2 三套主题的入口与全文页

- **Miuix**：`MiuixAboutScreen` 新增「法律信息」玻璃卡；新增路由
  `MiuixRoute.AboutDoc(docId)`，全文页复用 `MiuixTabPage`（Glass 顶栏 + OS4 渐变模糊带）
  与 `MiuixLegalDocScreen` 正文。
- **MD3E**：关于页（设置阶段 6）新增「法律信息」卡；全文页占设置阶段 12–15，
  复用 `M3eSubPage` 外壳与 `M3eLegalDocContent`。
- **COUI**：关于页新增 `Group("法律信息")`；全文页占设置阶段 12–15，
  复用 `CouiSettingsSubPage`，正文全部走 `CouiText` 的 ItemTitle / ItemSummary / GroupFooter。
- 三处返回栈一致：全文页返回 → 关于页（不是设置首页）。Miuix 由 nav 栈 pop，
  MD3E / COUI 在 `popBack()` 里把阶段 12–15 映射回阶段 6。

### 72.3 排版与验收

- 全文页不重复标题：标题在顶栏。Miuix 顶栏副标题已显示「最后更新 2026-12-10」，
  正文直接从第一章开始；MD3E / COUI 顶栏无副标题，正文第一行放「最后更新：2026-12-10」。
- 章节标题 16–17sp SemiBold；正文 14sp / 23sp 行高；项目符号 6–8dp 悬挂缩进。
- 全文页使用独立 ScrollState（MD3E 不再复用设置子页共享的 `subPageScrollState`），
  从滚动过的关于页进入时正文仍从顶部开始，返回后关于页保留原来的滚动位置。
- 验收：三套主题关于页都能看到四行；点任一行进入全文页，手势返回与顶栏返回都回到
  关于页；release arm64-v8a 构建通过。

## 73. 手机与电脑配对（2026-12-10 第三十四轮，PR-C1）

### 73.1 范围

- 只做配对通道：局域网地址、一次性 6 位配对码、长期令牌、连接自测。
- 不做路线 / 参数同步（PR-C2 接在同一个通道上），也不开放远程控制。

### 73.2 电脑端（启动器）

- 设置页新增「手机连接」卡，一行入口进入独立 `SyncScreen`；主界面布局不动。
- 页面内容：电脑地址（可复制）、6 位配对码（大字 + 剩余时间 + 刷新）、已配对设备（名字 / 时间 / 解除）、三步使用说明。
- 服务只在页面存活：进入才 bind 端口（默认 8790），返回或退出立即关闭；配对码 5 分钟、错 3 次失效。
- 找不到局域网 IPv4 时在地址卡上方给错误色提示，但仍显示 127.0.0.1 便于自测。

### 73.3 手机端（三套主题）

- **Miuix**：设置 stage 12；入口卡放在「备份与恢复」上方；表单用 `TextField` + `MiuixOs4Button`，状态行沿用 `MiuixTheme` 的 primary / error。
- **MD3E**：设置 stage 16；入口在「关于 / 引导」分段组第 2 格；表单 `OutlinedTextField` + `M3ePillButton`，已配对状态用 `M3eSegmentedGroup`。
- **COUI**：设置 stage 16；入口放在「引导」Group 第一项；表单 `OutlinedTextField` + `CouiPrimaryButton`，状态行 `CouiText` ItemSummary。
- 三种状态：未配对（两个输入框 + 配对按钮）、配对中（按钮禁用）、已配对（摘要 + 测试连接 + 断开配对）。
- 错误统一从 `PairingState.message` 出一行文案：地址格式、连不上、配对码错（带剩余次数）、令牌失效。

### 73.4 验收

- 同一 Wi-Fi：电脑进入「手机连接」→ 手机填地址 + 码 → 「配对成功」，点「测试连接」返回电脑上的路线条数。
- 输错 3 次：电脑端配对码自动失效，手机提示刷新配对码。
- 离开电脑页面：端口关闭；再次进入生成新码，已配对设备的令牌仍有效（C2 会用到）。


## 74. 开屏开场动画（移植自 SukiSU Nova，2026-12-12）

- **两段式结构**：
  1. **Android 12+ 系统 SplashScreen**（原生 `android:windowSplashScreen*` 属性 + `ic_launcher_splash` AVD，`600ms`）：图标主体按 Emphasized Decelerate 曲线（`M 0.0,0.0 C 0.05,0.7 0.1,1.0 1.0,1.0`）在 `480ms` 内从 `scale 0.78 → 1.0` 伴随轻微上浮（`translateY 1.125 → 0.0`）入场；浅色底 `#FFF7F7F7`，暗色底 `#FF000000`（分别在 `values/themes.xml` 与 `values-night/themes.xml`）。
  2. **Compose 全屏开场覆盖层 `GhostSplashOverlay`**：
     - 居中 `88dp` 圆角卡片（圆角 `24dp`、阴影 `12dp`、底色 `iconContainerColor`）内嵌 `76dp` 应用图标（圆角 `20dp`）；入场：`alpha 0 → 1`（`320ms` `FastOutSlowInEasing`）+ `scale 0.72 → 1.0`（`spring(dampingRatio = 0.75f, stiffness = 200f)`）。
     - 主标题 `GhostRun`（`22sp` `SemiBold`，`letterSpacing = -0.3sp`）+ 副标题「虚拟定位与步频模拟」（`12sp` `Normal`，`55%` 透明度），`delay 180ms` 后 `400ms` 淡入。
     - 底部标语「把跑步变成一段可编排的轨迹」（`11sp` `Normal`，`35%` 透明度），`delay 260ms` 后 `450ms` 淡入。
     - 停留 `850ms` 后退场：`fadeOut(360ms)` + `scaleOut(targetScale = 1.05f, 360ms)`，结束后从组合树移除。
- **三套皮肤配色对齐**：
  - **Miuix**：`MiuixTheme.colorScheme.surface` / `surfaceContainer` / `onSurface`（随 `ThemeController` 响应浅/深/Monet/种子色）。
  - **MD3E**：`MaterialTheme.colorScheme.background` / `surfaceContainer` / `onBackground`（随 `M3eTheme` 响应浅/深/AMOLED/Monet/种子色）。
  - **COUI**：`CouiTheme.colorScheme.background` / `surface` / `onSurface`（随 `CouiTheme` 响应浅/深色）。
- **§28 / §59 兼容性**：底层 OOBE / 主壳始终保持 100% 不透明，仅顶层 `GhostSplashOverlay` 单层退场，不会透出窗口黑底。
- **触发与跳过规则**：
  - 每次冷启动 / Activity 新建播放（含首次安装进入 OOBE 前）；
  - 从实况/常驻通知点击直达模拟页（`EXTRA_OPEN_SIMULATE` 且非 OOBE）时自动跳过；播放中途收到通知意图也会立即收起；
  - 屏幕旋转、配置变更、深浅色/皮肤切换、后台切回前台不重播（`rememberSaveable`）；不额外增加设置开关。
- **涉及文件**：`res/interpolator/interpolator_splash_main.xml`、`res/animator/anim_splash_main.xml`、`res/drawable/ic_launcher_splash_vector.xml`、`res/drawable/ic_launcher_splash.xml`、`res/values/themes.xml`、`res/values-night/themes.xml`、`res/values/strings.xml`、`ui/splash/GhostSplashOverlay.kt`、`MainActivity.kt`、`ui/GhostRunRoot.kt`、`GhostSplashPolicyTest.kt`。
- **验收口径**：`build.cmd check` 全绿；`build.cmd release-v8a` 构建成功且 `ic_launcher_splash` 未被 `shrinkResources` 误裁。

## 75. 地图页提示条位置（2026-12-13）

- **现象**：路线编辑页「高德 Key 验证通过」提示悬在屏幕中下部，挡住轨迹；模拟页同款提示被底部参数面板压住。
- **根因**：`TrackMapView` 的提示固定 `padding(bottom = 340/360dp)`，按「最高面板」猜位置；编辑页面板较矮时提示悬在屏幕中央，模拟页面板更高时提示被完全盖住。
- **规范**：地图页提示条一律贴在**当前页面底部面板上方 8dp**，位置由页面实测传入，不再写死 dp。
  - `TrackMapView(bottomPanelHeight = …)`：页面在底部面板外层（`padding(12.dp)` 之前）用 `onSizeChanged` 实测整体高度并回传；0 表示没有底部面板（提示贴底 8dp）。
  - Miuix / MD3E / COUI 三套主题共用同一规则：`MiuixMapToast` / `M3SnackbarHost` / `CouiMapNotice` 都用 `bottomPanelHeight + 8.dp`。
- **覆盖页面**：Miuix 路线编辑 / 模拟 / 录制、MD3E 路线编辑 / 模拟 / 录制、COUI 路线编辑 / 模拟 / 录制。
- **验收**：编辑页提示落在底部操作面板上沿之上，不遮轨迹中心；模拟页提示完整可见，不被参数面板覆盖。

## 76. 设置页信息架构（2026-12-13）

三套主题共用同一套一级分组与二级页职责，禁止各自加塞：

| 一级分组 | 二级入口 |
| --- | --- |
| 模拟 | 配速 / 心率 / 定位信号拟真 |
| 隐蔽性 | 反检测（WiFi 策略 + Wi-Fi/基站环境伪装 + 环境采集 + 出口 IP）/ 应用隐身（最近任务不显示）/ 注入与自动化（Xposed 直注 + 外部广播）/ 性能与悬浮球（低性能模式 + 悬浮球） |
| 应用与数据 | 目标应用管理 / 通知 / 外观 / 地图与高德 Key / 与电脑连接 / 备份与恢复 |
| 其他 | 首次启动引导 / 关于 |

- 不再保留独立的「反检测（WiFi）」与杂物间式的「隐身」页；低性能模式、悬浮球从隐身页移出。
- 反检测页的「模拟时 WiFi」与「Wi-Fi / 基站环境伪装」统一用**下拉单选**（点行弹选项），不出现「点击循环切换」这种隐式交互；环境伪装的三个选项固定为「关闭 / 清空致盲 / 真实快照回放」。
- 应用隐身只保留「最近任务不显示」一个开关；「应用图标伪装」（切换桌面图标别名）已下线，三套主题都不再展示该入口。
- 新增设置项必须三端同步落地（Miuix / MD3E / COUI），按职责归入对应二级页，不允许只加在一套主题里。
- stage 编号：Miuix 1–14（13 注入与自动化、14 性能与悬浮球）；MD3E / COUI 用 17、18 保留给注入与性能，法律文档继续占 12–15。

## 77. 地图跟随取景避让底部面板（2026-12-14）

- **现象**：路线模拟页，**轨迹线被不透明的底部玻璃面板盖住**（实机录屏 + 截图反馈「地图的路线被挡住了」）；未启动时整条跑道下缘压在面板上沿，跑起来后前方路线也贴着面板。
- **根因**（两层）：
  1. 地图 `WebView` 铺满整屏，跟随/居中走 `camera.move → moveCamera()`，只 `setCenter`（`map-core.js` / `map-leaflet.js`），把目标点放在**整屏竖直中心**；`bottomPanelHeight` 此前只用于提示条定位（§75），完全没参与取景。
  2. 更重要的是「全览」这条路：没有镜头点时只把**起点**居中在 zoom 16，路线其余部分向四面铺开——所以哪怕避开面板，跑道下缘照样被压住。
- **规范**：带底部面板的地图页，取景一律按**可视带**摆，不按整屏摆：
  - 可视带 = 「顶栏下沿 → 底部面板上沿」。`TrackMapView` 用 `onSizeChanged` 拿地图高，配 `bottomPanelHeight` 与常量 `CAMERA_TOP_INSET_DP`(140dp，顶栏玻璃卡高度；模拟页实测约 135dp、编辑页带搜索行约 167dp) 组成 `CameraBand`。
  - **单位必须是 dp，不是设备像素**：地图 `WebView` 的视口是 `width=device-width, initial-scale=1`，里面 1 CSS px == 1dp。`CameraBand` 全程用 dp 计算，直接下发给 JS；此前用 `LocalDensity` 折成设备像素再发，JS 拿它跟容器的 CSS px 比，差值正好是 density（常见 2.75 倍）——可用高度算成负数、镜头被推出去十几公里，整条路线跑出屏幕（「路线又看不到了」的直接原因）。
  - **跟随 / 居中**：定位点放在可视带高度的 `CAMERA_POINT_BAND_FRACTION`（现 0.3）处，`CameraBand.centerOffsetDp()` 给出相机中心要南移的 dp。要再上/下只改这一个常量。
  - **全览**（无镜头点、路线第一次出现）：不再「起点居中」，改为**整条路线装进可视带**——`camera.fit` 由 `map-core.js` 统一算：按「米/CSS px」的分辨率取横纵两向都能装下的缩放，再把 bbox 中心对到可视带正中（相机中心南移 `offsetPx`）。
  - **缩放与位移都用引擎实测分辨率，不用绝对 zoom**：高德与 Leaflet 的 zoom 刻度不是同一个比例尺（同一数字可能差一倍）。引擎暴露 `view()`：用容器中心与中心下方 1px 的投影距离反推「1 CSS px 多少米」，core 用 `needRes` 与它的比值求 zoom 增量、用该分辨率折纬度偏移。引擎只暴露 `size()` / `view()`，不提供 `fitView`。
  - **offsetPx 必须在 core 里落到 center 上**：`camera.move` 的 `offsetPx` 曾只传给引擎、core 又没透传，跟随避让等于空转；现在 core 先算位移再调引擎，引擎的 `moveCamera` 只负责落点。
  - 也不用 `panBy`：其 y 正负号两引擎相反，且会在动画后再补一次跳变。
  - **面板高度变化必须重取景**：`RenderState.lastBand` 记住上一次的可视带，首帧面板还没量出来（0dp）、面板展开收起、横竖屏切换都会触发重新 fit/居中；否则第一次用 0 避让算出来的镜头会一直留着。
  - 三套主题（Miuix / MD3E / COUI）的模拟 / 编辑 / 录制页共用同一机制：无底部面板时 `bottomPanelHeight = 0` → 不避让，行为与旧版一致。
- **涉及文件**：`ui/map/TrackMapView.kt`（`CameraBand`、`CAMERA_TOP_INSET_DP`、`CAMERA_POINT_BAND_FRACTION`、`renderCamera`、`MapBridge.fitCamera/moveCamera`、`locateHere`）、`assets/map/map-core.js`（`fitCamera` 自算取景、`view()`/`size()`、`shiftCenterForPanel` 收敛到 core）、`assets/map/map-leaflet.js`。
- **验收**：
  - `build.cmd` 绿；数值校验（CSS px = dp）：873dp 高、面板 480dp、顶栏 140dp、gap 36 → 可用区 176~357dp，800m 跑道（约 366×293m）在 zoom 16 下 198×159px，完整落在带内，取景中心 266dp（正是可视带中心）。
  - **真机复核**：未启动时整条跑道（含起终点）都在面板上方；跑起来后定位点与前方路线不被面板压住；缩放控件（§576）仍可见。两引擎（高德 / 免 Key 兜底）各看一次，取景应一致。

## 78. 窄屏 / 大字号下的胶囊截断（2026-12-14）

- **现象**（360dp 实机截图，Miuix）：路线编辑页副标题被截成「标准 800m 跑道 · 0.80 km · 253…」；底部动作行的「示例」被挤出面板，只剩半个「例」；模拟页配速预设「轻松跑 6'00"」被裁成「轻松跑 6'0」。
- **根因**：
  - 编辑页副标题 `maxLines = 1`，且尾部又拼了「· 闭环」；360dp 下标题列只有约 184dp，放不下「名称 · 距离 · 点数 · 闭环」。闭环状态底部胶囊本来就在显示，信息重复。
  - 编辑页动作行是「两枚 40dp 图标 + `Spacer(weight)` + 三枚固定 `minWidth`（64/76/68dp）胶囊」：360dp 下面板内宽约 312dp，按序测量到「示例」时只剩约 44dp，`MiuixOs4Pill` 的 `TextOverflow.Clip` 直接切掉半个字。
  - 模拟页三枚配速胶囊用 `weight(1f)` 等分，每枚约 100dp；「轻松跑 6'00"」内容约 120dp，同样被 `Clip` 硬裁。
- **规范**：
  - 动作胶囊不再写死 `minWidth`；撤销 / 清空之后的三枚胶囊改 `FlowRow(Modifier.weight(1f), spacedBy(8dp, Alignment.End))`：单行时仍右对齐，放不下自动换行，不再切字。
  - `MiuixOs4Pill` 增加 `horizontalPadding`（默认 16dp）；「加密 / 圆角 / 平滑 / 简化 / 贴路」五枚等分胶囊显式传 10dp，避免 16dp 内边距把两字顶到边框。
  - 配速预设改 `FlowRow`（6dp 间距），按内容宽度排布；宽屏三枚并排，窄屏 / 大字号自动换行。
  - 编辑页副标题去掉重复的「· 闭环」，`maxLines = 2`；闭环状态只由底部胶囊表达。
- **原则**：胶囊文字禁止用 `Clip` 硬裁；窄屏优先换行 / 收内边距，不缩字号、不改文案。
- **涉及文件**：`ui/miuix/MiuixOs4.kt`、`ui/miuix/MiuixRouteScreens.kt`、`ui/miuix/MiuixSimulateScreen.kt`。
- **验收**：360dp 设备（含系统大字号）上，编辑页副标题完整显示「名称 · 0.80 km · 253 点」，「手绘 / 已闭环 / 示例」三枚胶囊完整；模拟页三枚预设完整显示「轻松跑 6'00"」。

## 79. 应用内显示大小 / 字体大小（2026-12-14）

- **背景**：用户在另一台 360dp 设备上遇到文字被截断（§78），提出「能不能在引导页就加一个显示大小的设置项，比如 DPI 与字体大小」。目标不只是救那一台设备，而是让首次启动就能把界面调到合适比例。
- **决策：不改系统 DPI**。改系统 `density` 需要 `WRITE_SECURE_SETTINGS` / root，影响整机 UI 和其他 App，回滚也麻烦；改为**应用内缩放**：只覆盖 GhostRun 自己的 `LocalDensity`，系统字号 / 屏幕密度仍然照常生效，两者是相乘关系。
- **语义**：
  - `显示大小` 改 `density`（dp）：控件、间距、图标一起缩放，等同 Android「显示大小」。
  - `字体大小` 改 `fontScale`（sp）：只放大文字，不改控件尺寸，等同 Android「字体大小」。
  - 各四档：小 `0.85×` / 标准 `1.0×` / 大 `1.15×` / 特大 `1.30×`；默认标准。
  - 应用位置：根组合 `GhostRunRoot` 在 OOBE / 三套主壳外统一包一层 `CompositionLocalProvider(LocalDensity provides ...)`，所以引导页、主界面、弹窗、设置页同时生效，不区分主题。
- **入口**：
  - OOBE 欢迎页顶部固定区：`显示大小` / `字体大小` 两行步进器（`−  档位  +`）。放顶部而不是底部，是为了系统字号已经把欢迎页撑坏时，调节入口本身仍然点得到；用步进而不是四枚并排胶囊，窄屏下不会自己挤爆。
  - 设置 → 外观：两个选择行，与 OOBE 共用 `DisplayScale` 的档位与文案。
  - 三套主题（Miuix / MD3E / COUI）各自用本体系组件实现，档位语义与默认值完全一致。
- **持久化**：`SettingsStore` 新增 `ui_scale` / `font_scale`；属于设备级显示偏好，和 `ui_theme` 一样**不进备份、不随恢复覆盖、不随重置设置清除**——另一台机器的字号习惯不应该被带过来。
- **涉及文件**：`data/SettingsStore.kt`、`MainUiState.kt`、`MainViewModel.kt`、`data/BackupStore.kt`、`ui/GhostRunRoot.kt`、`ui/common/DisplayScale.kt`、`ui/oobe/{OobeScreen,MiuixOobeContent,M3eOobeContent}.kt`、`ui/coui/CouiOobeContent.kt`、`ui/{miuix,m3e,coui}/*SettingsScreen.kt`、`ui/{miuix,m3e,coui}/*MainScreen.kt`。
- **验收**：
  - 360dp 设备 + 系统特大字号：OOBE 欢迎页能直接调小一档，主界面文字不再截断；切到 `1.30×` 后布局仍可滚动、不出现负宽 / 崩溃。
  - 三套主题切换后档位保持一致；重启 App 后保留；备份恢复到另一台设备不改变本机档位。

## 80. MD3E / COUI 配速预设不再等分（2026-12-14）

- **背景**：§78 只收了 Miuix 侧的胶囊截断。MD3E 的 `M3eSpeedPresets`（`ui/RouteFlowScreens.kt`）与 COUI 的 `CouiSpeedPresets`（`ui/coui/CouiRouteSimulateScreen.kt`）仍是 `Row` + `Modifier.weight(1f)` 三等分：360dp 下每枚约 100dp，「轻松跑 6'00"」约需 120dp，照旧会被裁成「轻松跑 6'0」；应用内 `1.15×` / `1.30×` 放大后更明显。
- **规范**：两处统一改 `FlowRow`，间距 6dp（MD3E 用 `M3eSpace.d6`），胶囊按文字宽度测量，不再挂 `weight`：
  - 宽屏三枚并排、左侧自然留白；
  - 窄屏 / 系统大字号 / 应用内大档位放不下时自动换行，不缩字号、不改文案、不硬裁。
- **组件**：MD3E 继续用 Material3 `FilterChip`（`RoundedCornerShape(M3eRadius.chip)`），COUI 继续用 `CouiSecondaryButton`，不跨体系借组件。
- **涉及文件**：`ui/RouteFlowScreens.kt`、`ui/coui/CouiRouteSimulateScreen.kt`。
- **验收**：360dp 设备在标准档、1.15×、1.30× 下，MD3E / COUI 模拟页三枚预设均完整显示「慢走」「轻松跑 6'00"」「体测 4'30"」；换行后不压住速度滑条。
- **范围备注**：MD3E / COUI 编辑页底部动作行仍按权重分配，本轮未动；如再遇截断，按同一原则改 `FlowRow`。

## 81. 设置分类统一「外观」+ 电脑端同语义缩放（2026-12-14）

- **背景**：§79 把显示 / 字体大小放进了设置，但 Miuix、MD3E 的分类实际仍叫「主题设置」，只有 COUI 叫「外观」；回复与文档写成「设置 → 外观」，用户按字面找不到。电脑端此前没有这组设置，OOBE 也没有入口。
- **命名统一**：三套主题的设置分类一律叫「外观」，副标题统一为「界面风格、显示大小、主题色与配色」（COUI 按自身文案略作「主题明暗配色」）。MD3E 的子页标题同步改「外观」。功能位置不变，不改 `AppearanceSection` 内部结构。
- **电脑端语义对齐**：
  - 新增 `editor/.../launcher/DisplayScale.kt`，与 Android 共用四档 `0.85 / 1.0 / 1.15 / 1.30` 与同一套文案。
  - `LauncherSettings` 持久化 `uiScale` / `fontScale`，`LauncherController` 提供 setter；与 Android 一样属于设备级偏好，不进桌面备份。
  - 根组合套 `LocalDensity(density * uiScale, fontScale * fontScale)`，窗口尺寸按 `420×640 × uiScale` 同比放大并居中；`effectiveUiScale` 会把档位收敛到当前屏幕放得下的上限，避免 150% 缩放的 1080p 笔记本上把底部按钮推出屏幕。
  - 设置页在「界面语言」之后新增「外观」段，两行步进器；OOBE 欢迎页顶部同样两行步进器，选择值在完成引导时落盘，**不在 OOBE 内实时缩放**——OOBE 是固定 420×640 的绝对定位版式，实时缩放会裁切。
- **手机端 OOBE 的入口事实**：三套 Android OOBE 欢迎页顶部都已有这组步进器（Miuix `StartupPage`、MD3E `WelcomePage`、COUI `WelcomePage`）。OOBE 默认只在首次启动出现；已完成的设备要从「设置 → 其他 → 首次启动引导」重入，才能看到欢迎页顶部这两行。
- **涉及文件**：`ui/miuix/MiuixSettingsScreen.kt`、`ui/m3e/M3eSettingsScreen.kt`、`ui/coui/CouiSettingsScreen.kt`；`editor/.../launcher/{DisplayScale,LauncherSettings,LauncherController,LauncherUi,OobeScreen}.kt`。
- **验收**：三套主题设置首屏都能看到「外观」；Windows 安装版设置页改档位后窗口与内容同步缩放、重启保留；OOBE 欢迎页在 420×640 窗口内两行步进器不被裁切。

## 82. 环境锚点解耦到路线（#161，2026-12-21）

- **背景**：旧版「拟真基站 / Wi-Fi AP」是设置页手动采集的全局单点文件，且 `CellIdentity` 字段不全，回放时实际仍是全盲。新模型把环境快照绑定到路线航点，随路线多点采集与回放。
- **入口与交互**：
  - 设置页移除「一键采集当前环境」，改为「录制时采集环境锚点」开关；说明文案明确约每 100 m 或 30 s 采样一次、锚点仅存本机路线，导出/分享可剥离。
  - 录制保存弹窗在环境锚点数 > 0 时显示数量与隐私提示。
  - 三套主题（Miuix / MD3E / COUI）路线编辑页新增「环境锚点」入口与弹窗/面板：展示锚点数量摘要、隐私说明、最近航点重采当前环境、清除全部锚点（可撤销）。
  - 贴路、加密、圆角、简化等重算几何的操作会把原航点上的锚点迁移到最近的新航点，不因改路线丢锚点。
  - 回放模式在没有锚点（或锚点过期 / 路线已切换）时自动回退清空致盲，模拟预检给出警告并引导实地录制；路线首尾闭环时按圈长复制锚点并在位置间插值，单侧信号按距离淡出 / 渐入。
- **导出剥离**：
  - Android 三套主题「备份与恢复」导出前可打开「导出时剥离环境锚点」，导出的备份不含 Wi-Fi / 基站快照，适合分享给他人。
  - 桌面编辑器顶部导出区提供「剥离锚点」勾选，导出全部 / 当前路线时通过 `stripEnv=1` 剥离；路线列表与统计面板显示环境锚点数量。
- **涉及文件**：`core/env/*`、`core/route/{Track,TrackLibrary,TrackRecorder,TrackGeometry}.kt`、`core/io/TrackJsonCodec.kt`、`core/sim/{SimulationPrecheck,SimStateProtocol}.kt`、`app/data/{EnvSnapshotStore,EnvAnchorOps,BackupStore,SettingsStore}.kt`、`app/xposed/{EnvPlaybackHooks,StealthHooks,GhostRunModule,XposedManager}.kt`、`app/provider/StepProvider.kt`、`app/service/{MockLocationService,RouteRecordingService}.kt`、三套主题的设置 / 编辑 / 录制 / 模拟 / 备份页、`editor/server/{EditorApiHandler,EditorApiServer}.kt`、`editor/frontend/{index.html,app.js}`。
- **验收**：core `manualTest` 覆盖锚点归一化、JSON / 下发协议往返与剥离、插值 / 淡出 / 闭环、采样节流、贴路迁移与无锚点预检警告；Android release 编译与桌面编辑器编译通过；无锚点回放在预检中有明确提示，导出可一键剥离。
