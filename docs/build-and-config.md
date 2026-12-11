---
title: GhostRun 构建与配置
type: reference
project: GhostRun
tags: [ghostrun, build, gradle, android, toolchain]
created: 2026-11-21
status: active
---

# GhostRun 构建与配置

> 完整交接记录见 [[HANDOFF-notes]]，给新对话的提示词见 [[HANDOFF-prompt]]。

## 快速开始

Windows（PowerShell）：

```powershell
cd <仓库根目录>

.\build.cmd check          # 编译 + 全部测试（数量以源码为准，见「模块结构」）
.\build.cmd runHttp        # 启动编辑器（本地 HTTP 服务，浏览器访问 127.0.0.1:8788）
\build.cmd :editor:runLauncher   # 启动通用启动器（起服务 + 自动打开系统浏览器）
\build.cmd :editor:packageEditor # 用 jpackage 打包 Windows app-image（见下方「编辑器启动器与打包」）
.\build.cmd apk            # Debug APK（armeabi-v7a + arm64-v8a）
.\build.cmd apk-v8a        # Debug APK，仅 arm64-v8a
.\build.cmd release        # Release APK（R8 + 资源裁剪），两个 ABI
.\build.cmd release-v8a    # Release APK，仅 arm64-v8a
```

Linux / macOS（Bash）：

```bash
export JAVA_HOME=<JDK 21 路径>

# 都可以用仓库根的 Makefile 简化（make 工作目录会自己处理 -D 覆盖）：
make check          # 编译 + 全部测试
make editor         # 起 HTTP 后端（127.0.0.1:8787 / 8788）
make editor-linux   # 打 Linux app-image（只能在 Linux 上执行）
make release-v8a    # Release APK，arm64-v8a

# 等价的手写命令：
./gradlew check -Dorg.gradle.java.home="$JAVA_HOME"
./gradlew :editor:runHttp -Dorg.gradle.java.home="$JAVA_HOME"
./gradlew :editor:runLauncher -Dorg.gradle.java.home="$JAVA_HOME"
./gradlew :editor:packageEditorLinux -Dorg.gradle.java.home="$JAVA_HOME"
./gradlew :app:assembleRelease -Pghostrun.abi=arm64-v8a -Dorg.gradle.java.home="$JAVA_HOME"
```

**Windows 不要直接用 `gradlew.bat`** —— Android Studio 自带的 JBR 是 25，Gradle 9.3.1 的启动器不支持，会报 `25.0.4.1` 错误。`build.cmd` 会把 `JAVA_HOME` 指向 JDK 21（默认 `D:\AndroidToolchain\jdk21`，可用环境变量 `JDK` 覆盖，Android SDK 同理用 `ANDROID_SDK` 覆盖）。

**Linux / macOS** 没有 `build.cmd`，用 `./gradlew`（或仓库根 `make`，它已帮你加好 `-D` 覆盖）；仓库里的 `gradle.properties` 钉死了维护者本机的 Windows JDK 路径，必须用 `-Dorg.gradle.java.home="$JAVA_HOME"` 覆盖，否则 Gradle 会报该路径无效。

在 Android Studio 里打开项目时，去
**File → Settings → Build Tools → Gradle → Gradle JVM**
选你的 JDK 21 目录（示例：`D:\AndroidToolchain\jdk21`）。

## worktree 里第一次构建（本机配置不跟过来）

`local.properties` 在 `.gitignore` 里，`git worktree add` 建出来的新目录**不会带它**。第一次在新 worktree 里跑 `build.cmd` 会直接失败：

```text
> SDK location not found. Define a valid SDK location with an ANDROID_HOME environment variable
  or by setting the sdk.dir path in your project's local properties file at
  '<仓库>/.agents/worktrees/<短名>/local.properties'
```

补齐方式（从主检出复制即可，它同样被 gitignore，不会入库）：

```powershell
Copy-Item <仓库>/local.properties <仓库>/.agents/worktrees/<短名>/local.properties
```

```bash
cp <仓库>/local.properties <仓库>/.agents/worktrees/<短名>/local.properties
```

另外几点：

