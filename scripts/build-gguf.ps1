param([ValidateSet("arm64-v8a","x86_64")] [string]$Abi="arm64-v8a")
$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$lab=Join-Path $cache phase2
$bin="$lab/venv/Scripts"
$env:PATH="$bin;$env:PATH"
$build="$lab/build-$Abi"
$ndk="$lab/sdk/ndk/27.3.13750724"
# Omit host CPU autodetection in both cross builds.
& "$bin/cmake.exe" -S "$lab/upstream/llama.cpp-b8143" -B $build -G Ninja "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" "-DANDROID_ABI=$Abi" -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DLLAMA_CURL=OFF -DLLAMA_BUILD_SERVER=OFF -DLLAMA_BUILD_TESTS=OFF -DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_FMA=OFF -DGGML_F16C=OFF -DGGML_BMI2=OFF
if($LASTEXITCODE){throw "CMake configure failed"}
& "$bin/cmake.exe" --build $build --target llama-simple llama-bench --parallel 6
if($LASTEXITCODE){throw "NDK build failed"}

