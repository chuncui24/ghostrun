<div align="center">

<img src="docs/assets/ghostrun-icon.png" width="112" alt="GhostRun">

# GhostRun

**可编排的 Android 路线模拟工具 · 跨平台桌面路线编辑器**

在地图上画好路线或导入 GPX / TCX，一键局域网同步到手机，按真实生理节律输出模拟定位、步频、心率与卫星信号。

![version](https://img.shields.io/github/v/release/chuncui24/ghostrun?label=version&color=blue)
![Android](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84?logo=android&logoColor=white)
![Desktop](https://img.shields.io/badge/Desktop-Windows%20%7C%20Linux-2ea44f)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/UI-Miuix%20%7C%20MD3E%20%7C%20COUI-8957E5)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)
[![网站](https://img.shields.io/badge/Website-chuncui24.github.io%2Fghostrun-277AF7?logo=githubpages&logoColor=white)](https://chuncui24.github.io/ghostrun/)

[官网](https://chuncui24.github.io/ghostrun/) · [核心能力](#核心能力) · [双端协作](#双端协作) · [下载与上手](#下载与上手) · [常见问题与限制](#常见问题与限制) · [自行构建与开发](#自行构建与开发) · [许可与声明](#许可与声明)

</div>

当前版本以 [发行版](https://github.com/chuncui24/ghostrun/releases) 为准 · `core` / `editor` / `app` 三模块 · GPL-3.0 开源（重写自 [Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun) → [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo)）。

> [!CAUTION]
> 仅供合法合规的开发、调试、学习与研究使用。请勿用于作弊、绕过平台规则或其他违法违规用途；使用者自行承担全部后果。

## 核心能力

### 手机端：更拟真的轨迹与生理信号模拟

- **稳定持续、不闪回** — 前台保活与异常恢复确保长时间运行不断线；无有效路线时拒绝注入（杜绝默认坐标兜底）；支持路线跑完自动续圈（无限跑）及运行中实时微调参数。
- **物理自洽的步频注入** — 以步频为第一性变量（`速度 = 步频 / 60 × 步幅`），通过 LSPosed 模块以 40 Hz 向已授权目标应用分发合成步数与运动加速度，不依赖假传感器；支持**真实跑步联动**（按真实步频推进虚拟路线）。
- **生理心率曲线** — 针对 Health Connect 的心率拦截采用「静息 → 起步爬升 → 稳态跑步 → 跑后恢复」曲线模型，支持体质预设与自然微扰，告别死板直线。
- **GNSS 卫星与罗盘仿真** — 模拟卫星数量、横向与海拔微幅抖动、NMEA 与行进朝向，解决模拟定位下卫星信号为空或罗盘不跟随的问题；内置模拟期 WiFi 反检测策略。
- **隐蔽性与反检测** — LSPosed 侧新增 `StealthHooks` / `LocationInjectionHook` / `VendorSdkHooks`，覆盖系统定位与厂商 SDK 探测；`LocationLeakGuard`、`EnvSnapshotStore`、`ExitIpChecker` 对基站 / WiFi / 出口 IP 等环境快照做一致性校验；支持应用图标伪装与最近任务隐身。
- **海拔与轨迹形状** — 接入 Open-Meteo 在线海拔与离线 DEM 网格，按路线输出海拔剖面；内置 400m 跑道等轨迹预设，支持道路吸附与形状化轨迹生成。
- **性能与自动化** — 提供性能模式与悬浮球快捷控制；支持外部广播控制模拟、Xposed 模块热重载。
- **路线库与备份** — 支持手机端地图画线、实地轨迹录制、**GPX / TCX** 导入导出、路线排序，以及设置与路线库的一键备份恢复。

### 电脑端：高德地图编辑器与局域网同步

- **可视化路线编辑** — 浏览器高德底图编辑器（标准 / 卫星图层），支持拖点画线、途经点编辑、一键闭环、轨迹平滑（圆角 + 点位加密）、GPX / TCX 导入导出与多路线管理；自动处理 **WGS-84（存储 / 注入）↔ GCJ-02（展示）** 坐标转换。
- **局域网双向同步** — 桌面端「手机连接」与手机端「与电脑连接」通过 6 位 PIN 码配对，一次配对长期复用，局域网内一键推送到手机或从手机拉取路线。
- **Compose 桌面启动器** — 内置首次启动引导（OOBE）、端口自动避让、系统托盘驻留、开机自启、日志查看导出、备份恢复与中 / 英文切换。

### 界面风格、系统适配与隐私

- **三套皮肤即时切换** — 内置 **Miuix**（小米 HyperOS 4 风格，默认）、**MD3E**（Material 3 Expressive，支持 Material You 动态配色与 AMOLED）、**COUI**（OPPO ColorOS 17，基于 [COUI-Kit](https://github.com/ItosEO/COUI-Kit)），设置里随时切换并保存。
- **三端统一设置分组** — 设置一级页统一为「模拟 / 隐蔽性 / 应用与数据 / 其他」四组，反检测、应用隐身、注入与自动化、性能与悬浮球各自独立成页，不再是 13 项平铺。
- **HyperOS 4 深度适配** — 支持实况通知 / 小米超级岛二选一（直接查看进度、暂停 / 停止）、省电策略 / 自启动 / 后台弹出界面一键跳转引导，以及最近任务隐身（`excludeFromRecents`，即时生效）。
- **纯本地、无账号** — 路线、配置与日志均只存于本机，无需注册账号；联网仅限地图底图 / 地点搜索、海拔查询与更新检查。

## 双端协作

<div align="center">
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/architecture-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/architecture-light.png">
  <img alt="GhostRun 双端协作架构图：电脑端高德地图编辑器通过局域网 6 位 PIN 或 GPX / TCX 同步路线至 Android 手机端，再经前台模拟服务与 LSPosed 模块向已授权目标应用输出模拟定位、步频、心率与卫星信号" src="docs/assets/architecture-light.png" width="100%">
</picture>
</div>

## 下载与上手

### 1. 下载对应平台安装包

最新正式版统一发布在 [Releases](https://github.com/chuncui24/ghostrun/releases)，每次发布均附带 `SHA256SUMS.txt` 校验文件：

| 平台 | 产物 / 获取方式 | 说明 |
|---|---|---|
| **Android (12+)** | `GhostRun-<版本>-arm64-v8a.apk` | 仅发 arm64-v8a Release 包 |
| **Windows x64** | `GhostRunEditor-<版本>-win-x64.exe` | jpackage 安装器（每用户安装，含裁剪 JRE，带开始菜单 / 桌面快捷方式） |
| **Windows ARM64** | `GhostRunEditor-<版本>-win-arm64.exe` | 同为 jpackage 安装器；Snapdragon X / Windows 11 ARM64 设备用这个 |
| **Linux x64** | 本地运行 `make editor-linux` | 不进 Release，请在 Linux 上本地打包 |

> [!IMPORTANT]
> **官方包唯一来源**：本仓库的 [Releases](https://github.com/chuncui24/ghostrun/releases) 页面。本项目不上架任何应用商店，请勿安装其他来源的同名包。
>
> 仓库历史中曾出现过早期开发阶段使用的签名 key（项目初始随机生成，已停用并从工作树移除），它不是任何官方发布的签名凭据，请勿用于分发；自行构建或 fork 请使用自己的 keystore（详见 [OPEN-SOURCE-CHECKLIST](./docs/OPEN-SOURCE-CHECKLIST.md)）。

### 2. 五步快速上手

1. **安装与初始化**：安装 APK 后按「首次启动引导」授予位置、通知及后台保活权限，并在系统开发者选项中将 GhostRun 设为「选择模拟位置信息应用」。
2. **配置高德 Web Key**：地图走 WebView JS API（**不绑定包名与 SHA1**），应用不内置共享密钥。前往[高德开放平台](https://lbs.amap.com)申请 **Web 端（JS API）Key** 及 **安全密钥 `securityJsCode`**，在手机「设置 → 地图与高德 Key → 导入 / 修改高德 Key」与电脑启动器设置中分别填入（申请步骤见 [CREDENTIALS.md](./CREDENTIALS.md)）。
3. **启用 LSPosed 注入作用域**：在 LSPosed 中激活 GhostRun 模块并勾选目标应用；回到 GhostRun 的「设置 → 注入作用域」核对预设或自定义包名生效状态，重启目标应用。
4. **准备与同步路线**：在手机「路径」页直接地图画线、录制轨迹或导入 **GPX / TCX**；或运行电脑端 `GhostRunEditor.exe` 画线后，在启动器首页「手机连接 → 开始配对」与手机「设置 → 与电脑连接」输入局域网地址与 6 位 PIN 码完成配对并双向同步。
5. **开始模拟**：选择路线并设置步频、步幅、圈数或心率预设后启动模拟，可通过通知栏 / HyperOS 实况通知 / 超级岛实时控制暂停与停止。

## 常见问题与限制

- **系统与环境**：仅支持 **Android 12+**（`minSdk 31`）；步频、心率、GNSS 与罗盘注入依赖 **Root / LSPosed**；真实跑步联动（`PacingMode.LINKED`）需要授予 `ACTIVITY_RECOGNITION` 权限。
- **Windows on ARM64**：Release 同时提供 x64 与 ARM64 两个安装器；ARM64 设备（Snapdragon X 系列、Windows 11 26H1）请下 `-win-arm64.exe`，误用 x64 包会在启动器阶段报 `Failed to launch JVM`（issue #96）。
- **地图白屏 / 不可用**：高德底图需同时填写 Web JS API Key 与 `securityJsCode`（历史遗留的 `AMAP_KEY` 已不再使用）；未配置或加载失败时会自动回退到 Leaflet 免 Key 底图，仍可画线与导入路线。换签名无需重新申请。
- **局域网同步安全边界**：配对与同步使用局域网 8790 端口明文 HTTP + 6 位 PIN 与令牌校验，请仅在可信局域网内使用（详见 [SECURITY.md](./SECURITY.md)）。
- **桌面端打包与 Linux 限制**：`jpackage` 不支持跨平台打包；Linux 包依赖 X11 / XWayland 与 `libGL`，在没有传统托盘的 GNOME 环境下「关窗收进托盘」会置灰（属预期降级）。
- **Android 32 位架构**：Release 仅提供 `arm64-v8a`；如需 `armeabi-v7a`，可在本地运行 `build.cmd release`（Windows）或 `make release`（Linux / macOS）。

## 自行构建与开发

### 环境要求

| 组件 | 版本要求 |
|---|---|
| **JDK** | **21**（**不要用 25**：Gradle 9.3.1 启动器 / AGP 9.1.1 会在版本解析上报错） |
| **Android SDK** | platform 37 + build-tools 36.x |
| **Gradle** | 9.3.1（wrapper 已自带） |
| **桌面端** | Windows 10/11（x64 / ARM64）或 Linux x64（X11 / XWayland） |

### 本地配置与常用命令

```powershell
git clone https://github.com/chuncui24/ghostrun.git
cd ghostrun
Copy-Item local.properties.example local.properties   # Linux / macOS 用 cp
```

在 `local.properties` 中把 `sdk.dir` 改为本机 Android SDK 路径（高德 Key 留空也可编译，仅地图不可用）。

| 目的 | Windows (`build.cmd`) | Linux / macOS (`make` / `./gradlew`) |
|---|---|---|
| 编译 + 全量单测 | `build.cmd` | `make check`（需先 `export JAVA_HOME=<JDK 21>`） |
| 出 Release APK (`arm64-v8a`) | `build.cmd release-v8a` | `make release-v8a` |
| 本地启动编辑器网页 | `build.cmd runHttp` | `make editor`（访问 `127.0.0.1:8788`） |
| 打包桌面安装器（exe） | `build.cmd :editor:packageEditor '-Pghostrun.jpackage.type=exe'` | `make editor-linux`（仅 Linux 本机） |

> [!TIP]
> 不要在 Android Studio 的终端直接跑 `gradlew.bat` —— 它默认的 JBR 是 25，会报 `25.0.4.1`。`build.cmd` 会把 `JAVA_HOME` 指到 JDK 21（可用 `JDK` / `ANDROID_SDK` 环境变量覆盖）。

### 模块结构

| 模块 | 技术栈 | 职责 | 单测 |
|---|---|---|---|
| `core` | 纯 JVM Kotlin | 几何、WGS-84 / GCJ-02 转换、`TrackLibrary`、GNSS / 心率模型、GPX/TCX/JSON 编解码 | `:core:manualTest` |
| `editor` | JVM + Compose + 浏览器前端 | 桌面启动器、本地 HTTP 服务、高德 JS 编辑器、局域网同步、`jpackage` 打包 | `:editor:manualTest` |
| `app` | Android / Compose | 三套皮肤、前台模拟服务、LSPosed 模块、OOBE 与权限引导 | `:app:testDebugUnitTest` |

> 测试数量以源码为准：`grep -rc "@Test" core/src/test editor/src/test | awk -F: '{s+=$2} END {print s}'`；新增 `manualTest` 测试类需登记到对应 `build.gradle.kts` 的 `args(...)` 清单。

<details>
<summary>展开查看：Linux 桌面打包依赖与非 ASCII 路径说明</summary>

- `packageEditorLinux` 只能在 Linux 上执行，产物为自带运行时的绿色目录 / `tar.gz`。
- 运行需要系统具备：`libgl1`、`libx11-6`、`libxext6`、`libxrender1`、`fontconfig`、`xdg-utils`；中文界面建议安装 `fonts-noto-cjk`。Wayland 会话通过 XWayland 运行。
- `packageEditor` / `packageEditorLinux` 在非 ASCII 路径下会报「目标目录不可写」，可通过 `-Dghostrun.jpackage.dest=<ASCII 目录>`（或 `make editor-linux JPACKAGE_DEST=/tmp/ghostrun`）指定输出目录。

</details>

<details>
<summary>展开查看：签名配置与高德 Key 字段说明</summary>

- **签名 keystore**：不随仓库分发，fork 者需自备。默认读取 `keystore/ghostrun.jks`（debug / release 共用），也可在 `local.properties` 通过 `KEYSTORE_FILE`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 指定（留空口令回退默认值 `ghostrun`）。**找不到 keystore 时产出 unsigned 包**，不会回退到内置签名。
- **高德 Web Key**：

| 键 | 用途 | 说明 |
|---|---|---|
| `AMAP_WEB_KEY` | 编辑器底图 / Android WebView 地图 | Web 端（JS API）Key；桌面可写 `local.properties` 或启动器设置，Android 在 App 内导入 |
| `AMAP_WEB_SECURITY_CODE` | 编辑器底图 / Android WebView 地图 | JS API v2.0 安全密钥，存储位置同上 |

完整说明与申请步骤见 [CREDENTIALS.md](./CREDENTIALS.md)。

</details>

<details>
<summary>展开查看：GitHub Actions 云编译与发版 Workflow</summary>

| Workflow | 触发方式 | 内容 | 产物 |
|---|---|---|---|
| `build-all.yml` | 手动 `Run workflow` | 并行调用 `android-build.yml` + `desktop-build.yml` | `ghostrun-release-arm64` / `ghostrun-editor-windows` / `ghostrun-editor-windows-arm64`（保留 1 天） |
| `android-build.yml` | PR / push (`main`) + 手动 / `Build All` | `:core:manualTest` + `:app:testDebugUnitTest` + `:app:assembleRelease` | `ghostrun-release-arm64`（仅手动运行上传） |
| `desktop-build.yml` | PR / push (`main`) + 手动 / `Build All` | `:core:manualTest` + `:editor:manualTest` + `:editor:packageEditor`（Win x64 / ARM64，含敏感文件拦截） | `ghostrun-editor-windows` / `ghostrun-editor-windows-arm64`（仅手动运行上传） |
| `auto-release.yml` | 手动 dispatch（`patch` / `minor` / `major`） | 推 `vX.Y.Z` tag 并 dispatch `release.yml` | — |
| `release.yml` | `v*` tag 或手动 dispatch | 构建 APK + Win x64/ARM64 编辑器，合成单一 Release（README 使用动态版本徽章，无需回写） | GitHub Release |

- **Fork / 新仓库首次启用**：如果 Actions 页提示 workflows 被禁用，先点击 `I understand my workflows, go ahead and enable them`。
- `android-build.yml` 与 `desktop-build.yml` 按改动路径触发（`core/**` 与根 Gradle 配置改动时各端都会跑），PR / push 不上传 artifact；正式发版由 `Auto Release` 手动触发，详情见 [docs/release.md](./docs/release.md)。

</details>

## 文档与安全

| 文档 | 说明 |
|---|---|
| [CREDENTIALS.md](./CREDENTIALS.md) | 高德 Web Key、签名 keystore 与本地配置说明 |
| [SECURITY.md](./SECURITY.md) | 漏洞私密上报渠道、本地服务与局域网同步安全边界 |
| [AGENTS.md](./AGENTS.md) | 协作约束、目录分工与 AI 助手动手前必读 |
| [CONTRIBUTORS.md](./CONTRIBUTORS.md) | 主要贡献者与负责范围 |

<details>
<summary>展开查看：工程设计与调研文档索引</summary>

| 文档 | 说明 |
|---|---|
| [docs/build-and-config.md](./docs/build-and-config.md) | 工具链、签名、坐标系约定与踩坑记录 |
| [docs/release.md](./docs/release.md) | 统一发版流程、tag 规则与动态版本徽章 |
| [docs/layout/UX-FINAL.md](./docs/layout/UX-FINAL.md) | UI / 交互的唯一真源 |
| [docs/layout/ready-vs-todo.md](./docs/layout/ready-vs-todo.md) | 已完成 vs 待办 |
| [docs/OPEN-SOURCE-CHECKLIST.md](./docs/OPEN-SOURCE-CHECKLIST.md) | 转公开前的密钥与历史清理清单 |
| [docs/editor-dejfx-migration.md](./docs/editor-dejfx-migration.md) | 编辑器去 JavaFX、改浏览器前端的方案 |
| [docs/research-fuckschoolrun.md](./docs/research-fuckschoolrun.md) | 原工具的问题调研（为什么重写） |
| [docs/research-health-connect-heart-rate.md](./docs/research-health-connect-heart-rate.md) | 心率拦截方案调研 |
| [docs/research-mock-gnss-compass.md](./docs/research-mock-gnss-compass.md) | 模拟定位下 GNSS 信号为空 / 罗盘不跟随的原因剖析（#75） |
| [study/apk-size/](./study/apk-size) | APK 体积拆解 |

</details>

## 反馈与贡献

- **提交 Issue**：请使用仓库模板，附上版本号（设置 → 关于）、机型、Android 版本（或 Windows / Linux 系统）与复现步骤；视觉问题请附截图或录屏。安全漏洞请勿公开提 Issue，请按 [SECURITY.md](./SECURITY.md) 通过 GitHub Security Advisories 私密上报。
- **参与贡献**：开工前请先阅读 [AGENTS.md](./AGENTS.md)（目录分工、分支命名规范与代码硬约束）；仓库已内置 `AGENTS.md`，AI 助手可直接按约束协作。主要贡献者见 [CONTRIBUTORS.md](./CONTRIBUTORS.md)。

## 许可与声明

- 本项目自有源码采用 **[GPL-3.0](./LICENSE)**；修改版与分发版需保留同样的许可与来源说明（完整声明见 [NOTICE](./NOTICE)）。
- 上游来源：[Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)（`f0d82ef`）→ [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo)；上游源码未放入本仓库，需要时自行 clone。
- 第三方组件保留各自许可：Miuix、[COUI-Kit](https://github.com/ItosEO/COUI-Kit)（MPL-2.0）、[LSPosed](https://github.com/LSPosed/LSPosed)、[libxposed/api](https://github.com/libxposed/api)、[libxposed/service](https://github.com/libxposed/service)、高德地图 JS API（WebView 内加载，非原生 SDK 依赖）。
- 名称与标识：ColorOS 归 OPPO，HyperOS 归小米，Material 3 归 Google，高德归高德软件所有；本项目与上述公司无隶属、授权或背书关系。
- 免责声明见文首；使用即表示你已阅读并同意自行承担全部后果。
