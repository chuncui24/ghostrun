---
title: GhostRun 交接存档笔记
type: handoff
project: GhostRun
tags: [ghostrun, handoff, archive, android, kotlin, amap]
created: 2026-11-21
status: active
---

# GhostRun 交接存档笔记

> 历史快照：文中路径为当时的工作环境；本仓库现可克隆到任意路径，命令里的 `<仓库根目录>` 请换成你自己的克隆位置。

> 历史快照：文中路径为当时工作环境，现已统一为「仓库根目录」（克隆到任意路径）。

> 完整交接记录，配合 [[HANDOFF-prompt]] 使用。
> 提示词给新对话直接粘贴，本笔记供日后检索和追溯决策依据。
> 原项目调研见 [[research-fuckschoolrun]]，构建配置见 [[build-and-config]]。

最后更新：2026-11-21

---

## 1. 项目是什么

**GhostRun** —— 重写自 https://github.com/Acooldog/fuckschoolrun （Android 虚拟定位/路线模拟工具，fork 自 https://github.com/ZCShou/GoGoGo，GPL-3.0）。

工作目录：仓库根（克隆到任意路径）

### 1.1 为什么重写（原工具的硬伤）

| # | 问题 | 证据 |
|---|---|---|
| 1 | **步频/步数是假的** | 作者在 issue #16 亲口承认：「不支持步频功能，步频功能实际上就是调整速度的功能，即使 root 也没用，本软件不支持 root」 |
| 2 | **定位闪回真实位置 / 跳到济南** | `ServiceGo.DEFAULT_LAT=36.667662 / DEFAULT_LNG=117.027707`（济南）。进程被回收后 `START_STICKY` 重启、`intent==null`，新进程字段就是这两个默认值 |
| 3 | **跑到一半断掉** | 引擎跑在 Activity 的 ViewModel 主线程 Handler 上，界面销毁即断（issue #18） |
| 4 | **必须去开发者选项手动选「模拟位置应用」** | AppOps 手工授权，重装/重启可能失效 |
| 5 | **路线录制点偏移到 (0,0)** | 用户反馈 |
| 6 | **强绑百度地图 + 作者服务器** | 自编译要申请百度 Key（绑包名+SHA1），公告/教程/共享全走作者私有后端，还有 `forceShutdown` 强制停用开关 |

### 1.2 一个重要概念澄清

> **地图 SDK 的「定位精准」和「注入坐标的精准」是两回事。**
> - 地图 SDK 负责**显示**和**搜索地点**（POI 搜索、地址解析）
> - 注入坐标的精准由 `core` 模块的 `CoordTransform` 保证（WGS-84 ↔ GCJ-02 ↔ BD-09）

选地图 SDK 主要是为了 **POI 搜索 + 底图显示**，不是为了改注入精度。

---

## 2. 技术选型（已定，附理由）

| 决策 | 选择 | 理由 |
|---|---|---|
| 语言 | Kotlin 2.4.21 | 现代、和 Android 生态一致 |
| 构建 | Gradle 9.3.1 + AGP 9.1.1 | Compose BOM 2026.11.01（material3 1.5.0）要求 AGP 9.1+ 和 compileSdk 37 |
| compileSdk/targetSdk | 37 | 同上 |
| minSdk | 31（Android 12） | TestProvider Criteria 重载与 Lint 约束 |
| UI (Android) | Miuix（top.yukonga.miuix.kmp 0.9.4） | 核心 UI 体系转向 Miuix（HyperOS 风格），主交付变体为 miuixDebug；原有 m3e 仅作为过渡/回退基线 |
| 地图 (Android) | 高德 `3dmap-location-search` 合包 | 国内定位最准、POI 搜索最全、文档中文、Maven Central 还活跃（2026-10 更新） |
| 地图 (编辑器) | 高德 JS API 2.0 | 和 Android 端同一坐标系，轨迹能对齐 |
| 桌面壳 | 当前纯 HTTP + 浏览器 | 最短路径，前端代码在 Tauri 下完全不用改 |
| 通信 | 本地 HTTP（127.0.0.1:8787） | 前端用标准 `fetch`，换壳只改 base URL |
| JSON | `org.json` | Android 端自带，JVM 端显式引入，避免额外依赖 |
| 测试 | 自定义 `manualTest` 任务 | Gradle 内置 `:test` 在 Kotlin 2.4.x 下有 classpath bug |

### 2.1 否决的方案（避免重复踩）

| 方案 | 否决原因 |
|---|---|
| JavaFX WebView 做编辑器主 UI | WebKit 内核偏老，且 `loadContent()` 内存页面禁止加载外部 `<script src>` |
| 百度地图 | 包大（~20MB），Key 绑定繁琐 |
| 腾讯地图 | 功能够但生态不如高德 |
| MapLibre + OSM | 国内瓦片源精度差，天地图要 Key |
| stdio 管道通信 | 要写进程管理和协议解析，调试困难；HTTP 更简单且前端代码通用 |
| CEF / JCEF | 要下几百 MB native 二进制，Gradle 集成麻烦，Debian 还要装系统库 |

---

## 3. 模块结构

