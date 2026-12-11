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
<img src="docs/screenshots/touch-accuracy.png" width="200" alt="Touch accuracy page with personal key centres">
<img src="docs/screenshots/intelligence.png" width="200" alt="Intelligence page with the typing portrait and memory card">
<img src="docs/screenshots/learned-words.png" width="200" alt="Learned words list grouped by learning state">
</p>

<sub>Keyboard and app screens drawn by the app's own code on the desktop, app screens with synthetic sample data. The screenshots show the app in German or English and the keyboard with the German QWERTZ layout; with *English only* the app is in English and the keyboard uses QWERTY.</sub>

## What it does

| | |
| --- | --- |
| **Bilingual prediction** | One model for German and English together, including mixed sentences. Suggestions weigh the sentence so far, the word frequency and where your fingers actually landed. QWERTZ and QWERTY layouts. During setup, or later under Keys and appearance, you can choose *English only*: Satz then suggests and corrects only English words, uses QWERTY and shows the app and the keyboard in English. |
| **Correction on Space** | A touch decoder reads every tap against the nearby keys. Space replaces a word when a calibrated check is confident, or, for letters that are no word of the dictionary, when they are clearly not what you meant (so heavy slips with several wrong keys get repaired too). It also reads two letters typed in the wrong order, even with a slip next to them, and adds a missing umlaut when the context clearly asks for it (fur → für). Words you capitalize with Shift (nouns, names) are corrected too, under a stricter check. A German compound the dictionary does not know as a whole is read from its parts, so a slip in a word like Kundentermin is repaired as well, while a correctly typed new compound stays. Backspace right after restores what you typed. A correction you take back twice is never applied again. Punctuation typed after a space moves next to the word ("gut ." becomes "gut. "). |
| **Swipe typing (beta)** | Off by default (*Keys and appearance › Swipe typing*). Glide a finger over the letters and Satz writes the word, in German and English, entirely on the device. The strip then shows the other readings; a tap replaces the word and Backspace takes the whole word back. A fading trail in the accent colour follows the finger and can be switched off. |
| **Personal learning** | Satz learns the words you use, the words you tend to put after each other and how you start sentences, your own spellings, recurring corrections and where you hit each key, and ranks suggestions accordingly. Every learned word, correction and entry can be reviewed and forgotten in the app. |
| **Remembered entries and forms** | Names, e-mail and web addresses you type yourself again and again are offered in matching fields. Optionally Satz acts as Android's autofill service for your own details entered in the app. |
| **Dictation** | Speak German or English. Recognition runs offline with NVIDIA Parakeet, and the keys stay visible while you record. The speech model is a one-time separate download that Satz checks when you import it. |
| **Designs** | 20 keyboard designs, plain, colourful, gradient and with character, each meeting WCAG 2.2 contrast thresholds. A design browser shows them as real small keyboards, with a field to try them out live: swipe across the large preview to change the design, swipe its strip to change the strip's look. The strip above the keys stands on the design's own keyboard colour with a fine line by default; Classic (the grey band), Capsule and Plain can be chosen and mixed. A design pair can follow the system's dark mode. A design only changes how the keys look, never their size or touch areas. |
| **Character** | Off by default. *Lively* adds meaningful haptics and a small spark when Space corrects a word; *Playful* adds quiet pixel effects over the keys and milestones such as your longest run without deleting. Each effect has its own switch, and nothing about your text is stored, only two numbers for the milestones. |
| **Everyday tools** | Clipboard history (on by default, a switch turned off before stays off; with a star to keep an entry and a delete button, and a deleted clip stays deleted), quick paste (stores nothing; hold the clipboard tool, or tap the text you just copied in the strip, also a long block copied with an app's copy button; in password fields a password copied in the last 45 seconds is offered as dots and never stored), a toolbar you sort right on the keyboard (in an empty field, tap the button on the left, then turn tools on or off and drag them into place), undo and redo (kept in memory only, for the last few fields), date, calculation result, unit conversion and emoji offered in the strip on tap, case, quote and bracket actions for selected text, a one-hour learning pause, emoji search, text shortcuts, cursor keys and cursor sliding on the space bar, second characters on letter keys, the order of the symbol layers and a calculator-style number pad, adjustable key height (portrait and landscape), long-press delay, vibration strength and bottom spacing, a personal dictionary and a short daily typing practice that aims at your own frequent slips and least accurate keys and also calibrates touch. |

<p>
<img src="docs/screenshots/designs.png" width="840" alt="Eight of the 20 keyboard designs: Satz Light, Aurora, Typewriter, Candy, Midnight, Sorbet, Pixel and High Contrast">
</p>

<sub>Eight of the 20 designs. Every design keeps the same keys, sizes and touch areas.</sub>

## Privacy

- **No network.** The app declares no internet permission. Even the optional speech model is downloaded by your browser, not by Satz. The only permission it asks you for is the microphone, and only when you use dictation; vibration for key feedback is granted at install.
- **Encrypted on the device.** Learned words, corrections, touch statistics and remembered entries are stored with AES-GCM under a key in the Android Keystore, outside Android's backup.
- **No raw text.** Satz keeps counts and summaries, not what you typed. Typed text, key sequences, clipboard contents and dictation transcripts are never logged.
- **Protected fields stay protected.** Password fields, incognito fields and private mode are never learned from and show no personal suggestions.
- **You stay in control.** Each kind of learning has its own switch, and everything can be deleted per item or at once.

What exactly is stored, and for how long, is listed in [docs/PRIVACY.md](docs/PRIVACY.md); the design papers in [docs/research](docs/research) explain each feature.

## Install

Satz runs on Android 9 (API 28) and newer. Download the APK from the [latest release](https://github.com/BloodBullet69/satz/releases/latest), check the SHA-256 given in the release notes, install it and enable Satz as described in the [installation guide](app/INSTALL.md). Updates install over the previous version and keep everything Satz has learned.

**Updates with Obtainium.** Satz is not in an app store yet. If you use [Obtainium](https://github.com/ImranR98/Obtainium), add `https://github.com/BloodBullet69/satz` as an app source and it follows the releases page. The APKs are signed with one fixed key, so updates install over the previous version. Compare the SHA-256 and the signing certificate fingerprint in the release notes before the first install.

## Known limitations

Satz is young and checked mostly on emulators and in desktop replays; the release notes mark every claim with how it was checked (phone, emulator, replay, compiled, theoretical, unchecked) and list what is not checked yet. Things you may notice:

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

Satz is built with AI coding assistants, mainly Claude by Anthropic, which write most of the code, measurements and documents. The maintainer sets the goals, tests releases on a phone and decides what ships; every change gets an independent review before it is merged.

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

Test data in this repository that is not part of the app keeps its source's license, for example the Wikinews sentences of the [Gboard comparison set](docs/research/gboard-vergleich/README.md) (CC BY 2.5). Gboard is a trademark of Google LLC; Satz is not affiliated with Google, and the comparisons use it only as a reference.

## Support

If Satz is useful to you, you can leave a voluntary donation on [Ko-fi](https://ko-fi.com/satzkeyboard).
