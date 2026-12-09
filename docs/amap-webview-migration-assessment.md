# 高德原生 SDK 迁移 WebView 评估与实施方案

> 只读盘点版 + 实施记录 · GhostRun  
> 盘点基准：`main` @ `01ac7ae`（提交时间 2026-07-07）  
> 实施分支：`feat/amap-webview-migration_26_12_07`（基于 `feat/coui-hotreload_26_12_07_13_12` @ `01ac7ae`）  
> 范围：`app/`、`core/`、`editor/`、`gradle/`、`AndroidManifest.xml`、`proguard-rules.pro`、`assets/`  
> 声明：第 1–4 章为只读盘点与方案；第 5 章为拍板后的实际落地结果与偏差。  
> 说明：盘点开始前工作区已存在未提交改动（`app/build.gradle.kts`、`build.cmd`、`core/.../TrackJsonCodec.kt` 及其测试），与本报告无关，本次未触碰；报告按当前工作区内容盘点。

---

## 0. 结论先行

1. **真实用量远小于依赖体积。** Android 端只有 3 个 Kotlin 文件、约 684 行直接碰高德：一个共享地图 View、一个地理编码助手、一个 Application 隐私初始化。没有 `AMapLocationClient` 实例、没有 POI 搜索/输入提示/逆地理编码/路径规划、没有离线地图；`APSService` 只在清单里声明，从未启动。
2. **体积收益非常明确。** 当前 arm64 Release APK 为 25,607,220 字节（24.42 MiB）；其中高德 `.so` 13.15 MiB、高德 assets 7.97 MiB，合计 21.12 MiB，占 **86.5%**。移除后按现有构建方式预计落在 **2–3 MiB** 量级（需重建实测），这是本方案最大的确定性收益。
3. **桌面端不是 WebView。** `editor/` 是一个本地 HTTP 服务 + 系统浏览器（JavaFX WebView 方案已在 `docs/editor-dejfx-migration.md` 中废弃）。它没有 JS Bridge，前后端走 `fetch('/api/tracks')`；高德 JS API 2.0 的 Key 与 `securityJsCode` 由服务端替换进 `index.html`。可复用的是地图绘制/选点/搜索的 Web 代码模式，不是整套桌面 UI。
4. **主要风险不在功能，而在渲染与 Compose 集成。** 现在所有地图页都用 `TextureMapView`，代码注释明确说是为了 Compose 过渡、预测性返回缩放和圆角裁剪；WebView 是普通 View + WebGL surface，不是 TextureView。预测性返回的 `graphicsLayer` 缩放/28dp 圆角裁剪、Miuix 玻璃面板的 `layerBackdrop` 采样、WebView 自身的滚动/双击缩放/长按选择，是三个必须先在真机上验证的点。
5. **建议路线：先做 Phase 0 真机验证，再并行落地 WebView 地图与桥接；搜索只替换地理编码，优先走高德 Web 服务 REST（`HttpURLConnection`），不引入 JS 插件；最后才移除 `libs.amap`、`APSService` 与 4 条 ProGuard 规则。** 在 M1 验证通过前，保留原生实现作为可回退路径。

---

## 1. Android 端全量盘点

### 1.1 全局检索矩阵

| 检索项 | 命中位置 | 结论 |
|---|---|---|
| `com.amap.*` | `GhostRunApp.kt`、`AMapTrackView.kt`、`LocationSearchHelper.kt`；`AndroidManifest.xml`；`app/build.gradle.kts`；`gradle/libs.versions.toml`；`proguard-rules.pro` | Android 侧只有 3 个 Kotlin 文件直接引用 |
| `com.autonavi.*` | 仅 `proguard-rules.pro:47` | 无直接 API 调用 |
| `com.loc.*` | 仅 `proguard-rules.pro:48` | 无直接 API 调用 |
| `com.aps.*` | 仅 `proguard-rules.pro:49` | 无直接 API 调用 |
| `MapView` | `AMapTrackView.kt:78` 的 `TextureMapView` | 没有普通 `MapView`，统一用纹理版 |
| `AMap` | `AMapTrackView.kt` | 只有这一处地图对象操作 |
| `APSService` | `AndroidManifest.xml:87-90` | 只声明，无 `startService`，实际未启用 |
| `AMapLocationClient` | `GhostRunApp.kt:4、24-25` | 只用于 `updatePrivacyShow/Agree`，没有实例、没有定位回调 |
| `GeocodeSearch` | `LocationSearchHelper.kt:24-25` | 唯一的高德搜索能力：正向地理编码 |
| `PoiSearch` / `InputTips` / `ReGeocode` / `RouteSearch` | 0 命中 | POI、输入提示、逆地理编码、步行/骑行/驾车规划均未使用 |
| `OfflineMapManager` / `OfflineMapCity` | 0 命中 | 未实现离线地图下载/管理 |
| `updatePrivacyShow` / `updatePrivacyAgree` | `GhostRunApp.kt:24-30` | 原生 SDK 合规初始化，位于 `Application.onCreate` |
| Key 配置 | `app/build.gradle.kts:60` → `AndroidManifest.xml:83-84` 的 `AMAP_KEY`；编辑器侧 `AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE` | Android Key 是构建期注入；Web Key 只服务于桌面编辑器 |

### 1.2 依赖与构建面

| 文件 | 位置 | 内容 | 迁移影响 |
|---|---|---|---|
| `gradle/libs.versions.toml` | `:59` | `com.amap.api:3dmap-location-search:11.3.100_loc11.3.101_sea9.8.1` | 最终删除这一行 |
| `app/build.gradle.kts` | `:187` | `implementation(libs.amap)` | 最终删除 |
| `app/build.gradle.kts` | `:60` | `manifestPlaceholders["AMAP_KEY"] = localProperty("AMAP_KEY")` | 原生 Key 最终删除；新增 Web Key 的注入 |
| `app/build.gradle.kts` | `:34-44` | 按 ABI 拆分（armeabi-v7a / arm64-v8a；`-Pghostrun.emulator=true` 时额外 x86_64；`isUniversalApk = false`） | 移除 `.so` 后可取消拆分，产出单包 |
| `app/build.gradle.kts` | `:100-104` | Release `isMinifyEnabled = true`、`isShrinkResources = true` | 与 `study/apk-size/dependencies.md` 的旧记录（“release 关闭混淆”）已不一致，实际以构建脚本为准 |
| `app/build.gradle.kts` | `:131-138` | `jniLibs.useLegacyPackaging = true`、`dex.useLegacyPackaging = true` | 前者为高德 `.so` 压缩而设；后者影响 dex 体积/安装速度 |
| `AndroidManifest.xml` | `:81-84` | `com.amap.api.v2.apikey` meta-data 读 `${AMAP_KEY}` | 最终删除 |
| `AndroidManifest.xml` | `:86-90` | `com.amap.api.location.APSService`，`exported=true` | 最终删除（同时减少一个导出组件） |
| `proguard-rules.pro` | `:46-49` | 4 条 `-keep class com.amap.* / com.autonavi.* / com.loc.* / com.aps.* { *; }` | 最终删除；这也是当前 dex 里保留 2458 个高德类的原因 |
| `proguard-rules.pro` | `:89-90` | `-dontwarn com.amap.ams.gnss.GnssSoftLocator`、`net.jafama.FastMath` | 最终删除 |
| `GhostRunApp.kt` | `:21-36` | 高德隐私同意 + `MapsInitializer` 初始化，失败仅记日志 | 迁移后整段删除，启动路径更短 |
| `core/` | 全模块 | 无 `com.amap.*` 引用 | 不需要为迁移改动 |

### 1.3 按功能模块的实际调用清单

#### a) 地图渲染与交互

