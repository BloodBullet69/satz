# Satz Keyboard 0.4.0

[Install the signed APK](../../../Satz-Keyboard-0.4.0.apk) · [Install and enable](../INSTALL.md) · [Previous word-completion, effort and switching trials](FINDINGS.md)

**Space corrects a high-confidence typo by default.** Immediate Backspace restores the original spelling, and a second Space keeps it. The option is **Correct mistaps on space**. Real taps verified English `meetign → meeting`, German `nachrihct → Nachricht`, and the context-dependent cases `current statee → current state` and `ein kiilogramm → ein Kilogramm`. Moving the cursor invalidates undo. Known words, names in personal entries, manually capitalized words and sensitive fields have additional protections.

## What changed on the phone

- **Daily typing practice** offers ten German, English and mixed prompts each day from 240 authored combinations. Finishing the intended sentence confirms observed one-edit mistakes. The keyboard can also learn a spelling choice explicitly selected while typing. The encrypted store retains word pairs and distinct days. Practice drafts are transient. A consistent pair requires three days to influence a correction. Generalizing a mistap to another word requires two target spellings and evidence on three days. **Learned corrections** shows the pairs and lets you forget any or all of them. The daily activity also works with learning off.
- **Private input** now has a functional Tools control. In a protected Chrome address field, **Suggest words** enables dictionary completion for that field while personal vocabulary, spelling correction and clipboard history stay off. The release completed `tomorr → tomorrow` in the address bar of Chrome 124.0.6367.219 in airplane mode. Password fields keep literal entry. The global private switch remains available for ordinary editors. [Chrome test](results/0.4.0/result-chrome.json) · [Real editing checks](results/0.4.0/result-phone-feedback.json)
- **Symbols** has a third symbol row in addition to the optional number row. Settings explains correction, learning, layout and privacy. Both layouts passed the black-surface, gray-hint and adjacent-touch checks. Holding A inserts @ by default, sliding reaches ä or Ä, and dedicated umlaut keys remain optional. Emoji recents and frequent items survived an app-process restart. The spacebar edge remained usable with gesture and three-button navigation. [Appearance](results/0.4.0/appearance.log) · [Umlaut preferences](results/0.4.0/result-everyday-options.json) · [Emoji and alternates](results/0.4.0/result-everyday.json)

## Correction quality

The asynchronous 236,369-word bilingual decoder, local editor retrieval and quantized ONNX attention model continue to generate suggestions. A separate bounded search on Space tests complete one-edit words against the immutable word pack. It uses key proximity, insertion or duplication, transposition, frequency, the preceding word and confirmed personal spelling evidence. A public bigram can multiply a candidate's prior by at most four. The confidence margin allows the keyboard to leave ambiguous text untouched, including real-word typos.

The development experiment compared maximum context multipliers of one, two and four on an independent panel. Four improved ordinary German and English recovery. The Android table compares the selected policy with exactly the same search using the frequency prior alone. 0.3.0 performed zero automatic fixes on Space by design. Each damaged case counts once, and wrong replacements count separately from leaving a damaged word untouched. [Development comparison](results/0.4.0/context-dev.json) · [Android paired results](results/0.4.0/result-space-replay.json)

| Target group | Damaged forms | Fixed, frequency only | Fixed, shipped | Wrong change, shipped |
|---|---:|---:|---:|---:|
| German | 795 | 355 | 385 | 10 |
| English | 949 | 504 | 579 | 6 |
| German → English | 940 | 384 | 385 | 21 |
| English → German | 952 | 226 | 234 | 5 |

Across these four groups, the release repaired **1,583 of 3,636** damaged inputs, made **42 wrong replacements**, and left all **920 clean controls** unchanged. In the German-to-English group, contextual scoring added one correct fix and three wrong changes. The test injected deterministic middle and final character errors into words from held-out OASST and Denglisch texts. Its numbers measure the core spelling decision. The live editor has additional safeguards.

On human-maintained LibreOffice spelling pairs with no surrounding sentence, Satz corrected 43/206 German entries and 351/765 English entries, with one and nine wrong replacements respectively. This set includes cases outside the one-edit search. A separate literal-fidelity check selected 617 distinct out-of-vocabulary forms from held-out public writing. Sixteen changed in their original capitalization, including obvious misspellings and potentially intentional terms. The authors' intentions are unknown. This selected sample measures whether the text changed; it cannot estimate the rate of unwanted corrections in personal use. [Spelling pairs](results/0.4.0/result-reference-spelling.json) · [Rare spellings](results/0.4.0/result-rare-spelling.json)

### Direct Gboard comparison

Both keyboards received real QWERTY key touches in the same Android editor with the same preceding text and target. The test used eight damaged forms and four clean controls in each of four language groups. All 48 inputs matched the intended spelling before Space on both keyboards. No OCR was required. The comparator was the preloaded English-primary bilingual Gboard 14.2.09.629370537 on the Android 15 emulator in airplane mode. Its learned state and age limit the inference to this configuration. [Paired counts](results/0.4.0/paired-space.json) · [Satz trials](results/0.4.0/v2-space-correction.log) · [Gboard trials](results/0.4.0/gboard-space-correction.log)

