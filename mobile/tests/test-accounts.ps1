# Pass the serial of a disposable emulator. The test APK has a separate ID and no INTERNET permission.
param([Parameter(Mandatory)][string]$Serial,[string]$Adb="adb")
$ErrorActionPreference='Stop'
if ($Serial -notmatch '^emulator-\d+$') {throw "Use an Android emulator."}
$mobile=(Resolve-Path "$PSScriptRoot/..").Path
$work=Join-Path $mobile ("android/build/session-"+[guid]::NewGuid().ToString('N'))
$root=Join-Path $work 'android'
New-Item -ItemType Directory -Path $root -Force | Out-Null
Copy-Item -LiteralPath "$mobile/shared" -Destination $work -Recurse
foreach ($path in 'build.ps1','src','res') {Copy-Item -LiteralPath "$mobile/android/$path" -Destination $root -Recurse}
# The synthetic application ID puts AAPT's generated R in a different namespace.
foreach ($file in 'Main.java','Player.java') {
    $source="$root/src/com/ruic/musicdock/$file"
    $text=(Get-Content -LiteralPath $source -Raw).Replace('package com.ruic.musicdock;','package com.ruic.musicdock; import com.ruic.musicdock.sessiontest.R;')
    Set-Content -LiteralPath $source -Value $text -Encoding utf8NoBOM
}
foreach ($test in 'TrackTest.java','SessionProbe.java') {Copy-Item -LiteralPath "$PSScriptRoot/$test" -Destination "$root/src/com/ruic/musicdock"}
@"
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.ruic.musicdock.sessiontest">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
    <application android:allowBackup="false">
        <activity android:name="com.ruic.musicdock.SessionProbe" android:exported="true"/>
    </application>
</manifest>
"@ | Set-Content -LiteralPath "$root/AndroidManifest.xml" -Encoding utf8NoBOM
& "$root/build.ps1" | Out-Null
$apk=(Get-ChildItem "$root/build" -Filter '*-test.apk').FullName
$pkg='com.ruic.musicdock.sessiontest'
function Invoke-SessionTestAdb {
    & $Adb -s $Serial @args
    if ($LASTEXITCODE) {throw 'Emulator command failed'}
}
Invoke-SessionTestAdb install -r $apk
foreach ($phase in 'write','restore','cleared') {
    Invoke-SessionTestAdb shell am force-stop $pkg
    Invoke-SessionTestAdb shell am start -W -n "$pkg/com.ruic.musicdock.SessionProbe" --es phase $phase | Out-Null
    $proc=Invoke-SessionTestAdb shell pidof $pkg
    if(!$proc){throw "Probe did not start"}
    $ok=$false
    for ($i=0;$i -lt 24;$i++) {
        Start-Sleep -Milliseconds 250
        $logs=Invoke-SessionTestAdb logcat -d --pid=$proc -s DockSessionProbe:I AndroidRuntime:E
        if($logs -match "PASS $phase"){$ok=$true;break}
        if($logs -match 'FATAL EXCEPTION'){break}
    }
    if(!$ok){$logs;throw "Failed $phase"}
    "PASS $phase"
}
Invoke-SessionTestAdb shell am force-stop $pkg
