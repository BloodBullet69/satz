# G2-lite · Satz-Tippspuren durch die echte Tastatur (Emulator)

Prüfung: `app/qa/VERIFY.ps1 -Checks e2e` (`app/qa/E2EChecks.java`), Spuren aus [`zwilling_e2e.py`](../../zwilling_e2e.py) (Set zw-dev, Tippertyp normal, je Sprache 20 Sätze ohne Umlaute/ß, 576 Wörter). Messfundament, Phase 0.

## Lauf vom 16.12.2026 (E)

Emulator Android 16 Telefon (Host-GPU), App aus 77519c64 (app/src gleich main 0.11.3), Testcode 6f4bf5d7, Zertifikat geprüft. Großschreibung und Lernen während der Prüfung aus, danach wiederhergestellt. Alle zehn Läufe gültig (keine fehlgeschlagene Injektion, kein Tipp ohne Wirkung). Ergebnis: [`result-e2e.json`](result-e2e.json).

| Editor | Wörter de / en | richtig | wie Desktop (vergleichbar) | falsch ersetzt (sauber getippt) | repariert | fehlgeformte Sätze | p95 Buchstabe / Leertaste |
|---|---|---|---|---|---|---|---|
| EditText | 216 / 360 | 190 / 334 | 141/141 · 167/167 | 1 / 0 | 54 / 79 | 0 / 0 | 76–77 / 108–110 ms |
| EditText, 35 ms Takt | 216 / 360 | 190 / 334 | 141/141 · 167/167 | 1 / 0 | 54 / 79 | 0 / 0 | nicht gemessen |
| verzögert (40 ms) | 216 / 360 | 190 / 334 | 141/141 · 167/167 | 1 / 0 | 54 / 79 | 0 / 0 | 109–110 / 109–122 ms |
| WebView | 216 / 360 | 190 / 334 | 141/141 · 167/167 | 1 / 0 | 54 / 79 | 0 / 0 | 75–79 / 89–91 ms |
| TYPE_NULL (nur Tasten) | 216 / 360 | 138 / 255 | 36/52 · 74/88 | 0 / 0 | 1 / 0 | 0 / 0 | 74–76 / 72–76 ms |

- **Kein Textverlust, keine doppelte Einfügung:** In allen Editoren stimmt die Satzform (0 fehlgeformte Sätze), auch beim schnellen Takt und im verzögerten Editor.
- **Echte Tastatur = Desktop-Replay:** In EditText, verzögertem Editor und WebView entscheidet die Tastatur jedes vergleichbare Wort wie `SpaceCorrection` auf dem Desktop. Die übrigen Wörter folgen auf ein im Feld anders stehendes Wort (anderer Kontext) und werden nicht verglichen. Der Desktop-Replay ist damit für diese Editoren ein gültiger Stellvertreter.
- **TYPE_NULL:** Felder, die nur Tastenereignisse annehmen (Terminals), korrigiert Satz absichtlich nicht (`raw` in `SatzIME`). Die Abweichung vom Desktop ist dort erwartet (T, Code gelesen), kein Fehler.
- **Zeiten:** Messung vom Tipp bis zur sichtbaren Änderung im Feld auf dem Emulator, nicht auf dem Telefon. Nur zum Vergleich von Ständen.

Grenzen: 40 Sätze sind wenig, die Zahlen sind ein Funktionsnachweis und keine Qualitätsmessung. Kein Compose-Editor (die Test-APK hat kein AndroidX). Sätze mit Umlauten fehlen, weil die Prüfung keine Tasten hält.

## Wiederholen (lokal)

Unter Windows braucht `zwilling_e2e.py` für das Kontextmodell eine Desktop-ONNX-Runtime (Issue #556). `VERIFY.ps1 -Serial <emulator> -Checks e2e -ResultsDirectory app/everyday/results/e2e`, vorher die App des Stands mit `BUILD.ps1 -Install` installieren. Dauer rund 20–40 Minuten.
