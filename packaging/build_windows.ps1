$utf8 = New-Object System.Text.UTF8Encoding($false)
[Console]::InputEncoding = $utf8
[Console]::OutputEncoding = $utf8
$OutputEncoding = $utf8
$PSDefaultParameterValues['*:Encoding'] = 'utf8'

# 一键构建 Windows 安装包
#
# 用法（在仓库根目录执行）：
#   powershell -NoProfile -ExecutionPolicy Bypass -File packaging\build_windows.ps1
#
# 前置：仓库根目录有 .venv（scripts\setup.bat 会建好）、装了 Inno Setup 6（ISCC.exe）。
# 产物：dist\MusicDock\（免安装目录版）、dist\installer\MusicDock-Setup-<版本>.exe

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

$Python = Join-Path $Root ".venv\Scripts\python.exe"
if (-not (Test-Path $Python)) {
  throw "没找到 .venv，先跑 scripts\setup.bat 装依赖"
}

function Find-Iscc {
  $candidates = @(
    "C:\Program Files (x86)\Inno Setup 6\ISCC.exe",
    "C:\Program Files\Inno Setup 6\ISCC.exe",
    (Join-Path $env:LOCALAPPDATA "Programs\Inno Setup 6\ISCC.exe")
  )
  foreach ($candidate in $candidates) {
    if (Test-Path $candidate) { return $candidate }
  }
  $cmd = Get-Command ISCC.exe -ErrorAction SilentlyContinue
  if ($cmd) { return $cmd.Source }
  return $null
}

Write-Host "== 1/3 安装打包依赖 ==" -ForegroundColor Cyan
& $Python -m pip install --quiet -e .
if ($LASTEXITCODE -ne 0) {
  & $Python -m pip install --quiet -e . --index-url https://pypi.tuna.tsinghua.edu.cn/simple
  if ($LASTEXITCODE -ne 0) { throw "项目依赖安装失败" }
}
& $Python -m pip install --quiet --upgrade pyinstaller
if ($LASTEXITCODE -ne 0) {
  & $Python -m pip install --quiet --upgrade pyinstaller --index-url https://pypi.tuna.tsinghua.edu.cn/simple
  if ($LASTEXITCODE -ne 0) { throw "PyInstaller 安装失败" }
}

Write-Host "== 2/3 打包桌面程序 ==" -ForegroundColor Cyan
$DistDir = Join-Path $Root "dist\\MusicDock"
if (Test-Path $DistDir) { Remove-Item $DistDir -Recurse -Force }
& $Python -m PyInstaller (Join-Path $PSScriptRoot "MusicDock-WebView.spec") --noconfirm --clean --distpath dist --workpath build
if ($LASTEXITCODE -ne 0) { throw "PyInstaller 打包失败" }

if ($env:MUSICDOCK_DIST_ONLY -eq "1") {
  Write-Host "免安装目录版已生成：dist\\MusicDock" -ForegroundColor Green
  exit 0
}

$iscc = Find-Iscc
if (-not $iscc) {
  Write-Warning "没找到 ISCC.exe（Inno Setup 6），跳过安装包，只产出 dist\MusicDock 免安装版。"
  Write-Warning "安装 Inno Setup 后重跑本脚本即可生成 Setup.exe。"
  exit 0
}

Write-Host "== 3/3 准备 WebView2 并生成安装包 ==" -ForegroundColor Cyan
# 微软官方 Evergreen WebView2 Bootstrapper。安装时若目标机器缺少 Runtime，
# Inno Setup 会调用该引导程序静默下载并安装；Runtime 本身不被打进安装包。
$WebView2Bootstrapper = Join-Path $PSScriptRoot "WebView2Setup.exe"
try {
  [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
  Write-Host "正在从 Microsoft 下载 WebView2 Evergreen Bootstrapper..."
  Invoke-WebRequest -UseBasicParsing -Uri "https://go.microsoft.com/fwlink/p/?LinkId=2124701" -OutFile $WebView2Bootstrapper
  if (-not (Test-Path $WebView2Bootstrapper) -or (Get-Item $WebView2Bootstrapper).Length -lt 100KB) {
    throw "WebView2 Bootstrapper 下载结果无效"
  }

  & $iscc (Join-Path $PSScriptRoot "MusicDock.iss")
  if ($LASTEXITCODE -ne 0) { throw "Inno Setup 编译失败" }
}
finally {
  if (Test-Path $WebView2Bootstrapper) {
    Remove-Item $WebView2Bootstrapper -Force
  }
}

Write-Host ""
Get-ChildItem (Join-Path $Root "dist\installer") | ForEach-Object {
  Write-Host ("安装包：{0}（{1:N1} MB）" -f $_.FullName, ($_.Length / 1MB)) -ForegroundColor Green
}
