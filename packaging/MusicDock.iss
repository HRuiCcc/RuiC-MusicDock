; MusicDock Windows 安装包（Inno Setup 6）
; 编译：由 packaging/build_windows.ps1 下载微软 WebView2 Bootstrapper 后调用 ISCC
; 产物：dist\installer\MusicDock-Setup-<版本>.exe
;
; 单用户安装，不需要管理员权限。若缺少 Evergreen WebView2 Runtime，
; 安装器会先静默运行微软官方 Bootstrapper，再安装 MusicDock。

#define AppName "MusicDock"
#define AppNameCn "音乐坞"
#define AppVersion GetEnv("MUSICDOCK_VERSION")
#define AppPublisher "HRuiCcc"
#define AppUrl "https://github.com/HRuiCcc/RuiC-MusicDock"
#define AppExe "MusicDock.exe"

[Setup]
CloseApplications=yes
RestartApplications=no
AppId={{9C4E2F71-3B58-4A0D-8E27-6F1B5D9A4C63}
AppName={#AppName} {#AppNameCn}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppNameCn} {#AppVersion}
AppPublisher={#AppPublisher}
AppPublisherURL={#AppUrl}
AppSupportURL={#AppUrl}
AppUpdatesURL={#AppUrl}
DefaultDirName={localappdata}\Programs\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
OutputDir=..\dist\installer
OutputBaseFilename={#AppName}-Setup-{#AppVersion}
SetupIconFile=musicdock.ico
UninstallDisplayIcon={app}\{#AppExe}
UninstallDisplayName={#AppName} {#AppNameCn}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0

[Languages]
Name: "chinesesimp"; MessagesFile: "Languages\ChineseSimplified.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "创建桌面快捷方式"; GroupDescription: "附加任务："; Flags: checkedonce
Name: "autostart"; Description: "开机自动启动（可选）"; GroupDescription: "附加任务："; Flags: unchecked

[InstallDelete]
Type: files; Name: "{group}\停止 MusicDock.lnk"

[Files]
Source: "..\dist\{#AppName}\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion
; Embed the official Microsoft Evergreen WebView2 bootstrapper in the installer.
Source: "WebView2Setup.exe"; Flags: dontcopy

[Icons]
Name: "{group}\{#AppName} {#AppNameCn}"; Filename: "{app}\{#AppExe}"; IconFilename: "{app}\{#AppExe}"
Name: "{group}\卸载 {#AppName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#AppName} {#AppNameCn}"; Filename: "{app}\{#AppExe}"; IconFilename: "{app}\{#AppExe}"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "{#AppName}"; ValueData: """{app}\{#AppExe}"""; Flags: uninsdeletevalue; Tasks: autostart

[Run]
Filename: "{app}\{#AppExe}"; Description: "立即启动 {#AppName}"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
Type: filesandordirs; Name: "{app}\_internal"

[Code]
function RuntimeRegisteredAt(RootKey: Integer): Boolean;
var
  SubKeys: TArrayOfString;
  I: Integer;
  RuntimeName, RuntimeVersion: String;
  KeyPath: String;
begin
  Result := False;
  if not RegGetSubkeyNames(RootKey, 'SOFTWARE\Microsoft\EdgeUpdate\Clients', SubKeys) then
    Exit;
  for I := 0 to GetArrayLength(SubKeys) - 1 do
  begin
    KeyPath := 'SOFTWARE\Microsoft\EdgeUpdate\Clients\' + SubKeys[I];
    RuntimeName := '';
    RuntimeVersion := '';
    if RegQueryStringValue(RootKey, KeyPath, 'name', RuntimeName) and
       (CompareText(RuntimeName, 'Microsoft Edge WebView2 Runtime') = 0) and
       RegQueryStringValue(RootKey, KeyPath, 'pv', RuntimeVersion) and
       (RuntimeVersion <> '') and (RuntimeVersion <> '0.0.0.0') then
    begin
      Result := True;
      Exit;
    end;
  end;
end;

function IsWebView2RuntimeInstalled: Boolean;
begin
  Result :=
    RuntimeRegisteredAt(HKLM64) or
    RuntimeRegisteredAt(HKLM32) or
    RuntimeRegisteredAt(HKCU);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  ResultCode: Integer;
begin
  Result := '';
  NeedsRestart := False;

  if IsWebView2RuntimeInstalled then
  begin
    Log('Microsoft Edge WebView2 Runtime is already installed.');
    Exit;
  end;

  Log('WebView2 Runtime not found; installing Microsoft Evergreen Runtime.');
  try
    ExtractTemporaryFile('WebView2Setup.exe');
  except
    Result := '无法提取 WebView2 安装组件。请重新下载 MusicDock 安装程序。';
    Exit;
  end;

  if not Exec(ExpandConstant('{tmp}\WebView2Setup.exe'),
      '/silent /install', '', SW_HIDE, ewWaitUntilTerminated, ResultCode) then
  begin
    Result := '无法启动 Microsoft WebView2 Runtime 安装程序。';
    Exit;
  end;

  if (ResultCode <> 0) and (ResultCode <> 3010) then
  begin
    Result := 'WebView2 Runtime 安装失败，退出代码：' + IntToStr(ResultCode) +
      '。请检查网络连接后重试。';
    Exit;
  end;

  NeedsRestart := (ResultCode = 3010);
  if not IsWebView2RuntimeInstalled then
  begin
    Result := 'WebView2 Runtime 安装程序已运行，但未检测到运行时。请重启后重试。';
    Exit;
  end;
end;
