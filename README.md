# Satz Keyboard

**An offline keyboard for Android that writes German and English at the same time.**

Satz predicts, corrects and learns on the device. It has no network permission, sends nothing anywhere and keeps what it learns encrypted on the phone. Type English on a German QWERTZ layout without switching languages, or dictate into the current text field with offline speech recognition.

[Download the latest signed APK](https://github.com/BloodBullet69/satz/releases/latest) · [Install and enable Satz](app/INSTALL.md) · [Changelog](CHANGELOG.md) · [Benchmarks](app/everyday/FINDINGS.md)

<p>
<img src="app/everyday/results/keyboard.png" width="390" alt="Satz keyboard in its black theme with the toolbar, number row and German QWERTZ layout">
</p>

<p>
<img src="docs/screenshots/start.png" width="200" alt="Start page of the Satz app">
<img src="docs/screenshots/intelligence.png" width="200" alt="Intelligence page with the typing portrait and memory card">
<img src="docs/screenshots/touch-accuracy.png" width="200" alt="Touch accuracy page with personal key centres">
<img src="docs/screenshots/learning-activity.png" width="200" alt="Learning activity page with daily totals">
</p>

<sub>App screens rendered from the real settings code with synthetic sample data. The interface follows the phone's language; German is shown.</sub>

## What it does

| | |
| --- | --- |
| **Bilingual prediction** | One model for German and English together, including mixed sentences. Suggestions weigh the sentence so far, the word frequency and where your fingers actually landed. QWERTZ and QWERTY layouts. |
| **Correction on Space** | A touch decoder reads every tap against the nearby keys. Space replaces a word only when a calibrated check is confident, and Backspace right after restores what you typed. A correction you take back twice is never applied again. |
| **Personal learning** | Satz learns the words you use, your own spellings, recurring corrections and where you hit each key, and ranks suggestions accordingly. Every learned word, correction and entry can be reviewed and forgotten in the app. |
| **Remembered entries and forms** | Names, e-mail and web addresses you type yourself again and again are offered in matching fields. Optionally Satz acts as Android's autofill service for your own details entered in the app. |
| **Dictation** | Speak German or English. Recognition runs offline with NVIDIA Parakeet, and the keys stay visible while you record. |
| **Everyday tools** | Clipboard history (off by default), emoji search, text shortcuts, cursor keys, a personal dictionary and a short daily typing practice that also calibrates touch. |

<p>
<img src="docs/screenshots/learned-words.png" width="200" alt="Learned words list grouped by learning state">
<img src="docs/screenshots/toolbar.png" width="200" alt="Toolbar settings with the strip as the keyboard draws it">
</p>

## Privacy

- **No network.** The app declares no internet permission. The only permission it asks for is the microphone, and only when you use dictation.
- **Encrypted on the device.** Learned words, corrections, touch statistics and remembered entries are stored with AES-GCM under a key in the Android Keystore, outside Android's backup.
- **No raw text.** Satz keeps counts and summaries, not what you typed. Typed text, key sequences, clipboard contents and dictation transcripts are never logged.
- **Protected fields stay protected.** Password fields, incognito fields and private mode are never learned from and show no personal suggestions.
- **You stay in control.** Each kind of learning has its own switch, and everything can be deleted per item or at once.

What exactly is stored, and when, is listed in [docs/research](docs/research) for each feature.

## Install

Satz runs on Android 9 (API 28) and newer. Download the APK from the [latest release](https://github.com/BloodBullet69/satz/releases/latest), check the SHA-256 given in the release notes, install it and enable Satz as described in the [installation guide](app/INSTALL.md). Updates install over the previous version and keep everything Satz has learned.

## Build from source

The app is plain Java with programmatic views: no Gradle, no AndroidX and no Kotlin. It builds with JDK 17, Android platform 35 and build-tools 35.0.0. See [building from a clean clone](docs/DEVELOPMENT.md) for the steps, and [the emulator suite](app/everyday/REPRODUCE.md) for the instrumentation checks.

| Path | Contents |
| --- | --- |
| [`app/src/ink/satz`](app/src/ink/satz) | The keyboard (`SatzIME`, `Board`), prediction (`Predictor`), correction (`SpaceCorrection`, `FuzzyRepair`), encrypted storage (`Vault`), dictation and the settings app |
| [`app/qa`](app/qa) | Instrumentation tests for the emulator and the desktop renderer for app screens |
| [`app/everyday`](app/everyday), [`app/engine2`](app/engine2) | Replays, benchmarks and their results |
| [`docs/research`](docs/research) | Design papers and measurements behind each feature |
| [`docs/design`](docs/design) | The design system of the app |
| [`docs/releases`](docs/releases) | Release notes with evidence levels |

Claims about quality in this repository name how they were checked: on a phone, on the emulator, in a desktop replay, compiled only, or theoretical. Measurements are paired against a named baseline on held-out test sets. How the prediction engine was chosen is described in [research and reproduction](docs/RESEARCH.md). Pull request and issue numbers mentioned in the documents refer to the development history, which is not public.

## How Satz is made

Satz is developed with AI coding assistants, mainly Claude by Anthropic. The AI writes most of the code, measurements and documents; the maintainer sets the goals, tests on the phone and decides what ships. Every change goes through review, and every claim about quality names how it was checked (see above).

## Contributing

Bug reports and ideas are welcome as issues. Please never paste text you typed, clipboard contents or personal words into a report. See [CONTRIBUTING.md](CONTRIBUTING.md), and [SECURITY.md](SECURITY.md) for security problems.

## License

Satz is free software under the [GNU General Public License v3.0](LICENSE) (GPL-3.0-only). You may use, study, share and change it; anyone who distributes a changed version must publish its source under the same license.

Bundled third-party components keep their own licenses, listed in [app/assets/SOURCES.txt](app/assets/SOURCES.txt) and shown in the app under About:

- ONNX Runtime (MIT) and its notices
- Lexicon `lex.pack`, adapted from wordfreq (CC BY-SA 4.0)
- Training sentences from Tatoeba (CC BY 2.0 FR and CC0), OpenAssistant OASST1 (Apache-2.0) and Common Voice (CC0)
- Parakeet TDT 0.6B v3 speech model (CC BY 4.0) through sherpa-onnx and the Kotlin standard library (both Apache-2.0)
- Unicode emoji and CLDR annotations (Unicode License)
- Inter and JetBrains Mono fonts (SIL OFL 1.1), Lucide icons (ISC)
