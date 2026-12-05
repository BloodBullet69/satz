# Emulator check of "English only" (PR #209, commit 21d19f9)

Level E. KeyboardLab35 (Android 15, 1080x2400), system language German (de-DE), local build 21d19f9
signed with the release certificate (SHA-256 052c9c04…d78f), APK SHA-256 974ec3f0…378e.

## VERIFY
- `settings`: passed (37 checks, incl. "setup languages step: English only"), result-settings.json
- `typing`: passed (32/32), result-typing.json

## Manual (adb taps on Satz keys in the ink.satz.test Fixture, fresh field per case)
| Case | English only | English and German |
|---|---|---|
| Settings texts | English ("Keys and appearance", "Typing languages: English only") | German again |
| Layout | QWERTY (set by the switch; umlautKeys/aUmlaut off) | stays QWERTY (by design) |
| `Haus ` | Haus (unchanged) | Haus (unchanged) |
| `teh ` | The | The |
| `fur ` (sentence start) | Fur | Fur (not corrected in either mode) |
| `Das ist fur dich ` | Das ist fur dich | Das ist für dich |
| `Danke fur ` | Danke fur | Danke für |
| Strip after `I want to ` | know, be, learn | know, be, learn |

## Observations
- Space bar still reads "EN · DE" with English only (Board.spaceLabel follows the layout only).
- Long-press hints still show ü, ö, ß on u, o, s with English only.
- Key content descriptions follow the app language (English with English only, German otherwise).
- Sentence-initial `fur ` is not corrected to "für" in either mode; mid-sentence it is (both mode only).
