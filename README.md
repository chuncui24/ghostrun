<div align="center">

<img src="docs/assets/ghostrun-icon.png" width="120" alt="GhostRun">

# GhostRun

**Android 虚拟定位 / 路线模拟**

![version](https://img.shields.io/badge/version-0.6.8-blue)
![minSdk](https://img.shields.io/badge/minSdk-31-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)
![UI](https://img.shields.io/badge/UI-Miuix%20%7C%20MD3E%20%7C%20COUI-8957E5)

</div>

把「跑步」变成一段可编排的轨迹：在高德底图上画好路线，定好速度、步频与心率，GhostRun 负责把模拟定位、步数、心率按秒喂给目标应用——**不闪回真实位置、跑完不断线、路线可精确规划**。

> 重写自 [Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)（fork 自 [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo)），**GPL-3.0**，见 [LICENSE](./LICENSE)。

> [!CAUTION]
> 仅供合法合规的开发、调试、学习与研究使用。请勿用于作弊、绕过平台规则或其他违法违规用途；使用者自行承担全部后果。

当前版本 `0.6.8`（versionCode 608）· `core` / `editor` / `app` 三模块 · 三套界面皮肤。

## 特点

- **路线可编排** — 浏览器里的高德底图编辑器：拖点画线、途经点、闭环、多路线库；注入用 WGS-84、显示用 GCJ-02，转换只在 `core` 一处实现。
- **步频是真的** — 模拟运行时以 40 Hz 分发合成运动事件，按步频节拍产出 `STEP_COUNTER` / `STEP_DETECTOR` 与加速度；LSPosed 模块直接注入目标进程，不依赖假传感器。
- **心率有模型** — Health Connect 心率按「静息 / 稳态 / 爬升 / 恢复」生理模型拟合，带漂移上限与微扰，不是一条死值。
- **不断线** — 前台服务 + 墓碑恢复让模拟持续；GNSS 引擎带卫星数、横向与海拔抖动，路线跑完可自动续圈（无限跑）。
- **三套皮肤** — Miuix（HyperOS 4 风格，默认）/ MD3E（Material 3 Expressive）/ COUI（ColorOS 17，基于 [COUI-Kit](https://github.com/ItosEO/COUI-Kit) 17），设置里即时切换，偏好保留到下次启动。
- **HyperOS 4 适配** — 实况通知（进度 + 暂停 / 停止）、省电策略 / 自启动 / 后台弹出页面的跳转引导、最近任务隐身。
- **纯本地** — 路线、配置、日志都留在本机；只有地图与搜索走网络，不需要账号。

## 获取

- **自己构建**（推荐）：见下方[快速开始](#快速开始)，产物在 `app/build/outputs/apk/release/`。
- **Release 页**：最新正式版在 [Releases](https://github.com/chuncui24/ghostrun/releases)。同一次 Release 同时提供 Android APK（`GhostRun-<版本>-arm64-v8a.apk`）、Windows 编辑器（`GhostRunEditor-<版本>-win-x64.zip`）和 Linux 编辑器（`GhostRunEditor-<版本>-linux-x64.tar.gz`），附 `SHA256SUMS.txt`。
- **CI 产物**：GitHub → Actions → `Android Build` / `Desktop Editor Build` 最近一次成功运行，下载 `ghostrun-release-arm64`（Release APK）、`ghostrun-editor-windows` 或 `ghostrun-editor-linux`（编辑器产物）。

对外只发 **release arm64-v8a**，不再发 debug 包。

## 快速开始

### 环境要求

| 组件 | 版本 |
|---|---|
| JDK | 21（**不要用 25**：Gradle 9.3.1 启动器 / AGP 9.1.1 会在版本解析上报错） |
| Android SDK | platform 37 + build-tools 36.x |
| Gradle | 9.3.1（wrapper 已带，指向腾讯镜像） |

`build.cmd` 是 Windows 入口；其它平台改用 `./gradlew check` / `:app:assembleRelease`。`editor` 是纯 JVM 本地服务 + 浏览器前端，任何平台都能跑；`jpackage` 打包支持 Windows 和 Linux（Linux 需在 Linux 上执行，不能跨平台打包）。

### 1. 克隆与本地配置

```powershell
git clone https://github.com/chuncui24/ghostrun.git
cd ghostrun
Copy-Item local.properties.example local.properties
```

- `sdk.dir` 改成你机器上的 Android SDK 路径；
- 三个高德 Key 留空也能编译，只是地图不可用（申请见 [CREDENTIALS.md](./CREDENTIALS.md)）。

### 2. 编译与单测

```powershell
build.cmd            # = gradlew check：core 218 + editor 14 个单测
```

### 3. 出 Release 包

```powershell
build.cmd release-v8a   # R8 + 资源裁剪，只出 arm64-v8a
```

> [!TIP]
> 不要在 Android Studio 的终端直接跑 `gradlew.bat` —— 它默认的 JBR 是 25，会报 `25.0.4.1`。`build.cmd` 会把 `JAVA_HOME` 指到 JDK 21（`JDK` 环境变量可覆盖，SDK 同理用 `ANDROID_SDK`）。

### 4. 路线编辑器

```powershell
build.cmd runHttp                 # API 127.0.0.1:8787，页面 127.0.0.1:8788
build.cmd :editor:packageEditor   # jpackage 出 Windows app-image（GhostRunEditor.exe）
```

Linux：

```bash
./gradlew :editor:runHttp          # 纯本地服务 + 浏览器，任何带 JDK 21 的发行版都能跑
./gradlew :editor:packageEditorLinux   # 出 app-image：editor/build/jpackage/GhostRunEditor/bin/GhostRunEditor
```

`packageEditorLinux` 只能在 Linux 上执行；产物是自带运行时的 `tar.gz` 绿色包。运行需要系统有 `libgl1`、`libx11-6`、`libxext6`、`libxrender1`、`fontconfig`（以及用于打开浏览器的 `xdg-utils`），中文界面建议装 `fonts-noto-cjk`。Wayland 会话通过 XWayland 运行。

`packageEditor` / `packageEditorLinux` 在非 ASCII 路径下会报「目标目录不可写」，用 `-Dghostrun.jpackage.dest=<ASCII 目录>` 指定输出。

## 签名

默认使用 `keystore/ghostrun.jks`（debug / release 共用），口令从 `local.properties` 的 `KEYSTORE_PASSWORD` / `KEY_ALIAS` 读，读不到时回退 `keystore/ghostrun.properties`。

> [!WARNING]
> 私有阶段为方便本机 / CI / 协作方零配置构建，keystore 与口令文件**临时纳入了版本库**。转公开前必须按 [OPEN-SOURCE-CHECKLIST](./docs/OPEN-SOURCE-CHECKLIST.md) 删除、重写 git 历史并更换签名 key。

## 云编译

编译与发版拆成不同 workflow：

| Workflow | 触发 | 内容 | 产物 |
|---|---|---|---|
| `android-build.yml` | `app/**`、`keystore/**` 或 Android 相关 Gradle 改动 | `:core:manualTest` + `:app:assembleRelease` | `ghostrun-release-arm64` |
| `desktop-build.yml` | `editor/**` 或桌面相关 Gradle 改动 | `:core:manualTest` + `:editor:manualTest` + `:editor:packageEditor` / `:editor:packageEditorLinux` | `ghostrun-editor-windows` / `ghostrun-editor-linux` |
| `auto-release.yml` | PR 合入 `main` | 判断是否有可发版改动、patch +1、推 `vX.Y.Z` tag、dispatch `release.yml` | — |
| `release.yml` | `v*` tag 或手动 dispatch | 构建 Android APK + Windows / Linux 编辑器，合成**一个** GitHub Release；更新日志按 Android / 桌面端（Windows、Linux）分开，并把 README 版本号回写成该版本 | GitHub Release |

`core/**` 与根 Gradle 配置两端共用，改动时两个编译 workflow 都会跑。纯文档改动（`*.md`、`docs/`、`study/`）不触发编译，也不会发版。高德 Key 从仓库 Secrets 注入：`AMAP_KEY`、`AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE`；未配置时为空字符串，构建照常、地图不可用。

发版默认自动：PR 合入 `main` 后，只要改到 `app/`、`editor/`、`core/` 任一端，就整体发一个 `vX.Y.Z` Release——Android 与桌面端（Windows、Linux）产物在同一个 Release 里，不再分多个发。README 的版本徽章与「当前版本」行由 `release.yml` 自动回写。手动补发用 `scripts/release.ps1 <版本>`。完整流程、tag 规则和一次性配置见 [docs/release.md](./docs/release.md)。

## 模块

| 模块 | 技术栈 | 职责 | 单测 |
|---|---|---|---|
| `core` | 纯 JVM Kotlin | 几何、WGS-84 / GCJ-02 转换、路线与 `TrackLibrary`、GNSS 模拟、心率模型、JSON 编解码 | 218（15 个测试类） |
| `editor` | JVM + 浏览器前端 | 本地 HTTP 服务 + 高德 JS 底图编辑器，jpackage 打包（Windows / Linux） | 14 |
| `app` | Android / Compose | 三套皮肤、前台模拟服务、LSPosed 模块（Health Connect 心率、StepProvider 步频）、OOBE 与权限引导 | 0（依赖真机） |

## 高德 Key

| 键 | 用途 | 类型 |
|---|---|---|
| `AMAP_KEY` | 手机端地图 / 定位 / 搜索 | Android Key，绑包名 `com.ghostrun.app` + SHA1 |
| `AMAP_WEB_KEY` | 编辑器底图 | Web 端（JS API）Key |
| `AMAP_WEB_SECURITY_CODE` | 编辑器底图 | JS API v2.0 安全密钥 |

申请步骤、绑定关系与换签名后的处理见 [CREDENTIALS.md](./CREDENTIALS.md)。

## 已知限制

- 仅支持 **Android 12+**（`minSdk 31`）；注入与心率拦截依赖 **root / LSPosed**，部分能力需真机验证。
- `editor` 的 Linux 包依赖 X11 / XWayland 与 `libGL`（见「路线编辑器」）；GNOME 没有传统托盘时「关窗收进托盘」会置灰，属预期降级。
- 对外只发 arm64-v8a；需要 v7a 可自行跑 `build.cmd release`（双 ABI）。
- 地图与搜索需要自备高德 Key；Key 绑包名 + SHA1，换签名后要重新申请。

## 文档

| 文档 | 说明 |
|---|---|
| [AGENTS.md](./AGENTS.md) | 协作约束、目录分工与动手前必读 |
| [docs/build-and-config.md](./docs/build-and-config.md) | 工具链、签名、坐标系约定与踩坑记录 |
| [docs/release.md](./docs/release.md) | 统一发版流程、tag 规则、README 版本回写 |
| [docs/layout/UX-FINAL.md](./docs/layout/UX-FINAL.md) | UI / 交互的唯一真源 |
| [docs/layout/ready-vs-todo.md](./docs/layout/ready-vs-todo.md) | 已完成 vs 待办 |
| [docs/OPEN-SOURCE-CHECKLIST.md](./docs/OPEN-SOURCE-CHECKLIST.md) | 转公开前的密钥与历史清理清单 |
| [docs/editor-dejfx-migration.md](./docs/editor-dejfx-migration.md) | 编辑器去 JavaFX、改浏览器前端的方案 |
| [docs/research-fuckschoolrun.md](./docs/research-fuckschoolrun.md) | 原工具的问题调研（为什么重写） |
| [docs/research-health-connect-heart-rate.md](./docs/research-health-connect-heart-rate.md) | 心率拦截方案调研 |
| [docs/research-mock-gnss-compass.md](./docs/research-mock-gnss-compass.md) | 模拟定位下 GNSS 信号为空 / 罗盘不跟随的原因剖析（#75） |
| [study/apk-size/](./study/apk-size) | APK 体积拆解 |
| [CONTRIBUTORS.md](./CONTRIBUTORS.md) | 主要贡献者与负责范围 |

## 反馈与贡献

- 开工前先读 [AGENTS.md](./AGENTS.md)：一个模块 / 一格目录只由一个人改，公共文件同时只允许一个分支动。
- 提 Issue 请用仓库模板，附上版本号（设置 → 关于）、机型、Android 版本与复现步骤；视觉问题附截图或录屏。
- 欢迎提交修复、特性与文档改进；主要贡献者与分工见 [CONTRIBUTORS.md](./CONTRIBUTORS.md)。
- 仓库自带 `AGENTS.md`，AI 助手（Codex / Claude Code 等）可直接按约束开工。

## 许可、来源与名称

- 本项目自有源码采用 **[GPL-3.0](./LICENSE)**；修改版与分发版需保留同样的许可与来源说明。
- 来源：[Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)（`f0d82ef`）→ [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo)；上游源码未放入本仓库，需要时自行 clone。
- 第三方组件保留各自许可：Miuix、[COUI-Kit](https://github.com/ItosEO/COUI-Kit)（MPL-2.0）、[LSPosed](https://github.com/LSPosed/LSPosed)、[libxposed/api](https://github.com/libxposed/api)、[libxposed/service](https://github.com/libxposed/service)、高德地图 SDK。
- 名称与标识：ColorOS 归 OPPO，HyperOS 归小米，Material 3 归 Google，高德归高德软件所有；本项目与上述公司无隶属、授权或背书关系。
- 免责声明见文首；使用即表示你已阅读并同意自行承担全部后果。