param([Parameter(Mandatory=$true)][string]$Serial)
$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$lab="$cache/phase2";$adb="$lab/sdk/platform-tools/adb.exe"
$env:ANDROID_USER_HOME="$lab/android-home"
$abi=(& $adb -s $Serial shell getprop ro.product.cpu.abi).Trim()
if($LASTEXITCODE -or $abi -notin @("arm64-v8a","x86_64")){throw "Unknown or unauthorized device"}
$remote="/data/local/tmp/keyboard-lab-phase2"
& $adb -s $Serial shell mkdir -p $remote
foreach($tool in @("llama-simple","llama-bench")){
    & $adb -s $Serial push "$lab/build-$abi/bin/$tool" "$remote/$tool"
    if($LASTEXITCODE){throw "Missing cross build for $abi"}
    & $adb -s $Serial shell chmod 755 "$remote/$tool"
}
foreach($entry in @(@("gemma","$cache/gemma-q8.gguf"),@("lfm","$lab/lfm-q4.gguf"))){
    $name=$entry[0];$model=$entry[1]
    & $adb -s $Serial push $model "$remote/$name.gguf"
    if($LASTEXITCODE){throw "Model transfer failed"}
    & $adb -s $Serial shell "$remote/llama-simple -m $remote/$name.gguf -ngl 0 -n 6 'Wir treffen uns' 2>$remote/$name-smoke.log"
    if($LASTEXITCODE){throw "Android inference failed"}
    & $adb -s $Serial shell "$remote/llama-bench -m $remote/$name.gguf -ngl 0 -t 2 -p 32 -n 8 -r 5 -o json 2>$remote/$name-bench.log" > "$lab/$Serial-$name-bench.json"
    if($LASTEXITCODE){throw "Device benchmark failed"}
}