```
GhostRun/
├── core/                          纯 JVM Kotlin，两端共享
│   └── src/main/kotlin/com/ghostrun/core/
│       ├── geo/Geo.kt             球面几何
│       ├── geo/CoordTransform.kt  坐标系互转
│       ├── route/Track.kt         路线数据结构 + simulationPoints()
│       ├── route/TrackGeometry.kt 插值加密 + 圆角化
│       ├── sim/SimulationConfig.kt 模拟参数
│       ├── sim/GnssNoise.kt       GNSS 随机化
│       ├── sim/TrackSimulator.kt  模拟引擎
│       └── io/TrackJsonCodec.kt   JSON 编解码
│
├── editor/                        JVM 桌面 + 网页前端
│   ├── src/main/kotlin/com/ghostrun/editor/
│   │   ├── EditorApp.kt           JavaFX 主窗口
│   │   ├── HttpMode.kt            纯 HTTP 模式入口
│   │   ├── server/                API 服务
│   │   ├── map/                   高德底图桥接
│   │   └── model/                 画布状态
│   └── frontend/                  网页前端
│       ├── index.html
│       ├── app.js
│       └── config.js              （启动器生成）
│
├── app/                           Android（待开发）
│   └── src/main/kotlin/com/ghostrun/app/
│       ├── GhostRunApp.kt         高德初始化
│       ├── MainActivity.kt        Compose 主界面
│       └── service/MockLocationService.kt  模拟定位前台服务
│
├── build.cmd                      构建入口（钉死 JDK 21）
├── keystore/ghostrun.jks          签名
├── local.properties               高德 Key（不进版本库）
└── docs/                          文档
```

---

## 4. 关键实现细节（决策依据 + 代码）

### 4.1 坐标系约定（最容易错的地方）

| 场景 | 坐标系 |
|---|---|
| 注入系统定位（`LocationManager`） | **WGS-84** |
| 高德地图显示/编辑/API 层 | **GCJ-02** |
| 百度地图（如需） | BD-09 |

**编辑器和 API 内部用 GCJ-02，存盘时转 WGS-84，读盘时转回 GCJ-02。**

`core/geo/CoordTransform.kt` 提供双向转换，用迭代逼近（GCJ→WGS 无解析解），误差厘米级。境外坐标不偏移。

实测验证：
```
写入 GCJ-02 : 39.908722, 116.397499   (天安门)
存盘 WGS-84 : 39.907321, 116.391258   ← 偏了 155m，正确
读回 GCJ-02 : 39.908722, 116.397499   ← 往返一致 ✅
```

### 4.2 闭环处理（三层修复）

**背景**：用户反馈「路线没有闭合」。查下来是三层问题。

#### (1) 前端没画闭合线

`AMap.Polyline` **默认不自动闭合**，必须显式把首点接到末尾。

`editor/frontend/app.js` 的 `drawTrack`：

```javascript
const first = path[0];
const last = path[path.length - 1];
const alreadyClosed = path.length > 1 &&
  first[0] === last[0] && first[1] === last[1];

polyline = new AMap.Polyline({ map, path, /* 主线 */ });

// 闭环段（只在 loop 且首末不重合时画）
if (t.loop && path.length >= 3 && !alreadyClosed) {
  closeLine = new AMap.Polyline({
    map, path: [last, first],
    strokeColor: '#4f8cff', strokeWeight: 3, strokeOpacity: 0.45,
    strokeStyle: 'dashed', lineJoin: 'round', showDir: true,
  });
}
```

用**半透明虚线**画回程段，和主线视觉区分——能看出「这段是回程」而不是轨迹本身有这段。

#### (2) 模拟时会瞬移

更隐蔽：`TrackSimulator` 走完最后一个点后直接跳回起点，**产生一段凭空的瞬移**（速度无穷大）。

`core/route/Track.kt` 新增 `simulationPoints()`：

```kotlin
fun simulationPoints(): List<TrackPoint> {
    if (points.size < 2) return points
    if (!loop) return points
    val first = points.first()
    val last = points.last()
    // 首末已经重合就不重复追加
    if (Geo.distanceMeters(first.toGeo(), last.toGeo()) < 0.01) return points
    return points + first
}
```

**`TrackSimulator` 里 `rebuildGeometry()` 和 `locate()` 两处必须一致改用 `track.simulationPoints()`**，否则索引对不上（`cumulative` 数组是按 `simulationPoints()` 建的）。已确认两处都改了。

#### (3) 长度显示不对

`lengthMeters()` 按 `simulationPoints()` 计长，闭环包含回程段：

实测数字：**开放 201.2 m / 闭环 344.2 m，多出的 143 m 为回程段**。

#### (4) 起终点标记合并

```javascript
const samePlace = t.points.length > 1 && a.lat === b.lat && a.lng === b.lng;
startMarker = new AMap.Text({ ..., text: t.loop ? '起/终' : '起', ... });
if (!t.loop && t.points.length > 1 && !samePlace) { /* 画「终」 */ }
```

闭环时起点就是终点，两个标记会重叠，合并成一个「起/终」。

### 4.3 轨迹处理算法（`core/route/TrackGeometry.kt`）

**圆角化**用二次贝塞尔曲线，**不用圆心计算**——第一版算圆心方向时搞反了，导致轨迹变长（225m vs 200m），改用贝塞尔后正确：

```
圆角前: 3 点, 221.3 m   ← 90° 直角
圆角后: 9 点, 218.2 m   ← 加了 6 个弧点，长度缩短 3.1m ✅
```

关键细节：
- 圆角半径受两边长度限制（自动收缩到边长的 45%），**不会把轨迹吃掉**
- `minAngleDeg=45`：只处理 45° 以上的拐角，平缓的弯不动
- `keepOriginal=true`：加密时**保留所有原始点**，只在中间插值（第一版会丢中间点，测试抓出来了）

**插值加密**按固定间距采样，`keepOriginal` 时保证原始点全在。

### 4.4 模拟引擎（`core/sim/`）

**步频是第一性变量**：`v = cadence/60 × stride`，速度由步频推导，传感器和定位同源。

`GnssNoise` 让卫星数先抖，再由卫星数反推 HDOP 中心值，HDOP 驱动精度和信号质量——三者联动，不是各抖各的。

`TrackSimulator` 支持快照恢复（`SimSnapshot`），进程被杀后从上次位置继续。

### 4.5 高德接入

**Android 端**：`com.amap.api:3dmap-location-search:11.3.100_loc11.3.101_sea9.8.1`（一条依赖含 3D 地图+定位+搜索），`GhostRunApp.kt` 里做隐私合规初始化（`updatePrivacyShow/Agree`）。

