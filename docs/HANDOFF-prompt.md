---
title: GhostRun 交接提示词
type: handoff
project: GhostRun
tags: [ghostrun, handoff, prompt, android, kotlin]
created: 2026-11-21
status: active
---

# GhostRun 交接提示词（app 侧子会话用）

> 历史快照：文中路径为当时的工作环境；本仓库现可克隆到任意路径，命令里的 `<仓库根目录>` 请换成你自己的克隆位置。

> 用法：整段复制，粘贴到 app 侧新对话的第一条消息。
> 完整背景与决策依据见 [[HANDOFF-notes]]，原项目调研见 [[research-fuckschoolrun]]。

---

## 项目背景

我正在把 https://github.com/Acooldog/fuckschoolrun （一个 Android 虚拟定位/路线模拟工具，fork 自 GoGoGo）**重写**成自己的项目，代号 **GhostRun**。

工作目录：仓库根（克隆到任意路径）

动机：原工具有三个硬伤——① 步频/步数是假的（作者在 issue #16 承认步频只是换算速度）；② 定位会闪回真实位置、跑到一半断掉（引擎跑在 Activity 主线程）；③ 必须去开发者选项手动选「模拟位置应用」。另外路线录制会把点写到 (0,0)。

**技术栈**：Kotlin 2.4.21 + Gradle 9.3.1 + AGP 9.1.1 + compileSdk/targetSdk 37 + minSdk 26。Compose BOM 2026.11.01 + material3 1.5.0（M3E 已 stable）。高德地图 Android SDK 用合包 `com.amap.api:3dmap-location-search:11.3.100_loc11.3.101_sea9.8.1`。

**三个模块**：

| 模块 | 类型 | 职责 | 测试 |
|---|---|---|---|
| `core` | 纯 JVM Kotlin | 几何、坐标转换、路线、模拟引擎、JSON 编解码、轨迹处理算法 | **143 全过** |
| `editor` | JVM + JavaFX + 网页前端 | Windows 路线编辑器（前后端分离：Kotlin HTTP 后端 + 网页 UI） | **9 全过** |
| `app` | Android | Compose UI + 高德 SDK + 模拟定位前台服务 | **0（待开发）** ← 你要做的 |

## 架构（已定，不要推翻）

**前后端分离**，这是当前的核心决策：

```
网页前端 (index.html + app.js)  ←HTTP→  Kotlin 后端 (EditorApiServer :8787)
   高德地图 JS API                       ├─ EditorApiHandler（路线 CRUD + 坐标转换）
                                         └─ core（几何/模拟引擎）
                    静态文件服务 :8788（HttpMode.kt 一个进程同时跑两个）
```

- **坐标系约定**：API 层一律 **GCJ-02**（高德坐标，前端直接显示）；**存盘转 WGS-84**（注入系统定位必须用）；**读盘转回 GCJ-02**。`core/geo/CoordTransform.kt` 提供双向转换，误差厘米级。
- 通信方式选了 **本地 HTTP**（不是 stdio 管道），因为前端用标准 `fetch`，换壳（Tauri/Electron/浏览器）不用改前端代码。

## 已完成内容

### core 模块（143 测试全过）

- `geo/Geo.kt` — 球面距离、航向、偏移、插值、采样、闭环生成
- `geo/CoordTransform.kt` — WGS-84 ↔ GCJ-02 ↔ BD-09 互转（境外不偏移）
- `route/Track.kt` — 路线数据结构、长度、简化、`simulationPoints()`
- `route/TrackGeometry.kt` — **插值加密 + 圆角化**（二次贝塞尔，不用圆心计算）
- `sim/SimulationConfig.kt` — 模拟参数、速度上限、速度滑条幂曲线映射
- `sim/GnssNoise.kt` — 卫星数/HDOP/精度/信号质量联动随机化
- `sim/TrackSimulator.kt` — 轨迹推进、步数、GNSS 注入、快照恢复
- `io/TrackJsonCodec.kt` — 路线 JSON 编解码，兼容上游字段别名

### editor 模块（9 测试全过）

