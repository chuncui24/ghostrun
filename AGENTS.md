# AGENTS.md — GhostRun 协作约束

> 这个仓库由**一个人类（chuncui24）+ 多个 agent**共同维护。本文档是所有 agent 和人类协作者开工前必须读完的硬约束。
> 出处：项目早期交接文档（`docs/HANDOFF-prompt-round3.md` 的「必读硬约束」「sub-agent 策略」「已知坑」）、`docs/HANDOFF-notes.md` §10 已知坑、2026-11-27 起的多轮实测记录（见 `docs/` 与 Obsidian vault `00-Inbox/`）。
> 改本文档的要求：只把**被真实踩过**的坑写进来，附上证据（文件:行 / 命令输出），不要写成愿望清单。

---

## 0. 先做这三件事（30 秒）

```bash
cd <仓库目录>
build.cmd                     # Windows：= gradlew check，编译 + core/editor 全部单测
git pull --rebase             # 开工前同步，减少冲突
```

> Linux / macOS 没有 `build.cmd`，用 `./gradlew check -Dorg.gradle.java.home="$JAVA_HOME"`。`gradle.properties` 钉死了维护者本机的 Windows JDK 路径，必须用 `-D` 覆盖。

**Windows 构建永远是 `build.cmd`，不要直接调 `gradlew.bat`** —— Android Studio 自带的 JBR 是 25，Gradle 9 启动器会报 `25.0.4.1` 这类版本号错误。`build.cmd` 把 `JAVA_HOME` 指向 JDK 21（默认 `D:\AndroidToolchain\jdk21`，可用环境变量 `JDK` 覆盖）。

---

## 1. 红线：凭证与本地文件

| 规则 | 说明 |
|---|---|
| **`local.properties` 绝不提交** | 里面有 `sdk.dir` 和高德 Web Key（`AMAP_WEB_KEY` / `AMAP_WEB_SECURITY_CODE` 等）；历史遗留的 `AMAP_KEY` 代码已不读。已在 `.gitignore` 里，**不要**用 `git add -f` 加回来 |
| **`keystore/`、`*.jks` 绝不提交** | 签名私钥 + 口令。口令从 `local.properties` 的 `KEYSTORE_PASSWORD` / `KEY_ALIAS` 读，**不要**把口令写回 `app/build.gradle.kts`。私有阶段的临时例外已于 2026-12-10 撤销（原 `keystore/ghostrun.jks` 已从工作树移除），详见 [docs/OPEN-SOURCE-CHECKLIST.md](./docs/OPEN-SOURCE-CHECKLIST.md)。**fork 者自备 keystore**，用本机 `local.properties` 指向即可。 |
| **不要把 Key 写进代码/资源/文档** | 正确做法是运行时从 `local.properties` 读（`AmapWebConfig`、`app/build.gradle.kts` 的 `localProperty()` 是现成例子）。`local.properties.example` 只能有**空值**和申请步骤 |
| **新协作人用自己的 Key** | 地图走 WebView JS API，Key 绑控制台域名白名单 + 配额，不绑包名 + SHA1；每人用自己的 Key。申请步骤见 `CREDENTIALS.md` |
| **`_upstream/`、`build/`、`_asar-header.json`、`_mcp-readme.md` 不入库** | 上游参考克隆（45MB）和构建产物。需要上游源码时按 `README.md` 致谢里的地址自行 clone |
| **不要用 GitHub API 手工推文件** | 那样会绕过 `.gitignore`。只允许 `git push`（详见 §4） |

**agent 特别注意**：如果你被要求"把 Key 填进配置让它能跑"，一律拒绝并告诉人类去改 `local.properties`；如果你发现仓库里出现过真 Key，立刻停下报告，不要自行删除历史。

---

## 2. Git 工作流（所有改动走这个）

```bash
git pull --rebase                 # 1. 开工前同步
git checkout -b docs/branch-naming_26_12_07_11_58   # 2. 单独开分支，别直接改 main（命名见 §2.1）
# ...改代码...
build.cmd                         # 3. 必须绿
git add <只加你改的文件>            # 不要 git add -A 盲加
git commit -m "feat(xxx): ..."
git push -u origin docs/branch-naming_26_12_07_11_58   # 4. 推分支
```

