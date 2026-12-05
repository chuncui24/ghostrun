# libxposed 出身考古（结论）

> 调研者：sub-agent `research-libxposed-origin`
> 方法：**只用本地三个仓库**，禁止 clone / 抓网页。
> 日期：2026-11-21

---

## 一句话答案

**libxposed 是独立的开源组织（GitHub `libxposed` org），Apache-2.0，Maven 坐标 `io.github.libxposed`；LSPosed 是它的「消费者/实现方」——LSPosed 的框架核心 `implements XposedInterface`、daemon `extends IXposedService.Stub`。**

本地**没有证据**支持「闭源之后其他 fork 提出」；反过来，「LSPosed 官方 API」这个说法本地也**无法直接证实**（libxposed 是平级独立 org）。

---

## 证据

### 1. 协议与署名

| 项 | 结论 | 来源 |
|---|---|---|
| libxposed-api | Apache-2.0 | `_upstream/libxposed-api/LICENSE:1-3` |
| libxposed-service | Apache-2.0 | `_upstream/libxposed-service/LICENSE:1-3` |
| LSPosed | **GPL-3** | `_upstream/LSPosed/LICENSE:1` |
| 版权人 | LICENSE 里是**未填写的模板** `Copyright [yyyy] [name]`，无具体人名 | 同上 |
| POM developer | `name = "libxposed"`，`url = "https://libxposed.github.io"` | `api/build.gradle.kts:95-100` |

### 2. 依赖方向：LSPosed → libxposed

| 证据 | 来源 |
|---|---|
| `libxposed = "100"` | `_upstream/LSPosed/gradle/libs.versions.toml:6` |
| `api(libs.libxposed.api)` | `_upstream/LSPosed/core/build.gradle.kts:59` |
| `implementation(libs.libxposed.interface)` | `_upstream/LSPosed/daemon/build.gradle.kts:117` |
| `class LSPosedContext implements XposedInterface` | `_upstream/LSPosed/core/.../LSPosedContext.java:46` |
| `class LSPModuleService extends IXposedService.Stub` | `_upstream/LSPosed/daemon/.../LSPModuleService.java:50` |
| **CI 现场 checkout libxposed 并 publishToMavenLocal** | `_upstream/LSPosed/.github/workflows/core.yml:43-53, 75` |

> **CI 这条是铁证**：LSPosed 构建时直接去 `libxposed/api` 和 `libxposed/service` 拉源码，`./gradlew publishToMavenLocal` 后再构建自己。说明 libxposed 是上游，LSPosed 是下游。

### 3. 两边 README 的关系

| 项 | 结论 | 来源 |
|---|---|---|
| libxposed-api 自我介绍 | 「Modern Xposed Module API — a type-safe, redesigned replacement for the legacy XposedBridge API」 | `_upstream/libxposed-api/README.md:8` |
| **唯一提到 LSPosed 的地方** | 文档链接指向 `github.com/LSPosed/LSPosed/wiki/Develop-Xposed-Modules-Using-Modern-Xposed-API` | `_upstream/libxposed-api/README.md:42` |
| Related Projects | 只列 `libxposed/helper`、`libxposed/service`、`libxposed/example` | `README.md:45-49` |
| 有没有提到其他 fork | **全库 grep `LSPatch\|EdXposed\|TaiChi\|YAHFA` → 0 命中** | — |
| 源码里有没有 `LSPosed` 字样 | **0 命中** | — |

### 4. git 历史（shallow clone 限制）

| 仓库 | HEAD 作者 | 时间 | commit |
|---|---|---|---|
| libxposed-api | `Nullptr <noreply@nullptr.icu>` | 2026-08-27 | `Revert "Specify requirement for at least one Java entry (#65)"` |
| libxposed-service | `Nullptr <noreply@nullptr.icu>` | 2026-10-24 | `Bump to 102.0.1` |
| LSPosed | `vvb2060 <vvb2060@gmail.com>` | **2024-01-07** | `set mount ns propagation to slave` |

> ⚠️ **三个仓库全是 shallow clone（只有 1 个 commit）**，看不到初始作者和历史。
> 但能看出：两个 libxposed 仓库最近提交是**同一个人**（`Nullptr`），同一签名风格。

---

## 综合判断

| 问题 | 结论 |
|---|---|
| **谁维护 libxposed** | GitHub 独立 org `libxposed`，POM 署名 `libxposed`，最近提交者 `Nullptr` |
| **和 LSPosed 关系** | **LSPosed 依赖并实现 libxposed**。libxposed 是平级独立 org，不是 LSPosed 子项目，也不是取代 LSPosed |
| **「闭源」对不对** | **本地查不到闭源证据，且相反**：LSPosed 本地 checkout 是完整 GPL-3 开源源码 |
| **「现代 API 是闭源后其他 fork 提出」** | **本地无证据支持**。反向证据：libxposed 的文档托管在 LSPosed wiki 上，LSPosed CI 直接 checkout libxposed 构建 |

### 对「闭源」的补充说明

LSPosed 本地 checkout 是 **2024-01-07** 的 commit，**之后是否 archive / 停更 / 转私有，本地查不到**（需要联网看 GitHub 当前状态）。
所以准确的说法是：**「LSPosed 2024 年初之后在 GitHub 上公开仓库里没有新 commit」**，而不是「闭源」。

---

## 对我们的结论：可以用

| 项 | 判断 |
|---|---|
| 能不能依赖 libxposed | **能**。Apache-2.0，独立 org，LSPosed 自己在用 |
| 要不要担心它突然消失 | **不用**。LSPosed 的 CI 依赖它，两者同生共死 |
| 措辞上怎么写 | 写「libxposed 提供的 API」，不写「LSPosed 官方 API」 |

---

## 查不到的 5 项（需要联网或完整 git 历史）

| # | 问题 | 缺什么 |
|---|---|---|
| 1 | libxposed 最初发起人是不是 LSPosed 原班人马 | 完整 git 历史 + org 成员列表 |
| 2 | LSPosed 2024-01-07 之后是否 archive / 停更 | GitHub 当前状态 + 最新 release |
| 3 | wiki 页面 `Develop-Xposed-Modules-Using-Modern-Xposed-API` 内容 | 本地无副本 |
| 4 | 100 → 102 API 演进史（是否 breaking） | 两个 libxposed 仓库都没 CHANGELOG |
| 5 | 「modern Xposed API」最早谁提出 | 需要更早的 commit/讨论 |

---

## 建议

1. **可以用**，没有证据表明它是野鸡库。
2. 但**版本要锁死**（`102.0.1`），因为它还在演进（api 到 102.0.0，service 到 102.0.1）。
3. 如果你还想确认「是不是原班人马」，**联网看 GitHub org 成员**最快——但那需要你授权我抓网页（之前你说不要再抓）。
