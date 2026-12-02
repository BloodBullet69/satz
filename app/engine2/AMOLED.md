# Satz Keyboard 0.2.1

[Installable APK](../../../Satz-Keyboard-0.2.1.apk) · [Install and enable](../INSTALL.md) · [QWERTZ screenshot](results/amoled-0.2.1/satz-qwertz.png) · [QWERTY screenshot](results/amoled-0.2.1/satz-qwerty.png)

Both layouts use a true-black typing surface. Letters, digits, Shift, Delete, comma, period and emoji controls sit directly on it. The charcoal toolbar, rounded spacebar and action keys provide landmarks. Each letter fills its touch target up to the adjacent key. Shift has a separate caps-lock indicator and an accessible state label. Long-press space to switch layouts. Both languages remain active.

## Learning on the installed build

Satz learns from manually committed words in eligible fields. It waits for three distinct days before offering an automatically learned word. It can use the two preceding manually entered words to disambiguate a recurring expression. A two-word phrase requires at least four distinct days of sufficiently consistent evidence for both links. Entering a word in **Settings → Personal dictionary** makes it eligible immediately. The settings also support reviewing, renaming and forgetting learned words.

The signed update installed over 0.2.0. Before reseeding the fixture, the persistence audit confirmed that previously stored vocabulary and a shortcut reloaded, and that private test inputs were excluded. The four-day fixture recalled 10/10 recurring words. It promoted zero on days one and two. The adaptation fixture verified suppression of conflicting phrases, an eligible learned typo repair, opting out, renaming, and forgetting. Actual key taps inserted a learned phrase, and the same context in a password field produced an empty strip. [Verification records](results/amoled-0.2.1/)

## Prediction and Android verification

All language assets in the two signed APKs matched byte for byte. The 0.2.1 Android replay reproduced the published 520 native and mixed-language case totals and recovered 178/401 damaged prefixes. Its measured p95 on that run was 2.97 ms for a context refresh and 0.064 ms for a cached two-letter lookup. The broad held-out quality and head-to-head Gboard experiments were run on 0.2.0. [Engine comparison](STATUS.md) · [Actual touch trials](LIVE-RESULTS.md)

The appearance fixture captures real Android IME screenshots, samples the upper and lower edges across letter and number keys for exact black, verifies that neighboring key bounds meet and taps inside each side of the Q/W boundary. Both layouts passed. Run the SDK and QA setup in the [reproduction guide](REPRODUCE.md), install the current APK, then run:

~~~powershell
adb -s emulator-5576 shell am instrument -w -e ime satz -e study appearance ink.satz.test/.PanelTest
~~~

The final APK passed all 24 native/editor typing checks and all ten settings checks. The visible IME process measured 137.4 MiB PSS. The 35-character burst committed correctly. A separate 24-sample tap-to-accessible-shortcut probe measured 98 ms median and 152 ms p95, including Android accessibility overhead. [Typing](results/amoled-0.2.1/result-typing.json) · [Timing](results/amoled-0.2.1/result-speed.json) · [Settings](results/amoled-0.2.1/result-settings.json)

Package ink.satz.keyboard, version code 3, Android 9+ on arm64-v8a and x86_64. The delivered APK and the installed emulator APK both hashed to `6342f63cd1927e3b2a2a0a823cd09b018258817135a13425a5734d99c19052cd`. The update uses the same signing certificate as 0.1.0 and requests zero Android permissions. Only the emulator was connected. Physical display appearance, thumb accuracy, battery consumption and sustained performance on the Galaxy S24 Ultra still require handset testing.

