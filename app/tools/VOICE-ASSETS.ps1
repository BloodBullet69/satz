param([Parameter(Mandatory)][string]$Cache)
$ErrorActionPreference="Stop"
$voice=Join-Path $Cache "047"
$model=Join-Path $Cache "046/voice"
New-Item $voice,$model -ItemType Directory -Force | Out-Null
function Get-Pinned($url,$file,$hash){
    if(!(Test-Path -LiteralPath $file)){
        Invoke-WebRequest $url -OutFile "$file.partial"
        if((Get-FileHash "$file.partial").Hash -ne $hash){throw "Unexpected download for $file"}
        Move-Item -LiteralPath "$file.partial" -Destination $file
    }elseif((Get-FileHash $file).Hash -ne $hash){throw "Unexpected cached file $file"}
}
Get-Pinned "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-static-link-onnxruntime-2.0.3.aar" "$voice/sherpa.aar" "7744a3a8f08f017d59c2d8ed8d9b700345561f5abe9f4e06dc6eaef3a0b977b4"
Get-Pinned "https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.2.21/kotlin-stdlib-2.2.21.jar" "$voice/kotlin-stdlib.jar" "6558a3d233da56a20934b32159f9db5f86ed5816ef098f78a2c223dc6abb79dd"
if(!(Test-Path "$voice/sherpa/classes.jar")){[IO.Compression.ZipFile]::ExtractToDirectory("$voice/sherpa.aar","$voice/sherpa")}
$base="https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/ed5d745623472f97cfc2e6c2916ee248798fc5a8"
$hashes=@{"encoder.int8.onnx"="1afbe69c1ffdabee94755f42e4daf1d93549131a3da11356bda84fcef0f2c479";"decoder.int8.onnx"="0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5";"joiner.int8.onnx"="cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98";"tokens.txt"="d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"}
$stage="$voice/model/assets/voice"
New-Item $stage -ItemType Directory -Force | Out-Null
foreach($name in $hashes.Keys){
    Get-Pinned "$base/$name" "$model/$name" $hashes[$name]
    if(!(Test-Path "$stage/$name")){Copy-Item "$model/$name" "$stage/$name"}
    elseif((Get-FileHash "$stage/$name").Hash -ne $hashes[$name]){throw "Staged voice asset differs: $name"}
}
