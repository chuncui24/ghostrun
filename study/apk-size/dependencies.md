# GhostRun Android APK 体积依赖分析

分析对象：app-m3e-debug.apk 130.56 MB / app-miuix-debug.apk 133.92 MB（app/build/outputs/apk/*/debug/，AAR/ZIP 条目实测）。
标注来源：【F=构建文件行号】【G=Gradle 输出摘要】【A=AAR/JAR 条目实测】

## 构建依赖
- 高德合包：com.amap.api:3dmap-location-search:11.3.100_loc11.3.101_sea9.8.1【F gradle/libs.versions.toml:53；F app/build.gradle.kts:100】
- Miuix：top.yukonga.miuix.kmp:miuix-ui-android:0.9.4，仅 miuixImplementation【F app/build.gradle.kts:90】
- Compose：BOM 2026.11.01 + ui / ui-graphics / ui-tooling-preview / material3 1.5.0 / material-icons-extended【F toml:14-15,36-42；F app/build.gradle.kts:81-87】
- AndroidX：core-ktx 1.19.1、activity-compose 1.13.0、lifecycle 2.11.1【F toml:17-19,29-33；F app/build.gradle.kts:93-97】
- 测试：junit 4.13.2、kotlin-test-junit 仅 testImplementation/testRuntimeOnly【F app/build.gradle.kts:102-104】
- release 关闭混淆：isMinifyEnabled=false，未配置 shrinkResources【F app/build.gradle.kts:49】
- Gradle 依赖查询卡点：build.cmd :app:dependencies 两次导出未在时限内产出结果（后台任务已按要求停止，未反复重试），完整的过滤依赖树【G=未获得】，本报告的依赖归属改由缓存归档与 APK 条目反推。

## 体积来源（按 APK 内实测排序，来源【A】）
1. 高德 native .so：56.76 MB（STORED 未压缩）
   libAMapSDK_MAP_v11_3_100.so arm64-v8a 32.90 + armeabi-v7a 22.48；libapssdk.so 0.82+0.53；合计 56.73 MB 来自高德 jar（jar 内 .so 56.73 MB，压缩后 23.96 MB）。
   同 jar 另含 assets 约 8.4 MB（res.zip 2.50、.data 3.26、.png 2.13）与 classes 7.33 MB（2983 个 class）。来源：AAR/JAR 条目 3dmap-location-search-…jar。
2. dex：约 65 MB 未压缩且 STORED。最大头是 material-icons-extended（AAR 34.07 MB / classes.jar 35.69 MB【A material-icons-extended-release.aar】；dex 中 androidx/compose/material/icons 字符串 56983 处【A dex 标记】）。classes.dex 40.50 + classes12 16.67 + classes13 7.49 MB。
3. Miuix 0.9.4 额外带入：AAR 磁盘合计约 1.9 MB（miuix-ui 1.81、core 0.01、squircle 0.05、shader 0.01）【A】；实测 miuix flavor 的 classes13.dex 从 7.49 → 10.83 MB，即约 +3.3 MB dex，APK 净增 3.36 MB【A app-miuix-debug.apk vs app-m3e-debug.apk】。
4. material3 1.5.0：AAR 4.55 MB（classes.jar 4.45 + res 0.77）【A material3.aar】，正常必要开销。
5. Compose BOM 是否重复带入大量 runtime：未确认（Gradle 查询未产出；缓存中同时存在 androidx.compose.* 1.13.0 与 org.jetbrains.compose.* 1.12.0 两套 AAR，但 org.jetbrains.* 组是否进入本 app runtime 无输出可证【G=未获得】）。
6. debug 是否含 test / kotlin reflection：junit、kotlin-test 仅 test 配置【F:102-104】，dex 中无 org/junit、kotlin/test 类标记【A dex 标记】→ 未进入 APK。kotlin/reflect 字符串 263 处但 kotlin-reflect 非显式依赖，疑似 kotlinx-coroutines-debug（DebugProbesKt.bin 已入包）→ 部分确认，未定论【A dex 标记】。
7. 未压缩 native libs：确认——lib/ 与 classes*.dex 全部 STORED【A compression method 汇总】，debug 包安装体积无 deflate 收益。

## 依赖级体积估算表
| 依赖坐标 | 是否必要 | 估算大头 | 能否裁剪 |
|---|---|---|---|
| com.amap.api:3dmap-location-search:11.3.100_loc… | 必要（地图+定位+搜索） | .so 56.7 MB + assets 8.4 MB + classes 7.3 MB | 可：分 ABI / 换 2D 或独立子包 |
| androidx.compose.material:material-icons-extended:1.7.8 | 非必要（可换 core 图标） | dex 约 20-30 MB 级 | 可：删除或 R8 摇树 |
| top.yukonga.miuix.kmp:miuix-ui-android:0.9.4（+3 传递 AAR） | PoC，仅 miuix flavor | AAR 1.9 MB / dex +3.3 MB | 可：不发 miuix flavor 即 0 |
| androidx.compose.material3:material3:1.5.0 | 必要 | AAR 4.55 MB | 不建议 |
| androidx.compose.* ui/foundation/runtime（BOM） | 必要 | 数 MB 级 dex | 不建议 |
| androidx core/activity/lifecycle | 必要 | 各 <1 MB | 不建议 |
| junit/kotlin-test | 仅测试 | 0（未入包） | 已不入包 |

## 可裁剪项
1. 高德 .so 只留 arm64-v8a（删 armeabi-v7a）：APK 立减约 23 MB（A 条目推算）。
2. 去掉 material-icons-extended：dex 立减约 20-30 MB（A 条目 + dex 标记推算）。
3. 只发 m3e flavor：避免 miuix 的 +3.3 MB。
4. debug 开启对齐/压缩或改用 release 交付：dex+so 目前 STORED，可压回约 30%+。

## 风险
- 依赖树未经 Gradle 输出确认（查询卡点），传递依赖与 BOM 重复情况可能有遗漏。
- 裁 .so ABI 会失去 32 位机型；删图标库需替换调用点（属代码改动，本次未实施）。
- 关闭 minify 的 release 同样不摇树，线上包仍会含未用类。

## 下一步（仅建议，不实施）
1. 重跑 gradle :app:dependencies --configuration m3eDebugRuntimeClasspath，过滤 com.amap|miuix|androidx.compose|material3 二次确认。
2. 评估 amap 依赖：优先 ndk abiFilters 只打 arm64-v8a；再评估 3dmap 合包换独立定位/搜索包。
3. debug/release 分策：release 开 isMinifyEnabled=true + shrinkResources=true（需 proguard 规则护高德反射调用）。
4. 移除 material-icons-extended，改用 material-icons-core。
5. 不建议拆 flavor 做体积（miuix 仅 PoC），可先不发 miuix。
