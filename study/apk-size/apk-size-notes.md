# GhostRun APK 包体排查笔记（只排查，不改代码）

> 日期：2026-11-21
> 用户已确认 UI 方向转向 Miuix，但在继续迁移前先暂停代码实现，排查包体过大。
> 分析方法：Python zipfile 读取 APK 条目；本机无 aapt2/apkanalyzer/zipinfo。
> 详细报告：`study/apk-size/anatomy.md`、`study/apk-size/dependencies.md`。

---

## 1. 结论一句话

**包体大不是 Miuix 导致的，而是高德地图 native .so（55.4 MB）+ 未裁剪 dex（65–69 MB）两项占了约 90%。**

---

## 2. 实测包体

| APK | 大小 | 说明 |
|---|---|---|
| `app-m3e-debug.apk` | 136,905,224 B（130.56 MB） | 当前 Material3 flavor |
| `app-miuix-debug.apk` | 140,428,009 B（133.92 MB） | Miuix PoC flavor |

### 2.1 体积构成

| 类别 | m3e | miuix | 备注 |
|---|---:|---:|---|
| dex（13 个） | 65.19 MB | 68.56 MB | 测量为 STORED 未压缩 |
| native `.so`（8 个） | 56.76 MB | 56.76 MB | 两包逐字节相同 |
| assets | 7.97 MB 压缩后 | 7.97 MB | 主要是高德地图资源 |
| resources | 0.49 MB | 0.49 MB | 正常 |
| META-INF / 其他 | 0.03 MB | 0.03 MB | 正常 |

---

## 3. 最大贡献项

### 3.1 高德 native 库

| 文件 | ABI | 大小 |
|---|---|---:|
| `libAMapSDK_MAP_v11_3_100.so` | arm64-v8a | 34,494,320 B |
| `libAMapSDK_MAP_v11_3_100.so` | armeabi-v7a | 23,573,576 B |
| `libapssdk.so` | arm64-v8a + v7a | 1,413,788 B |
| `libandroidx.graphics.path.so` | 4 个 ABI | 35,592 B |

两个 `libAMapSDK_MAP` 合计 **58,067,896 B（55.4 MB）**，占 APK **42.4%**，占 native **97.6%**。

这是包体问题的第一优先级。

### 3.2 dex / 图标库

- `androidx.compose.material:material-icons-extended` 的 AAR 约 **34.07 MB**，classes.jar 约 **35.69 MB**。
- dex 字节流中 `androidx/compose/material/icons` 字符串标记约 **56,983 处**。
- 这是 dex 大头的最大来源；如果后续要压包，这是第二优先级。

### 3.3 Miuix 的影响

| 对比 | 结果 |
|---|---|
| Miuix flavor - m3e flavor | **+3,522,785 B（约 3.36 MB）** |
| 增量来源 | 几乎全是 dex |
| native / assets / resources | 两包相同 |
| 占比 | 约 +2.6% |

**结论：Miuix 不是包体大的主因。**

---

## 4. Debug 包为什么大（有证据的部分）

| 证据 | 说明 |
|---|---|
| 文件名 `*-debug.apk` | 当前分析对象是 debug 变体 |
| release `isMinifyEnabled=false` | 没有 R8 摇树 |
| 未配置 shrinkResources | 未做资源裁剪 |
| dex 条目 STORED | 实测未压缩 |
| native `.so` 条目 STORED | 实测未压缩；这是 Android native 常见打包方式，不单独等同于“未 strip” |

注意：本次**没有做 ELF 符号表解析**，所以不下结论说 native 一定未 strip。

---

## 5. 后续裁剪策略（只建议，未实施）

| 优先级 | 动作 | 预估收益 | 风险 |
|---|---|---:|---|
| P0 | 高德 `.so` 只保留 `arm64-v8a`，删 `armeabi-v7a` | 约省 23 MB | 失去 32 位机型支持 |
| P0 | 评估 `3dmap-location-search` 合包是否能换成更小的定位/搜索子包 | 可能省 10–30 MB | 地图功能可能变化，需要验证 |
| P1 | 去掉 `material-icons-extended`，改用核心图标或自有图标 | dex 约省 20–30 MB | 需要替换部分 icon 调用 |
| P1 | release 开启 `isMinifyEnabled=true` + `shrinkResources=true` | 明显缩小 dex/resources | 需要 proguard 规则保护高德反射调用 |
| P2 | 只发 m3e 或只发 miuix，不同时交付 | 约省 3.3 MB | 无功能影响，但失去双 UI 对比 |
| P2 | 检查 `assets/map_assets` / `icons_assets` 是否有可删冗余 | 数百 KB 到数 MB | 需确认地图依赖 |

### 不建议现在做

- 直接压缩 `.so`：Android 对 native 库的存储方式有平台约束，不能只靠改 ZIP 压缩方式解决。
- 在没有替换 icon 调用前直接删 `material-icons-extended`：会编译失败。
- 用“删 flavor”来解释包体问题：Miuix 只贡献 3.36 MB，不是主因。

---

## 6. 尚未确认项

- Gradle 完整 runtime 依赖树查询两次超时，Compose BOM 是否重复带入完整 runtime **未确认**。
- `kotlin/reflect` 字符串存在，疑似 `kotlinx-coroutines-debug` 带入，未定论。
- native `.so` 是否 strip 过：本次没有 ELF 分析。

---

## 7. 建议的下一步顺序

1. **先只做 ABI 裁剪**：验证只保留 arm64-v8a 后的包体和真机运行。
2. **再做图标库替换**：把 `material-icons-extended` 逐步替换成 core 或自有图标。
3. **最后做 release R8 / shrinkResources**：需要先准备高德 proguard 规则。
4. Miuix 迁移继续，但不要把“包体大”归因给 Miuix。
