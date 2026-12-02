$ErrorActionPreference="Stop"
$root=Split-Path $PSScriptRoot
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $root)) work}
$py="$cache/phase2/venv/Scripts/python.exe"
foreach($script in @("train","german","generative","evaluate","constrained","learning_trial","correction","device_pack","strip_fixture","export_specialist","integrated")){
    $modelArgs=if($script -eq "generative"){@("gemma","lfm")}else{@()}
    & $py -u "$root/src/$script.py" @modelArgs
    if($LASTEXITCODE){throw "$script failed"}
}

