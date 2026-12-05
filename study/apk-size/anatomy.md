# GhostRun Android APK 体积解剖报告（anatomy.md）

分析对象（均存在，未修改任何文件）：
- A = `D:/Agent_All/DSH_Tinker_折腾/app/build/outputs/apk/m3e/debug/app-m3e-debug.apk`
- B = `D:/Agent_All/DSH_Tinker_折腾/app/build/outputs/apk/miuix/debug/app-miuix-debug.apk`
工具：Python 3.11 `zipfile` 读取每个 zip entry 的 compress_size / file_size / compress_type（aapt2、apkanalyzer、zipinfo 本机均不可用，`command -v` 无输出）。
所有条目大小均为 zip entry 原始数据；"STORED" 表示该条目未压缩（compress_size == file_size）。

## 总览

| 指标 | A (m3e) | B (miuix) | 来源 |
|---|---|---|---|
| APK 文件大小 | 136,905,224 B（130.56 MB） | 140,428,009 B（133.92 MB） | APK 文件路径 os.stat |
| 条目数 | 353 | 354 | zipfile infolist |
| dex（13 个） | 68,353,912 B（65.19 MB，STORED） | 71,886,368 B（68.56 MB，STORED） | 条目 classes*.dex |
| native .so（8 个） | 59,517,276 B（56.76 MB，全部 STORED） | 59,517,276 B（56.76 MB，相同） | 条目 lib/**/*.so |
| assets（216 个） | 8,863,805 B 存储 / 8,360,034 B 压缩 | 完全相同 | 条目 assets/* |
| resources（40 个） | 524,971 B（0.50 MB，含 resources.arsc 501,320） | 完全相同 | 条目 res/*, resources.arsc |
| META-INF + 其他 | 115,235 B | 116,241 B | 条目 META-INF/* 等 |

体积排名（A）：dex 65.19 MB > native 56.76 MB > assets 7.97 MB(压缩) > resources 0.49 MB > 其他 0.07 MB。
B 排名相同，仅 dex 增至 68.56 MB。

## 最大条目（两包前 30，按压缩后大小；顺序一致，仅 dex 条目大小不同）

| # | 条目 | 类别 | A 大小(B) | B 大小(B) |
|---|---|---|---|---|
| 1 | classes.dex | dex | 42,472,248 | 42,472,248 |
| 2 | lib/arm64-v8a/libAMapSDK_MAP_v11_3_100.so | native | 34,494,320 | 34,494,320 |
| 3 | lib/armeabi-v7a/libAMapSDK_MAP_v11_3_100.so | native | 23,573,576 | 23,573,576 |
| 4 | classes12.dex | dex | 17,475,568 | 17,490,452 |
| 5 | classes13.dex | dex | 7,850,964 | 11,356,348 |
| 6 | assets/ae/res.zip | assets | 2,606,625 | 2,606,625 |
| 7 | lib/arm64-v8a/libapssdk.so | native | 858,944 | 858,944 |
| 8 | assets/map_assets/icons_41_26_1783591360.data | assets | 697,628 | 697,628 |
| 9 | lib/armeabi-v7a/libapssdk.so | native | 554,844 | 554,844 |
| 10 | assets/amap_resource1_0_0.png | assets | 541,484 | 541,484 |
| 11 | resources.arsc | resources | 501,320 | 501,320 |
| 12 | classes6.dex | dex | 344,012 | 353,096 |
| 13 | assets/map_assets/style-for-custom_..._25_...data | assets | 340,713 | 340,713 |
| 14 | assets/map_assets/VM3DRes/icons_40_26_...data | assets | 248,539 | 248,539 |
| 15 | assets/icons_assets/icons_20006_26_...png | assets | 167,039 | 167,039 |
| 16 | assets/icons_assets/icons_10005_26_...png | assets | 128,103 | 128,103 |
| 17 | assets/map_assets/icons_5_26_...data | assets | 123,201 | 123,201 |
| 18 | assets/map_assets/style_X_MainStd_Std_N_s_26_...data | assets | 123,191 | 123,191 |
| 19 | assets/map_assets/style_X_MainStd_Std_D_s_26_...data | assets | 122,158 | 122,158 |
| 20 | assets/icons_assets/icons_10002_26_...png | assets | 112,069 | 112,069 |
| 21 | assets/icons_assets/icons_10006_26_...png | assets | 105,840 | 105,840 |
| 22 | assets/map_assets/style_X_MainPub_Pub_D_s_26_...data | assets | 103,523 | 103,523 |
| 23 | assets/icons_assets/icons_10004_26_...png | assets | 101,422 | 101,422 |
| 24 | assets/icons_assets/icons_10003_26_...png | assets | 93,853 | 93,853 |
| 25 | assets/icons_assets/icons_30000_26_...png | assets | 92,258 | 92,258 |
| 26 | assets/map_assets/style_X_MainPub_Pub_N_s_26_...data | assets | 90,136 | 90,136 |
| 27 | assets/icons_assets/icons_10001_26_...png | assets | 88,702 | 88,702 |
| 28 | assets/map_assets/icons_30000_26_...data | assets | 87,530 | 87,530 |
| 29 | assets/icons_assets/icons_10000_26_...png | assets | 84,129 | 84,129 |
| 30 | assets/map_assets/VM3DRes/cross_bk_grass_day.png | assets | 83,899 | 83,899 |

类别汇总（A / B，压缩后）：native 56.76 MB / 56.76 MB；dex 65.19 / 68.56 MB；assets 7.97 / 7.97 MB；resources 0.49 / 0.49 MB；其他（META-INF 等）0.03 / 0.03 MB。
关键观察：dex 与 .so 条目全部 STORED（未压缩），assets/resources 才走 DEFLATE —— 来源：entry compress_type/compress_size == file_size。

## native 分析

| 文件 | 位置 | 大小(B) | 占比 |
|---|---|---|---|
| libAMapSDK_MAP_v11_3_100.so | arm64-v8a + armeabi-v7a（两包均有） | 58,067,896 合计 | APK 的 42.4%；native 的 97.6% |
| libapssdk.so | arm64-v8a + armeabi-v7a（两包均有） | 1,413,788 合计 | APK 的 1.0% |
| libandroidx.graphics.path.so | arm64 / v7a / x86 / x86_64 四份 | 35,592 合计 | <0.03% |

- 三个目标文件全部**存在**；两包 native 完全一致（8 条目，59,517,276 B）。
- Compose/Miuix 相关的"文件条目"只有 META-INF/*.version 标记（7 B/个，共 27(A)/28(B) 条）；Compose 与 Miuix 的本体都在 dex 里：classes.dex 含 `androidx/compose` 字符串引用 110,675 处（A、B 完全相同的 42,472,248 B）；miuix 引用仅出现在 B：classes13.dex 4,437 处、classes6.dex 20 处、classes5.dex 8 处（A 均为 0）。来源：dex 字节流 grep 计数。

## m3e vs miuix

- 差值：140,428,009 − 136,905,224 = **3,522,785 B ≈ 3.36 MB**。
- 差异几乎全部来自 dex：classes13 +3,505,384、classes12 +14,884、classes6 +9,084、classes5 +3,104（合计 +3,532,456 B）；native/assets/resources 逐字节相同。
- 结论：**Miuix 本身让包体增大约 3.4 MB（+2.6%），且是未混淆 debug dex 里的纯 Java/Kotlin 代码增量**；A 包 dex 中 miuix 引用为 0，说明 m3e 变体确实未打入 Miuix。来源：两 APK 同名条目 file_size 对比 + dex 标记计数。

## 结论与建议

- **最大贡献项**：高德地图 SDK 原生库 libAMapSDK_MAP_v11_3_100.so（55.4 MB，占 APK 42.4%），其次是未压缩的 dex（65–69 MB，占 48–49%）。
- debug 包大的证据（只写有证据的）：① 文件名 `*-debug.apk` 为 debug 变体；② dex 共 13 个、classes.dex 单个 42.5 MB 且含 11 万+ Compose 引用，条目 STORED 未压缩；③ .so 条目 56.76 MB 全部 STORED、未见任何压缩/裁剪痕迹（本次未做 ELF 符号表解析，"未 strip"无直接证据，不下结论）。
- 下一步裁剪建议（仅建议，不实施）：1) 按 ABI 拆分/裁剪 AMap .so（只保留 arm64-v8a 可省约 22 MB）；2) 对 debug dex 启用压缩或改用 release/R8 变体验证；3) 清理 assets/map_assets、icons_assets 冗余资源（前 30 大条目中 assets 占 19 席）；4) 移除未使用的 x86/x86_64 graphics.path 与 apssdk 冗余 ABI。
