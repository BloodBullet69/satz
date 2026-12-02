# Builds the comparison harness (ink.satz.compare) with the SDK from the local cache.
# Signed with a throwaway debug key in the output folder, never with the release key.
param([string]$Out = "$env:TEMP\satz-compare-build")
$ErrorActionPreference = "Stop"
$cache = if ($env:KEYBOARD_CACHE) { $env:KEYBOARD_CACHE } else { throw "KEYBOARD_CACHE not set" }
$sdk = "$cache/phase2/sdk"; $bt = "$sdk/build-tools/35.0.0"; $platform = "$sdk/platforms/android-35/android.jar"
function check($step) { if ($LASTEXITCODE) { throw "$step failed" } }
Remove-Item -Recurse -Force "$Out/classes", "$Out/dex" -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$Out/classes", "$Out/dex" | Out-Null
$files = Get-ChildItem -Recurse "$PSScriptRoot/src/*.java" | Select-Object -ExpandProperty FullName
& javac -encoding UTF-8 --release 11 -classpath $platform -d "$Out/classes" @files; check "Compile"
& jar cf "$Out/harness.jar" -C "$Out/classes" .; check "Jar"
& "$bt/d8.bat" --min-api 28 --release --lib $platform --output "$Out/dex" "$Out/harness.jar"; check "Dex"
& "$bt/aapt.exe" package -f -M "$PSScriptRoot/AndroidManifest.xml" -I $platform -F "$Out/harness.apk"; check "Package"
Push-Location "$Out/dex"; try { & "$bt/aapt.exe" add "$Out/harness.apk" classes.dex | Out-Null; check "Add DEX" } finally { Pop-Location }
& "$bt/zipalign.exe" -f 4 "$Out/harness.apk" "$Out/aligned.apk"; check "Align"
if (!(Test-Path "$Out/debug.p12")) { cmd /c "keytool -genkeypair -keystore `"$Out/debug.p12`" -storetype PKCS12 -storepass android -alias debug -keyalg RSA -keysize 2048 -validity 3650 -dname `"CN=Satz compare harness`" 2>nul"; check "Key" }
& "$bt/apksigner.bat" sign --ks "$Out/debug.p12" --ks-pass pass:android --out "$Out/satz-compare.apk" "$Out/aligned.apk"; check "Sign"
Write-Host "$Out/satz-compare.apk"
