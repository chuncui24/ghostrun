# LSPosed 作用域（Scope）API 接入笔记

> 整理自 lead 已确认的本地源码结论（**只整理，未做任何新调研 / clone / 抓网页**）
> 来源：`_upstream/LSPosed`、`_upstream/libxposed-api`（README 徽章 **API 102**）、`_upstream/libxposed-service`
> 日期：2026-11-21

---

## 0. 一句话结论

**modern 模块通过 `<包名>.XposedService` 这个 ContentProvider 收到框架推来的 binder，再用 `requestScope()` 让用户在通知栏点 Approve / Deny 把目标包写进作用域——但 approve 只写 scope 不 enable 模块，模块没在 LSPosed 管理器里启用就照样不注入。**

---

## 1. 模块要做什么

### 1.1 依赖

| 用途 | 坐标 | 来源 |
|---|---|---|
| 模块侧 API（compileOnly） | `io.github.libxposed:api:102.0.0` | libxposed-api README |
| 框架通信服务 | `io.github.libxposed:service`（版本号**未确认**） | 见 §6 |
| LSPosed 自身锁定 | `libxposed = "100"`，坐标 `io.github.libxposed:api` / `io.github.libxposed:interface` | `_upstream/LSPosed/gradle/libs.versions.toml` |

### 1.2 AndroidManifest：声明 ContentProvider

模块必须声明一个 ContentProvider，**authority = `<包名>.XposedService`**，实现类直接用库自带的 `io.github.libxposed.service.XposedProvider`：

```xml
<provider
    android:name="io.github.libxposed.service.XposedProvider"
    android:authorities="${applicationId}.XposedService"
    android:exported="true" />
```

- `AUTHORITY_SUFFIX = ".XposedService"`（`IXposedService.aidl`）
- 框架端 `sendBinder()` 取 `name + AUTHORITY_SUFFIX` 的 provider，调它的 `call()` 把 binder 推过去（`LSPModuleService.java:81-102`）
- provider 的 `call()` 收到 `IXposedService.SEND_BINDER`（值 `"SendBinder"`）后取出 binder 调 `XposedServiceHelper.onBinderReceived(binder)`（`XposedProvider.java`）——**模块侧不需要、也不能自己调这个方法**

### 1.3 ProGuard（libxposed-api README 原文）

```proguard
-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
```

### 1.4 入口类识别（框架怎么认出这是个模块）

APK 内含以下其一即被识别：

| 类型 | 标记 | 来源 |
|---|---|---|
| modern | `META-INF/xposed/java_init.list` | `ConfigManager.java:786`、`ConfigFileManager.java:388-396` |
| legacy | `assets/xposed_init` | 同上 |

**只有 `!module.file.legacy` 的 modern 模块才会被推 binder**（`LSPModuleService.java:66-74`）——legacy 模块走老的一脉，不走这套作用域 API。

---

## 2. 调用链

```
[框架侧] LSPosed 启动 / 模块安装
  └─ LSPModuleService.sendBinder()                       LSPModuleService.java:81-102
       └─ 找 <包名>.XposedService 的 ContentProvider
            └─ provider.call(SEND_BINDER, binder)
                 └─ XposedServiceHelper.onBinderReceived(binder)   XposedProvider.java
                      └─ 触发 OnServiceListener.onServiceBind(service)

[模块侧] Application.onCreate（尽早、只调一次）
  └─ XposedServiceHelper.registerListener(listener)      XposedServiceHelper.java
       └─ onServiceBind(svc) → 拿到 XposedService

  └─ svc.requestScope(listOf("目标包名"), callback)      XposedService.java
       └─ IXposedService.requestScope(packages, cb) = 11  IXposedService.aidl

[框架侧] LSPModuleService.requestScope()                 LSPModuleService.java:168-176
  ├─ scopeRequestBlocked → 立即回调 denied（曾点过 Never Ask）
  └─ 否则 LSPNotificationManager.requestModuleScope()
       └─ 通知栏 "Scope Request"，按钮 Approve / Deny / Never Ask，超时 1 小时

[用户点 Approve]
  └─ 写 scope（只写 scope！见 §5.1）                     ConfigManager.java:859-874
  └─ 回调模块 onScopeRequestApproved(approved)

[模块收到 approved]
  └─ 可再调 svc.getScope() 确认当前作用域列表
  └─ 下次目标包启动时注入 —— 前提：模块自己已 enable（§5.1）
```

**回调定义（两态，API 102）**：`IXposedScopeCallback.aidl`

- `oneway void onScopeRequestApproved(in List<String> approved) = 1`
- `oneway void onScopeRequestFailed(String message) = 2`

> ⚠️ 是**两态**（approved / failed），不是五态。见 §4 版本差异。

**AIDL 接口一览（API 102）**：`io/github/libxposed/service/IXposedService.aidl`