| 能力 | 实际实现 | 文件 / 行 | 备注 |
|---|---|---|---|
| 底图标准/卫星 | `map.mapType = if (satelliteMap) AMap.MAP_TYPE_SATELLITE else AMap.MAP_TYPE_NORMAL` | `AMapTrackView.kt:140-143` | 有真实开关，编辑/模拟/记录页均可用 |
| 暗黑底图 | 无 | 无 `MAP_TYPE_NIGHT`、无 `setMapStyle` | 当前 Miuix 深色主题下地图仍是浅色底图，这是既有视觉不一致，不是迁移新增问题 |
| 3D 建筑 / 倾角 | 没有显式 API 调用 | 无 `setBuildingEnabled`、`setTilt`、`setRotate` | 用的是 3D SDK 默认能力；没有产品化的 3D 建筑/倾角入口 |
| 折线 | `PolylineOptions().addAll(points).width(8f).color(蓝)`，闭环时首尾补齐 | `AMapTrackView.kt:294-333` | 8px 固定宽度，颜色取 `Color(0xFF4F8CFF)` 一类的蓝 |
| 标记 / 自定义图标 | 起点、终点、中间点（≤80 个）、当前定位点；图标由 Canvas 生成 Bitmap | `:315-411`、`:435-560` | 点数 >80 时跳过中间点，避免标记过多 |
| 点击选点 | `setOnMapClickListener`，GCJ→WGS 后回调 | `:413-422` | 编辑页点击加点；M3E/COUI 在首点 <20m 时切换闭环，Miuix 在首点 ≤12m 且距末点 >25m 时切换（`RouteFlowScreens.kt:152-161`、`MiuixRouteScreens.kt:448-465`） |
| 长按 / 拖拽选点 | 无 | 无 `setOnMapLongClickListener`、无 marker drag | 桌面的 marker 拖动没有移植到 Android |
| 镜头跟随 | `cameraTarget` 首次/换路线时 `animateCamera` 到 16 级；`followTarget` 按 2m/1s 阈值跟随 | `:95-117`、`:166-172` | 用户拖动地图会关闭跟随；模拟页只有 Miuix 传了 `followTarget` |
| 高频位置更新 | 1 Hz tick 更新 `currentLocation`；每次重组更新当前点 Marker；折线只在几何哈希变化时重画 | `MainUiState.kt:79-83`、`AMapTrackView.kt:264-313`、`:387-411` | 模拟跑者时是 1 Hz 点更新，不是 60 fps；桥接压力很小 |
| 缩放 | 关闭 SDK 自带缩放控件，右侧 Compose 悬浮 `MiuixMapZoomControl` 调 `animateCamera(zoomIn/zoomOut)` | `:166-172` | 注意：这个 Miuix 缩放条在所有皮肤的地图页都会出现 |

#### b) 定位能力

| 项目 | 结论 | 证据 |
|---|---|---|
| `AMapLocationClient` | **没有实例**，没有 `startLocation` / `setLocationListener` | 全仓库仅 `GhostRunApp.kt` 的 import 与两个静态隐私方法 |
| `APSService` | 仅在清单声明，未启动 | `AndroidManifest.xml:87-90`；无 `startService` 调用 |
| 蓝点定位 | 不是高德 `MyLocationStyle`；是自定义 `Marker`（`MarkerIconFactory.getCurrentLocationDot`）按 `currentLocation` 更新 | `AMapTrackView.kt:387-411` |
| 真实 GPS | 录制页用系统 `LocationManager.GPS_PROVIDER`，过滤 mock 坐标 | `RouteRecordingService.kt:3-46、54` 起 |
| 模拟定位 | 系统 TestProvider 注入，不经过高德定位 SDK | `MockLocationService` / `TestProviderManager` |
| 定位是否参与核心逻辑 | **不参与**。地图中心来自 `lastKnownLocation` / 路线首点；高德定位 SDK 对业务没有贡献 | `currentEditorCenter`、`AMapTrackView.kt:95-117` |

结论：**定位 SDK 是纯冗余**。迁移后可以连同 `AMapLocationClient`、`APSService`、隐私初始化一起删除，不会改变录制、模拟或地图中心逻辑。

#### c) 搜索与规划

| 能力 | 是否使用 | 实现 | 文件 / 行 |
|---|---|---|---|
| 正向地理编码（地址→坐标） | 是 | `GeocodeSearch` + `GeocodeQuery`，只取第一个 `GeocodeAddress` | `LocationSearchHelper.kt:23-79` |
| POI 搜索 | 否 | 无 | — |
| 输入提示 / Autocomplete | 否 | 无 | — |
| 逆地理编码（坐标→地址） | 否 | 方法空实现 | `LocationSearchHelper.kt:55-57` |
| 步行 / 骑行 / 驾车路径规划 | 否 | 无 | — |
| 搜索结果列表 / 多结果 | 否 | 只把第一个结果作为 `cameraTarget`，不落 marker | `RouteFlowScreens.kt:133-141`、`MiuixRouteScreens.kt:369-379`、`CouiRouteEditorScreen.kt:109-118` |

三个编辑页的搜索入口都调用同一个 `LocationSearchHelper.search(...)`，所以替换面只有 3 个调用点 + 1 个助手文件。这是整个迁移里最小的一块。

#### d) 离线地图与合规初始化

| 项目 | 结论 |
|---|---|
| 离线地图下载/管理 | 未实现；没有 `OfflineMapManager`、没有离线城市列表、没有下载进度 UI |
| `updatePrivacyShow/Agree` | 在 `GhostRunApp.initAmap()` 中、任何地图 View 创建之前调用；`AMapLocationClient` 与 `MapsInitializer` 两套都调了 |
| 隐私文案 | 需要随 SDK 类型变化更新：从“高德地图 Android SDK”改为“高德地图 JS API / Web 服务”；这是合规动作，不是代码动作 |
| JS API 的隐私 API | JS API 2.0 没有 `updatePrivacyShow/Agree` 这类原生 SDK 初始化接口；由宿主 App 的隐私政策与 WebView 网络请求覆盖 |

### 1.4 “代码里写了但实际未启用 / 可舍弃”清单

| 项 | 状态 | 处理建议 |
|---|---|---|
| 高德定位 SDK（`AMapLocationClient`、`APSService`、`libapssdk.so`） | 只做隐私声明，从未真正定位 | 迁移后全部删除 |
| `MapsInitializer.updatePrivacyShow/Agree` | 仅为原生地图初始化 | 随原生地图一起删除 |
| `uiSettings.zoomPosition` | 设置了位置，但同时 `isZoomControlsEnabled = false`，该配置不产生效果 | 迁移时不再保留 |
| `MAP_TYPE_NIGHT` / 暗黑底图 | 未实现 | 不属于等价迁移；可作为后续可选增强 |
| 3D 建筑 / 倾角入口 | 未实现 | 保持 JS API `viewMode:'3D'` 的默认能力即可，不新增 UI |
| 桌面端 `AMap.Scale` / `AMap.ToolBar` / `AMap.MouseTool` | 只被 loader 加载，从未实例化 | 共享脚本中删掉，减少无用插件请求 |
| 桌面端 `viewMode:'2D'` | 桌面编辑器的有意选择 | 移动端不要照搬，移动端用 3D 保持与原生一致 |

---

## 2. 桌面端编辑器的高德 Web 实现盘点

### 2.1 架构真相：不是 WebView，是本地 HTTP + 浏览器

| 事实 | 证据 |
|---|---|
| `editor` 是 Kotlin/JVM 模块，启动本地 HTTP 服务，默认 `127.0.0.1:8788` | `editor/src/main/kotlin/com/ghostrun/editor/Launcher.kt:49-62、124-133`、`HttpMode.kt:78-110` |
| 启动后打开系统默认浏览器，不是嵌入 WebView | `Launcher.kt` 的 `Desktop.browse(...)` 路径 |
| 前端与后端通过 `fetch('/api/tracks')` 通信，没有 `@JavascriptInterface` / `addJavascriptInterface` | `editor/frontend/app.js`；`EditorApiHandler.kt:21-32` 端点列表 |
| 旧 JavaFX WebView 方案已废弃：WebKit 太老，JS API 2.0 直接白屏 | `docs/editor-dejfx-migration.md` |
| 没有“桌面 WebView 桥接代码”可复用 | 全仓库无 `WebView`、`JavascriptInterface` 的编辑器实现 |

因此，第 2 步的准确结论是：**桌面端提供的是“Web 页面 + HTTP API”的参考实现，不是 Android 可直接复用的 WebView 桥**。可复用的是地图脚本与交互模式，桥需要 Android 端从零设计。

### 2.2 JS API 版本、Key 与 `securityJsCode` 注入

