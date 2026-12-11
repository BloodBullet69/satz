# Install Satz Keyboard

The signed [Satz-Keyboard-0.11.1.apk](https://github.com/BloodBullet69/satz/releases/download/satz-0.11.1/Satz-Keyboard-0.11.1.apk) supports Android 9 and newer on arm64-v8a and x86_64. Both prediction languages and the emoji catalog are inside the APK. The offline speech model for dictation is a separate download of about 478 MB: in Satz, open **Dictation**, tap **Open download**, then **Choose file**. Satz checks the file, copies the model into its private storage and deletes the download where the storage location allows it. The import needs about 740 MB of free storage in addition to the download. Satz itself has no internet permission. Microphone access is optional and can be requested during setup or on first use of dictation. Install over your existing Satz installation to keep its encrypted personal data.

1. Copy the APK to your phone over USB and open it in your file manager. If Android asks, allow that file manager to install this APK. Alternatively, with USB debugging authorized for your computer, run the command below.
2. Open **Satz Keyboard** from the app launcher. The first-run setup opens in German or English and also asks which languages you type: English and German, or English only (QWERTY, app and keyboard in English). You can change this later under **Keys and appearance**. Tap **Enable Satz Keyboard**, turn on **Satz Keyboard** in Android's list and return to the app.
3. Tap **Choose Satz Keyboard** and select **Satz Keyboard**. Allow microphone access or choose **Continue with typing only**. Setup skips completed Android steps. Reopen it later under **About & licenses → Set up Satz**.
4. German QWERTZ is the default (with *English only*, QWERTY). Hold Space and slide horizontally to move the cursor. Choose QWERTZ or QWERTY in Settings or from the Layout tool. Both languages stay active unless you chose English only. Tap a suggestion to accept it. Space automatically fixes a confident full-word misspelling in ordinary text, using where your taps landed. Press Backspace immediately to restore your spelling. Satz then leaves that correction alone for a week, and keeps your spelling for good after the second time. To keep every word as typed, turn off **Correct mistaps on space** in Satz settings.
5. The four-square button opens the toolbar when suggestions are showing. Since 0.9.0, clipboard history is on by default: Satz keeps new plain-text copies in its encrypted local store while the keyboard is active. If you had turned it off in an earlier version, it stays off. Turn it off or delete saved clips from the Clipboard panel. Holding the clipboard button to paste the latest copy works with the history on or off. Open the Satz launcher for height, accent, haptics, toolbar, learning, dictionary and shortcut controls.

The gray corner character is inserted when you hold and release a key. Hold A for @, slide to ä or Ä, and hold O or U for their umlauts. QWERTZ starts with ten letters across its top row. In Settings, enable **Dedicated Ä, Ö, Ü keys on QWERTZ** to put them on regular keys, or change **Hold A for** to make its umlaut the first choice. Slide below a held key to cancel. In Emoji, tap a category, scroll the grid, or hold a hand or person for skin tones. Search accepts German and English. Configure current-editor suggestions, long-press delay, hints and bottom spacing in the Satz launcher. Review, rename or forget vocabulary and its context associations under **Learned words**.

~~~powershell
adb devices
adb -s PHONE_SERIAL install -r Satz-Keyboard-0.11.1.apk
~~~

To switch back, open Satz and tap **Switch keyboard**, or use Android's input-method picker. Updating with the same signing key retains your settings and vocabulary. Uninstalling or clearing app storage erases the encrypted personal store.

## Development and reproduction

From the repository in PowerShell, with the prepared Windows SDK cache and JDK 17:

~~~powershell
& .\app\BUILD.ps1
& .\scripts\start-emulator.ps1
& .\app\BUILD.ps1 -Install -Serial emulator-5576
& .\app\qa\VERIFY.ps1
~~~

The build uses Android 35, build-tools 35.0.0, the pinned Android ONNX Runtime AAR and the assets in Git. For a fresh cache, follow the root README and run scripts/setup.ps1 -Android. The default cache is the workspace work directory, two levels above the repository. Set KEYBOARD_CACHE to override it. A self-built APK is signed with your own key, which the build keeps under work/phase3/build/key outside Git; keep a backup of it, because updates must be signed with the same key.

Run the QA suite on the dedicated KeyboardLab35 emulator. It installs a separate QA package, seeds synthetic words, changes settings temporarily and captures a public writing sample. The QA package and replay text are excluded from the delivered APK. Numerical results are written under app/qa. If instrumentation is interrupted, restart the dedicated AVD and rerun the suite. Built-in Android settings require manual interaction on the physical phone.

For the current word and neural packs follow the [0.2.0 reproduction notes](engine2/REPRODUCE.md). The commands below regenerate historical 0.1.0 assets and belong in a separate checkout of the `satz-0.1.0` tag.

~~~powershell
$cache = (Resolve-Path ..\..\work).Path
& "$cache/phase2/venv/Scripts/python" app/tools/pack.py
& "$cache/phase2/venv/Scripts/python" app/tools/emoji.py "$cache/phase3"
& "$cache/phase2/venv/Scripts/python" app/qa/language_trial.py
~~~

The language pack uses the frozen input files in app/data. The original, smaller app pack is preserved at Git checkpoint fd3d21c. Emoji source downloads are hash-checked. App-specific assets and attribution are documented in app/assets/SOURCES.txt and exposed through **About & licenses**.

Tap inside an earlier word to show replacement suggestions. Choosing one keeps the surrounding spaces and punctuation. Hold Space and slide to move the cursor, with soft ticks when haptics are enabled and supported.
