@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0.."
set "PYTHONUTF8=1"
set "MUSICDOCK_DIST_ONLY=1"

if not exist ".venv\Scripts\python.exe" (
  echo [MusicDock] Missing .venv. Run scripts\setup.bat first.
  pause
  exit /b 1
)

echo [MusicDock] Building portable dist...
powershell -NoProfile -ExecutionPolicy Bypass -File "packaging\build_windows.ps1"
if errorlevel 1 (
  echo.
  echo [MusicDock] Build failed.
  pause
  exit /b 1
)

echo.
echo [MusicDock] Done: dist\MusicDock\MusicDock.exe
pause
