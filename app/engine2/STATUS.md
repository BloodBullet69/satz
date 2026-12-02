# Satz Keyboard 0.2.0 · Prediction Engine 2.0

The current [0.2.1 AMOLED build](AMOLED.md) uses the same prediction model, dictionary and learning rules. This page records the 0.2.0 benchmark.

**The signed update improves English next-word prediction and recovery from damaged prefixes. Switching languages before the first letter remains the weakest case.** Install over 0.1.0 to retain the encrypted personal store. Tests used the actual offline Android IME on an Android 15 x86_64 emulator. A Samsung Galaxy S24 Ultra was unavailable. [APK](../../../Satz-Keyboard-0.2.0.apk) · [Install and enable](../INSTALL.md) · [Live keyboard comparison](LIVE-RESULTS.md) · [Reproduce](REPRODUCE.md)

## Architecture decision

A 236,369-word bilingual decoder combines absolute-discount four-gram counts, continuation and frequency priors, and a 12-word neural context. The student has two four-head attention blocks of width 128, a 16,384-class head including reserved classes, and 2,048 suffix buckets for infrequent inputs. It scores the probable next words when the history changes. Each keystroke then searches that cached distribution using its typed prefix and weighted edit alternatives. Both languages remain active on both layouts. The current QWERTZ or QWERTY geometry changes which keys count as neighbors.

The development comparison used 474 contexts across six groups. It gave equal weight to each group, then weighted next-word, two-letter and damaged-prefix accuracy at 40%, 35% and 25%. Each supervised neural candidate saw the same training examples, budget and vocabulary. The distilled variant additionally received 800,203 soft training targets from a local Qwen3-0.6B-Base teacher. Its teacher distribution covers single-token whole words in the student vocabulary, which limits its coverage of German morphology. The fixed test panel was scored after model and blend selection.

| Candidate | Development score |
|---|---:|
| Released 0.1.0 hybrid | 0.251 |
| Expanded lexical decoder alone | 0.325 |
| Expanded decoder + supervised MLP | 0.353 |
| Expanded decoder + supervised attention | 0.359 |
| Expanded decoder + distilled attention, selected | **0.366** |
| Selected model with an oracle providing the target language and a language-specific ranking bias | 0.372 |

An oracle that supplied the next language produced only a small overall gain with this ranking method. On development DE→EN cases it left both next-word and two-letter hits unchanged. This test supports retaining simultaneous input for this release. A separately trained monolingual model or an explicit switch-language intent could behave differently.

The 11,973,672-byte ONNX model uses dynamically quantized linear layers and two ONNX Runtime CPU threads on Android. Compared with the floating-point student, top-one agreement was 96.8% and top-three overlap 97.2% on development inputs. Loading, inference and prefix search run on a background worker. Three consecutive neural calls above 60 ms disable neural scoring for that predictor instance. The lexical pack remains available. The app has no network permission. GPU and NPU acceleration on the S24 have not been benchmarked.

### Alternatives considered

