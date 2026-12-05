# Emulator check of "English only" (PR #209, commit 55e551f): layout comes back

Level E. KeyboardLab35 (Android 15, 1080x2400), system language German (de-DE), local build 55e551f
(versionName 0.8.8, versionCode 58) signed with the release certificate (SHA-256 052c9c04…d78f),
APK SHA-256 0e4c848f…0ef2. Permissions unchanged (RECORD_AUDIO, VIBRATE).

## VERIFY
- `settings`: passed (37/37), result-settings.json. No FATAL EXCEPTION / ANR / AndroidRuntime error in logcat.

## Manual (Settings opened directly, keyboard in the ink.satz.test Fixture)
| Step | Keyboard | Prefs |
|---|---|---|
| English and German, QWERTZ, umlaut keys on | qwertzuiopü / asdfghjklöä, space "DE · EN" | layout=QWERTZ, umlautKeys=true |
| English only | qwertyuiop / asdfghjkl, no umlaut row, space "EN" | layout=QWERTY, layoutBefore=QWERTZ, umlautKeys=true |
| Back to English and German | qwertzuiopü / asdfghjklöä, space "DE · EN"; Keys page shows Layout QWERTZ | layout=QWERTZ, layoutBefore removed, umlautKeys=true |

All steps passed. Afterwards the original preferences were restored and the emulator shut down.
