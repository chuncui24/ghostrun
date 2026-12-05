---
tags: [ghostroon, handoff, checklist]
project: GhostRun
round: 3
created: 2026-11-21
status: ready-to-paste
---

# GhostRun 完整交接清单（第三轮 · app 侧）

> **用法**：本文件整体复制给 app 侧新会话。它自包含，不依赖前两轮提示词；
> 需要细节时按「文档索引」跳转。所有内容截至 2026-11-21 实测核对过。

---

## 0. 30 秒上下文

**GhostRun** = 重写的模拟定位/路线跑步工具（原项目 [fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)，GPL-3.0，ZCShou/GoGoGo 的 fork）。用户 root，目标是通用工具，不绑特定学校 App。

修掉的原项目 6 个痛点：假步频、定位闪回/跳济南、必须手动选模拟位置 App、录制点落在 (0,0)、强绑百度地图+作者后端。

**三模块架构（已定，不再讨论）**：

| 模块 | 状态 | 说明 |
|---|---|---|
| `core` | ✅ 完成 | Kotlin/JVM 纯逻辑：坐标、轨迹、模拟、JSON。**143 测试** |
| `editor` | ✅ 完成 | 桌面路线编辑器（JavaFX 壳 + Web 前端，前后端分离）。**9 测试** |
| `app` | 🔨 骨架 | Android 端。**0 测试**，UI 是占位，本轮工作全在这里 |

**本轮唯一目标：把 `app` 的三块 UI 做出来，并补测试。**

---

## 1. 必读硬约束（违反会白干）

1. **坐标系三层，绝不混用**：
   - 地图展示 / 高德 SDK / 编辑器 API = **GCJ-02**
   - 磁盘存储 / `TrackJsonCodec` / 注入 `LocationManager` = **WGS-84**
   - 转换用 `core.geo.CoordTransform`（`wgs84ToGcj02` / `gcj02ToWgs84`，境外自动跳过）
2. **步频是第一性变量**：`v = cadence/60 × stride`。禁止"先定速度再编步频"。用 `SimulationConfig.speedForCadence()` / `cadenceForSpeed()`。
3. **绝不注入默认坐标**。没有有效路线时 `stopSelf()`，不许用济南或 (0,0) 兜底（原项目跳济南就是这么来的）。
4. **闭环轨迹**：`Track.simulationPoints()` 负责把首点接到末尾；`lengthMeters()` 和 `TrackSimulator` 内部都基于它。**不要自己另算一套点序列**，否则索引错位。
5. **注入必须用 WGS-84**，`TestProviderManager.buildLocation()` 的参数是 WGS-84。
6. **Provider 必须注销**：`onDestroy` 里 `unregister()`，否则下次 `addTestProvider` 因已存在而失败。
7. **构建只走 `build.cmd`**，绝不直接 `gradlew.bat`（JDK 25 不兼容）。见 §6。

---

## 2. app 模块现状（逐文件）

源码共 4 个 Kotlin 文件 + 1 个 Manifest + 4 个资源：

| 文件 | 行数 | 现状 |
|---|---|---|
| `GhostRunApp.kt` | 40 | ✅ Application，高德 SDK 隐私初始化（`updatePrivacyShow/Agree`），失败不崩 |
| `MainActivity.kt` | ~330 | ✅ 已展开：权限、路线状态、Service 启停、设置落盘、状态广播接收、进度轮询 |
| `location/TestProviderManager.kt` | 212 | ✅ 完成。register/unregister/`isGpsReady`/`hasMockPermission`/`buildLocation`/`inject` |
| `service/MockLocationService.kt` | 350 | ✅ 完成。前台服务、HandlerThread 引擎、SharedPreferences 进度落盘、START_STICKY 恢复、拒绝无路线注入 |
| `AndroidManifest.xml` | 72 | ✅ 14 项权限 + `MockLocationService`（`foregroundServiceType="location"`）+ 高德 `APSService` + `${AMAP_KEY}` 占位 |

**本轮新增的 UI 层（app/src/main/kotlin/com/ghostrun/app/）**：

