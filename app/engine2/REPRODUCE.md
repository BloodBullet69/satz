# Reproducing the 0.2.0 release

Use the local tag `satz-0.2.0` for the APK measured in this comparison.

Run commands in PowerShell from the keyboard-lab repository. The production assets are tracked. Building or installing the keyboard requires no training data, GPU or model download once the Android SDK and pinned ORT dependency are present. Keep the existing private signing key in the local cache to install over earlier versions.

~~~powershell
$cache = (Resolve-Path ../../work).Path
$env:KEYBOARD_CACHE = $cache
& ./app/BUILD.ps1
& ./scripts/start-emulator.ps1
& ./app/BUILD.ps1 -Install
& ./app/qa/VERIFY.ps1 -Checks @('learn','typing','speed','rotation','outside','audit','settings','lex','hybrid','adapt','recall','mistaps') -ResultsDirectory "$cache/engine2/device-repeat"
~~~

The mistap replay and the live panel need the cached panels described below. Save verification results in a new directory when repeating. The test APK is separate and uses public and synthetic data. The real APK needs no permissions, QA fixture, external service, or separately downloaded language pack.

## Regenerating the research assets

The local cache retains exact data snapshots, candidate checkpoints, teacher distributions and held-out panels. The Phase 2 README and assets.lock.json cover the SDK, public UD and Denglisch evaluation inputs and the CPU environment. The v2-specific public source snapshots are listed below. Providers may update their exports. Verify the hashes before comparing a fresh training run to these measurements.

