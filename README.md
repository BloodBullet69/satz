<p>
<img src="docs/screenshots/banner.jpg" alt="Satz, the offline keyboard for German and English: app screens in front of a wall of keyboard designs, with offline dictation">
</p>

# Satz Keyboard

**An offline keyboard for Android that writes German and English at the same time.**

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE) [![Latest release](https://img.shields.io/github/v/release/BloodBullet69/satz?label=release)](https://github.com/BloodBullet69/satz/releases/latest) ![Android 9+](https://img.shields.io/badge/Android-9%2B-3ddc84) ![No network permission](https://img.shields.io/badge/network%20permission-none-black)

Satz predicts, corrects and learns on the device. It has no network permission, sends nothing anywhere and keeps what it learns encrypted on the phone. Type German and English on one layout without switching languages, choose English only if you never write German, or dictate into the current text field with offline speech recognition.

**[Download](https://github.com/BloodBullet69/satz/releases/latest)** · [Install](app/INSTALL.md) · [Changelog](CHANGELOG.md) · [Roadmap](https://github.com/users/BloodBullet69/projects/1) · [Privacy](docs/PRIVACY.md) · [Build](docs/DEVELOPMENT.md) · [Benchmarks](app/everyday/FINDINGS.md)

<p>
<img src="docs/screenshots/keyboard.png" width="420" alt="Satz keyboard in its default design Satz Black, with suggestions, number row and German QWERTZ layout">
</p>

<p>
<img src="docs/screenshots/start.png" width="200" alt="Start page of the Satz app">
<img src="docs/screenshots/touch-accuracy.png" width="200" alt="Touch accuracy page with personal key centers">
<img src="docs/screenshots/intelligence.png" width="200" alt="Intelligence page with the typing portrait and memory card">
<img src="docs/screenshots/learned-words.png" width="200" alt="Learned words list grouped by learning state">
</p>

<sub>Keyboard and app screens drawn by the app's own code on the desktop, app screens with synthetic sample data. The screenshots show the app in German or English and the keyboard with the German QWERTZ layout; with *English only* the app is in English and the keyboard uses QWERTY.</sub>

## What it does

| | |
| --- | --- |
| **Bilingual prediction** | One model for German and English together, including mixed sentences, on QWERTZ or QWERTY. Suggestions weigh the sentence so far, word frequency and where your fingers actually landed; after a full stop the strip offers likely sentence starts in the language you were writing. If you never write German, choose *English only* during setup or under Keys and appearance. |
| **Careful correction** | Space replaces a word only when Satz is confident: heavy slips, swapped letters, missing umlauts (fur → für) and German compounds are repaired, correctly typed new words stay. Backspace right after restores what you typed, and a correction you take back twice is never applied again. After each sentence, the sentence check looks at the whole sentence once more and offers a better version in the strip; it changes nothing until you tap it. |
| **Swipe typing (beta)** | Off by default. Glide over the letters and Satz writes the word, in German and English; the strip offers the other readings. |
| **Personal learning** | Satz learns your words, word pairs, spellings, recurring corrections and where you hit each key, and offers names, e-mail and web addresses in matching fields. With its optional autofill service it fills forms from the details you entered under *My details*. Everything can be reviewed and forgotten in the app. |
| **Dictation** | Speak German or English. Recognition runs offline with NVIDIA Parakeet; the speech model is a one-time separate download. |
| **Designs** | 25 ready-made keyboard designs that meet WCAG 2.2 contrast, from black and light to colorful, retro and high contrast, in a live design browser; several come with a choice of accent colors. The strip and the swipe trail have their own styles. |
| **Your own design** | Mix the building blocks of any design: background, key colors, key form, type and accent. Satz keeps every key readable. Save up to 12 mixes under your own names. |
| **Character** | Optional haptics, small effects and milestones for people who like a keyboard with some personality. Off by default. |
| **Everyday tools** | Clipboard history and quick paste, a toolbar you sort on the keyboard, undo and redo, a calculator behind the emoji key, date and unit results in the strip, text shortcuts you can create right on the keyboard, emoji search, cursor sliding on the space bar, a slash key in web address fields, case and bracket actions for selected text, adjustable key height and feel, and a short daily typing practice. |
| **Tablets and foldables** | On large screens the keyboard keeps a comfortable width and key height, and on a tablet in landscape (at least 900 dp wide) you can split it into two halves for your thumbs. |

<p>
<img src="docs/screenshots/designs.png" width="840" alt="Eight of the 25 keyboard designs: Satz Light, Porcelain, Aurora, Home Computer, Onyx, Dune, Blueprint and High Contrast">
</p>

<p>
<img src="docs/screenshots/own-design.png" width="280" alt="The page Your own design: a keyboard preview with the background of Dune and the keys of Home Computer, and rows to choose background, key colors, key form and type">
</p>

<sub>Eight of the 25 designs, and a design of your own mixed from Dune and Home Computer. Every design keeps the same keys, sizes and touch areas.</sub>

## Privacy

- **No network.** The app declares no internet permission. Even the optional speech model is downloaded by your browser, not by Satz. The only permission it asks you for is the microphone, and only when you use dictation; vibration for key feedback is granted at install.
- **Encrypted on the device.** Learned words, corrections, touch statistics and remembered entries are stored with AES-GCM under a key in the Android Keystore, outside Android's backup.
- **No keystroke log.** For learning, Satz keeps counts and summaries, not what you typed, and never logs typed text, key sequences, clipboard contents or dictation transcripts. Only two features keep whole text, encrypted on the device: remembered entries of e-mail, name, address and web fields, and the clipboard history (on by default, clips expire after 24 hours unless pinned). Both can be turned off and deleted.
- **Protected fields stay protected.** Password fields, incognito fields and private input are never learned from and show no personal suggestions. Hold Private in the strip for a one-hour learning pause.
- **You stay in control.** Each kind of learning has its own switch, and everything can be deleted per item or at once.

What exactly is stored, and for how long, is listed in [docs/PRIVACY.md](docs/PRIVACY.md); the design papers in [docs/research](docs/research) explain each feature.

## Install

Satz runs on Android 9 (API 28) and newer. Download the APK from the [latest release](https://github.com/BloodBullet69/satz/releases/latest), check the SHA-256 given in the release notes, install it and enable Satz as described in the [installation guide](app/INSTALL.md). Updates install over the previous version and keep everything Satz has learned.

**Updates with Obtainium.** Satz is not in an app store yet. If you use [Obtainium](https://github.com/ImranR98/Obtainium), add `https://github.com/BloodBullet69/satz` as an app source and it follows the releases page. The APKs are signed with one fixed key, so updates install over the previous version. Compare the SHA-256 and the signing certificate fingerprint in the release notes before the first install.

## Known limitations

Satz is young and checked mostly on emulators and in desktop replays, with everyday use on a phone; the release notes list what is new and its known limitations. Things you may notice:

- **Correction is cautious on purpose.** A wrong automatic replacement costs more than a missed one, so Satz leaves unsure words alone. A typo directly before a full stop, comma or question mark is corrected, but only when Satz is as sure as at Space.
- **English only is a trade-off.** It repairs German slips hardly at all and replaces slightly more correctly typed English words than the bilingual mode. Words and sentence starts learned earlier in German can still be suggested.
- **Apps differ.** Some apps handle text changes from a keyboard in their own way, for example when you edit a sent message in a chat app. Please report such cases with a made-up example.
- **Dictation** needs a one-time speech model download that you import yourself.
- **Swipe typing is a beta.** It is off by default. A word that is missing from the word list, such as a rare name or a long German compound, cannot be swiped yet, and resting the finger on the first key opens the accent picker instead of starting a swipe.
- **No cloud sync, no network.** Both are left out by design.
- **Sideloaded APK.** Android will not update Satz by itself; use the releases page or Obtainium.

Found something else? [Open an issue](https://github.com/BloodBullet69/satz/issues/new/choose) without real text you typed.

## Build from source

The app is plain Java with programmatic views: no Gradle, no AndroidX and no Kotlin. It builds with JDK 17, Android platform 35 and build-tools 35.0.0. See [building from a clean clone](docs/DEVELOPMENT.md) for the steps, and [the emulator suite](app/everyday/REPRODUCE.md) for the instrumentation checks.

| Path | Contents |
| --- | --- |
| [`app/src/ink/satz`](app/src/ink/satz) | The keyboard (`SatzIME`, `Board`), prediction (`Predictor`), correction (`SpaceCorrection`, `FuzzyRepair`), encrypted storage (`Vault`), dictation and the settings app |
| [`app/qa`](app/qa) | Instrumentation tests for the emulator and the desktop renderer for app screens |
| [`app/everyday`](app/everyday), [`app/engine2`](app/engine2) | Replays, benchmarks and their results |
| [`docs/research`](docs/research) | Design papers and measurements behind each feature |
| [`docs/design`](docs/design) | The design system of the app |
| [`docs/releases`](docs/releases) | Release notes |
| [`scripts`](scripts), [`assets.lock.json`](assets.lock.json) | Setup, asset download with pinned checksums, and build helpers |
| [`PHASE-2.md`](PHASE-2.md), [`src`](src), [`android`](android), [`results`](results) | The earlier research phase that selected the prediction engine: Python prototypes, the first Android harness and their measurements |

Claims about quality in this repository name how they were checked: on a phone, on the emulator, in a desktop replay, compiled only, or theoretical. Measurements are paired against a named baseline on held-out test sets. How the prediction engine was chosen is described in [research and reproduction](docs/RESEARCH.md).

**Language of the documents.** This README, the changelog, the install guide and the code are in English. Many design papers, release notes and the design system are written in German, because Satz was developed for German and English typing. Numbers like #63 in them refer to the earlier development history.

## How Satz is made

Satz is built with AI coding assistants, mainly Claude by Anthropic, which write most of the code, measurements and documents. The maintainer sets the goals, tests releases on a phone and decides what ships; changes are reviewed before they are merged.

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

Test data in this repository that is not part of the app keeps its source's license, for example Wikinews test sentences (CC BY 2.5); the notes next to each data set name its source.

## Support

If Satz is useful to you, you can leave a voluntary donation on [Ko-fi](https://ko-fi.com/satzkeyboard).