**编辑器端**：高德 JS API 2.0，两个关键坑：
1. **v2.0 改了加载方式**：只导出 `AMapLoader`，必须显式调 `AMapLoader.load({key, version:'2.0'})` 才会创建 `AMap`。最初在轮询 `typeof AMap !== 'undefined'`，永远等不到。
2. **`loadContent()` 的内存页面禁止加载外部 `<script src>`**：必须起本地 HTTP 服务用真实 URL（`MapHttpServer`）。

---

## 5. 已完成的 bug 修复（完整清单）

| # | 问题 | 修法 | 文件 |
|---|---|---|---|
| 1 | 路线录制点偏移到 (0,0) | `isValidCoordinate()` 导入/保存时剔除非法坐标；`isUsable()` 拒绝零长度 | `io/TrackJsonCodec.kt`、`route/Track.kt` |
| 2 | 定位闪回真实位置 | 进度写 SharedPreferences，`START_STICKY` 重启后恢复；**无有效路线拒绝注入** | `app/.../MockLocationService.kt` |
| 3 | 跑到一半断掉 | 引擎跑独立 `HandlerThread` | 同上 |
| 4 | 步频是假的 | 改成第一性变量 `v = cadence/60 × stride` | `sim/` |
| 5 | 路线不闭合 | 前端补闭合线 + `simulationPoints()` + 长度计法 | `app.js`、`route/Track.kt`、`sim/TrackSimulator.kt` |
| 6 | `sampleAlong` 短段返回 1 个点 | 段长 < 采样间隔时原样返回，终点必现 | `geo/Geo.kt` |
| 7 | `defaultId` 同一毫秒重复 | 时间戳 + 原子计数器 | `route/Track.kt` |
| 8 | `isOutOfChina` 挡不住巴黎 | 边界判断修正（经度 73~135，纬度 3~54） | `geo/CoordTransform.kt` |
| 9 | `gcj02ToBd09` 没有境外判断 | 补上 `isOutOfChina` 检查 | 同上 |
| 10 | `GnssNoise.reset()` 不重置随机源 | 重建 `Random(seed)` | `sim/GnssNoise.kt` |
| 11 | `maxCadence()` 可能产生空区间 | `coerceAtLeast(minCadence())` | `sim/SimulationConfig.kt` |
| 12 | `densify` 丢中间原始点 | `keepOriginal` 时逐段保留原始点 | `route/TrackGeometry.kt` |
| 13 | 圆角化让轨迹变长 | 改用二次贝塞尔，不用圆心计算 | 同上 |
| 14 | `mapReady:false`（Key 明明配了） | `findProjectRoot()` 向上递归找 `local.properties` | `server/EditorApiHandler.kt` |
| 15 | `PUT /tracks/{id}` 没转坐标 | 补 `fromDisplay()` | 同上 |

---

## 6. API 端点完整清单

### 路线 CRUD

```
GET    /api/health
GET    /api/config
GET    /api/tracks
POST   /api/tracks                  {"name":"...","loop":true}
GET    /api/tracks/{id}
PUT    /api/tracks/{id}
DELETE /api/tracks/{id}
POST   /api/tracks/{id}/points      [{"lat":..,"lng":..}] 或单个对象
PUT    /api/tracks/{id}/points/{i}  {"lat":..,"lng":..}
DELETE /api/tracks/{id}/points/{i}
GET    /api/tracks/demo
```

### 轨迹处理

```
POST /api/tracks/{id}/densify   {"stepMeters":5, "keepOriginal":true}
POST /api/tracks/{id}/round     {"radiusMeters":6, "minAngleDeg":45}
POST /api/tracks/{id}/smooth    {"radiusMeters":6, "stepMeters":3}
```

返回 JSON 带 **`_meta`** 字段：

```json
"_meta": {"op":"round","radiusMeters":8.0,"before":3,"after":9,
          "lenBefore":221.3,"lenAfter":218.2}
```

- `op`：`densify` / `round` / `smooth`
- `densify` 和 `smooth` 只有 `before` / `after`
- `round` 额外有 `lenBefore` / `lenAfter`

---

## 7. 测试状态

| 模块 | 数量 | 状态 |
|---|---|---|
| `core` | **143** | ✅ 全过 |
| `editor` | **9** | ✅ 全过 |
| `app` | **0** | 待开发 |

### 7.1 闭环专项测试（新增 5 个）

- `closed track length includes the closing segment`
- `closed track with coincident endpoints does not double count`
- `simulationPoints appends first point for closed track`
- `simulationPoints is identity for open track`
- `simulationPoints does not duplicate coincident endpoints`

### 7.2 测试跑法

```powershell
.\build.cmd :core:manualTest
.\build.cmd :editor:manualTest
.\build.cmd check          # 全部
```

**注意**：新增测试类要手动追加到 `core/build.gradle.kts` 或 `editor/build.gradle.kts` 的 `manualTest` 任务 `args(...)` 里，否则不会被执行。

---

## 8. 环境事实

| 项 | 值 | 路径 |
|---|---|---|
| JDK | 21.0.13.1 LTS (Temurin) | 本机示例 `D:\AndroidToolchain\jdk21`（可用环境变量 `JDK` 覆盖） |
| Android SDK | platform-37 + build-tools 36.0.0/36.1.0 + platform-tools | 本机示例 `D:\AndroidToolchain\sdk`（可用 `ANDROID_SDK` 覆盖） |
| Gradle | 9.3.1（wrapper 指腾讯镜像） | wrapper 自动下载 |
| Rust | 1.100.0 (0ef1bc386 2026-11-09) | `%USERPROFILE%\.cargo\bin` |
| Cargo | 1.100.0 (3acc79c0c 2026-11-05) | 同上 |
| WebView2 | Edge 149 | 系统已装 |
| Node.js | **未装** | Tauri 前端构建需要 |
| Android Studio | 已装（`C:\Program Files\Android\Android Studio`），自带 JBR 25 | — |