| 文件 | 职责 |
|---|---|
| `ui/theme/Theme.kt` | `GhostRunTheme`：亮/暗色 Material3 包装 |
| `ui/MainScreen.kt` | 主界面骨架：权限门 → 画布 + 路线条 + Tab（模拟/设置） |
| `ui/RouteCanvas.kt` | Compose Canvas 投影画布，点击加点，闭环虚线，起终点圆点 |
| `ui/RouteInfoBar.kt` | 路线名/点数/长度、闭环开关、示例跑道、清空 |
| `ui/SimStatusCard.kt` | 运行状态、里程/步数/步频/圈数、启动/停止、模拟位置授权引导 |
| `ui/SettingsPanel.kt` | 配速模式、速度/步频/步幅、圈数/最大速度、GNSS 三个滑条 |
| `data/SettingsStore.kt` | SharedPreferences 读写 + `toSimulationConfig()`，key 与 Service 同名 |

**关键事实**：
- `app/src/test` 和 `app/src/androidTest` **都不存在**，测试源集为空。`build.gradle.kts` 已声明 `junit` + `kotlin-test-junit` 依赖，随时可写。
- 全模块 **0 个 TODO/FIXME** 注释。唯一的占位是 `MainActivity.kt:108` 的「地图容器与路线模拟将在下一步接入」。
- 依赖已齐：Compose BOM 2026.11.01 + material3 1.5.0（M3E 稳定版）、`material-icons-extended`、lifecycle-viewmodel-compose、高德 `3dmap-location-search` 合包、`:core`。
- `minSdk = 31`（Android 12），`targetSdk/compileSdk = 37`，Java 17。
- 签名：`keystore/ghost.jks`，debug/release 共用 `ghost` config，保证高德 Key 的 SHA1 一致。

### `MockLocationService` 对外接口（UI 要调的就是这些）

```kotlin
// 启动
Intent(context, MockLocationService::class.java).apply {
    action = MockLocationService.ACTION_START
    putExtra(MockLocationService.EXTRA_TRACK_JSON, TrackJsonCodec.encode(track))
    putExtra(MockLocationService.EXTRA_SPEED, 2.8)        // m/s
    putExtra(MockLocationService.EXTRA_MAX_SPEED, 0.0)     // 0 = 不限
    putExtra(MockLocationService.EXTRA_LOOPS, 1)
}
// 停止
Intent(...).apply { action = MockLocationService.ACTION_STOP }

// 持久化的 key（同名常量在 companion）
KEY_SPEED / KEY_MAX_SPEED / KEY_LOOPS / KEY_TRACK_JSON / KEY_DISTANCE / KEY_STEPS
```

**注意**：`EXTRA_TRACK_JSON` 传的是 `TrackJsonCodec.encode(track)` 的字符串，Service 内部 `decode`。**目前没有进度查询接口**——UI 要显示实时里程/步数，需要新增（binder 或广播），见 §3 待办 1.3。

---

## 3. 待办清单（按顺序做，可勾选）

### 1️⃣ 路线绘制 / 路线选择（优先级最高）

- [x] **1.1 地图容器**：~~`MainActivity` 里挂 `com.amap.api.maps.MapView`~~ → **本轮改为 Compose `Canvas` 投影画布**（`app/ui/RouteCanvas.kt`），理由：地图 SDK 生命周期转发 + GCJ-02 转换链路更复杂，先用零依赖画布把交互跑通，后续再决定是否换高德底图。
- [x] **1.2 路线来源**：A 方案落地。
  - [x] A. **内置 + 手绘**：`Track.loopAround()` 生成示例跑道（`MainActivity.loadSampleTrack`）；点击画布加点，形成 `Track`。
  - [ ] B. **导入**：从编辑器导出的 JSON 读入（`TrackJsonCodec.decodeFile`），走 SAF `ActivityResultContracts.OpenDocument`。
- [x] **1.3 路线展示**：`RouteCanvas` 画折线（WGS-84 直接投影，无需 GCJ-02 转换）。**闭环时首尾补一条半透明虚线**（`AMap.Polyline` 不自动闭合的坑在这里同样存在）。起终点用绿/红圆点，闭环时合并为一个绿点。
- [ ] **1.4 进度查询**：已加 **Service → UI 广播**（`ACTION_SIM_STATE`），但只在启动/停止/完成时发一次，不是每帧。要显示实时里程/步数还需要接 `Binder` 或每帧广播。