### 2.1 分支命名规范（issue #35）

```text
<大类>/<标题>_<yy>_<MM>_<dd>_<HH>_<mm>
```

| 段 | 取值 | 说明 |
|---|---|---|
| 大类 | `feat` / `fix` / `docs` / `ci` / `chore` / `refactor` | 六选一，和提交信息的类型前缀对齐（§6 最后一条） |
| 标题 | 小写英文或拼音，词间用 `-` | 简短、能看出这次改什么；**不能有空格**（Git 分支名不允许）、不能有中文，也不能用 `~` `^` `:` `?` `*` `[` |
| yy | 年份后两位 | 2026 → `26` |
| MM | 月份，两位 | 12 月 → `12`，3 月 → `03` |
| dd | 日期，两位 | 7 日 → `07` |
| HH | 小时，24 小时制，两位 | 9 点 → `09`，11 点 → `11` |
| mm | 分钟，两位 | 5 分 → `05`，48 分 → `48` |

- **时间戳全部补零**：月 / 日 / 时 / 分都是两位，这是 issue #35 明确的最终口径。
- 时间戳取**开分支那一刻**的时间。
- 时区默认 **UTC+8（Asia/Shanghai）**；用别的时间区时在 PR 正文里注明，分支名格式不变。

正例（issue #35 提于 2026-12-07 11:48，UTC+8 → 时间戳 `26_12_07_11_48`）：

- `feat/oobe-guide_26_12_07_11_48`
- `fix/lock-file-daemon_26_03_07_09_05`
- `docs/branch-naming_26_12_07_11_58`

反例（历史上真实出现过，别再这么开）：`feat/xxx`（没有时间戳）、`ci-amap-secrets` / `docs-issue-format`（用 `-` 代替大类分隔符 `/`）。

**生效范围**：本约定对**此后新开的 PR** 生效。**历史分支不回头重命名** —— 重命名要重推、可能牵出 force-push，会打断别人基于旧提交的工作；过渡期内旧命名的在途 PR 照常按原分支名合入，不阻塞。

然后在 GitHub 开 **Pull Request**，人类 review 后合并。**agent 不要直接 push `main`，不要 `--force`**（除非人类明确要求且你确认没有别人基于旧提交工作；优先 `--force-with-lease`）。

### 2.2 并行协作规范（多 agent / 多人同时开发）

> 结论先行：**按目录分片并行，不用串行**。串行会拖慢（core 与 app 侧天然是两条线），
> 真正的冲突源只有「同一文件被两处同时改」和「core 接口在途漂移」，管住这两点即可并跑。

#### 2.2.1 目录锁：谁的活谁碰

| 支线 | 负责范围 | 典型内容 |
|---|---|---|
| **core** | `core/**`、`core/build.gradle.kts` | 几何、坐标转换、轨迹、模拟引擎、JSON、心率 |
| **app-UI** | `app/src/main/kotlin/com/ghostrun/app/ui/**` | Compose 页面、转场、主题（Miuix / MD3E / COUI） |
| **app-模拟层** | `app/src/main/kotlin/com/ghostrun/app/{service,location,provider}/**` | `MockLocationService`、`TestProviderManager`、步频 |
| **editor** | `editor/src/**`、`editor/frontend/**` | 路线编辑器（去 JFX、启动器、网页前端） |
| **公共文件（独占）** | `AGENTS.md`、`README.md`、`gradle/**`、根 `build.gradle.kts`、`app/build.gradle.kts`、`.github/**`、`docs/**` | 同一时间**只允许一个分支修改**，动手前先说一声 |

- 一个 agent / 一个人**只改自己那一格**；需要改别人负责的文件，先提 issue 沟通，别跨过去改。
- **跨格改动（如「core 加字段 + app 跟着改」）** 由提需求的一方单独开一条分支、同步改完（见 2.2.2），不要拆成两条并行分支。

#### 2.2.2 core 是共享根：接口优先合、保持兼容

