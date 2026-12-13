$utf8 = New-Object System.Text.UTF8Encoding($false)
[Console]::InputEncoding = $utf8
[Console]::OutputEncoding = $utf8
$OutputEncoding = $utf8
$PSDefaultParameterValues['*:Encoding'] = 'utf8'

$ErrorActionPreference = "SilentlyContinue"
Stop-ScheduledTask -TaskName "MusicDock"
Unregister-ScheduledTask -TaskName "MusicDock" -Confirm:$false
Write-Host "已取消 MusicDock 登录自启。" -ForegroundColor Green