- `gradle.properties` 是**入库文件**，worktree 自带，不用复制。
- 如果本机 `~/.gitconfig` 或仓库配置里的 `GIT_SSH_COMMAND` 用了**相对路径**，在 worktree 里 `git fetch` / `git push` 会失败，报 `Can't open user config file <路径>`——相对路径是相对 worktree 根解析的，而配置文件通常只在主检出里。提交前显式给绝对路径：

  ```bash
  export GIT_SSH_COMMAND="ssh.exe -F '<绝对路径>/config' -o StrictHostKeyChecking=accept-new"
  ```

- 每个 worktree 建议配独立的 `GRADLE_USER_HOME`（见 AGENTS.md §2.2.4）。注意两点副作用：
  - 只在 worktree 里设 `GRADLE_USER_HOME` 时，Gradle wrapper 会和主缓存**各下一份发行版**（约 300MB）；沙箱环境下 `~/.gradle` 不可写，可以把主缓存里的 `wrapper/` 目录先复制过去。
  - Gradle 本身还要写 `~/.gradle`（如 daemon 日志）和 `~/.android`（AGP 的 analytics 设置）。在受限沙箱里这两个目录不可写时，构建会在配置阶段卡住，此时在普通终端跑构建，或临时放宽该会话的文件策略。

---

## 系统环境诊断（`scripts/sysinfo.cmd`）

提交 issue 时请附上 `scripts/sysinfo.cmd` 的输出。

**为什么需要它**：`java -version` 只打印 `64-Bit Server VM`，**不区分 x64 与 ARM64**。issue #96 就是因为这个，
排查方向一度跑偏。脚本会显式打印 `PROCESSOR_ARCHITECTURE`（AMD64 / ARM64 / x86）。

**怎么用**：

1. 双击 `scripts/sysinfo.cmd`；
2. 想同时检查编辑器本体，把脚本复制到解压后的编辑器目录（与 `GhostRunEditor.exe` 同级）再运行；
3. 脚本会在旁边生成 `sysinfo-YYYYMMDD-HHmm.txt`，把内容贴到 issue 即可。

**采集内容**：OS 版本与架构、`PROCESSOR_*` / CPU 型号核数、内存、Java 路径与版本、`JAVA_HOME`、
编辑器 exe 版本（如果在同目录）、显卡与驱动、WebView2 运行时版本。

**不采集**：用户名、序列号、MAC 地址等隐私信息。

> ⚠️ 脚本文件**必须保持 CRLF 行尾与纯 ASCII**：本仓库没有 `.gitattributes`，
> 若提交成 LF 行尾，Windows `cmd` 会把它按一条超长行解析，报 `'xxx' is not recognized`（`build.cmd` 已有此坑）。

## 工具链

