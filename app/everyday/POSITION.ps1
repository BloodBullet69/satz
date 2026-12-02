param([string]$Serial="emulator-5576",[Parameter(Mandatory=$true)][string]$ResultsDirectory)
$ErrorActionPreference="Stop"
if($Serial -notmatch '^emulator-\d+$'){throw "Use the dedicated emulator"}
$repo=Split-Path (Split-Path $PSScriptRoot)
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $repo)) work}
$adb="$cache/phase2/sdk/platform-tools/adb.exe"
$originalIme=(& $adb -s $Serial shell settings get secure default_input_method).Trim()
$prior=(& $adb -s $Serial shell cmd overlay list | Select-String '^\[x\] (com.android.internal.systemui.navbar.(?:gestural|twobutton|threebutton))$').Matches.Groups[1].Value
if(!$prior){throw "Missing original navigation overlay"}
New-Item -ItemType Directory -Force $ResultsDirectory | Out-Null
try{
    foreach($nav in "gestural","threebutton"){
        & $adb -s $Serial shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$nav"
        if($LASTEXITCODE){throw "Cannot change emulator navigation"}
        Start-Sleep -Seconds 1
        foreach($pkg in "reference","keyboard"){
            $ime="ink.satz.$pkg/ink.satz.SatzIME"
            & $adb -s $Serial shell ime set $ime
            $lines=& $adb -s $Serial shell am instrument -w -e ime satz -e study position ink.satz.test/.PanelTest
            $row=$lines | Where-Object {$_ -like 'INSTRUMENTATION_RESULT: result=*'}
            if(!$row -or !($lines -contains 'INSTRUMENTATION_CODE: -1')){throw ($lines -join " ")}
            $row.Substring("INSTRUMENTATION_RESULT: result=".Length) | ConvertFrom-Json | ConvertTo-Json | Set-Content -Encoding utf8 "$ResultsDirectory/position-$nav-$pkg.json"
        }
    }
}finally{
    & $adb -s $Serial shell cmd overlay enable-exclusive --category $prior
    & $adb -s $Serial shell ime set $originalIme
}

