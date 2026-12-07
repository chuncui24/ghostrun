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
//
// 刻意不做成 `SimpleDateFormat(...).format(Date())`：那会在配置阶段每次求值，
// 与 gradle.properties 里的 org.gradle.configuration-cache=true 冲突——
// 配置缓存要么把它当未跟踪输入复用旧值（时间戳冻结），要么每次失效全量重编。
// 现在由 build.cmd / CI 显式传 -Pghostrun.buildStamp / -Pghostrun.buildTime，
// 没传就是稳定的 "dev"，构建可复现。
val buildTimeFull = providers.gradleProperty("ghostrun.buildTime").orNull ?: "dev"
val buildTimeStamp = providers.gradleProperty("ghostrun.buildStamp").orNull ?: "dev"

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
        versionNameSuffix = if (buildTimeStamp == "dev") "" else "-build.$buildTimeStamp"

        // 只保留中文/英文资源：app 自身只有默认 values，第三方库（Compose/Miuix 等）
        // 带进来的其它语言配置统一裁掉。显式列 zh-rCN，避免只写 zh 时简体变体被过滤。
        resourceConfigurations += listOf("zh-rCN", "zh", "en")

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
            //
            // 凭证来源优先级（前者覆盖后者）：
            //   1. local.properties（本机开发，永不入库）
            //   2. keystore/ghostrun.properties（私有阶段随仓库一起，方便 CI/他人零配置；
            //      开源前删除，见 docs/OPEN-SOURCE-CHECKLIST.md）
            //   3. 默认自用值（仅本机历史遗留，最后兜底）
            storeFile = rootProject.file("keystore/ghostrun.jks")
            storePassword = propOr("KEYSTORE_PASSWORD", "ghostrun")
            keyAlias = propOr("KEY_ALIAS", "ghostrun")
            keyPassword = propOr("KEYSTORE_PASSWORD", "ghostrun")
            if (storePassword == "ghostrun" || keyAlias == "ghostrun") {
                // 兜底口令是本机历史遗留（仓库自带的临时 keystore 就是用它生成的）。
                // 不能直接删掉——删了本机就构建不出来；但必须吵一下，
                // 免得「忘了配 secret」变成静默用弱口令签出正式包。
                logger.warn(
                    "[GhostRun] 签名凭证走的是 fallback 口令/别名（ghostrun）。" +
                        "正式发布前请在 local.properties 配 KEYSTORE_PASSWORD / KEY_ALIAS，" +
                        "并按 docs/OPEN-SOURCE-CHECKLIST.md 移除入库的 keystore。",
                )
            }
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
        // miuix-nav 的 NavEntryBuilder.entry 是 inline 函数，且 miuix 全家桶的 class 文件是
        // major 65（Java 21）。JVM target 17 时内联它的字节码会报
        // INLINE_FROM_HIGHER_PLATFORM，只能把 app 模块抬到 21（core/editor 不受影响）。
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // 依赖的版本标记文件和 kotlinx-coroutines 调试探针不参与运行，直接排除。
        resources.excludes += "META-INF/*.version"
        resources.excludes += "DebugProbesKt.bin"
        // 高德 3D 地图 .so 默认 STORED；开启 legacy packaging 让其在 APK 中走 ZIP 压缩。
        jniLibs {
            useLegacyPackaging = true
        }
        // classes.dex 默认 STORED；压缩后 APK 更小，代价是安装时解压、冷启动略慢。
        dex {
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(project(":core")) {
        // :core 是 JVM 模块，org.json 只为桌面端运行时准备；Android 平台自带 org.json，
        // 不排除会把这个 jar 的 6 个类当作程序类打进 dex。
        exclude(group = "org.json", module = "json")
    }

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    // 两套 UI 同包共存：Miuix 与 Compose Material3 必须同时进入编译/运行 classpath。
    // preference 提供官方 SliderPreference / SwitchPreference / OverlayDropdownPreference；
    // glass 提供 OS4 玻璃材质组件（底栏用 GlassNavigationBar）。
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:0.9.5-rc05")
    // miuix-nav：NavDisplay + NavTransitions 取代手写 AnimatedContent / PredictiveBackHandler。
    implementation("top.yukonga.miuix.kmp:miuix-nav-android:0.9.5-rc05")
    // Miuix 官方 Symbol 图标（Undo / Delete 等），与 Miuix 组件同版本。
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:0.9.5-rc05")

    // COUI-Kit：第三套界面（ColorOS 17 风格）。与 Miuix / MD3E 同包共存，
    // 只在 AppUiTheme.COUI 下走 COUI 原语，不替换 Material3 的全局策略。
    implementation(libs.coui)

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

/**
 * 按优先级读一个构建属性：
 *   1. local.properties
 *   2. keystore/ghostrun.properties（私有阶段随仓库放的临时凭证文件）
 *   3. fallback
 * 用于签名口令/别名，保证「本机零改、CI 零 secret」都能构建。
 */
fun propOr(key: String, fallback: String): String =
    localProperty(key).ifEmpty { keystoreProperty(key) }.ifEmpty { fallback }

/** 从 keystore/ghostrun.properties 读一个键，读不到返回空串。 */
fun keystoreProperty(key: String): String {
    val f = rootProject.file("keystore/ghostrun.properties")
    if (!f.exists()) return ""
    val prefix = "$key="
    f.readLines(Charsets.ISO_8859_1).forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith(prefix)) {
            return trimmed.removePrefix(prefix).trim()
        }
    }
    return ""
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