### 8.1 高德 Key

已在 `local.properties`（不进版本库）：
- `AMAP_KEY` — Android 平台 Key，包名 `com.ghostrun.app`
- `AMAP_WEB_KEY` — Web 端 JS API Key
- `AMAP_WEB_SECURITY_CODE` — 安全密钥

SHA1：`3F:12:F7:D4:E1:9B:24:D5:4B:92:B4:96:8F:10:04:FB:22:3A:BA:8E`（对应 `keystore/ghostrun.jks`，debug/release 共用；keystore 与口令都不进版本库，口令从 `local.properties` 的 `KEYSTORE_PASSWORD` 读，见仓库根 `CREDENTIALS.md`）

### 8.2 网络环境

- 本机 **Maven Central 直连会 TLS 失败**，已切阿里云/腾讯镜像（`settings.gradle.kts`）
- `dl.google.com`、`webapi.amap.com`、`repo1.maven.org` 通过 PowerShell 可访问
- Clash 系统代理 `127.0.0.1:7897`

---

## 9. 待办与决策点

| # | 事项 | 状态 |
|---|---|---|
| 1 | **`app` 模块开发**：路线绘制 UI、模拟启动界面、设置页、真机验证 `MockLocationService` | 待做（主要） |
| 2 | **Tauri 壳**：独立窗口 + 可打包 `.exe` | **未决定**，Rust 已就绪 |
| 3 | `app` 模块测试 | 待做（0 个） |
| 4 | Debian 移植实测 | 未做（代码零平台依赖） |
| 5 | Node.js 安装 | 未做（Tauri 前端构建需要） |

---

## 10. 已知坑（改代码时必读）

1. **`gradle.properties` 里路径要转义**：`D\:/AndroidToolchain/jdk21`，否则 Lint 报 `PropertyEscape`
2. **工作区路径含中文**（"折腾"）：AGP 拒绝构建，已加 `android.overridePathCheck=true`
3. **`signingConfigs` 必须在 `buildTypes` 之前**声明，且不能 `create("debug")`（AGP 9 已自动创建），改用 `create("ghost")`
4. **新增测试类要手动追加**到 `manualTest` 任务 `args(...)`
5. **Gradle 内置 `:test` 在 Kotlin 2.4.x 下有 classpath bug**（`ClassNotFoundException`，class 文件完好）
6. **OpenJFX 不带 classifier 的 jar 是空壳**，必须显式写 `org.openjfx:javafx-graphics:21.0.11:win`
7. **Kotlin 编译器不认 `--module-path`/`--add-modules`**（那是 javac 参数）
8. **Kotlin 函数名决定 main 类名**：`EditorApp.kt` 里的 `fun main` 生成 `EditorAppKt`
9. **`build/classes/kotlin/main` 不在默认 classpath**，`JavaExec` 要显式补上
10. **`GraphicsContext` 属性访问**（`gc.fill = ...`）用 `gc.setFill(...)` 更稳
11. **辅助函数接收 `Canvas` 而不是 `GraphicsContext`**（JPMS 下 Kotlin 解析不到类名）
12. **`files()` 引用不存在的目录会报错**，resources 目录可能不存在
13. **`AMap.Polyline` 不自动闭合**
14. **高德 JS API v2.0 必须调 `AMapLoader.load()`**
15. **JavaFX `loadContent()` 禁止外部 `<script src>`**

---

## 11. 构建命令速查

```powershell
cd <仓库根目录>

.\build.cmd check              # 编译 + 全部测试
.\build.cmd runHttp            # 启动前后端（API :8787，前端 :8788）
.\build.cmd runEditor          # 启动 JavaFX 桌面版
.\build.cmd assembleDebug      # 打 APK
.\build.cmd :core:manualTest   # 只跑 core 测试
.\build.cmd :editor:manualTest # 只跑 editor 测试
.\build.cmd :editor:diagMap    # 地图加载诊断（25 秒自动退出）
.\build.cmd :editor:diagConfig # 打印高德配置读取结果
```

**不要直接用 `gradlew.bat`** —— Android Studio 自带的 JBR 是 25，Gradle 9.3.1 的启动器不支持，会报 `25.0.4.1` 错误。`build.cmd` 会把 `JAVA_HOME` 指向 JDK 21（默认 `D:\AndroidToolchain\jdk21`，可用环境变量 `JDK` 覆盖）。

在 Android Studio 里打开项目时，去
**File → Settings → Build Tools → Gradle → Gradle JVM** 选你的 JDK 21 目录（本机示例 `D:\AndroidToolchain\jdk21`）。

---

## 12. 文档索引

| 文件 | 内容 |
|---|---|
| [[HANDOFF-prompt]] | 给 app 侧新对话的交接提示词（直接粘贴） |
| [[HANDOFF-notes]] | 本文件，完整存档 |
| [[research-fuckschoolrun]] | 原项目调研报告（技术栈、后端 21 接口、算法、10 条缺陷） |
| [[build-and-config]] | 构建与配置说明 |
| `local.properties.example` | 高德 Key 配置模板（在项目目录，不在 vault） |

---

## 13. 故障记录：Gradle wrapper 锁文件「拒绝访问」

**日期**：2026-11-21
**症状**：执行 `.\build.cmd check` 直接失败，未进入 Gradle 任务阶段：

```
Exception in thread "main" java.io.FileNotFoundException:
C:\Users\<用户名>\.gradle\wrapper\dists\gradle-9.3.1-bin\<哈希>\gradle-9.3.1-bin.zip.lck
（拒绝访问）
```

文件元数据显示 0 字节、非只读、当前用户拥有 FullControl，但按独占方式打开仍被拒绝。

### 排查过程（关键证据）