- Google's Neural Search Space constructs a context-dependent finite-state search space from the neural model. Satz uses the related principle of context-dependent scores throughout prefix recovery and retains an explicit vocabulary for uncommon words. A full touch-lattice FST needs calibrated tap distributions and an editing-error benchmark to justify its added complexity. [Google's Gboard paper](https://aclanthology.org/2024.emnlp-industry.93/)
- Coordinate-aware LLM decoding is a credible alternative for segmenting noisy touchscreen input. The published task and device differ from retaining an actively composed bilingual word with conservative correction. This release's edit model was tested on damaged prefixes. It does not learn touch coordinates. [Touchscreen decoding study](https://pmc.ncbi.nlm.nih.gov/articles/PMC12723528/)
- FUTO's 2026 swipe models separate geometry, decoding and context. The available context model is English-only, the decoder is specialized for English QWERTY gestures, and the published weights have FUTO-specific terms. This release includes none of these assets. Google's component-based compound decoding remains a candidate for out-of-vocabulary German compounds. [FUTO model card](https://huggingface.co/futo-org/futo-swipe) · [German compound decoding](https://research.google/pubs/handling-compounding-in-mobile-keyboard-input/)
- The Phase 2 comparison already measured costs and coverage limits of running a generative model directly. Here a larger multilingual teacher contributes during training and the phone runs only the distilled student. The test data does not establish that this beats all possible neural-only decoders. [Phase 2 measurements](../../PHASE-2.md) · [Teacher model](https://huggingface.co/Qwen/Qwen3-0.6B-Base)

## Held-out typing quality

These are case-insensitive exact-reference hits in up to three suggestions. Prefix rows exclude already complete targets. A noisy case damages the first four letters of a word of at least five letters with a deterministic skipped, duplicated, neighboring or transposed key. The 401 distinct noisy inputs contain one simulated error each. The app's production Java decoder reproduced both releases' noisy totals on Android.

| Metric | Opportunities | 0.1.0 | 0.2.0 |
|---|---:|---:|---:|
| Next word | 745 | 100 (13.4%) | **149 (20.0%)** |
| One letter | 718 | 225 (31.3%) | **264 (36.8%)** |
| Two letters | 646 | 258 (39.9%) | **317 (49.1%)** |
| Three letters | 506 | 251 (49.6%) | **279 (55.1%)** |
| Damaged prefix | 401 | 61 (15.2%) | **178 (44.4%)** |
| Potential letters saved, counting one tap to accept | 4,427 | 1,229 (27.8%) | **1,413 (31.9%)** |

The lexical fallback alone yielded 119 next-word, 289 two-letter and 166 noisy hits. The language model supplies additional gains, especially for next-word selection. Potential savings assume the reference is recognized immediately whenever offered. The separate [touch trials](LIVE-RESULTS.md) count actual taps and verify editor contents.

On the same cases the update gained 59 next-word hits and lost 10, gained 68 two-letter hits and lost 9, and gained 126 noisy hits and lost 9. Stratified case-bootstrap 95% intervals for the changes were +4.4 to +8.6, +6.7 to +11.6 and +24.4 to +33.9 percentage points respectively. These intervals describe variation within this corpus mix. They do not predict the improvement for an individual user. [Paired results](results/paired.json)

Each cell below gives old hits → new hits / eligible cases.

| Held-out group | Next | Two letters | Damaged prefix |
|---|---:|---:|---:|
| German public conversational prompts | 3 → 7 / 25 | 11 → 12 / 23 | 1 → 5 / 13 |
| English public conversational prompts | 45 → 76 / 200 | 89 → 119 / 154 | 18 → 56 / 77 |
| German UD | 20 → 27 / 160 | 66 → 74 / 152 | 12 → 37 / 96 |
| English UD | 28 → 34 / 160 | 58 → 77 / 129 | 13 → 45 / 74 |
| German → English switch | 1 → 3 / 100 | 11 → 10 / 90 | 14 → 25 / 70 |
| English → German switch | 3 → 2 / 100 | 23 → 25 / 98 | 3 → 10 / 71 |

**Uncommon vocabulary.** On the same 204 words outside the 0.1.0 neural vocabulary, surface dictionary coverage rose from 154 to 169. Hits at two letters rose from 4 to 16, at three from 14 to 27 and at four from 45 to 52 of 195 eligible cases. Thirty-five reference words still have no surface entry. New names and compounds outside the lexicon depend on manual typing, personal dictionary entries or repeated local usage. [Fixed rare-word evaluation](results/tail.json)

**Useful alternatives.** A separate multi-reference English replay used 200 three-word contexts shared by different held-out public conversation trees. Version 0.2.0 suggested the designated reference 57 times and at least one independently attested continuation 101 times. Version 0.1.0 scored 36 and 69 respectively. Only five German contexts qualified, with 1 versus 2 any-attested hits for new and old. A word attested after the same suffix is a plausible alternative under that short context. Actual user intent, attention cost and satisfaction require a human trial. [Multi-reference results](results/alternatives.json)

## Personalization, editing and privacy

Only manually committed words in eligible fields contribute. A word becomes eligible after three distinct days. The local store now also distinguishes the last two manually committed words. For a two-word continuation, both links must have observations on at least four distinct days and at least 80% of the accumulated day-support in their context. The second link must have a unique promoted continuation. The strip offers the learned phrase for an explicit tap. General sentence generation stays off. Selecting a suggestion does not train the system on its own output.

On ten synthetic recurring bilingual contexts sharing their last word, both versions promoted zero targets after one or two days. After four simulated days the old personal ranker recovered 3/10 in its top three and the new one recovered 10/10. The fixture establishes context disambiguation; it does not estimate long-term value for a real person. Real IME touch tests also accepted a learned two-word phrase with exactly one trailing space and confirmed an empty strip in a password field. Conflicting continuations suppressed a test phrase. A unique learned typo repair required eligibility and disappeared when learning was disabled. Settings still expose inspection, rename, forgetting and deletion. Forgetting removes the word from stored two-word contexts too. [Android verification](results/device/)

The Android suite exercised native editing, WebView, legacy key events, layouts, explicit correction, settings, clipboard pins/favorites, private clipboard handling and private fields. A genuine 0.1.0 → 0.2.0 in-place update successfully read the old encrypted learned word, shortcut and pinned clip. An Android Settings search rotation changed “wlan” to “an”; the same system app and Gboard showed the same behavior in the preserved control. Rotation in the native editor passed.

## Responsiveness and resource cost

Android 15 x86_64, airplane mode, local signed APK. These samples include emulator scheduling variance. The same 520 replay contexts and eligible two-letter lookups were used for both release engines.

| Measured quantity | 0.1.0 | 0.2.0 |
|---|---:|---:|
| Signed APK | 24.1 MiB | 47.0 MiB |
| Context refresh plus next strip, p95 | 1.26 ms | 1.84 ms |
| Cached two-letter lookup, p95 | 0.027 ms | 0.038 ms |
| Damaged-prefix lookup, p95 | 0.049 ms | 0.128 ms |
| Process CPU for replay, model already loaded | 826 ms | 1,461 ms |
| Wall time for replay | 438 ms | 757 ms |
| Whole instrumented process PSS after replay | 93.9 MiB | 186.1 MiB |
| Visible IME process PSS after native typing suite | 99.6 MiB | 140.4 MiB |
| Tap to accessible shortcut, p95 in native typing fixture | 142 ms | 213 ms |

Hybrid load took 450 ms in the latest replay, 763 ms in an earlier run. The same-run baseline loaded in 129 ms. The two-thread CPU can consume more CPU time than elapsed wall time. The old accessibility figures come from the preserved 0.1.0 fixture run. The updated 35-character burst committed all text; the test also recorded 27 janky frames of 581. CPU time increased materially. These timings do not establish battery endurance or performance on an ARM phone. Cross-keyboard measurements using an identical touch probe are in the [live report](LIVE-RESULTS.md).

The original Phase 2 shell prototype measured 0.85–0.97 ms p95 with its small GRU and 6.67–7.09 ms with the German specialist. That benchmark supplied precomputed input features and omitted the IME. The new release's visible process was below the original 150 MiB planning budget in two samples, while its instrumented replay exceeded it. [Phase 2 conditions](../../PHASE-2.md)

## Data, licensing and release integrity

The trainer deduplicated 709,382 public segments before adding repeated original everyday examples. Inputs include attributed Tatoeba, wordfreq priors, Common Voice sentence text and filtered public OASST1 messages. OASST dev/test splits are by conversation tree; authors can overlap. UD and Denglisch remain evaluation data for these models. The frozen UD/switch panel was used in earlier phases, so this release also added a fresh public conversation panel. Public prompts and edited corpus sentences differ from personal messaging. German chat has the smallest monolingual sample. Case-insensitive hits do not verify German capitalization or complete inflectional correctness.

The APK includes Tatoeba source IDs and authors, upstream notices, Apache 2.0 text and the wordfreq-derived pack under CC BY-SA 4.0. Qwen's Apache-licensed teacher is training-only. Denglisch texts and Gboard components stay outside the APK. External publication of other assets, additional mixed-language data or derivative checkpoints needs its own provenance review. No private message was uploaded or used for training. [Bundled sources](../assets/SOURCES.txt) · [OASST dataset](https://huggingface.co/datasets/OpenAssistant/oasst1) · [Reproduction and hashes](REPRODUCE.md)

**Release verification.** The APK beside the repository and the installed emulator APK both hashed to c93cd8b0a5aac2088fcc6670f3d6d2682c3e440a611c6af66cb1e5d79e0add45. Its signer matches the preserved 0.1.0 release. The package is ink.satz.keyboard, version code 2, arm64-v8a and x86_64, minimum API 28. Production requires zero Android permissions. Training and QA fixtures are excluded.

## Remaining work that could change the decision

1. Run the same offline trials with the S24 Ultra's current, fully provisioned bilingual Gboard. Compare warm/cold start, frame timing, power and thermal behavior, then run a voluntary on-device trial of actual suggestion acceptance over multiple days. Keep only aggregate counters locally if the user opts in.
2. Collect or license conversational German–English switch training data from a source separate from Denglisch evaluation. Measure first-word switch accuracy, remaining letters and false language changes separately. An explicit language switch is worth retesting with an independently trained language-conditioned decoder.
3. Test compound-component candidates, compound boundaries and spatial touch evidence on real tap traces. Measure exact recovery of unfamiliar words and unwanted suggestions. Reduce the memory cost of arc arrays and model loading if device measurements confirm pressure. Compare each change against this tagged release and the same frozen panels.