| 项目 | 现状 | 证据 |
|---|---|---|
| JS API 版本 | 2.0 | `index.html:368` 的 loader、`app.js:410-413` 的 `version:'2.0'` |
| 加载方式 | `AMapLoader.load({ key, version:'2.0', plugins:[...] })` | `app.js:410-413` |
| Key | `AMAP_WEB_KEY`，从仓库根 `local.properties` 读取 | `AmapWebConfig.kt:20-39` |
| 安全密钥 | `AMAP_WEB_SECURITY_CODE`，在 loader 之前写入 `window._AMapSecurityConfig` | `index.html:362-368` |
| 注入方式 | `HttpMode.serveStatic` 与 `Launcher` 在返回 `index.html` 时做字符串替换 `__AMAP_KEY__` / `__AMAP_SEC__` | `HttpMode.kt:96-100`、`Launcher.kt:157-160` |
| 密钥可见性 | 浏览器“查看源代码”即可看到 Key 与 securityJsCode；这是纯前端方案的固有风险 | 与 Android 本地 HTML 注入同一威胁模型 |
| 地图初始化 | `viewMode:'2D'`、`zoom:13`、中心济南、`resizeEnable:true` | `app.js:410-463` |
| 插件 | `AMap.Scale`、`AMap.ToolBar`、`AMap.MouseTool`、`AMap.PlaceSearch` | `app.js:413` |
| 实际使用的插件 | 只有 `AMap.PlaceSearch`；另外 3 个从未实例化 | 全文件仅此一处出现插件名 |

### 2.3 桌面端已实现能力 vs Android 端

| 能力 | 桌面编辑器 | Android | 迁移结论 |
|---|---|---|---|
| 底图样式 | 仅标准样式；无暗黑、无卫星 | 标准 + 卫星 | 移动端需补 `AMap.TileLayer.Satellite` 的切换 |
| 3D / 倾角 | `viewMode:'2D'`，无倾角 | 3D SDK 默认，无显式 UI | 移动端用 `viewMode:'3D'`，但不做额外 3D UI |
| 折线 / 标记 | `Polyline` + `CircleMarker` + `Text` 标记 | `Polyline` + 自定义 Bitmap Marker | 移动端改为 HTML/CSS Marker，视觉需按三套皮肤校准 |
| 点击加点 | 有；`elementFromPoint` 防止点中搜索框 | 有 | 移动端 Compose 浮层在 WebView 之外，不需要 `elementFromPoint` 那套 |
| 拖动点 | 有 marker 拖拽 | 无 | 不属于等价迁移，不要顺手加 |
| 搜索 | `PlaceSearch`，结果列表 + 地图 marker + InfoWindow | `GeocodeSearch`，只移动镜头 | Android 保持“只定位”，不要把桌面结果列表搬过来 |
| 逆地理编码 | 无 | 空实现 | 不需要 |
| 路径规划 | 无 | 无 | 不需要 |
| 离线地图 | 无 | 无 | 无回归 |
| 信息窗体 | 自定义 `AMap.InfoWindow` | 原生 Marker 的 title/snippet 默认气泡 | 移动端建议禁用或改成主题化 InfoWindow，避免点 marker 时误触发地图 click |

### 2.4 复用度评估：能共享什么、必须补什么

**可复用（约 60% 的地图脚本模式）**

- `AMapLoader.load` 的版本/插件加载顺序与 `_AMapSecurityConfig` 注入时序。
- `AMap.Map` 初始化参数、`resizeEnable`、`setFitView`、`setZoomAndCenter` 的用法。
- `Polyline` / `Marker` / `InfoWindow` 的创建与复用方式。
- 点击加点、闭环、搜索后定位的交互流程。
- 「不要每次 `setZoomAndCenter`，否则会重置用户缩放」这类踩坑经验（`AGENTS.md` 已记录）。

**不可复用（桌面专属）**

- 左侧路线列表、右侧表格、键盘快捷键、鼠标 hover 坐标、右键拖拽。
- `fetch('/api/tracks')` 的桌面后端；Android 的路线数据在 `TrackLibrary` / SharedPreferences。
- `AMap.PlaceSearch` 的结果列表与桌面 DOM。
- `viewMode:'2D'` 的编辑视角。

**移动端必须补齐的差异点**

| 差异 | 要求 |
|---|---|
| 触控手势 | 单指拖图、双指缩放、双指旋转/倾角；禁用 WebView 自身的页面滚动、双击缩放、长按选择 |
| 视口 / 安全区 | `viewport-fit=cover`、`user-scalable=no`、`touch-action:none`；安全区由 Compose 的 `statusBarsPadding/navigationBarsPadding` 决定，HTML 不要重复加 inset |
| 高频跑者位置 | 1 Hz `position.update`；JS 端只 `setPosition`，不要每帧 `setZoomAndCenter`；跟随开关由 Kotlin 状态驱动 |
| 虚拟源加载 | 必须用 HTTPS 虚拟源（`WebViewAssetLoader` 优先，`loadDataWithBaseURL` 备选），否则 `usesCleartextTraffic=false` 与 Key 的 Referer 都会出问题 |
| 生命周期 | `onResume/onPause` 跟随页面；`DisposableEffect` 里 `destroy()`；页面切换不保留 WebView 实例 |
| 冷启动 | WebView + loader + 瓦片首次加载比原生慢；需要骨架屏/错误态 |
| 离线 | JS API 2.0 官方只允许在线加载，禁止本地转存；WebView 缓存只能缓解，不是离线地图 |

**共享核心脚本的可行形态**

建议新增 `shared/map/map-core.js`（纯地图能力，不依赖 DOM 布局，不直接 `fetch`）：

```
createMap(container, options)
setTrack(points, style)        // points 全部为 GCJ-02
appendTrackPoint(point)
setCurrentPosition(point, opts)
setSatellite(enabled)
setFollow(enabled)
moveCamera(center, zoom)
fitTrack(points)
on(event, handler)             // click / userinteract / error / ready
```

- Android 适配层：`android-map.html` + `GhostRunBridge`；桌面适配层：现有 `app.js` 继续包一层，不急于切换。
- 打包方式：Gradle `Sync` 任务把 `shared/map/map-core.js` 复制到 `app/src/main/assets/map/`，避免双份维护；桌面端在 M1–M3 期间保持原样，避免踩到红线。
- 坐标契约：JS 只认 GCJ-02；Kotlin 在桥接边界做 WGS↔GCJ，和桌面 `EditorApiHandler.toDisplay/fromDisplay` 保持同一套约定。

**`loadDataWithBaseURL` vs `WebViewAssetLoader`**

| 方案 | 优点 | 缺点 | 结论 |
|---|---|---|---|
| `loadDataWithBaseURL` | 零新增依赖；单 HTML 可直接内联 | 相对路径资源难处理；origin 可能是 `null` 或伪造域名，Key 白名单/Referer 不可控；缓存与调试差 | 仅作为备选/应急 |
| `WebViewAssetLoader` | 真正的 `https://` 虚拟源；相对资源正常；可拦截并注入配置；无需本地 HTTP 服务 | 需要 `androidx.webkit`；需要把虚拟域名加入高德 Key 白名单 | **推荐** |
| 本地 HTTP 服务 | 与桌面一致 | 端口、生命周期、明文流量策略、额外攻击面 | 不推荐 Android 使用 |

---

## 3. 三套 UI 皮肤与宿主页面兼容风险

### 3.1 九个地图宿主页面

| 皮肤 | 页面 | 入口 | 覆盖在地图上的组件 | 关键风险 |
|---|---|---|---|---|
| M3E | 路线编辑 | `RouteFlowScreens.kt:77` `RouteEditorScreen` | 顶部/底部 `M3eMapPanel`（94% 不透明 Surface）、搜索框、底图 Chip、Miuix 缩放条 | 预测性返回缩放/圆角裁剪；缩放条皮肤不一致 |
| M3E | 模拟 | `RouteFlowScreens.kt:351` `RouteSimulateScreen` | 顶部/底部 `M3eMapPanel`、参数行 | 同上 |
| M3E | 记录 | `M3eRouteRecordScreen.kt:63` `M3eRouteRecordScreen` | 顶部/底部 `M3eCard`（`surfaceContainerHigh` 不透明卡片）、跟随/底图胶囊 | 预测性返回缩放/圆角裁剪；缩放条皮肤不一致 |
| Miuix | 路线编辑 | `MiuixRouteScreens.kt:328` `MiuixRouteEditorScreen` | 顶部 `MiuixMapTopScrim` + `MiuixGlassPanel`、底部玻璃面板、缩放条 | 玻璃 sampling；预测性返回裁剪 |
| Miuix | 模拟 | `MiuixSimulateScreen.kt:70` `MiuixSimulateScreen` | 顶部玻璃面板、底部 **可滚动** 玻璃面板（`heightIn(max=360.dp).verticalScroll(...)`）、滑块 | 玻璃 sampling；滚动容器与 WebView 的手势边界 |
| Miuix | 记录 | `MiuixRouteRecordScreen.kt:66` `MiuixRouteRecordScreen` | 顶部/底部玻璃面板、跟随胶囊 | 玻璃 sampling；预测性返回裁剪 |
| COUI | 路线编辑 | `CouiRouteEditorScreen.kt:61` `CouiRouteEditorScreen` | 顶部/底部 `CouiMapPanel`（不透明卡片 + 阴影）、搜索框 | 预测性返回缩放/圆角裁剪；缩放条皮肤不一致 |
| COUI | 模拟 | `CouiRouteSimulateScreen.kt:47` `CouiRouteSimulateScreen` | 顶部/底部不透明卡片、Tab/滑块 | 同上 |
| COUI | 记录 | `CouiRouteRecordScreen.kt:46` `CouiRouteRecordScreen` | 顶部/底部卡片、跟随胶囊 | 同上 |

