$utf8 = New-Object System.Text.UTF8Encoding($false)
[Console]::InputEncoding = $utf8
[Console]::OutputEncoding = $utf8
$OutputEncoding = $utf8
$PSDefaultParameterValues['*:Encoding'] = 'utf8'

# Build the Windows installer.
#
# Usage (run from the repository root):
#   powershell -NoProfile -ExecutionPolicy Bypass -File packaging\build_windows.ps1
#
# Prerequisites: .venv in the repository root (created by scripts\setup.bat) and Inno Setup 6 (ISCC.exe).
# Outputs: dist\MusicDock\ (portable build), dist\installer\MusicDock-Setup-<version>.exe

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

$Python = Join-Path $Root ".venv\Scripts\python.exe"
if (-not (Test-Path $Python)) {
    throw "The .venv environment was not found. Run scripts\setup.bat first."
}

function Find-InnoSetupCompiler {
    $candidates = @()

    # Check the usual installation directories as well as registry and PATH.
    foreach ($programFiles in @(${env:ProgramFiles(x86)}, $env:ProgramFiles, $env:LOCALAPPDATA)) {
        if (-not [string]::IsNullOrWhiteSpace($programFiles)) {
            $candidates += (Join-Path $programFiles "Inno Setup 6\ISCC.exe")
        }
    }

    # Inno Setup 6 typically registers its installation location in the uninstall registry.
    # Check both 32-bit and 64-bit registry views for HKLM and HKCU.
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
                $uninstallKey = $baseKey.OpenSubKey('SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall')

                if ($null -eq $uninstallKey) {
                    continue
                }

                foreach ($subName in $uninstallKey.GetSubKeyNames()) {
                    if (-not $subName.StartsWith('Inno Setup 6', [System.StringComparison]::OrdinalIgnoreCase)) {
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

                        # Extract the directory from uninstall-program or icon paths.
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

                            if ($exePath -and $exePath -match '(?i)\.exe$') {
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
                # Continue if a registry view is inaccessible.
            }
            finally {
                if ($uninstallKey) { $uninstallKey.Dispose() }
                if ($baseKey) { $baseKey.Dispose() }
            }
        }
    }

    # Also support ISCC.exe being added to PATH manually.
    $command = Get-Command "ISCC.exe" -ErrorAction SilentlyContinue
    if ($command) {
        $candidates += $command.Source
    }

    foreach ($path in ($candidates | Select-Object -Unique)) {
        if ($path -and (Test-Path -LiteralPath $path -PathType Leaf)) {
            Write-Host "Found Inno Setup compiler: $path" -ForegroundColor Green
            return $path
        }
    }

    return $null
}

Write-Host "== 1/3 Install packaging dependencies ==" -ForegroundColor Cyan
& $Python -m pip install --quiet -e .
if ($LASTEXITCODE -ne 0) {
    & $Python -m pip install --quiet -e . --index-url https://pypi.tuna.tsinghua.edu.cn/simple
    if ($LASTEXITCODE -ne 0) { throw "Failed to install project dependencies" }
}
& $Python -m pip install --quiet --upgrade pyinstaller
if ($LASTEXITCODE -ne 0) {
    & $Python -m pip install --quiet --upgrade pyinstaller --index-url https://pypi.tuna.tsinghua.edu.cn/simple
    if ($LASTEXITCODE -ne 0) { throw "Failed to install PyInstaller" }
}

$Version = (& $Python -c "from musicdock._version import __version__; print(__version__)").Trim()
if ([string]::IsNullOrWhiteSpace($Version)) {
    throw "Could not read the project version from musicdock\\_version.py"
}
$env:MUSICDOCK_VERSION = $Version
Write-Host "Building MusicDock version $Version" -ForegroundColor Green

Write-Host "== 2/3 Package desktop application ==" -ForegroundColor Cyan
$DistDir = Join-Path $Root "dist\MusicDock"
if (Test-Path $DistDir) {
    Remove-Item $DistDir -Recurse -Force
}
& $Python -m PyInstaller (Join-Path $PSScriptRoot "MusicDock-WebView.spec") --noconfirm --clean --distpath (Join-Path $Root "dist") --workpath (Join-Path $Root "build")
if ($LASTEXITCODE -ne 0) { throw "PyInstaller packaging failed" }

if ($env:MUSICDOCK_DIST_ONLY -eq "1") {
    Write-Host "Portable build created: $DistDir" -ForegroundColor Green
    exit 0
}

$iscc = Find-InnoSetupCompiler
if (-not $iscc) {
    $winget = Get-Command "winget.exe" -ErrorAction SilentlyContinue
    if ($winget) {
        Write-Host "Inno Setup 6 was not found. Installing it with Windows Package Manager..." -ForegroundColor Yellow
        & $winget.Source install --id JRSoftware.InnoSetup --exact --accept-source-agreements --accept-package-agreements
        if ($LASTEXITCODE -eq 0) {
            # Refresh PATH in this process in case winget added the compiler directory.
            $env:PATH = [Environment]::GetEnvironmentVariable("PATH", "Machine") + ";" + [Environment]::GetEnvironmentVariable("PATH", "User")
            $iscc = Find-InnoSetupCompiler
        }
    }

    if (-not $iscc) {
        throw "Inno Setup 6 compiler ISCC.exe was not found. The portable build was created, but the installer was not. Install Inno Setup 6 (winget install --id JRSoftware.InnoSetup --exact), then rerun the script."
    }
}

Write-Host "== 3/3 Prepare WebView2 and build installer ==" -ForegroundColor Cyan
# Microsoft Evergreen WebView2 Bootstrapper. Inno Setup silently downloads and
# installs the Runtime if it is missing; the Runtime is not bundled in the installer.
$WebView2Bootstrapper = Join-Path $PSScriptRoot "WebView2Setup.exe"
try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    Write-Host "Downloading the WebView2 Evergreen Bootstrapper from Microsoft..."
    Invoke-WebRequest -UseBasicParsing -Uri "https://go.microsoft.com/fwlink/p/?LinkId=2124701" -OutFile $WebView2Bootstrapper
    if (-not (Test-Path $WebView2Bootstrapper) -or (Get-Item $WebView2Bootstrapper).Length -lt 100KB) {
        throw "The downloaded WebView2 Bootstrapper is invalid"
    }

    & $iscc (Join-Path $PSScriptRoot "MusicDock.iss")
    if ($LASTEXITCODE -ne 0) { throw "Inno Setup compilation failed" }
}
finally {
    if (Test-Path $WebView2Bootstrapper) {
        Remove-Item $WebView2Bootstrapper -Force
    }
}

Write-Host ""
$InstallerDir = Join-Path $Root "dist\installer"
if (-not (Test-Path $InstallerDir)) {
    throw "Installer output directory does not exist: $InstallerDir"
}
Get-ChildItem $InstallerDir -File -Filter '*.exe' | ForEach-Object {
    Write-Host ('Installer: {0} ({1:N1} MB)' -f $_.FullName, ($_.Length / 1MB)) -ForegroundColor Green
}
