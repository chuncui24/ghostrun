---
title: GhostRun 交接提示词 - 第二轮（Test Provider）
type: handoff
project: GhostRun
tags: [ghostrun, handoff, prompt, android, mock-location, test-provider]
created: 2026-11-21
status: active
round: 2
---

# GhostRun 交接提示词（第二轮：Test Provider 注册）

> 历史快照：文中路径为当时的工作环境；本仓库现可克隆到任意路径，命令里的 `<仓库根目录>` 请换成你自己的克隆位置。

> 用法：整段复制，粘贴到 app 侧新对话的第一条消息。
> 第一轮交接（项目背景、架构、core/editor 完成内容）见 [[HANDOFF-prompt]]。
> 完整存档见 [[HANDOFF-notes]]（已含第 13 章 Gradle 锁文件故障记录）。

---

## 本轮做了什么（一句话）

把 `MockLocationService` 的模拟位置注入从「直接调 `setTestProviderLocation`」改成**标准的 Provider 注册流程**，并新增 `TestProviderManager` 类管理生命周期。

## 背景：为什么必须改

原 `MockLocationService.injectLocation()` 只调了：

```kotlin
locationManager.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc)
```

**没有先 `addTestProvider()` 注册**。真机上第一次注入会抛：

```
java.lang.IllegalArgumentException: Provider gps doesn't exist
```

`LocationManager.setTestProviderLocation()` 要求 Provider **先被注册**，否则直接崩。这是原工具的隐藏 bug，编译能过、模拟器上可能也能过（有些模拟器自动注册），但真机必崩。

## 已完成内容

### 1. 新增 `TestProviderManager`

**文件**：`app/src/main/kotlin/com/ghostrun/app/location/TestProviderManager.kt`（7665 字节）

**公开 API**：

```kotlin
class TestProviderManager(private val locationManager: LocationManager) {
    val isGpsReady: Boolean                    // GPS provider 是否注册成功
    fun register(): Boolean                    // 注册 GPS + Network，返回是否至少 GPS 成功
    fun unregister()                           // 注销（服务销毁时必须调）
    fun hasMockPermission(): Boolean           // 模拟位置权限是否授予
    fun buildLocation(...): Location           // 统一构造注入用的 Location
    fun inject(provider: String, loc: Location): Boolean  // 注入一帧
}
```

**标准流程**（Android 官方推荐）：

```kotlin
// 1. 注册（幂等，先 remove 再 add）
locationManager.addTestProvider(name, ...)
// 2. 启用
locationManager.setTestProviderEnabled(name, true)
// 3. 注入（循环）
locationManager.setTestProviderLocation(name, loc)
// 4. 注销（服务销毁时）
locationManager.setTestProviderEnabled(name, false)
locationManager.removeTestProvider(name)
```

**关键设计**：

| 点 | 说明 |
|---|---|
| **先 remove 再 add** | 上次崩溃残留的注册会让 `addTestProvider` 抛异常 |
| **GPS 和 Network 分开注册** | 有些设备不支持 network 模拟，一个失败不影响另一个 |
| **`onDestroy` 注销** | 否则 Provider 残留，下次启动 `addTestProvider` 因已存在而失败 |
| **`buildLocation()` 统一构造** | 坐标、GNSS extras（`satellites`/`hdop`/`signalQuality`）都从 `SimFrame` 取，保证同源 |
| **`mock: true` extras** | 部分 App 读这个判断是不是模拟位置（透明化比伪装安全） |

### 2. 改造 `MockLocationService`

**文件**：`app/src/main/kotlin/com/ghostrun/app/service/MockLocationService.kt`

改动点（4 处）：

| 位置 | 改动 |
|---|---|
| L45 | 新增字段 `private var providerManager: TestProviderManager? = null` |
| L60-61 | `onCreate` 里创建并 `register()`，失败打 error 日志 |
| L175 | `injectLocation()` 改用 `pm.buildLocation()` + `pm.inject()`，失败停止模拟 |
| L126-129 | `onDestroy` 里 `unregister()` 并置 null |

`injectLocation()` 现在的逻辑：

