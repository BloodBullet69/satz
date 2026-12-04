# Research and reproduction

> This page collects how Satz's bilingual prediction engine was selected and how the original experiments can be reproduced. It was split out of the README.

The Android application lives in [app](../app). The [architecture report](../PHASE-2.md) and experiments below document how its bilingual prediction engine was selected.

## Local environment

The prepared workspace runs on Windows x64 with Python 3.14.10, JDK 17, PowerShell, an isolated virtual environment and a private Android SDK. The research cache is in the workspace's `work` directory, two levels above this project. Models, dictionaries, test sentences, binaries, AVD and signing key stay in that cache. Set `KEYBOARD_CACHE` to an absolute directory before setup to use a different location. Scripts do not require a Git remote or permanent PATH changes.

From this directory in PowerShell, verify cached upstream files and rerun the model study:

~~~powershell
$cache = (Resolve-Path ..\..\work).Path
$env:KEYBOARD_CACHE = $cache
python scripts/assets.py --check
& .\scripts\replay.ps1
~~~

On a new Windows workspace, choose a cache path and run `scripts/setup.ps1 -Android` first. The script downloads the SHA-256-pinned files, installs the frozen Python environment and invokes the Android SDK license tool. JDK 17, Python 3.14 x64, curl and WHPX are prerequisites for this recipe. The installed snapshot used platform 35 rev 2, build tools 35.0.0, platform tools 37.0.3, NDK 27.3.13750724, emulator 37.3.10 and Google APIs x86_64 image rev 9. SDK Manager can serve a newer emulator, platform tools or system-image revision for the same package name. Record versions on a fresh machine. Android comparison results depend on that image, particularly its preloaded Gboard version.

## Reproduce the experiments

- `data.py` reproduces deterministic Phase 1 sentence selection and selects disjoint later positions. Context and reference are separate fields. Train data contains only the two UD training splits. No Denglisch rows enter model fitting.
- `train.py` trains the bilingual GRU for three fixed-seed epochs and tests ONNX export parity on 32 sequences. `engine.py` implements the smoothed trigram, broader lexical priors, GRU interpolation, exact prefix lookup and one-substitution search.
- `generative.py` uses non-chat prompts on loopback with CPU-only llama.cpp. `german.py` restores the checkpoint's own SentencePiece model and weights. The stock llama.cpp loader fails on this German checkpoint's external tokenizer metadata. Dequantization and exact HF parameter-name checks avoid treating that failure as a prediction score.
- `evaluate.py` writes paired per-case hits and aggregate scores. `constrained.py` tests grammar-constrained choices from 24 candidates and a reserved other-language slot. `learning_trial.py` and `correction.py` exercise promotion, abstention and simulated correction separately.
- `export_specialist.py` verifies an explicit 32-token causal forward graph against the restored German model, exports the graph and quantizes it. `integrated.py` implements the specialist blend used in the decision report. It also produces parity vectors and the token-to-surface-word map for Android.
- `strip_fixture.py` builds research-only comparator inputs locally. `device_pack.py` builds the compact binary counts and host expectations. `results/` contains the numeric evidence. Raw public contexts, production assets and model binaries are excluded from Git.

The scripts are under `src/` unless named otherwise. `replay.ps1` runs them in dependency order. Different CPU instruction sets and runtime builds can change near-ties or timings. The seeded training run in this workspace produced SHA-256 `aa716e804030ccca89b73387c52add28a1c4953facf91383c7f2b4c29af291b7` for context.onnx and `c9a4606687b4f3e88aadeca242621f8e2f808474c5a97323ad36978f34f122ca` for de33-int8.onnx.

## Android replay and the reference phone

The Java harness uses a standalone ART process and the official ONNX Runtime Android 1.23.2 AAR (the app uses 1.28.0 since 0.8.7). It runs both neural graphs via the CPU provider. The host used ONNX Runtime 1.32.0. Java performs interpolation, lexical backoff and strip selection. History IDs, SentencePiece IDs and the routing weight arrive precomputed in the fixtures. IME rendering, tokenization and touch dispatch are outside the latency timer.

~~~powershell
& .\scripts\start-emulator.ps1
& .\scripts\run-android.ps1 -Serial emulator-5576
& .\scripts\run-android.ps1 -Serial emulator-5576 -Blend
& .\scripts\run-android.ps1 -Serial emulator-5576 -Specialist
& .\scripts\run-android.ps1 -Serial emulator-5576 -Blend -Lean
~~~

The reference phone uses the same scripts with its authorized ADB serial. Run `work/phase2/sdk/platform-tools/adb.exe devices -l` from the workspace to identify it. The shell harness pushes research artifacts to `/data/local/tmp/keyboard-lab-phase2`. It changes no phone IME setting. Both arm64-v8a and x86_64 llama.cpp binaries were cross-built. The Android AAR contains both native ABIs. To rebuild and compare the general-model alternative:

~~~powershell
& .\scripts\build-gguf.ps1 -Abi arm64-v8a
& .\scripts\build-gguf.ps1 -Abi x86_64
& .\scripts\bench-gguf.ps1 -Serial emulator-5576
~~~

Capture three fresh-process runs of each scorer in alternating order. Distinguish cold disk cache from fresh process with warm OS cache. Measure full-process PSS after warmup and under memory pressure. For phone energy, use the same timed public keystrokes, radio state, screen brightness, refresh rate and temperature on lexical-only and hybrid builds. Alternate at least three 15-minute pairs. Subtract matched screen-on idle and report mWh per 1,000 keystrokes with variation. A calibrated external meter is preferable if the Samsung counters lack sufficient resolution. Device output alone cannot establish energy consumption.

## Reproduce the installed-keyboard control

Use the project's Pixel 6 profile at 1080 × 2400. The fixture injects two real touch events for two lowercase prefix letters, verifies the full editor contents, and reads accessible candidates at their screen positions. One gesture consists of a down and an up for each letter. A readback mismatch or empty strip is recorded. Changes to geometry, Android versions, IME builds or animations require recalibration. The fixture app has no Internet permission and uses the Android no-personalized-learning flag. The emulator ran in airplane mode with Wi-Fi off.

1. Run `scripts/build-editor.ps1` after `strip_fixture.py`. Start the project AVD.
2. Run `scripts/measure-strip.ps1 -Trial heliboard-strips` with HeliBoard's default English (US) settings. Run `scripts/measure-strip.ps1 -Trial gboard-strips` with preloaded English Gboard.
3. In HeliBoard settings open **Languages & Layouts → English (US) → Multilingual typing**. Select **German** and confirm. Keep English QWERTY active. Run `scripts/measure-strip.ps1 -Trial heli-bilingual`. Restore “None” before repeating the English-only control.
4. Save the shell replay stdout under `work/phase2/android-run.log`, `android-specialist.log` and `android-blend.log` respectively. Save the lean blend run as `android-lean.log`. `src/collect_device.py` collects these and the comparator and llama-bench outputs. Numeric samples from this run are already in `results/`.

## Scope of the prototype

The Python personal store is a synthetic-test database. Production still needs encrypted storage, bounded retention, field lifecycle handling, independent vetoes for secrets, atomic editor undo and real-world calibration. The ranker scores lowercase surface forms. Applying case, selection offsets, compound generation and grapheme-aware editing remain implementation work. Dependency and data rights are recorded in [the decision report](../PHASE-2.md). Candidate production assets need their rights cleared before redistribution.

