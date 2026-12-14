plugins {
    alias(libs.plugins.kotlin.jvm)
    // Compose 编译器插件（版本 = Kotlin）。启动器 UI 用 Compose Desktop + Miuix。
    alias(libs.plugins.kotlin.compose)
    application
}

kotlin {
    jvmToolchain(21)
}

// Compose Desktop 默认带 skiko-awt-runtime-all（六套平台原生库，42MB）。
// 桌面端只跑当前系统，换成对应的单平台运行时，安装包能小 30MB 左右。
val skikoRuntime = run {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val arch = System.getProperty("os.arch").orEmpty().lowercase()
    // 个别 JDK 的 os.arch 返回 arm64 而不是 aarch64，两种都要认
    val arm64 = arch.contains("aarch64") || arch.contains("arm64")
    when {
        os.contains("win") -> if (arm64) "windows-arm64" else "windows-x64"
        os.contains("linux") -> if (arm64) "linux-arm64" else "linux-x64"
        os.contains("mac") -> if (arm64) "macos-arm64" else "macos-x64"
        else -> "windows-x64"
    }
}

dependencies {
    // 纯逻辑复用 Android 端同一套 core，避免两套实现漂移
    implementation(project(":core"))

    // JSON：Android 端自带 org.json，JVM 端需要显式引入
    implementation(libs.org.json)

    // 启动器 UI：Compose Desktop + Miuix 桌面端（与 app 端同一套组件）
    implementation(libs.compose.desktop.ui)
    implementation(libs.compose.desktop.foundation)
    implementation(libs.compose.desktop.runtime)
    implementation(libs.miuix.ui.desktop)
    implementation(libs.miuix.icons.symbol.desktop)

    // 只带当前平台的 Skiko 原生库（版本跟随 Compose 1.13.0）
    runtimeOnly("org.jetbrains.skiko:skiko-awt-runtime-$skikoRuntime:0.156.1")

    // Win11 无边框窗口的 DWM 效果（圆角 / Mica / 深色边框）只能走 Win32，JNA 调用 dwmapi
    implementation("net.java.dev.jna:jna:5.19.1")

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testRuntimeOnly(libs.junit)
}

application {
    // PR2：通用启动器（起 HTTP + 拉起系统浏览器）；HttpMode 仍可由 runHttp 单独使用
    mainClass.set("com.ghostrun.editor.LauncherKt")
}

// 不用 application 插件的 run（它的 classpath 在配置阶段取不到 Kotlin 输出），
// 自己写一个 JavaExec 任务，完全控制 classpath。
// 诊断任务：只打印配置读取结果，不启动 GUI
val diagConfig by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Prints AMap config read from local.properties."

    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile
    classpath = files(kotlinMainOut, configurations["runtimeClasspath"])
    mainClass.set("com.ghostrun.editor.DiagConfigKt")
    workingDir = rootProject.projectDir
    dependsOn(tasks.named("compileKotlin"))
}

// HTTP 模式：一个进程跑 API + 静态文件，浏览器访问 127.0.0.1:8788
val runHttp by tasks.registering(JavaExec::class) {
    group = "application"
    description = "Runs the editor as a local web app (no Tauri needed)."

    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile
    val javaMainOut = layout.buildDirectory.dir("classes/java/main").get().asFile
    val resMain = layout.buildDirectory.dir("resources/main").get().asFile

    classpath = files(kotlinMainOut, javaMainOut, resMain, configurations["runtimeClasspath"])
    mainClass.set("com.ghostrun.editor.HttpModeKt")
    workingDir = rootProject.projectDir
    dependsOn(tasks.named("compileKotlin"), tasks.named("processResources"))
}

