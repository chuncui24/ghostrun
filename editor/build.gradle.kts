plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // 纯逻辑复用 Android 端同一套 core，避免两套实现漂移
    implementation(project(":core"))

    // JSON：Android 端自带 org.json，JVM 端需要显式引入
    implementation(libs.org.json)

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
    val extra = mutableListOf<File>()
    val resMain = layout.buildDirectory.dir("resources/main").get().asFile
    if (resMain.exists()) extra.add(resMain)

    classpath = files(kotlinMainOut, javaMainOut, *extra.toTypedArray(), configurations["runtimeClasspath"])
    mainClass.set("com.ghostrun.editor.HttpModeKt")
    workingDir = rootProject.projectDir
    dependsOn(tasks.named("compileKotlin"))
}

// 通用启动器：起 HTTP + 自动打开系统浏览器（PR2）。等价于打包后双击 exe 的行为。
val runLauncher by tasks.registering(JavaExec::class) {
    group = "application"
    description = "Launches the editor with auto browser open (same as packaged launcher)."

    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile
    val javaMainOut = layout.buildDirectory.dir("classes/java/main").get().asFile
    val extra = mutableListOf<File>()
    val resMain = layout.buildDirectory.dir("resources/main").get().asFile
    if (resMain.exists()) extra.add(resMain)

    classpath = files(kotlinMainOut, javaMainOut, *extra.toTypedArray(), configurations["runtimeClasspath"])
    mainClass.set("com.ghostrun.editor.LauncherKt")
    workingDir = rootProject.projectDir
    systemProperty("ghostrun.home", rootProject.projectDir.absolutePath)
    dependsOn(tasks.named("compileKotlin"))
}

// 打包：用 JDK 自带 jpackage 出 Windows app-image（零第三方依赖，VentoyPlugson 式）。
// 产物默认：editor/build/jpackage/GhostRunEditor/（内含 GhostRunEditor.exe）。
// 已知限制：jpackage 在非 ASCII 路径（本工作区含「折腾」）下报「目标目录不可写」，
//   此类环境请设 -Dghostrun.jpackage.dest=<ASCII 目录>，或在纯 ASCII 路径的检出/CI 上打包。
val packageEditor by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds a Windows app-image with jpackage (zero third-party deps)."

    // doFirst/doLast 里捕获了 script 对象（destRoot/appName 等），无法序列化进配置缓存。
    // 显式声明不兼容，Gradle 会在执行该任务时自动跳过配置缓存，而不是报错退出。
    notCompatibleWithConfigurationCache("jpackage Exec 任务捕获了 script 对象，无法写入配置缓存")

    dependsOn(tasks.named("installDist"))

    val installDir = layout.buildDirectory.dir("install/editor").get().asFile
    val libDir = File(installDir, "lib")
    val defaultOut = layout.buildDirectory.dir("jpackage").get().asFile
    // 允许用 -Dghostrun.jpackage.dest 覆盖到 ASCII 目录
    val destRoot: File = (project.findProperty("ghostrun.jpackage.dest") as String?)?.let { File(it) } ?: defaultOut
    val appName = "GhostRunEditor"

    doFirst {
        if (!destRoot.absolutePath.all { it.code < 128 }) {
            throw GradleException(
                "jpackage 无法在非 ASCII 路径下打包：" + destRoot.absolutePath + "\n" +
                    "请设置 -Dghostrun.jpackage.dest=<ASCII 目录> 后重试，或在纯 ASCII 路径的检出/CI 上打包。",
            )
        }
        // 准备 --input 目录：把前端/数据/本地配置拷进 installDist 的 lib（jpackage 会整包收进 app 目录）
        fun copyDir(src: File, dst: File) {
            if (!src.exists()) return
            src.copyRecursively(dst, overwrite = true)
        }
        copyDir(File(rootProject.projectDir, "editor/frontend"), File(libDir, "editor/frontend"))
        copyDir(File(rootProject.projectDir, "editor/data"), File(libDir, "editor/data"))
        val lp = File(rootProject.projectDir, "local.properties")
        if (lp.exists()) lp.copyTo(File(libDir, "local.properties"), overwrite = true)
        // jpackage 要求 --dest 不存在或为空
        destRoot.deleteRecursively()
        destRoot.mkdirs()
        // jpackage 要求 dest 目录已存在时可写且为空；保留空目录即可
    }

    commandLine(
        "${System.getProperty("java.home")}/bin/jpackage",
        "--type", "app-image",
        "--name", appName,
        "--dest", destRoot.absolutePath,
        "--input", libDir.absolutePath,
        "--main-jar", "editor.jar",
        "--main-class", "com.ghostrun.editor.LauncherKt",
        "--java-options", "-Dghostrun.home=\$APPDIR",
        "--win-console",
    )

    doLast {
        println("app-image: " + File(destRoot, appName).absolutePath)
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
    )

    dependsOn(tasks.named("compileTestKotlin"), tasks.named("compileKotlin"))
    isIgnoreExitValue = false
}

tasks.named("test") {
    dependsOn(manualTest)
    enabled = false
}