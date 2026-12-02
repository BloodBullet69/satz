# Satz Keyboard 0.1.0 · Phase 3 delivery

See the [changelog](../CHANGELOG.md) for the current release. The following records the original application milestone.

The [0.2.0 release report](engine2/STATUS.md) covers the current prediction engine. This page preserves the original 0.1.0 measurements.

**Ready for an everyday trial on the reference phone.** The signed APK installed and ran in airplane mode on Android 15 x86_64. The native editing suite passed. The system Settings app exposed one rotation limitation described below. The main reason to keep your current keyboard available during the trial is prediction quality, especially the first English word after a German phrase. The reference phone was not connected during verification. [Install and enable](INSTALL.md) · [Installed keyboard screenshot](qa/keyboard.png)

The delivered file is **Satz-Keyboard.apk**, 25,232,949 bytes. Its SHA-256 is `0a262d267394c181f6ab2c5f5f92d1156f406e74fbc45bf98c8c66fdd25b6164`. The installed emulator APK had the same digest. Android signature verification passed. Package ink.satz.keyboard targets API 35, requires API 28+, includes arm64-v8a and x86_64 and requests zero Android permissions. Android enforces BIND_INPUT_METHOD on the service.

## What you can use

- **Typing and correction.** Both languages share three suggestions. The QWERTZ layout has dedicated umlaut keys. Both layouts support long-press accents, a number row, symbols, shift and caps lock. Context updates after a word, and the worker reuses scores across its prefixes. Nearby-key substitutions and transpositions can appear as suggestions. Space preserves the literal spelling. General multiword generation is disabled. User-defined snippets can insert phrases.
- **Personal vocabulary.** Manual words and manually typed word pairs are eligible after use on three distinct days. Repeated typing on a single day counts once. The service delays recording until further typing so immediate backspacing can cancel the pending word. Accepted suggestions, pasted text and resumed existing words are excluded from learning. Settings exposes learning on/off, inspection, rename, forget and reset, plus a separate dictionary and shortcuts. The encrypted store is capped at 3,000 learned records, including contextual records.
- **Privacy.** AES-GCM encrypts the personal snapshot with an Android Keystore key. Writes use atomic replacement in app-private storage excluded from backup. Passwords, email/URL fields, numeric fields, editors requesting no suggestions or no personalized learning, and private mode use literal input. Clipboard capture is opt-in and limited to new plain-text copies while the keyboard is active in an eligible field. Android-marked sensitive clips and several common secret formats are skipped. Unmarked secrets in ordinary text can still look like ordinary text. The 40-entry history retains pins and favorites. Other entries are pruned after 24 hours when the store is opened, checked or updated.
- **Appearance and tools.** True-black background, four accent choices, three heights, system haptic toggle and styles, configurable toolbar order, cursor arrows, clipboard controls and bilingual search over 3,781 emoji sequences. The keyboard uses original icons and geometry. The referenced visual screenshot was unavailable, so exact visual matching could not be assessed.

## Prediction decision

The shipped decoder combines a 128,485-word lexical pack, smoothed contextual counts and an 8,192-entry bilingual GRU. The 4.33 MB model runs on the CPU using ONNX Runtime Android 1.23.2. The 13.88 MB lexical pack remains usable if neural initialization or inference fails. Three consecutive neural calls over 60 ms trigger lexical fallback. Literal input, deletion and cursor handling run independently of prediction. Stale worker results are discarded.

The initial app trained on German Common Voice sentences, English Tatoeba CC0 text and original mixed phrases. The final iteration added 35,000 attributed sentences per language and pruned singleton trigram histories. This raised the training set to 1,067,725 next-word targets per epoch. Three epochs used a fixed seed, and 32 exported-model outputs matched PyTorch within the training script's tolerance. The revised pack is smaller and improves German completion and switch-boundary retrieval on the main replay. English regressed slightly from the initial app pack. The German specialist remains a research asset because of its memory cost and unresolved release rights.

**Exact top-three hits.** Each cell gives next-word hits followed by completion hits after two letters. The same 520 Phase 2 cases were replayed. The app applies its production sentence-boundary policy. The Phase 2 research controls used different training text and context preprocessing. These figures compare configurations, not isolated architecture changes.

| Configuration | German (160 / 152) | English (160 / 129) | DE → EN (100 / 90) | EN → DE (100 / 98) |
|---|---:|---:|---:|---:|
| Phase 2 small bilingual core | 26 / 65 | 35 / 66 | 0 / 8 | 2 / 22 |
| Phase 2 specialist blend | 38 / 81 | 35 / 66 | 0 / 9 | 3 / 23 |
| Initial app hybrid | 20 / 62 | 30 / 60 | 1 / 10 | 1 / 27 |
| Final app lexical fallback | 17 / 59 | 27 / 59 | 0 / 11 | 0 / 25 |
| **Final app hybrid** | **20 / 66** | **28 / 58** | **1 / 11** | **3 / 23** |

