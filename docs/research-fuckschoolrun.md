---
title: fuckschoolrun 调研报告
type: research
project: GhostRun
tags: [ghostrun, research, gogogo, android, amap, gpl]
created: 2026-11-21
status: reference
---

# fuckschoolrun 调研报告

> 对象：https://github.com/Acooldog/fuckschoolrun （master，v2.1.0 / versionCode 20100）
> 定位：Android 虚拟定位 + 路线模拟 + NFC 快捷唤起工具，fork 自 https://github.com/ZCShou/GoGoGo
> 协议：GPL-3.0-only（**照抄代码会被传染，复刻只能重写实现**）
> 后续：GhostRun 重写进度见 [[HANDOFF-notes]]

---

## 1. 它到底在做什么

它**不是**破解学校跑步 App，也不与学校服务器通信。它做的事只有一件：

```
画路线(百度地图) → 引擎按速度插值出每一个坐标点
      → 前台 Service 用 LocationManager 的 TestProvider 把坐标塞进系统
      → 学校跑步 App 通过系统定位读到"你正在跑"
```

配套功能：NFC 工具（伪造 NDEF Intent 唤起目标 App，**不是**模拟 NFC 卡）、共享路线/配置的后端、Gitee 更新检查、教程页。

关键认知：**它只是 GPS 层的一个假数据源**。学校 App 若校验步数、加速度、心率、人脸，这个方案天然无解。

---

## 2. 技术栈全表

### 2.1 构建环境