### 2️⃣ 模拟启动

- [x] **2.1 启动/停止按钮**：`SimStatusCard` 里两个按钮，调 `MainActivity.startSimulation/stopSimulation`。启动前校验 `track.isUsable()` 和 `checkMockPermission()`，不满足直接 return；按钮 `enabled` 也绑定了这两个条件。
- [x] **2.2 状态卡片**：`SimStatusCard` 显示 运行状态 / 里程 / 步数 / 步频 / 圈数。数据源目前是 **Service 广播**（只在启动/停止/完成时发一次）+ SharedPreferences 持久化值。实时刷新待 1.4 接上。
- [x] **2.3 权限引导**：`checkMockPermission()` 用 `AppOpsManager.OPSTR_MOCK_LOCATION` 判断；为 false 时卡片显示红字 + 「去授权」按钮，跳 `Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS`（失败退回应用详情页）。**原项目"必须手动选模拟位置 App"的痛点，系统限制绕不过，只能把引导做顺滑**。
- [ ] **2.4 通知交互**：点通知回 `MainActivity`（已有 `PendingIntent`），停止按钮走 `ACTION_STOP`。**通知本身未加停止按钮**，只有点通知回主页。

### 3️⃣ 设置页

- [x] **3.1 速度/步频**：`SettingsPanel` 里滑条用 `SimulationConfig.speedFromSlider()` / `sliderFromSpeed()`（非线性 1.6 次幂）。配速模式 `PacingMode.CADENCE / SPEED` 两个 FilterChip 切换。
- [x] **3.2 步频区间**：`baseCadenceSpm`（默认 172）、`strideMeters`（默认 0.85）各有独立滑条，改动实时反映到「推导速度」显示行。
- [x] **3.3 圈数 + 最大速度**：`loopCount`、`maxSpeedMps`（0 = 不限，滑条最左端）各有滑条。
- [x] **3.4 GNSS 参数**：`gnssSatelliteJitterRatio`、`pathJitterMeters`、`altitudeJitterMeters` 三个滑条。
- [x] **3.5 持久化**：`SettingsStore` 写 SharedPreferences，key 与 `MockLocationService` companion 里的 `KEY_SPEED/KEY_MAX_SPEED/KEY_LOOPS` 同名。**注意：Service 目前只读 speed/maxSpeed/loops 三个 key，其余参数（步频/步幅/GNSS 抖动等）尚未接入 Service，走 `SimulationConfig` 默认值。**

### 4️⃣ 测试（app 目前 0 个）

- [ ] `TestProviderManager` 的可测部分：`buildLocation()` 的字段完整性（WGS-84 数值、extras 含 `satellites/hdop/signalQuality/mock`）。**`register/inject` 需要真机或 Robolectric，先跳过**。
- [ ] `MockLocationService` 的 Intent 构造与 JSON 往返（`encode → Intent → decode`）。
- [ ] 设置页的参数换算（`speedFromSlider` 往返、步频↔速度互推）。
- [ ] 若引入 ViewModel：ViewModel 的状态机（启动/停止/错误三态）。

> 测试写在 `app/src/test/kotlin/...`。**注意**：Gradle 的 `:test` 任务在 Kotlin 2.4.x 下有 classpath bug，core/editor 模块用的是自定义 `manualTest` JavaExec 任务——**app 模块是否要复刻这套，做的时候再定**（先用普通 `./gradlew :app:testDebugUnitTest` 试，报错再抄 core 的写法）。

### 5️⃣ 真机验证（模拟器测不出来）

- [ ] 开发者选项 → 选择模拟位置应用 → GhostRun。
- [ ] 启动模拟，用第二款 App（如高德/微信位置共享）验证位置真的在动。
- [ ] **杀进程再重启**，验证从上次进度继续、不跳济南。
- [ ] 撤销模拟位置权限，验证注入失败后服务优雅停止（不崩）。

### 6️⃣ 远期（不在本轮，只登记）

- [ ] Tauri 桌面壳：Rust 1.100.0 已装，**Node.js 未装**，是否做**未决定**。
- [ ] Debian 移植：代码零平台依赖，未实测。步骤见 `build-and-config.md`（apt 装 openjdk-21-jre、OpenJFX classifier `win`→`linux`、`build.cmd` 换 shell）。

