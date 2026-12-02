param([string]$Serial="emulator-5576",[string[]]$Keyboards=@("v1","v2","gboard"),[string[]]$Studies=@("live","effort"),[switch]$Fresh,[string]$ResultsDirectory)
$ErrorActionPreference="Stop"
if($Serial -notmatch '^emulator-\d+$'){throw "Use the dedicated emulator with bilingual Gboard configured."}
$repo=Split-Path (Split-Path $PSScriptRoot)
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $repo)) work}
$adb="$cache/phase2/sdk/platform-tools/adb.exe"
$methods=@{v1="ink.satz.reference/ink.satz.SatzIME";v2="ink.satz.keyboard/ink.satz.SatzIME";gboard="com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"}
if(!$ResultsDirectory){$ResultsDirectory="$cache/engine2"}
New-Item -ItemType Directory -Force $ResultsDirectory | Out-Null
$before=(& $adb -s $Serial shell settings get secure default_input_method).Trim()
try{
    foreach($keyboard in $Keyboards){
        $method=$methods[$keyboard]
        if(!$method){throw "Unknown keyboard $keyboard"}
        & $adb -s $Serial shell ime set $method
        if((& $adb -s $Serial shell settings get secure default_input_method).Trim() -ne $method){throw "IME selection failed"}
        $label=if($keyboard -eq "gboard"){"gboard"}else{"satz"}
        foreach($study in $Studies){
            if($study -notin "live","effort","latency","damaged","same-day","editor-reuse","space-correction","short-space","hard-spelling"){throw "Unknown study $study"}
            $pkg=$method.Split('/')[0]
            $prefix=if($Fresh){"fresh-"}else{""}
            $bridge=$null;$extra=@()
            try{
                if($keyboard -eq "gboard" -and $study -notin "latency","space-correction","short-space"){
                    $reader="$cache/engine2/ocr/Scripts/python.exe"
                    if(!(Test-Path $reader)){throw "Set up local Windows OCR as described in REPRODUCE.md"}
                    $port=(& $adb -s $Serial forward tcp:0 localabstract:satz_visible_strip_qa).Trim()
                    if($port -notmatch '^\d+$'){throw "ADB failed to allocate an optical QA port"}
                    $capture=Join-Path "$cache/engine2/frames" ($prefix+$study+'-'+(Get-Date -Format yyyyMMdd-HHmmss))
                    New-Item -ItemType Directory -Force $capture | Out-Null
                    $bridge=Start-Process $reader -ArgumentList @("`"$PSScriptRoot/visible_strip.py`"","--port",$port,"--directory","`"$capture`"") -RedirectStandardError "$capture/reader-errors.txt" -WindowStyle Hidden -PassThru
                    $extra=@("-e","optical","yes")
                }
                if($Fresh){$extra+=@("-e","fresh","yes")}
                $data=& $adb -s $Serial shell am instrument -w -e ime $label -e pkg $pkg -e study $study @extra ink.satz.test/.PanelTest
            }finally{
                if($bridge){
                    & $adb -s $Serial forward --remove "tcp:$port"
                    if(!$bridge.WaitForExit(6000)){$bridge.Kill()}
                }
            }
            $data | Set-Content -Encoding utf8 "$ResultsDirectory/$prefix$keyboard-$study.log"
            if(!($data -contains "INSTRUMENTATION_CODE: -1")){throw "$keyboard $study failed"}
            $line=$data | Where-Object {$_ -like 'INSTRUMENTATION_RESULT: result=*'} | Select-Object -Last 1
            if(!$line){throw "Missing $study result"}
            $report=$line.Substring("INSTRUMENTATION_RESULT: result=".Length) | ConvertFrom-Json
            if($study -eq "latency"){
                if($report.attempts -ne 24 -or $report.visible_process_pss_kib -lt 1){throw "Incomplete latency trial"}
            }else{
                if(!$report.rows.Count){throw "Empty $study panel"}
                if($study -eq "short-space" -and ($report.rows.Count -ne 12 -or @($report.rows | Where-Object {!$_.input_valid}).Count)){throw "Short-word panel did not receive all twelve expected inputs"}
                if($Fresh -and $report.rows.Count -ne (@{live=48;effort=24;damaged=24}[$study])){throw "Incomplete fresh panel"}
                if($study -eq "effort" -and ($report.literal_safety.Count -ne 12 -or !$report.rows[0].effort)){throw "Effort fixture mismatch"}
            }
        }
    }
}finally{& $adb -s $Serial shell ime set $before}

