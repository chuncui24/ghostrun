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

```powershell
cd D:\Agent_All\DSH_Tinker_折腾

.\build.cmd check          # 编译 + 全部测试（core 191 + editor 9）
.\build.cmd runEditor      # 启动 Windows 路线编辑器
.\build.cmd apk            # Debug APK（armeabi-v7a + arm64-v8a）
.\build.cmd apk-v8a        # Debug APK，仅 arm64-v8a
.\build.cmd release        # Release APK（R8 + 资源裁剪），两个 ABI
.\build.cmd release-v8a    # Release APK，仅 arm64-v8a
```

**不要直接用 `gradlew.bat`** —— Android Studio 自带的 JBR 是 25，Gradle 9.3.1 的启动器不支持，会报 `25.0.4.1` 错误。`build.cmd` 会把 `JAVA_HOME` 钉到 `D:\AndroidToolchain\jdk21`。

在 Android Studio 里打开项目时，去
**File → Settings → Build Tools → Gradle → Gradle JVM**
选 `D:\AndroidToolchain\jdk21`。

## 工具链

装在 `D:\AndroidToolchain\`（工作区外，避免被沙箱回收）：

| 组件 | 版本 |
|---|---|
| JDK | 21.0.13.1 LTS（Temurin） |
| Android SDK | platform-37 + build-tools 36.0.0/36.1.0 + platform-tools |
| Gradle | 9.3.1（wrapper 指向腾讯镜像） |

`local.properties` 里已写 `sdk.dir`。

## 签名与高德 Key

**签名**：`keystore/ghostrun.jks`，debug 和 release 共用。
口令不进版本库：从 `local.properties` 的 `KEYSTORE_PASSWORD` / `KEY_ALIAS` 读，
没配时回退到自用默认值（见 `local.properties.example` 注释）。

**SHA1（高德 Key 要填这个）**：

```
3F:12:F7:D4:E1:9B:24:D5:4B:92:B4:96:8F:10:04:FB:22:3A:BA:8E
```

### 申请高德 Key

1. 去 https://lbs.amap.com → 控制台 → 创建应用
2. **Android 平台 Key**（手机端 App 用）：
   - 包名 `com.ghostrun.app`
   - SHA1 填上面那个
   - 填进 `local.properties` 的 `AMAP_KEY=`
3. **Web 端 JS API Key**（编辑器底图用）：
   - 类型选「Web端(JS API)」
   - 拿到 Key 和安全密钥 `securityJsCode`
   - 填进 `local.properties` 的 `AMAP_WEB_KEY=` 和 `AMAP_WEB_SECURITY_CODE=`

`local.properties` 已有模板（见 `local.properties.example`），**不进版本库**。
每个开发者用自己的高德 Key；完整说明见仓库根目录的 `CREDENTIALS.md`。

## 模块结构

| 模块 | 类型 | 职责 | 测试 |
|---|---|---|---|
| `core` | 纯 JVM Kotlin | 几何、坐标转换、路线（`Track` / `TrackLibrary` / 录制 / 校验）、模拟引擎（含 LINKED 真实步频联动）、心率模型、JSON 编解码 | **191**（13 个测试类） |
| `editor` | JVM + JavaFX | Windows 路线编辑器（Canvas + 高德 WebView 底图） | 9 |
| `app` | Android | Miuix + MD3E 双主题（`app/src/main/.../ui/{miuix,m3e}`）+ Compose + 高德 SDK + 模拟定位 / 录制前台服务 + LSPosed 模块 | 0（依赖真机/Robolectric） |

`core` 是两端共享的：Android 和桌面用同一套轨迹/坐标/模拟逻辑，避免格式漂移。

> 测试数量以源码为准：`grep -c "@Test"` 统计 `core/src/test` 为 191、`editor/src/test` 为 9；
> 历史交接文档里出现过的 112 / 121 / 143 / 170 / 186 都是各轮次当时的数字，已过时。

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

1. **JDK 版本**：AGP 9.1.1 + Gradle 9.3.1 要 JDK 17+，但 Gradle 启动器不认 JDK 25。用 `build.cmd`。
2. **工作区路径含中文**：AGP 拒绝构建，`gradle.properties` 里加 `android.overridePathCheck=true`。
3. **`gradle.properties` 里的路径要转义**：`D\:/AndroidToolchain/jdk21`，否则 Lint 报 `PropertyEscape`。
4. **`signingConfigs` 必须在 `buildTypes` 之前**声明，且不能 `create("debug")`（AGP 9 已自动创建）。
5. **Gradle 内置 `:test` 在 Kotlin 2.4.x 下有 classpath bug**（`ClassNotFoundException`，class 文件完好）。`core` 和 `editor` 都用自定义 `manualTest` 任务绕开，**新增测试类要手动追加到 `args(...)`**。

### JavaFX 类

6. **OpenJFX 不带 classifier 的 jar 是空壳**，真正的类在 `javafx-graphics:21.0.11:win` 这种带平台 classifier 的 jar 里。Gradle 不解析 Maven 的 `${javafx.platform}`，必须显式写坐标。
7. **Kotlin 函数名决定 main 类名**：`EditorApp.kt` 里的 `fun main` 生成 `EditorAppKt`。
8. **`build/classes/kotlin/main` 不在默认 classpath**，`JavaExec` 要显式补上。
9. **`GraphicsContext` 的属性访问**（`gc.fill = ...`）在部分场景下解析失败，用 `gc.setFill(...)` 显式调用更稳。
10. **辅助函数接收 `Canvas` 而不是 `GraphicsContext`**：JPMS 模块下 Kotlin 编译器有时解析不到 `GraphicsContext` 类名，但能通过 `canvas.graphicsContext2D` 推断出类型。

### 地图类

11. **高德 JS API v2.0 强制要求 `securityJsCode`**，没有它地图白屏。必须在加载 `loader.js` 之前设置 `window._AMapSecurityConfig`。
12. **高德 JS API 必须联网**，没有官方离线方案（离线包是灰色地带）。
13. **高德 Android SDK 在 Maven Central 上还活跃**：`com.amap.api:3dmap-location-search:11.3.100_loc11.3.101_sea9.8.1`（2026-10 更新），一条依赖含 3D 地图 + 定位 + 搜索。

## Android 安装与 LSPosed 模块（重要）

安装/更新 APK 后，步频/步数注入依赖下面两步：

1. 授予安全设置写权限（MockLocationService 用 Settings.Global "ghostrun_sim_state" 发布状态需要它；不授予也不影响步频，模块会走 StepProvider 实时通道，但建议授予以便排查）：

       adb shell pm grant com.ghostrun.app android.permission.WRITE_SECURE_SETTINGS

2. 重装/更新模块 APK 后让 LSPosed 重新加载模块：重启手机，或在 LSPosed 管理器把 GhostRun 模块关→开 / 杀掉 LSPosed daemon 后重开目标 App。否则可能出现 LSPosedService: Failed to find package info of com.ghostrun.app，且无 GhostRunModule loaded 注入日志（表现为步频不生效）。作用域需包含 com.yunzhi.tiyu。

验证：目标 App 启动后

       adb logcat | grep -E "GhostRunXposed|Synced via"
       adb shell settings get global ghostrun_sim_state   # 应随步数/步频实时变化

SensorHub 优先走 StepProvider（读 prefs，实时、不依赖 WRITE_SECURE_SETTINGS），Provider 不可用时才回退 Settings.Global。

## Debian 移植

代码本身零平台依赖。到 Debian 上：

```bash
sudo apt install openjdk-21-jre
# 改 editor/build.gradle.kts 里的 classifier: "win" → "linux"
gradle :editor:runEditor
```

Android 端打包照常，`build.cmd` 换成 shell 脚本、路径改掉即可。
