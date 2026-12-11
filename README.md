<div align="center">

<img src="docs/assets/ghostrun-icon.png" width="120" alt="GhostRun">

# GhostRun

**Android 虚拟定位 / 路线模拟 · 桌面路线编辑器（Windows / Linux）**

![version](https://img.shields.io/badge/version-0.6.16-blue)
![minSdk](https://img.shields.io/badge/minSdk-31-3DDC84?logo=android&logoColor=white)
![platform](https://img.shields.io/badge/platform-Android%20%7C%20Windows%20%7C%20Linux-2ea44f)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)
![UI](https://img.shields.io/badge/UI-Miuix%20%7C%20MD3E%20%7C%20COUI-8957E5)

</div>

把「跑步」变成一段可编排的轨迹：在高德底图上画好路线，定好速度、步频与心率，GhostRun 负责把模拟定位、步数、心率按秒喂给目标应用——**不闪回真实位置、跑完不断线、路线可精确规划**。Android 端负责模拟，Windows / Linux 桌面端负责画路线、管理路线库与导入导出。

> 重写自 [Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)（fork 自 [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo)），**GPL-3.0**，见 [LICENSE](./LICENSE)。

> [!CAUTION]
> 仅供合法合规的开发、调试、学习与研究使用。请勿用于作弊、绕过平台规则或其他违法违规用途；使用者自行承担全部后果。

当前版本 `0.6.16`（versionCode 616）· `core` / `editor` / `app` 三模块 · 三套界面皮肤。

## 特点

- **路线可编排** — Windows / Linux 桌面启动器里的高德底图编辑器：拖点画线、途经点、闭环、多路线库；注入用 WGS-84、显示用 GCJ-02，转换只在 `core` 一处实现。
- **步频是真的** — 模拟运行时以 40 Hz 分发合成运动事件，按步频节拍产出 `STEP_COUNTER` / `STEP_DETECTOR` 与加速度；LSPosed 模块直接注入目标进程，不依赖假传感器。
- **心率有模型** — Health Connect 心率按「静息 / 稳态 / 爬升 / 恢复」生理模型拟合，带漂移上限与微扰，不是一条死值。
- **不断线** — 前台服务 + 墓碑恢复让模拟持续；GNSS 引擎带卫星数、横向与海拔抖动，路线跑完可自动续圈（无限跑）。
- **三套皮肤** — Miuix（HyperOS 4 风格，默认）/ MD3E（Material 3 Expressive）/ COUI（ColorOS 17，基于 [COUI-Kit](https://github.com/ItosEO/COUI-Kit) 17），设置里即时切换，偏好保留到下次启动。
- **HyperOS 4 适配** — 实况通知（进度 + 暂停 / 停止）、省电策略 / 自启动 / 后台弹出页面的跳转引导、最近任务隐身。
- **纯本地** — 路线、配置、日志默认都留在本机（日志可选上传 WebDAV 备份）；只有地图与搜索走网络，不需要账号。

## 获取

- **自己构建**（推荐）：见下方[快速开始](#快速开始)；Android APK 在 `app/build/outputs/apk/release/`，桌面编辑器在 `editor/build/jpackage/GhostRunEditor/`。
- **Release 页**：最新正式版在 [Releases](https://github.com/chuncui24/ghostrun/releases)。同一次 Release 提供 Android APK（`GhostRun-<版本>-arm64-v8a.apk`）、Windows 编辑器（`GhostRunEditor-<版本>-win-x64.zip` 与 `GhostRunEditor-<版本>-win-arm64.zip`），附 `SHA256SUMS.txt`。Linux 桌面编辑器不在 Release 里提供，请在 Linux 上本地 `make editor-linux` 构建。
- **CI 一键构建（临时包）**：GitHub → Actions → `Build All (三端)` → `Run workflow`，选分支后点一次，Android / Windows x64 / Windows ARM64 三个 job 并行构建；在同一次 run 的 Artifacts 里下载 `ghostrun-release-arm64`（Release APK）、`ghostrun-editor-windows`（Windows x64 zip）、`ghostrun-editor-windows-arm64`（Windows ARM64 zip）。产物保留 1 天，要长期保存或对外发布请走 Release。Linux 桌面版本地构建，不进 CI。
- **单端 CI**：也可以单独运行 `Android Build` 或 `Desktop Editor Build`，手动运行同样会上传对应 artifact（目前 PR 不触发 CI，无需考虑 PR 上传）。
- **Fork / 新仓库首次启用**：如果 Actions 页提示 workflows 被禁用，点一次 `I understand my workflows, go ahead and enable them`（允许工作流），之后 `Build All (三端)` 的按钮才可用。

Android 对外只发 **release arm64-v8a**，不再发 debug 包；桌面端只发 app-image 绿色包。

> **官方包唯一来源**：本仓库的 [Releases](https://github.com/chuncui24/ghostrun/releases) 页面。
> 本项目不上架任何应用商店，其他地方出现的同名包请勿安装。
>
> 说明：仓库历史里出现过早期开发阶段使用的签名 key（项目初始随机生成，已停用，且已从工作树移除）。
> 它不是任何官方发布的签名凭据，请勿用于任何分发。自行构建 / fork 请使用自己的 keystore。

## 快速开始

### 环境要求

| 组件 | 版本 |
|---|---|
| JDK | 21（**不要用 25**：Gradle 9.3.1 启动器 / AGP 9.1.1 会在版本解析上报错） |
| Android SDK | platform 37 + build-tools 36.x |
| Gradle | 9.3.1（wrapper 已带，指向腾讯镜像） |
| 桌面端 | Windows 10/11 x64 或 Windows on ARM（ARM64）/ Linux x64（X11 或 XWayland） |

`build.cmd` 是 Windows 入口；Linux / macOS 用 `./gradlew`。`editor` 是纯 JVM 本地服务 + 浏览器前端，任何平台都能跑；`jpackage` 打包支持 Windows（x64 / ARM64）和 Linux（各自在本平台执行，不能跨平台打包）。

> [!IMPORTANT]
> `gradle.properties` 里钉死了维护者本机的 Windows JDK 路径（`D:/AndroidToolchain/jdk21`）。Linux / macOS 跑 `./gradlew` 必须加 `-Dorg.gradle.java.home="$JAVA_HOME"`，否则会找不到该路径。CI 已统一用这个参数覆盖。

### 1. 克隆与本地配置

```powershell
git clone https://github.com/chuncui24/ghostrun.git
cd ghostrun
Copy-Item local.properties.example local.properties
```

Linux / macOS 用 `cp local.properties.example local.properties`。

- `sdk.dir` 改成你机器上的 Android SDK 路径（Windows 需转义，Linux / macOS 直接写绝对路径）；
- 三个高德 Key 留空也能编译，只是地图不可用（申请见 [CREDENTIALS.md](./CREDENTIALS.md)）。

### 2. 编译与单测

Windows：

```powershell
build.cmd            # = gradlew check：core + editor 全部单测（数量以源码为准）
```

Linux / macOS：

```bash
export JAVA_HOME=<JDK 21 路径>
make check            # 等价上一条（见仓库根 Makefile；make 无参打印所有目标）
# 或者直接：./gradlew check -Dorg.gradle.java.home="$JAVA_HOME"
```

### 3. 出 Release 包

```powershell
build.cmd release-v8a   # R8 + 资源裁剪，只出 arm64-v8a
```

Linux / macOS：

```bash
./gradlew :app:assembleRelease -Pghostrun.abi=arm64-v8a -Dorg.gradle.java.home="$JAVA_HOME"
```

> [!TIP]
> 不要在 Android Studio 的终端直接跑 `gradlew.bat` —— 它默认的 JBR 是 25，会报 `25.0.4.1`。`build.cmd` 会把 `JAVA_HOME` 指到 JDK 21（`JDK` 环境变量可覆盖，SDK 同理用 `ANDROID_SDK`）。

### 4. 路线编辑器

Windows：

```powershell
build.cmd runHttp                 # API 127.0.0.1:8787，页面 127.0.0.1:8788
build.cmd :editor:packageEditor   # jpackage 出 Windows app-image（GhostRunEditor.exe）
```

Linux：

```bash
make editor                # 纯本地服务 + 浏览器，等价 :editor:runHttp
make editor-linux          # 打 app-image：editor/build/jpackage/GhostRunEditor/bin/GhostRunEditor
# 或者直接：./gradlew :editor:packageEditorLinux -Dorg.gradle.java.home="$JAVA_HOME"
```

> Linux 桌面编辑器**不再由 CI 出包**（省 CI 配额），请在 Linux 上本地 `make editor-linux` 自出；官方 Release 只提供 Windows x64 / ARM64 桌面包。

`packageEditorLinux` 只能在 Linux 上执行；产物是自带运行时的 `tar.gz` 绿色包。运行需要系统有 `libgl1`、`libx11-6`、`libxext6`、`libxrender1`、`fontconfig`（以及用于打开浏览器的 `xdg-utils`），中文界面建议装 `fonts-noto-cjk`。Wayland 会话通过 XWayland 运行。

`packageEditor` / `packageEditorLinux` 在非 ASCII 路径下会报「目标目录不可写」，用 `-Dghostrun.jpackage.dest=<ASCII 目录>` 指定输出。

## 签名

签名 keystore **不随仓库分发**，fork 者自备：默认 `keystore/ghostrun.jks`（debug / release 共用），
也可用 `local.properties` 的 `KEYSTORE_FILE` 指向别处；口令读 `KEYSTORE_PASSWORD` / `KEY_ALIAS`，留空回退默认值 `ghostrun`。
**找不到 keystore 时产出 unsigned 包**（能编译、不能发版），不会回退到仓库内置签名。详见 [CREDENTIALS.md](./CREDENTIALS.md)。

> [!WARNING]
> 仓库历史里出现过早期开发阶段的签名 key（项目初始随机生成，已停用且从工作树移除），请勿用于任何分发。
> 转公开后请用**新生成的 key** 发版；本次不重写历史，理由见 [OPEN-SOURCE-CHECKLIST](./docs/OPEN-SOURCE-CHECKLIST.md)。

## 云编译

编译与发版拆成不同 workflow：

| Workflow | 触发 | 内容 | 产物 |
|---|---|---|---|
| `build-all.yml` | 手动 `Run workflow`（一键） | 并行调用 `android-build.yml` + `desktop-build.yml`，一次构建 APK + Windows 桌面（x64 / ARM64） | `ghostrun-release-arm64` / `ghostrun-editor-windows` / `ghostrun-editor-windows-arm64`（保留 1 天） |
| `android-build.yml` | **仅手动 / `Build All` 调用**（PR/push 自动触发已暂停，`app/**` 等路径规则暂存于 git 历史） | `:core:manualTest` + `:app:assembleRelease` | `ghostrun-release-arm64`（仅手动运行上传） |
| `desktop-build.yml` | **仅手动 / `Build All` 调用**（同上） | `:core:manualTest` + `:editor:manualTest` + `:editor:packageEditor`（Windows x64 / ARM64） | `ghostrun-editor-windows` / `ghostrun-editor-windows-arm64`（仅手动运行上传） |
| `auto-release.yml` | 手动 dispatch（选 patch / minor / major） | 推 `vX.Y.Z` tag，再 dispatch `release.yml` | — |
| `release.yml` | `v*` tag 或手动 dispatch | 构建 Android APK + Windows x64/ARM64 编辑器，合成**一个** GitHub Release；更新日志按 Android / 桌面端（Windows）分开，并把 README 版本号回写成该版本 | GitHub Release |

> [!NOTE]
> **2026-12 起 CI 自动触发（PR / push）已暂停**（本机月额度用尽），两个编译 workflow 目前只由手动 `Run workflow` 或 `Build All (三端)` 调用；原路径过滤规则保留在 workflow 文件的 git 历史里，**计划 2027-01 恢复**（新签名 key 已配 Secrets，恢复后才会被 CI 使用），届时把 `on:` 中的 `pull_request` / `push` 块加回即可。`core/**` 与根 Gradle 配置仍由各端共用（桌面端在 `windows-latest` / `windows-11-arm` 分别打包；Linux 桌面版本地构建，CI 不出包）。想一次拿齐 APK + Windows 桌面（x64 / ARM64），用 `Build All (三端)` 手动跑一次。高德 Key 从仓库 Secrets 注入：`AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE`（`AMAP_KEY` 为历史遗留，代码不读）；未配置时为空字符串，构建照常、地图不可用。

发版是手动的：Actions → `Auto Release` → `Run workflow`，选 `patch` / `minor` / `major` 后，它会推 `vX.Y.Z` tag 并 dispatch `release.yml`——Android 与桌面端（Windows）产物在同一个 Release 里，不再分多个发。README 的版本徽章与「当前版本」行由 `release.yml` 自动回写。也可以直接打并推 `vX.Y.Z` tag 触发 `release.yml`。完整流程、tag 规则和一次性配置见 [docs/release.md](./docs/release.md)。

## 模块

| 模块 | 技术栈 | 职责 | 单测 |
|---|---|---|---|
| `core` | 纯 JVM Kotlin | 几何、WGS-84 / GCJ-02 转换、路线与 `TrackLibrary`、GNSS 模拟、心率模型、JSON 编解码 | 以源码为准 |
| `editor` | JVM + 浏览器前端 | 本地 HTTP 服务 + 高德 JS 底图编辑器，jpackage 打包（Windows / Linux） | 以源码为准 |
| `app` | Android / Compose | 三套皮肤、前台模拟服务、LSPosed 模块（Health Connect 心率、StepProvider 步频）、OOBE 与权限引导 | 0（依赖真机） |

> 测试数量唯一真源是源码，不要抄历史数字。核对：`grep -rc "@Test" core/src/test editor/src/test | awk -F: '{s+=$2} END {print s}'`；新测试类须登记到对应 `build.gradle.kts` 的 `manualTest args(...)`，否则不跑也不报错。

## 高德 Key

| 键 | 用途 | 类型 |
|---|---|---|
| `AMAP_WEB_KEY` | 编辑器底图 / Android WebView 地图 | Web 端（JS API）Key；桌面可写 `local.properties` 或启动器设置，Android 在 App 内导入 |
| `AMAP_WEB_SECURITY_CODE` | 编辑器底图 / Android WebView 地图 | JS API v2.0 安全密钥，存储位置同上 |
| `AMAP_KEY` | —（历史遗留） | 原生 Android SDK Key，代码已不读；CI 仍会注入但与构建无关，无需配置 |

地图走 WebView JS API，**不绑包名 + SHA1**；安全边界是控制台域名白名单 + 配额。

申请步骤、绑定关系与换签名后的处理见 [CREDENTIALS.md](./CREDENTIALS.md)。

## 已知限制

- 仅支持 **Android 12+**（`minSdk 31`）；注入与心率拦截依赖 **root / LSPosed**，部分能力需真机验证。
- `editor` 的 Linux 包依赖 X11 / XWayland 与 `libGL`（见「路线编辑器」）；GNOME 没有传统托盘时「关窗收进托盘」会置灰，属预期降级。
- 桌面端不能交叉打包：Windows 包在 Windows 上打，Linux 包在 Linux 上打。
- Windows 包分 x64 / ARM64 两种：**Windows on ARM（Snapdragon X 系列、Windows 11 26H1 ARM64 设备）必须下 `win-arm64`**；x64 包在纯 ARM64 系统上会在启动器阶段报 `Failed to launch JVM`（issue #96）。
- Android 对外只发 arm64-v8a；需要 v7a 可自行跑 `build.cmd release`（Windows，双 ABI）或 `./gradlew :app:assembleRelease`（双 ABI）。
- 地图与搜索需要自备高德 Web Key（JS API）；不绑包名 + SHA1，换签名无需重新申请。历史遗留的 `AMAP_KEY` 已不再使用。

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
- 提 Issue 请用仓库模板，附上版本号（设置 → 关于）、机型、Android 版本与复现步骤；桌面端附系统（Windows / Linux）；视觉问题附截图或录屏。
- 欢迎提交修复、特性与文档改进；主要贡献者与分工见 [CONTRIBUTORS.md](./CONTRIBUTORS.md)。
- 仓库自带 `AGENTS.md`，AI 助手（Codex / Claude Code 等）可直接按约束开工。

## 许可、来源与名称

- 本项目自有源码采用 **[GPL-3.0](./LICENSE)**；修改版与分发版需保留同样的许可与来源说明。
- 来源：[Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)（`f0d82ef`）→ [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo)；上游源码未放入本仓库，需要时自行 clone。
- 第三方组件保留各自许可：Miuix、[COUI-Kit](https://github.com/ItosEO/COUI-Kit)（MPL-2.0）、[LSPosed](https://github.com/LSPosed/LSPosed)、[libxposed/api](https://github.com/libxposed/api)、[libxposed/service](https://github.com/libxposed/service)、高德地图 SDK。
- 名称与标识：ColorOS 归 OPPO，HyperOS 归小米，Material 3 归 Google，高德归高德软件所有；本项目与上述公司无隶属、授权或背书关系。
- 免责声明见文首；使用即表示你已阅读并同意自行承担全部后果。
