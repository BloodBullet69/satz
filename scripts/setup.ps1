param([switch]$Android)
$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$lab="$cache/phase2"
& python "$PSScriptRoot/assets.py"
if($LASTEXITCODE){throw "Asset verification failed"}
if(!(Test-Path "$lab/venv/Scripts/python.exe")){ & python -m venv "$lab/venv";if($LASTEXITCODE){throw "venv failed"} }
& "$lab/venv/Scripts/python.exe" -m pip install -r "$root/requirements-windows.lock"
if($LASTEXITCODE){throw "Dependency installation failed"}
if($Android){
    $env:ANDROID_HOME="$lab/sdk";$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
    $env:ANDROID_USER_HOME="$lab/android-home";$env:ANDROID_AVD_HOME="$lab/avd"
    New-Item -ItemType Directory -Force $env:ANDROID_HOME,$env:ANDROID_USER_HOME,$env:ANDROID_AVD_HOME,"$lab/sdk/cmdline-tools" | Out-Null
    if(!(Test-Path "$lab/sdk/cmdline-tools/latest/bin/sdkmanager.bat")){
        Copy-Item -Recurse -LiteralPath "$lab/cli/cmdline-tools" -Destination "$lab/sdk/cmdline-tools/latest"
    }
    $mgr="$lab/sdk/cmdline-tools/latest/bin/sdkmanager.bat"
    & $mgr "--sdk_root=$lab/sdk" --licenses
    & $mgr "--sdk_root=$lab/sdk" 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0' 'ndk;27.3.13750724' 'emulator' 'system-images;android-35;google_apis;x86_64'
    if($LASTEXITCODE){throw "Android SDK installation failed"}
    if(!(Test-Path "$lab/avd/KeyboardLab35.avd/config.ini")){
        "no" | & "$lab/sdk/cmdline-tools/latest/bin/avdmanager.bat" create avd -n KeyboardLab35 -k 'system-images;android-35;google_apis;x86_64' -p "$lab/avd/KeyboardLab35.avd" --device pixel_6
        if($LASTEXITCODE){throw "AVD creation failed"}
    }
}