`core` 被 `app` 和 `editor` 同时依赖，是所有支线的公共上游。因此：

1. **加功能 / 加字段（向下兼容）** → 单独开小 PR，**当天合并**，别挂在分支上。
2. **合完后说一声**「core 已更新，请 rebase 一下」，对方 `git fetch && git rebase origin/main` 即可。
3. **破坏性变更（删方法、改签名、改数据结构语义）** → 必须 **core + 所有调用方在同一个 PR 内一次改完**，不允许把 main 留在「编译不过」的中间态。

#### 2.2.3 公共文件与构建配置的独占规则

`AGENTS.md`、`gradle/libs.versions.toml`、根/模块 `build.gradle.kts`、`.github/workflows/**`、`docs/**` 这些**一改就可能和别人冲突**。规则：
- 动手前**声明「我要改 X」**，改完合掉再放手；
- 这类改动**不与其他代码改动混在一个 PR** 里，单独开分支（`docs/`、`ci/`、`chore/` 大类）。

#### 2.2.4 本地隔离：worktree + 独立 Gradle 用户目录

多人 / 多 agent 在同一台机器上并发时，**同一目录并发是最常见的冲突源**（互相覆盖、Gradle 抢锁）。做法：

```bash
# 每项并行工作在独立 worktree 里做（目录名短横线，分支名遵 §2.1）
git worktree add .agents/worktrees/<短名> -b <大类>/<标题>_<时间戳> origin/main
# 收尾后清掉，避免越堆越多
git worktree remove .agents/worktrees/<短名>
```

- 给每个 worktree 配**独立的 `GRADLE_USER_HOME`**，避免 daemon / 缓存互踩：
  `set "GRADLE_USER_HOME=<仓库>\.agents\gradle-home\<短名>"`
- `build/` 产物天然各目录独立，不用额外处理；建/删 worktree 属于公共操作，用完及时清理。
- **新 worktree 第一次构建前必须复制 `local.properties`**：它在 `.gitignore` 里，
  worktree 不会带过来，直接 `build.cmd` 会报
  `SDK location not found ... <worktree>/local.properties`（2026-12-07 实测）：
  `cp <仓库>/local.properties <仓库>/.agents/worktrees/<短名>/`。
  同理，若 `GIT_SSH_COMMAND` 用了相对路径，在 worktree 里 push/fetch 也会失败，需显式给绝对路径。
  详见 `docs/build-and-config.md` 的「worktree 里第一次构建」。

#### 2.2.5 合并顺序建议

- 先合 `core`，再合依赖它的 `app` / `editor`；
- 同一 PR 内不要夹带无关改动（小步、快合，减少在途窗口）；
- 推送前先 `git fetch`，确认目标 PR 还没被合并（避免「合完还在推」产生孤儿 commit）。

---

## 3. 代码硬约束（违反会白干，来自早期交接文档）

### 3.1 坐标系三层，绝不混用

| 场景 | 坐标系 |
|---|---|
| 地图展示 / 高德 SDK / 编辑器 API | **GCJ-02** |
| 磁盘存储 / `TrackJsonCodec` / 注入 `LocationManager` | **WGS-84** |
| 百度地图（如引入） | BD-09 |

转换只用 `core.geo.CoordTransform`（`wgs84ToGcj02` / `gcj02ToWgs84`，境外自动跳过）。**不要自己写转换公式**。

### 3.2 步频是第一性变量

`v = cadence/60 × stride`。**禁止"先定速度再编步频"**，用 `SimulationConfig.speedForCadence()` / `cadenceForSpeed()`。真实跑步联动（`PacingMode.LINKED`）的语义是"按真实步频推进虚拟路线、ratio 只缩放虚拟速度"。

### 3.3 绝不注入默认坐标

没有有效路线时必须停掉注入。原项目之所以会"跳到济南"，就是在进程重启、`intent == null` 时用了默认坐标 `36.667662, 117.027707`。**任何兜底坐标都是 bug**。

### 3.4 闭环轨迹只认一个真源