补充事实：

- 地图页都是 detail 路由，三套壳的底部导航在 detail 路由下隐藏（`MainScreen.kt` / `CouiMainScreen.kt` 的 `visible = currentRoute.isDetail.not()` 一类判断），所以不存在“玻璃底栏直接压在 WebView 上”的情况。
- 全仓库没有 `ModalBottomSheet` / `BottomSheet`。用户说的“底部抽屉”在代码里是**底部玻璃卡片**或**可滚动 Column**，不是 Material BottomSheet。真正需要关注的是 `MiuixSimulateScreen` 的 360dp `verticalScroll` 面板。
- `AMapTrackView` 内部固定渲染 `MiuixMapZoomControl`，所以 M3E / COUI 地图页也会出现 Miuix 风格缩放条；这是既有技术债，迁移时可以顺势拆成“每皮肤自己的缩放控件”。

### 3.2 兼容风险清单（按严重度）

| 编号 | 风险 | 严重度 | 涉及页面 | 证据 | 处理建议 |
|---|---|---|---|---|---|
| R1 | WebView 不是 `TextureView`，预测性返回的 `graphicsLayer` 缩放 + 28dp 圆角裁剪可能黑屏、白边或不随页面缩放 | **P0** | 全部 9 页 | `AMapTrackView.kt:76-80` 注释明确选 `TextureMapView` 是为了 Compose 过渡/预测性返回/圆角裁剪；M3E `MainScreen.kt:348-360`、COUI `CouiMainScreen.kt:319-327`、Miuix `MainScreen.kt:840-848` 都做了 scale + clip | Phase 0 真机录屏验证；若异常，地图页禁用 scale 过渡，或过渡期间盖静态快照；不要直接假设 WebView 能像 TextureView 一样被裁剪 |
| R2 | Miuix 玻璃面板的 `layerBackdrop` 采样不到 WebGL/WebView 内容，可能变成纯色、发黑或“糊了个寂寞” | **P1** | Miuix 编辑/模拟/记录 | `MiuixOs4.kt:175-181` 注释已说明“地图是原生 View，Compose 的 layerBackdrop 采样不到它的像素”；`MiuixRouteScreens.kt:425-467` 把 `mapBackdrop` 传给 `AMapTrackView`；`MiuixGlassPanel` 在 `:364-427` 有 blur/非 blur 两分支 | WebView 模式下**不要**给地图挂 `Modifier.layerBackdrop`；`MiuixGlassPanel(backdrop = null)` 走非 blur 的 0.78/0.66 半透明分支，保持可读性 |
| R3 | WebView 自身滚动/双击缩放/长按文本选择抢地图手势 | **P1** | 全部 9 页 | 标准 WebView 默认支持页面滚动、双击 zoom、长按选择 | `setVerticalScrollBarEnabled(false)`、`overScrollMode=NEVER`、`setSupportZoom(false)`、`setBuiltInZoomControls(false)`；HTML `touch-action:none; user-select:none; -webkit-touch-callout:none`；`setOnLongClickListener { true }` |
| R4 | Miuix 模拟页底部 360dp 滚动面板与 WebView 的手势边界 | P2 | Miuix 模拟 | `MiuixSimulateScreen.kt:213-222` | 面板是 Compose 兄弟节点，起点在面板内由 Compose 消费，起点在地图内由 WebView 消费；无需嵌套滚动。重点测“从地图拖到面板”不会半途接管、面板滚到底不会把地图带着动 |
| R5 | Miuix 缩放条出现在 M3E/COUI 页面，视觉不统一 | P2 | M3E/COUI 编辑/模拟/记录 | `AMapTrackView.kt:166-172` 固定用 `MiuixMapZoomControl` | 迁移时把缩放控件下沉到各皮肤的 `MapHost` 外层，或统一用无皮肤的中性按钮 |
| R6 | 搜索框弹键盘触发 `adjustResize`，WebView 视口变小，AMap JS 可能重新布局/镜头跳动 | P2 | 三个编辑页 | `AndroidManifest.xml:126` `windowSoftInputMode=adjustResize` | 打开键盘时保持地图容器尺寸不变，或 JS `resizeEnable:true` + 记录中心点，键盘收起后恢复；Phase 0 测 |
| R7 | 首次进入地图页冷启动慢（WebView 初始化 + loader + 瓦片） | P2 | 全部 9 页 | 现状原生地图是进程内 View，WebView 需要 Chromium 初始化与网络加载 | 骨架屏/错误态；WebView HTTP 缓存；不要在每次返回都重建；Phase 0 量首帧 |
| R8 | Miuix 深色主题下地图仍是浅色底图，迁移后依旧突兀 | P3 | 全部 9 页 | 无 `MAP_TYPE_NIGHT` / 无 `setMapStyle` | 可选项：`map.setMapStyle('amap://styles/dark')`；属于产品增强，不作为等价迁移验收项 |

### 3.3 手势与“模糊穿透”具体结论

- **模糊穿透不会“穿透”到地图内容，而是采样不到地图内容。** 现在 Miuix 的玻璃面板本来就是“半透明底色 + 渐变兜底”，并没有真正把地图像素糊掉；换成 WebView 后要主动走非 blur 分支，否则可能出现一块偏黑/偏灰的实心面板。具体页面：`MiuixRouteEditorScreen`、`MiuixSimulateScreen`、`MiuixRouteRecordScreen`。
- **没有 BottomSheet 需要改造。** 三套壳的地图页没有 `ModalBottomSheet`；唯一可滑动覆盖层是 `MiuixSimulateScreen` 的 360dp Column。它是 Compose 的兄弟节点，不是 WebView 的子 View，因此不会出现“WebView 嵌套滚动”那种官方明确不支持的场景。
- **真正的手势冲突来自 WebView 自身。** 页面滚动、双击缩放、长按选择、文本选择必须全部关闭；地图的拖拽/缩放/旋转/tilt 才会落到 AMap JS。
- **预测性返回是全局风险。** 三个壳都对整页做 `scale + 28dp clip`，地图只是页面里最大的那个子 View；WebView 的 WebGL surface 在缩放/裁剪时的表现必须逐页验证，尤其是 Miuix 的 `NavDisplay` expansion 过渡（`MainScreen.kt:862-870`）。

### 3.4 当前 Key 配置与设置页改造点

| 项目 | 现状 | 迁移后 |
|---|---|---|
| Android 原生 Key | `AMAP_KEY` 在 `local.properties`，构建期写入 Manifest；通常绑定包名 + Release SHA1 | 原生 SDK 删除后不再需要；可从 `local.properties` 移除（保留旧版本回滚时可暂留） |
| 桌面 JS Key | `AMAP_WEB_KEY` + `AMAP_WEB_SECURITY_CODE`，页面由 `127.0.0.1` 提供；若控制台配置了域名白名单，需确认其覆盖桌面源 | Android 需要独立的 `AMAP_WEB_KEY_ANDROID` + `AMAP_WEB_SECURITY_CODE_ANDROID`，或确认同一个 Key 的白名单能同时容纳桌面和 Android 的虚拟源 |
| Web 服务 Key | 目前没有 | 若采用 REST 地理编码，新增 `AMAP_WEB_SERVICE_KEY`（Web 服务类型，和 JS Key 不是同一种） |
| 设置页 | 没有任何 Key 输入/地图诊断入口；只有页面级的“标准/卫星”胶囊 | 不建议让用户输入 Key；在三套设置页的“关于/诊断”区增加只读状态：Key 是否配置、WebView 版本、地图 ready/error、清除地图缓存、重新加载 |
| 构建 CI | `.github/workflows/android-build.yml:9` 明确注释“AMAP_KEY 留空 → 地图不可用（有意为之）”；`:72-77`、`:127-130`、`:174-179` 分别注入 Android/Web Key | 新增 Android Web Key/security code 的 secret 注入；空值时地图进入明确错误态，而不是白屏 |
| 安全 | `securityJsCode` 在客户端必然可被提取 | 域名白名单 + 配额监控 + 独立 Key；高安全场景才考虑代理转发，当前校园 App 不建议为此加服务端 |

