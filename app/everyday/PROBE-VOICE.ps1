param(
    [Parameter(Mandatory)][string]$Cache,
    [Parameter(Mandatory)][string]$Adb,
    [string]$Serial="emulator-5576"
)
$ErrorActionPreference="Stop"
if($Serial -notmatch '^emulator-\d+$'){throw "Select the dedicated x86_64 emulator."}
$files=[ordered]@{
    "encoder.int8.onnx"="1afbe69c1ffdabee94755f42e4daf1d93549131a3da11356bda84fcef0f2c479"
    "decoder.int8.onnx"="0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5"
    "joiner.int8.onnx"="cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98"
    "tokens.txt"="d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"
    "de.wav"="36d3c4845b9808a1656a2a2e92d884590e2db94389e6fe559643291ae0cd3710"
    "en.wav"="148b936b43ce7c546a866e64da059f0458aee2d65e617f16e9d94f06e8d99ed6"
}
$runtime="sherpa-onnx-v2.0.3-android-x86_64-termux-shared"
$files["$runtime/bin/sherpa-onnx-offline"]="67e35a665716bae5833959babb31c42e1cf2674041a30a0ba1cd7f1b0a3f7849"
$files["$runtime/lib/libonnxruntime.so"]="087e84297cad64acb823c3d901d6e0cc934e91add7cdb20da802cd1c0bea5c3e"
$files["data/data/com.termux/files/usr/lib/libc++_shared.so"]="39faf2d59346e65a18980f207794fab2f1faff8a8de3f087b8319a181fa16fbd"
$remote="/data/local/tmp/satz-parakeet-v3"
foreach($file in $files.Keys){
    if((Get-FileHash (Join-Path $Cache $file)).Hash -ne $files[$file]){throw "Unexpected content in $file"}
}
& $Adb -s $Serial shell mkdir -p $remote
if($LASTEXITCODE){throw "Cannot create emulator directory"}
foreach($file in $files.Keys){
    & $Adb -s $Serial push (Join-Path $Cache $file) "$remote/"
    if($LASTEXITCODE){throw "Copy failed for $file"}
}
& $Adb -s $Serial shell "cd $remote && chmod 700 sherpa-onnx-offline && LD_LIBRARY_PATH=. toybox time -v ./sherpa-onnx-offline --tokens=tokens.txt --encoder=encoder.int8.onnx --decoder=decoder.int8.onnx --joiner=joiner.int8.onnx --model-type=nemo_transducer --num-threads=2 de.wav en.wav"
if($LASTEXITCODE){throw "Recognition failed"}