| File under the cache | SHA-256 | Source |
|---|---|---|
| engine2/oasst.gz | 286a6e9a5a413b3272ae9c0b5a20d327983dea1c24342ae28cb244a6da65185c | [OpenAssistant OASST1 full message release](https://huggingface.co/datasets/OpenAssistant/oasst1/tree/main) |
| phase3/deu-detailed.tsv.bz2 | 69600c2f96ac4cf5d45fb88f2f469b57aff20b4df15096481ac81c0098e3d38e | [Tatoeba detailed German export](https://downloads.tatoeba.org/exports/per_language/deu/deu_sentences_detailed.tsv.bz2) |
| phase3/eng-detailed.tsv.bz2 | 3a0e7a2fdd7cbad76f226de4c28371a15a2fc4d115001617288b16a35c6293db | [Tatoeba detailed English export](https://downloads.tatoeba.org/exports/per_language/eng/eng_sentences_detailed.tsv.bz2) |
| engine2/Satz-0.1.0.apk | 0a262d267394c181f6ab2c5f5f92d1156f406e74fbc45bf98c8c66fdd25b6164 | Original signed APK beside the repository, sources at local tag satz-0.1.0 |

The isolated training environment is under engine2/gpu. This run used Windows x64, Python 3.14.10, RTX 3080, PyTorch 2.14.1+cu130, transformers 4.57.6, numpy 2.5.5, onnx 1.23.2, host onnxruntime 1.32.0 and wordfreq 3.1.1. The GPU environment can read the original phase2 venv dependencies through a .pth file after its own packages. For a fresh setup, create a local venv, install the same CUDA PyTorch build from the PyTorch cu130 index, install the pinned Python dependencies, and download the teacher configuration, tokenizer and safetensors to engine2/qwen. Use revision da87bfb608c14b7cf20ba1ce41287e8de496c0cd. Only the local training process uses the teacher. [Pinned teacher](https://huggingface.co/Qwen/Qwen3-0.6B-Base/tree/da87bfb608c14b7cf20ba1ce41287e8de496c0cd)

~~~powershell
$cpu = "$cache/phase2/venv/Scripts/python"
$gpu = "$cache/engine2/gpu/Scripts/python"
$lab = "app/engine2"
& $cpu scripts/assets.py --manifest "$lab/assets.lock.json"
& $cpu scripts/assets.py --manifest "$lab/assets.lock.json" --check
& $cpu "$lab/corpus.py"
& $gpu "$lab/train.py" prepare
& $cpu "$lab/pack.py"
& $gpu "$lab/train.py" mlp
& $gpu "$lab/train.py" attention
& $gpu "$lab/distill.py"
& $cpu "$lab/evaluate.py" dev
& $gpu "$lab/export.py"
& $cpu "$lab/evaluate.py" test
& $cpu "$lab/alternatives.py"
& $cpu "$lab/tail.py"
& $cpu "$lab/paired.py"
~~~

The selection score uses equal domain weights, with 40% exact next-word hits, 35% two-letter hits and 25% damaged-prefix hits. Freeze choice.json before the test run. Cached teacher distributions allow rerunning just the student with distill.student(). GPU or library changes can alter near-ties. The shipped lex.pack had SHA-256 96ef083402c4bd3d634ce1f7324913680997d755601f2cd8433957be87cfea26 as pack.py wrote it; since Issue #279 app/tools/eszett_prior.py moves the wordfreq weight of ss spellings to their ß forms afterwards (run it once after app/tools/language_share.py), giving a79c0eed6cc302a8742d9a130b6d4a0b8afb2e9f96e55cab656128ac412f85fe (lang.share 7e016d241c9d76e51cd4a1d08f2ee2eb09ed1d77051ef21bdae8990a6eb8b54c), and context.onnx has SHA-256 b99a7a425560b6a004999a10a28de82cefca027b540377c494e419ea7b7ee68b. To promote a deliberately selected rerun, copy wide.pack, winner-int8.onnx and credits.txt to app/assets/lex.pack, context.onnx and engine2-tatoeba-credits.txt respectively, then rebuild and repeat the Android checks.

## Side-by-side touch trials

Use the dedicated KeyboardLab35 emulator in portrait at 1080 × 2400, 420 dpi, airplane mode. In Gboard Languages add German (Germany) alongside English (US), enable multilingual typing, and select the EN · DE QWERTY keyboard. The fixed Gboard touch coordinates correspond to this captured layout. Satz locates keys using accessibility. The baseline reference builder changes the package identifier of a local test copy, then verifies every DEX, library and asset byte against the genuine old APK. The production upgrade test used the original package name and signature for both releases.

The Gboard accessibility tree can omit a visible candidate. For quality trials a QA-only local socket sends the three visible candidate cells to Windows OCR. The bridge combines these words with accessibility, touches a matching candidate and verifies the editor. It keeps strip crops in the engine2/frames cache for inspection. The APK delivered to the phone has no bridge or OCR. This run used Windows' de-DE OCR language. Set up the project-local OCR environment once:

~~~powershell
python -m venv "$cache/engine2/ocr"
& "$cache/engine2/ocr/Scripts/python" -m pip install Pillow==13.0.0 winrt-Windows.Media.Ocr winrt-Windows.Graphics.Imaging winrt-Windows.Globalization winrt-Windows.Foundation winrt-Windows.Storage.Streams
~~~

~~~powershell
& ./app/engine2/REFERENCE.ps1
& ./app/qa/VERIFY.ps1 -Checks @() -ResultsDirectory "$cache/engine2/device-repeat"
& ./app/engine2/LIVE.ps1 -Fresh -Studies live,effort,damaged
& $cpu app/engine2/live_results.py fresh-live fresh-effort fresh-damaged
& ./app/engine2/LIVE.ps1 -Studies latency
~~~

For the targeted personal phrase check, seed with AppChecks mode seed-phrase, run ink.satz.test/.PanelTest with -e ime satz -e study phrase, then run AppChecks mode clean-phrase. For baseline CPU, mistap and recall measurements use the same test APK with instrumentation runner ink.satz.test/ink.satz.ReferenceChecks and modes hybrid, mistaps and recall. On 0.2.0 the runner is ink.satz.test/ink.satz.AppChecks. Both use the production classes. Gboard comparisons require the system image's installed version. Keep version, layout, language packs, literal retention and valid-context denominators together when comparing runs.