---

## 4. Sub-agent 使用策略（本轮强制）

> **背景**：上一个 app 侧会话因为自己跑大输出工具调用（读大文件、grep 全仓、跑构建）把上下文撑爆，最终失败。
> **规则：凡是可能输出较多结果的工具调用，优先委派给 sub-agent，主会话只收摘要。**

### 4.1 必须委派的场景

| 场景 | 怎么做 |
|---|---|
| **读不认识的大文件**（> 300 行） | 不要自己读。发 sub-agent，prompt 里写明"只返回：类名/函数签名/关键常量，不要贴代码体" |
| **全仓/多文件 grep** | 自己先收窄到单文件；确实要跨文件就给 sub-agent，要 `files_with_matches` 模式而非 `content` |
| **跑构建 / 跑测试** | 委派 sub-agent 跑 `build.cmd`，只要它返回 `BUILD SUCCESSFUL/FAILED` + 失败的前 30 行。**构建输出动辄几百行，绝对不能进主上下文** |
| **调研外部依赖**（高德 SDK 文档、Compose API 用法） | 委派，只要结论 + 官方文档 URL |
| **写完一个模块后的自查** | 委派 sub-agent 做 review，返回"问题清单"而非"改好的代码" |

### 4.2 不要委派的场景

- **写代码**：sub-agent 没有你的上下文，写出来的东西要重看一遍，不如自己写。
- **改 1~2 个已知文件的已知行**：`edit` 工具一次就够，委派反而慢。
- **需要跨步骤决策的**（比如"这个 API 该不该加"）：主会话自己判断。

### 4.3 sub-agent prompt 模板

```
你在 <任务>。工作目录 D:\Agent_All\DSH_Tinker_折腾。

硬性要求：
1. 输出较大的工具调用（读文件/grep/glob）先收窄范围；单文件 > 300 行只读
   需要的行段或用 grep 抓声明行，禁止 dump 全文。
2. 只返回结论和事实，不贴大段代码。
3. 每条结论标注来源（文件:行）。

任务：
<具体 1、2、3...>

输出格式：Markdown，分节。
```

### 4.4 主会话自己做的事

- 组装 sub-agent 的结果成最终交付物。
- 决策、架构判断、写核心代码。
- 每完成一个勾选项就更新本清单的勾选状态（**改这份文件，别另开一份**）。

---

## 5. 构建与验证命令

```bat
:: 编译 + 全部测试（唯一入口，永远用这个）
.\build.cmd check

:: 只跑 core 测试
.\build.cmd :core:test

:: 打 Android APK
.\build.cmd assembleDebug

:: 起编辑器（调试地图用）
.\build.cmd runEditor
```

**构建失败的排查顺序**（先按这个查，别乱试）：

1. 报 `25.0.4.1` 这种版本号错误 → JDK 不对。`build.cmd` 已钉死 `D:\AndroidToolchain\jdk21`，确认没绕过它直接调 `gradlew.bat`。
2. 报 Gradle `.lck` **拒绝访问** → **不是锁文件问题**，是有僵尸 daemon 占着。执行：
   ```powershell
   Get-Process java -ErrorAction SilentlyContinue | Stop-Process -Force
   ```
   然后重跑。**不要去删 `.lck` 文件**（删了也没用，还会破坏状态）。
3. Lint 报 `WrongConstant` → 常量必须写字面量，不能用 Kotlin 条件表达式包着（Lint 追不到）。参考 `TestProviderManager.addProviderS()` 的写法。
4. 路径含中文「折腾」报错 → `gradle.properties` 已有 `android.overridePathCheck=true`，别删。

**当前基线**（2026-11-21 实测）：`BUILD SUCCESSFUL`，core **143** 测试 + editor **9** 测试全过，Lint **0 error**。

---

## 6. 已知坑清单（app 侧会撞上的）