```kotlin
private fun injectLocation(frame: SimFrame) {
    val pm = providerManager ?: return
    if (!pm.isGpsReady) {
        Log.w(TAG, "test provider not registered, skip injection")
        return
    }
    val loc = pm.buildLocation(
        provider = LocationManager.GPS_PROVIDER,
        lat = frame.point.lat, lng = frame.point.lng, alt = frame.point.alt,
        bearing = frame.bearingDeg.toFloat(), speed = frame.speedMps.toFloat(),
        accuracy = frame.gnss.accuracyMeters.toFloat(),
        satellites = frame.gnss.satellites,
        hdop = frame.gnss.hdop.toFloat(),
        signalQuality = frame.gnss.signalQuality,
    )
    val ok = pm.inject(LocationManager.GPS_PROVIDER, loc)
    if (!ok) {
        // 注入失败通常是权限被撤销（开发者选项里改了模拟位置应用）
        Log.e(TAG, "injection failed, stopping simulation")
        running = false
    }
}
```

### 3. `minSdk` 26 → 31

**文件**：`gradle/libs.versions.toml`

```toml
# minSdk 31（Android 12）：TestProvider 的 Criteria 重载在 API 31 废弃，
# Lint 会用 ProviderProperties 常量集检查，旧写法报 WrongConstant。
# 自用工具，Android 12 以下市场份额可忽略。
minSdk = "31"
```

**原因**：`LocationManager.addTestProvider` 的 `Criteria` 重载在 API 31 废弃，Lint 用 `ProviderProperties` 常量集检查旧写法会报 `WrongConstant`。`minSdk` 提到 31 后删掉 legacy 分支，只保留 `ProviderProperties` 这一套。

## 验证状态

```
.\build.cmd check
→ BUILD SUCCESSFUL in 39s
→ core: 143 tests OK
→ editor: 9 tests OK
→ Lint: 0 errors
```

**注意**：`app` 模块**仍然 0 个测试**，`TestProviderManager` 没有单元测试（它依赖 Android 框架，要真机/Robolectric 才能测）。

## 待办（下一轮继续）

### 主要：三块 UI

1. **路线绘制界面** — 在 Compose 里画轨迹、加点、移点（参考 `editor/frontend/app.js` 的交互逻辑，但要用 Compose Canvas 或地图 SDK 重写）
2. **模拟启动界面** — 选路线、设速度/步频/圈数、启动/停止 `MockLocationService`
3. **设置页** — 最大速度、步频、GNSS 参数（卫星数/HDOP/更新间隔）、模拟位置权限引导

### 其他

4. **`app` 模块测试** — 目前 0 个，`TrackJsonCodec` 的 Android 端适配、`MockLocationService` 的状态恢复逻辑都值得测
5. **真机验证** — `TestProviderManager` 的注册/注销流程需要真机跑一遍（模拟器可能自动注册，测不出问题）
6. **Tauri 壳** — Rust 已装好（1.100.0），是否做还没定

## 关键约束（不要违反）

1. **坐标系**：注入用 **WGS-84**，显示用 **GCJ-02**，转换在 `core/geo/CoordTransform.kt`
2. **步频是第一性变量**：`v = cadence/60 × stride`，速度由步频推导
3. **没有有效路线时拒绝注入**，不注入默认坐标（原工具跳到济南的 bug）
4. **状态要落盘**：`START_STICKY` 重启后从 SharedPreferences 恢复进度
5. **Provider 必须注销**：`onDestroy` 里调 `unregister()`

## 构建命令

```powershell
cd <仓库根目录>
.\build.cmd check              # 编译 + 全部测试
.\build.cmd :app:compileDebugKotlin  # 只编译 app
.\build.cmd assembleDebug      # 打 APK
```

**不要直接用 `gradlew.bat`**（JDK 25 问题，见 [[HANDOFF-notes]] 第 10 章）。

**如果构建报 Gradle 锁文件「拒绝访问」**：

```powershell
Get-Process java -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Sleep -Seconds 2
.\build.cmd check
```

根因是僵尸 Gradle daemon 占着分发目录，详见 [[HANDOFF-notes]] 第 13 章。

## 本轮踩的坑（避免重复）

1. **`Criteria.POWER_HIGH` 在 API 31+ 废弃**，Lint 报 `WrongConstant` —— 解法是 `minSdk` 提到 31，删 legacy 分支
2. **Lint 的 `WrongConstant` 检查无法追踪 Kotlin 条件表达式** —— 即使提取成 `val power = if (isGps) A else B` 也报错，必须拆成独立方法用字面量
3. **`Build.VERSION.SDK_INT` 检查在 `minSdk=31` 后是死代码** —— 直接删掉判断，只保留新分支