| 检查项 | 结果 | 结论 |
|---|---|---|
| 锁文件能否独占打开 | ✅ 可以 | **没有进程真正锁着它** |
| 锁文件 ACL | FullControl，Owner 是当前用户 | 权限正常 |
| `.ok` 文件 | 存在，创建于 10:56:33 | **分发早已下载完成** |
| 解压目录 `gradle-9.3.1/bin/gradle.bat` | 存在 | 分发完整 |
| 父目录可写 | ✅ | 文件系统正常 |
| `gradlew.bat --version` | ✅ 正常输出 Gradle 9.3.1 | **锁文件本身没问题** |
| Gradle daemon 状态 | **PID 68652 状态 BUSY，CPU 累计 123 秒** | **僵尸 daemon 卡死** |

### 根因

**不是锁文件的问题，是僵尸 Gradle daemon 持有分发目录句柄。**

时间线：
- **10:56:06** 首次下载 Gradle 9.3.1，创建 `.lck`
- **10:56:33** 下载完成，创建 `.ok`
- **13:06:03** 启动 `runHttp`/`runEditor` 时拉起 Gradle daemon（PID 68652）
- 该 daemon **卡在 BUSY 状态不退出**，CPU 累计 123 秒
- 新的 Gradle 启动时要访问分发目录，被僵尸进程的句柄挡住 → 报「拒绝访问」

**残留进程清单**（清理前）：

| PID | 启动时间 | 身份 |
|---|---|---|
| 28692 | 13:05:59 | 编辑器后端残留 |
| 44444 | 13:06:11 | 编辑器后端残留（占 8787/8788） |
| 68652 | 13:06:03 | **Gradle daemon BUSY（卡死）** |
| 61068 | 16:25:04 | Gradle daemon IDLE |
| 51104 | 16:25:19 | 新起的进程 |

### 恢复路径（可执行）

```powershell
# 1. 清理残留 java 进程（含僵尸 daemon 和编辑器后端）
Get-Process java -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Sleep -Seconds 2

# 2. 重新构建
cd <仓库根目录>
.\build.cmd check
```

**锁文件本身不用删** —— 它是 Gradle 自己管理的，0 字节是正常的，问题在进程不在文件。

如果不想杀所有 java（有别的 Java 应用在跑），只停 Gradle daemon：

```powershell
cd <仓库根目录>
.\gradlew.bat --stop
```

### 验证结果

清理后执行 `.\build.cmd check`：

```
BUILD SUCCESSFUL in 7s
OK (143 tests)   ← core
OK (9 tests)     ← editor
```

### 预防

启动 `runHttp` / `runEditor` 后要跑构建，**先停掉它们**：

```powershell
Get-Process java -ErrorAction SilentlyContinue | Where-Object { $_.Path -like '*jdk21*' } | Stop-Process -Force
```

### 复盘：为什么第一次没定位到

排查时只看了「锁文件属性」和「谁在监听端口」，**没查 Gradle daemon 状态**。`gradlew.bat --status` 才是关键命令——它直接显示 daemon 是 BUSY 还是 IDLE，卡死的 daemon 一眼可见。

**教训**：Gradle 报锁文件/文件占用类错误时，第一反应应该是 `gradlew --status` 看 daemon，而不是去删锁文件。

---

## 14. 第二轮改动：Test Provider 标准注册流程

**日期**：2026-11-21
**交接提示词**：[[HANDOFF-prompt-round2]]

### 14.1 背景

原 `MockLocationService.injectLocation()` 只调了 `setTestProviderLocation()`，**没有先 `addTestProvider()` 注册**。真机上第一次注入会抛 `IllegalArgumentException: Provider gps doesn't exist`。

这是原工具的隐藏 bug——编译能过、模拟器上可能也能过（有些模拟器自动注册），但真机必崩。

### 14.2 新增 `TestProviderManager`

**文件**：`app/src/main/kotlin/com/ghostrun/app/location/TestProviderManager.kt`

标准流程（Android 官方推荐）：

```kotlin
// 1. 注册（幂等，先 remove 再 add）
locationManager.addTestProvider(name, ...)
// 2. 启用
locationManager.setTestProviderEnabled(name, true)
// 3. 注入（循环）
locationManager.setTestProviderLocation(name, loc)
// 4. 注销（服务销毁时）
locationManager.setTestProviderEnabled(name, false)
locationManager.removeTestProvider(name)
```

关键设计：
- **先 remove 再 add**：上次崩溃残留的注册会让 `addTestProvider` 抛异常
- **GPS 和 Network 分开注册**：有些设备不支持 network 模拟，一个失败不影响另一个
- **`onDestroy` 注销**：否则 Provider 残留，下次启动失败
- **`buildLocation()` 统一构造**：坐标、GNSS extras（`satellites`/`hdop`/`signalQuality`）都从 `SimFrame` 取，保证同源
- **`mock: true` extras**：部分 App 读这个判断是不是模拟位置（透明化比伪装安全）

### 14.3 改造 `MockLocationService`

4 处改动：
- L45 新增 `providerManager` 字段
- L60-61 `onCreate` 里创建并 `register()`
- L175 `injectLocation()` 改用 `pm.buildLocation()` + `pm.inject()`
- L126-129 `onDestroy` 里 `unregister()` 并置 null

注入失败时停止模拟（通常是权限被撤销）。

### 14.4 `minSdk` 26 → 31

**原因**：`LocationManager.addTestProvider` 的 `Criteria` 重载在 API 31 废弃，Lint 用 `ProviderProperties` 常量集检查旧写法会报 `WrongConstant`。

`minSdk` 提到 31 后删掉 legacy 分支，只保留 `ProviderProperties` 这一套。自用工具，Android 12 以下市场份额可忽略。

### 14.5 验证状态

```
.\build.cmd check
→ BUILD SUCCESSFUL in 39s
→ core: 143 tests OK
→ editor: 9 tests OK
→ Lint: 0 errors
```

`app` 模块仍然 **0 个测试**（`TestProviderManager` 依赖 Android 框架，要真机/Robolectric 才能测）。

### 14.6 本轮踩的坑