- **JavaFX 桌面壳**（`EditorApp.kt`）+ **网页前端**（`frontend/index.html` + `app.js`）
- `server/EditorApiServer.kt` — 本地 HTTP 服务，只监听 127.0.0.1
- `server/EditorApiHandler.kt` — 业务 API
- `map/WebMercator.kt` — Web 墨卡托投影
- `map/AmapBridge.kt` + `map/MapPageHtml.kt` + `map/MapHttpServer.kt` — 高德底图接入
- **地址搜索框**（高德 `AMap.PlaceSearch`，`city:'全国'` 大范围模糊匹配，独立标记图层不干扰轨迹）
- **轨迹处理 UI**（圆角/加密/平滑三个按钮 + 参数滑条）

### 已完成的 bug 修复（重点，不要回退）

1. **路线录制点偏移到 (0,0)** → `TrackJsonCodec.isValidCoordinate()` 在导入和保存时剔除非法坐标；`Track.isUsable()` 拒绝零长度路线
2. **定位闪回真实位置 / 跳到济南** → `MockLocationService` 把进度写 SharedPreferences，`START_STICKY` 重启后恢复；**没有有效路线时拒绝注入**，不注入默认坐标
3. **步频是假的** → 改成第一性变量：`v = cadence/60 × stride`，速度由步频推导，传感器和定位同源
4. **OpenJFX classifier jar 是空壳** → 必须显式写 `org.openjfx:javafx-graphics:21.0.11:win`，Gradle 不解析 Maven 的 `${javafx.platform}`
5. **Kotlin 编译器不认 `--module-path`** → 那是 javac 参数，靠 classifier jar 进 classpath 即可
6. **Gradle 内置 `:test` 在 Kotlin 2.4.x 下有 classpath bug** → `core` 和 `editor` 都用自定义 `manualTest` 任务绕开，**新增测试类要手动追加到 `args(...)`**
7. **JavaFX `loadContent()` 的内存页面禁止加载外部 `<script src>`** → 必须起本地 HTTP 服务用真实 URL（`MapHttpServer`）
8. **高德 JS API v2.0 改了加载方式** → 只导出 `AMapLoader`，必须显式调 `AMapLoader.load({key, version:'2.0'})` 才会创建 `AMap`

## 关键实现细节（必须原样保留）

### 1. 闭环绘制（`app.js` 的 `drawTrack`）

`AMap.Polyline` **默认不自动闭合**。闭环时补一条**半透明虚线**连接末点→首点，和主线视觉区分：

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

### 2. `Track.simulationPoints()`（`core/route/Track.kt`）

闭环必须把首点追加到末尾，否则模拟器走完最后一个点会**瞬移回起点**：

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

### 3. `lengthMeters()` 按 `simulationPoints()` 计长

```kotlin
fun lengthMeters(): Double {
    val pts = simulationPoints()   // 闭环含回程段
    ...
}
```

实测数字：**开放 201.2 m / 闭环 344.2 m，多出的 143 m 为回程段**。

### 4. 首末已重合的轨迹不重复追加

`simulationPoints()` 里 `if (distance < 0.01) return points`，避免长度翻倍。

### 5. 闭环时起终点标记合并

```javascript
const samePlace = t.points.length > 1 && a.lat === b.lat && a.lng === b.lng;
startMarker = new AMap.Text({ ..., text: t.loop ? '起/终' : '起', ... });
if (!t.loop && t.points.length > 1 && !samePlace) { /* 画「终」 */ }
```

闭环时起点就是终点，两个标记会重叠，所以合并成一个「起/终」。

## API 端点（原文保留）

```
POST /api/tracks/{id}/densify   {"stepMeters":5, "keepOriginal":true}
POST /api/tracks/{id}/round     {"radiusMeters":6, "minAngleDeg":45}
POST /api/tracks/{id}/smooth    {"radiusMeters":6, "stepMeters":3}
```

返回的 JSON 带 **`_meta`** 字段：

```json
"_meta": {"op":"round","radiusMeters":8.0,"before":3,"after":9,
          "lenBefore":221.3,"lenAfter":218.2}
```

`op` 取值 `densify` / `round` / `smooth`；`densify` 和 `smooth` 只有 `before`/`after`，`round` 额外有 `lenBefore`/`lenAfter`。

