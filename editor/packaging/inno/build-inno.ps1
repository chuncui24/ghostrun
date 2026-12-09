# 一键构建 GhostRun Windows 安装包（Inno Setup，深色 miuix 向导）
#
# 前置：
#   1. JDK 21（build.cmd 里的 JDK 变量）
#   2. Inno Setup 6.6+（ISCC.exe）
#   3. 先出 app-image：build.cmd :editor:packageEditor
#
# 用法：
#   powershell -File editor/packaging/inno/build-inno.ps1 -Version 1.0.4
#   powershell -File editor/packaging/inno/build-inno.ps1 -Version 1.0.4 -AppImageDir C:\gr-appimage-104

param(
    [string]$Version = "1.0.4",
    [string]$AppImageDir = "",
    [string]$OutDir = ""
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Resolve-Path (Join-Path $scriptDir "..\..\..")

if (-not $AppImageDir) { $AppImageDir = Join-Path $repoRoot "editor\build\jpackage\GhostRunEditor" }
if (-not $OutDir) { $OutDir = Join-Path $repoRoot "editor\build\inno" }
if (-not (Test-Path (Join-Path $AppImageDir "GhostRunEditor.exe"))) {
    throw "找不到 app-image：$AppImageDir（先跑 build.cmd :editor:packageEditor）"
}

$iscc = @(
    (Join-Path $env:LOCALAPPDATA "Programs\Inno Setup 6\ISCC.exe"),
    "C:\Program Files (x86)\Inno Setup 6\ISCC.exe",
    "C:\Program Files\Inno Setup 6\ISCC.exe"
) | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $iscc) { throw "找不到 ISCC.exe，请先安装 Inno Setup 6.6+" }

Write-Host "==> 生成向导品牌图"
python (Join-Path $scriptDir "make-inno-art.py")
if ($LASTEXITCODE -ne 0) { throw "生成向导图失败" }

Write-Host "==> 编译安装包（$Version）"
& $iscc "/DMySourceDir=$AppImageDir" "/DMyAppVersion=$Version" "/O$OutDir" (Join-Path $scriptDir "ghostrun-editor.iss")
if ($LASTEXITCODE -ne 0) { throw "ISCC 编译失败" }

$setup = Join-Path $OutDir "GhostRunEditor-$Version-setup.exe"
Write-Host "==> 完成：$setup"