| 成员 | 值 |
|---|---|
| `API_101` / `API_102` | `101` / `102` |
| `LIB_API` | `= API_102` |
| `AUTHORITY_SUFFIX` | `".XposedService"` |
| `SEND_BINDER` | `"SendBinder"` |
| `getScope()` | `= 10` |
| `requestScope(packages, callback)` | `= 11`（oneway） |
| `removeScope(packages)` | `= 12` |

---

## 3. 可直接抄的代码骨架（Kotlin）

> 包名 `com.ghostrun.app`；GhostRun 是 Kotlin 2.4.21 / minSdk 31 / Compose 项目。
> 每段 ≤ 30 行，只给骨架，不贴源码。

### 3.1 模块入口（继承 XposedModule）

```kotlin
package com.ghostrun.app.xposed

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

class GhostRunModule : XposedModule(ModuleInfo(), apiLevel = 102, frameworkName = "LSPosed") {
    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        // 目标包加载时才做事；作用域由 requestScope 控制
    }
}
```

> ⚠️ `XposedModule` 构造参数的确切签名**未逐字核对**，以 `io.github.libxposed:api:102.0.0` 源码为准（见 §6 未确认项 ②）。

### 3.2 注册监听 + 请求作用域（Application 里调）

```kotlin
package com.ghostrun.app.xposed

import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

object ScopeRequest {
    private var service: XposedService? = null

    /** Application.onCreate 调一次，不要重复 register */
    fun init() {
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(s: XposedService) { service = s }
            override fun onServiceDied(s: XposedService) { service = null }
        })
        // onBinderReceived 由 XposedProvider 调，模块侧禁止自己调
    }

    /** 请求把 target 加入作用域 */
    fun request(target: String, done: (ok: Boolean, msg: String?) -> Unit) {
        val s = service ?: return done(false, "not bound")   // 未激活时拿不到 binder
        s.requestScope(listOf(target), object : XposedService.OnScopeEventListener {
            override fun onScopeRequestApproved(approved: List<String>) =
                done(target in approved, null)
            override fun onScopeRequestFailed(message: String) = done(false, message)
        })
    }
}
```

### 3.3 查作用域 / 框架信息

```kotlin
fun dumpFramework(s: XposedService): String = buildString {
    appendLine("api=" + s.apiVersion)              // 探测框架支持的 API 级别
    appendLine("fw=" + s.frameworkName + " " + s.frameworkVersion + " (" + s.frameworkVersionCode + ")")
    appendLine("props=" + s.frameworkProperties)
    appendLine("scope=" + s.scope)                 // 当前作用域，等价 getScope()
}
```

### 3.4 AndroidManifest 片段

```xml
<provider
    android:name="io.github.libxposed.service.XposedProvider"
    android:authorities="${applicationId}.XposedService"
    android:exported="true" />
```

### 3.5 判断「框架到底激活没激活」

```kotlin
// ✗ 错误：/data/adb/lspd 对普通 App 不可读（ConfigFileManager.java:81-88）
//          不能拿它做激活判断
// ✓ 正确：XposedBridge.getXposedVersion()（core/.../XposedBridge.java:135）
val active = runCatching { XposedBridge.getXposedVersion() > 0 }.getOrDefault(false)
```

未激活时：拿不到 binder，`registerListener` **不会回调** `onServiceBind`（`XposedServiceHelper.java`）。

---

## 4. 版本差异警告（100 世代 5 态 vs 102 世代 2 态）

### 4.0 ⚠️ libxposed 的维护方已查明（2026-11-21 补）

> **结论**：libxposed 是 **GitHub 独立 org `libxposed`**（Apache-2.0，Maven `io.github.libxposed`），
> **LSPosed 是它的下游实现方**——LSPosed 的 `core/build.gradle.kts:59` 直接 `api(libs.libxposed.api)`，
> `LSPosedContext implements XposedInterface`，daemon `extends IXposedService.Stub`，
> 且 **LSPosed 的 CI 现场 checkout libxposed/api 和 libxposed/service 再 publishToMavenLocal**。
>
> **不是**「闭源后其他 fork 提出」——本地无任何证据支持，反向证据充分。
>
> 完整证据见 → `docs/layout/research-libxposed-origin.md`
>
> **落地结论**：可以用於生产，但**版本要锁死**（`io.github.libxposed:api:102.0.0`）。
> 措辞上仍写「libxposed 提供的 API」，不写「LSPosed 官方 API」——libxposed 是平级独立 org。

### 4.1 100 世代 5 态 vs 102 世代 2 态

| | libxposed **100** 世代 | libxposed **102** 世代 |
|---|---|---|
| AIDL 回调名 | `onScopeRequestPrompted` / `onScopeRequestDenied`（共 **5 态**） | `onScopeRequestApproved` / `onScopeRequestFailed`（**2 态**） |
| 本 checkout 里谁是 | **`_upstream/LSPosed` 的 `LSPModuleService.java:168-176`** | **`_upstream/libxposed-service` 的 AIDL** |

