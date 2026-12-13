// 本地构建的默认版本号：取当前提交可达的最新 v* 发版 tag。
//
// - 发版仍以 tag 为唯一来源：CI 用 -Pghostrun.versionName / -Pghostrun.versionCode /
//   -Pghostrun.editor.version 注入，优先级高于这里的值。
// - 本机 build.cmd / Android Studio 不再依赖写死的 0.6.0：git pull 拿到新 tag 后，
//   重新构建就自动跟着最新发版走，不用再手改 app / editor 的 build.gradle.kts。
// - 工作区没有 .git（源码 zip）或没有 v* tag（浅克隆 / fork）时回退到 FALLBACK_VERSION。
//
// 配置缓存：build.cmd 每次都会传新的 -Pghostrun.buildStamp，配置缓存随之失效并重新取 tag；
// 主检出还会把 .git/logs/HEAD 与 .git/FETCH_HEAD 登记成输入，git pull / fetch 后同样会重算。
// worktree 里 .git 是文件，这两个路径不存在，版本没跟上时重跑一次 build.cmd 即可。
//
// 只取「HEAD 可达」的 tag：在旧版本 tag / 热修分支上构建时得到的是该提交所属的发版版本，
// 而不是全局最新的 v*。同一个核心版本同时有正式与预发布 tag 时，优先正式版。

val ghostrunFallbackVersion = "0.7.5"

val ghostrunVersionPattern = Regex("^\\d+\\.\\d+\\.\\d+(-[0-9A-Za-z][0-9A-Za-z.-]*)?$")

/** 发版 workflow 同一套编码：major*10000 + minor*100 + patch，预发布只取横线前的数字。 */
fun ghostrunVersionCodeOf(version: String): Int {
    val parts = version.substringBefore('-').split('.')
    return parts[0].toInt() * 10000 + parts[1].toInt() * 100 + parts[2].toInt()
}

fun ghostrunGitTags(): List<String> {
    val exec = providers.exec {
        commandLine("git", "tag", "--list", "v[0-9]*", "--merged", "HEAD")
        workingDir = rootDir
        isIgnoreExitValue = true
    }
    // git 不存在 / 浅克隆缺对象时 exec 会直接抛异常，不能让配置阶段挂掉。
    val output = runCatching { exec.standardOutput.asText.get() }.getOrNull() ?: return emptyList()
    val exitCode = runCatching { exec.result.get().exitValue }.getOrDefault(1)
    if (exitCode != 0) return emptyList()
    return output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
}

// 不直接用 git 的 -v:refname：它会把 0.7.6-beta.1 排在 0.7.6 前面。
// 这里按核心版本倒序，同核心版本正式版优先（contains('-') = false 在前）。
val ghostrunTagVersion = ghostrunGitTags()
    .map { it.removePrefix("v") }
    .filter { ghostrunVersionPattern.matches(it) }
    .sortedWith(
        compareByDescending<String> { ghostrunVersionCodeOf(it) }
            .thenBy { it.contains('-') },
    )
    .firstOrNull()
    ?: ghostrunFallbackVersion

// 把 .git/logs/HEAD（提交/分支移动）与 .git/FETCH_HEAD（fetch/pull）登记成配置缓存输入：
// git pull 拉到新提交或新 tag 后，即使没走 build.cmd，配置缓存也会失效并重新取 tag。
// 只存内容哈希，避免把整个 reflog 塞进配置缓存。
val ghostrunGitState = listOf(".git/logs/HEAD", ".git/FETCH_HEAD")
    .map { rootProject.layout.projectDirectory.file(it) }
    .filter { it.asFile.isFile }
    .joinToString("|") { file ->
        runCatching { providers.fileContents(file).asText.get().hashCode().toString() }.getOrDefault("0")
    }
extra["ghostrunGitState"] = ghostrunGitState

val ghostrunVersionCore = ghostrunTagVersion.substringBefore('-')
val ghostrunVersionCode = ghostrunVersionCodeOf(ghostrunTagVersion)

extra["ghostrunLocalVersionName"] = ghostrunTagVersion
extra["ghostrunLocalVersionCode"] = ghostrunVersionCode
extra["ghostrunLocalVersionCore"] = ghostrunVersionCore

logger.info("[GhostRun] 本地默认版本：$ghostrunTagVersion（versionCode=$ghostrunVersionCode）")
