$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$lab="$cache/phase2";$bt="$lab/sdk/build-tools/35.0.0";$platform="$lab/sdk/platforms/android-35/android.jar"
$build="$lab/editor"; New-Item -ItemType Directory -Force "$build/classes","$build/dex" | Out-Null
& javac -encoding UTF-8 --release 11 -classpath $platform -d "$build/classes" "$root/android/Editor.java" "$root/android/StripTest.java"
if($LASTEXITCODE){throw "javac failed"}
& "$bt/d8.bat" --min-api 28 --lib $platform --output "$build/dex" "$build/classes/lab/keyboard/fixture/Editor.class" "$build/classes/lab/keyboard/fixture/StripTest.class"
if($LASTEXITCODE){throw "D8 failed"}
& "$bt/aapt.exe" package -f -M "$root/android/AndroidManifest.xml" -A "$build/assets" -I $platform -F "$build/unsigned.apk"
if($LASTEXITCODE){throw "aapt failed"}
Push-Location "$build/dex"
try { & "$bt/aapt.exe" add "$build/unsigned.apk" classes.dex; if($LASTEXITCODE){throw "dex packaging failed"} } finally {Pop-Location}
& "$bt/zipalign.exe" -f 4 "$build/unsigned.apk" "$build/aligned.apk"
if($LASTEXITCODE){throw "zipalign failed"}
if(!(Test-Path "$build/fixture.jks")){
    & keytool -genkeypair -noprompt -storepass android -keypass android -keystore "$build/fixture.jks" -alias local-test -keyalg RSA -validity 3650 -dname "CN=Local Emulator Fixture"
    if($LASTEXITCODE){throw "local test key creation failed"}
}
& "$bt/apksigner.bat" sign --ks "$build/fixture.jks" --ks-pass pass:android --out "$build/editor.apk" "$build/aligned.apk"
if($LASTEXITCODE){throw "apksigner failed"}