`Track.simulationPoints()` 负责把首点接到末尾；`lengthMeters()` 和 `TrackSimulator` 内部都基于它。**不要另算一套点序列**，否则索引错位。画闭环时首尾补的那条虚线只是视觉，不影响数据。

### 3.5 TestProvider 必须成套：先 remove 再 add，`onDestroy` 注销

`TestProviderManager` 已封装。上次崩溃残留的注册会让 `addTestProvider` 抛异常，所以注册前先 `removeTestProvider`。**拒绝无路线注入**、权限被撤销时优雅停止（不崩）。

### 3.6 录制结束要收尾

录制结束 / 退出录制时必须确保 `MockLocationService` 停止 + `TestProviderManager.unregister()` + `running/paused` 落盘复位 `false`。否则 `dumpsys location` 里会残留 mock provider。

---

## 4. 构建、测试与排查

### 4.1 命令

```bat
build.cmd              :: 编译 + 全部测试（唯一入口）
build.cmd check        :: 同上
build.cmd :core:manualTest    :: 只跑 core 测试
build.cmd :editor:manualTest  :: 只跑 editor 测试
build.cmd apk-v8a       :: 构建并显示 arm64-v8a Debug APK
build.cmd release-v8a   :: 构建并显示 arm64-v8a Release APK（R8 + 资源裁剪）
build.cmd apk           :: 两个 ABI 的 Debug APK
build.cmd runHttp       :: 启动编辑器（本地 HTTP，浏览器访问 127.0.0.1:8788）
```

> Linux / macOS：把 `build.cmd` 换成 `./gradlew`，并加 `-Dorg.gradle.java.home="$JAVA_HOME"`；或用仓库根 `make`（`make check` / `make apk` / `make editor-linux` …，`make` 无参看帮助）。桌面打包用 `./gradlew :editor:packageEditorLinux`（只能在 Linux 上执行；CI 不再出 Linux 包，需本地构建）。

> **云编译（GitHub Actions）**：`.github/workflows/android-build.yml` 在 Ubuntu runner 上跑
> 等价于 `build.cmd check` 的单测（`:core:manualTest :app:testDebugUnitTest`）+ `:app:assembleRelease`；
> `:editor:manualTest` 由 `desktop-build.yml` 跑。
> CI **不经过 `build.cmd`**，直接用 `./gradlew`，并用 `-Dorg.gradle.java.home="$JAVA_HOME"` 指定 JDK
> （`gradle.properties` 里早先钉死的 Windows JDK 路径已删除，本机与 CI 都由环境变量提供）。CI 出的是 arm64-v8a Release APK
> （R8 + 资源收缩，与正式发版同一条链路）；高德 Web Key 从 Secrets 注入，
> 未配置时地图不可用（只为验证编译/签名/可安装）。桌面端另由 `.github/workflows/desktop-build.yml`
> 在 `windows-latest` / `windows-11-arm` 上分别出 Windows x64、Windows ARM64 编辑器包（Linux 桌面版本地 `make editor-linux`，CI 不再出）。
> 想一次拿齐 APK + Windows 桌面（x64/ARM64）：Actions → `Build All (三端)` → `Run workflow`，它用 `workflow_call` 调上面两个
> workflow，三个 job 并行，产物保留 1 天。两个 workflow 都配置了 `pull_request` / `push` 触发并带路径过滤
> （只改 `app/**` 不触发桌面端，反之亦然），另可手动 / `Build All` 调用。

### 4.2 构建失败排查顺序（别乱试）

1. **报 `25.0.4.1` 之类版本号错误** → JDK 不对，你是不是绕过了 `build.cmd`（Windows）或没加 `-Dorg.gradle.java.home`（Linux / macOS）。
2. **报 Gradle `.lck` 拒绝访问** → **不是锁文件问题**，是僵尸 Gradle daemon 占着句柄。`Get-Process java | Stop-Process -Force`（或 `gradlew.bat --stop`）后重跑。**不要删 `.lck` 文件**。
3. **Lint 报 `WrongConstant`** → 常量必须写字面量，不能用 Kotlin 条件表达式包（Lint 追不到）。参考 `TestProviderManager` 里按 GPS/Network 拆成两个方法的写法。
4. **路径含中文报错** → `gradle.properties` 里的 `android.overridePathCheck=true` 不能删（仓库克隆在含中文的目录时必踩）。

