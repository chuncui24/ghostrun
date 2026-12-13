# 发版说明（Android + Windows 同一个 Release）

GhostRun 是单仓库、单 Gradle 多模块工程，但发版只走**一条版本线**：一个 `vX.Y.Z` tag → 一个 GitHub Release，里面同时有 Android APK 和 Windows x64 / ARM64 编辑器（Linux 桌面编辑器改由用户本地构建，不进 Release）。

| 模块 | 端 | 构建产物 | 进哪个 Release |
|---|---|---|---|
| `app` | Android | `GhostRun-X.Y.Z-arm64-v8a.apk` | `vX.Y.Z` |
| `editor` | Windows x64 桌面编辑器 | `GhostRunEditor-X.Y.Z-win-x64.zip`（解压即用） | 同一个 `vX.Y.Z` |
| `editor` | Windows ARM64 桌面编辑器 | `GhostRunEditor-X.Y.Z-win-arm64.zip`（解压即用） | 同一个 `vX.Y.Z` |
| `core` | 各端共用 | 无独立产物 | — |

不拆成两个仓库的原因：`editor` 直接依赖 `:core`（路线、坐标系、TrackLibrary 都在这里）。拆仓库要么复制一份 core 造成漂移，要么上 composite build / 私有 Maven，维护成本比收益高。**隔离放在 CI 编译任务上，发布通道合并成一条。**

Windows 编辑器不再单独发版：版本号从统一线起跟随项目版本（此前 `windows-v1.0.x` 是独立线，历史 Release 与 tag 保留不迁移）。Linux 桌面编辑器不再进 Release（也无需 tag），需要请在 Linux 上本地 `make editor-linux` 构建。旧 tag `android-v0.6.x` / `windows-v1.0.x` 也不重命名，只作为历史记录。

## 一、CI 怎么分开

| Workflow | 触发路径 | 跑什么 |
|---|---|---|
| `build-all.yml` | 手动 `Run workflow`（一键三端） | 并行调用下面两个 workflow；产物保留 1 天，仅用于验证 |
| `android-build.yml` | **仅手动 / `build-all` 调用**（PR/push 自动触发已暂停，原路径规则见 git 历史） | `:core:manualTest` + `:app:assembleRelease` |
| `desktop-build.yml` | **仅手动 / `build-all` 调用**（同上） | `:core:manualTest` + `:editor:manualTest` + `:editor:packageEditor`（Windows x64 / ARM64，ARM64 加 `-Pghostrun.editorOnly=true`） |
| 原路径过滤（暂停中） | `core/**`、`gradle/**`、根 `build.gradle.kts` / `settings.gradle.kts` / `gradle.properties` | 恢复自动触发后各端都跑，因为共用这些 |

**自动触发恢复后**：只改 Android 不会跑桌面端打包，只改桌面端不会跑 APK；改 `core` 时各端都跑——共享代码本来就会同时影响各端。目前自动触发暂停（计划 2027-01 恢复），两者都只由手动 / `build-all` 调用。

想一次性拿齐 APK + Windows 桌面（x64 / ARM64），不用分别点两个 workflow：Actions → `Build All (三端)` → `Run workflow`，选分支后只点一次；`android` 与 `desktop` 两个 job 并行，`desktop` 里再并行 Windows x64 / Windows ARM64 两个 job；同一次 run 的 Artifacts 里同时有 APK、Windows x64 zip、Windows ARM64 zip。Linux 桌面包本地 `make editor-linux` 构建，不进 CI（省配额）。它只在手动触发时运行；目前 PR 不触发任何编译 workflow（自动触发暂停），自然不会额外烧 CI 额度，也不存在 PR artifact 上传。

> 目前 PR 不触发编译，开 required status checks 会让 PR 永远 pending；个人项目建议别设。若将来恢复自动触发并要设 required：路径过滤会把没跑的那个 check 留在 “Expected”，需加一个永远成功的 gate job 作为唯一 required check。

## 二、发版前的一次性配置

1. 仓库 Settings → Actions → General：确认 Actions 允许运行；Workflow permissions 选 **Read and write**（`auto-release` 要推 tag、dispatch release workflow；`release` 要建 Release，并把 README 版本号回写推到 `main`）。
2. Secrets 里配好两个高德 Web Key：`AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE`。`AMAP_KEY` 为历史遗留（原生 SDK 已移除，代码不读），留空即可。不配也能构建，只是地图不可用。
3. Android 签名（2026-12-10 起 keystore 不再入库）：正式签名由 4 个 Secret 提供，仅 `release.yml`（tag 发版）使用：
   - `KEYSTORE_B64`：`base64 -w0 keystore/ghostrun.jks` 的结果
   - `KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`
   - `release.yml` 的每个构建 job 会**强制**还原 keystore；缺 `KEYSTORE_B64` 直接 fail，避免出 unsigned 正式包。
   - **PR / main push 的 CI 不带 Secret → 产出 unsigned 包**（只验编译，不上传 artifact，不占配额）。
   - fork 天然拿不到这些 Secret，其 CI 同样产出 unsigned——属预期行为，贡献者本地用自己的 key 签名。
   - 换 key / 密钥轮换见 [OPEN-SOURCE-CHECKLIST](./OPEN-SOURCE-CHECKLIST.md)。