设置页最小改造点：

- `MiuixSettingsScreen` / `M3eSettingsScreen` / `CouiSettingsScreen` 的“关于”或“诊断”分组，加一个 `MapDiagnosticsCard`。
- 字段：`WebView version`、`AMap JS 2.0 ready/error`、`Key configured yes/no`、`last error code`。
- 操作：“清除地图缓存”“重新加载地图”。不提供 Key 明文显示。

---

## 4. 分阶段迁移蓝图与接口草案

### 4.1 双向 JS Bridge 协议草案

#### 架构

```
Compose 状态 (Track/currentLocation/satellite/follow)
        │
        ▼
MapHost（Kotlin 接口，Native/Web 两实现）
        │  evaluateJavascript("GhostRunMap.dispatch(<json>)")
        ▼
WebView (android-map.html + map-core.js + AMap JS API 2.0)
        │  @JavascriptInterface
        ▼
MapBridge → MainHandler.post → Compose 状态
```

原则：**WebView 只做渲染，不做数据所有权。** 路线、点位、坐标转换、撤销栈、录制状态全部留在 Kotlin/`core`；JS 不持久化、不回写路线 JSON。Kotlin→JS 建议用 `JSONObject.quote(frame.toString())` 包一层字符串，JS 侧 `JSON.parse`，避免手拼 JSON 的转义问题。

#### Kotlin → JS 指令

统一信封：

```json
{ "v": 1, "seq": 12, "cmd": "track.replace", "payload": { } }
```

| 指令 | payload | 说明 |
|---|---|---|
| `map.init` | `{ "viewMode":"3D", "zoom":16, "center":[lat,lng], "mapStyle":"normal", "satellite":false, "resizeEnable":true }` | 页面首次 ready 后调用一次；`center` 为 GCJ |
| `track.replace` | `{ "trackId":"...", "loop":true, "points":[[lat,lng,alt?]...], "style":{ "color":"#4F8CFF", "width":8, "waypointLimit":80 } }` | 结构性变化（新建、撤销、处理、保存）时全量替换 |
| `track.append` | `{ "point":[lat,lng,alt?] }` | 录制预览逐点追加，避免每秒全量重发 |
| `track.clear` | `{}` | 清空 |
| `position.update` | `{ "point":[lat,lng]|null, "title":"...", "snippet":"...", "follow":true }` | 1 Hz；`follow` 由 Kotlin 状态决定 |
| `camera.move` | `{ "center":[lat,lng], "zoom":16, "durationMs":300 }` | 搜索定位、返回路线 |
| `camera.fit` | `{ "points":[[lat,lng]...], "padding":{ "top":120, "bottom":260 } }` | 首次进入/换路线；padding 只做视觉留白，不用来替代 Compose 布局 |
| `layer.set` | `{ "type":"standard"|"satellite" }` | 卫星用 `AMap.TileLayer.Satellite` 加/删，不改 mapStyle |
| `theme.set` | `{ "dark":true }` | 可选；`setMapStyle('amap://styles/dark')`，卫星图层下忽略 |
| `interaction.set` | `{ "enabled":true }` | 页面切换/过渡期间可临时关闭 |
| `diagnostics.ping` | `{}` | 返回 `onReady` 或 `onError`，用于设置页自检 |

约定：

- `points` 一律 `[lat, lng, alt?]`，**GCJ-02**；Kotlin 在发送前用 `CoordTransform.wgs84ToGcj02` 转换。**JS 收到后统一构造 `new AMap.LngLat(lng, lat)`，不要把 `[lat,lng]` 数组直接传给 AMap**（AMap JS 的数组/构造器顺序是 `lng,lat`）。
- `track.replace` 只发显示所需字段；不把 `TrackJsonCodec` 的 `wgsLat/wgsLng` 直接丢给 JS。
- 高频只走 `position.update`；1 Hz 下 `evaluateJavascript` 开销可忽略。
- `seq` 单调递增；`map.init` 之前的指令进入 Kotlin 侧队列，`onReady` 后按序 flush；`position.update` 只保留最后一帧。

#### JS → Kotlin 回调

```kotlin
interface MapBridge {
    @JavascriptInterface fun onReady(payload: String)
    @JavascriptInterface fun onMapClick(lat: Double, lng: Double)
    @JavascriptInterface fun onUserInteract(type: String)
    @JavascriptInterface fun onCameraChange(payload: String)
    @JavascriptInterface fun onError(code: Int, message: String, phase: String)
    @JavascriptInterface fun onFrameAck(seq: Int)
}
```

| 回调 | 参数 | Kotlin 处理 |
|---|---|---|
| `onReady` | `{ "mapVersion":"2.0", "dpr":2.75, "webViewVersion":"..." }` | 标记 ready，flush 队列，记录诊断信息 |
| `onMapClick` | `lat, lng`（GCJ） | `CoordTransform.gcj02ToWgs84` → `GeoPoint` → 现有 `onMapClick` 逻辑（加点/闭环） |
| `onUserInteract` | `"drag"|"zoom"|"rotate"|"tilt"` | 关闭 `followTarget`；不要因为程序化 `setCenter` 误触发，JS 侧用 `programmatic` 标志抑制 |
| `onCameraChange` | `{ "center":[lat,lng], "zoom":16, "pitch":0, "rotation":0 }` | 仅用于诊断/状态显示；100ms 节流，不参与核心 |
| `onError` | `code, message, phase` | `phase` = `load|auth|render|tile`；显示错误卡片/设置页诊断，不崩溃 |
| `onFrameAck` | `seq` | 仅 debug 性能统计，release 可空实现 |

线程与生命周期：

- `@JavascriptInterface` 运行在 WebView 的 JavaBridge 线程，不能直接改 Compose 状态；统一 `mainHandler.post { ... }`。
- Kotlin→JS 必须在主线程调用 `evaluateJavascript`；WebView 未 ready 时只缓存，不调用。
- `DisposableEffect` 中 `webView.stopLoading(); webView.destroy()`；页面不可见时 `onPause()`，恢复时 `onResume()`。
- 不使用 `pauseTimers()` 这种进程级 API，避免影响其他 WebView。

安全设置：

- `javaScriptEnabled = true`，`domStorageEnabled = true`，`allowFileAccess = false`，`allowContentAccess = false`，`mixedContentMode = NEVER_ALLOW`。
- `shouldOverrideUrlLoading` 只允许 `https://appassets.androidplatform.net`（或自定义虚拟域）与 `about:blank`，其余交系统浏览器。
- `WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)`；Release 关闭。
- `@JavascriptInterface` 的 ProGuard 规则已经存在（`proguard-rules.pro:26-28`），不需要新增。

### 4.2 搜索/规划替代方案：JS 插件 vs REST

先看真实用量：Android 只用**正向地理编码**，一次请求、只取第一个结果、只把结果当 `cameraTarget`；没有 POI 列表、没有自动补全、没有路径规划。因此不需要 `PlaceSearch` / `Walking` / `Riding` / `Driving` 插件。

| 维度 | JS 插件（`AMap.Geocoder`） | REST Web 服务（`v3/geocode/geo`） |
|---|---|---|
| 新增依赖 | 无（JS API 已经在了） | 无（`HttpURLConnection` + 现有 `org.json`） |
| Key 类型 | Web 端（JS API）Key + securityJsCode | **Web 服务** Key（不同类型，需单独申请） |
| 调用位置 | WebView 内，结果经 Bridge 回 Kotlin | Kotlin `Dispatchers.IO`，直接返回结果 |
| 错误处理 | JS 错误码 → Bridge → UI，链路长 | HTTP/`status`/`infocode` 直接映射，易测试 |
| 可测试性 | 需要 WebView/真机 | 可用本地 fake server/JVM 测试 |
| 插件载荷/首屏 | 多一个插件请求 | 0 |
| 未来 POI/路线扩展 | 插件生态完整 | REST 也有 `/v3/place/text`、`/v3/direction/*`，足够 |
| 安全 | securityJsCode 前端可见 | Web 服务 Key 在客户端同样可见；可开数字签名/配额 |
| 结论 | 只有在需要“地图内直接出 POI 图层/自动补全”时才考虑 | **推荐**：当前只做地理编码，REST 更简单、更稳、更好测 |