### 4.3 新增测试类必须手动登记

`core` 和 `editor` 用的是自定义 `manualTest` JavaExec 任务（Gradle 内置 `:test` 在 Kotlin 2.4.x 下有 classpath bug）。**新测试类要手动追加到 `core/build.gradle.kts` / `editor/build.gradle.kts` 的 `args(...)` 清单里**，否则不跑也不报错。

### 4.4 上下文卫生（重要）

历史上有一个 app 侧会话因为自己 dump 大文件、全仓 grep、把几百行构建日志塞进上下文而失败。规则：

- 读**不认识的大文件**（>300 行）：只读需要的行段，或用 grep 抓声明行，禁止 dump 全文。
- **跑构建 / 跑测试**：只保留 `BUILD SUCCESSFUL/FAILED` + 失败的前 30 行。
- **全仓搜索**：先收窄到单文件；要跨文件就用 `files_with_matches` 而不是 `content`。
- 结论要标注来源（文件:行）。

---

## 5. 已知坑清单（按模块，全部来自真实踩坑）

### 构建 / Gradle / 工具链

- JDK 必须是 21；Windows 用 `build.cmd`，Linux / macOS 用 `./gradlew` 并加 `-Dorg.gradle.java.home="$JAVA_HOME"`（JDK 25 会让 Gradle 启动失败）。
- 仓库可克隆到任意路径（含中文），`android.overridePathCheck=true` 必须保留。
- `gradle.properties` 里路径要转义：`D\:/AndroidToolchain/jdk21`，否则 Lint 报 `PropertyEscape`。Linux 上不要改这一行，用命令行 `-D` 覆盖。
- `signingConfigs` 必须写在 `buildTypes` **之前**；AGP 9 已自动创建 `debug` 签名配置，重新创建会冲突（项目里叫 `ghost`）。
- 新增 `manualTest` 测试类要手动登记（见 §4.3）。
- 构建前如果开着 `runHttp`，先停掉它（否则 Gradle 可能报锁/占用）。

### JavaFX（`editor` 模块）

- OpenJFX 不带 classifier 的 jar 是**空壳**，实际类在 `javafx-graphics:21.0.11:win` 这类带平台 classifier 的 jar 里，必须显式写坐标。
- `build/classes/kotlin/main` 不在默认 classpath，`JavaExec` 要手动补。
- `GraphicsContext` 用 `gc.setFill(...)` 这类显式调用更稳（属性访问 `gc.fill = ...` 在部分场景解析失败）；辅助函数接收 `Canvas` 而不是 `GraphicsContext`。
- `files()` 引用不存在的目录会报错（resources 目录可能不存在）。
- Kotlin 函数名决定 main 类名：`EditorApp.kt` 的 `fun main` → `EditorAppKt`。

### 高德 / 地图

- **JS API v2.0 强制要求 `securityJsCode`**，且必须在加载 `loader.js` 之前设置 `window._AMapSecurityConfig`，否则白屏。
- **JS API 必须联网**，没有官方离线方案。
- **`AMap.Polyline` 不自动闭合**：闭环要另画 `[last, first]` 一段。
- **`AMapLocationClient.onDestroy()` 是实例方法**，不能当静态方法调；不要在 `onTerminate` 里销毁 SDK。
- **`Location.bearing/speed/accuracy` 是 `Float`**，赋值要 `.toFloat()`。
- **JavaFX WebView 的 `loadContent()` 内存页面禁止加载外部 `<script src>`**，必须起本地 HTTP 服务用真实 URL。
- **地图相机跟随不要每帧 `animateCamera(newLatLngZoom(..., 16f))`**：会反复打断动画并强制拉回缩放，表现为"录制时缩放一直抖"。跟随用 `changeLatLng`（只平移不改缩放）+ 节流；用户手势后暂停跟随；`renderTrack` 复用 Polyline/Marker，别每次 `aMap.clear()`。

