param([string]$Serial="emulator-5576",[ValidateSet("0.1.0","0.2.1")][string]$Version="0.1.0")
$ErrorActionPreference="Stop"
if($Serial -notmatch '^emulator-\d+$'){throw "Use the dedicated test emulator."}
$repo=Split-Path (Split-Path $PSScriptRoot)
$cache=if($env:KEYBOARD_CACHE){$env:KEYBOARD_CACHE}else{Join-Path (Split-Path (Split-Path $repo)) work}
$lab="$cache/phase2"; $ref="$cache/engine2/reference"; $bt="$lab/sdk/build-tools/35.0.0"
$old="$cache/engine2/Satz-0.1.0.apk"; $key="$cache/phase3/build/key"
New-Item -ItemType Directory -Force $ref | Out-Null
if($Version -eq "0.2.1"){$old=Join-Path (Split-Path $repo) "Satz-Keyboard-0.2.1.apk"}
if(!(Test-Path $old)){throw "Restore the original signed Satz-Keyboard.apk into the engine2 cache as Satz-0.1.0.apk."}
$manifest=(& git -C $repo show ("satz-"+$Version+":app/AndroidManifest.xml") | Out-String).Replace('package="ink.satz.keyboard"','package="ink.satz.reference"')
[IO.File]::WriteAllText("$ref/AndroidManifest.xml",$manifest)
& "$bt/aapt.exe" package -f -M "$ref/AndroidManifest.xml" -S "$repo/app/res" -I "$lab/sdk/platforms/android-35/android.jar" -F "$ref/base.apk"
if($LASTEXITCODE){throw "Reference manifest failed"}
& "$lab/venv/Scripts/python" "$PSScriptRoot/reference_payload.py" $old "$ref/base.apk"
if($LASTEXITCODE){throw "Baseline byte verification failed"}
& "$bt/zipalign.exe" -f -P 16 4 "$ref/base.apk" "$ref/aligned.apk"
if($LASTEXITCODE){throw "Alignment failed"}
& "$bt/apksigner.bat" sign --ks "$key/satz.p12" --ks-pass "file:$key/password" --out "$ref/reference.apk" "$ref/aligned.apk"
if($LASTEXITCODE){throw "Signing failed"}
& "$lab/sdk/platform-tools/adb.exe" -s $Serial install -r "$ref/reference.apk"
if($LASTEXITCODE){throw "Install failed"}
& "$lab/sdk/platform-tools/adb.exe" -s $Serial shell ime enable ink.satz.reference/ink.satz.SatzIME