// 通用启动器：起 HTTP + 自动打开系统浏览器（PR2）。等价于打包后双击 exe 的行为。
val runLauncher by tasks.registering(JavaExec::class) {
    group = "application"
    description = "Launches the editor with auto browser open (same as packaged launcher)."

    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile
    val javaMainOut = layout.buildDirectory.dir("classes/java/main").get().asFile
    val resMain = layout.buildDirectory.dir("resources/main").get().asFile

    classpath = files(kotlinMainOut, javaMainOut, resMain, configurations["runtimeClasspath"])
    mainClass.set("com.ghostrun.editor.LauncherKt")
    workingDir = rootProject.projectDir
    systemProperty("ghostrun.home", rootProject.projectDir.absolutePath)
    dependsOn(tasks.named("compileKotlin"), tasks.named("processResources"))
}

// Compose Desktop 1.13 在纯 Maven 解析下，org.jetbrains.* 那套旧坐标会拉回「空壳」jar（只有 META-INF、零 class），
// 真正的实现已经搬到 androidx.* 坐标，并由 org.jetbrains.compose.ui:ui-desktop 等原生产物带进来
// （androidx.compose.runtime / androidx.lifecycle / androidx.savedstate / androidx.navigationevent 的桌面产物）。
// 空壳与原生产物同名同版本（lifecycle-runtime-desktop-2.11.0.jar、runtime-desktop-1.13.0.jar 等），
// 而 installDist / jpackage 会把 classpath 平铺进同一个 lib 目录：
//   - 撞名时 Sync 直接失败（Entry ... is a duplicate）；
//   - 就算给 Sync 设 duplicatesStrategy 保留先到的那份，也可能留下空壳 —— 实测打包后启动即
//     ClassNotFoundException: androidx.lifecycle.LifecycleOwner。
// 所以从 runtimeClasspath 里排掉这四组空壳坐标（编译期 classpath 不受影响，实现在 androidx.* 那份）。
configurations.named("runtimeClasspath") {
    exclude(mapOf("group" to "org.jetbrains.compose.runtime"))
    exclude(mapOf("group" to "org.jetbrains.androidx.lifecycle"))
    exclude(mapOf("group" to "org.jetbrains.androidx.savedstate"))
    exclude(mapOf("group" to "org.jetbrains.androidx.navigationevent"))
    // 用上面按平台引入的单平台 Skiko 运行时替代
    exclude(mapOf("group" to "org.jetbrains.skiko", "module" to "skiko-awt-runtime-all"))
}

// 打包：用 JDK 自带 jpackage 出 Windows 安装包（零第三方依赖，VentoyPlugson 式）。
// 默认 app-image：editor/build/jpackage/GhostRunEditor/（内含 GhostRunEditor.exe，绿色免安装）。
// 传 -Pghostrun.jpackage.type=exe 出安装包（需要 WiX 3 的 candle/light 在 PATH 里，
//   可用 -Pghostrun.jpackage.wix=<WiX bin 目录> 指定）。
// 已知限制：jpackage 在非 ASCII 路径（如含中文目录名）下报「目标目录不可写」，
//   此类环境请设 -Pghostrun.jpackage.dest=<ASCII 目录>（-D 同样认），或在纯 ASCII 路径的检出/CI 上打包。
// ---- jpackage 用哪份 JDK（issue #107） ----
// jpackage 用它自己那份 JDK 生成 runtime：直接取 System.getProperty("java.home") 时，
// 只要 Gradle daemon 跑在 JDK25/17 上，产物 runtime 就会跟着错。这里按
// -Pghostrun.jpackage.java.home → JAVA_HOME → 当前 JVM 的顺序解析，并且只接受 21：
// 显式属性无效直接失败，环境变量/当前 JVM 不匹配则继续找，全都不是 21 就报错，
// 宁可构建失败，也不再悄悄打出一个 runtime 版本不对的包。
// 只在真正要打包的任务里解析（各任务的 doFirst/doLast），配置阶段不碰：
// 否则任何多模块命令（哪怕只跑 :core:manualTest）都会因为本机没有 JDK 21 的 jpackage 而直接失败。
val requiredJavaMajor = 21

