# 凭证与本地配置说明

本仓库**不包含任何真实密钥**。所有凭证都放在 `local.properties`（已在 `.gitignore` 中），
`keystore/` 整个目录也不入库。这份文档只说明"要准备什么、放在哪、换签名后怎么处理"，不含具体值。

## 1. 本地配置项一览

| 键 | 必填 | 用途 | 说明 |
|---|---|---|---|
| `sdk.dir` | 是 | Android SDK 路径 | Windows 下反斜杠要转义，如 `D\:\\AndroidToolchain\\sdk` |
| `AMAP_KEY` | 否 | 手机端高德 SDK（地图/定位/搜索） | Android 平台 Key，由 `app/build.gradle.kts` 注入 `AndroidManifest` 的 `${AMAP_KEY}` 占位符 |
| `AMAP_WEB_KEY` | 否 | 编辑器底图（JavaFX WebView / HTTP 模式） | Web 端（JS API）Key，运行时注入页面，不落盘 |
| `AMAP_WEB_SECURITY_CODE` | 否 | 编辑器底图安全密钥 | 高德 JS API v2.0 起强制，缺失则地图白屏 |
| `KEYSTORE_PASSWORD` | 否 | 签名 keystore 口令 | 不填时回退到默认自用值（见 `local.properties.example`） |
| `KEY_ALIAS` | 否 | 签名 key 别名 | 同上 |

API Key 留空时项目照样能编译、单测照样能跑，只是地图相关功能不可用（编辑器会走离线模式）。

## 2. 申请高德 Key

1. 打开 <https://lbs.amap.com> → 控制台 → 应用管理 → 创建应用。
2. **Android 平台 Key**：包名填 `com.ghostrun.app`，SHA1 填你的签名证书指纹（见第 3 节）。填进 `AMAP_KEY`。
3. **Web 端（JS API）Key**：创建后拿到 Key 与「安全密钥 securityJsCode」。分别填进 `AMAP_WEB_KEY`、`AMAP_WEB_SECURITY_CODE`。

高德 Key 绑定包名 + SHA1；同一台机器上换签名必须去控制台更新，否则地图会拒绝加载。

## 3. 签名与 SHA1

默认签名文件路径 `keystore/ghostrun.jks`（debug 与 release 共用），由 `app/build.gradle.kts` 里名为 `ghost` 的 `signingConfig` 引用。
keystore 不入库，clone 后需要：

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
- 如果需要免 Key 直接跑的安装包，另外单独发 APK（不要放进仓库：APK 里会烧进构建者的高德 Key）。

## 5. 如果 Key 泄漏了

1. 立刻去高德控制台**删除**该 Key 并新建一个；
2. 更新本机 `local.properties`；
3. 如果泄漏来自仓库历史，需要用 `git filter-repo` 重写历史后再强推（注意通知所有协作者重新 clone）。
