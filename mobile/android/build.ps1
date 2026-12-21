# Windows: PowerShell 7, JDK 17 and Android SDK platform/build-tools 35.
param(
  [string]$Jdk=$env:JAVA_HOME,
  [string]$Platform="$env:ANDROID_HOME\platforms\android-35",
  [string]$Tools="$env:ANDROID_HOME\build-tools\35.0.0",
  [string]$Key="$HOME\.android\debug.keystore"
)
$ErrorActionPreference='Stop'
$cache=Join-Path $HOME '.cache\musicdock-mobile'
if (!$Jdk -and (Test-Path "$cache\jdk-17.0.21.1+2\bin\java.exe")) { $Jdk="$cache\jdk-17.0.21.1+2" }
if (!$env:ANDROID_HOME) {
  if (!$PSBoundParameters.ContainsKey('Platform')) { $Platform="$cache\android-35" }
  if (!$PSBoundParameters.ContainsKey('Tools')) { $Tools="$cache\android-15" }
}
foreach ($required in "$Jdk\bin\javac.exe","$Platform\android.jar","$Tools\aapt2.exe") {
  if (!(Test-Path -LiteralPath $required)) { throw "Missing $required. Set JAVA_HOME and ANDROID_HOME or pass -Jdk, -Platform and -Tools." }
}
function Invoke-DockBuildStep([string]$command, [string[]]$arguments) {
  & $command @arguments
  if ($LASTEXITCODE -ne 0) {throw "Build failed at $command"}
}
Push-Location $PSScriptRoot
try {
  $jar="$Platform\android.jar"
  $out=Join-Path $PSScriptRoot 'build'
  $work=Join-Path $out ([guid]::NewGuid().ToString('N'))
  New-Item -ItemType Directory -Force "$work\classes","$work\gen" | Out-Null
  Invoke-DockBuildStep "$Tools\aapt2.exe" @('compile','--dir','res','-o',"$work\res.zip")
  Invoke-DockBuildStep "$Tools\aapt2.exe" @('link','-o',"$work\base.apk",'-I',$jar,'--manifest','AndroidManifest.xml','--java',"$work\gen",'-A','../shared',"$work\res.zip")
  $files=(Get-ChildItem -Path 'src',"$work\gen" -Recurse -File -Filter *.java).FullName
  Invoke-DockBuildStep "$Jdk\bin\javac.exe" (@('-encoding','UTF-8','-g:none','-source','8','-target','8','-bootclasspath',"$jar;$Tools\core-lambda-stubs.jar",'-d',"$work\classes")+$files)
  Invoke-DockBuildStep "$Jdk\bin\jar.exe" @('cf',"$work\classes.jar",'-C',"$work\classes",'.')
  Invoke-DockBuildStep "$Jdk\bin\java.exe" @('-cp',"$Tools\lib\d8.jar",'com.android.tools.r8.D8','--release','--min-api','26','--lib',$jar,'--output',$work,"$work\classes.jar")
  Invoke-DockBuildStep "$Jdk\bin\jar.exe" @('uf',"$work\base.apk",'-C',$work,'classes.dex')
  Invoke-DockBuildStep "$Tools\zipalign.exe" @('-f','4',"$work\base.apk","$out\unsigned.apk")
  if (!(Test-Path -LiteralPath $Key)) {
    New-Item -Force -ItemType Directory -Path (Split-Path $Key) | Out-Null
    Invoke-DockBuildStep "$Jdk\bin\keytool.exe" @('-genkeypair','-keystore',$Key,'-alias','androiddebugkey','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Android Debug,O=Android,C=US','-storepass','android','-keypass','android')
  }
  $apk="$out\MusicDock-2.1.1-Android-test.apk"
  Invoke-DockBuildStep "$Jdk\bin\java.exe" @('-jar',"$Tools\lib\apksigner.jar",'sign','--ks',$Key,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--v4-signing-enabled','false','--out',$apk,"$out\unsigned.apk")
  Invoke-DockBuildStep "$Jdk\bin\java.exe" @('-jar',"$Tools\lib\apksigner.jar",'verify','--verbose',$apk)
  Get-Item $apk | Select-Object FullName,Length
} finally { Pop-Location }
