pluginManagement {
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // miuix 组仓库顺序按环境切换，避免 Gradle 吊死在不可达的单一源：
        //   - 本地默认（镜像优先）：阿里云 → 腾讯镜像 → Maven Central 兜底。
        //     国内网络访问不了 Maven Central（实测 Connection reset），镜像优先才跑得通。
        //   - CI 传 -Pghostrun.repos=central（Central 优先）：Central → 阿里 → 腾讯兜底。
        //     runner 可访问 Central，可规避国内镜像对新 rc 版本的"半同步"（issue #16）。
        // 只用普通 maven{} + content{}，不用 exclusiveContent（后者独占、无法兜底）。
        val preferCentral = (providers.gradleProperty("ghostrun.repos").orNull ?: "mirror").equals("central", ignoreCase = true)
        val aliyunMiuix = "https://maven.aliyun.com/repository/public"
        val tencentMiuix = "https://mirrors.cloud.tencent.com/nexus/repository/maven-public"
        val centralMiuix = "https://repo1.maven.org/maven2"
        val miuixRepos = if (preferCentral) {
            listOf(centralMiuix, aliyunMiuix, tencentMiuix)
        } else {
            listOf(aliyunMiuix, tencentMiuix, centralMiuix)
        }
        miuixRepos.forEach { u ->
            maven {
                url = uri(u)
                content { includeGroupByRegex("top\\.yukonga\\.miuix.*") }
            }
        }
        // material-icons-extended is a 35 MB AAR and dl.google.com intermittently stalls
        // on the maintainer's network. The Aliyun Google mirror currently has matching
        // metadata and artifact for the pinned 1.7.8 module. Keep this exception module-
        // scoped: other AndroidX groups stay on Google's canonical repository because
        // mirrors can publish metadata before the corresponding AAR (issue #16).
        maven { url = uri("https://maven.aliyun.com/repository/google")
            content { includeModule("androidx.compose.material", "material-icons-extended-android") }
        }
        // AndroidX / AGP / Google 依赖只在 google() 解析：这几个 group 在阿里云/腾讯镜像上
        // 经常是「POM 到了 AAR 没到」的半同步状态，Gradle 一旦在某个仓库拿到模块元数据
        // 就不会再去别的仓库取 aar（issue #16 就是这么红的）。用 content filter 把每个
        // group 钉死到一个仓库，既避开半同步，也省掉按顺序探测多个仓库的解析时间。
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
                excludeModule("androidx.compose.material", "material-icons-extended-android")
            }
        }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public") }
        mavenCentral()
    }
}

rootProject.name = "GhostRun"

// 只构建桌面端时跳过 :app：GitHub 的 windows-11-arm runner 不预装 Android SDK，
// 但 AGP 在配置阶段就要求 sdk.dir，哪怕只跑 :editor:packageEditor 也会失败。
//   ./gradlew :editor:packageEditor -Pghostrun.editorOnly=true
// 普通构建 / 发版不传这个参数，行为不变。
val editorOnly = providers.gradleProperty("ghostrun.editorOnly").orNull?.toBoolean() ?: false
if (!editorOnly) {
    include(":app")
    include(":probe")
}
include(":core")
include(":editor")

// Xposed / LSPosed 模块：需要 libxposed API 的 jar 才能编译，
// 等第二阶段的网络与依赖确认后再打开。源码已放在 xposed/ 下备好。
// include(":xposed")
