plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // org.json：Android 端自带，JVM 桌面端要显式引入
    implementation(libs.org.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testRuntimeOnly(libs.junit)
}

// 说明：
// Kotlin Gradle Plugin 2.4.x 在本项目里把测试类编译到 build/classes/kotlin/test，
// 但 Gradle 内置的 :test 任务不会把这个目录放进 worker 的 classpath，
// 于是 JUnit 报 ClassNotFoundException（class 文件本身完好，手动 java -cp 可跑）。
// 这里自定义一个 test 任务，显式组装 classpath，绕开该问题。
val manualTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs core unit tests with an explicit classpath."

    val kotlinTestOut = layout.buildDirectory.dir("classes/kotlin/test").get().asFile
    val kotlinMainOut = layout.buildDirectory.dir("classes/kotlin/main").get().asFile

    // resources 目录可能不存在（本模块没有测试资源），files() 引用不存在的路径会报错
    val extra = mutableListOf<File>()
    val resTest = layout.buildDirectory.dir("resources/test").get().asFile
    val resMain = layout.buildDirectory.dir("resources/main").get().asFile
    if (resTest.exists()) extra.add(resTest)
    if (resMain.exists()) extra.add(resMain)

    classpath = files(
        kotlinTestOut,
        kotlinMainOut,
        *extra.toTypedArray(),
        configurations["testRuntimeClasspath"],
    )

    mainClass.set("org.junit.runner.JUnitCore")
    // 测试类名清单；新增测试类时在这里追加
    args(
        "com.ghostrun.core.geo.GeoTest",
        "com.ghostrun.core.geo.CoordTransformTest",
        "com.ghostrun.core.route.TrackTest",
        "com.ghostrun.core.sim.GnssNoiseTest",
        "com.ghostrun.core.sim.TrackSimulatorTest",
        "com.ghostrun.core.sim.HeartRateModelTest",
        "com.ghostrun.core.io.TrackJsonCodecTest",
        "com.ghostrun.core.io.BackupCodecTest",
        "com.ghostrun.core.route.TrackGeometryTest",
        "com.ghostrun.core.route.TrackPresetsTest",
        "com.ghostrun.core.route.TrackValidatorTest",
        "com.ghostrun.core.sim.SimulationPrecheckTest",
        "com.ghostrun.core.sim.HeartRateInterceptionPlannerTest",
        "com.ghostrun.core.sim.SettingsMathTest",
        "com.ghostrun.core.route.TrackRecorderTest",
        "com.ghostrun.core.route.TrackLibraryTest",
        "com.ghostrun.core.route.TrackProfileTest",
        "com.ghostrun.core.io.GpxCodecTest",
        "com.ghostrun.core.io.TcxCodecTest",
        "com.ghostrun.core.io.TrackImportTest",
        "com.ghostrun.core.sim.GnssSynthesisTest",
        "com.ghostrun.core.sim.NmeaGeneratorTest",
        "com.ghostrun.core.sim.CompassMathTest",
        "com.ghostrun.core.sim.SimStateProtocolTest",
        "com.ghostrun.core.sync.TrackSyncPlannerTest",
        "com.ghostrun.core.elevation.ElevationProfileTest",
        "com.ghostrun.core.elevation.OpenMeteoElevationClientTest",
        "com.ghostrun.core.geo.CoordinateTextParserTest",
        "com.ghostrun.core.sim.DopGeometryTest",
        "com.ghostrun.core.sim.SpeedProfileTest",
        "com.ghostrun.core.io.AtomicFileWriterTest",
        "com.ghostrun.core.elevation.OfflineDemGridTest",
        "com.ghostrun.core.env.EnvPlaybackTest",
    )

    // 必须先编译测试类，否则 class 目录是空的
    dependsOn(tasks.named("compileTestKotlin"), tasks.named("compileKotlin"))

    // JUnitCore 正常结束时 exit code 为 0，有失败时非 0
    isIgnoreExitValue = false
}

// 让 `gradlew test` 也能跑起来
tasks.named("test") {
    dependsOn(manualTest)
    enabled = false
}