### Android

- `minSdk = 31`：`Criteria` 重载在 API 31 废弃，Lint 用 `ProviderProperties` 检查，所以只保留常量字面量写法。
- 重装模块 APK 后 **LSPosed 运行期模块表可能陈旧**，日志出现 `LSPosedService: Failed to find package info of com.ghostrun.app` 且无 `GhostRunModule loaded`；重启手机或在 LSPosed 里关→开模块即可恢复。
- 步频需要 `WRITE_SECURE_SETTINGS`（`adb shell pm grant com.ghostrun.app android.permission.WRITE_SECURE_SETTINGS`）。`SensorHub` 现在以实时 `StepProvider` 优先、`Settings.Global` 仅作回退。
- 真实跑步联动需要 `ACTIVITY_RECOGNITION` 权限，未授予会回退固定配速（日志 `start refused: ACTIVITY_RECOGNITION not granted`）。
- `Service` 里 `stopSelf()` 之后要 `return START_NOT_STICKY`。
- Miuix / MD3E / COUI 已合并为同一 App 内的三套可切换主题，不再有 flavor：源码在 `app/src/main/kotlin/com/ghostrun/app/ui/{miuix,m3e,coui}/`。偏好 `SettingsStore.uiTheme`（key `ui_theme`，默认 Miuix）；切换入口：Miuix「设置 → 外观 → 界面风格」，MD3E / COUI「设置」页顶部。

### Compose / 转场动画（`ui/miuix/MainScreen.kt`）

- **全屏页面转场禁止跨页 alpha**：两个 `fillMaxSize` 页面之间只要出现一帧半透明（`fadeIn`/`fadeOut`），上下两页的文字就会同时可见、互相透视，被用户描述成"控件堆叠"。改任何转场都先读 `docs/layout/UX-FINAL.md` §28。
- **每个页面必须自带不透明底**：根布局原来是透明 `Column`，只有外层容器有背景，所以转场时下层页面文字会透上来。`MainScreen` 里已在 `AnimatedContent` 内容外加 `.graphicsLayer{…}.background(MiuixTheme.colorScheme.background)`，**新页面不要再自己套一层透明根**。
- **层序要显式**：`targetContentZIndex` 必须按"谁盖住谁"写（进入二级页 `1f`、返回 `-1f`），两页都留 0 时绘制顺序不确定，返回动画会逐帧抖。
- **预测性返回的 `progress` 只能喂给当前页和正在退出的二级页**，喂给入场页会让入场页跟着缩小变淡（又变成双层）。
- **底栏绝不能参与布局动画**：`Scaffold` 的 `contentPadding` 底部 = `bottomBar` 的测量高度，用 `AnimatedVisibility` 控制底栏会在退出动画结束时把 padding 从 `H` 突变成 `0`，正在跑的页面转场会整块重排（现象：底栏快收完时页面"往下跳一下"、新页面"要等底栏收完"）。正确做法：底栏常驻组合、只做 `graphicsLayer{ translationY }` 位移；底部留白按路由给（一级页 = 底栏高度，二级页 = 系统导航栏安全区）。详见 `docs/layout/UX-FINAL.md` §29。

### 本机环境（DSH / 网络）

- 本机 Windows **schannel TLS 栈可能故障**：`curl`/`git`/`.NET` 报 `schannel: AcquireCredentialsHandle failed (SEC_E_NO_CREDENTIALS)`，而 `gh`（自带 HTTP 栈）和 Python（OpenSSL）正常。此时 `git push` 会失败——**不要改用 GitHub API 手工推送绕过 `.gitignore`**，先去修系统 TLS（重启 / `Restart-Service CryptSvc` / 检查透明代理）或换一台机器推。

---

## 6. 改动的验收标准（提交前自查）

- [ ] `build.cmd`（Windows）或 `./gradlew check`（Linux / macOS）绿（core + editor 单测全过）
- [ ] 文档里引用的测试数量与源码一致（"测试数量唯一真源 = 源码"，别抄旧交接文档）：
      `grep -rc "@Test" core/src/test editor/src/test | awk -F: '{s+=$2} END {print s}'`
      （本文档不写死数字，因为每轮都会变）
