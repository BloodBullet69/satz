# Reproducing the 0.3.0 keyboard tests

Run PowerShell from the keyboard-lab repository. The local Android 35 SDK, Java 17, ONNX Runtime and private update key from the previous release are reused. The tag and the tracked application assets suffice for an offline build with the prepared toolchain. The training scripts are separate from the app. [Environment setup](../engine2/REPRODUCE.md)

~~~powershell
$cache = (Resolve-Path ../../work).Path
$env:KEYBOARD_CACHE = $cache
$out = Join-Path $cache ("replay-" + (Get-Date -Format yyyyMMdd-HHmmss))
& ./scripts/start-emulator.ps1
& ./app/BUILD.ps1 -Install
& ./app/qa/VERIFY.ps1 -Checks @('horizons','adapt','learn','everyday','everyday-reload','settings','typing','speed','hybrid','editor-replay','audit','mistaps','rotation','outside','recall') -ResultsDirectory $out
~~~

Use the dedicated emulator. These tests enter public and synthetic text, create test settings and vocabulary, restart the IME process for the persistence check and rotate the emulator. The replay uses the frozen OASST and Denglisch caches from Engine 2.0. Its TSV stays outside Git and the APK. Each target has at least four letters. The paired Android run switches the editor-local component off and on with identical old-model weights, word ranks, history and taps. Row zero is the prior engine policy. A saved tap counts a profitable suggestion at the earliest eligible prefix, with one tap to accept. Only the separate live panel injects physical touches. Logical-day tests pass a date to the actual encrypted store without changing the emulator clock.

On a fresh dedicated emulator with Satz installed, run the typing check directly with `VERIFY.ps1 -Checks typing -ResultsDirectory $out`. Both `typing` and `speed` seed their own shortcut and dictionary entry, then restore the preceding shortcut and dictionary lists even if the check fails. The separate `audit` check still uses the data seeded by `learn`.

## Touch trials and navigation

The optical reader and bilingual Gboard setup are described in the Engine 2.0 guide. Use the same Android 15 image, airplane mode, English-primary multilingual QWERTY Gboard and 1080 × 2400 portrait geometry for optical comparisons. For repeatability on new trials, start with the dedicated fixture AVD before those public words have been typed. Gboard's own learned state may affect a replay.

~~~powershell
& ./app/engine2/REFERENCE.ps1 -Version '0.2.1'
& ./app/engine2/LIVE.ps1 -Fresh -Keyboards v2 -Studies @('effort','damaged','live') -ResultsDirectory $out
& ./app/engine2/LIVE.ps1 -Keyboards @('v2','v1','gboard') -Studies editor-reuse -ResultsDirectory $out
& ./app/everyday/POSITION.ps1 -ResultsDirectory $out
& "$cache/phase2/venv/Scripts/python" app/everyday/compare.py "$cache/engine2" $out
~~~

In the second LIVE command, v1 denotes the side-by-side reference package rebuilt from 0.2.1. In the historical fresh logs under engine2, v1 denotes 0.1.0 and v2 denotes 0.2.0. The clone copies and verifies each DEX, library and asset byte from the signed historical build and uses a separate package name and data store. POSITION restores the original navigation overlay and selected IME. Screenshot fixtures write only to the fixture package. Pull files from /sdcard/Android/data/ink.satz.test/files/ with adb. The reference package is dedicated to testing. For a subsequent historical 0.1.0 experiment use a separate emulator or restore the original 0.1.0 fixture snapshot.

For both long-press preferences, test the stock layout first and use a temporary preference snapshot on the QA emulator for the dedicated umlaut layout. The appearance fixture samples the rendered gray corner hints and exercises adjacent key edges on both layouts.

~~~powershell
$adb = "$cache/phase2/sdk/platform-tools/adb"
& $adb shell am instrument -w -e ime satz -e study appearance ink.satz.test/.PanelTest
& $adb shell am instrument -w -e mode options-on ink.satz.test/ink.satz.AppChecks
try { & $adb shell am instrument -w -e mode everyday-options ink.satz.test/.TypingTest }
finally { & $adb shell am instrument -w -e mode options-restore ink.satz.test/ink.satz.AppChecks }
~~~

## Architecture alternatives

Use the frozen training corpus and student checkpoint under the Engine 2.0 cache. The translation and synthetic-switch trials use only sentence IDs already credited in the shipped Tatoeba attribution. Obtain deu-eng_links.tsv.bz2 from the German export directory, put it under work/everyday, and verify SHA-256 30f79bb84d2b579482bb43b15e90091595bde629063195555aeda535f6ecda2e. Exports can change. Denglisch remains evaluation-only. CLDR and Unicode data are regenerated with app/tools/emoji.py from the pinned snapshots used by 0.2.1. [Tatoeba exports](https://downloads.tatoeba.org/exports/per_language/deu/) · [Emoji search annotations](https://cldr.unicode.org/translation/characters/short-names-and-keywords)

~~~powershell
$cpu = "$cache/phase2/venv/Scripts/python"
$gpu = "$cache/engine2/gpu/Scripts/python"
& $cpu -m pip install scipy==1.18.1
& $cpu app/everyday/projection.py
& $cpu app/everyday/borrowings.py
& $cpu app/everyday/backoff.py
& $cpu app/everyday/topic.py
& $cpu app/everyday/topic.py test
& $cpu app/everyday/topic.py everyday
& $gpu app/everyday/switch_student.py train
& $gpu app/everyday/switch_student.py dev 0 .25 .6 1
~~~

Training products stay in the local work cache. The GPU trial uses a seeded, deduplicated alignment set, two epochs and three ordinary replay examples per synthetic training example. The held-out check for topical scores uses the 0.01 weight selected on development and looks at the existing Engine 2.0 test split and the everyday replay. Save results in a new directory when repeating. Operating-system timing, GPU rounding and accessibility timing vary between runs.