推荐实现（草案）：

```kotlin
suspend fun geocode(address: String): Result<GeoPoint> = withContext(Dispatchers.IO) {
    val url = URL("https://restapi.amap.com/v3/geocode/geo?" +
        "key=${BuildConfig.AMAP_WEB_SERVICE_KEY}&address=${URLEncoder.encode(address, "UTF-8")}")
    val conn = url.openConnection() as HttpURLConnection
    conn.connectTimeout = 5000
    conn.readTimeout = 5000
    try {
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        if (json.optString("status") != "1") {
            return@withContext Result.failure(MapSearchException(json.optString("info"), json.optString("infocode")))
        }
        val loc = json.getJSONArray("geocodes").getJSONObject(0).getString("location") // "lng,lat"
        val lng = loc.substringBefore(',').toDouble()
        val lat = loc.substringAfter(',').toDouble()
        val gcj = GeoPoint(lat, lng) // 高德返回 GCJ-02
        Result.success(CoordTransform.gcj02ToWgs84(gcj))
    } finally {
        conn.disconnect()
    }
}
```

要点：

- 保持现有的“坐标输入优先本地解析”快路径；只有地址文本才走网络。
- `status != "1"` 时把 `info`/`infocode` 映射成现有提示语；不要把所有失败都显示成“未找到”。
- `geocodes` 为空时返回“未找到目标地点”。
- 如果后续要 POI 列表，可加 `/v3/place/text`，仍由 Kotlin 解析并交给 Compose 列表；不建议为此引入 JS `PlaceSearch`，否则结果列表还要从 JS 回传，链路更复杂。
- 若未来要做步行/骑行导航，REST `/v3/direction/walking` 返回折线坐标，Kotlin 解析后 `track.replace` 即可；不需要 `AMap.Walking` 插件。

### 4.3 分阶段里程碑

#### M0 · Phase 0 真机验证（不写业务代码）

**目标**：用最小 demo 验证“WebView + JS API 2.0 + 虚拟源 + Compose 宿主”是否成立。

- 新建 debug-only 的 probe 页面（不进入 release 导航）：`WebViewAssetLoader` 提供 `https://appassets.androidplatform.net/assets/map-probe/index.html`，加载 AMap JS 2.0，画一条折线 + 一个 marker + 卫星切换。
- 在 API 31 真机/模拟器、MIUI/ColorOS 各一台验证：Key/域名白名单、WebGL、首帧、拖拽/双指/双击、长按、预测性返回、深色主题。
- 额外验证：`securityJsCode` 注入、`INVALID_USER_DOMAIN` 复现与修复、WebView 版本过低时的错误提示。

**Gate（不过不改业务）**：

1. `onReady` 在 3 秒内触发，首帧可见；
2. 单指拖图/双指缩放无页面滚动、无双击页面缩放；
3. 预测性返回缩放/圆角裁剪不黑屏（至少可接受）；
4. Miuix 玻璃面板在 WebView 上不出现黑块（改 `backdrop=null` 后）；
5. 记录页 1 Hz 位置更新 5 分钟无内存飙升/ANR。

#### M1 · WebView 地图与桥接（与原生并行）

**目标**：不改 9 个宿主页面的业务逻辑，只把 `AMapTrackView` 内部换成可切换的 `MapHost`。

- 新增 `MapHost` 接口：`setTrack` / `appendTrackPoint` / `setCurrent` / `setSatellite` / `setFollow` / `moveCamera` / `fitTrack`。
- `NativeMapHost` 包装现有 `TextureMapView` 逻辑；`WebMapHost` 包装 `WebView` + `MapBridge`。
- `AMapTrackView` 变成壳：根据 debug 开关选择 host；release 仍默认 native，直到 M3 收尾。
- 新增 `app/src/main/assets/map/{android-map.html,map-core.js,map-mobile.css}`；`androidx.webkit` 仅用于 `WebViewAssetLoader`。
- 三套皮肤的 9 个页面逐一对比：编辑加点、闭环、撤销、清空、处理、搜索定位、录制预览、模拟跟随、卫星切换、缩放按钮。

**Gate**：

- 9 页 × 3 皮肤（浅色/深色）截图对比，功能无缺失；
- 1 Hz 位置更新与折线追加不闪烁；
- 预测性返回、底部面板滚动、键盘弹出无阻断；
- 返回/重进页面无 WebView 泄漏。

#### M2 · 替换搜索与定位

- `LocationSearchHelper` 改为 REST 地理编码（或先保留接口、内部换实现），三个编辑页调用点不变。
- 删除 `GeocodeSearch` 调用与 `pendingCallback` 单槽逻辑，改为可取消的 `suspend` 请求；AMap 依赖本身留到 M3 再删。
- **M2 期间原生地图仍可能是 release 默认引擎，`GhostRunApp` 的 `MapsInitializer` 隐私初始化必须保留到 M3**；否则原生地图可能不渲染。
- 更新隐私文案与 `CREDENTIALS.md`；新增 `AMAP_WEB_SERVICE_KEY`（如果走 REST）。
- 验证：纯地址、纯坐标、模糊地址、超时、配额错误、空结果，各三条。

**Gate**：

- 三个编辑页搜索结果与原生结果在同一地点误差可接受（GCJ/WGS 转换一致）；
- 无网络/无 Key 时有明确提示，不白屏、不崩溃；
- 录制、模拟、地图中心逻辑不受影响。

#### M3 · 彻底移除原生 SDK

- 删除 `gradle/libs.versions.toml` 的 `amap` 行、`app/build.gradle.kts` 的 `implementation(libs.amap)` 与 `AMAP_KEY` placeholder。
- 删除 `AndroidManifest.xml` 的 `com.amap.api.v2.apikey` meta-data 与 `APSService`。
- 删除 `proguard-rules.pro` 的 4 条 `-keep` 与 2 条 `-dontwarn`；保留 `@JavascriptInterface` 规则。
- 删除 `GhostRunApp` 的 `initAmap()`；确认 Application 启动顺序不受影响。
- 构建 `release`，检查 `mapping.txt` 中不再有 `com.amap.*`，`unzip -l` 中不再有 `libAMapSDK`、`libapssdk`、`assets/ae/res.zip`。

**Gate**：

- Release arm64 安装、启动、9 页地图全部可用；
- LSPosed 模块入口仍加载（见红线）；
- `:core:manualTest`、`:editor:manualTest` 全绿；
- APK 体积达到预期（见 4.4）。

#### M4 · 打包策略与 ABI 收尾

- 移除 `splits.abi`（不再需要按 ABI 拆 `.so`），产出 universal APK。
- 移除 `jniLibs.useLegacyPackaging`（没有 native libs 后无意义）。
- 评估 `dex.useLegacyPackaging`：默认保留 `true`（压缩 dex，优先体积）；只有在实测安装/冷启动不可接受时才改 `false`。
- 更新 `build.cmd`、`README`、`docs/dependencies.md`、CI 的 `release-v8a` 命令为 `release`。
- 验证 x86_64 模拟器：此前因缺少 AMap `.so` 无法进地图页，移除后应可正常跑地图与截图测试。

**Gate**：

- 一个 universal APK 覆盖 arm64-v8a / armeabi-v7a / x86_64；
- Release 体积、冷启动、安装时长三项有对比数据；
- 模拟器 `x86_64` 地图页不再 UnsatisfiedLinkError。

#### M5 · 硬化与可选增强

- 设置页地图诊断卡（WebView 版本、Key 状态、last error、清缓存/重载）。
- WebView 版本过低/被禁用时的降级提示。
- 可选：深色地图样式、标记聚合（长路线）、InfoWindow 主题化。
- 可选：桌面端接入 `shared/map-core.js`（移动端稳定后再做，避免红线）。
- 文档更新：`AGENTS.md` 的高德约定改为 JS API/Web 服务约定；`CREDENTIALS.md` 增加 Android Web Key/Security Code/Web 服务 Key。

### 4.4 打包与体积评估（基于实测 APK）

当前 `app-arm64-v8a-release.apk` 实测：

