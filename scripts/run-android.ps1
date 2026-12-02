param([Parameter(Mandatory=$true)][string]$Serial,[switch]$Specialist,[switch]$Blend,[switch]$Lean)
$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$lab=Join-Path $cache phase2
$sdk="$lab/sdk"; $platform="$sdk/platforms/android-35/android.jar"; $adb="$sdk/platform-tools/adb.exe"
$env:ANDROID_USER_HOME="$lab/android-home"
$build="$lab/android-probe"; New-Item -ItemType Directory -Force $build | Out-Null
if(!(Test-Path "$lab/ort/classes.jar")){[IO.Compression.ZipFile]::ExtractToDirectory("$lab/ort.aar","$lab/ort")}
& javac -encoding UTF-8 --release 11 -classpath "$platform;$lab/ort/classes.jar" -d $build "$root/android/Replay.java" "$root/android/Specialist.java"
if($LASTEXITCODE){throw "javac failed"}
& "$sdk/build-tools/35.0.0/d8.bat" --min-api 28 --lib $platform --output "$build/probe.jar" "$build/lab/keyboard/Replay.class" "$build/lab/keyboard/Specialist.class" "$lab/ort/classes.jar"
if($LASTEXITCODE){throw "D8 failed"}
$abi=(& $adb -s $Serial shell getprop ro.product.cpu.abi).Trim()
if($LASTEXITCODE -or $abi -notin @("arm64-v8a","x86_64")){throw "Select an authorized arm64 or x86_64 Android device"}
$remote="/data/local/tmp/keyboard-lab-phase2"
& $adb -s $Serial shell mkdir -p $remote
if($LASTEXITCODE){throw "Device directory unavailable"}
foreach($file in @("$build/probe.jar","$lab/ort/jni/$abi/libonnxruntime.so","$lab/ort/jni/$abi/libonnxruntime4j_jni.so","$lab/context.onnx","$lab/lex.bin","$lab/parity.tsv")){
    & $adb -s $Serial push $file "$remote/"
    if($LASTEXITCODE){throw "adb push failed for $file"}
}
$entry="Replay"
if($Specialist -or $Blend){
    $entry="Specialist"
    foreach($name in @("de33-int8.onnx","de33-parity.tsv")){
        & $adb -s $Serial push "$lab/$name" "$remote/$name"
        if($LASTEXITCODE){throw "Specialist artifact transfer failed"}
    }
}
$mode=""
if($Blend){
    $entry="Replay";$mode="blend"
    if($Lean){$mode="blend lean"}
    foreach($name in @("specialist-map.bin","blend-parity.tsv")){
        & $adb -s $Serial push "$lab/$name" "$remote/$name"
        if($LASTEXITCODE){throw "Bilingual blend transfer failed"}
    }
}
& $adb -s $Serial shell "chmod 444 $remote/probe.jar && LD_LIBRARY_PATH=$remote dalvikvm -Xmx512m -Djava.library.path=$remote -cp $remote/probe.jar lab.keyboard.$entry $remote $mode"
if($LASTEXITCODE){throw "Android probe failed"}

