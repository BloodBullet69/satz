param([string]$Serial="emulator-5576",[string[]]$Checks=@("lex","hybrid","learn","typing","speed","rotation","outside","audit","settings"),[string]$ResultsDirectory=$PSScriptRoot,[switch]$AnyBuild)
$ErrorActionPreference="Stop"
if($Serial -notmatch '^emulator-\d+$'){throw "Verification uses synthetic personal data and is intended for a dedicated emulator."}
$repo=Split-Path (Split-Path $PSScriptRoot)
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $repo)) work}
$lab="$cache/phase2";$build="$cache/phase3/build";$qa="$cache/phase3/tests"
$bt="$lab/sdk/build-tools/35.0.0";$platform="$lab/sdk/platforms/android-35/android.jar";$adb="$lab/sdk/platform-tools/adb.exe"
function check($step){if($LASTEXITCODE){throw "$step failed"}}
function touchCheck([string]$Runner,[string]$Mode){
    $report=& $adb -s $Serial shell am instrument -w -e mode $Mode "ink.satz.test/$Runner"
    $report | Write-Host
    $row=$report | Where-Object {$_ -like 'INSTRUMENTATION_RESULT: result=*'} | Select-Object -Last 1
    if(!$row -or !($report -contains 'INSTRUMENTATION_CODE: -1')){throw "Check $Mode ($Runner) failed"}
    $row.Substring("INSTRUMENTATION_RESULT: result=".Length) | ConvertFrom-Json
}
New-Item -ItemType Directory -Force "$qa/classes","$qa/dex","$qa/assets" | Out-Null
New-Item -ItemType Directory -Force $ResultsDirectory | Out-Null
& "$lab/venv/Scripts/python" "$PSScriptRoot/probes.py" "$qa/assets/probes.tsv";check "Replay generation"
if(Test-Path "$cache/engine2/panels.json"){
    if("editor-replay" -in $Checks -or "space-replay" -in $Checks){
        & "$lab/venv/Scripts/python" "$repo/app/everyday/replay.py" "$qa/assets/everyday.tsv";check "Editor replay generation"
    }
    & "$lab/venv/Scripts/python" "$repo/app/engine2/panel.py" "$qa/assets/live.tsv" "$qa/assets/mistaps.tsv";check "Live panel generation"
    & "$lab/venv/Scripts/python" "$repo/app/engine2/fresh_panel.py" "$qa/assets";check "Independent panel generation"
}
if("reference-spelling" -in $Checks -or "external-spelling" -in $Checks -or "repair-strip" -in $Checks){
    & "$lab/venv/Scripts/python" "$repo/app/everyday/spelling_reference.py" "$cache/phone-feedback" "$qa/assets/reference-spelling.tsv";check "Spelling references"
}
if("external-spelling" -in $Checks -or "repair-strip" -in $Checks){
    & "$lab/venv/Scripts/python" "$repo/app/everyday/spelling_external.py" "$cache/042/words.csv" "$qa/assets/external-spelling.tsv" "$qa/assets/reference-spelling.tsv";check "Independent English spelling panel"
}
if("writer-replay-dev" -in $Checks -or "writer-replay-held" -in $Checks){
    & "$lab/venv/Scripts/python" "$repo/app/everyday/writer_replay.py" "$qa/assets/writers.tsv";check "Chronological writer replay"
}
# Since 0.8.0 the APK carries no speech model: checks that recognize speech first import an archive built from the local cache, with the same files as the published one (VoiceChecks.importModel).
if(($Checks | Where-Object {$_ -in "speech","voice-gestures","voice-retry"}) -and "voice-model" -notin $Checks){$Checks=@("voice-model")+$Checks}
if("voice-model" -in $Checks){
    $zip="$cache/voice-archive/satz-voice-parakeet-v3.zip"
    if(!(Test-Path $zip)){New-Item -ItemType Directory -Force (Split-Path $zip) | Out-Null;& "$lab/venv/Scripts/python" -I "$repo/scripts/voice/archive.py" --voice "$cache/046/voice" --out $zip;check "Speech model archive"}
    & $adb -s $Serial push $zip /data/local/tmp/satz-voice-parakeet-v3.zip | Out-Null;check "Push speech model archive"
    & $adb -s $Serial shell chmod 644 /data/local/tmp/satz-voice-parakeet-v3.zip;check "Speech model archive readable"
}
if("speech" -in $Checks -or "seed-public-voice" -in $Checks){
    & "$lab/venv/Scripts/python" "$PSScriptRoot/voice_fixtures.py" "$cache/046/voice" "$qa/assets";check "Public speech fixtures"
}
if("short-context" -in $Checks){
    & "$lab/venv/Scripts/python" "$repo/app/everyday/short_context.py" $cache "$qa/assets/short-context.tsv";check "Short correction panel"
}
if("e2e" -in $Checks){
    # G2-lite: public Satz-Tippspuren (frozen set zw-dev, app/everyday/tipp_zwilling.py) with the desktop decision per word.
    & "$lab/venv/Scripts/python" "$repo/app/everyday/zwilling_e2e.py" --set zw-dev --typist normal --sentences 20 "$qa/assets/e2e.jsonl";check "End-to-end traces"
}
if("rare-spelling" -in $Checks){
    & "$lab/venv/Scripts/python" "$repo/app/everyday/rare_spelling.py" "$qa/assets/rare-spelling.tsv";check "Rare word selection"
}
$files=Get-ChildItem "$PSScriptRoot/*.java" | Select-Object -ExpandProperty FullName
& javac -encoding UTF-8 --release 11 -classpath "$platform;$build/satz.jar;$lab/ort/classes.jar" -d "$qa/classes" @files;check "Compile"
& jar cf "$qa/tests.jar" -C "$qa/classes" .;check "Jar"
& "$bt/d8.bat" --min-api 28 --release --lib $platform --classpath "$build/satz.jar" --output "$qa/dex" "$qa/tests.jar";check "Dex"
& "$bt/aapt.exe" package -f -M "$PSScriptRoot/manifest/AndroidManifest.xml" -S "$PSScriptRoot/manifest/res" -A "$qa/assets" -I $platform -F "$qa/test.apk";check "Package"
Push-Location "$qa/dex";try{& "$bt/aapt.exe" add "$qa/test.apk" classes.dex | Out-Null;check "Add DEX"}finally{Pop-Location}
& "$bt/zipalign.exe" -f 4 "$qa/test.apk" "$qa/aligned.apk";check "Align"
& "$bt/apksigner.bat" sign --ks "$build/key/satz.p12" --ks-pass "file:$build/key/password" --out "$qa/signed.apk" "$qa/aligned.apk";check "Sign"
& $adb -s $Serial install -r "$qa/signed.apk";check "Install fixture"
# The checks run against the Satz installed on the emulator, not against the build: a different installed version would be
# checked unnoticed (#355). Its code must be the code of the last build (classes.dex); install it with BUILD.ps1 -Install.
if(!$AnyBuild){
    $path=(& $adb -s $Serial shell pm path ink.satz.keyboard | Where-Object {$_ -like 'package:*base.apk'} | Select-Object -First 1)
    if(!$path){throw "Satz is not installed on ${Serial}: install the build first (app/BUILD.ps1 -Install -Serial $Serial)"}
    $installed="$qa/installed.apk";& $adb -s $Serial pull $path.Substring(8).Trim() $installed | Out-Null;check "Pull installed Satz"
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip=[IO.Compression.ZipFile]::OpenRead($installed)
    try{$entry=$zip.GetEntry("classes.dex");$sha=[Security.Cryptography.SHA256]::Create();$stream=$entry.Open();try{$have=[BitConverter]::ToString($sha.ComputeHash($stream)).Replace("-","")}finally{$stream.Dispose()}}
    finally{$zip.Dispose()}
    $want=(Get-FileHash -Algorithm SHA256 "$build/classes.dex").Hash
    if($have -ne $want){throw "The Satz installed on $Serial is not the last build (classes.dex differs): install it with app/BUILD.ps1 -Install -Serial $Serial, or pass -AnyBuild to check the installed one on purpose"}
}
& $adb -s $Serial shell ime enable ink.satz.keyboard/ink.satz.SatzIME
& $adb -s $Serial shell ime set ink.satz.keyboard/ink.satz.SatzIME
foreach($mode in $Checks){
    if($mode -eq "personal-multi-repair"){
        $stages=[ordered]@{}
        try{
            $stages.prepare=touchCheck "ink.satz.AppChecks" "personal-fixture-setup"
            $stages.editor=touchCheck ".TypingTest" "personal-multi-repair"
        }finally{
            $stages.restore=touchCheck "ink.satz.AppChecks" "personal-fixture-restore"
        }
        $stages | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "personal-memory"){
        $stages=[ordered]@{}
        try{
            $stages.prepare=touchCheck "ink.satz.AppChecks" "memory-prepare"
            $stages.typing=touchCheck ".TypingTest" "memory-typing"
            $stages.audit=touchCheck "ink.satz.AppChecks" "memory-audit"
        }finally{
            $stages.restore=touchCheck "ink.satz.AppChecks" "memory-restore"
        }
        $stages | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "charakter-speed"){
        # Paired latency of Charakter on one build: the speed check alternates Classic and Playful, three rounds each (PR #190).
        $stages=[ordered]@{};$rounds=@()
        try{
            $stages.fixture=touchCheck "ink.satz.AppChecks" "typing-fixture-setup"
            foreach($round in 1..3){foreach($level in 0,2){
                $null=touchCheck "ink.satz.AppChecks" "charakter-$level"
                $r=touchCheck ".TypingTest" "speed";$r | Add-Member -NotePropertyName level -NotePropertyValue $level;$r | Add-Member -NotePropertyName round -NotePropertyValue $round;$rounds+=$r
            }}
        }finally{
            try{$stages.restore=touchCheck "ink.satz.AppChecks" "charakter-restore"}
            finally{$stages.fixtureRestore=touchCheck "ink.satz.AppChecks" "typing-fixture-restore"}
        }
        $stages.rounds=$rounds
        $stages | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "e2e"){
        # G2-lite: traces typed into four editors, once per layout; settings restored afterwards.
        $stages=[ordered]@{}
        try{
            foreach($lang in "de","en"){
                $stages["prepare-$lang"]=touchCheck "ink.satz.AppChecks" "e2e-prepare-$lang"
                $stages[$lang]=touchCheck ".TypingTest" "e2e-$lang"
            }
        }finally{$stages.restore=touchCheck "ink.satz.AppChecks" "e2e-restore"}
        $stages | ConvertTo-Json -Depth 8 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "swipe"){
        # Swipe typing (Beta): with the switch on, clean swipes write their words and fast typing still types; then the person's own setting comes back.
        $stages=[ordered]@{}
        try{
            $stages.on=touchCheck "ink.satz.AppChecks" "swipe-on"
            $stages.swipe=touchCheck ".TypingTest" "swipe-typing"
            $stages.fastTyping=touchCheck ".TypingTest" "fast-typing"
        }finally{$stages.restore=touchCheck "ink.satz.AppChecks" "swipe-restore"}
        $stages | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "key-preview"){
        $stages=[ordered]@{}
        try{
            # The bubble check counts bright pixels over a dark keyboard, so the check runs with satz-schwarz (#184).
            $stages.theme=touchCheck "ink.satz.AppChecks" "theme-satz-schwarz"
            $stages.on=touchCheck "ink.satz.AppChecks" "key-preview-on"
            $stages.shown=touchCheck ".TypingTest" "key-preview-shown"
            $stages.search=touchCheck ".TypingTest" "key-preview-search-shown"
            $stages.password=touchCheck ".TypingTest" "key-preview-password-hidden"
            $stages.off=touchCheck "ink.satz.AppChecks" "key-preview-off"
            $stages.hidden=touchCheck ".TypingTest" "key-preview-hidden"
        }finally{
            try{$stages.restore=touchCheck "ink.satz.AppChecks" "key-preview-restore"}
            finally{$stages.themeRestore=touchCheck "ink.satz.AppChecks" "theme-restore"}
        }
        $stages | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "accepted-context"){
        # Needs the typing fixture (shortcut satzqa, default settings) and the seeded cue days; audit-accepted removes the seeds again.
        $stages=[ordered]@{};$audited=$false
        try{
            $stages.fixture=touchCheck "ink.satz.AppChecks" "typing-fixture-setup"
            $stages.seed=touchCheck "ink.satz.AppChecks" "seed-accepted"
            $stages.strip=touchCheck ".TypingTest" "accepted-context"
            $stages.audit=touchCheck "ink.satz.AppChecks" "audit-accepted";$audited=$true
        }finally{
            try{if(!$audited){$stages.clean=touchCheck "ink.satz.AppChecks" "clean-accepted"}}
            finally{$stages.restore=touchCheck "ink.satz.AppChecks" "typing-fixture-restore"}
        }
        $stages | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "activity-days"){
        $stages=[ordered]@{}
        try{
            $stages.prepare=touchCheck "ink.satz.AppChecks" "activity-prepare"
            $stages.typing=touchCheck ".TypingTest" "activity-typing"
            $stages.audit=touchCheck "ink.satz.AppChecks" "activity-audit"
        }finally{
            $stages.restore=touchCheck "ink.satz.AppChecks" "activity-restore"
        }
        $stages | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "touch-histogram"){
        $runner="ink.satz.TouchHistogramChecks"
        $stages=[ordered]@{}
        try{
            $stages.prepare=touchCheck $runner "prepare"
            $stages.switchedOff=touchCheck ".TypingTest" "touch-histogram-off"
            $stages.enable=touchCheck $runner "enable"
            $stages.switchedOn=touchCheck ".TypingTest" "touch-histogram-on"
            $stages.liveAndReset=touchCheck $runner "live"
            $stages.reload=touchCheck $runner "reload"
        }finally{
            $stages.restore=touchCheck $runner "restore"
        }
        $stages | ConvertTo-Json -Depth 8 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
        continue
    }
    if($mode -eq "everyday-reload"){
        & $adb -s $Serial shell am force-stop ink.satz.keyboard
        & $adb -s $Serial shell am start -W -n ink.satz.keyboard/ink.satz.Settings | Out-Null
        & $adb -s $Serial shell ime enable ink.satz.keyboard/ink.satz.SatzIME
        & $adb -s $Serial shell ime set ink.satz.keyboard/ink.satz.SatzIME
    }
    $runner=if($mode -in "typing","speed","outside","rotation","everyday","everyday-reload","everyday-options","phone-feedback","repair-touch","accepted-context","sent-endings","chrome","touch-on","touch-off","decision-diagnostics","relative-editor","selected-word","text-actions","review-060","missing-spaces","fuzzy-repair","editor-switch-cue","phrase-prefix","voice-gestures","web-editor","voice-retry","fast-typing","sentence-capital","compound-umlaut","shift-gate","mark-correction","compound-parts"){".TypingTest"}elseif($mode -eq "practice"){"ink.satz.PracticeChecks"}elseif($mode -eq "settings"){"ink.satz.SettingsChecks"}else{"ink.satz.AppChecks"}
    $temporaryMic=$mode -eq 'voice-gestures' -and !((& $adb -s $Serial shell dumpsys package ink.satz.keyboard) -match 'android.permission.RECORD_AUDIO: granted=true')
    if($temporaryMic){& $adb -s $Serial shell pm grant ink.satz.keyboard android.permission.RECORD_AUDIO;check "Test microphone permission"}
    if($mode -in "everyday","everyday-options","touch-on","touch-off"){
        $layout=if($mode -like "touch-*"){$mode}elseif($mode -eq "everyday-options"){"options-on"}else{"options-default"}
        $setup=& $adb -s $Serial shell am instrument -w -e mode $layout ink.satz.test/ink.satz.AppChecks
        if(!($setup -contains 'INSTRUMENTATION_CODE: -1')){throw "Could not apply the test layout"}
    }
    $typingFixture=$mode -in "typing","speed"
    try{
        if($mode -in "compound-umlaut","shift-gate","mark-correction","compound-parts"){
            # A declined correction left by an earlier run rests the word and fails the replacement step; forget the study's words first.
            $forgot=& $adb -s $Serial shell am instrument -w -e mode study-forget ink.satz.test/ink.satz.AppChecks
            if(!($forgot -contains 'INSTRUMENTATION_CODE: -1')){$forgot;throw "Could not forget the study words"}
        }
        if($typingFixture){
            $setup=& $adb -s $Serial shell am instrument -w -e mode typing-fixture-setup ink.satz.test/ink.satz.AppChecks
            if(!($setup -contains 'INSTRUMENTATION_CODE: -1')){$setup;throw "Could not seed the typing fixture"}
        }
        $report=& $adb -s $Serial shell am instrument -w -e mode $mode "ink.satz.test/$runner"
    }
    finally{
        if($typingFixture){
            $restored=& $adb -s $Serial shell am instrument -w -e mode typing-fixture-restore ink.satz.test/ink.satz.AppChecks
            if(!($restored -contains 'INSTRUMENTATION_CODE: -1')){$restored;throw "Could not restore the typing fixture"}
        }
        if($temporaryMic){& $adb -s $Serial shell pm revoke ink.satz.keyboard android.permission.RECORD_AUDIO;check "Restore microphone permission"}
        if($mode -in "everyday","everyday-options","touch-on","touch-off"){
            $restored=& $adb -s $Serial shell am instrument -w -e mode options-restore ink.satz.test/ink.satz.AppChecks
            if(!($restored -contains 'INSTRUMENTATION_CODE: -1')){throw "Could not restore the layout"}
        }
    }
    $report
    $row=$report | Where-Object {$_ -like 'INSTRUMENTATION_RESULT: result=*'} | Select-Object -Last 1
    if(!$row -or !($report -contains 'INSTRUMENTATION_CODE: -1')){throw "$mode verification failed"}
    $row.Substring("INSTRUMENTATION_RESULT: result=".Length) | ConvertFrom-Json | ConvertTo-Json -Depth 8 | Set-Content -Encoding utf8 "$ResultsDirectory/result-$mode.json"
}
