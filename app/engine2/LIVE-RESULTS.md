# Android keyboard comparison

The dedicated Android 15 emulator ran in airplane mode, portrait 1080 × 2400 at 420 dpi. Gboard 14.2.09.629370537-preload-x86_64 had English (US) and German (Germany) enabled for multilingual typing. The visible EN · DE QWERTY layout was used throughout. The installed Samsung version, downloaded language packs and a real user's learned history can produce different results.

## Protocol

Each keyboard received the same initial editor contents. The fixture physically tapped the final context word and a space, checked the editor, then physically tapped the prefix. For effort trials it tapped a displayed exact reference whenever acceptance saved at least one letter tap, otherwise it typed another letter. It verified the complete editor contents after the separator. The reported effort excludes the separator, time spent inspecting suggestions, and corrections needed after an incorrect final word. Separate counts identify invalid contexts and unsuccessful edits.

An initial accessibility-only Gboard pilot omitted visible candidate cells. A cropped screenshot showed a right-hand word missing from the accessibility tree. Those measurements have been excluded from the comparison. The replacement fixture combines accessibility with offline Windows OCR of all three physical Gboard slots and checks insertion by actually tapping the result. Satz exposes each visible candidate through an explicitly labeled accessibility node.

The final comparison uses a separately frozen panel with disjoint context/target pairs across its three studies. All outcomes were collected after the APK was signed and the prediction model locked. The panel draws equally from six groups, with public conversational German/English, UD German/English and both directions of German–English switching. The public conversational part uses held-out OASST prompt trees. It limits each study to one example per tree per group. Reference words have at least four letters; tapped prefix or effort letters must be available directly on the shared QWERTY layout. This is a targeted completion benchmark. Earlier pilots on the emulator can have exposed individual words, and no personal phone histories were imported.

## Visible next-word and two-letter suggestions

Of 48 fresh prompts, the editor contained the expected context and prefix on all three keyboards for 47. Both Satz versions preserved all 48. Gboard changed one context. On the 47 matched prompts, every reported two-letter reference was successfully inserted by tapping the corresponding candidate. I checked the Gboard reference hits against all 96 captured strips, including the excluded prompt. [Per-case results](results/fresh-live-comparison.json) · [Strip images](results/gboard-strip-audit/)

| Group | Matched prompts | Next word, 0.1.0 / 0.2.0 / Gboard | Two letters, 0.1.0 / 0.2.0 / Gboard |
|---|---:|---:|---:|
| German conversational | 7 | 0 / 0 / 0 | 2 / 3 / 0 |
| English conversational | 8 | 0 / 1 / 1 | 2 / 2 / 2 |
| German UD | 8 | 1 / 1 / 0 | 3 / 3 / 0 |
| English UD | 8 | 0 / 0 / 1 | 3 / 5 / 5 |
| German → English | 8 | 0 / 0 / 0 | 1 / 1 / 1 |
| English → German | 8 | 0 / 0 / 0 | 1 / 1 / 0 |
| **Total** | **47** | **1 / 2 / 2** | **12 / 15 / 8** |

All eight Gboard two-letter hits were also Satz 0.2.0 hits. The seven additional matches were German target words. The English-target counts were identical. Gboard was English-primary with German enabled; the exact provisioned German model on this older emulator build could not be established. This result supports an advantage for this particular setup and panel. It does not show general superiority over current phone Gboard.

## Damaged-prefix recovery

The fixture tapped a predefined damaged prefix and checked the actual editor after tapping the intended candidate. All 24 editor contexts and prefixes were valid throughout. Correct insertions rose from **5/24 in 0.1.0 to 10/24 in 0.2.0**. Gboard recovered **5/24**. On the four English conversational cases Gboard recovered three and Satz 0.2.0 recovered two. The 24 Gboard strip crops were checked against the reference ledger. [Per-case recovery](results/fresh-damaged-comparison.json) · [Visible strips](results/gboard-strip-audit/damaged-1.png)

## Input effort, corrections and responsiveness

### Actual input effort and spelling preservation

Twenty-four separate targets used ordinary physical key taps. One starting context had changed under Gboard. On the other 23, all three keyboards produced the expected final word before and after the separator. Those references contained 169 letters. Satz 0.1.0 used **104 word-entry taps**, 0.2.0 used **102**, and Gboard used **145**. The update saved two more actual taps than the original Satz on this small set. Its larger gain in the 745-case replay is a prediction of possible savings under immediate acceptance. [Paired actual-tap ledger](results/fresh-effort-comparison.json)

The fixture accepted 19, 20 and 10 suggestions respectively. A visual audit of the Gboard effort strips found one missed opportunity: “that” was already visible after “th”. Taking it would reduce Gboard from 145 to 144 taps under the scripted policy. The recorded count is the actual number of taps delivered. These trials exclude separator cost and time spent looking at the strip. [Effort audit, page four](results/gboard-strip-audit/effort-4.png)

With twelve distinct, deliberately unusual literal spellings, both Satz releases preserved 12/12 after space. Gboard preserved 11/12; “buildbrief” was present before the separator and changed on it. This is a small targeted safeguard test with case-insensitive spelling checks.

### Timing and memory

In a separate same-day learning test the fixture manually entered three invented pairs four times each. All twelve training edits succeeded for both keyboards. Gboard then offered the first word on two of three contexts and the second on all three. Satz offered neither word on day one. Neither offered a whole pair. Gboard adapted sooner in this experiment. Satz deliberately requires evidence on separate days. Its four-day recall and phrase tests are in the [release report](STATUS.md). [Satz same-day replay](results/device/v2-same-day.json) · [Gboard same-day replay](results/device/gboard-same-day.json)

Each trial tapped a third letter after two typed letters and timed until the set of accessible candidate strings changed. All 24 editor checks passed on all three keyboards. A new valid prefix need not change the suggestion set. The timeout was 850 ms. Gboard's accessibility tree exposes only part of its strip, so its time measures the first observable accessible change. PSS is the visible package process from dumpsys meminfo at the end of the run.

| Measure | Satz 0.1.0 | Satz 0.2.0 | Preloaded Gboard |
|---|---:|---:|---:|
| Observable changes / 24 | 18 | 18 | 24 |
| p50 among observed changes | 100 ms | 100 ms | 127 ms |
| p95 among observed changes | 170 ms | 187 ms | 163 ms |
| Visible process PSS | 91.1 MiB | 140.6 MiB | 198.7 MiB |

The Android engine and CPU measurements are in the [release report](STATUS.md). The emulator reported virtual AC power. Physical energy use, thermal throttling and typing speed need a handset trial.

## Reproducibility

The project contains the paired ledgers and labeled Gboard strip images. The raw fixture JSON and original-size optical frames are retained in the local engine2 cache. The fresh TSV SHA-256 values were 49ebecd97632db6fd50fe53c7d73d7925bb2fa80cb717b7f4cd39d670d0cc70a (live), b98cb5917197964113a507e8b38de9edf3e3424e1170a9283a54dc83f5347c26 (effort) and 1989ba050165a65a24e5907fb67b98fcca172ca3f6228649f6bac3a938cd0007 (damaged). [Reproduction commands](REPRODUCE.md)

