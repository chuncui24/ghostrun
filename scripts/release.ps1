# GhostRun 发版助手：打 tag 并推送，触发 GitHub Actions 自动建 Release。
#
#   .\scripts\release.ps1 android 0.6.1
#   .\scripts\release.ps1 windows 1.0.1
#
# 可选：
#   -DryRun        只检查并打印要做什么，不打 tag
#   -NoPush        只建本地 tag，不推远端
#   -AllowNonMain  允许在非 main 分支打 tag（hotfix / 预览用，慎用）
#
# 约定：tag 必须打在 main 上，且工作区没有未提交的已跟踪改动。
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('android', 'windows')]
    [string]$Platform,

    [Parameter(Mandatory = $true)]
    [string]$Version,

    [switch]$AllowNonMain,
    [switch]$NoPush,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $repo

if ($Version -notmatch '^\d+\.\d+\.\d+(-[0-9A-Za-z][0-9A-Za-z.-]*)?$') {
    throw "版本格式必须是 X.Y.Z 或 X.Y.Z-后缀：$Version"
}

$tag = "$Platform-v$Version"

# 本地 tag 不能重名
$existing = & git tag --list $tag
if ($LASTEXITCODE -ne 0) { throw 'git tag 查询失败' }
if ($existing) { throw "本地已存在 tag：$tag" }

$branch = (& git branch --show-current).Trim()
if (-not $AllowNonMain -and $branch -ne 'main') {
    throw "当前分支是 '$branch'，发版 tag 应打在 main 上。确认要这样做就加 -AllowNonMain。"
}

# 未提交的已跟踪改动会让 tag 指向一个不存在于任何提交的状态，必须拦住。
$dirty = & git status --porcelain --untracked-files=no
if ($dirty) {
    throw "工作区有未提交的已跟踪改动，先提交或还原再打 tag：`n$($dirty -join "`n")"
}

if (-not $DryRun) {
    & git fetch origin --tags --quiet
    if ($LASTEXITCODE -ne 0) { throw 'git fetch 失败，先确认网络与仓库权限' }

    $remote = & git ls-remote --tags origin "refs/tags/$tag"
    if ($LASTEXITCODE -ne 0) { throw 'git ls-remote 失败' }
    if ($remote) { throw "远端已存在 tag：$tag（先删远端 tag 或换版本号）" }
}

if (-not $AllowNonMain) {
    $head = (& git rev-parse HEAD).Trim()
    $originMain = (& git rev-parse origin/main).Trim()
    if ($head -ne $originMain) {
        throw "HEAD 与 origin/main 不一致，先 git switch main && git pull，再发版。"
    }
}

if ($DryRun) {
    Write-Host "[DryRun] 将创建并推送 tag：$tag"
    return
}

& git tag -a $tag -m "GhostRun $Platform $Version"
if ($LASTEXITCODE -ne 0) { throw "git tag 创建失败：$tag" }

if (-not $NoPush) {
    & git push origin $tag
    if ($LASTEXITCODE -ne 0) { throw "git push 失败：$tag" }
}

$remoteUrl = (& git remote get-url origin).Trim()
$web = $remoteUrl -replace '^git@github\.com:', 'https://github.com/' -replace '\.git$', ''
Write-Host "已创建 tag：$tag"
if ($NoPush) {
    Write-Host "未推送（-NoPush）。手动推送：git push origin $tag"
} else {
    Write-Host "已推送。Actions：$web/actions"
    Write-Host "Release：$web/releases/tag/$tag"
}
