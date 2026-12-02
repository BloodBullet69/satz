param([ValidateSet("heliboard-strips","gboard-strips","heli-bilingual")][string]$Trial="heliboard-strips")
$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot;$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$lab="$cache/phase2";$adb="$lab/sdk/platform-tools/adb.exe";$serial="emulator-5576"
$env:ANDROID_USER_HOME="$lab/android-home"
if((& $adb -s $serial emu avd name) -notcontains "KeyboardLab35"){throw "This fixture targets the project AVD only"}
& $adb -s $serial shell cmd connectivity airplane-mode enable
& $adb -s $serial shell svc wifi disable
& $adb -s $serial shell settings put secure show_ime_with_hard_keyboard 1
& $adb -s $serial install -r "$lab/editor/editor.apk"
if($LASTEXITCODE){throw "Build the editor after generating fixtures"}
$more=@()
if($Trial -eq "gboard-strips"){
    $ime="com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
    $geometry="1710,1870,2023,1510,1630"
}else{
    & $adb -s $serial install -r "$lab/heliboard.apk"
    if($LASTEXITCODE){throw "HeliBoard installation failed"}
    $ime="helium314.keyboard/.latin.LatinIME";$geometry="1695,1855,2018,1500,1610"
    if($Trial -eq "heli-bilingual"){$more=@("-e","bilingual","yes")}
}
& $adb -s $serial shell ime enable $ime
& $adb -s $serial shell ime set $ime
if($LASTEXITCODE){throw "IME unavailable"}
& $adb -s $serial shell am instrument -w @more -e geometry $geometry lab.keyboard.fixture/.StripTest > "$lab/$Trial.log"
if($LASTEXITCODE -or (Get-Content "$lab/$Trial.log" -Raw) -notmatch 'INSTRUMENTATION_CODE: -1'){throw "UI replay failed"}