一般装在某个固定目录（本机示例：`D:\AndroidToolchain\`，放在工作区外避免被沙箱回收；换成你自己的路径即可）：

| 组件 | 版本 |
|---|---|
| JDK | 21.0.13.1 LTS（Temurin） |
| Android SDK | platform-37 + build-tools 36.0.0/36.1.0 + platform-tools |
| Gradle | 9.3.1（wrapper 指向腾讯镜像） |

`local.properties` 里已写 `sdk.dir`。Linux 上不要把本机 JDK 路径写进入库的 `gradle.properties`，统一用 `-Dorg.gradle.java.home` 覆盖。

## 签名与高德 Key

**签名**：`keystore/ghostrun.jks`，debug 和 release 共用。
口令不进版本库：从 `local.properties` 的 `KEYSTORE_PASSWORD` / `KEY_ALIAS` 读，
没配时回退到自用默认值（见 `local.properties.example` 注释）。

**SHA1（如仍需绑定其他平台 Key，可填这个）**：

```
3F:12:F7:D4:E1:9B:24:D5:4B:92:B4:96:8F:10:04:FB:22:3A:BA:8E
```

### 申请高德 Key（WebView / JS API）

Android 地图已迁移为 WebView + JS API，**不再使用 Android 平台 Key**。

1. 去 https://lbs.amap.com → 控制台 → 创建应用
2. **Web 端 JS API Key**（Android WebView 与桌面编辑器共用）：
   - 类型选「Web端(JS API)」
   - 拿到 Key 和安全密钥 `securityJsCode`
   - 填进 `local.properties` 的 `AMAP_WEB_KEY=` 和 `AMAP_WEB_SECURITY_CODE=`，也可以在桌面启动器的设置页里填
   - 如需 Android 独立配额，另填 `AMAP_WEB_KEY_ANDROID=` / `AMAP_WEB_SECURITY_CODE_ANDROID=`
   - 若控制台配置域名白名单，Android 的虚拟源是 `appassets.androidplatform.net`，桌面是 `127.0.0.1`
3. **Web 服务 Key（可选）**：
   - 类型选「Web服务」，填 `AMAP_WEB_SERVICE_KEY=`
   - 只在没有地图页时，`LocationSearchHelper` 用它走 `/v3/geocode/geo` REST

`local.properties` 已有模板（见 `local.properties.example`），**不进版本库**。
每个开发者用自己的高德 Key；完整说明见仓库根目录的 `CREDENTIALS.md`。

## 模块结构

| 模块 | 类型 | 职责 | 测试 |
|---|---|---|---|
| `core` | 纯 JVM Kotlin | 几何、坐标转换、路线（`Track` / `TrackLibrary` / 录制 / 校验）、模拟引擎（含 LINKED 真实步频联动）、心率模型、JSON 编解码、GPX / TCX 导入 | 以源码为准 |
| `editor` | JVM | 路线编辑器 HTTP 后端 + Compose Desktop 启动器（API + 静态前端，用系统浏览器访问） | 以源码为准 |
| `app` | Android | Miuix + MD3E + COUI 三套主题（`app/src/main/.../ui/{miuix,m3e,coui}`）+ Compose + WebView 高德 JS API + 模拟定位 / 录制前台服务 + LSPosed 模块 | 0（依赖真机） |

`core` 是各端共享的：Android 和 Windows / Linux 桌面用同一套轨迹/坐标/模拟逻辑，避免格式漂移。

> 测试数量唯一真源是源码，不要抄历史数字。核对命令：`grep -rc "@Test" core/src/test editor/src/test | awk -F: '{s+=$2} END {print s}'`。
> 新测试类须手动登记到 `core/build.gradle.kts` / `editor/build.gradle.kts` 的 `manualTest args(...)`，否则不跑也不报错。历史交接文档里的 112 / 121 / 143 / 170 / 186 / 191 / 218 / 256 / 9 / 22 / 14 均为各轮次当时的数字，已过时。

## UI 主题与构建变体（2026-12-06 起）

- **不再有 flavor**：`flavorDimensions("ui")` 与 `productFlavors { m3e, miuix }` 已移除。
  两套 UI 同在 `app/src/main`，分别位于 `com.ghostrun.app.ui.miuix` / `com.ghostrun.app.ui.m3e`。
- **包名不变**：`com.ghostrun.app`，高德 Key 绑定与 LSPosed scope 都不受影响。
- **默认主题 Miuix**：偏好 `ui_theme` 存在 `ghostrun_mock` SharedPreferences
  （`SettingsStore.uiTheme`，枚举 `AppUiTheme { MIUIX, MD3E }`）。
- **切换入口**：Miuix 主题 →「设置 → 外观 → 界面风格」；MD3E 主题 →「设置」页顶部。
  切换立即重建主壳，冷启动后保留。
- **依赖**：`miuix-ui-android` 由 `miuixImplementation` 改为普通 `implementation`，
  与 `compose.material3` 共存。`material-icons-extended` 暂保留（实际引用约 22 种图标，
  多数不在 core 中），交由 release 的 R8 摇树裁剪。
- **构建命令**：`assembleDebug` / `assembleRelease`，产物在
  `app/build/outputs/apk/{debug,release}/app-{abi}-{buildType}.apk`，不再有 `miuix` 中间目录。

## 坐标系约定（重要）

| 场景 | 坐标系 |
|---|---|
| 注入系统定位（`LocationManager`） | **WGS-84** |
| 高德地图显示/编辑 | **GCJ-02** |
| 百度地图（如需） | BD-09 |

**编辑器内部用 GCJ-02**（和高德地图一致），**存盘时转成 WGS-84**，打开时再转回 GCJ-02。`core/geo/CoordTransform.kt` 提供双向转换，误差在厘米级。

## 坑记录

### 构建类

1. **JDK 版本**：AGP 9.1.1 + Gradle 9.3.1 要 JDK 17+，但 Gradle 启动器不认 JDK 25。Windows 用 `build.cmd`，Linux / macOS 用 `./gradlew` 并加 `-Dorg.gradle.java.home`。
2. **工作区路径含中文**：AGP 拒绝构建，`gradle.properties` 里加 `android.overridePathCheck=true`。
3. **`gradle.properties` 里的路径要转义**：`D\:/AndroidToolchain/jdk21`，否则 Lint 报 `PropertyEscape`。Linux 上不要改这一行，用命令行 `-D` 覆盖。
4. **`signingConfigs` 必须在 `buildTypes` 之前**声明，且不能 `create("debug")`（AGP 9 已自动创建）。
5. **Gradle 内置 `:test` 在 Kotlin 2.4.x 下有 classpath bug**（`ClassNotFoundException`，class 文件完好）。`core` 和 `editor` 都用自定义 `manualTest` 任务绕开，**新增测试类要手动追加到 `args(...)`**。

### R8 Kotlin metadata 警告（issue #57，2026-12-08 已修）

release 的 `:app:minifyReleaseWithR8` 曾固定刷 **70 条**
`WARNING: R8: An error occurred when parsing kotlin metadata...`。

- **不是本项目的 Kotlin 版本问题**：本项目类的 metadata 是 `mv=[2,4,0]`（Kotlin 2.4.21），
  AGP 9.1.1 自带 R8 9.1.31 的 kotlin-metadata-jvm 正好支持到 **2.4.0**。
- **真正来源是 miuix 0.9.5-rc04/rc05**：它用 **Kotlin 2.5.0** 编译，`mv=[2,5,0]`，
  R8 逐类解析失败：`Provided Metadata instance has version 2.5.0, while maximum supported version is 2.4.0`。
  默认控制台的 WARNING 不带类名，加 `--info` 才能看到
  `Class top.yukonga.miuix... has malformed kotlin.metadata()` 这种带类名的 INFO 诊断。
- **为什么 `android.r8.version` 无效**：AGP 9.1.1 把 R8 直接 shade 进 `builder-9.1.1.jar`，
  既没有 `android.r8.version`，也没有更高版本的 `SettingsR8`；而 R8 9.2.x / 9.3.x 仍只支持 metadata 2.4.0。
- **修法**：根 `build.gradle.kts` 用 `buildscript { dependencies { classpath("com.android.tools:r8:9.4.38") } }`
  把独立 R8 顶到 classpath 最前，覆盖内置的 9.1.31。9.4.38 的 kotlin-metadata-jvm 已支持 2.5.0，
  70 条警告归零，metadata 能正常改写而不是被 R8 丢掉。
- **校验**：`app/build/outputs/mapping/release/mapping.txt` 头部应显示 `# compiler_version: 9.4.38`；
  `assembleRelease` 不再出现 metadata 警告。