1. **`Criteria.POWER_HIGH` 在 API 31+ 废弃**，Lint 报 `WrongConstant` —— 解法是 `minSdk` 提到 31，删 legacy 分支
2. **Lint 的 `WrongConstant` 检查无法追踪 Kotlin 条件表达式** —— 即使提取成 `val power = if (isGps) A else B` 也报错，必须拆成独立方法用字面量
3. **`Build.VERSION.SDK_INT` 检查在 `minSdk=31` 后是死代码** —— 直接删掉判断，只保留新分支

### 14.7 待办

三块 UI：路线绘制、模拟启动、设置页。详见 [[HANDOFF-prompt-round2]]。

---

## 15. 第三轮：完整交接清单（app 侧子会话换新）

### 15.1 背景

上一个 app 侧会话因自行执行大输出工具调用（读大文件、全仓 grep、跑构建）耗尽上下文而失败。本轮不再增量追加，改为**重新生成一份自包含的完整交接清单**，替代前两轮提示词。

### 15.2 产出

新文档 `HANDOFF-prompt-round3.md`，8 节：

1. 30 秒上下文（三模块状态表）
2. 必读硬约束（7 条：坐标系三层、步频第一性、拒绝默认坐标、闭合点序列、WGS-84 注入、Provider 注销、build.cmd）
3. **app 模块现状逐文件表**（4 个 Kotlin + Manifest + 资源，含行数与状态）+ `MockLocationService` 对外 Intent 接口实录
4. **待办清单**（6 组可勾选：路线绘制 / 模拟启动 / 设置页 / 测试 / 真机验证 / 远期）
5. **Sub-agent 使用策略**（强制）：必须委派的 5 类场景、不要委派的 3 类、prompt 模板、主会话职责
6. 构建命令 + **4 步排查顺序**（JDK / 僵尸 daemon / WrongConstant / 中文路径）
7. 已知坑 10 条（app 侧会撞上的）
8. 文档索引 + 一句话交接

### 15.3 本轮方法论（值得复用）

- **三个 sub-agent 并行盘点**：`app-audit`（现状）、`core-api-audit`（API 索引）、`docs-audit`（既有文档要点与缺口）。主会话只收摘要，不读大文件。
- `docs-audit` 发现 **vault 与 `docs/` 镜像已漂移**（`HANDOFF-prompt.md` 差 270 字节、`build-and-config.md` 差 257 字节），已从 vault 同步过去。
- `docs-audit` 还指出：**此前没有一份勾选式完整清单**，五块信息散在 notes §9 + round2 待办 + prompt 待办 + build-and-config 四处——这正是本轮要补的缺口。

### 15.4 关键事实核对（本轮实测）

- `app/src` 共 9 个文件，`src/test`/`src/androidTest` **均不存在**，0 个 TODO/FIXME。
- `MainActivity.kt` 112 行，只有 1 个 `MainScreen`，占位文案在 `:108`。
- `MockLocationService` 350 行、`TestProviderManager` 212 行，均完整可用。
- `core` API 索引已提取（9 文件、4 个关键 API 精确签名、7 测试类 143 `@Test`）。
- 构建基线不变：`BUILD SUCCESSFUL`，core 143 + editor 9，Lint 0 error。

---

## 16. 第四轮：app 三块 UI 落地（本轮实际动了代码）

**日期**：2026-11-21
**交接文档**：[[HANDOFF-prompt-round3]] 第 9 节记录了细节。

### 16.1 产出

| 文件 | 职责 |
|---|---|
| `app/ui/theme/Theme.kt` | `GhostRunTheme` 亮/暗色 Material3 包装 |
| `app/ui/MainScreen.kt` | 权限门 + 画布 + 路线条 + Tab（模拟/设置） |
| `app/ui/RouteCanvas.kt` | Compose Canvas 米制投影画布，点击加点、闭环虚线、起终点圆点 |
| `app/ui/RouteInfoBar.kt` | 路线名/点数/长度、闭环开关、示例跑道、清空 |
| `app/ui/SimStatusCard.kt` | 运行状态、里程/步数/步频/圈数、启动/停止、模拟位置授权引导 |
| `app/ui/SettingsPanel.kt` | 配速模式、速度/步频/步幅、圈数/最大速度、GNSS 三滑条 |
| `app/data/SettingsStore.kt` | SharedPreferences 读写 + `toSimulationConfig()`，key 与 Service 同名 |

`MainActivity.kt` 从 112 行骨架扩到约 330 行：权限、路线状态、Service 启停、设置落盘、状态广播接收、进度轮询。

### 16.2 两个设计决定

1. **不做高德 `MapView`，先做 Compose Canvas 投影画布。** map SDK 的生命周期转发、GCJ-02 转换链路都要额外处理，先把「能画出路线、能点、能闭环」跑通更划算。画布用等距圆柱近似（以质心纬度为基准），线宽和圆点半径都是真实米数。
2. **状态回传「广播 + 轮询」混合。** Service 每秒注入一帧，逐帧发广播会把主线程打满；所以 Service 只在启动/停止/完成各广播一次，UI 再每 2 秒读一次落盘的 `KEY_DISTANCE/KEY_STEPS`。要更精细的实时数字，得接 `Binder`——登记为待办。

### 16.3 Service 的一处补漏

原来 `ACTION_START` 只更新内存里的 `config`，**没把 `trackJson` 写回 prefs**，等于进程被杀后 `restoreOrLoadConfig()` 拿不到路线，恢复逻辑形同虚设。本轮补上 `KEY_TRACK_JSON` + `KEY_RUNNING` 落盘，停止时清 `KEY_RUNNING`。

### 16.4 验证

```
cmd /c build.cmd check
→ BUILD SUCCESSFUL in 35s
→ editor: OK (9 tests)
→ core:   OK (143 tests)
→ Lint:   0 error
```

app 模块仍然 **0 个测试**（`app/src/test` 不存在）。

### 16.5 本轮踩的坑

