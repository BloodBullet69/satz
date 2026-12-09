# Satz Keyboard 0.3.0 (archived report)

This is the original report for 0.3.0, kept for reference. The current benchmarks are in [FINDINGS.md](FINDINGS.md).

**The largest measured improvement is completing a word the user has already written in the current editor.** The APK keeps both languages active, preserves the existing encrypted user store, and adds gray hold-character hints, configurable umlaut keys, a scrollable emoji picker and navigation-aware spacing. [Install and enable](../INSTALL.md) · [Reproduce the measurements](REPRODUCE.md)

## Typing quality

The paired Android replay uses the same 236,369-word bilingual decoder and quantized 12-word attention model with and without editor-local retrieval. It compares up to three suggestions with an exact reference, ignoring case. OASST examples come from held-out conversation trees. Ordinary targets were selected independently of whether they had appeared earlier. The repeat-enriched sample deliberately selects targets with an earlier occurrence. Those samples can overlap. Switches come from annotated Denglisch texts and include only targets at least four letters long. Cases with empty sentence context count as misses at the boundary. [Native results](results/result-editor-replay.json)

| Source | Targets | Next word, earlier → current | Two-letter completion, earlier → current | Damaged prefix, earlier → current |
|---|---:|---:|---:|---:|
| German | 202 | 15 → 14 | 91 → 99 | 67 → 70 / 159 |
| English | 240 | 32 → 36 | 142 → 154 | 119 → 123 / 186 |
| German → English | 240 | 0 → 0 | 31 → 33 | 65 → 67 / 180 |
| English → German | 240 | 0 → 0 | 32 → 34 | 42 → 43 / 215 |
| German, word already present | 119 | 10 → 17 | 63 → 103 | 36 → 56 / 73 |
| English, word already present | 240 | 30 → 52 | 148 → 222 | 109 → 134 / 168 |

On ordinary German and English texts, ideal acceptance saved 583/1,434 and 799/1,551 letter taps, respectively, versus 547 and 758 previously. This charges one tap for acceptance. Actual use also involves reading and deciding whether to accept. Alternate suggestions can be reasonable without matching the designated word. The earlier multi-reference English evaluation documents that distinction. This release has no new human usefulness ratings. [Multi-reference evaluation](../engine2/results/alternatives.json)

### Actual touch comparisons

These trials inject touches into an installed IME and read the resulting text from a separate Android app. The public panel uses the same prompts across keyboards. Historical entries refer to the recorded 0.1.0, 0.2.0 and Gboard trials. The 0.2.1 release packaged the same prediction weights and lexicon as 0.2.0. All runs used the dedicated Android 15 emulator. Gboard was the bilingual English-primary version 14.2.09.629370537-preload-x86_64 in airplane mode. Words appeared in its visible strip, which was read using accessibility and local screenshot OCR. The installed Gboard version, device and configuration limit generalization. [Joined case counts](results/live.json) · [Historical protocol and audit](../engine2/LIVE-RESULTS.md)

| Matched public panel | Satz 0.1.0 | Satz 0.2.0 | Satz 0.3.0 | Gboard |
|---|---:|---:|---:|---:|
| Next-word hits / 47 | 1 | 2 | 2 | 2 |
| Two-letter hits / 47 | 12 | 15 | 15 | 8 |
| Damaged prefixes correctly inserted / 24 | 5 | 10 | 10 | 5 |
| Actual word-entry taps for 23 jointly correct words, 169 letters | 104 | 102 | 97 | 145 |
| Uncommon literals preserved after space / 12 | 12 | 12 | 12 | 11 |

An additional eight-case fixture puts earlier words in the editor before typing. It includes four unusual repeated names or terms and four unrelated-target controls. Seven cases ended with the intended text on all three keyboards. They required **27 taps on 0.3.0, 44 on the signed 0.2.1 reference payload and 50 on Gboard**. The three jointly correct repeated terms took 12, 29 and 29 taps. The four controls took 15, 15 and 21. The German-only rare word was also accepted in four taps on Satz 0.3.0. One Gboard coordinate tap entered a different letter, so it was excluded from the paired total. Prepopulated editor text tests access to a current document. Cross-field learning behaves differently. In the previous same-day study Gboard reused novel vocabulary across fields sooner than Satz. This fixture cannot establish an overall advantage over Gboard. [Actual Gboard suggestion strips](results/reuse-audit.png)

## Architecture and learning

