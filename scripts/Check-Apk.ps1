param(
    [Parameter(Mandatory)][string]$Apk,
    [Parameter(Mandatory)][string]$Sdk
)

$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot
$apkPath=(Resolve-Path -LiteralPath $Apk).Path
$tools=Join-Path $Sdk 'build-tools/35.0.0'
& "$tools/apksigner.bat" verify --verbose $apkPath
if($LASTEXITCODE){throw 'APK signature verification failed.'}

$permissions=& "$tools/aapt.exe" dump permissions $apkPath
if($LASTEXITCODE -or 'package: ink.satz.keyboard' -cnotin $permissions){
    throw 'The APK package is not the Satz application.'
}
if(@($permissions | Where-Object {$_ -match '^\s*uses-permission'}).Count){
    throw 'The offline production APK must declare zero uses-permissions.'
}
$badging=& "$tools/aapt.exe" dump badging $apkPath
if($LASTEXITCODE -or 'application-debuggable' -cin $badging){throw 'Invalid or debuggable production APK.'}

$files=& git -C $repo ls-files -- app/assets/
if($LASTEXITCODE -or !$files){throw 'Cannot read the tracked APK asset inventory.'}
$expected=[Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
foreach($file in $files){[void]$expected.Add($file.Substring(4))}

$archive=[IO.Compression.ZipFile]::OpenRead($apkPath)
try{
    $seen=[Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach($entry in $archive.Entries){
        if(!$entry.FullName.StartsWith('assets/',[StringComparison]::Ordinal)){continue}
        if(!$expected.Contains($entry.FullName) -or !$seen.Add($entry.FullName)){
            throw "Unexpected or duplicate packaged asset: $($entry.FullName)"
        }
        $stream=$entry.Open()
        try{$packaged=(Get-FileHash -InputStream $stream -Algorithm SHA256).Hash}
        finally{$stream.Dispose()}
        $source=(Get-FileHash -LiteralPath (Join-Path "$repo/app" $entry.FullName) -Algorithm SHA256).Hash
        if($source -cne $packaged){throw "Packaged asset differs from the checkout: $($entry.FullName)"}
    }
    if(!$expected.SetEquals($seen)){throw 'One or more tracked application assets are missing from the APK.'}
    foreach($abi in @('arm64-v8a','x86_64')){
        if(!$archive.GetEntry("lib/$abi/libonnxruntime.so") -or !$archive.GetEntry("lib/$abi/libonnxruntime4j_jni.so")){
            throw "ONNX Runtime is incomplete for $abi."
        }
    }
}finally{$archive.Dispose()}
"Verified signed offline APK with $($expected.Count) tracked assets and both inference ABIs."