1. **`AMap.Polyline` 不自动闭合**。开环轨迹看起来"没闭合"是因为前端没画首尾段。做法：额外画一条 `[last, first]` 的半透明虚线（编辑器 `app.js` 的 `drawTrack()` 有现成写法可抄）。
2. **`AMapLocationClient.onDestroy()` 是实例方法，不是静态方法**。别写 `AMapLocationClient.onDestroy()`。
3. **`Location.bearing/speed/accuracy` 是 `Float` 不是 `Double`**，赋值要 `.toFloat()`。
4. **`WebView` 构造函数不接 Context 参数**（编辑器踩过，app 若用 WebView 注意）。
5. **AGP 9 已自动创建 debug 签名配置**，`signingConfigs { create("debug") }` 会冲突，用别的名字（项目里用 `ghost`）。且 `signingConfigs` 块必须写在 `buildTypes` 之前。
6. **`org.gradle.java.home` 在 `gradle.properties` 里反斜杠/冒号要转义**：`D\\:/AndroidToolchain/jdk21`。
7. **工作区路径含中文**，必须保留 `android.overridePathCheck=true`。
8. **不要在 `onTerminate` 里销毁高德 SDK**，`AMapLocationClient.onDestroy()` 是实例方法且 SDK 自管生命周期。
9. **Service 里 `stopSelf()` 后仍要 `return START_NOT_STICKY`**，否则系统重启时又会走一遍恢复逻辑。
10. **新增测试类不会自动进测试任务**（core/editor 的 `manualTest` 是手工 `args(...)` 列的）。app 若复刻这套，新测试类要手动加进去。

---

## 7. 文档索引（都在 Obsidian vault，`00-Inbox/`）

| 文件 | 用途 |
|---|---|
| **`HANDOFF-prompt-round3.md`**（本文件） | 当前交接，整体粘贴 |
| `HANDOFF-prompt.md` | 第一轮：项目背景、core/editor 完成内容 |
| `HANDOFF-prompt-round2.md` | 第二轮：TestProvider 改造 |
| `HANDOFF-notes.md` | 完整存档，14 章（§9 待办、§10 已知坑 15 条、§13 Gradle 锁故障证据链） |
| `research-fuckschoolrun.md` | 原项目 10 个问题 + 我们的对策 |
| `build-and-config.md` | 构建配置、Debian 移植步骤 |

