@echo off
rem MusicDock launcher for Windows: install on first run, then start the server.
setlocal
cd /d "%~dp0"
set "PYTHONUTF8=1"

if not exist ".venv\Scripts\python.exe" (
  echo [MusicDock] First run: creating the venv and installing dependencies...
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$utf8 = New-Object System.Text.UTF8Encoding($false); [Console]::InputEncoding = $utf8; [Console]::OutputEncoding = $utf8; $OutputEncoding = $utf8; $PSDefaultParameterValues['*:Encoding'] = 'utf8'; & 'scripts\setup_windows.ps1'"
  if errorlevel 1 (
    echo.
    echo [MusicDock] Setup failed. Fix the error above, or run scripts\setup.bat manually.
    pause
    exit /b 1
  )
)

".venv\Scripts\python.exe" -m musicdock serve %*
if errorlevel 1 pause
