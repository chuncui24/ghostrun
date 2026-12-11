# 开源发布前检查清单（OPEN-SOURCE-CHECKLIST）

> 2026-12-10 更新：**本项目不上架任何商店**（小工具，仅在 GitHub Release 分发）。
> 据此把清单分成**必做**与**可选**两档；历史重写属于可选（理由见下）。

---

## 必做（低成本，覆盖绝大部分风险）

### 1. 工作树移除凭证（2026-12-10 已完成）

- 已 `git rm --cached keystore/ghostrun.jks keystore/ghostrun.properties`
- 已恢复 `.gitignore`：`keystore/`、`*.jks` 整体忽略，私有阶段白名单已删
- `app/build.gradle.kts` 保持「找不到 keystore → 产出 unsigned 包」，fork 者自备

### 2. 更换签名 key

原 `ghostrun.jks` 是项目初始随机生成的，已进过历史 → **视为失效**。开源后用新 key 发版：

```bash
keytool -genkeypair -v -keystore keystore/ghostrun.jks -alias ghostrun \
  -keyalg RSA -keysize 4096 -validity 10000
```

- 新口令只放本机 `local.properties`，**永不入库**
- 不上架 ⇒ 签名变化不影响商店升级；用户卸旧装新即可

### 3. 轮换高德 Key

私有阶段 Key 可能随 CI 产物 / 日志外泄。到高德控制台**重建** Web Key 与 `securityJsCode`，
旧 Key 删除。App 侧由 `AmapRuntimeConfig` 运行时读取，不依赖 BuildConfig；fork 者自填。

### 4. README 声明

- 声明**官方包唯一来源是本仓库 Releases**
- 说明历史上出现过早期开发用签名（已停用），请勿用于正式分发

### 5. 转 public 后核对主分支保护

- ruleset 生效（Require PR）；若设置 required status checks，需注意 `android-build.yml` / `desktop-build.yml` 使用路径过滤（纯文档 PR 不会触发构建 check）
- `README` / `AGENTS.md` §1 已恢复「keystore 绝不入库」措辞

---

## 可选（高风险 / 高成本，评估后不执行）

### 历史重写（git filter-repo / orphan 重建）

**为什么可选**：签名私钥的威胁模型是「别人用同一签名发布冒牌 `com.ghostrun.app`」。
本项目前提是：

- **不上架任何商店**，用户只从本仓库 Release 下载 → 冒牌包没有分发入口
- Key 是**项目初始随机生成**，不绑实名、不绑账号权益
- 攻击者拿到旧私钥，最坏情况是签一个假 APK，但**没有渠道让人装到**

因此旧 commit 里能下载到 `.jks` 一事，**可利用性极低**；而历史重写要付出：

- 丢弃 263 个 commit（协作者贡献记录一并消失）
- 39 个远端分支 + 19 个 tag 要清理或重推
- 全员重新 clone、force-push 不可逆风险

**结论：不重写**。若将来要上架商店或改变分发方式，再回头执行（届时见下方保留的原流程）。

### （仅当决定重写时）原流程要点

1. `git filter-repo --path keystore/ghostrun.jks --path keystore/ghostrun.properties --invert-paths --force`
2. 重新加 remote 后 `git push --force-with-lease origin --all` + `--tags`
3. 向 GitHub Support 提交清除未引用对象 / 缓存请求
4. 全员重新 clone

---

## 终检

- [x] 工作树无 `keystore/` 跟踪文件；`.gitignore` 红线已恢复
- [x] 新签名 key 已生成（口令不入库）—— 已配 GitHub Secrets（`KEYSTORE_B64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`），通过环境变量传入（不再写入 `local.properties`）
- [x] 打包与发布安全门禁：桌面端与 CI 已拦截 `local.properties`、`*.jks`、开发轨迹与 `config.js`
- [ ] 高德 Web Key / securityJsCode 已轮换（高德控制台重建并更新仓库 Secrets）
- [x] README 已加「官方包唯一来源 + 早期签名已停用」声明
- [ ] 转 public 后主分支保护已核对
- [ ] （可选）历史重写：**本次不执行**，理由如上
- [x] `android-build.yml` / `desktop-build.yml` 的 PR/push 自动触发与单测门禁已恢复