| Eight damaged inputs per group | Satz correct / wrong change | Gboard correct / wrong change |
|---|---:|---:|
| German | 4 / 0 | 1 / 3 |
| English | 4 / 0 | 6 / 0 |
| German → English | 2 / 0 | 7 / 0 |
| English → German | 1 / 0 | 1 / 1 |

Satz fixed 11/32 and preserved the other 21 typed forms. Gboard fixed 15/32, changed four to a different word and preserved 13. Both preserved all 16 clean inputs. The earlier Gboard and 0.1.0 completion and keystroke results remain in the [0.3.0 report](FINDINGS.md). These small studies do not establish an overall winner.

## Performance and limits

The Android spelling decision took 0.18 ms at p95 and 0.61 ms at p99 on the emulator. Neural boundary scoring took 3.25 ms at p95 and cached prefix scoring took 0.05 ms. In ordinary typing the visible IME process measured 138,505 KiB PSS. In the matched strip-latency trial it measured 145,681 KiB for Satz and 222,350 KiB for Gboard. Of 24 attempts, Satz had 18 visible strip changes within 850 ms (changed-only p95 125 ms) and Gboard had 24 (182 ms). Unchanged output can be a valid suggestion set. The separate 35-character burst produced the intended text, and accessible-shortcut latency was 149 ms at p95 versus 155 ms on the signed 0.3.0 run. Measurements include emulator and accessibility overhead. [Latency trials](results/0.4.0/v2-latency.log) · [Typing checks](results/0.4.0/result-typing.json) · [Earlier burst](results/0.4.0/0.3.0-regression/speed.log)

The installed release and downloadable APK have SHA-256 `c22512670ff5880e225c71ffaae9593e849aa9b6bf628ae8533fd571b1b58c60`. Signing matched 0.3.0. The package has arm64 and x86_64 libraries, supports Android 9+ and requests zero Android permissions. Native and WebView typing passed. The native editor survived rotation. The external Android Settings search screen lost the first two letters of its query across rotation, consistent with the previously documented host-specific limitation. [Package checks](results/0.4.0/release.json) · [External search](results/0.4.0/result-outside.json)

Core next-word and partial-word ranking remain at 0.3.0 levels. On the exact-reference switch panel restricted to targets of four or more letters, neither direction produced a correct zero-prefix suggestion in 240 cases. Two letters gave 33 and 34 hits. A separate broader replay produced 3/100 and 2/100 switch-boundary hits. Recurring phrases across four logical days, forgetting, preference changes, and recall after 95 logical days passed controlled tests. Real weekly usage, Samsung gestures and physical battery drain remain open. No private phone text was collected. [Current editor replay](results/0.4.0/result-editor-replay.json) · [Broader replay](results/0.4.0/result-hybrid.json) · [Learning over time](results/0.4.0/result-horizons.json)

## Reproduce

Use the prepared Windows environment described in [the replay guide](REPRODUCE.md). Start with the dedicated Android 15 AVD, enable the bilingual Gboard configuration and complete Chrome's offline first-run screen without an account. For the reference-spelling check, put the original LibreOffice German and US English DocumentList.xml files in `work/phone-feedback/de-test.xml` and `en-test.xml`. Generation verifies both SHA-256 hashes. The XMLs are evaluation inputs only. [German source](https://raw.githubusercontent.com/LibreOffice/core/master/extras/source/autocorr/lang/de/DocumentList.xml) · [English source](https://raw.githubusercontent.com/LibreOffice/core/master/extras/source/autocorr/lang/en-US/DocumentList.xml)

~~~powershell
$cache = (Resolve-Path ../../work).Path
$env:KEYBOARD_CACHE = $cache
$out = Join-Path $cache ("feedback-" + (Get-Date -Format yyyyMMdd-HHmmss))
& ./app/BUILD.ps1 -Install
& ./app/qa/VERIFY.ps1 -Checks @('learn','space-replay','reference-spelling','rare-spelling','practice','settings','horizons','chrome','phone-feedback','typing','rotation','outside','everyday','everyday-reload','everyday-options','speed') -ResultsDirectory $out
& ./app/engine2/LIVE.ps1 -Keyboards @('v2','gboard') -Studies @('space-correction','latency') -ResultsDirectory $out
& "$cache/phase2/venv/Scripts/python" app/everyday/compare_spaces.py $out
& ./app/everyday/POSITION.ps1 -ResultsDirectory $out
~~~

The next substantive prediction question is whether naturally occurring, rights-cleared mixed-language conversation can improve the first word after a switch. Keep a writer-disjoint test partition, score English and German separately, and check uncommon literal spellings alongside recovery. The phone trial can independently settle correction preference, sustained memory pressure, and which recurring personal expressions are useful.