fun javaMajorOf(home: File): String? =
    File(home, "release").takeIf { it.isFile }?.readText(Charsets.UTF_8)
        ?.let { Regex("JAVA_VERSION=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        ?.substringBefore('.')

fun jpackageExecutable(home: File): File {
    val windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    return File(home, "bin/" + if (windows) "jpackage.exe" else "jpackage")
}

fun jlinkExecutable(home: File): File {
    val windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    return File(home, "bin/" + if (windows) "jlink.exe" else "jlink")
}

fun resolveJpackageHome(): File {
    val explicit = (project.findProperty("ghostrun.jpackage.java.home") as String?)?.trim()?.takeIf { it.isNotEmpty() }
    if (explicit != null) {
        val home = File(explicit)
        val major = javaMajorOf(home)
        if (!jpackageExecutable(home).isFile) {
            throw GradleException("-Pghostrun.jpackage.java.home=$explicit 下没有 bin/jpackage")
        }
        if (major != "$requiredJavaMajor") {
            throw GradleException("-Pghostrun.jpackage.java.home 指向 JDK ${major ?: "未知"}，必须是 JDK $requiredJavaMajor：$explicit")
        }
        return home
    }
    val rejected = mutableListOf<String>()
    for (home in listOfNotNull(
        System.getenv("JAVA_HOME")?.trim()?.takeIf { it.isNotEmpty() }?.let(::File),
        File(System.getProperty("java.home")),
    )) {
        val major = javaMajorOf(home)
        if (jpackageExecutable(home).isFile && major == "$requiredJavaMajor") return home
        rejected += "${home.absolutePath}（JDK ${major ?: "未知"}）"
    }
    throw GradleException(
        "找不到 JDK $requiredJavaMajor 的 jpackage，候选：" + rejected.joinToString("；") +
            "\n请用 -Pghostrun.jpackage.java.home=<JDK$requiredJavaMajor> 指定，或让 JAVA_HOME 指向 JDK$requiredJavaMajor。",
    )
}

/** 打完检查 app-image 内置 runtime 的版本；不是 21 直接失败，避免产物悄悄带上错的 JDK。 */
fun verifyPackagedRuntime(appDir: File, home: File) {
    val text = File(appDir, "runtime/release").takeIf { it.isFile }?.readText(Charsets.UTF_8).orEmpty()
    val version = Regex("JAVA_VERSION=\"([^\"]+)\"").find(text)?.groupValues?.get(1)
    if (version?.substringBefore('.') != "$requiredJavaMajor") {
        throw GradleException(
            "app-image 的 runtime 是 JDK ${version ?: "未知"}，要求 JDK $requiredJavaMajor；" +
                "jpackage 来自 ${home.absolutePath}",
        )
    }
    println("app-image runtime: JDK $version（jpackage: ${home.absolutePath}）")
}

// 桌面端版本号跟随项目统一发版线（与 Android 同一个 v* tag）：
//   1. 发版时 CI 用 -Pghostrun.editor.version 注入；
//   2. 本机默认值 = 当前提交可达的最新 v* tag（gradle/version.gradle.kts）；
//   3. 没有 .git / tag 时回退脚本里的 ghostrunFallbackVersion。
// 写进 classpath 资源后，启动器窗口标题、托盘、OOBE、/api/info 与备份里的 appVersion
// 都从这一处读，不再各自写死。
apply(from = rootProject.file("gradle/version.gradle.kts"))
val localEditorVersion = extra["ghostrunLocalVersionCore"] as String
val resolvedEditorVersion =
    (project.findProperty("ghostrun.editor.version") as String?)?.takeIf { it.isNotBlank() }
        ?: localEditorVersion

val generatedVersionDir = layout.buildDirectory.dir("generated/resources/version")

tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    // 先把要用的值算成局部变量：doFirst 里再碰脚本成员就会把脚本对象一起带进动作里，
    // 配置缓存拒绝序列化它（"cannot serialize Gradle script object references"）。
    val versionFile = generatedVersionDir.get().asFile.resolve("ghostrun-editor-version.properties")
    val versionText = "version=$resolvedEditorVersion\n"
    inputs.property("editorVersion", resolvedEditorVersion)
    from(generatedVersionDir)
    doFirst {
        versionFile.parentFile.mkdirs()
        versionFile.writeText(versionText, Charsets.UTF_8)
    }
}

/**
 * 裁剪内置运行时。
 *
 * jpackage 默认把整份 JDK 运行时塞进安装包，体积接近 130MB；编辑器实际只用
 * Java SE 桌面、日志、本地 HTTP 服务和 sun.misc.Unsafe（Compose/Skiko）。
 * 这里用 jlink 只保留这些模块，并去掉头文件、man page 和调试信息。
 */
val editorRuntimeModules = listOf(
    "java.base",
    "java.desktop",
    "java.instrument",
    "java.logging",
    "java.prefs",
    "java.net.http",
    // 扩展字符集（Big5 等）：本机 Temurin 21 的 GBK 落在 java.base，但别的 JDK 构建不一定，
    // 带上只多约 1MB，换来打包后不会因为缺字符集静默退回 UTF-8。
    "jdk.charsets",
    "jdk.httpserver",
    "jdk.crypto.ec",
    "jdk.unsupported",
).joinToString(",")

val editorRuntimeImage: File = layout.buildDirectory.dir("runtime/editor").get().asFile

val jlinkEditorRuntime by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds a trimmed JDK $requiredJavaMajor runtime for the desktop editor."

    notCompatibleWithConfigurationCache("jlink 任务捕获了 script 对象，无法写入配置缓存")
    inputs.property("modules", editorRuntimeModules)
    inputs.property("jdkVersion", providers.provider { javaMajorOf(resolveJpackageHome()) ?: "unknown" })
    outputs.dir(editorRuntimeImage)

    doFirst {
        val home = resolveJpackageHome()
        val jmods = File(home, "jmods")
        if (!jlinkExecutable(home).isFile) {
            throw GradleException("找不到 jlink：${jlinkExecutable(home).absolutePath}")
        }
        if (!jmods.isDirectory) {
            throw GradleException("JDK 缺少 jmods 目录，无法裁剪运行时：${jmods.absolutePath}")
        }
        // jlink 要求 --output 不存在或为空
        editorRuntimeImage.deleteRecursively()
        editorRuntimeImage.parentFile?.mkdirs()

        executable = jlinkExecutable(home).absolutePath
        args(
            "--module-path", jmods.absolutePath,
            "--add-modules", editorRuntimeModules,
            "--compress", "zip-9",
            "--strip-debug",
            "--no-header-files",
            "--no-man-pages",
            "--output", editorRuntimeImage.absolutePath,
        )
    }

    doLast {
        val text = File(editorRuntimeImage, "release").takeIf { it.isFile }?.readText(Charsets.UTF_8).orEmpty()
        val version = Regex("JAVA_VERSION=\"([^\"]+)\"").find(text)?.groupValues?.get(1)
        if (version?.substringBefore('.') != "$requiredJavaMajor") {
            throw GradleException("裁剪运行时的 JDK 版本是 ${version ?: "未知"}，要求 JDK $requiredJavaMajor")
        }
        val size = editorRuntimeImage.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        println("editor runtime: JDK $version，${size / 1024 / 1024} MB（${editorRuntimeImage.absolutePath}）")
    }
}


