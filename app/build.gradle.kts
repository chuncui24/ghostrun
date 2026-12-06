import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

plugins {
    // AGP 9 内置 Kotlin，不再需要单独的 kotlin-android 插件。
    // 但 Compose 编译插件仍需显式声明。
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 版本号：每次发布把 minor 递增（0.1 → 0.2 → …），versionCode 同步 +1。
val appVersionName = "0.6.0"
val appVersionCode = 6

// 编译时间戳：写入 versionName 后缀与 BuildConfig，方便在 APK / 应用信息里辨认构建产物。
val buildTimeFull = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
val buildTimeStamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

android {
    namespace = "com.ghostrun.app"
    compileSdk = libs.versions.compileSdk.get().toInt()

    // 按 ABI 拆分，减小单包体积（AMap native 库 ~33MB/23MB）。
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = false
        }
    }

    defaultConfig {
        applicationId = "com.ghostrun.app"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
        // 把编译日期时间打进产物（应用信息里可直接看到，如 0.2.0-build.20261128-2120）
        versionNameSuffix = "-build.$buildTimeStamp"

        // 高德 Key 从 local.properties 读，不进版本库
        manifestPlaceholders["AMAP_KEY"] = localProperty("AMAP_KEY")
        // 构建信息，供应用内 / 诊断读取
        buildConfigField("String", "BUILD_TIME", "\"$buildTimeFull\"")
        buildConfigField("String", "VERSION_NAME_BASE", "\"$appVersionName\"")
    }

    // UI 主题：m3e / miuix 已合并为同一 App 内的两套可切换主题，
    // 源码分别在 app/src/main/kotlin/com/ghostrun/app/ui/{m3e,miuix}/，不再有 productFlavors。

    // signingConfigs 必须在 buildTypes 之前声明，否则 buildTypes 里引用不到。
    // 注意：AGP 9 已自动创建 debug 签名配置，这里用别的名字覆盖它。
    signingConfigs {
        create("ghost") {
            // 统一签名：debug 和 release 用同一个 keystore，
            // 这样高德 Key 绑定的 SHA1 在两个构建类型下一致。
            // 口令不写死在版本库里：从 local.properties 读 KEYSTORE_PASSWORD / KEY_ALIAS，
            // 没配就回退到默认自用值，保证本机现有配置照常构建。
            storeFile = rootProject.file("keystore/ghostrun.jks")
            storePassword = localProperty("KEYSTORE_PASSWORD").ifEmpty { "ghostrun" }
            keyAlias = localProperty("KEY_ALIAS").ifEmpty { "ghostrun" }
            keyPassword = localProperty("KEYSTORE_PASSWORD").ifEmpty { "ghostrun" }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("ghost")
        }
        debug {
            signingConfig = signingConfigs.getByName("ghost")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // 高德 3D 地图 .so 默认 STORED；开启 legacy packaging 让其在 APK 中走 ZIP 压缩。
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    // 两套 UI 同包共存：Miuix 与 Compose Material3 必须同时进入编译/运行 classpath。
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc04")

    // AndroidX
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // 高德地图：3D 地图 + 定位 + 搜索合包
    implementation(libs.amap)

    // LSPosed / libxposed modern API 102
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testRuntimeOnly(libs.junit)
}

/** 从 local.properties 读一个键，读不到返回空串。 */
fun localProperty(key: String): String {
    val f = rootProject.file("local.properties")
    if (!f.exists()) return ""
    // 不用 java.util.Properties：在 Gradle Kotlin DSL 里 `java` 会被解析成别的东西
    val prefix = "$key="
    f.readLines(Charsets.ISO_8859_1).forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith(prefix)) {
            return trimmed.removePrefix(prefix).trim()
        }
    }
    return ""
}
