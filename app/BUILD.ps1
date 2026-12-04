param([switch]$Install,[string]$Serial="emulator-5576")
$ErrorActionPreference="Stop"
$repo=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $repo)) work}
$lab="$cache/phase2";$build="$cache/phase3/build";$bt="$lab/sdk/build-tools/35.0.0";$platform="$lab/sdk/platforms/android-35/android.jar"
$apk=Join-Path (Split-Path $repo) 'Satz-Keyboard-0.8.5.apk'
& "$PSScriptRoot/tools/VOICE-ASSETS.ps1" -Cache $cache
$voice="$cache/047"
New-Item -ItemType Directory -Force "$build/classes","$build/dex","$build/key" | Out-Null
if(!(Test-Path "$lab/ort/classes.jar")){
    $runtime=Get-Content "$repo/assets.lock.json" -Raw | ConvertFrom-Json | Where-Object path -eq 'phase2/ort.aar'
    if(!$runtime -or !(Test-Path "$lab/ort.aar") -or (Get-FileHash "$lab/ort.aar").Hash -ne $runtime.sha256){throw "Restore the pinned Android runtime using scripts/assets.py before building"}
    [IO.Compression.ZipFile]::ExtractToDirectory("$lab/ort.aar","$lab/ort")
}
Get-ChildItem -LiteralPath "$build/classes" -Filter *.class -Recurse -File | ForEach-Object {Remove-Item -LiteralPath $_.FullName}
if(!(Test-Path "$PSScriptRoot/assets/context.onnx") -or !(Test-Path "$PSScriptRoot/assets/lex.pack")){throw "Restore the release assets from Git or regenerate them using app/engine2/REPRODUCE.md"}
$files=Get-ChildItem "$PSScriptRoot/src" -Recurse -Filter *.java | Select-Object -ExpandProperty FullName
$generated=New-Item -ItemType Directory -Force "$build/generated"
& "$bt/aapt.exe" package -f -m -J $generated.FullName -M "$PSScriptRoot/AndroidManifest.xml" -S "$PSScriptRoot/res" -I $platform
if($LASTEXITCODE){throw "Resource ID generation failed"}
$files+=Join-Path $generated.FullName 'ink/satz/keyboard/R.java'
& javac -encoding UTF-8 --release 11 -classpath "$platform;$lab/ort/classes.jar;$voice/sherpa/classes.jar;$voice/kotlin-stdlib.jar" -d "$build/classes" @files
if($LASTEXITCODE){throw "Java compilation failed"}
& jar cf "$build/satz.jar" -C "$build/classes" .
if($LASTEXITCODE){throw "JAR packaging failed"}
& "$bt/d8.bat" --min-api 28 --release --lib $platform --output "$build/dex" "$build/satz.jar" "$lab/ort/classes.jar" "$voice/sherpa/classes.jar" "$voice/kotlin-stdlib.jar"
if($LASTEXITCODE){throw "DEX compilation failed"}
& "$bt/aapt.exe" package -f -M "$PSScriptRoot/AndroidManifest.xml" -S "$PSScriptRoot/res" -A "$PSScriptRoot/assets" -I $platform -F "$build/unsigned.apk"
if($LASTEXITCODE){throw "Resource packaging failed"}
foreach($abi in @("arm64-v8a","x86_64")){
    New-Item -ItemType Directory -Force "$build/lib/$abi" | Out-Null
    Copy-Item "$lab/ort/jni/$abi/*.so" "$build/lib/$abi" -Force
}
Copy-Item "$build/dex/classes.dex" "$build/classes.dex" -Force
Push-Location $build
try{
    $libs=Get-ChildItem lib -Recurse -Filter *.so | ForEach-Object {$_.FullName.Substring($build.Length+1).Replace('\','/')}
    & "$bt/aapt.exe" add unsigned.apk classes.dex @libs | Out-Null
    if($LASTEXITCODE){throw "Native library packaging failed"}
}finally{Pop-Location}
Push-Location "$voice/sherpa/jni"
try{
    foreach($abi in @("arm64-v8a","x86_64")){
        New-Item "$voice/model/lib/$abi" -ItemType Directory -Force | Out-Null
        Copy-Item "$abi/libsherpa-onnx-jni.so" "$voice/model/lib/$abi/" -Force
    }
}finally{Pop-Location}
# The speech model is not in the APK (since 0.8.0): it is imported on the dictation page. Only the native library goes in, uncompressed.
& jar uf0 "$build/unsigned.apk" -C "$voice/model" lib
if($LASTEXITCODE){throw "Speech library packaging failed"}
& "$bt/zipalign.exe" -f -P 16 4 "$build/unsigned.apk" "$build/aligned.apk"
if($LASTEXITCODE){throw "zipalign failed"}
$key="$build/key/satz.p12";$pw="$build/key/password"
if(!(Test-Path $key)){
    $bytes=New-Object 'byte[]' 32;[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    [IO.File]::WriteAllText($pw,[Convert]::ToBase64String($bytes))
    & keytool -genkeypair -noprompt -keystore $key -storetype PKCS12 -storepass:file $pw -alias satz -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Satz Local Development"
    if($LASTEXITCODE){throw "Local signing key creation failed"}
}
& "$bt/apksigner.bat" sign --ks $key --ks-pass "file:$pw" --v4-signing-enabled false --out $apk "$build/aligned.apk"
if($LASTEXITCODE){throw "Signing failed"}
& "$bt/apksigner.bat" verify --verbose $apk
if($LASTEXITCODE){throw "APK signature failed"}
if($Install){& "$lab/sdk/platform-tools/adb.exe" -s $Serial install -r $apk;if($LASTEXITCODE){throw "Install failed"}}