/**
 * 准备桌面端打包的干净输入目录：
 * 只拷贝 `editor/frontend`（排除运行期生成的 `config.js`），并清理残留 `editor/` 与 `local.properties`。
 * 严禁把 `local.properties`、签名文件或开发者测试轨迹（`editor/data`）打进发布包；
 * 高德 Web Key 由用户在首次启动引导或设置页填入。
 */
fun prepareCleanEditorAssets(projectRoot: File, libDir: File) {
    val editorLibDir = File(libDir, "editor")
    editorLibDir.deleteRecursively()
    File(libDir, "local.properties").delete()

    val frontendSrc = File(projectRoot, "editor/frontend")
    val frontendDst = File(editorLibDir, "frontend")
    if (frontendSrc.isDirectory) {
        frontendSrc.walkTopDown().forEach { srcFile ->
            val rel = srcFile.relativeTo(frontendSrc).path.replace('\\', '/')
            if (rel == "config.js") return@forEach
            val dstFile = File(frontendDst, rel)
            if (srcFile.isDirectory) {
                dstFile.mkdirs()
            } else {
                dstFile.parentFile?.mkdirs()
                srcFile.copyTo(dstFile, overwrite = true)
            }
        }
    }
}

/**
 * 打包产物敏感文件门禁：在 `--input` 准备后及 app-image 产出后校验，
 * 一旦发现 local.properties、keystore、amap/launcher.properties、
 * 运行期 config.js、开发者测试轨迹或明文凭证赋值，立即阻断打包。
 */