**证据（名字对不上）**：

- `_upstream/libxposed-service/interface/src/main/aidl/io/github/libxposed/service/IXposedScopeCallback.aidl` 定义的是 `onScopeRequestApproved` / `onScopeRequestFailed`（两态）。
- `_upstream/LSPosed/daemon/src/main/java/org/lsposed/lspd/service/LSPModuleService.java:168-176` 实际调的是 `callback.onScopeRequestDenied(...)` / `callback.onScopeRequestPrompted(...)`。

**结论**：`_upstream/LSPosed` 这份 checkout 是 libxposed **100** 世代（5 态 callback），而 `_upstream/libxposed-service` 的 AIDL 是 **102** 世代（2 态）。**两者不是同一代，抄代码前必须先对齐目标版本**——直接拿 102 的 `XposedServiceHelper` 去接 100 的 LSPosed，回调方法名对不上。

**用户确认方式（100 世代 LSPosed 实现）**：

- 通知栏通知，标题 `Scope Request`
- 三个按钮：**Approve / Deny / Never Ask**
- 超时 **1 小时**
- **Never Ask** 会持久写 `scope_request_blocked`，之后 `requestScope()` 直接回调 denied，不再弹通知

---

## 5. 关键坑

### 5.1 ⭐ 最重要：approve 只写 scope，不 enable 模块

- **approve 只写 scope**（`ConfigManager.java:859-874`）
- 但 scope / module 两份缓存**都要求 `enabled = 1`**（`ConfigManager.java:642-643`、`537-538`）

👉 **模块没在 LSPosed 管理器里 enable 时，即使用户点了 Approve，也照样不会注入。**

排查顺序：先确认模块在 LSPosed 管理器里已勾选启用 → 再看作用域里有没有目标包 → 最后才怀疑回调链路。

### 5.2 其他坑

| 坑 | 说明 | 来源 |
|---|---|---|
| `registerListener` 只能调一次 | 重复调用会覆盖 / 重复回调 | `XposedServiceHelper.java` |
| `onBinderReceived` 别自己调 | 由 `XposedProvider.call()` 触发 | `XposedProvider.java` |
| legacy 模块收不到 binder | 只有 `!module.file.legacy` 才推 | `LSPModuleService.java:66-74` |
| 未激活时静默无回调 | 拿不到 binder，`onServiceBind` 不触发 | `XposedServiceHelper.java` |
| `/data/adb/lspd` 不能做激活判断 | 普通 App 无权限读 | `ConfigFileManager.java:81-88` |
| ProGuard 别忘了 `adaptresourcefilecontents` | 不然 `java_init.list` 里的类名被混淆后模块认不出 | libxposed-api README |
| `getApiVersion()` | 可探测框架支持的 API 级别，做能力降级 | `XposedService.java` |

---

## 6. 未确认项

1. **`IXposedService.API` 常量的确切值** —— AIDL 里叫 `LIB_API = API_102 = 102`，框架端返回的是 `getApiVersion()`；两者是否等价、模块侧该读哪个常量，**未逐字核对**。
2. **`XposedModule` 构造函数确切签名** —— §3.1 骨架按惯例写的，`io.github.libxposed:api:102.0.0` 的真实签名**未核对**。
3. **93 / 94 与 100 / 101 / 102 的逐版差异** —— 只确认了 100（5 态）vs 102（2 态）这一条，中间各版改了什么**未确认**。
4. **Maven Central 上 `io.github.libxposed:service` 的确切版本号** —— **未确认**。
5. **LSPosed 100 世代的完整 5 态回调名单** —— 只确认了 `onScopeRequestPrompted` / `onScopeRequestDenied` 两个名字，另外 3 个**未列全**。
6. **`OnScopeEventListener` 在 100 世代库里的实际形态** —— §3.2 按 102 的 `default` 方法写的，100 世代可能签名不同。

---

## 附：来源索引

| 主题 | 文件 |
|---|---|
| AIDL（API 102） | `_upstream/libxposed-service/interface/src/main/aidl/io/github/libxposed/service/IXposedService.aidl`、`IXposedScopeCallback.aidl` |
| 模块侧封装 | `_upstream/libxposed-service/service/src/main/java/io/github/libxposed/service/XposedServiceHelper.java`、`XposedService.java`、`XposedProvider.java` |
| LSPosed 实现 | `_upstream/LSPosed/daemon/src/main/java/org/lsposed/lspd/service/LSPModuleService.java` |
| enable / scope 缓存 | `_upstream/LSPosed/.../ConfigManager.java:537-538, 642-643, 786, 859-874` |
| 模块标记识别 | `_upstream/LSPosed/.../ConfigFileManager.java:81-88, 388-396` |
| 依赖锁定 | `_upstream/LSPosed/gradle/libs.versions.toml` |
| 激活判断 | `_upstream/LSPosed/core/.../XposedBridge.java:135` |
