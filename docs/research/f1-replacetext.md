# F1 Recherche: `InputConnection.replaceText` (API 34) gegen den heutigen Weg

Stand 16.12.2026. Nur Recherche (T/Quelltext gelesen), kein Code, keine Kernpfade.

## Ergebnis

**F1 ruht weiter. Confidence 85 %**, dass `replaceText` in Compose, Chrome/WebView und Samsung-Apps nicht nachweislich zuverlässiger ist als der heutige Weg (`deleteSurroundingText` + `commitText` bzw. Composing, gehärtet durch `EditTrack`). Der Plan-Abbruchpunkt („G2 zeigt keinen Unterschied → nicht einbauen“) bleibt der richtige.

## Belege (alle T, aus Quelltext)

1. **Standardimplementierung ist nur ein Bündel der alten Aufrufe.** `InputConnection.replaceText` (default, seit API 34) macht `beginBatchEdit(); finishComposingText(); setSelection(start, end); commitText(text, newCursorPosition, attr); endBatchEdit(); return true;` und meldet **immer `true`**, auch wenn ein Teilschritt im Editor scheitert ([AOSP android14-release, InputConnection.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-release/core/java/android/view/inputmethod/InputConnection.java), eingeführt mit [d5d530ad63db](https://android.googlesource.com/platform/frameworks/base/+/d5d530ad63db), Bug 241503197). Wo ein Editor es nicht überschreibt, ist es also weder atomarer noch ehrlicher als heute, und es bringt `setSelection` ins Spiel (Auswahländerung, Aufblitzen), das der heutige Weg vermeidet.
2. **Nur `BaseInputConnection` (EditText, TextView) hat eine echte Einzelumsetzung** (`removeComposingSpans`, Bereich begrenzen, ein `replaceTextInternal`, `false` nur bei fehlendem Editable). Genau dort macht der heutige Weg aber schon 0 Fehler (G2-lite, E).
3. **Compose hat keine eigene Umsetzung.** Weder `RecordingInputConnection` (alt) noch `StatelessInputConnection` (aktuelles `BasicTextField`/Material3) überschreiben `replaceText`; beide implementieren `InputConnection` direkt (androidx main, 16.12.2026 gelesen). Compose bekommt also die Standardkette aus Punkt 1 und verarbeitet sie über dieselben `finishComposingText`/`setSelection`/`commitText`, die Satz heute schon (mit anderer Reihenfolge) ruft. Kein erkennbarer Zuverlässigkeitsgewinn, nur eine andere Aufrufmenge.
4. **Chromium/WebView überschreibt es**, aber ohne Rückmeldung: `ThreadedInputConnection.replaceText` postet auf den UI-Thread und gibt **sofort `true`** zurück; `ImeAdapterImpl.replaceText` ruft `finishComposingText` und dann native `replaceText` und gibt `true`, wenn der Adapter gültig ist ([ThreadedInputConnection.java](https://raw.githubusercontent.com/chromium/chromium/main/content/public/android/java/src/org/chromium/content/browser/input/ThreadedInputConnection.java), [ImeAdapterImpl.java](https://raw.githubusercontent.com/chromium/chromium/main/content/public/android/java/src/org/chromium/content/browser/input/ImeAdapterImpl.java)). Das ist nach dem Aufbau atomar im Renderer, aber der Rückgabewert sagt nichts über Erfolg. Ab welcher Chrome-/WebView-Version das gilt, habe ich nicht belegt; ältere WebViews könnten die Standardkette nutzen (U).
5. **Samsung-Apps:** Quelltext ist nicht offen, kein öffentlicher Beleg in beide Richtungen (U). Samsung Internet ist Chromium-basiert (Punkt 4, T).
6. **Bekannte Fehler:** Weder in AOSP-Commit, Chromium-Reviews noch Issue-Tracker-Suche fand ich einen dokumentierten Fehler zu `replaceText` oder einen Beleg, dass es Compose/WebView-Ersetzungsfehler behebt. Das ist Abwesenheit von Belegen, kein Entwarnungsbeweis (Google-Tracker war per Suche nur über Titel erreichbar).

## Folgerung

- Vorteil ist nur dort theoretisch (BaseInputConnection, Chromium), wo der heutige Weg schon fehlerfrei lief; in Compose gibt es keinen Vorteil. Zusätzliche Risiken: `true` ohne Erfolg verdeckt Fehler (der heutige Code kann an Rückgabewerten und `EditTrack` Fehler erkennen), nur API 34+, also zwei Codepfade.
- Wenn F1 trotzdem getestet werden soll: Hypothese „Compose-Fehler beim heutigen Weg“ zuerst messen (offener Teil von G2), dann entscheiden.

## Compose-Testeditor ohne Umbau der App (Machbarkeit)

**Confidence 75 %, nicht ausprobiert.** Ein Compose-Editor braucht Kotlin und AndroidX; das passt nicht in `app/` (reines Java, kein Gradle). Zwei Wege, beide außerhalb der App:

1. **Robolectric-Probe (R, Cloud):** eigenes Modul neben `app/qa/render` (Maven, wie dort; `maven.google.com`/`repo1.maven.org` sind erreichbar) mit `kotlin-maven-plugin` und Compose-Compiler-Plugin, `BasicTextField` in einem `ComposeTestRule`, dann `InputConnection` des Feldes holen und die Aufrufketten von Satz (heutig vs. `replaceText`) direkt darauf laufen lassen. Prüft Compose' Seite ohne echte Tastatur; kein Ersatz für E.
2. **Eigenes Mini-APK (E, PC):** getrenntes Gradle-Projekt unter z. B. `app/qa/compose-probe/` (nicht im App-Build, eigenes Wrapper, eigene Paketkennung), Layout: ein `BasicTextField` (neu), ein Material3-`OutlinedTextField`, zusätzlich Sicht auf Text/Selektion. Läuft im vorhandenen Emulatorpfad (`VERIFY.ps1`-Muster mit `e2e`-Spuren). Nur auf dem PC (Android-SDK).

Empfehlung: Weg 2 nur, falls G2 in Compose überhaupt Abweichungen zeigt; sonst genügt Weg 1 als billige Absicherung, oder die Entscheidung bleibt bei „F1 ruht“.