fun verifyNoSensitiveFiles(dir: File) {
    if (!dir.exists()) return
    val forbiddenNames = setOf(
        "local.properties",
        "local.properties.bak",
        "keystore.properties",
        "ghostrun.properties",
        "amap.properties",
        "launcher.properties",
    )
    val forbiddenExts = setOf("jks", "keystore", "p12", "pepk", "pem", "pfx", "key")
    val credentialPattern = Regex(
        "(?m)^\\s*(KEYSTORE_PASSWORD|KEY_PASSWORD|AMAP_WEB_KEY|AMAP_WEB_SECURITY_CODE)\\s*=\\s*\\S+",
    )
    val violations = mutableListOf<String>()

    dir.walkTopDown().filter { it.isFile }.forEach { f ->
        val rel = f.relativeTo(dir).path.replace('\\', '/')
        val nameLower = f.name.lowercase()
        val extLower = f.extension.lowercase()
        when {
            nameLower in forbiddenNames -> violations += "forbidden file: $rel"
            extLower in forbiddenExts -> violations += "forbidden keystore/cert: $rel"
            rel.endsWith("editor/frontend/config.js") -> violations += "forbidden runtime config: $rel"
            rel.endsWith("editor/data/config.js") -> violations += "forbidden runtime config: $rel"
            rel.contains("editor/data/tracks/") -> violations += "forbidden dev track data: $rel"
            extLower in setOf("properties", "js", "json", "txt") && f.length() <= 1024 * 1024 -> {
                val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
                if (text != null && credentialPattern.containsMatchIn(text)) {
                    violations += "forbidden credential assignment in: $rel"
                }
            }
        }
    }

    if (violations.isNotEmpty()) {
        throw GradleException(
            "打包产物包含禁止分发的敏感文件或测试数据：\n" + violations.joinToString("\n") { "  - $it" },
        )
    }
}

