# Offline bilingual keyboard · Phase 2 decision

**23 November 2026 · Recommendation for review**

**Select a bilingual lexical decoder with cached neural word scores, running on bundled ONNX Runtime for Android.** Compute context once after a committed word and reuse the distribution while the user types. Use the small bilingual GRU as the low-memory option. The German specialist blend is the strongest tested German configuration. Keep it as a research pack until its memory use, physical-device behavior and redistribution rights are resolved.

**Readiness is conditional.** The editor, lexical engine, model interface and learning controls are ready for a separately authorized implementation phase. A premium bilingual prediction release still needs better English and switch-point modeling, rights-cleared conversational data and reference phone measurements. The lab contains a test editor and inference harnesses. Full keyboard development has not started.

## What was built and compared

The local project trains a six-word-history, 64-unit GRU on 297,944 next-word examples. The reference decoder blends a Witten–Bell trigram with a two-language frequency list and the GRU's 8,192-entry output. It can recover a mistyped prefix by searching single horizontal substitutions at any of its positions. A synthetic SQLite learning store supports promotion, inspection, editing, removal and reset.

The chosen research blend adds one forward pass of a German 33M-parameter transformer. A soft language prior from the preceding four words controls its influence. The model scores complete word-final SentencePiece tokens, merges their mass onto matching lexical forms, and preserves both dictionaries. The prior can skip the specialist in English. It never removes English or German candidates. This avoids generating a new suffix on each keypress. The single-token mapping misses some compounds and rare words.

