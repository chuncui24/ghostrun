// R8 版本覆盖（issue #57）
//
// 现象：:app:minifyReleaseWithR8 固定刷 70 条
//   WARNING: R8: An error occurred when parsing kotlin metadata...
//
// 根因：警告不是来自本项目的 Kotlin 2.4.21（本项目类的 metadata 是 mv=[2,4,0]，
// R8 9.1.31 的 kotlin-metadata-jvm 正好支持到 2.4.0），而是来自 miuix 0.9.5-rc05：
// 它是用 Kotlin 2.5.0 编译的（mv=[2,5,0]），R8 9.1.31 解析时逐类抛
//   IllegalArgumentException: Provided Metadata instance has version 2.5.0,
//   while maximum supported version is 2.4.0.
// 加 --info 才能看到这条带类名的 INFO 诊断，默认控制台只有 70 条无类名的 WARNING。
//
// AGP 9.1.1 把 R8 9.1.31 直接 shade 进 builder，没有 android.r8.version / SettingsR8 这类 DSL
// （android.r8.version 实测无效），所以只能把独立 R8 放到 buildscript classpath 上覆盖内置版本。
// R8 9.2.x / 9.3.x 仍只支持 2.4.0，9.4.38 起支持 2.5.0；这里取 9.4.38（离 AGP 9.1 最近的可用版本）。
//
// 校验：app/build/outputs/mapping/release/mapping.txt 头部应为
//   # compiler: R8
//   # compiler_version: 9.4.38
// 若未来 AGP 自带的 R8 已支持 Kotlin 2.5（或升级到有 SettingsR8 的 AGP），删掉这段 buildscript 即可。
buildscript {
    repositories {
        // 与 settings.gradle.kts 保持同样的镜像优先顺序：国内直连 google() 不可靠。
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools:r8:9.4.38")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}