| 条目 | 压缩后 | 原始 | 说明 |
|---|---:|---:|---|
| APK 总计 | **24.42 MiB** | — | 25,607,220 字节 |
| `lib/arm64-v8a/libAMapSDK_MAP_v11_3_100.so` | 12.81 MiB | 32.90 MiB | 高德 3D 地图 native |
| `lib/arm64-v8a/libapssdk.so` | 0.34 MiB | 0.82 MiB | 高德定位 native |
| `assets/*`（219 个文件） | 7.98 MiB | 8.46 MiB | 其中除 `assets/xposed_init`（40B）与 `assets/dexopt/*`（约 10KB）外均为高德资源 |
| `classes.dex` | 3.15 MiB | 6.79 MiB | `mapping.txt` 中高德相关类映射 2458 / 7124，约占 34.5% |
| 其他（manifest/res/META-INF） | 约 0.08 MiB | — | — |

高德直接条目合计：**13.15 + 7.97 = 21.12 MiB**，占 APK 的 **86.5%**。移除后即使完全按现有构建方式，理论上限是 **3.30 MiB**；再考虑 R8 去掉 2458 个高德类与相关字符串，实际预计 **2–3 MiB**，需要重建后以 zip 条目为准。

打包建议：

| 配置 | 现状 | 建议 | 理由 |
|---|---|---|---|
| `splits.abi` | 开启，默认 armeabi-v7a / arm64-v8a；`universalApk=false` | **移除拆分，产出单包** | 拆分只为高德 `.so` 服务；没有 native libs 后 universal 包不会显著变大，还能恢复 32 位与模拟器。若坚持只交付 arm64，可改为 `abiFilters("arm64-v8a")`，但会失去 32 位/模拟器覆盖 |
| `jniLibs.useLegacyPackaging` | `true` | **移除/不设置** | 没有 `.so` 可压；保留会让配置语义误导后来人 |
| `dex.useLegacyPackaging` | `true`（压缩 dex） | **默认保留 `true`** | 体积优先；改成 `false` 会把 dex 变 STORED，APK 变大（当前 raw 6.79MB vs comp 3.15MB，移除高德后差值仍约 1–2MB）。只有在安装/冷启动实测明显收益时才改 |
| `isMinifyEnabled` / `isShrinkResources` | `true` / `true` | 保持 | 不要为了“排查白屏”在 release 关混淆；用 debug 复现 |
| `build.cmd` | `release-v8a` | 改为 `release` | 与 universal APK 对齐 |

### 4.5 保护红线

1. **不得影响 `libxposed` 模块入口与加载。**
   - 不动 `app/src/main/assets/xposed_init`（内容 `com.ghostrun.app.xposed.GhostRunModule`）。
   - 不动 `app/src/main/resources/META-INF/xposed/java_init.list`、`module.prop`、`scope.list`。
   - 不动 `GhostRunModule`、provider、`xposed` 相关 ProGuard keep。
   - 新增 WebView assets 不能与 `assets/xposed_init` 重名；`shrinkResources` 后要确认 `xposed_init` 仍在 APK 里。
   - M3 验收时用 LSPosed 实机确认模块仍能加载、scope 仍生效。

2. **不得破坏 `:core` 坐标转换与路线 JSON 互通。**
   - `core/src/main/kotlin/com/ghostrun/core/geo/CoordTransform.kt`、`io/TrackJsonCodec.kt`、`route/Track.kt` 不改。
   - JS 只接收 GCJ-02；路线落盘仍是 `wgsLat/wgsLng`；桥接点击回调回到 Kotlin 后再转 WGS。
   - WebView 不允许“反向写回”路线；所有编辑仍走 `MainUiActions` 与 `TrackLibrary`。
   - 与桌面互通：`EditorApiHandler` 的 WGS↔GCJ 边界不变；移动端和桌面看到同一条路线应落在同一位置。

3. **不得破坏桌面端编辑器功能。**
   - `EditorApiHandler` 的端点、JSON 字段、`toDisplay/fromDisplay` 不改。
   - `editor/frontend/index.html` / `app.js` 在 M1–M3 期间保持原样；共享脚本只做“新增”，不强迫桌面切换。
   - 验收：`./gradlew :editor:manualTest`、`./gradlew :core:manualTest`、`./gradlew :editor:runHttp` 全绿；桌面新建/编辑/导出/搜索仍可用。

4. **不得破坏 Release 签名与分发。**
   - 不改 `applicationId`、`versionName`、签名配置；Web Key 的域名白名单与 Android 包名/SHA1 解耦，但不要换包名。
   - 新增 `androidx.webkit` 后确认 minSdk 31 仍兼容；`usesCleartextTraffic=false` 不变。
   - 不把 debug WebView 调试开关、Key 日志带入 release。

5. **合规与隐私。**
   - 更新隐私政策：从“高德地图 Android SDK”改为“高德地图 JS API / Web 服务 API”，说明会向 `webapi.amap.com` / `restapi.amap.com` 发起网络请求。
   - 不把 `securityJsCode` 写进日志、崩溃上报或设置页。
   - 若走 REST，Web 服务 Key 建议开启数字签名或至少配额告警。

### 4.6 待拍板决策与风险登记

**需要你拍板的 5 件事**

1. **3D 还是 2D？** 建议 `viewMode:'3D'`，与原生 3D SDK 的默认观感一致；桌面继续 2D。
2. **要不要深色地图？** 建议先不做等价迁移，M5 再作为可选增强；否则验收范围会扩大。
3. **JS Key 复用还是独立？** 建议 Android 单独申请一个 Web 端（JS API）Key + securityJsCode，避免和桌面端的域名白名单/配额互相牵制。
4. **REST 走不走数字签名？** 建议先不加签名，启用配额告警；如果 Key 泄露/被盗刷再补签名。
5. **M1 期间是否保留双引擎？** 建议只在 debug 保留 `MapHost` 双实现，release 不暴露切换开关；M3 后删除 native 实现。

**风险登记（简表）**

| 风险 | 概率 | 影响 | 缓解 |
|---|---|---|---|
| Key 域名白名单/Referer 不通过，`INVALID_USER_DOMAIN` | 中 | 高 | Phase 0 先验证；独立 Key；必要时临时清空白名单定位 |
| 旧 WebView/WebGL 不可用 | 中 | 高 | 启动时检查 `WebViewCompat.getCurrentWebViewPackage`；错误卡片引导更新 |
| 预测性返回缩放/裁剪黑屏 | 高 | 中 | 地图页禁用 scale 过渡或过渡期盖快照 |
| Miuix 玻璃采样发黑 | 中 | 中 | WebView 模式 `backdrop=null`，走非 blur 分支 |
| 手势被 WebView 抢走 | 中 | 高 | 关闭页面滚动/双击/长按选择 + CSS `touch-action:none` |
| 冷启动慢/内存高 | 中 | 中 | 骨架屏、缓存、避免重复创建；Phase 0 量数据 |
| 搜索 REST 配额/超时 | 低 | 中 | 超时 5s、错误映射、配额告警 |
| 桌面端被共享脚本误伤 | 低 | 高 | M1–M3 不动桌面；共享脚本只加不改 |

---

## 5. 实施记录（2026-12-07）

### 5.1 实际落地内容

| 项 | 落地方式 |
|---|---|
| 地图渲染 | `app/src/main/kotlin/com/ghostrun/app/ui/map/TrackMapView.kt` 用 `WebView` 替代 `TextureMapView`；9 个宿主页只改 import/函数名，调用签名保持不变 |
| 地图页面 | `app/src/main/assets/map/android-map.html` + `map-core.js`；AMapLoader 2.0、3D 底图、卫星图层、折线/起终/途经点/当前蓝点、点击选点、镜头移动/缩放/跟随节流 |
| 资源加载 | 虚拟源 `https://appassets.androidplatform.net/assets/map/android-map.html`；自定义 `shouldInterceptRequest` 拦截 `/assets/map/*`，未引入 `androidx.webkit` |
| Key 注入 | HTML 内 `__AMAP_KEY__` / `__AMAP_SEC__` 在拦截时字符串替换，不把 security code 放进 URL；`BuildConfig.AMAP_WEB_KEY` / `AMAP_WEB_SECURITY_CODE` / 可选 `AMAP_WEB_SERVICE_KEY` |
| 桥协议 | Kotlin→JS：`map.init`、`track.replace`、`track.append`、`track.clear`、`position.update`、`camera.move`、`camera.zoom`、`camera.fit`、`layer.set`、`theme.set`、`interaction.set`、`search.geocode`、`diagnostics.ping`；JS→Kotlin：`onReady`、`onMapClick`、`onUserInteract`、`onError`、`onFrameAck`、`onDiagnostics`、`onSearchResult` |
| 地理编码 | `LocationSearchHelper` 改为“本地经纬度 → 当前 WebView 的 `AMap.Geocoder` → REST `/v3/geocode/geo`（`HttpURLConnection`）”，不引入新网络库 |
| 原生 SDK 移除 | 删除 `AMapTrackView.kt`、`libs.amap`、`AMAP_KEY` placeholder、Manifest 高德 meta/APSService、4 条 ProGuard keep + 2 条 dontwarn、`GhostRunApp.initAmap()` |
| 玻璃面板 | Miuix 三个地图页把 `mapBackdrop` 置空：WebView 是独立渲染表面，`layerBackdrop` 采不到像素，继续挂会发黑；退回非 blur 半透明分支 |
| 重载恢复 | `onPageStarted` 重置 `RenderState` 与 `MapBridge.initialized`，`onPageFinished` 重发 `map.init`，避免 WebView 进程恢复后空白 |