- **体积**：与 R8 9.1.31 基线相比，三条 ABI 产物大小不变（28.44 / 26.10 / 15.29 MB）。
- 若未来 AGP 自带的 R8 已支持 Kotlin 2.5，删掉这段 buildscript 即可。

### JavaFX 类（已移除，2026-12-06 去 JFX 化）

> editor 的 JavaFX 桌面壳（`EditorApp`/`AmapBridge`/`MapPageHtml`/`MapHttpServer`/`TrackPainter`/`DiagMap`）
> 已于 2026-12-06 删除，editor 改为纯 HTTP 后端（`HttpModeKt`），用系统浏览器访问。以下为历史坑，仅供追溯：

6. ~~OpenJFX 不带 classifier 的 jar 是空壳……~~（已无 JFX 依赖）
7. **Kotlin 函数名决定 main 类名**：`HttpMode.kt` 里的 `fun main` 生成 `HttpModeKt`。
8. **`build/classes/kotlin/main` 不在默认 classpath**，`JavaExec` 要显式补上。

### 地图类

11. **高德 JS API v2.0 强制要求 `securityJsCode`**，没有它地图白屏。必须在加载 `loader.js` 之前设置 `window._AMapSecurityConfig`。
12. **高德 JS API 必须联网**，没有官方离线方案（离线包是灰色地带）。
13. **Android 端已移除原生高德 SDK**：地图改为本仓库 `assets/map/` 的 WebView 页面，通过虚拟源 `https://appassets.androidplatform.net/assets/map/android-map.html` 加载；不再有 `com.amap.api:3dmap-location-search` 依赖。网络层只剩 `loader.js`（`webapi.amap.com`）与底图瓦片。

