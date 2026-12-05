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

    // JavaFX：显式列出所有用到的模块 + win classifier 的实际类 jar。
    // 不带 classifier 的 jar 是空壳，真正的类在带平台 classifier 的 jar 里。
    // Gradle 的 version catalog 不支持 classifier，所以这里直接写坐标。
    val fx = "org.openjfx"
    val fxV = "21.0.11"
    val fxWin = "win"
    implementation("$fx:javafx-base:$fxV")
    implementation("$fx:javafx-base:$fxV:$fxWin")
    implementation("$fx:javafx-graphics:$fxV")
    implementation("$fx:javafx-graphics:$fxV:$fxWin")
    implementation("$fx:javafx-controls:$fxV")
    implementation("$fx:javafx-controls:$fxV:$fxWin")
    implementation("$fx:javafx-media:$fxV")
    implementation("$fx:javafx-media:$fxV:$fxWin")
    implementation("$fx:javafx-web:$fxV")
    implementation("$fx:javafx-web:$fxV:$fxWin")

    // JSON：Android 端自带 org.json，JVM 端需要显式引入
    implementation(libs.org.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testRuntimeOnly(libs.junit)
}

application {
    mainClass.set("com.ghostrun.editor.EditorAppKt")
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

// 诊断任务：只加载高德地图页面，打印状态，25 秒后自动退出
val diagMap by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Loads the AMap page only and prints diagnostics."

    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile
    classpath = files(kotlinMainOut, configurations["runtimeClasspath"])
    mainClass.set("com.ghostrun.editor.DiagMapKt")
    workingDir = rootProject.projectDir
    dependsOn(tasks.named("compileKotlin"))

    // JavaFX 需要模块路径
    doFirst {
        val fxJars = classpath.files.filter { it.isFile && it.name.startsWith("javafx-") }
        if (fxJars.isNotEmpty()) {
            val sep = File.pathSeparator
            jvmArgs(
                "--module-path", fxJars.joinToString(sep),
                "--add-modules", "javafx.controls,javafx.web,javafx.graphics,javafx.base,javafx.media",
            )
        }
    }
}

val runEditor by tasks.registering(JavaExec::class) {
    group = "application"
    description = "Launches the GhostRun route editor."

    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile
    val javaMainOut = layout.buildDirectory.dir("classes/java/main").get().asFile

    // resources 目录可能不存在，files() 引用不存在的路径会报错
    val extra = mutableListOf<File>()
    val resMain = layout.buildDirectory.dir("resources/main").get().asFile
    if (resMain.exists()) extra.add(resMain)

    classpath = files(
        kotlinMainOut,
        javaMainOut,
        *extra.toTypedArray(),
        configurations["runtimeClasspath"],
    )

    mainClass.set("com.ghostrun.editor.EditorAppKt")

    // JavaFX 需要模块路径
    doFirst {
        val fxJars = classpath.files.filter {
            it.isFile && it.name.startsWith("javafx-")
        }
        if (fxJars.isNotEmpty()) {
            val sep = File.pathSeparator
            jvmArgs(
                "--module-path", fxJars.joinToString(sep),
                "--add-modules", "javafx.controls,javafx.web,javafx.graphics,javafx.base,javafx.media",
            )
        }
    }

    dependsOn(tasks.named("compileKotlin"))
}

// JavaFX 运行时需要模块路径
val javafxModules = "javafx.controls,javafx.web,javafx.graphics,javafx.base,javafx.media"

tasks.withType<JavaExec>().configureEach {
    if (name == "runEditor" || name == "manualTest") {
        // runEditor 在 doFirst 里处理，这里只管 manualTest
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
