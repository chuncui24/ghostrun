# GhostRun

Android 虚拟定位 / 路线模拟工具，Kotlin 重写版。目标：**可用的模拟跑步**——真步频、不闪回真实位置、跑完不断线、路线可精确规划。

> 重写自 [Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)（fork 自 [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo)），**GPL-3.0**，见 [LICENSE](./LICENSE)。

## 免责声明

仅供合法合规的开发、调试、学习与研究使用。请勿用于作弊、绕过平台规则或其他违法违规用途；使用者自行承担全部后果。

## 当前状态

版本 `0.6.0`（APK versionCode 6）。三个模块：

| 模块 | 类型 | 职责 | 测试 |
|---|---|---|---|
| `core` | 纯 JVM Kotlin | 几何、WGS-84/GCJ-02 坐标转换、路线（含 `TrackLibrary` 多路线）、GNSS 模拟引擎、心率模型、JSON 编解码 | JUnit 191（13 个测试类） |
| `editor` | JVM + JavaFX | Windows 路线编辑器：Canvas 绘图 + 高德 WebView 底图，也能以 HTTP 模式在浏览器里跑 | JUnit 9 |
| `app` | Android | Miuix + Material3 双主题 UI + 高德 Android SDK + 前台模拟定位服务 + LSPosed 模块（Health Connect 心率拦截、StepProvider 步频） | 0（依赖真机/Robolectric） |

UI 规格以 [docs/layout/UX-FINAL.md](./docs/layout/UX-FINAL.md) 为唯一真源；构建与踩坑记录见 [docs/build-and-config.md](./docs/build-and-config.md)；**协作者与 agent 开工前先读 [AGENTS.md](./AGENTS.md)**。

## 环境要求

- JDK 21（**不要用 25**：AGP 9.1.1 会报版本号解析错误）
- Android SDK：platform 37 + build-tools 36.x
- Gradle 9.3.1（wrapper 已带，指向腾讯镜像）
- Windows（`editor` 的 JavaFX 依赖目前按 `win` classifier 写死；其它平台需改 `editor/build.gradle.kts` 里的坐标）

## 快速开始

```bash
git clone <仓库地址> ghostrun
cd ghostrun

# 1) 本地配置（不会进版本库）
copy local.properties.example local.properties
#    - sdk.dir 改成你机器上的 Android SDK 路径
#    - 高德 Key 三个值留空也能编译，只是地图不可用；怎么申请见 CREDENTIALS.md

# 2) 编译 + 跑单测
build.cmd              # = gradlew check（core + editor 全部单测）
```

常用命令：

```bash
build.cmd              # = gradlew check（core + editor 全部单测）
build.cmd apk          # Debug：armeabi-v7a + arm64-v8a 两个 APK
build.cmd apk-v8a      # Debug：只出 arm64-v8a
build.cmd release      # Release（R8 + 资源裁剪）：两个 ABI
build.cmd release-v8a  # Release：只出 arm64-v8a（推荐真机验证用）
build.cmd runHttp      # 启动编辑器（本地 HTTP 服务，浏览器访问 127.0.0.1:8788）
```

> Miuix 与 MD3E 是**同一 App 内的两套可切换主题**，默认 Miuix；已移除 `m3e` / `miuix`
> productFlavors，包名始终为 `com.ghostrun.app`。切换入口在「设置 → 外观 → 界面风格」；
> MD3E 主题的「设置」页顶部也有同一开关，切过去后仍能切回。
> 源码分别位于 `app/src/main/kotlin/com/ghostrun/app/ui/miuix/` 与 `ui/m3e/`。

签名：默认使用 `keystore/ghostrun.jks`（debug/release 共用），口令从 `local.properties` 的 `KEYSTORE_PASSWORD` / `KEY_ALIAS` 读；读不到时回退到 `keystore/ghostrun.properties`。

