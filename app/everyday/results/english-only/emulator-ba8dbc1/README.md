# Emulator check of "English only" (PR #209, commit ba8dbc1)

Level E. KeyboardLab35 (Android 15, 1080x2400), system language German (de-DE), local build ba8dbc1
(versionName 0.8.8, versionCode 58) signed with the release certificate (SHA-256 052c9c04…d78f),
APK SHA-256 8aff2993…2411. Permissions unchanged (RECORD_AUDIO, VIBRATE).

## VERIFY
- `settings`: passed (37/37, incl. "setup languages step: English only"), result-settings.json
- `typing`: passed (32/32), result-typing.json
- No FATAL EXCEPTION / ANR / AndroidRuntime error in logcat during the run.

## Manual (adb, ink.satz.test Fixture, Settings opened directly)
Start: "English and German", QWERTZ, umlaut keys turned on (row ü / ö ä visible, space "DE · EN").

| Point | Result |
|---|---|
| (a) Space bar with English only | passed: "EN" |
| (b) Long-press u / o / s / a | passed: u = + Ú Ù Û; o = Ó Ò Ô ) Œ; s = * Ś Š; a = @ Á À Â Å Æ ~ (no ü, ö, ß, ä) |
| (b) Corner hints on u / o / s / a | passed: +, ), *, @ (no umlauts) |
| (c) Layout | passed: QWERTY, no umlaut row although umlautKeys stays true |
| (c) Keys and appearance | passed: no Layout, umlaut-keys or "hold A for" row |
| (c) Tools in the strip (empty field) | passed: Clipboard, Emoji, Snippets, Cursor, Settings, Private; no layout button (both languages: "Layout wechseln" present) |
| (d) Language switched in Settings, keyboard opened right after | passed: keyboard texts English at once (Tools, Space, Shift, Paste copied text …); Settings texts English |
| Umlaut choice kept | passed: prefs keep umlautKeys=true in English only; back on "English and German" the setting is still on, and the umlaut row shows again as soon as the layout is QWERTZ |
| Afterwards | umlaut keys turned off again, original preferences restored, emulator shut down |

## Observations
- Round trip English only → English and German leaves the layout on QWERTY (by design, comment in
  Settings.languages). Someone who used QWERTZ with umlaut keys therefore sees no umlaut row after
  coming back until they pick QWERTZ again; the umlaut setting itself is kept.
- With English only, an empty field after deleting its text offers "Hallo, Grüße, Hello" in the strip
  (English and German: "Hallo, Grüße, Ok"). The source (start-of-text offers or data learned on this
  emulator by earlier checks) was not traced (level U).