| 项 | 值 |
|---|---|
| 语言 | Java（无 Kotlin，无协程） |
| source/targetCompatibility | Java 11 |
| Gradle | 8.13（腾讯镜像） |
| AGP | 8.13.2 |
| compileSdk / targetSdk | 36 |
| buildToolsVersion | 36.1.0 |
| NDK | 26.2.11394342（**仅为百度 so 打包，无自研 native 代码**） |
| minSdk | 28（Android 9） |
| ABI | 仅 arm64-v8a |
| 签名 | keystore/SchoolRun.jks，回退 GoGoGo.jks |
| 包名 / namespace | com.acooldog.toolbox（**源码目录仍是 com/zcshou/**，迁移未完成） |

### 2.2 依赖清单

| 库 | 版本 | 用途 | 能否替代 |
|---|---|---|---|
| `BaiduLBS_Android.jar` + `libs/arm64-v8a/*.so` | 本地 jar 6.7MB | 地图渲染、定位、POI 搜索、离线？否 | ✅ MapLibre / osmdroid + OSM |
| androidx.appcompat | 1.5.1 | 基础 UI | 可换 Compose |
| androidx.constraintlayout | 2.1.4 | 布局 | — |
| androidx.preference | 1.2.1 | 设置页 | — |
| androidx.lifecycle:lifecycle-viewmodel-ktx | 2.5.1 | ViewModel | — |
| com.google.android.material | 1.7.0 | Material 组件 | — |
| com.squareup.okhttp3:okhttp | 4.12.0 | 所有 HTTP | ✅ Ktor/Retrofit |
| com.elvishew:xlog | 1.11.1 | 日志 | ✅ Timber |
| io.noties.markwon:core | 4.6.2 | Markdown 渲染（教程/更新日志） | ✅ Compose Markdown |
| junit / espresso | 4.13.2 / 3.5.1 | 测试（仅 5 个单测文件） | — |

**没用到的（说明技术选型空白）**：Room、Retrofit、Gson/Moshi、Glide/Coil、Coroutines/Flow、RxJava、Hilt/Koin、WorkManager、DataStore。
数据层 = `org.json` 手写 + SharedPreferences + 本地 JSON 文件。

### 2.3 用到的系统能力 / API

| 能力 | API | 说明 |
|---|---|---|
| 模拟定位 | `LocationManager.addTestProvider` / `setTestProviderLocation` / `setTestProviderEnabled` | 需要 AppOps `OPSTR_MOCK_LOCATION` = 开发者选项里选中本 App |
| Provider 属性 | `ProviderProperties`(31+) / `Criteria`(旧) | 双分支兼容 |
| 前台服务 | `foregroundServiceType="location"` + WakeLock | GPS 200ms、Network 800ms 保活 |
| NMEA | 自研 `NmeaGenerator` / `CompleteNmeaGenerator` | 拼 GGA/RMC，塞进 `Location.extras` 与 NMEA 回调，骗过读原始 NMEA 的 App |
| 坐标转换 | `MapUtils` BD09 ↔ GCJ02 ↔ WGS84 | 百度给 BD09，注入必须是 WGS84，所以每个点存两份坐标 |
| NFC | `NfcAdapter` + 手拼 `ACTION_NDEF_DISCOVERED` Intent | 无 HCE、无 reader mode |
| 后台保活 | WakeLock + `START_STICKY` + `onTaskRemoved` 重启 | Android 12+ 已放弃自启 |

### 2.4 后端契约（作者私有服务，`SHARE_API_BASE_URL`）

FastAPI 风格（错误体优先 `detail`）。公共头：`X-Client-Variant: fuckschoolrun`、`X-App-Version`；登录态 `Authorization: Bearer <token>`。

| 分组 | 端点 |
|---|---|
| 客户端配置 | `GET api/client-config`（公告、QQ 群、`forceShutdown` 强制停用开关） |
| 共享路线 | `POST/GET api/shared/routes`、`GET api/shared/routes/{id}` |
| 共享 NFC | `POST/GET api/shared/nfc` |
| 共享配置 | `GET/POST api/shared/simulation-configs`、`GET .../{id}`（17 项模拟参数） |
| 账号 | `POST api/auth/login`、`GET api/auth/me`、`POST api/auth/email/register`、`GET/POST api/auth/email/register/status|send-code` |
| FSR 绑定 | `GET api/fsr/binding/status` |
| 地图搜索 | `GET api/map/search?provider=baidu` |
| 教程 | `GET/POST/PUT/DELETE api/tips`、`POST api/tips/import-word`（docx 上传） |
| 更新 | `GET https://gitee.com/api/v5/repos/daoges_x/fuckschoolrun/releases/latest`（硬编码、无 token） |

**结论：后端是它的软肋** —— 全部共享数据、教程、甚至"能不能用"（`forceShutdown`）都捏在作者服务器上；且明文 HTTP 可用、token 明文存 SharedPreferences。

---

## 3. 核心算法（值得借鉴的部分）

`RouteSimulationEngine`（约 17KB）：

- 折线按段推进，每 tick（默认 200ms）走 `speed × tick` 米，支持跨段、跨圈
- 三种"自然化"扰动（都是有意的对抗检测手段）：
  - **速度扰动**：目标偏移 ±2m/s，随机重采样 + 一阶平滑，下限锁 `max(0.5, base×0.35)`
  - **路径抖动**：垂直航向 ±1m 横向偏移，避免轨迹完美贴折线
  - **海拔扰动**：基准 55m ±0.6m，模拟气压计噪声
- 圈数完成判定、改路线后按"已跑里程"重定位进度

`ServiceGo`：前台服务 + WakeLock + GPS/Network 双 TestProvider，每 200ms 注入一次；GPS 点位附 `satellites/signalQuality/hdop` extras 和生成的 NMEA。

### 步频是怎么"假"的（重点）

```java
// RouteSimulationEngine.resolveCadenceSpeedMetersPerSecond()
totalSteps   = 总里程 / 0.8m(固定步长)
totalMinutes = totalSteps / cadence
return 总里程 / (totalMinutes * 60)   // 反推成一个平均速度
```

即：**步频设置只是换算成速度，不产生任何步数**。作者在 issue #16 亲口承认：

> 不支持步频功能，步频功能实际上就是调整速度的功能，即使 root 也没用，本软件不支持 root

---

## 4. 它做不到 / 做不好的事（复刻的靶子）

| # | 问题 | 根因 | 能否在复刻中解决 |
|---|---|---|---|
| 1 | **步数/步频假不了**，只能真摇手机 | `Sensor.TYPE_STEP_COUNTER` 是硬件传感器，普通 App 无写权限 | 仅 root + LSPosed hook / 物理摇 |
| 2 | 定位闪回真实位置、跑一半断掉（issue #18） | 引擎跑在 Activity 的 ViewModel 主线程 Handler 上，界面销毁/进程回收即断；WiFi 定位抢源 | ✅ 引擎下沉到独立进程前台服务 |
| 3 | 必须手动去开发者选项选"模拟位置应用"，重装/重启可能失效 | AppOps 手工授权 | ✅ Shizuku/root 可 `appops set` 自动授权 |
| 4 | 注入的坐标带 `isMock` 标记，易被检测 | TestProvider 固有属性 | ✅ root 直接 hook `LocationManager` 返回 |
| 5 | 单一 GPS 伪造，速度/步频/传感器不闭环 | 无加速度计、计步器数据配合 | 部分（root 注入传感器事件） |
| 6 | 强绑百度地图（Key 绑包名+SHA1，6.7MB jar，仅 arm64） | 商业 SDK | ✅ MapLibre/osmdroid + OSM，自编译零 Key |
| 7 | 后端强制在线（公告、教程、共享、forceShutdown） | 作者私有服务 | ✅ 全本地化，无账号无后端 |
| 8 | 只有 arm64、Android 9+ | 百度 so 限制 | ✅ 纯 Java 可回退 armeabi-v7a |
| 9 | UI 老旧（AppCompat + 手写 View + WebView 编辑器） | 历史包袱 | ✅ Compose |
| 10 | 网络层同步阻塞、手写 JSON、无 DI、无测试 | 技术债 | ✅ 重写 |

---

## 5. 三条复刻路线

### A. 无 root 增强版（Shizuku 辅助）
- Shizuku 拿到 shell uid → `appops set <pkg> android:mock_location allow`，免开发者选项
- 引擎放进**独立进程的前台服务**，Activity 只是遥控器，死不掉
- MapLibre + OSM 替代百度，本地路线库（Room），无账号无后端
- **不能解决步数**，只能靠物理摇/摇步器

### B. root / LSPosed 模块
- hook `SensorManager`/`SystemSensorManager` 注入 `TYPE_STEP_COUNTER`、`TYPE_STEP_DETECTOR`、`TYPE_ACCELEROMETER`
- hook `LocationManager` 直接返回假坐标（无 mock 标记）
- **唯一能真正解决"步频"的路线**，可做速度-步频-步幅一致性闭环
- 代价：需要 root 手机 + LSPosed；只能自己用，无法上架

### C. 双模式（推荐）
主 App 走 A（人人可用），另出一个可选 LSPosed 模块做传感器注入（要彻底就装）。
两者共享同一套"轨迹 + 步频模型"内核，代码复用。

---

## 6. 本机环境现状

| 项 | 状态 |
|---|---|
| JDK | 25（`C:\Program Files\Microsoft\jdk-25.0.4.101-hotspot`）— **AGP 8.13 需 17/21，要另装** |
| Gradle | 未安装（可用 wrapper 自带） |
| Android SDK | **未安装**，无 sdkmanager、无 platforms/build-tools |
| adb | 有（`C:\Program Files\platform-tools\adb.exe`），当前**无设备连接** |

要出 APK 需先补：`cmdline-tools` + `platforms;android-36` + `build-tools;36.1.0` + JDK 21（约 2GB 下载）。
若只做 LSPosed 模块，minSdk 可降到 26，SDK 依赖更少。
