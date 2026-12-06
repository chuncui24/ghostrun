# Editor 去 JavaFX 化迁移方案（→ 通用启动器 + 系统浏览器）

> 状态：**方案文档**（尚未实施）。实施分 PR1 / PR2 两步，见下。
> 背景原委与代码盘点均基于 2026-12-06 主线实测。

## 1. 背景：为什么 JFX 是历史包袱

- editor 最初是 **JavaFX 桌面壳 + WebView 加载高德 JS 前端**。
- 但 **JFX 内置的 WebKit 运行时太旧**，无法满足高德 JS API 2.0（新语法/现代 API），表现为白屏、地图不出。
- 出路是绕开 JFX WebView：`HttpMode` 起本地 HTTP，用**系统真实浏览器**打开页面（现代内核）。
- 结果：真正在用的是 `HttpMode`（纯 HTTP 后端 + 静态前端）；`EditorApp`（JFX 壳）成了**跑不动高德、绑 Windows 的死代码**。
- 目标形态参考 VentoyPlugson：**极简启动器 exe → 起本地 HTTP → 拉起系统默认浏览器**。比 Tauri 轻得多，且前端零改动。

## 2. 现状盘点（2026-12-06 实测）

### 2.1 JFX 污染面：仅 editor 模块，6 个文件

| 文件 | 行数 | JFX 用途 | 处置 |
|---|---|---|---|
| `editor/.../EditorApp.kt` | 509 | 整个 JFX 桌面壳（Application/Stage/Scene/WebView） | 删除 |
| `editor/.../map/AmapBridge.kt` | 239 | 给 WebView 塞高德页 + 注入 JS | 删除 |
| `editor/.../map/MapPageHtml.kt` | 271 | 生成高德页 HTML（仅 AmapBridge 用） | 删除 |
| `editor/.../map/MapHttpServer.kt` | 45 | 给 WebView 起本地服务的辅助（仅 AmapBridge 用） | 删除 |
| `editor/.../ui/TrackPainter.kt` | 178 | JFX Canvas 画轨迹（仅 EditorApp 用） | 删除 |
| `editor/.../DiagMap.kt` | 65 | JFX 高德诊断小程序 | 删除 |

### 2.2 不沾 JFX、必须保留（editor 真正资产）

- `HttpMode.kt`（起 API:8787 + 静态:8788 + 注入 key/apiBase）
- `server/EditorApiServer.kt`、`server/EditorApiHandler.kt`（后端业务）
- `model/EditorState.kt`、`map/AmapWebConfig.kt`、`map/WebMercator.kt`、`DiagConfig.kt`
- `frontend/`（index.html + app.js，前端界面）

### 2.3 依赖隔离确认

- **core：无 JFX**（构建、源码均无）——纯 JVM，Android/JVM 共享。
- **app：无 JFX**。
- JFX 仅出现在 `editor/build.gradle.kts`（10 行依赖含 `:win` classifier）+ 上述 6 个待删文件 + `gradle/libs.versions.toml` 一条 `javafx-web` 版本。

### 2.4 前端耦合确认（决定「删桥不改前端」）

- `app.js` 只通过 `fetch(window.__ghostrunApiBase + path)` 调后端，**无任何 WebView 桥 / postMessage / javaBridge 调用**。
- 两处全局注入均由 HTTP 层负责：
  - `window.__ghostrunApiBase` ← `HttpMode` 写 `config.js`；
  - `window.__amapKey` / `__amapSec` ← `index.html` 占位 `__AMAP_KEY__`/`__AMAP_SEC__`，由 `HttpMode.serveStatic` 替换。
- **结论：删掉 AmapBridge/EditorApp 不影响前端，前端一行不用改。**

### 2.5 注意点

- `editor/frontend/config.js` 当前 **tracked**，内容是「由启动器生成」。迁移时应改为运行期生成 + `.gitignore`（端口可能变动，不应把 8787 写死进仓库）。

## 3. 实施拆分

### PR1：删除 JFX 壳（低风险，先让 editor 无 JFX 也能跑）

- 删除 6 个文件（见 2.1）。
- `editor/build.gradle.kts`：
  - 删 10 行 JFX 依赖（base/graphics/controls/media/web，全含 `:win`）；
  - 删 `runEditor`、`diagMap` 任务（其 `--add-modules` 等 JFX 相关）；
  - `application.mainClass` 由 `EditorAppKt` → `HttpModeKt`；
  - 保留 `runHttp`、`diagConfig`、`manualTest`。
- `gradle/libs.versions.toml`：删 `javafx` library 条目与 `openjfx` 版本（确认无其他引用后）。
- `config.js`：加入 `.gitignore`，改由启动器生成（PR1 可先保持 HttpMode 现有生成逻辑）。
- `build.cmd` / 文档：`runEditor` 相关说明改指 `runHttp`（或新的启动器）。
- **验收**：`build.cmd check` 绿；`:core:manualTest`（191）+ `:editor:manualTest`（WebMercatorTest 1）全过；`build.cmd runHttp` 能起服务、浏览器可打开完整编辑器。

### PR2：通用启动器 + 打包（VentoyPlugson 式）

- 新增 `Launcher.kt`（`mainClass` 指它）：
  - 复用 HttpMode 起服务逻辑（API + 静态）；
  - 端口占用时自动递增找空闲端口，并把实际端口写进 `config.js`；
  - `java.awt.Desktop.getDesktop().browse(uri)` 自动拉起默认浏览器；**headless / 失败时 try-catch，仅打印 URL**；
  - 提供退出方式（Ctrl+C / 简单控制台回车退出），退出时关闭服务。
- 打包：用 JDK 自带 `jpackage` 出单 exe（Windows installer 或 app-image），**零新增第三方依赖**。
- **验收**：双击 exe → 浏览器自动打开编辑器 → 搜索地址/画线/编辑路线/保存均可用 → 关闭后服务退出、端口释放。

## 4. 风险与对策

- **Desktop.browse 在无桌面/CI 环境失败** → try-catch，降级为打印 URL（CI 不受影响）。
- **jpackage 平台绑定**：Windows 打的 exe 用于 Windows；Linux 需在 Linux 上打。但**源码层面已跨平台**（不再有 `:win` classifier），这是最大收益。
- **删壳是否影响现有 data/track 读取**：路线数据在 `editor/data`，由后端处理，与壳无关，不受影响。
- **分步可回退**：PR1、PR2 各自独立，任一步出问题可单独回退。

## 5. 验收总纲

- [ ] editor 模块构建不再含任何 javafx 引用（`grep -ri javafx editor/` 仅剩注释/空）。
- [ ] `build.cmd check` 绿（core + editor 单测）。
- [ ] `runHttp` 起的编辑器功能完整（地图、搜索、画线、处理、保存）。
- [ ] （PR2）打包 exe 双击可用、能自动拉起浏览器。