4. 桌面端打包用 JDK 21 自带的 jpackage，不需要 WiX（默认只出 app-image）；Windows ARM64 包必须在 `windows-11-arm` + ARM64 JDK 上打（jpackage 不能跨平台，也不能用 x64 JDK 代替）。Linux 包需在 Linux 上本地打（`make editor-linux`），CI 不再出。
5. 如果给 `main` 开了分支保护（要求 PR / 禁止直接 push），要给 GitHub Actions 留 bypass，否则 `release.yml` 的 README 版本回写会推送失败；其余发版步骤不受影响。个人项目默认不开保护。

## 三、发版：一个 tag、一个 Release

发版是手动的：Actions → `Auto Release` → `Run workflow`，选版本位（`patch` / `minor` / `major`）。`auto-release.yml` 会：

1. 取最新的 `v*` 正式 tag 作为基线；还没有 `v*` 时以最新 `android-v*` 为迁移基线；
2. 按选择的版本位算出下一个 `X.Y.Z`；
3. 创建并推送 `vX.Y.Z` tag；
4. 显式 dispatch `release.yml`；
5. `release.yml` 的 android / windows / windows-arm64 三个 job 分别构建，publish job 生成 **Android / 桌面端分开的更新日志**，合成**一个** GitHub Release（APK + 编辑器 x64/ARM64 zip + `SHA256SUMS.txt`）；README 顶部是动态版本徽章，会自动跟随最新 Release，无需回写。

版本位由人决定，不再按改动路径自动判断；纯文档、纯 CI 的 PR 不会产生 Release。连续手动触发时 `auto-release` 排队执行，后一个 run 能读到前一个刚推的 tag，不会撞版本。

### 更新日志怎么分端

Release 正文由 `scripts/release-notes.py` 生成，固定两段：

- **Android 更新日志**：`base..tag` 里改到 `app/`、`core/`、`gradle/`、根构建文件的非 merge 提交；
- **桌面端更新日志（Windows）**：改到 `editor/`、`core/`、`gradle/`、根构建文件的提交。

`core/` 与根 Gradle 配置各端共用，改了都会列；`docs/`、`.github/`、`scripts/` 以及 `ci / docs / test / style` 类型的提交（只影响开发流程）不进日志。

基线怎么取：

- 已经有统一 `v*` tag：各端都从上一个统一 tag 算起（如 `v0.6.5...v0.6.6`）；
- 首个统一版本：Android 回到 `android-v*`、桌面端回到 `windows-v*`，迁移时不丢改动；
- 每个分段末尾附该平台的完整 compare 链接。

重跑某个已发布版本时：最新正式 tag 会刷新 Release 正文，旧版本只覆盖附件、保留原说明。

版本示例：

- 迁移起点：最新 Android 线是 `android-v0.6.4` → 第一个统一版本是 `v0.6.5`（与上一个 Android patch 衔接）
- 之后：上一个统一 tag 是 `v0.6.5` → 这一次发 `v0.6.6`

### 手动补发 / 热修

`Auto Release` 失败、需要重发、或者要跳过排队立刻发某个版本时，仍然用脚本：

```powershell
.\scripts\release.ps1 0.6.6
```

脚本等价于：

```powershell
git switch main
git pull
git tag -a v0.6.6 -m "GhostRun 0.6.6"
git push origin v0.6.6
```

手动 tag 推上去后，`release.yml` 会由 tag push 事件直接触发；它会把各端都构建一遍，和 `Auto Release` dispatch 走同一套逻辑。

发版不需要改 `app/build.gradle.kts` 或 `editor/build.gradle.kts` 的版本号：workflow 会把 tag 解析成 `-Pghostrun.versionName` / `-Pghostrun.versionCode` / `-Pghostrun.editor.version` 注入。本机构建仍用文件里的默认值，tag 才是发版版本的唯一来源。

### tag 规则

| 场景 | tag 例子 | APK versionName | versionCode | 编辑器 jpackage 版本 |
|---|---|---|---|---|
| 正式 | `v0.6.5` | `0.6.5` | `0*10000 + 6*100 + 5 = 605` | `0.6.5` |
| 预发布 | `v0.6.5-beta.1` | `0.6.5-beta.1` | `605`（只取横线前的数字） | `0.6.5`，Release 标记 prerelease |

`versionCode` 必须单调递增才能覆盖安装。历史包 `0.6.0` 是 6，`0.6.1` 是 601，之后不要回退到小号。

### 发布产物命名

同一次 Release 的四个附件：

- `GhostRun-0.6.5-arm64-v8a.apk`
- `GhostRunEditor-0.6.5-win-x64.zip`（解压得到 `GhostRunEditor.exe` 和裁剪 JRE）
- `GhostRunEditor-0.6.5-win-arm64.zip`（Windows on ARM / Snapdragon X 系列用这个，解压即用）
- `SHA256SUMS.txt`

Windows 默认只出绿色版 app-image。要 exe/msi 安装包，本机跑：

