# 凭证与本地配置说明

> [!TIP]
> 如果你只是直接下载安装包使用的普通用户，**不需要看懂本页的编译和签名配置**，直接在手机 App 或桌面启动器的「设置 → 高德地图 / 地图与高德 Key」里填入高德 Key 即可。本页主要供自行下载源码编译的开发者参考。

本仓库**不包含任何真实密钥**。所有凭证都放在 `local.properties`（已在 `.gitignore` 中），
`keystore/` 整个目录也不入库。这份文档只说明"要准备什么、放在哪、换签名后怎么处理"，不含具体值。

## 1. 本地配置项一览

| 键 | 必填 | 用途 | 说明 |
|---|---|---|---|
| `sdk.dir` | 是 | Android SDK 路径 | Windows 下反斜杠要转义，如 `D\:\\AndroidToolchain\\sdk`；Linux / macOS 直接写绝对路径，如 `/opt/android-sdk` |
| `AMAP_WEB_KEY` | 否 | 桌面编辑器底图；Android 运行时导入 | Web 端（JS API）Key；桌面可写 `local.properties` 或启动器设置，Android 在 App 内导入，不再编译期注入 |
| `AMAP_WEB_SECURITY_CODE` | 否 | 对应安全密钥 | 高德 JS API 起强制，缺失则地图白屏 |
| `AMAP_WEB_KEY_ANDROID` | 否 | Android WebView 专用（优先） | 不想和桌面共用配额时单独申请 |
| `AMAP_WEB_SECURITY_CODE_ANDROID` | 否 | Android 专用安全密钥 | 与 `AMAP_WEB_KEY_ANDROID` 配套 |
| `AMAP_WEB_SERVICE_KEY` | 否 | 无地图页时的 REST 地理编码 | 「Web服务」类型 Key，和 JS API Key 不同 |
| `KEYSTORE_FILE` | 否 | 签名 keystore 路径 | 相对仓库根或绝对路径；不填用 `keystore/ghostrun.jks` |
| `KEYSTORE_PASSWORD` | 否 | 签名 keystore 口令 | 不填时回退到默认自用值（见 `local.properties.example`） |
| `KEY_ALIAS` | 否 | 签名 key 别名 | 同上 |
| `KEY_PASSWORD` | 否 | 签名 key 口令 | 留空时回退到 `KEYSTORE_PASSWORD` |

API Key 留空时项目照样能编译、单测照样能跑，只是地图相关功能不可用。

桌面端的高德 Key 读取顺序：启动器设置 → `local.properties`（仅本机开发）。正式发布的桌面端包**不再打包 `local.properties` 与开发测试轨迹**，用户可在首次启动引导或启动器设置中自行填入高德 Key。设置文件在 Windows `%APPDATA%\GhostRun\launcher.properties`、
Linux `$XDG_CONFIG_HOME/GhostRun/launcher.properties`（缺省 `~/.config/GhostRun`）。

## 2. 申请高德 Key（WebView / JS API）

1. 打开 <https://lbs.amap.com> → 控制台 → 应用管理 → 创建应用。
2. **Web 端（JS API）Key**：创建后拿到 Key 与「安全密钥 securityJsCode」。分别填进 `AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE`。
3. 如需 Android 独立配额，再申请一个 Web 端 Key，填 `AMAP_WEB_KEY_ANDROID` / `AMAP_WEB_SECURITY_CODE_ANDROID`。
4. 可选 **Web 服务 Key**：类型选「Web服务」，填 `AMAP_WEB_SERVICE_KEY`，只在没有地图页时走 REST 地理编码。

Android 地图已不再使用「Android 平台 Key」，不需要绑定包名 + SHA1；Web 端 Key 的安全边界是
控制台域名白名单（Android 虚拟源 `appassets.androidplatform.net`、桌面 `127.0.0.1`）+ 配额。

## 3. 签名与 SHA1

签名 keystore **不随仓库分发**，fork 者必须自备。默认路径 `keystore/ghostrun.jks`（debug 与 release 共用），
由 `app/build.gradle.kts` 里名为 `ghost` 的 `signingConfig` 引用；找不到 keystore 时该变体产出 **unsigned 包**
（能编译、不能用于发版），不会回退到任何仓库内置签名。

