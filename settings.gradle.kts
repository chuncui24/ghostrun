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
        // miuix 依赖只从 Maven Central 解析。
        // 阿里云/腾讯镜像对刚发布的 rc 版本常处在"半同步"状态：POM/module 已到、AAR 还没到；
        // Gradle 一旦在某个仓库拿到模块元数据，就不会再去别的仓库取 aar，直接报
        // "Could not find miuix-icons-symbol.aar"（见 issue #16，CI assembleDebug 红）。
        // 用 exclusiveContent 把这一组钉死在 Central，镜像继续服务其它依赖。
        exclusiveContent {
            forRepository { mavenCentral() }
            filter { includeGroupByRegex("top\\.yukonga\\.miuix.*") }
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
            }
        }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public") }
        mavenCentral()
    }
}

rootProject.name = "GhostRun"

include(":app")
include(":core")
include(":editor")

// Xposed / LSPosed 模块：需要 libxposed API 的 jar 才能编译，
// 等第二阶段的网络与依赖确认后再打开。源码已放在 xposed/ 下备好。
// include(":xposed")