val packageEditor by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds the Windows app-image / installer with jpackage (zero third-party deps)."

    // doFirst/doLast 里捕获了 script 对象（destRoot/appName 等），无法序列化进配置缓存。
    // 显式声明不兼容，Gradle 会在执行该任务时自动跳过配置缓存，而不是报错退出。
    notCompatibleWithConfigurationCache("jpackage Exec 任务捕获了 script 对象，无法写入配置缓存")

    dependsOn(tasks.named("installDist"), jlinkEditorRuntime)

    val installDir = layout.buildDirectory.dir("install/editor").get().asFile
    val libDir = File(installDir, "lib")
    val defaultOut = layout.buildDirectory.dir("jpackage").get().asFile
    // 允许用 -P 或 -Dghostrun.jpackage.dest 覆盖到 ASCII 目录（注释与报错文案写的是 -D，两种都要认）
    val destProp: String? = System.getProperty("ghostrun.jpackage.dest")?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("ghostrun.jpackage.dest") as String?)?.takeIf { it.isNotBlank() }
    val destRoot: File = destProp?.let { File(it) } ?: defaultOut
    val appName = "GhostRunEditor"
    // jpackage 只接受数字版本，预发布后缀在 workflow 里会先剥掉。
    val appVersion = resolvedEditorVersion
    // app-image（默认）/ exe / msi；只有可安装类型才支持快捷方式、菜单、安装目录选择
    val packageType: String = ((project.findProperty("ghostrun.jpackage.type") as String?) ?: "app-image").lowercase()
    val installer = packageType != "app-image"
    // WiX 3 的 bin 目录（candle.exe / light.exe 所在）；不传则依赖 PATH 里的默认安装
    val wixBin: String? = (project.findProperty("ghostrun.jpackage.wix") as String?)?.takeIf { it.isNotBlank() }
    val iconFile = File(rootProject.projectDir, "editor/packaging/app-icon.ico")
    // 安装向导视觉资源：ui.wxf 覆盖 WixUI 的 banner/dialog 位图。
    // jpackage 只把模板文件拷进自己的 config 目录，不会拷额外位图，
    // 所以这里把 ui.wxf 里的 @@GR_WIX_ART@@ 替换成绝对路径再交给 --resource-dir。
    val wixResourceSrc = File(rootProject.projectDir, "editor/packaging/wix")
    val wixResourceOut = layout.buildDirectory.dir("jpackage-resource").get().asFile

    doFirst {
        val home = resolveJpackageHome()
        if (!destRoot.absolutePath.all { it.code < 128 }) {
            throw GradleException(
                "jpackage 无法在非 ASCII 路径下打包：" + destRoot.absolutePath + "\n" +
                    "请设置 -Pghostrun.jpackage.dest=<ASCII 目录>（-D 同样认）后重试，或在纯 ASCII 路径的检出/CI 上打包。",
            )
        }
        if (!iconFile.isFile) {
            throw GradleException("缺少应用图标：" + iconFile.absolutePath)
        }
        // 准备 --input 目录：只拷贝干净的前端资源（排除运行期 config.js），并检查输入门禁
        prepareCleanEditorAssets(rootProject.projectDir, libDir)
        verifyNoSensitiveFiles(libDir)
        // 生成安装器资源目录（仅安装包需要）
        if (installer && wixResourceSrc.isDirectory) {
            wixResourceOut.deleteRecursively()
            wixResourceOut.mkdirs()
            val artAbs = wixResourceSrc.absolutePath.replace('\\', '/')
            val iconAbs = iconFile.absolutePath.replace('\\', '/')
            wixResourceSrc.listFiles()?.forEach { f ->
                when {
                    f.name == "ui.wxf" ->
                        File(wixResourceOut, "ui.wxf").writeText(
                            f.readText().replace("@@GR_WIX_ART@@", artAbs),
                        )
                    // main.wxs 覆盖 jpackage 默认模板：ARP（应用和功能）图标改成真正的 .ico。
                    // 默认模板会把启动器 exe 塞进 Icon 表，Windows 取不出图标，卸载项就成了系统默认图标。
                    f.name == "main.wxs" ->
                        File(wixResourceOut, "main.wxs").writeText(
                            f.readText().replace("@@GR_APP_ICON@@", iconAbs),
                        )
                    f.extension.lowercase() in setOf("bmp", "wxl", "wxi", "wxs") ->
                        f.copyTo(File(wixResourceOut, f.name), overwrite = true)
                }
            }
        }
        // jpackage 只要求 <dest>/<appName> 不存在（实测 dest 里有别的文件照样能打）。
        // 用户自己指定的目录可能是 C:\temp 这类公共目录，绝不能整个删掉，只清我们自己的产物。
        if (destProp == null) destRoot.deleteRecursively() else File(destRoot, appName).deleteRecursively()
        destRoot.mkdirs()

        val jpackageArgs = mutableListOf(
            jpackageExecutable(home).absolutePath,
            "--type", packageType,
            "--name", appName,
            "--app-version", appVersion,
            "--vendor", "GhostRun",
            "--description", "GhostRun 路线编辑器启动器",
            "--icon", iconFile.absolutePath,
            "--dest", destRoot.absolutePath,
            "--input", libDir.absolutePath,
            "--main-jar", "editor.jar",
            "--main-class", "com.ghostrun.editor.LauncherKt",
            // 用 jlink 裁过的运行时，避免整份 JDK 跟着安装包走
            "--runtime-image", editorRuntimeImage.absolutePath,
            // 启动器现在是 Compose Desktop 窗口 + 托盘，不再需要控制台窗口；
            // 去掉 --win-console（带 console 时关掉黑框会连带杀掉进程）。
            "--java-options", "-Dghostrun.home=\$APPDIR",
        )
        if (installer) {
            // 每用户安装（不需要管理员）：装到 %LOCALAPPDATA%\GhostRun Editor，开始菜单 + 桌面快捷方式
            jpackageArgs += listOf(
                "--win-per-user-install",
                "--install-dir", "GhostRun Editor",
                "--win-shortcut",
                "--win-menu",
                "--win-menu-group", "GhostRun",
                "--win-dir-chooser",
            )
        }
        if (installer && wixResourceSrc.isDirectory) {
            jpackageArgs += listOf("--resource-dir", wixResourceOut.absolutePath)
        }
        commandLine(jpackageArgs)
    }
    if (wixBin != null) {
        environment("PATH", wixBin + ";" + (System.getenv("PATH") ?: ""))
    }

    doLast {
        val home = resolveJpackageHome()
        val artifacts = destRoot.listFiles().orEmpty()
        if (installer) {
            // 安装包产物是单个 exe/msi，没有 app-image 的 runtime/release 可查；
            // jpackage 自身已由 resolveJpackageHome() 固定为 JDK 21，这里只确认安装器真的产出了。
            val installerFile = artifacts.firstOrNull {
                it.isFile && (it.extension.equals("exe", true) || it.extension.equals("msi", true))
            }
            if (installerFile == null) {
                throw GradleException("安装包未生成：" + destRoot.absolutePath)
            }
        } else {
            verifyPackagedRuntime(File(destRoot, appName), home)
            verifyNoSensitiveFiles(File(destRoot, appName))
        }
        artifacts.forEach { println("产物: " + it.absolutePath) }
    }
}