## Android 安装与 LSPosed 模块（重要）

安装/更新 APK 后，步频/步数注入依赖下面两步：

1. 授予安全设置写权限（MockLocationService 用 Settings.Global "ghostrun_sim_state" 发布状态需要它；不授予也不影响步频，模块会走 StepProvider 实时通道，但建议授予以便排查）：

       adb shell pm grant com.ghostrun.app android.permission.WRITE_SECURE_SETTINGS

2. 重装/更新模块 APK 后让 LSPosed 重新加载模块：重启手机，或在 LSPosed 管理器把 GhostRun 模块关→开 / 杀掉 LSPosed daemon 后重开目标 App。否则可能出现 LSPosedService: Failed to find package info of com.ghostrun.app，且无 GhostRunModule loaded 注入日志（表现为步频不生效）。作用域需包含 com.yunzhi.tiyu。

验证：目标 App 启动后

       adb logcat | grep -E "GhostRunXposed|Synced via"
       adb shell settings get global ghostrun_sim_state   # 应随步数/步频实时变化

SensorHub 优先走 StepProvider（读 prefs，实时、不依赖 WRITE_SECURE_SETTINGS），Provider 不可用时才回退 Settings.Global。

## 编辑器启动器与打包（PR2，去 JFX 化第二步）

editor 现在是纯 HTTP 后端 + 静态前端 + Compose Desktop 启动器，用系统浏览器打开。入口与打包：

| 命令 | 作用 |
|---|---|
| `build.cmd runHttp` | 起 API(8787) + 静态(8788)，打印 URL（不自动开浏览器，端口写死） |
| `build.cmd :editor:runLauncher` | **通用启动器**：端口自适应（8787/8788 被占则递增找空闲）、把实际 API 端口写进 `config.js`；headless/失败时降级为打印 URL |
| `build.cmd :editor:packageEditor` | 用 JDK 自带 **jpackage** 出 Windows `app-image`（零第三方依赖），产物 `editor/build/jpackage/GhostRunEditor/GhostRunEditor.exe` |
| `./gradlew :editor:packageEditorLinux` | 用 **jpackage** 出 Linux `app-image`，产物 `editor/build/jpackage/GhostRunEditor/bin/GhostRunEditor`；图标用 `editor/packaging/app-icon.png`（Linux 只接受 PNG） |

Linux 上的命令都要加 `-Dorg.gradle.java.home="$JAVA_HOME"`（原因见「快速开始」）。

启动器条目：`editor/src/main/kotlin/com/ghostrun/editor/Launcher.kt`（`LauncherKt`，`application.mainClass`）；
`HttpMode.kt` 保留供 `runHttp` 单独使用。资源定位：`-Dghostrun.home=<根目录>`，未设时从工作目录向上找含 `editor/frontend` 的根。

### 已知限制：jpackage 不能在非 ASCII 路径下打包

若工作区路径含非 ASCII 字符（如中文目录名），jpackage 会报「目标目录不可写」。`packageEditor` / `packageEditorLinux` 都会**提前检测并给出明确报错**。
解决办法：在纯 ASCII 路径的检出或 CI runner 上打包，或用 `-Dghostrun.jpackage.dest=<ASCII 目录>` 指定输出目录，例如：

```bat
build.cmd :editor:packageEditor -Dghostrun.jpackage.dest=D:\build\ghostrun-editor   :: 输出目录随你改
```

```bash
./gradlew :editor:packageEditorLinux -Dghostrun.jpackage.dest=/tmp/ghostrun-editor -Dorg.gradle.java.home="$JAVA_HOME"
```

Linux 的 jpackage 不能跨平台打包，必须在 Linux 上执行；运行依赖 `libgl1`、`libx11-6`、`libxext6`、`libxrender1`、`fontconfig` 与 `xdg-utils`。

> 打包时仅把干净的 `editor/frontend`（排除运行期 `config.js`）打进 app-image 的 `app` 目录，
> 并通过 `--java-options -Dghostrun.home=$APPDIR` 让启动器在打包后仍能定位资源。
> `local.properties`、签名文件与开发者测试轨迹不会进入发布包，用户可在首次启动引导或设置页填入高德 Key。