其他端点：`GET /api/health`、`GET /api/config`、`GET /api/tracks`、`POST /api/tracks`、`GET/PUT/DELETE /api/tracks/{id}`、`POST /api/tracks/{id}/points`、`PUT/DELETE /api/tracks/{id}/points/{index}`、`GET /api/tracks/demo`。

## 验证方式

```powershell
cd <仓库根目录>
.\build.cmd check          # 编译 + 全部测试
.\build.cmd runHttp        # 启动前后端（API :8787，前端 :8788）
.\build.cmd runEditor      # 启动 JavaFX 桌面版
.\build.cmd assembleDebug  # 打 APK
```

浏览器打开 **`http://127.0.0.1:8788/`**，**Ctrl+F5 强刷**。

**不要直接用 `gradlew.bat`** —— Android Studio 自带的 JBR 是 25，Gradle 9.3.1 的启动器不支持，会报 `25.0.4.1` 错误。`build.cmd` 会把 `JAVA_HOME` 指向 JDK 21（默认 `D:\AndroidToolchain\jdk21`，可用环境变量 `JDK` 覆盖）。

## 测试状态

- **`core` 模块 143 个测试全过**（新增 5 个闭环专项测试：`closed track length includes the closing segment`、`closed track with coincident endpoints does not double count`、`simulationPoints appends first point for closed track`、`simulationPoints is identity for open track`、`simulationPoints does not duplicate coincident endpoints`）
- **`editor` 模块 9 个测试全过**
- `app` 模块 **0 个测试**（还没写）

## 环境事实

- **Rust 已装好**：rustc 1.100.0 (0ef1bc386 2026-11-09)，cargo 1.100.0 (3acc79c0c 2026-11-05)，在 `%USERPROFILE%\.cargo\bin`
- **Tauri 前提满足**，但**是否加 Tauri 壳尚未决定**（当前纯 HTTP 模式已能用，浏览器访问即可）
- WebView2 运行时已装（Edge 149）
- Android SDK 与 JDK 21 的位置随机器而定（本机示例 `D:\AndroidToolchain\{sdk,jdk21}`，可用 `ANDROID_SDK` / `JDK` 环境变量覆盖）
- 高德 Key 需自行在 local.properties 配置（`AMAP_KEY` / `AMAP_WEB_KEY` / `AMAP_WEB_SECURITY_CODE`），申请步骤见仓库根 `CREDENTIALS.md`
- 签名 keystore：`keystore/ghostrun.jks`，口令见 local.properties，SHA1 `3F:12:F7:D4:E1:9B:24:D5:4B:92:B4:96:8F:10:04:FB:22:3A:BA:8E`

## 待办与决策点

1. **`app` 模块开发**（主要待办）：路线绘制 UI、模拟启动界面、设置页（最大速度、步频、GNSS 参数）、真机验证 `MockLocationService`
2. **Tauri 壳**：装好后是独立窗口 + 可打包 `.exe`，但**是否要做还没定**
3. **`app` 模块的测试**：目前 0 个
4. **地图底图在 Debian 上的验证**：代码零平台依赖，但没实测过

## 已知坑（改代码时注意）

1. **`gradle.properties` 里路径要转义**：`D\:/AndroidToolchain/jdk21`，否则 Lint 报 `PropertyEscape`
2. **工作区路径含中文**（"折腾"）：AGP 拒绝构建，已加 `android.overridePathCheck=true`
3. **`signingConfigs` 必须在 `buildTypes` 之前**声明，且不能 `create("debug")`（AGP 9 已自动创建），改用 `create("ghost")`
4. **新增测试类要手动追加**到 `core/build.gradle.kts` 或 `editor/build.gradle.kts` 的 `manualTest` 任务 `args(...)` 里
5. **`GraphicsContext` 的属性访问**（`gc.fill = ...`）在部分场景解析失败，用 `gc.setFill(...)` 显式调用
6. **辅助函数接收 `Canvas` 而不是 `GraphicsContext`**：JPMS 模块下 Kotlin 编译器有时解析不到 `GraphicsContext` 类名
7. **Kotlin 函数名决定 main 类名**：`EditorApp.kt` 里的 `fun main` 生成 `EditorAppKt`
8. **`build/classes/kotlin/main` 不在默认 classpath**，`JavaExec` 要显式补上