项目内镜像：`D:\Agent_All\DSH_Tinker_折腾\docs\`（与 vault 同步）。

---

## 8. 一句话交接

> **core 和 editor 已完成并有测试，app 的路线画布 / 模拟启动 / 设置页三块 UI 已落地并编译通过（Build 2026-11-21 21:0x 实测：BUILD SUCCESSFUL，core 143 + editor 9 + Lint 0 error）。剩下的是：app 单元测试、导入编辑器 JSON、实时进度（Binder）、真机验证。凡是可能输出很多的工具调用（读大文件、grep 全仓、跑构建）都丢给 sub-agent，你只留结论。构建永远走 `build.cmd`，坐标永远分清 GCJ-02 和 WGS-84，永远不要注入默认坐标。**

---

## 9. 本轮（第四轮）实际落地记录

### 9.1 做了什么

1. **路线绘制**：`ui/RouteCanvas.kt` 用 Compose Canvas + 等距圆柱投影，把 WGS-84 直接画成米制平面。点击画布 = 加点（反投影回 WGS-84 用 `Geo.offset`，高纬不飘）。闭环时补一条半透明虚线（对应「`AMap.Polyline` 不自动闭合」那个坑）；起点绿点，开环时终点红点，闭环合并为一个点。
2. **模拟启动**：`ui/SimStatusCard.kt` + `MainActivity`。启动前两道闸：`track.isUsable()` 与 `checkMockPermission()`。Intent 走 `TrackJsonCodec.encode(track)`（WGS-84），四个 extra 全带。
3. **设置页**：`ui/SettingsPanel.kt` 六个滑条 + 配速模式二选一，速度滑条用 `speedFromSlider/sliderFromSpeed` 的 1.6 次幂曲线，改动即写 `SettingsStore`。
4. **状态回传**：Service 新增 `broadcastState()`（启动/停止/完成各发一次，不逐帧），UI 侧再加一个 `LaunchedEffect` 每 2 秒轮询 `KEY_DISTANCE/KEY_STEPS`。两者配合，不逐帧广播也不把主线程打满。
5. **Service 补漏**：`ACTION_START` 成功时把 `KEY_TRACK_JSON` 和 `KEY_RUNNING` 落盘——原来只写了一半，等于进程被杀后恢复不了路线。

### 9.2 构建期踩的坑（本轮新发现）

1. `GhostRunTheme` 在 `ui.theme` 包，`import com.ghostrun.app.ui.GhostRunTheme` 编译不过，必须 `com.ghostrun.app.ui.theme.GhostRunTheme`。
2. Compose `drawCircle(center = ...)` 只接 `Offset`，自定义投影类 `Proj` 要显式 `Offset(x, y)`。
3. 在 `main()` 之外用 `.\\build.cmd` 会被 MSYS bash 吃掉反斜杠，用 `cmd /c build.cmd ...`。
4. `TabRow` 和旧的 `Slider(value, onValueChange)` 重载在 material3 1.5.0 已 `@Deprecated`，只告警不报错，暂不换。

### 9.3 还没做的

- app 单元测试（仍是 0 个；`app/src/test` 目录都不存在）。
- 从编辑器导入 JSON（SAF `OpenDocument`）。
- 实时进度走 Binder（现在是 2 秒轮询，够用但不精细）。
- 真机验证（`TestProviderManager` 的 register/inject 只能真机测）。
- 通知栏加「停止」按钮。
---

## 10. 第五轮：「路径」页重构为核心页（2026-11-21）

### 10.1 为什么重构

用户明确要求：**「路径」页是核心，其他功能先在 app 里预留入口**。原来的「模拟 / 设置」两个 Tab 与新目标冲突，改成底部导航 + 核心页独立成一屏。

### 10.2 结构变化

| 项 | 改前 | 改后 |
|---|---|---|
| 导航 | 顶部 TabRow（模拟 / 设置） | 底部 NavigationBar：路径 / 模拟 / 工具 / 设置 |
| 路径页 | RouteCanvas + RouteInfoBar + Tab | 独立的 `ui/RouteDrawScreen.kt`（一屏内自洽） |
| 其他页 | 有真实内容 | `PlaceholderScreen` 明写「还在开发中」，不装作能用 |

### 10.3 路径页包含什么（自上而下）

1. **画布**（weight=1）：点画布加点、选中点高亮、空路线时给引导文案
2. **工具条**：撤销 / 清空 / 示例跑道 / 闭环开关
3. **点位列表**：每行 `#序号 纬度, 经度`，点一行选中，行尾「删」按钮
4. **轨迹处理**：加密 / 圆角 / 平滑 / 简化 四个按钮，各带一句「N → M 点」反馈
5. **模拟参数**：速度 / 步频 / 步幅 / 圈数 四个滑条 + 「推导速度」实时显示
6. **启停**：启动（`isUsable()` && 模拟位置权限双闸门）、停止
7. **授权引导**：未授权时红字 + 去授权按钮
8. **运行状态**：运行中时显示里程 / 步数 / 步频 / 圈数

### 10.4 新增/改动的文件

| 文件 | 说明 |
|---|---|
| `app/ui/RouteDrawScreen.kt` | **新增**，核心页，约 425 行 |
| `app/ui/MainScreen.kt` | 重写为底部导航 + 占位页 |
| `app/ui/RouteCanvas.kt` | 投影/反投影提成公开函数（`projectPoint/unproject/centroid`），加 `selectedIndex` 高亮 |
| `app/MainActivity.kt` | 加 `replaceTrack()` / `deleteTrackPoint()` |

### 10.5 本轮踩的坑

1. `TrackGeometry.round` **不存在**，正确名字是 `roundCorners`（sub-agent 核对后改掉）。
2. `DrawScope` 的 `size` 是 `Size` 不是 `IntSize`，直接传给 `IntSize` 参数会报类型不匹配；`drawTrack` 里其实用不到 size，直接删参数。
3. MainScreen 签名改了之后，`MainActivity` 里还传着旧参数 `onOpenSettings`，编译报 `NAMED_PARAMETER_NOT_FOUND`。
4. 在 `main()` 之外的字符串模板里写 `${...}` 会被 JS 提前求值——Kotlin 源码里的字符串插值要拼接或转义。

### 10.6 构建验证

```
cmd /c build.cmd :app:compileDebugKotlin
→ BUILD SUCCESSFUL
```

（sub-agent 跑的，主会话只收结论。）