```powershell
build.cmd :editor:packageEditor -Pghostrun.jpackage.type=exe -Pghostrun.jpackage.wix="C:\Program Files (x86)\WiX Toolset v3.14\bin"
```

Linux 桌面包**已不进 Release**（CI 不再出），需要时在 Linux 上本地打包（jpackage 不支持跨平台）：

```bash
make editor-linux      # 或 ./gradlew :editor:packageEditorLinux -Pghostrun.editor.version=0.6.5
tar -czf GhostRunEditor-0.6.5-linux-x64.tar.gz -C editor/build/jpackage GhostRunEditor
```

## 四、验证与回滚

- 构建产物先看 Actions run 的 artifact；不想发版、只想验证能编译，跑 `Build All (三端)` 即可，产物保留 1 天。Release 页再核对资产名、大小、SHA256。
- Android 装机前用 `apksigner verify --print-certs` 确认签名是高德 Key 绑定的那个 SHA1。
- 发错了：删掉 GitHub Release 和远端 tag，重新打 tag 再推。已经发出去的包收不回来，正式版尽量先用 `-beta.1` 预发布验证。

```powershell
gh release delete v0.6.5 --yes       # 删远端 Release
git push origin :v0.6.5              # 删远端 tag
git tag -d v0.6.5                    # 删本地 tag
```

## 五、版本号与 README

- README 顶部使用 GitHub 动态版本徽章 `img.shields.io/github/v/release/chuncui24/ghostrun`，自动跟随最新 Release；正文写「当前版本以 Releases 为准」，不再硬编码版本号，发版时无需回写 README。
- `release.yml` 发版后仍会调用 `scripts/update-readme-version.py`：检测到动态徽章时直接跳过（退出 0）；只有 README 退回旧的静态格式（静态徽章 + 「当前版本 `X.Y.Z`（versionCode N）」）时才会回写，且两处都按固定格式匹配，找不到就报错退出，避免静默漏更新。
- 本机也可以手动跑：`python scripts/update-readme-version.py 0.6.5`。
- 仓库已转为公开，动态徽章可以直接读取 Release；如果以后改回私有，需要换回静态徽章 + 发版后回写的旧方式。
- App 内更新检查：统一 tag 后 `GET /releases/latest` 就是整个项目的最近正式 Release，可以直接用；要包含预发布就拉 `/releases?per_page=20`，按 `tag_name` 前缀 `v` 过滤并看 `prerelease` 字段。

### App 更新弹窗与 update.json

`update.json` 是 App 更新检查的**备用源**：GitHub API 被限流 / 被墙时，客户端按 jsDelivr（cdn → fastly → gcore）→ raw.githubusercontent 的顺序读它，只取 `version` / `url` / `notes` 三个字段。

它的 `notes` 会**原样显示在「发现新版本」弹窗**里，所以必须是给用户看的更新日志，不能写维护说明。0.7.4 及之前的用户看到的「发版时请把 version 改成新 tag…」就是这么漏出去的：文件从 0.7.0 起 `notes` 一直是开发注释，每次发版只改了 `version`。

发版后的固定动作（等 Release 正文定稿再跑，正文里的 Android 段就是弹窗内容）：

```bash
python scripts/sync-update-json.py --tag v0.7.5
# API 被限流（403）时：把 Release 正文另存成 body.md，加 --notes-file
python scripts/sync-update-json.py --tag v0.7.5 --notes-file body.md
# 只校验是否已对齐，不改文件；不一致时退出码 1
python scripts/sync-update-json.py --tag v0.7.5 --check
```

脚本只取「Android」那一节，把 Markdown 降级成纯文本（去 `**` / 反引号 / 行内链接，列表项换「· 」），规则和 app 侧 `UpdateCheck.plainReleaseNotes` 保持一致；桌面端编辑器暂时没有 App 内更新检查，所以不写桌面端日志。正文为空时脚本直接报错退出，不会把空日志写进备用源。

`version` / `url` 也由脚本一起回写（`url` 固定指 `/releases/latest`），发版时不要只改 `version`、忘了 `notes`。

## 六、本地构建不变

- Android：`build.cmd release-v8a`
- Windows x64：`build.cmd :editor:packageEditor`
- Windows ARM64（在 ARM64 Windows 上）：`./gradlew :editor:packageEditor -Pghostrun.editorOnly=true -Dorg.gradle.java.home="$env:JAVA_HOME"`
- Linux（CI 不再出，本地构建）：`make editor-linux` 或 `./gradlew :editor:packageEditorLinux`
- 全量检查：`build.cmd`

> Windows ARM64 必须用原生 ARM64 JDK 打包；用 x64 JDK 打出来的包在 ARM64 系统上仍会报 `Failed to launch JVM`。`editorOnly=true` 用于跳过 `:app`（ARM64 runner 通常没装 Android SDK）。

CI 与本地走同一套 Gradle 任务，区别只是 CI 用 `-P` 注入 tag 版本、用 `-Dorg.gradle.java.home` 覆盖 `gradle.properties` 里钉死的本机 JDK 路径。