1. `GhostRunTheme` 在 `ui.theme` 包，import 写成 `ui.GhostRunTheme` 编译不过。
2. Compose `drawCircle(center = ...)` 只接 `Offset`，自定义投影类要显式包一层。
3. MSYS bash 里 ` .\build.cmd` 会被吃掉反斜杠，得用 `cmd /c build.cmd ...`。
4. material3 1.5.0 里 `TabRow` 与旧 `Slider(value, onValueChange)` 已 deprecated，只告警。

### 16.6 剩余待办

- app 单元测试：`SettingsStore.toSimulationConfig()` 的取整/夹紧、`TrackJsonCodec` 往返、`addTrackPoint` 累积。
- 从编辑器导入 JSON（SAF `OpenDocument`）。
- Binder 实时进度、通知栏「停止」按钮。
- 真机验证（register/inject 只能真机测）。

---

## 17. Miuix 路径/模拟页实现（2026-11-24）

- 用户确认 UI 库转向 Miuix，先做 PoC 后决定继续迁移；本轮把「路径列表 / 路线编辑 / 开始模拟」三页在 miuix flavor 中实现。
- 首页自检改为只读：权限引导拆到二级页面（定位权限、模拟位置权限、应用信息、开发者选项）。
- 模拟页改为全屏高德地图 + 悬浮控件（顶部返回/状态，底部四宫格/Tab/滑条/启停），编辑页与模拟页隐藏底部导航。
- 坐标：Track 存 WGS-84；高德显示用 GCJ-02，地图点击回写用 `gcj02ToWgs84`。
- 新增文件均在 `app/src/miuix/kotlin/com/ghostrun/app/ui/`：`AMapTrackView.kt`、`MiuixHomeScreens.kt`、`MiuixRouteScreens.kt`、`MiuixSimulateScreen.kt`，`MainScreen.kt` 重写。
- 验证：`cmd /c build.cmd :app:compileMiuixDebugKotlin --no-daemon` 与 `assembleMiuixDebug` 均 BUILD SUCCESSFUL。
- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`。
- 上线前注意：联动 tab 仍占位；`LocalLifecycleOwner` 与 `HelpOutline` 有 deprecated 警告；包体大头是高德 .so 55.4 MB 与未摇树 dex，详见 `study/apk-size/apk-size-notes.md`。

---

## 18. Miuix 体验细节精进（2026-11-24）

- **首页状态精简化**：将首页改为类似 LSPosed daemon 的紧凑单卡片风格，状态键值对自上而下紧凑排布，消除多个大卡片冗余滚动画面的问题。
- **路径编辑点位补全**：在地图上补全所有中间路径节点标记（圆形途经点蓝白微标），起点「起」、终点「终」，加点或闭环时轨迹节点一目了然。
- **返回按钮美化**：统一采用 `MiuixCircularBackButton`（40dp 圆形表面背景 + 正常粗细的向左箭头图标），应用于编辑页、模拟页、权限引导页。
- **模拟实时定位点**：模拟页全屏地图中新增高亮模拟定位指示器（光晕蓝点）；`MockLocationService` 提供每秒 `currentLocation` StateFlow，结合 `Track.pointAtDistance`，保证模拟时点位实时沿路线前进。
- **镜头防抖优化**：地图仅在初次加载/换线时自动居中，加点与模拟定位更新时保持用户视角，不强行夺取操作控制权。
- **验证**：`core` 143 项单元测试全部通过，`assembleMiuixDebug` 顺利出包：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`。

---

## 19. 兼容性下探规划：支持 Android 8.0+（API 26）与单 Miuix 架构定调（2026-11-24）

### 19.1 决策背景
- **目标版本**：后续规划将最低支持版本下探放宽至 **Android 8.0（API 26）**。
- **业务场景**：Android 7 ~ 12 阶段存在大量存量可解 Bootloader（BL）设备，是极客折腾、root、刷写 Magisk / KernelSU 以及部署 LSPosed 模块的主力机与备用机，应当给予照顾兼容。

### 19.2 架构可行性与单 Miuix 路线定调
1. **彻底否定另开 Material Design 线的做法**：
   - 实测查验 `top.yukonga.miuix.kmp:miuix-ui-android:0.9.4` 的 AAR 清单，其原生 `minSdkVersion = 24`（Android 7.0）。
   - Miuix 在 Android 8.0（API 26）上完全能够原生流畅运行，UI 库完全不卡版本。
   - 坚决保持单一 Miuix 架构，不分化出维护成本成倍增长的 Material Design 分支。
2. **底层唯一下探卡点定位**：
   - 当前 `minSdk = 31` 仅因 `TestProviderManager.kt` 与 `MockLocationPermission.kt` 使用了 Android 12 的 `ProviderProperties`。

### 19.3 实施方案（底层系统改动，UI 层零变更）
1. 在 `TestProviderManager.kt` 与 `MockLocationPermission.kt` 补全版本双分支：
   - `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` (API 31+)：使用 `ProviderProperties`；
   - 低于 API 31：使用旧版 `Criteria` 常量（`Criteria.POWER_HIGH` / `Criteria.ACCURACY_FINE`），搭配 `@Suppress("DEPRECATION")`。
2. 在 `gradle/libs.versions.toml` 中将 `minSdk` 从 `31` 改为 `26`。

---

## 20. Root (su) 与 LSPosed (API 102) 接入与目标包 com.yunzhi.tiyu 实装（2026-11-24）

### 20.1 核心成果
1. **Root (su) 探测与申请实装**：
   - 编写 `com.ghostrun.app.root.RootChecker`：
     - 路径无关检测：通过 `Runtime.getRuntime().exec("su -c id")` 读取 uid=0。
     - 备用探测：遍历常见 su 路径（`/system/bin/su`、`/data/adb/ksu/bin/su`、`/data/adb/ap/bin/su` 等）。
     - Root 管理器识别：检测 Magisk (`com.topjohnwu.magisk`)、KernelSU (`me.weishu.kernelsu`)、APatch (`me.bmax.apatch`)。
     - 异步申请：`requestRoot(context, onResult)`，用户可在权限引导页一键申请 root。
