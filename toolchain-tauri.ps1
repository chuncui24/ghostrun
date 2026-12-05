# 安装 Tauri 开发所需的 Rust + Node 工具链
# 只需跑一次。之后用 build.cmd 系列命令构建。

$ErrorActionPreference = 'Continue'
$ProgressPreference = 'SilentlyContinue'

Write-Host "=== 1/3 安装 Rust (rustup) ===" -ForegroundColor Cyan
if (Get-Command rustc -ErrorAction SilentlyContinue) {
    Write-Host "  rust 已安装: $((rustc --version))" -ForegroundColor Green
} else {
    $rustupInit = "$env:TEMP\rustup-init.exe"
    Write-Host "  下载 rustup-init..."
    Invoke-WebRequest -Uri 'https://win.rustup.rs/x86_64' -OutFile $rustupInit -UseBasicParsing -TimeoutSec 600
    Write-Host "  安装（默认 stable 工具链，-y 不交互）..."
    # -y: 非交互；--default-toolchain stable；不改 PATH（避免影响现有环境）
    & $rustupInit -y --default-toolchain stable --profile minimal --no-modify-path 2>&1 |
        Select-Object -Last 10
    Remove-Item $rustupInit -Force -ErrorAction SilentlyContinue
}

$cargo = "$env:USERPROFILE\.cargo\bin\cargo.exe"
if (Test-Path $cargo) {
    Write-Host "  cargo: $(& $cargo --version)" -ForegroundColor Green
} else {
    Write-Host "  cargo 未找到，安装可能失败" -ForegroundColor Red
}

Write-Host ""
Write-Host "=== 2/3 安装 Node.js (LTS) ===" -ForegroundColor Cyan
if (Get-Command node -ErrorAction SilentlyContinue) {
    Write-Host "  node 已安装: $((node --version))" -ForegroundColor Green
} else {
    # winget 装 Node LTS，静默
    Write-Host "  用 winget 安装 Node.js LTS..."
    winget install --id OpenJS.NodeJS.LTS --silent --accept-package-agreements --accept-source-agreements 2>&1 |
        Select-Object -Last 8
}

# winget 装完 PATH 可能没刷新，直接找
$nodeCandidates = @(
    "$env:ProgramFiles\nodejs\node.exe",
    "$env:LOCALAPPDATA\Programs\nodejs\node.exe"
)
$nodeExe = $nodeCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if ($nodeExe) {
    Write-Host "  node: $(& $nodeExe --version)" -ForegroundColor Green
    $nodeDir = Split-Path $nodeExe
    $env:Path = "$nodeDir;$env:Path"
} else {
    Write-Host "  node 未找到，前端构建会失败" -ForegroundColor Red
}

Write-Host ""
Write-Host "=== 3/3 安装 Tauri CLI ===" -ForegroundColor Cyan
if ($nodeExe) {
    $npmDir = Split-Path $nodeExe
    # 全局装 @tauri-apps/cli，供 cargo tauri 之外的直接调用
    & "$npmDir\npm.cmd" install -g @tauri-apps/cli 2>&1 | Select-Object -Last 6
    $tauri = "$npmDir\tauri.cmd"
    if (Test-Path $tauri) {
        Write-Host "  tauri CLI 已安装" -ForegroundColor Green
    }
}

Write-Host ""
Write-Host "=== 完成 ===" -ForegroundColor Cyan
Write-Host "注意：Rust 和 Node 的 PATH 需要重新打开终端才生效。"
Write-Host "如果 cargo/node 命令找不到，重启终端后重试。"