> ⚠️ **私有阶段临时约定（开源前必改）**：本仓库目前是**私有库**，为方便本机 / CI / 协作方零配置构建，
> 临时把 `keystore/ghostrun.jks` 与口令文件 `keystore/ghostrun.properties` 一起**纳入了版本库**。
> 这样 clone 下来直接 `build.cmd` / `./gradlew` 就能出包，CI 也不需要任何 secret。
> **但这等于把签名私钥放进了 git 历史。** 一旦要开源（仓库转 public / 分发源码），**必须**按
> [`docs/OPEN-SOURCE-CHECKLIST.md`](./docs/OPEN-SOURCE-CHECKLIST.md) 执行：删除 keystore、
> **重写 git 历史**、**更换签名 key**、让 GitHub 清理旧对象缓存、改造/关闭 Actions。
> 直接 fork 本仓库用于二次分发者，请自备 `keystore/ghostrun.jks` 与自己的高德 Key。

## 云编译（GitHub Actions）

仓库自带 `.github/workflows/android-build.yml`，在 GitHub 的 Ubuntu runner 上：

- 跑等价于 `build.cmd check` 的单测（`:core:manualTest` + `:editor:manualTest`）；
- 编译 `:app:assembleRelease`（R8 + 资源收缩）并上传 arm64-v8a Release APK 作为 artifact；
- 用 `jpackage` 打出桌面编辑器 `app-image`（zip）作为 artifact。

> **高德 Key 通过 GitHub Secrets 注入**（仓库 Settings → Secrets and variables → Actions）：
> `AMAP_KEY`（App 端 Android Key）、`AMAP_WEB_KEY` + `AMAP_WEB_SECURITY_CODE`（编辑器 JS API Key）。
> 未配置对应 secret 时为空字符串，构建照常、只是地图不可用。
> 私有阶段 CI 产物**地图可用**（下载的 APK / 编辑器 zip 直接能看图）。
> ⚠️ 这样 Key 会随 CI 产物分发；**转公开前务必轮换这些 Key**，并按
> [`docs/OPEN-SOURCE-CHECKLIST.md`](./docs/OPEN-SOURCE-CHECKLIST.md) 删除 keystore、改造 workflow。

## 高德 Key

三个值都放在 `local.properties`（已在 `.gitignore` 里）：

| 键 | 用途 | 类型 |
|---|---|---|
| `AMAP_KEY` | 手机端地图/定位/搜索 | Android 平台 Key，绑包名 `com.ghostrun.app` + SHA1 |
| `AMAP_WEB_KEY` | 编辑器底图 | Web 端（JS API）Key |
| `AMAP_WEB_SECURITY_CODE` | 编辑器底图（JS API v2.0 强制） | 对应的安全密钥 |

申请步骤、绑定关系、换签名后的处理见 [CREDENTIALS.md](./CREDENTIALS.md)。

## 文档索引

- [docs/build-and-config.md](./docs/build-and-config.md) — 工具链、签名、模块结构、坐标系约定、40+ 条踩坑记录
- [docs/layout/UX-FINAL.md](./docs/layout/UX-FINAL.md) — UI/交互的唯一真源
- [docs/layout/ready-vs-todo.md](./docs/layout/ready-vs-todo.md) — 已完成 vs 待办
- [docs/research-fuckschoolrun.md](./docs/research-fuckschoolrun.md) — 原工具的问题调研（为什么重写）
- [docs/research-health-connect-heart-rate.md](./docs/research-health-connect-heart-rate.md) — 心率拦截方案调研
- [study/apk-size/](./study/apk-size) — APK 体积拆解

## 贡献者

欢迎任何人参与。主要贡献者与各自的负责范围见 [CONTRIBUTORS.md](./CONTRIBUTORS.md)；协作方式与代码约束见 [AGENTS.md](./AGENTS.md)。

## 致谢

- [Acooldog/fuckschoolrun](https://github.com/Acooldog/fuckschoolrun)（`f0d82ef`）— 原项目与 GPL-3.0 授权
- [ZCShou/GoGoGo](https://github.com/ZCShou/GoGoGo) — 更早的源头
- [LSPosed](https://github.com/LSPosed/LSPosed)（`df74d83`）、[libxposed/api](https://github.com/libxposed/api)（`79b75b4`）、[libxposed/service](https://github.com/libxposed/service)（`0cfe0a4`）— Xposed modern API 102 的参考实现

上游源码没有放进本仓库，需要时按上面的仓库地址自行 clone。
