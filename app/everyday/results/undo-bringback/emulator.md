# Undo / Redo after "Bring back deleted text" – emulator check for PR #383

Evidence level **E** (emulator, UI-driven) for the Satz build at `f317ceb1` (contains fix `360be5c`).
Baseline for the paired check: `d07f03f8` (main directly before the fix). Both APKs signed with the release key (certificate SHA-256 `052c9c04…d78f`, verified with apksigner).

Environment: Android 16 emulator (API 36, x86_64, Google APIs), system language English, Satz as active keyboard, installed as an update (`adb install -r`). Text typed with real key taps; selection with Ctrl+A; strip buttons tapped by coordinates read from `uiautomator dump --windows`. Field text read from the accessibility tree; the selection is judged on screenshots. Synthetic text only.

## Result

| Probe | Field | Build | Result |
|---|---|---|---|
| A | plain `EditText` | fix `f317ceb1` | **passed** |
| B | `WebView` `<textarea>` (test app) | fix | **passed** |
| B | Chrome `<textarea>` (`data:` page) | fix | **passed** |
| B | Chrome `<textarea>` | baseline `d07f03f8` | passed too – **the fault does not show in Chrome on this image** |
| Control | `EditText` with a *batch-stale* input connection (see below) | baseline `d07f03f8` | **fails: text stays marked, Undo changes nothing** (the reported fault) |
| Control | same batch-stale editor | fix `f317ceb1` | **passed** |
| VERIFY `typing` | – | fix | passed (35 checks) |
| VERIFY `text-actions` | – | fix | passed (5 checks) |

Not tested: a Jetpack Compose text field (no Compose app on the image and none buildable offline without Gradle). The batch-stale editor below stands in for it; the real Compose field and the phone case remain to be seen by the maintainer (level U).

## Steps and observations

Probe A / B (every field), fixed build:

1. Type `Hallo du da wie geht es`. Expected/observed: text as typed.
2. Ctrl+A, Delete. Expected/observed: field empty, strip shows "Bring back deleted text".
3. Tap "Bring back deleted text". Expected/observed: `Hallo du da wie geht es` back; strip shows Undo / Redo.
4. Tap Undo. Expected: last word gone, nothing only marked. Observed: `Hallo du da wie geht ` (no selection left, see `edittext-fix-3-undo.png`, `chrome-fix-undo.png`).
5. Tap Redo. Expected/observed: `Hallo du da wie geht es` again, no marking, no doubled or lost text.
6. Clear, type `eins zwei drei ` (autocapitalised `Eins zwei drei `), Tools → Undo, Undo, Redo. Observed: `Eins zwei ` → `Eins ` → `Eins zwei `.

Control with a batch-stale editor (test `EditText` whose `InputConnection` answers `getTextBeforeCursor`, `getTextAfterCursor` and `getSelectedText` inside `beginBatchEdit … endBatchEdit` from the text at the start of the batch, as Compose's and Chrome's connections do; source: `EditorStub.java.txt`, mode `stale`):

- Baseline `d07f03f8`: steps 1–3 as above; step 4 Undo leaves `Hallo du da wie geht es` unchanged with the last word **only marked** (`batch-editor-base-undo.png`); Redo likewise nothing; the three-word run (6) never changes the text either. Matches the reported behaviour.
- Fix `f317ceb1`: steps 1–6 behave exactly as in A (`batch-editor-fix-undo.png`, `batch-editor-fix-redo.png`).

## Caveats

- Chrome and the WebView of this image did not show the fault on the baseline, so probes A and B alone do not prove the fix; the paired control with the batch-stale editor does, but it is a model of the editors' behaviour, not the editors themselves.
- Undo steps back one word per tap in these fields; expected values above follow that (the PR's expectation "last word gone / back").
- Screenshots are downscaled to 540×1200; the status bar clock is the emulator's.

Raw checks: `verify-typing.json`, `verify-text-actions.json`.
