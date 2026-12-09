# 开源发布前检查清单（OPEN-SOURCE-CHECKLIST）

> **本仓库目前是私有库。** 私有阶段为了方便本机 / CI / 协作方零配置构建，
> 临时把签名 keystore（`keystore/ghostrun.jks`）和它的口令文件（`keystore/ghostrun.properties`）
> 一起纳入了版本库。**这一步违反了常规红线，是临时的**。
>
> 一旦要开源（把仓库设为 public、或分发源码），**必须**按本清单逐条执行，
> 否则等于公开你的签名私钥。

---

## 0. 先想清楚：这是「私钥」，不是普通文件

- `keystore/ghostrun.jks` 是 **签名私钥**。它进过 git，就算后来 `git rm` 删了，
  **历史每个 commit 的快照里仍然有它**，在 GitHub 上可以直接按老 commit 哈希下载，
  fork / 缓存 / 搜索引擎也可能留副本。所以：
  - **「删文件」≠「抹掉」**。必须**重写 git 历史**（第 2 节）。
  - **重写历史也只减少扩散，不能保证彻底消失**（GitHub 侧还要清缓存，见第 3 节；别人已 clone 的副本你管不到）。
  - 因此真正的底线是：**开源前把签名 key 换掉**（第 4 节）。旧 key 一旦进过公共仓库，就当它已泄露。

## 1. 立即从工作树移除凭证

```bash
git rm -r --cached keystore/ghostrun.jks keystore/ghostrun.properties
# 若整个 keystore/ 都要清：
git rm -r --cached keystore/
```

恢复 `.gitignore` 里的原始红线（去掉「私有阶段例外」的白名单，恢复 `keystore/` 整体忽略），
并把 `app/build.gradle.kts` 的签名逻辑保持「找不到 keystore 时回退默认关键」即可，
让 fork 者自己放 `keystore/ghostrun.jks`。

> 注意：`git rm --cached` 只改当前快照，**历史仍在**。继续第 2 节。

## 2. 重写 git 历史（两种做法，二选一）

### 方案 A（推荐，最干净）：孤儿分支重建，丢掉全部历史

适用于「历史里到处都有凭证、懒得精修」。代价是丢弃全部 commit 历史。

```bash
git checkout --orphan clean-main
git rm -r --cached keystore/            # 确保不在新树里
git add -A
git commit -m "chore: clean initial import (no credentials)"
git branch -M clean-main main
git push --force-with-lease origin main
```

### 方案 B（保留历史）：用 git-filter-repo 精确抠掉路径

```bash
pip install git-filter-repo
git filter-repo --path keystore/ghostrun.jks --path keystore/ghostrun.properties --invert-paths
# 重写后远端会变，需重新加 remote 再强推：
git remote add origin <仓库地址>
git push --force-with-lease origin --all
git push --force-with-lease origin --tags
```

> 说明：`filter-repo` 会改写**所有** commit 的哈希。重写后，任何基于旧历史的本地 clone / 分支都会冲突，
> 协作者必须重新 clone。私有单人库这点代价可接受。

> 原生替代（不装 filter-repo）：`git filter-branch --force --index-filter \
>   'git rm --cached --ignore-unmatch keystore/ghostrun.jks keystore/ghostrun.properties' --prune-empty --tag-name-filter cat -- --all`

## 3. 让 GitHub 清掉旧对象缓存（不可省）

`git push --force` 后，被丢弃的 commit 对象在 GitHub 服务器上**不会立即删除**，
在一段时间内仍可能通过 `https://github.com/<owner>/<repo>/commit/<旧哈希>` 访问，CDN 也可能缓存。

1. 打开 GitHub Support：<https://support.github.com/contact>（选 Git / removing data）。
2. 说明：「仓库历史中含已泄露的签名私钥，已用 filter-repo / orphan 重写并 force-push，
   请求**清除未引用的对象和缓存**（garbage collect unreachable objects / purge cached views）」。
3. 等待确认。期间旧 commit URL 仍可能可达，**所以第 4 节换 key 不能等**。

> 补充：GitHub 的「secret scanning」若提示你已泄露的 key，会主动通知；可到
> Settings → Code security and analysis 检查。

## 4. 更换签名 key（真正的防线，必做）

旧 keystore 进过仓库历史 = 已视为泄露。开源前必须换一把**全新**的：

```bash
keytool -genkeypair -v -keystore keystore/ghostrun.jks -alias ghostrun \
  -keyalg RSA -keysize 4096 -validity 10000   # 用强口令，不要再用 ghostrun
keytool -list -v -keystore keystore/ghostrun.jks -alias ghostrun | grep SHA1
```