I also ran Gemma 3 270M Q8, LFM2.5 350M Base Q4, the German specialist as a standalone neural proposal, a frequency-augmented lexical control, and a 24-candidate grammar-constrained decoder. Different training data, precision, vocabulary and decoding policies matter to these comparisons. The results select a pipeline. The comparison cannot isolate architecture under equal training budgets. [German checkpoint](https://github.com/VerbalJungle/FUTO-Transformer-DE/releases/tag/v0.9_1-quantized) · [Gemma checkpoint](https://huggingface.co/ggml-org/gemma-3-270m-GGUF/tree/360e988e4c99209d62d171ca1a46aceb4b224791) · [LFM base model](https://huggingface.co/LiquidAI/LFM2.5-350M-Base)

## Prediction quality

The main replay contains 160 German and 160 English word boundaries from held-out UD sentences, plus 100 annotated switches in each direction from Denglisch. All are disjoint from the Phase 1 selections. Writers and domains can recur across slices, and overlap with pretrained model corpora is unknown. Counts below are exact, case-insensitive top-three hits. Prefix columns exclude words with two or fewer letters. Each cell gives **next word / completion after two letters**.

| Policy | German · 160 / 152 | English · 160 / 129 | DE → EN · 100 / 90 | EN → DE · 100 / 98 |
|---|---:|---:|---:|---:|
| Trigram | 23 / 61 | 34 / 63 | 0 / 9 | 1 / 19 |
| Trigram + broader word frequencies | 21 / 60 | 34 / 62 | 0 / 9 | 1 / 22 |
| Bilingual GRU + broader lexical model | 26 / 65 | 35 / 66 | 0 / 8 | 2 / 22 |
| German specialist proposal + lexical slots | 34 / 76 | 28 / 61 | 0 / 10 | 2 / 25 |
| Gemma proposal + lexical slots | 31 / 57 | **49** / 59 | **3** / 8 | 3 / 19 |
| LFM proposal + lexical slots | 29 / 56 | 42 / 59 | 1 / 8 | 1 / 19 |
| **Integrated, language-weighted specialist** | **38 / 81** | 35 / **66** | 0 / 9 | **3** / 23 |

**German justified the specialist.** On the main replay it gained 17 two-letter hits and lost one against the GRU core. On a second slice it reached **47/77**, versus **38/77** for the core and **36/77** for the trigram. The English core added only one next-word hit over the trigram on the main set. Gemma remains a useful English quality reference. A compact English or shared bilingual specialist trained on suitable text is the largest untested model opportunity.

**Switching remains the principal quality gap.** The integrated model recovered 3/200 intended words immediately across switches. Two letters raised recovery to 32/188. On the follow-up, selecting among 24 candidates with Gemma gave **9/57 DE → EN** and **17/57 EN → DE**, compared with **7/57** and **19/57** for the integrated model. Only 22/57 intended words in either direction were even in the candidate pool. Reserving a slot for the other language yielded 7/57 and 16/57. Improve vocabulary and mixed-domain retrieval before increasing decoder size. Switch annotations select unusually difficult events. The follow-up was used during design and needs independent replication. [Denglisch corpus](https://aclanthology.org/2023.sigtyp-1.5/) · [Constrained results](results/constrained.json)

With one simulated neighboring-key error in the first three letters, the integrated model recovered **61/114 DE, 69/108 EN, 19/83 DE → EN and 12/77 EN → DE**. The trigram recovered 41, 66, 18 and 9 respectively. Under ideal acceptance the integrated model saved **949/3,427 letter taps (27.7%)**, versus **707/3,427 (20.6%)** for the trigram. Each profitable exact suggestion cost one acceptance tap. The simulation omits visual search, spaces, punctuation and undo. The direction mix intentionally overweights switches. [Paired baseline outcomes](results/paired.csv) · [Integrated results](results/integrated.json)

## Real keyboard controls

I installed HeliBoard 4.2 on an offline Android 15 emulator and used its preloaded Gboard 14.2.09.629370537. The same test editor seeded the sentence context, tapped two lowercase keys, verified the resulting text, and read the visible suggestions. All 104 HeliBoard cases and 32 Gboard cases had verified input and a readable strip. The lab column scores the same cases in the prototype ranker, without rendering a prototype IME.

| Slice | Lab, three proposals | Lab, two proposals¹ | HeliBoard | Gboard |
|---|---:|---:|---:|---:|
| English, default EN profile | 21/32 | 19/32 | 13/32 | 12/32 |
| German, EN QWERTY + German secondary | 12/24 | 11/24 | 0/24 | — |
| DE → EN, same bilingual configuration | 4/24 | 4/24 | 2/24 | — |
| EN → DE, same bilingual configuration | 6/24 | 6/24 | 0/24 | — |

¹ This sensitivity check reserves one slot for the literal prefix. The trigram alone also achieved 21/32 in the English control. The comparison gives no neural-specific advantage on that slice. German used lowercase input, English-primary geometry and German as HeliBoard's secondary language. Seeded editor context, different access to composing history, old preloaded Gboard and a small sample limit interpretation. These scores do not establish superiority in everyday typing, on a German-primary layout or against current phone Gboard. [Verified per-case controls](results/ime-comparison.json) · [HeliBoard release](https://github.com/HeliBorg/HeliBoard/releases/tag/v4.2)

## Phrases, learning and correction

- **Keep general sentence continuation experimental.** Gemma exactly matched the next two words on 5/111 German and 9/112 English cases. LFM reached 2/111 and 5/112. Both scored zero on 138 switch cases. Requiring agreement with the lexical phrase offered 10 continuations across 361 eligible cases, of which three matched. A simple probability threshold offered 60, of which two matched. Human ratings could credit other sensible continuations. Neither policy earned a permanent strip slot.
- **Start with confirmed personal phrases.** In 32 scripted histories, a phrase manually retained on three distinct days reappeared in all 32 later probes. A 100-repeat one-day typo burst per history produced zero promotions. Private entries, automatic suggestions and unstable edits produced no stored evidence. Reopening the store, editing, removing a component word and resetting passed. This validates the rule and persistence mechanics. It provides no estimate of real acceptance or false promotion over months. [Learning and phrase trials](results/learning-and-phrases.json)
- **Default to suggestion-only corrections.** A dry-run rule kept known words, required high probability and a 20:1 margin, and changed 0/520 clean references. It repaired only 31/382 simulated errors. With zero observed false changes, the one-sided 95% independent-trial upper bound is about 5.7 per 1,000, above the Phase 1 goal of one per 1,000. Natural errors and clustered writers require a larger study. [Correction results](results/correction.json)

## Android feasibility and cost

Both compact models ran with the bundled CPU provider. I restored the German checkpoint from its external tokenizer and original tensor names, verified the fixed-window float forward pass against the restored model, and exported a 40.89 MB INT8 ONNX graph. Top-token agreement was 38/40 after quantization on the host and 39/40 between host INT8 and Android INT8. The GRU graph is 4.33 MB and the lexical pack is 15.21 MB. The integrated **three-word strip matched on all 80 Android parity cases**. [Export checks](results/specialist-export.json) · [ONNX Runtime Java API](https://onnxruntime.ai/docs/get-started/with-java.html)

| Measured on x86_64 Android emulator | Bilingual GRU core | Core + routed German specialist |
|---|---:|---:|
| Warm refresh + selection, p95 | 0.85–0.97 ms | 6.67–7.09 ms |
| Same operation, p99 | 2.46–2.50 ms | 8.59–9.72 ms |
| Cached two-letter lookup, p95 | 0.026–0.029 ms | 0.028–0.033 ms |
| Fresh-process initialization, warm OS cache | 89–96 ms | 195–197 ms |
| Warm shell-process PSS | 104.5–105.4 MiB | **164.6–165.7 MiB** |

Ranges span three alternating fresh-process runs per configuration, 240 timed refreshes per run. Each used two ORT CPU threads. Java performed inference, lexical interpolation and top-three selection. Input token IDs and routing features were precomputed. Times exclude tokenization, touch dispatch and rendering. The blended process already exceeds the 150 MiB planning budget before adding an IME UI. Disabling prepacking, memory patterns and the arena in an exploratory run produced little memory relief. Load the lexical core first and profile lazy specialist residency and mapped lexical data on the reference phone. [Repeated emulator runs](results/emulator-repeats.json) · [Memory configuration trial](results/android-lean.json)

The standalone GGUF alternatives also ran natively on the emulator. With two CPU threads and five repetitions, Gemma and LFM processed a 32-token prompt at 208 and 60 tokens/s respectively, and decoded at 88 and 44 tokens/s. On the Windows host, six-token boundary requests took about 51 and 46 ms median. Grammar-constrained prefix requests took 236 and 98 ms median. These are different workloads. The small quality gains and runtime overhead argue against generating on every key. Both Android ABIs were built. Only x86_64 was executed. Phone latency, battery and thermal behavior remain **unmeasured**. [Gemma benchmark](results/gemma-emulator-bench.json) · [LFM benchmark](results/lfm-emulator-bench.json)

## Licensing and implementation gates

| Asset | Release decision |
|---|---|
| UD German-GSD and English-EWT | Use for local evaluation and research training. Both distinguish annotation/database rights from the underlying text. Replace or clear the source text before shipping derived lexical tables or the trained GRU. [German terms](https://github.com/UniversalDependencies/UD_German-GSD/blob/r2.17/README.md) · [English terms](https://github.com/UniversalDependencies/UD_English-EWT/blob/r2.17/README.md) |
| Denglisch and wordfreq | Denglisch was evaluation-only. Its repository supplies citation instructions without an identified blanket redistribution grant. Wordfreq's frequency data carry CC BY-SA terms and source notices separate from its code. Maintain attribution and determine applicable obligations for generated packs, or rebuild frequencies from cleared text. [Denglisch](https://github.com/HaifaCLG/Denglisch) · [wordfreq](https://github.com/rspeer/wordfreq#license) |
| German 33M, Gemma and LFM | Keep the checkpoints and conversions in the private research cache. The German corpus card lists multiple sources and CC BY-SA. Establish explicit rights for the exact release weights, tokenizer, underlying sources and conversion. Gemma has model and derivative terms, including specified distillation. LFM has a commercial revenue condition. Its Q4 file came from a pinned third-party conversion. All three remain research assets. [German corpus card](https://huggingface.co/datasets/VerbalJungle/German-KeyboardLM-Corpus) · [Gemma terms](https://ai.google.dev/gemma/terms) · [LFM license](https://huggingface.co/LiquidAI/LFM2.5-350M-Base/blob/main/LICENSE) |
| Runtime and comparator apps | Bundle ORT only after retaining its license and third-party notices for the chosen build. The comparators were installed on the project emulator. Their code, model packs and artwork are outside the proposed product. [ORT license](https://github.com/microsoft/onnxruntime/blob/main/LICENSE) · [Third-party notices](https://github.com/microsoft/onnxruntime/blob/main/ThirdPartyNotices.txt) |

**Review decision.** Authorize the keyboard foundation if the reviewer accepts the cached scoring interface, portable lexical fallback and separate release gate for the weights. Before enabling the specialist by default, run the supplied arm64 replay on the reference phone and a midrange phone, measure total IME PSS and energy during sustained typing, and compare against lexical-only. Before claiming premium bilingual quality, collect rights-cleared, writer-disjoint conversational data and real touch traces. Retest English, both switch directions, German casing and novel compounds, then measure actual tap savings, unwanted changes and phrase acceptance over time. [Environment and reproduction guide](README.md)

