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

function Find-InnoSetupCompiler {
    $candidates = @()

    # Inno Setup 6 通常会在卸载注册表中登记安装位置。
    # 同时检查 HKLM/HKCU 的 32 位和 64 位注册表视图。
    $hives = @(
        [Microsoft.Win32.RegistryHive]::LocalMachine,
        [Microsoft.Win32.RegistryHive]::CurrentUser
    )
    $views = @(
        [Microsoft.Win32.RegistryView]::Registry64,
        [Microsoft.Win32.RegistryView]::Registry32
    )

    foreach ($hive in $hives) {
        foreach ($view in $views) {
            $baseKey = $null
            $uninstallKey = $null

            try {
                $baseKey = [Microsoft.Win32.RegistryKey]::OpenBaseKey($hive, $view)
                $uninstallKey = $baseKey.OpenSubKey("SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall")

                if ($null -eq $uninstallKey) {
                    continue
                }

                foreach ($subName in $uninstallKey.GetSubKeyNames()) {
                    if ($subName -notlike "Inno Setup 6*") {
                        continue
                    }

                    $item = $uninstallKey.OpenSubKey($subName)
                    if ($null -eq $item) {
                        continue
                    }

                    try {
                        $installLocation = [string]$item.GetValue("InstallLocation")
                        $uninstallString = [string]$item.GetValue("UninstallString")
                        $displayIcon = [string]$item.GetValue("DisplayIcon")

                        if (-not [string]::IsNullOrWhiteSpace($installLocation)) {
                            $candidates += (Join-Path $installLocation "ISCC.exe")
                        }

                        # 从带引号的卸载程序/图标路径中提取目录。
                        foreach ($value in @($uninstallString, $displayIcon)) {
                            if ([string]::IsNullOrWhiteSpace($value)) {
                                continue
                            }

                            $value = $value.Trim()
                            $quote = [string][char]34
                            $exePath = $null

                            if ($value.StartsWith($quote)) {
                                $endQuote = $value.IndexOf($quote, 1)
                                if ($endQuote -gt 1) {
                                    $exePath = $value.Substring(1, $endQuote - 1)
                                }
                            }
                            else {
                                $exePath = ($value -split "\s+")[0]
                            }

                            if ($exePath -and $exePath -match "(?i)\.exe$") {
                                $directory = Split-Path -Path $exePath -Parent
                                if ($directory) {
                                    $candidates += (Join-Path $directory "ISCC.exe")
                                }
                            }
                        }
                    }
                    finally {
                        $item.Dispose()
                    }
                }
            }
            catch {
                # 某个注册表视图不可访问时，继续检查其他视图。
            }
            finally {
                if ($uninstallKey) { $uninstallKey.Dispose() }
                if ($baseKey) { $baseKey.Dispose() }
            }
        }
    }

    # 兼容用户手动将 ISCC.exe 加入 PATH 的情况。
    $command = Get-Command "ISCC.exe" -ErrorAction SilentlyContinue
    if ($command) {
        $candidates += $command.Source
    }

    foreach ($path in ($candidates | Select-Object -Unique)) {
        if ($path -and (Test-Path -LiteralPath $path -PathType Leaf)) {
            Write-Host "找到 Inno Setup 编译器：$path" -ForegroundColor Green
            return $path
        }
    }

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
$DistDir = Join-Path $Root "dist\MusicDock"
if (Test-Path $DistDir) {
    Remove-Item $DistDir -Recurse -Force
}
& $Python -m PyInstaller (Join-Path $PSScriptRoot "MusicDock-WebView.spec") --noconfirm --clean --distpath (Join-Path $Root "dist") --workpath (Join-Path $Root "build")
if ($LASTEXITCODE -ne 0) { throw "PyInstaller 打包失败" }

if ($env:MUSICDOCK_DIST_ONLY -eq "1") {
    Write-Host "免安装目录版已生成：$DistDir" -ForegroundColor Green
    exit 0
}

$iscc = Find-InnoSetupCompiler
if (-not $iscc) {
    throw "没找到 Inno Setup 6 编译器 ISCC.exe。免安装版已生成，但安装包未生成。请安装 Inno Setup 6 后重跑脚本。"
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
$InstallerDir = Join-Path $Root "dist\installer"
if (-not (Test-Path $InstallerDir)) {
    throw "安装包输出目录不存在：$InstallerDir"
}
Get-ChildItem $InstallerDir -File -Filter "*.exe" | ForEach-Object {
    Write-Host ("安装包：{0}（{1:N1} MB）" -f $_.FullName, ($_.Length / 1MB)) -ForegroundColor Green
}