- 新口令放进**你自己的** `local.properties`（永不入库），或重新建 `keystore/ghostrun.properties` 但**不要再提交它**。
- 高德控制台把 Android Key 的 SHA1 绑定改成新 keystore 的指纹；如有必要**删除旧的高德 Key 重建**。
- 如果你曾用这把旧 keystore 发布过正式包/上架，换 key 会影响升级覆盖安装——开源场景一般无所谓，
  但要意识到签名变化后旧版本无法被新签名包覆盖安装，需要卸载重装。

## 5. 关闭 / 改造 CI

- 当前 `.github/workflows/android-build.yml` 会用仓库内 keystore 给 Release APK 签名；`.github/workflows/desktop-build.yml` 不依赖 keystore。
  开源后 keystore 被删，`:app:assembleRelease` 会因 `storeFile` 不存在而失败。做法二选一：
  - **改 workflow**：无 keystore 时降级为只跑 `:core:manualTest` + `:app:assembleDebug`（debug 走默认签名），或直接跳过签名步骤；
  - **让 fork 者提供 secret**：在仓库 Settings → Secrets 配 `KEYSTORE_B64` 等，workflow 里临时还原 keystore
    （此时应改成「无 secret 时跳过签名 / assemble」）。
- Windows / Linux 编辑器打包不依赖 keystore，不受影响。
- 开源分发时，**由每个 fork 者自备 keystore 与高德 Key**（见 `local.properties.example` 与 `CREDENTIALS.md`）。

## 6. 开启主分支保护（转 public 后才会强制执行）

> 背景：**私有仓库 + Free 账号**下，GitHub **不会强制执行** ruleset / 分支保护；网页可以创建，
> 但会提示「won't be enforced on this private repository until you move to GitHub Team」；
> 用 API 直接建甚至会 403。因此**现在建只是占位**，转 public 当天规则才真正生效——届时务必回头核对配置。

- 已创建 ruleset（如 `Basic_Check`），target = `main`。
- 转 public 后**立刻**确认它生效，建议勾选：
  - ✅ **Require a pull request before merging**（核心：改 main 必须走 PR，防直接 push / 误 force-push）
  - ✅（可选）**Block force pushes**（防止再次有人强推改写历史）
  - ❌ **先不要勾 Require status checks** —— 否则纯文档 PR 因 `paths` 白名单不触发 CI，
    会永远卡在 "Expected — Waiting for status to be reported" 合不了。
    若确要强制 CI，需先让 workflow 在文档改动时上报一个 skip-success 的 check。
- 记住：**生效前（私有+Free 过渡期）这套规则拦不住人**，仍须遵守 AGENTS.md §2
  （不直接 push main、不 force-push、改动走 PR）。

## 7. 最后核对

- [ ] `git log --all --oneline` 里任何 commit 的 `git ls-tree -r <commit> | grep keystore` 都为空
- [ ] `git log --all --full-history -- keystore/ghostrun.jks` 无输出
- [ ] 已 force-push 新历史，GitHub 网页上旧 commit / blob URL 打不开
- [ ] 已向 GitHub Support 提交清缓存请求
- [ ] 已生成新 keystore、重建高德 Web 端 Key（旧 Key 删除）
- [ ] `local.properties` / `keystore/` / `*.jks` 重新回到 `.gitignore` 红线
- [ ] workflow 已改造（无 keystore 时只跑单测 / 降级 debug，或改为 secret 注入）
- [ ] **已轮换高德 Key**：CI 通过 Secrets 注入（`AMAP_WEB_KEY` / `AMAP_WEB_SECURITY_CODE` / 可选 `AMAP_WEB_SERVICE_KEY`），
      私有阶段这些 Key 会随 CI 产物（APK / 桌面端压缩包 zip、tar.gz）与构建日志分发/外泄；转公开前必须到高德控制台
      **重建/更换这些 Web 端 Key**，并更新仓库 Secrets。
- [ ] **已处理 CI Secrets**：开源后 CI 的 `secrets.AMAP_*` 在 fork 里为空（不注入），确认 workflow 空值时仍能编译；
      视情况删除或重置仓库 Secrets。
- [ ] 主分支保护 ruleset 已核对生效（Require PR；勿勾 status checks，除非已加 skip-success）
- [ ] 纯文档改动不触发编译（workflow 用 `paths` 白名单过滤，确认 `*.md`、`docs/`、`study/` 仍不在触发路径里）
- [ ] README / AGENTS.md §1 已恢复「keystore 绝不入库」的措辞