The released engine interpolates bounded editor-local evidence with its existing word scores. Recency and matching one or two preceding words contribute separately. It reads at most 1,024 UTF-16 code units before the cursor in eligible editors. New spellings can compete with dictionary entries through the same prefix and mistap search, with a higher evidence threshold before the first few letters. Editor-local text is cleared when input changes. The implementation uses ONNX Runtime CPU and keeps the existing lexical fallback. This application of local word reuse is informed by prior work on word repetition in distant context and context-dependent candidate search. [Context and copying study](https://aclanthology.org/P18-1027/) · [Gboard neural search space](https://aclanthology.org/2024.emnlp-industry.93/)

Encrypted persistent learning uses manual commits. Repeated taps or the acceptance of an offered name do not count as independent days of evidence. A familiar context can offer a completion after two recent distinct days and two matching letters. Broader promotion needs three distinct days. Evidence for recently changing usage decays with a ten-day half-life while established support remains. A learned two-word continuation requires consistent evidence across at least four days for both links. General sentence completion stays disabled. The user can disable editor-local use or learning, inspect words and their histories, forget individual associations, rename words and reset learned vocabulary.

The 95-logical-day test covered a repeated same-day typo, provisional context and expiry, recall after months, a new habit outranking an older habit, and editing and forgetting. A separate ambiguity fixture rejected an unreliable continuation and a separate four-day test recalled 10/10 learned targets. Private, password and no-learning fields were exercised through the real keyboard. These are controlled observations. A multiweek trial with the maintainer's actual writing remains open. [Learning horizons](results/result-horizons.json) · Phrase and ambiguity · Persistence and privacy

### Challengers for first-word switching

| Candidate | Measured outcome |
|---|---|
| Word translations projected into the next-word distribution | Built 4,054 mappings from 17,786 credited parallel sentences. On DE→EN development cases two-letter hits fell from 8/37 to 6/37 or 4/37. |
| Boost words observed as borrowings in the training corpus | Across both directions, 564 types passed the support threshold. The lightest boost lost two DE→EN two-letter hits. |
| Increase the bilingual frequency prior | A larger prior helped some three-letter DE→EN cases and displaced correct English suggestions. |
| Sparse topic associations from training sentences | A light topic weight added two DE→EN one-letter hits on development. The original held-out switch panel showed no extra two-letter hits in either direction. A second replay had a one-hit gain in EN→DE and small monolingual losses. |
| Fine-tune the distilled student on aligned language-switch examples | Trained locally on 194,139 unique synthetic contexts alongside ordinary replay. The full update changed development switch next-word hits from 0/40 and 3/40 to 0/40 and 0/40. Partial parameter blends also failed to improve both directions. |

The shipped APK adds none of these experimental assets. The next data investment is naturally occurring, rights-cleared DE/EN conversations with writer-disjoint splits, annotated switch points and touch traces. Tatoeba attribution, wordfreq share-alike information and the existing model notices remain packaged. Denglisch is used for evaluation only. The current release adds only derived Unicode emoji organization and local runtime behavior. [Architecture experiments](results/) · [Existing asset provenance](../assets/SOURCES.txt)

## Keyboard and emoji

QWERTZ defaults to ten keys on the top letter row. Dedicated Ä, Ö and Ü can be restored in Settings. Holding A selects @ by default. Sliding selects ä or Ä, and Settings can swap that preference. Holding O and U selects their corresponding umlauts. Each key's small gray corner hint comes from its actual first alternate and respects Shift. The popup stays anchored to the key. A downward slide cancels. The user can hide hints or adjust the hold delay. The borderless black touch surface and haptic controls remain in both layouts. [Keyboard](results/keyboard.png) · [Anchored alternates](results/alternates.png)

The emoji picker organizes 3,781 fully qualified Unicode sequences into nine categories. It lazily adds rows as the user scrolls. German and English CLDR names and keywords drive search. Holding an eligible emoji opens its variant family. The encrypted store retains up to 96 recent emoji and ranks frequently used items after at least two uses. Tapping inserts into the same editor without closing the picker. Tests inserted multiple emoji, scrolled the grid, selected a skin tone, searched in both languages and verified history after an app-process restart. [Emoji picker](results/emoji.png) · [Touch verification](results/result-everyday.json) · [Process restart](results/result-everyday-reload.json)

At 1080 × 2400 and 420 dpi, the bottom edge of the spacebar moved down 11 px with gesture navigation, from y=2318 to y=2329. Three-button navigation reserved 126 px and both versions ended at y=2266. Taps three pixels inside the bottom edge entered a space in all four combinations. Compact, Standard and Tall heights remain available. Bottom lift can follow the system or add 12 or 28 dp. Samsung's navigation configuration can produce different insets.

## Installation and next verification

The 0.3.0 APK supports Android 9 and newer on arm64-v8a and x86_64. The signed update installs over the earlier release with the same certificate. The installed emulator payload matched the downloadable APK. Prediction, learning and emoji operate offline. The APK requests zero Android permissions. [Package verification](results/release.json)

The next physical-device checks are edge-key and long-press comfort with the phone's gesture navigation, sustained memory pressure, battery consumption over matched typing sessions and personal phrase acceptance over several weeks. Only the emulator was attached. Dictation has its own future milestone, with the supplied waveform and separate cancel/confirm controls saved as the primary visual reference.