Across the 200 switch boundaries, the app found the intended next word four times. Two letters raised recovery to 34/188 eligible words. An additional host-side trial applied a bounded language bias based on the previous four words. On a fresh 421-case slice it added one next-word hit and left total two-letter hits unchanged. Both variants scored zero on the 101 fresh switch boundaries. That bias was left out of the app. No measurement establishes parity with Gboard. [Android scores](qa/result-hybrid.json) · [Lexical fallback](qa/result-lex.json) · [Language-bias experiment](qa/language-trial.json) · [Phase 2 baselines](../PHASE-2.md)

## Emulator verification and performance

The signed QA package used a separate editor process, injected touchscreen events into the actual IME, and inspected the resulting editable text and accessible suggestions. Nine verification modes exercised the final build, including an external Settings search and a native editor recreation. Native Android text fields, a Chromium WebView textarea and a legacy raw-key editor were exercised. Tests covered composing spans, selection replacement, deletion of a family emoji as one unit, cursor edits, both layouts, a transposed prefix, literal acceptance, shortcuts, pin/favorite/paste/remove, sensitive clips, password fields, editor actions and switching back to ordinary input. Ten settings checks exercised dialogs, persistent preferences, toolbar changes and dictionary editing. A separate process reopened the encrypted store and verified that manual vocabulary survived while private and selected words were excluded. Promotion across days used simulated dates. [24 typing checks](qa/result-typing.json) · [Settings](qa/result-settings.json) · [Learning](qa/result-learn.json) · [Persistence audit](qa/result-audit.json)

| Measurement | Final app | Phase 2 core / specialist |
|---|---:|---:|
| Context refresh plus top-three selection, p95 | 1.23–5.09 ms | 0.85–0.97 / 6.67–7.09 ms |
| Cached two-letter lookup, p95 | 0.029–0.036 ms | 0.026–0.029 / 0.028–0.033 ms |
| Model initialization in an app process with warm OS cache | 133–134 ms | 89–96 / 195–197 ms |
| Warm process PSS in the model replay | 91.5–91.9 MiB | 104.5–105.4 / 164.6–165.7 MiB |
| Whole keyboard process PSS with the IME visible after feature tests | **99.6–100.9 MiB** | shell-process measurements only |

Ranges span two runs of the delivered APK. Both reproduced the exact accuracy counts. The final replay includes ART and scheduling variability. Phase 2 used pretokenized input and a shell runner. Visible app memory came in under the 150 MiB planning budget in both snapshots. Peak memory remains unmeasured. Both 35-character mixed-language bursts finished with every character correct, in 2.46 and 2.59 seconds. Over 24 updates per run, injected touch to a shortcut becoming observable through Android accessibility was 100–113 ms median and 142–165 ms p95. These readings include input injection, cross-process accessibility traversal and polling. First-pixel latency remains unmeasured. Android reported 4 janky frames out of 525 and 5 out of 528, with a frame-time p95 of 28 ms in both speed tests. [Touch measurements](qa/result-speed.json) · [Full nine-mode repeat](qa/repeat.json)

## Release status and next verification

**Rotation has one known editor-specific failure.** In a native EditText, a partly composed sentence survived activity recreation and accepted further input in landscape. In the emulator's Android Settings search, the verified query `wlan` intermittently restored as `an` after rotation. The preinstalled Gboard reproduced the identical truncation on the same image. Both the portrait typing and subsequent landscape typing worked in Satz. The shared failure leaves the cause unresolved. [Native recreation](qa/result-rotation.json) · [Settings with Satz](qa/result-outside.json) · [Settings with Gboard](qa/result-outside-gboard.json)

The repository includes runtime notices, wordfreq attribution and share-alike terms for the derived lexical pack, Unicode notices, and Tatoeba contributor attribution by sentence ID. The private research corpora, comparator apps and specialist weights are excluded from the product APK. A public release would still need a review of the complete source-specific notices and distribution terms. [Bundled asset provenance](assets/SOURCES.txt)

The remaining acceptance work is a physical-phone trial. On the reference phone, verify Samsung Notes, a messaging editor and a browser with both layouts, then test landscape, gesture navigation, large text, TalkBack and haptic feel. Compare sustained typing power, thermals and peak PSS against the current keyboard on the same phone. The emulator establishes functional behavior and a latency baseline. It cannot establish battery cost, long-term personal acceptance, or the real touch-error rate on Samsung hardware. English and switch-point accuracy need a new, rights-cleared conversational evaluation set before another model is promoted. The app, reproducible tests, recorded outcomes and first model checkpoint are preserved in local Git.