// 打包（Linux）：和 Windows 共用 installDist，但 jpackage 在 Linux 只认 PNG 图标，
// 也不接受 --win-* 参数。产物是 editor/build/jpackage/GhostRunEditor/bin/GhostRunEditor
// （jpackage 生成的 shell 启动器，内含运行时，绿色免安装）。
// 发版由 CI 在 ubuntu-latest 上执行；jpackage 不能跨平台打包，所以这里显式拦 Windows。
val packageEditorLinux by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds the Linux app-image with jpackage (zero third-party deps)."

    notCompatibleWithConfigurationCache("jpackage Exec 任务捕获了 script 对象，无法写入配置缓存")

    dependsOn(tasks.named("installDist"), jlinkEditorRuntime)

    val installDir = layout.buildDirectory.dir("install/editor").get().asFile
    val libDir = File(installDir, "lib")
    val defaultOut = layout.buildDirectory.dir("jpackage").get().asFile
    val destProp: String? = System.getProperty("ghostrun.jpackage.dest")?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("ghostrun.jpackage.dest") as String?)?.takeIf { it.isNotBlank() }
    val destRoot: File = destProp?.let { File(it) } ?: defaultOut
    val appName = "GhostRunEditor"
    val appVersion = resolvedEditorVersion
    val iconFile = File(rootProject.projectDir, "editor/packaging/app-icon.png")

    doFirst {
        val home = resolveJpackageHome()
        if (!System.getProperty("os.name").orEmpty().contains("Linux", ignoreCase = true)) {
            throw GradleException("packageEditorLinux 只能在 Linux 上执行（jpackage 不支持跨平台打包）")
        }
        if (!destRoot.absolutePath.all { it.code < 128 }) {
            throw GradleException(
                "jpackage 无法在非 ASCII 路径下打包：" + destRoot.absolutePath + "\n" +
                    "请设置 -Pghostrun.jpackage.dest=<ASCII 目录>（-D 同样认）后重试，或在纯 ASCII 路径的检出/CI 上打包。",
            )
        }
        if (!iconFile.isFile) {
            throw GradleException("缺少 Linux 应用图标：${iconFile.absolutePath}（Linux jpackage 只接受 PNG）")
        }
        prepareCleanEditorAssets(rootProject.projectDir, libDir)
        verifyNoSensitiveFiles(libDir)
        // 用户指定的目录可能是公共目录，只清我们自己的产物
        if (destProp == null) destRoot.deleteRecursively() else File(destRoot, appName).deleteRecursively()
        destRoot.mkdirs()

        commandLine(
            jpackageExecutable(home).absolutePath,
            "--type", "app-image",
            "--name", appName,
            "--app-version", appVersion,
            "--vendor", "GhostRun",
            "--description", "GhostRun 路线编辑器启动器",
            "--icon", iconFile.absolutePath,
            "--dest", destRoot.absolutePath,
            "--input", libDir.absolutePath,
            "--main-jar", "editor.jar",
            "--main-class", "com.ghostrun.editor.LauncherKt",
            // 与 Windows 一样用 jlink 裁过的运行时，否则绿色包里塞着整份 ~130MB JDK
            "--runtime-image", editorRuntimeImage.absolutePath,
            "--java-options", "-Dghostrun.home=\$APPDIR",
        )
    }

    doLast {
        val home = resolveJpackageHome()
        val launcher = File(destRoot, "$appName/bin/$appName")
        if (!launcher.isFile) throw GradleException("Linux app-image 未生成启动器：${launcher.absolutePath}")
        verifyPackagedRuntime(File(destRoot, appName), home)
        verifyNoSensitiveFiles(File(destRoot, appName))
        println("产物: ${destRoot.absolutePath}")
        println("启动器: ${launcher.absolutePath}")
    }
}

