# 发版说明（Android / Windows）

GhostRun 是单仓库、单 Gradle 多模块工程：

| 模块 | 端 | 构建产物 | 发布 tag |
|---|---|---|---|
| `app` | Android | `app-arm64-v8a-release.apk` | `android-v*` |
| `editor` | Windows 桌面编辑器 | `GhostRunEditor.exe`（jpackage app-image） | `windows-v*` |
| `core` | 两端共用 | 无独立产物 | — |

不拆成两个仓库的原因：`editor` 直接依赖 `:core`（路线、坐标系、TrackLibrary 都在这里）。拆仓库要么复制一份 core 造成漂移，要么上 composite build / 私有 Maven，维护成本比收益高。**隔离放在 CI 和发布通道上，而不是目录上。**

## 一、CI 怎么分开

| Workflow | 触发路径 | 跑什么 |
|---|---|---|
| `android-build.yml` | `app/**`、`keystore/**`、Android 相关 Gradle 配置 | `:core:manualTest` + `:app:assembleRelease` |
| `desktop-build.yml` | `editor/**`、Windows 相关 Gradle 配置 | `:core:manualTest` + `:editor:manualTest` + `:editor:packageEditor` |
| 两者都触发 | `core/**`、`gradle/**`、根 `build.gradle.kts` / `settings.gradle.kts` / `gradle.properties` | 因为两端共用这些 |

只改 Android 不会跑 Windows 打包，只改 Windows 不会跑 APK；改 `core` 时两端都跑，这是正确的——共享代码本来就会同时影响两端。

> 如果仓库以后开了 required status checks：路径过滤会把没跑的那个 check 留在 “Expected”，PR 会卡住。个人项目建议别设 required；要设就加一个永远成功的 gate job 作为唯一 required check。

## 二、发版前的一次性配置

1. 仓库 Settings → Actions → General：确认 Actions 允许运行；Workflow permissions 选 **Read and write**（`auto-release` 要推 tag、dispatch release workflow，release workflow 要建 Release）。
2. Secrets 里配好三个高德 Key：`AMAP_KEY`、`AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE`。不配也能构建，只是地图不可用。
3. Android 签名：私有阶段 `keystore/ghostrun.jks` 与口令文件随仓库带，CI 零配置即可签名。**转公开前必须按 [OPEN-SOURCE-CHECKLIST](./OPEN-SOURCE-CHECKLIST.md) 删除并换 key**，否则任何人都能签你的包。
4. Windows 打包用 JDK 21 自带的 jpackage，不需要 WiX（默认只出 app-image）。

## 三、发版：PR 合入 main 自动出货

默认不需要手动打 tag。PR 合入 main（即 push main）后，`auto-release.yml` 会：

1. 用 `github.event.before..after` 算出这次合入改了哪些文件；
2. 按路径决定发哪一端；
3. 取该端**最新的正式 tag**，patch 号 +1；
4. 创建并推送新 tag；
5. 显式 dispatch 现有的 `android-release.yml` / `windows-release.yml`；
6. release workflow 构建、验签、生成 `SHA256SUMS.txt`、创建 GitHub Release。

哪端会发版：

| 改动路径 | 发版端 |
|---|---|
| `app/**`、`keystore/**` | Android |
| `editor/**` | Windows |
| `core/**`、`gradle/**`、`gradlew`、`settings.gradle.kts`、根 `build.gradle.kts`、`gradle.properties` | 两端都发 |
| `docs/**`、`.github/**`、`scripts/**`、README 等 | 不发 |

纯文档、纯 CI 的 PR 不会产生 Release；改 `core` 会同时影响两端，所以两端都会发。连续合并多个 PR 时 `auto-release` 排队执行，后一个 run 能读到前一个刚推的 tag，不会撞版本。

版本示例：

- Android 上一个正式 tag 是 `android-v0.6.1` → 这次自动发 `android-v0.6.2`
- Windows 上一个正式 tag 是 `windows-v1.0.1` → 这次自动发 `windows-v1.0.2`

### 手动补发 / 热修

自动发版失败、需要重发、或者要跳过排队立刻发某个版本时，仍然用脚本：

```powershell
.\scripts\release.ps1 android 0.6.3
.\scripts\release.ps1 windows 1.0.3
```

脚本等价于：

```powershell
git switch main
git pull
git tag -a android-v0.6.3 -m "GhostRun Android 0.6.3"
git push origin android-v0.6.3
```

手动 tag 推上去后，`android-release.yml` / `windows-release.yml` 会由 tag push 事件直接触发，和自动发版走同一套构建逻辑。

发版不需要改 `app/build.gradle.kts` 或 `editor/build.gradle.kts` 的版本号：workflow 会把 tag 解析成 `-Pghostrun.versionName` / `-Pghostrun.versionCode` / `-Pghostrun.editor.version` 注入。本机构建仍用文件里的默认值，tag 才是发版版本的唯一来源。

### tag 规则

| 端 | tag 例子 | versionName | versionCode |
|---|---|---|---|
| Android | `android-v0.6.1` | `0.6.1` | `0*10000 + 6*100 + 1 = 601` |
| Android 预发布 | `android-v0.6.1-beta.1` | `0.6.1-beta.1` | `601`（只取横线前的数字） |
| Windows | `windows-v1.0.1` | `1.0.1`（jpackage） | — |
| Windows 预发布 | `windows-v1.0.1-beta.1` | jpackage 用 `1.0.1`，Release 标记 prerelease | — |

`versionCode` 必须单调递增才能覆盖安装。`0.6.0` 的旧包是 6，新方案 `0.6.1` 是 601，升级方向没问题；之后不要回退到小号。

### 发布产物命名

- Android：`GhostRun-0.6.1-arm64-v8a.apk`
- Windows：`GhostRunEditor-1.0.1-win-x64.zip`（解压得到 `GhostRunEditor.exe` 和裁剪 JRE）
- 两端都带 `SHA256SUMS.txt`

Windows 默认只出绿色版 app-image。要 exe/msi 安装包，本机跑：

```powershell
build.cmd :editor:packageEditor -Pghostrun.jpackage.type=exe -Pghostrun.jpackage.wix="C:\Program Files (x86)\WiX Toolset v3.14\bin"
```

## 四、验证与回滚

- 构建产物先看 Actions run 的 artifact；Release 页再核对资产名、大小、SHA256。
- Android 装机前用 `apksigner verify --print-certs` 确认签名是高德 Key 绑定的那个 SHA1。
- 发错了：删掉 GitHub Release 和远端 tag，重新打 tag 再推。已经发出去的包收不回来，正式版尽量先用 `-beta.1` 预发布验证。

```powershell
git push origin :android-v0.6.1     # 删远端 tag
git tag -d android-v0.6.1           # 删本地 tag
```

## 五、一个必须知道的坑

单仓库双端时，GitHub 的 `GET /repos/{owner}/{repo}/releases/latest` 返回的是**最近发布的那个 Release**，可能是另一端的。任何 App 内更新检查都不要用它，改成拉 `/releases?per_page=20`，按 `tag_name` 前缀筛：

- Android 只看 `android-v*`
- Windows 只看 `windows-v*`

再按 `prerelease` 字段决定要不要提示预发布版本。

## 六、本地构建不变

- Android：`build.cmd release-v8a`
- Windows：`build.cmd :editor:packageEditor`
- 全量检查：`build.cmd`

CI 与本地走同一套 Gradle 任务，区别只是 CI 用 `-P` 注入 tag 版本、用 `-Dorg.gradle.java.home` 覆盖 `gradle.properties` 里钉死的本机 JDK 路径。