2. **libxposed (API 102) 完整架构引入**：
   - Maven 坐标：`io.github.libxposed:api:102.0.0` (compileOnly) + `io.github.libxposed:service:102.0.0` (implementation)。
   - 入口模块：`com.ghostrun.app.xposed.GhostRunModule : XposedModule`，重写 `onPackageLoaded`，在载入 `com.yunzhi.tiyu` 时触发针对性 Hook 逻辑。
   - 双初始化列表配置：
     - `app/src/main/resources/META-INF/xposed/java_init.list`
     - `app/src/main/assets/xposed_init`
   - Provider 声明：`AndroidManifest.xml` 声明 `io.github.libxposed.service.XposedProvider`（authorities: `com.ghostrun.app.XposedService`），并暴露 `xposedminversion=102`、`xposedscope` 等。
3. **内置目标作用域应用**：
   - 核心目标包名：`com.yunzhi.tiyu`（云职体育）。
   - 在 `app/src/main/res/values/arrays_xposed.xml` 中声明 `<string-array name="xposed_scope"><item>com.yunzhi.tiyu</item></string-array>`。
   - `XposedManager` 实现：
     - `GhostRunApp.onCreate()` 中调用 `XposedManager.init(this)`；
     - 提供 `getScope()` 实时读取已授予作用域；
     - 提供 `requestScope(listOf("com.yunzhi.tiyu"))`，触发 LSPosed 通知栏快捷授权（Approve / Deny）。
4. **自检与权限引导页闭环**：
   - `EnvironmentChecker.kt`：彻底摆脱 `Status.PENDING`，四项高级环境（Root、LSPosed、模块启用、作用域）均返回真实状态与建议动作。
   - `MiuixHomeScreens.kt`（权限引导页）：新增 Root 申请卡片与 `com.yunzhi.tiyu` 作用域申请卡片，支持一键触发申请并重刷状态。

### 20.2 验证
- `cmd /c build.cmd :app:compileMiuixDebugKotlin --no-daemon`：BUILD SUCCESSFUL
- `cmd /c build.cmd assembleMiuixDebug --no-daemon`：BUILD SUCCESSFUL
- AAPT 验证：确认 `xposedscope` 指向 `com.yunzhi.tiyu`，元数据与 Provider 齐备。
- 产物：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`

---

## 21. LSPosed 作用域双轨修正、BackHandler 系统返回、Material You 徽章与路径编辑搜索/保存（2026-11-24）

- **LSPosed recommend 作用域与模块兼容**：
  - 将 Manifest 中 `xposedminversion` 调回 `93`（规避 LSPosed 管理器因 `102 > 93` 将其判定为过新模块而丢弃推荐作用域的问题）；
  - 完整补齐现代化 libxposed 资源：`META-INF/xposed/scope.list`（包含 `com.yunzhi.tiyu`）、`module.prop`、`java_init.list`，与旧版元数据双轨并存。
- **BackHandler 系统手势拦截**：`MainScreen.kt` 接入 `androidx.activity.compose.BackHandler`，二级页面（权限引导、路径编辑、模拟运行）返回时逐级退回，彻底解决直接退出到桌面的问题。
- **首页状态卡片重构**：
  - 移除导致竖排折行的“正常运行”标签与统计胶囊，右侧替换为 Material You 12瓣波浪花瓣徽章（`MaterialYouScallopBadge`），内置勾/叉；
  - 键值对改为键为标题、值为另起一行相同缩进；
  - 顶部增加 GR 版本号（`v1.0.0-debug`）与设备信息（`Build.MANUFACTURER` + `Build.MODEL` + Android 版本/API）。
- **路径编辑页增强**：
  - 顶部新增「保存」高亮按钮，确认保存并退回路径列表；
  - 顶部集成模糊搜索栏，接入 `LocationSearchHelper`（支持经纬度直接解析 + 高德 `GeocodeSearch` 地理编码），搜地点镜头自动平滑平移；
  - 将高德地图 ZoomControls 移至右侧中央（`ZOOM_POSITION_RIGHT_CENTER`），避免被底部面板遮挡。
- **产物**：`app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`。

---

## 22. 速度滑条 Core 动态联动、路线持久化落盘与防误触闭合修复（2026-11-24）

- **速度滑块实时生效于 Core 模拟**：
  - `MockLocationService` 增补 `ACTION_UPDATE_CONFIG`，在模拟运行过程中实时接收速度、步频、步幅；
  - `MainActivity.updateConfig()` 在运行中实时向 Service 发送前台服务更新广播；
  - `MiuixSimulateScreen` 速度、步频、步幅滑条双向同步更新 `pacingMode` 及联动数值；
  - `TrackSimulator.updateConfig()` 立即重置 `cadence` 与 `cadenceTarget`，滑块拖动速度立竿见影。
- **路线全生命周期持久化**：
  - `SettingsStore` 封装 `trackJson` 存取；
  - `MainActivity.onCreate()` 启动时自动反序列化已保存路线；
  - 加点、清空、闭环、删点、处理、生成示例时全程自动落盘存储，重启或退出应用路线不丢失。
- **末点加点防误触闭合**：
  - 修复初始 `trackState` 错误硬编码 `loop=true` 的问题，新路线初始默认 `loop=false`（开放折线）；
  - 底部操作栏新增「闭环 / 已闭环」切换按钮，用户可随时显式开闭；
  - `onMapClick` 增加离最后一点 >25m 保护校验，连续往后加点绝不再误连起始点。
- **验证与侧载**：`:core:test` 143 单测全部通过；`assembleMiuixDebug` 成功出包并自动通过无线 ADB 流式安装到 `10.0.1.93:5555`（`Success`）。