### 5.2 与盘点方案的偏差

1. **没有做 M1 双引擎。** 直接替换为 WebView，原生实现随 M3 一起删除；回退依赖 git 分支，而不是运行时开关。
2. **没有用 `WebViewAssetLoader`。** 用自定义 `shouldInterceptRequest` + 内存流，少一个 `androidx.webkit` 依赖；虚拟源域名仍保持 `appassets.androidplatform.net`。
3. **搜索没有走 JS API 的 `AMap.PlaceSearch` 插件。** 现有产品只做“地址/坐标 → 点”，`AMap.Geocoder` 足够；POI 搜索/输入提示/路径规划本来就没有调用点。
4. **REST 作为无地图页回退。** 有地图页时优先用 JS Geocoder（复用同一 Key）；只有地图页不存在时才要求 `AMAP_WEB_SERVICE_KEY`。
5. **M4 的打包调整未做。** 仍保留 ABI splits、`jniLibs.useLegacyPackaging=true`、`dex.useLegacyPackaging=true`；因为 `build.cmd release-v8a` / CI 依赖 `app-arm64-v8a-release.apk` 命名，先不动。
6. **深色地图、独立 Android Key 未强制。** 支持 `AMAP_WEB_KEY_ANDROID` 优先，但不配也能用桌面 Key；底图仍为标准样式。

### 5.3 构建与验证结果

| 项 | 结果 |
|---|---|
| `:app:compileDebugKotlin` | 通过 |
| `:app:assembleDebug` | 通过（含 x86_64 模拟器包） |
| `:app:assembleRelease` | 通过（R8 + resource shrink） |
| `:core:manualTest :editor:manualTest` | 通过；core 203 项、editor 9 项 |
| Release arm64 APK | `app-arm64-v8a-release.apk` 2,235,640 字节 / **2.13 MiB**（原 24.42 MiB） |
| Release v7a APK | `app-armeabi-v7a-release.apk` 2,235,390 字节 / 2.13 MiB |
| 高德残留 | Release 无 `libAMapSDK_MAP*`、`libapssdk`、`assets/ae/*`；`mapping.txt` 中 `com.amap.*` / `com.autonavi.*` / `com.loc.*` / `com.aps.*` 命中 0 |
| libxposed | `assets/xposed_init`、`META-INF/xposed/java_init.list`、`module.prop`、`scope.list` 均在；Manifest 的 `xposedmodule`、`XposedProvider`、`StepProvider` 未动 |

### 5.4 尚未验证 / 仍需真机确认

- 未在真机或模拟器上实际跑通地图：本机无连接设备，x86_64 AVD 因缺少硬件加速无法启动；当前 Key 也为空。
- 未验证高德 Web 端 Key 的域名白名单是否接受 `appassets.androidplatform.net`，以及 `securityJsCode` 在 WebView 中的实际行为。
- 未验证 WebGL 可用性、首帧耗时、WebView 内存占用。
- 未验证预测性返回的 `graphicsLayer` scale + 28dp 圆角裁剪在 WebView 上的表现（可能黑屏/白边/不随页面缩放）。
- 未验证 Miuix 玻璃面板在 `backdrop=null` 下的实际观感（应退回半透明，不再发黑）。
- 未验证 Miuix 模拟页底部 `heightIn(max=360.dp).verticalScroll` 与 WebView 手势的边界。
- 未跑 GitHub Actions，未做 LSPosed 实机加载验收，未做桌面 `:editor:runHttp` 手工验收。

---

## 附录 A：关键证据索引

| 主题 | 文件:行 |
|---|---|
| 高德依赖 | `gradle/libs.versions.toml:59`、`app/build.gradle.kts:187` |
| Android Key | `app/build.gradle.kts:60`、`AndroidManifest.xml:81-84` |
| APSService | `AndroidManifest.xml:86-90` |
| ProGuard 4 条 | `proguard-rules.pro:46-49` |
| ProGuard dontwarn | `proguard-rules.pro:89-90` |
| JS Bridge keep 规则 | `proguard-rules.pro:26-28` |
| 隐私初始化 | `GhostRunApp.kt:21-36` |
| TextureMapView | `AMapTrackView.kt:76-80` |
| 地图类型/卫星 | `AMapTrackView.kt:140-143` |
| 点击选点 | `AMapTrackView.kt:413-422` |
| 当前定位 Marker | `AMapTrackView.kt:387-411` |
| 折线/标记 | `AMapTrackView.kt:294-411` |
| 缩放控件 | `AMapTrackView.kt:166-172` |
| 地理编码 | `LocationSearchHelper.kt:23-79` |
| 搜索调用点 | `RouteFlowScreens.kt:133-141`、`MiuixRouteScreens.kt:369-379`、`CouiRouteEditorScreen.kt:109-118` |
| 真实 GPS | `RouteRecordingService.kt:3-46、54` |
| Miuix 玻璃限制说明 | `MiuixOs4.kt:175-181` |
| Miuix 玻璃面板 blur 分支 | `MiuixOs4.kt:364-427` |
| Miuix 模拟滚动面板 | `MiuixSimulateScreen.kt:213-222` |
| Miuix 地图页玻璃 | `MiuixRouteScreens.kt:425-467`、`MiuixSimulateScreen.kt:115-139`、`MiuixRouteRecordScreen.kt:128-167` |
| M3E 预测性返回缩放 | `m3e/MainScreen.kt:348-360` |
| COUI 预测性返回缩放 | `coui/CouiMainScreen.kt:319-327` |
| Miuix NavDisplay 过渡 | `miuix/MainScreen.kt:840-848、862-870` |
| 桌面启动/HTTP | `editor/.../Launcher.kt:49-62、124-133、157-160`、`HttpMode.kt:96-100` |
| 桌面 Key 注入 | `AmapWebConfig.kt:20-39`、`HttpMode.kt:96-100`、`Launcher.kt:157-160` |
| 桌面 JS API 版本/插件 | `editor/frontend/index.html:362-373`、`app.js:410-413` |
| 桌面搜索 | `editor/frontend/app.js:623-710` |
| 桌面 API 列表 | `editor/.../EditorApiHandler.kt:21-32` |
| 桌面旧 WebView 方案废弃 | `docs/editor-dejfx-migration.md` |
| x86_64 无 `.so` 会崩 | `app/build.gradle.kts:26-27` 注释 |

## 附录 B：APK 实测明细

```text
app-arm64-v8a-release.apk
  total            25,607,220 bytes / 24.42 MiB
  libAMapSDK_MAP   12.81 MiB comp / 32.90 MiB raw
  libapssdk         0.34 MiB comp /  0.82 MiB raw
  assets           7.98 MiB comp /  8.46 MiB raw (219 files)
  classes.dex      3.15 MiB comp /  6.79 MiB raw
  AMap-related     21.12 MiB comp (86.5% of APK)
```

## 附录 C：参考资料

- 高德 JS API 2.0 准备（Key 与安全密钥）：https://lbs.amap.com/api/javascript-api-v2/prerequisites
- 高德 JS API 2.0 加载（只允许在线加载，禁止本地转存）：https://lbs.amap.com/api/jsapi-v2/guide/abc/load
- 高德 JS API 2.0 参考手册（`mapStyle`、`TileLayer.Satellite`、`showBuildingBlock`）：https://lbs.amap.com/api/javascript-api-v2/documentation
- 高德 Web 服务地理编码（`/v3/geocode/geo`，Web 服务 Key）：https://lbs.amap.com/api/webservice/guide/api/georegeo
- 高德 JS API 2.0 更新日志（WebView 拖拽问题修复）：https://lbs.amap.com/api/javascript-api-v2/changelog
- Android Compose WebView 注意事项（WebView 生命周期与嵌套滚动）：https://developer.android.com/develop/ui/compose/views/webview


