$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$lab="$cache/phase2"
$env:ANDROID_HOME="$lab/sdk";$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:ANDROID_USER_HOME="$lab/android-home";$env:ANDROID_AVD_HOME="$lab/avd"
$adb="$lab/sdk/platform-tools/adb.exe"
if((& $adb devices) -match 'emulator-5576\s+device'){
    $avd=(& $adb -s emulator-5576 emu avd name)
    if($avd -notcontains "KeyboardLab35"){throw "Port 5576 belongs to another AVD"}
} else {
    Start-Process -WindowStyle Hidden -FilePath "$lab/sdk/emulator/emulator.exe" -ArgumentList @('-avd','KeyboardLab35','-port','5576','-no-window','-no-audio','-no-boot-anim','-no-snapshot','-gpu','swiftshader_indirect','-cores','2','-memory','2048') -RedirectStandardOutput "$lab/emulator.log" -RedirectStandardError "$lab/emulator.err"
}
$deadline=(Get-Date).AddMinutes(3)
while((Get-Date) -lt $deadline){
    if((& $adb -s emulator-5576 shell getprop sys.boot_completed 2>$null) -eq '1'){return}
    Start-Sleep -Seconds 2
}
throw "AVD boot timeout; inspect the emulator log"