> [!IMPORTANT]
> 早期开发阶段的 `ghostrun.jks` 曾进过 git 历史，已视为失效并停用；转公开后请用**新生成的 key** 发版。
> 详见 [docs/OPEN-SOURCE-CHECKLIST.md](./docs/OPEN-SOURCE-CHECKLIST.md)（本次不重写历史，理由是包只从本仓库 Release 分发）。

自己生成一把：

```bash
keytool -genkeypair -v -keystore keystore/ghostrun.jks -alias ghostrun \
  -keyalg RSA -keysize 4096 -validity 10000
keytool -list -v -keystore keystore/ghostrun.jks -alias ghostrun | grep SHA1
```

本项目地图走 WebView JS API，**不需要绑包名 + SHA1 的 Android 平台 Key**；上面输出的 SHA1 只在其他仍要求 SHA1 的服务里用。
把 `KEYSTORE_PASSWORD` / `KEY_ALIAS`（可选 `KEYSTORE_FILE` 指定别的路径）写进 `local.properties`；口令留空时回退默认值 `ghostrun`，
仅本机开发用，发版务必自备强口令。注意：找不到 keystore 时不会“回退默认签名”，而是 unsigned。

## 3.5 CI 发版签名（GitHub Secrets）

正式签名的 keystore 不再入库，由仓库维护者在 Settings → Secrets 配置 4 项（CI 通过环境变量直接传给 Gradle，不再写入 `local.properties`）：

| Secret | 值 |
|---|---|
| `KEYSTORE_B64` | `base64 -w0 keystore/ghostrun.jks` |
| `KEYSTORE_PASSWORD` | keystore 口令 |
| `KEY_ALIAS` | key 别名 |
| `KEY_PASSWORD` | key 口令 |

- 只有 `release.yml`（tag 发版）需要它们，且缺 `KEYSTORE_B64` 直接 fail；其他 workflow 手动跑且没有 Secret 时产出 unsigned 包，属正常（目前 PR / push 不触发 CI）。
- **Secret 不在 git 里**：git 中只有 `${{ secrets.KEYSTORE_B64 }}` 这样的引用，密文存 GitHub 服务器侧，无法读回明文，fork 也不会带过去。

## 4. 给协作的人

- 私有仓库：在 GitHub 仓库 Settings → Collaborators 邀请对方，对方用 `gh auth login` 或 PAT clone。
- 每个人的 `local.properties` 各自填写，**不要**提交任何人的 Key。
- 桌面端的配置 / 数据目录：Windows `%APPDATA%\GhostRun` + `%LOCALAPPDATA%\GhostRun\data`；Linux `$XDG_CONFIG_HOME/GhostRun` + `$XDG_DATA_HOME/GhostRun/data`。
- Key 由用户在 App 内导入（运行时存本地），不烧进 APK；不要把本地构建产物或含 Key 的 `local.properties` 放进仓库。桌面 app-image 发布前也要剔除自带的 `local.properties`。

## 5. 如果 Key / keystore 泄漏了

> 关键认知：**git 里删文件 ≠ 抹掉**。文件只要进过一次 commit，历史快照里就还在，
> GitHub 上按老 commit 哈希仍能下载。所以「重写历史」只是减少扩散，**真正的底线是换 key**。

1. 如果是高德 Key：立刻去控制台**删除**该 Key 并新建；更新本机 `local.properties`。
2. 如果是签名 **keystore**（私钥）：重新生成一把新 keystore，更新高德 Key 的 SHA1 绑定，删旧 Key。
3. **从 git 历史里抹掉**（二选一，详见 [docs/OPEN-SOURCE-CHECKLIST.md](./docs/OPEN-SOURCE-CHECKLIST.md)）：
   - 孤儿分支重建：`git checkout --orphan clean && git rm -r --cached keystore/ && git commit && git push --force-with-lease`
   - 精确重写：`git filter-repo --path keystore/ghostrun.jks --invert-paths` 后强推
4. **让 GitHub 清缓存**：force-push 后旧 commit 对象不会立即消失，需向
   <https://support.github.com/contact> 申请清除未引用对象 / 缓存。
5. 通知所有协作者**重新 clone**（历史哈希变了）。
