# 凭证与本地配置说明

本仓库**不包含任何真实密钥**。所有凭证都放在 `local.properties`（已在 `.gitignore` 中），
`keystore/` 整个目录也不入库。这份文档只说明"要准备什么、放在哪、换签名后怎么处理"，不含具体值。

## 1. 本地配置项一览

| 键 | 必填 | 用途 | 说明 |
|---|---|---|---|
| `sdk.dir` | 是 | Android SDK 路径 | Windows 下反斜杠要转义，如 `D\:\\AndroidToolchain\\sdk`；Linux / macOS 直接写绝对路径，如 `/opt/android-sdk` |
| `AMAP_KEY` | 否 | 手机端高德 SDK（地图/定位/搜索） | Android 平台 Key，由 `app/build.gradle.kts` 注入 `AndroidManifest` 的 `${AMAP_KEY}` 占位符 |
| `AMAP_WEB_KEY` | 否 | 编辑器底图（浏览器 / 启动器） | Web 端（JS API）Key；可写在 `local.properties`，也可在桌面启动器设置里填，存到用户配置目录 |
| `AMAP_WEB_SECURITY_CODE` | 否 | 编辑器底图安全密钥 | 高德 JS API v2.0 起强制，缺失则地图白屏；存储位置同上 |
| `KEYSTORE_PASSWORD` | 否 | 签名 keystore 口令 | 不填时回退到默认自用值（见 `local.properties.example`） |
| `KEY_ALIAS` | 否 | 签名 key 别名 | 同上 |

API Key 留空时项目照样能编译、单测照样能跑，只是地图相关功能不可用（编辑器会走离线模式）。

桌面端的高德 Key 读取顺序：启动器设置 → `local.properties`。设置文件在 Windows `%APPDATA%\GhostRun\launcher.properties`、
Linux `$XDG_CONFIG_HOME/GhostRun/launcher.properties`（缺省 `~/.config/GhostRun`）。

## 2. 申请高德 Key

1. 打开 <https://lbs.amap.com> → 控制台 → 应用管理 → 创建应用。
2. **Android 平台 Key**：包名填 `com.ghostrun.app`，SHA1 填你的签名证书指纹（见第 3 节）。填进 `AMAP_KEY`。
3. **Web 端（JS API）Key**：创建后拿到 Key 与「安全密钥 securityJsCode」。分别填进 `AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE`。

高德 Key 绑定包名 + SHA1；同一台机器上换签名必须去控制台更新，否则地图会拒绝加载。

## 3. 签名与 SHA1

默认签名文件路径 `keystore/ghostrun.jks`（debug 与 release 共用），由 `app/build.gradle.kts` 里名为 `ghost` 的 `signingConfig` 引用。

> ⚠️ **私有阶段临时约定**：本仓库目前为私有库，`keystore/ghostrun.jks` 与 `keystore/ghostrun.properties`
> **已随仓库带**（见 `.gitignore` 白名单），所以 clone 后**无需自己生成**就能构建。开源前必须删除并重写历史，
> 见 [docs/OPEN-SOURCE-CHECKLIST.md](./docs/OPEN-SOURCE-CHECKLIST.md)。

若不是用仓库自带的 keystore，自己生成一个放回 `keystore/ghostrun.jks`：

```bash
keytool -genkeypair -v -keystore keystore/ghostrun.jks -alias ghostrun \
  -keyalg RSA -keysize 2048 -validity 10000
keytool -list -v -keystore keystore/ghostrun.jks -alias ghostrun | grep SHA1
```

把输出的 SHA1 填到高德控制台的 Android Key 绑定里，同时把 `KEYSTORE_PASSWORD` / `KEY_ALIAS` 写进 `local.properties`。
想用别的文件/别名，改 `app/build.gradle.kts` 中 `storeFile` / `keyAlias` 的默认值即可。

## 4. 给协作的人

- 私有仓库：在 GitHub 仓库 Settings → Collaborators 邀请对方，对方用 `gh auth login` 或 PAT clone。
- 每个人的 `local.properties` 各自填写，**不要**提交任何人的 Key。
- 桌面端的配置 / 数据目录：Windows `%APPDATA%\GhostRun` + `%LOCALAPPDATA%\GhostRun\data`；Linux `$XDG_CONFIG_HOME/GhostRun` + `$XDG_DATA_HOME/GhostRun/data`。
- 如果需要免 Key 直接跑的安装包，另外单独发 APK（不要放进仓库：APK 里会烧进构建者的高德 Key）。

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