// 单测沿用 core 那套自定义任务模式（Gradle 内置 :test 在 Kotlin 2.4.x 下有 classpath bug）
val manualTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs editor unit tests with an explicit classpath."

    val kotlinTestOut = layout.buildDirectory.dir("classes/kotlin/test").get().asFile
    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile

    classpath = files(
        kotlinTestOut,
        kotlinMainOut,
        configurations["testRuntimeClasspath"],
    )

    mainClass.set("org.junit.runner.JUnitCore")
    args(
        "com.ghostrun.editor.map.WebMercatorTest",
        "com.ghostrun.editor.launcher.TrayMenuPositionTest",
        "com.ghostrun.editor.server.EditorApiHandlerTest",
        "com.ghostrun.editor.server.EditorLogApiTest",
        "com.ghostrun.editor.server.EditorSecurityTest",
        "com.ghostrun.editor.backup.EditorBackupStoreTest",
        "com.ghostrun.editor.sync.SyncPairingTest",
        "com.ghostrun.editor.sync.SyncServerTest",
        "com.ghostrun.editor.sync.SyncTrackApiTest",
    )

    dependsOn(tasks.named("compileTestKotlin"), tasks.named("compileKotlin"))
    isIgnoreExitValue = false
}

tasks.named("test") {
    dependsOn(manualTest)
    enabled = false
}