- [ ] 没碰 §1 红线里的文件；`git status` 里没有 `local.properties`、`keystore/`、`build/`
- [ ] 新增测试类已登记到 `manualTest` 的 `args(...)`
- [ ] 坐标没混用（存储/注入 WGS-84，展示 GCJ-02）
- [ ] 没有引入默认坐标兜底
- [ ] 改了 UI 的话，先看 `docs/layout/UX-FINAL.md`（它是 UI 唯一真源，先改文档再改代码）
- [ ] 提交信息用 `feat/fix/docs/chore(范围): 说明`

---

## 7. 文档地图

| 文件 | 内容 |
|---|---|
| `README.md` | 项目定位、环境要求、快速开始、致谢与 GPL 来源 |
| `CREDENTIALS.md` | 高德 Key / 签名 / 本地配置怎么准备（不含任何真实值） |
| `docs/build-and-config.md` | 工具链、签名、模块结构、坐标系约定、坑记录（比本文更细） |
| `docs/layout/UX-FINAL.md` | UI/交互唯一真源 |
| `docs/layout/ready-vs-todo.md` | 已完成 vs 待办 |
| `docs/HANDOFF-*.md` | 历轮交接记录（历史快照，**以本文为准**） |
| `study/apk-size/` | APK 体积拆解 |

**本机维护者的** Obsidian vault（不随仓库分发）里 `00-Inbox/` 有更完整的历史交接：`HANDOFF-notes.md`、`HANDOFF-prompt-round3.md`、`HANDOFF-录制与多路线-2026-11-27.md`。

> 新协作者拿不到这个 vault —— 接手所需的完整信息都已同步进仓库的 `docs/HANDOFF-*.md`，以本文与 `docs/` 为准。
> 本机维护者定位 vault：
>
> 1. 环境变量 `GHOSTRUN_VAULT`，或仓库根的 `.vault-path`（一行绝对路径，已 gitignore，推荐，一次配置长期有效）
> 2. 校验：`node docs/tools/find-vault.mjs`（也可以用 `--vault <路径>` 临时指定；找不到时退出码非 0）

---

## 8. Issue 格式（bug / 任务留档）

> 用于 GitHub Issue 与工作留档。贯彻本文「证据优先」原则：**结论必须附文件:行或命令输出**。

```markdown
## 现象
<一句话说清发生了什么>

## 复现步骤
1. ...
2. ...
（可复现才写；偶发就写"偶发，约 N 次中 1 次" + 触发条件）

## 归因（附证据：文件:行 / 命令输出）
<定位到哪个模块/文件。确定性错误还是环境/依赖问题？贴关键报错原文>

## 影响范围
<是否阻塞 main / 其他 PR；能否绕过>

## 建议修复
1. <方案一>
2. <方案二（备选）>

## Logs
```
<粘关键日志：只贴相关行，别整段刷屏>
```

## 备注 / 日志获取方式
- **Android（App/Xposed）**：
  - 命令：`adb logcat -d | grep -E "<正则>"`（或 `adb logcat -d -s <TAG>`）
  - **LogFox**（`com.f0x1d.logfox`）按正则筛选，常用：`GhostRunXposed|Synced via`（注入）、
    `TestProvider|removeTestProvider|MockLocation`（mock 注册/注销）、`ghostrun_sim_state`（步频状态）
- **桌面编辑器 / 构建**：Windows 用 `build.cmd check`，Linux 用 `./gradlew check -Dorg.gradle.java.home="$JAVA_HOME"`；
  CI 用 `gh run view <run-id> --log-failed` 或 Actions 页面日志。
- **CI/环境类**：贴 Actions 报错原文（如 `Could not find ...`）+ run 链接。
- 关联：PR #x / Issue #y。本格式为初始约定，按需微调。
```

GitHub 新建 issue 时用 `.github/ISSUE_TEMPLATE/bug_report.md` 自动套用本模板。