### 编辑器：导出 JSON 与逐点编辑（PR #14）

- **导出 GhostRun JSON**：顶栏「导出全部」（`GET /api/tracks/export`，整个路线库）与「导出当前」（`GET /api/tracks/{id}/export`，单条）。
  内容为 `TrackJsonCodec` 的原生 WGS-84 格式，可直接被 App 端 `decodeLibrary` / `decode` 读取，或作为备份/分享。
- **逐点编辑**：图上点击选中点后，右侧「选中点」面板可
  - 手输「纬度/经度」后按 **Enter** 或点「应用坐标」精确改点（`PUT /api/tracks/{id}/points/{index}`）；
  - 点「在其后插点」在选中点之后插入新点（初值取相邻两点中点，`POST /api/tracks/{id}/points/{index}`）；
  - 删除点、绘制追加点、移动模式拖动顶点（均已支持，拖动会保留原点海拔）。

### 编辑器：导入 GPX / TCX（issue #72，PR #73）

- 顶栏「导入 GPX / TCX」打开系统文件选择器；前端先按 `file.size` 卡 10MB，再把 UTF-8 文本发到 `POST /api/import`（body `{fileName, content}`）。
- 服务端统一走 `core.io.TrackImport`，和 App 端同一套规则：扩展名优先、再按根元素嗅探；WGS-84 原样落盘，返回前端时转 GCJ-02；非法坐标剔除、空轨迹 / 单点 / 畸形 XML / 超大文件都返回 400 + 可读错误；UTF-8 BOM 在解析前剥离（部分运动健康 App 导出会带）。
- 导入成功后自动刷新左侧路线列表、选中新路线并「适应窗口」；不覆盖当前路线。
- 端点测试在 `editor/src/test/kotlin/com/ghostrun/editor/server/EditorApiHandlerTest.kt`，已登记到 `editor/build.gradle.kts` 的 `manualTest args(...)`。

## Linux 桌面端（Ubuntu / Debian）

代码本身零平台依赖。**CI 不再生产 Linux 桌面包**（省 CI 配额），请在 Linux 上本地构建：

```bash
make editor-linux     # 等价下面两条
```

手动方式（Linux 上用 JDK 21 自带的 jpackage 打 app-image）：

```bash
sudo apt install openjdk-21-jdk   # Ubuntu 24.04+ 自带；Ubuntu 22.04 用 Temurin 21 或自备 JDK 21
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64

./gradlew :editor:packageEditorLinux -Dorg.gradle.java.home="$JAVA_HOME"
tar -czf GhostRunEditor-linux-x64.tar.gz -C editor/build/jpackage GhostRunEditor
```

产物是 `editor/build/jpackage/GhostRunEditor/bin/GhostRunEditor`，自带裁剪运行时，解压即用（tar 会保留可执行位）。
运行依赖 `libgl1`、`libx11-6`、`libxext6`、`libxrender1`、`fontconfig` 与 `xdg-utils`，中文界面建议 `fonts-noto-cjk`；Wayland 会话走 XWayland。

开发态可以不起 GUI，直接 `./gradlew :editor:runHttp -Dorg.gradle.java.home="$JAVA_HOME"`（浏览器访问 127.0.0.1:8788）。

jpackage 不能跨平台打包：Linux 包只能在 Linux 上打，Windows 包只能在 Windows 上打。Android 端打包不限平台（`./gradlew :app:assembleRelease`）。

### Windows 下 `.gradle` 为目录联接（Junction）导致 `Unresolved reference 'plugins'`

若在本机将 `%USERPROFILE%\.gradle` 设为 NTFS 目录联接（Junction，例如指向 `D:\DevCache\gradle`），Gradle 9.3.1 内置 Kotlin 脚本编译器可能无法索引经过 Junction 解析后的 classpath 与 Version Catalog 访问器，进而在首次编译 `build.gradle.kts` 时报 `Unresolved reference 'plugins'` / `'libs'`。

解决办法：执行 Gradle 前显式将 `GRADLE_USER_HOME` 设为目标**真实路径**（不要经过 Junction）：

```bat
set GRADLE_USER_HOME=D:\DevCache\gradle
gradlew.bat check --console=plain
```
