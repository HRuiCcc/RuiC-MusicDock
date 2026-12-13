@echo off
setlocal
chcp 65001 >nul
cd /d "%~dp0.."
set "PYTHONUTF8=1"

echo.
echo [MusicDock] Building Windows dist directory...
echo [MusicDock] Output: dist\MusicDock
echo.

if not exist ".venv\Scripts\python.exe" (
    echo [MusicDock] Virtual environment not found. Running setup first...
    call "scripts\setup.bat"
    if errorlevel 1 (
        echo.
        echo [MusicDock] Setup failed.
        pause
        exit /b 1
    )
)

set "MUSICDOCK_DIST_ONLY=1"
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -Command "$utf8 = New-Object System.Text.UTF8Encoding($false); [Console]::InputEncoding = $utf8; [Console]::OutputEncoding = $utf8; $OutputEncoding = $utf8; $PSDefaultParameterValues['*:Encoding'] = 'utf8'; & '.\packaging\build_windows.ps1'"
set "BUILD_EXIT=%ERRORLEVEL%"
set "MUSICDOCK_DIST_ONLY="

if not "%BUILD_EXIT%"=="0" (
    echo.
    echo [MusicDock] Build failed with exit code %BUILD_EXIT%.
    pause
    exit /b %BUILD_EXIT%
)

echo.
echo [MusicDock] Build completed.
echo [MusicDock] dist\MusicDock\MusicDock.exe
echo.
pause
exit /b 0
