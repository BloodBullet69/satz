# Emulator-Kurzprüfung vor 0.9.1 (09.12.2026)

**Ergebnis:** Kein Blocker. Alle fünf Prüfpunkte bestanden (Stufe E). Ein Hinweis zur Prüfung `swipe` (Befund 1) und eine Beobachtung zur Erkennung (Befund 2), beide nicht neu in 0.9.1.

## Stand und Testbuild
- Commit `6de1b07` (Version 0.9.1, versionCode 64), gebaut mit `app/BUILD.ps1`.
- APK SHA-256 `354ec9eea8d2c9844667b2ef6923cff9507f41fe07f14394575713b155d74463`, Zertifikat `052c9c04…d78f` (K). Berechtigungen: nur VIBRATE und RECORD_AUDIO (K).
- Emulator Android 15 (API 35, google_apis, Systemsprache Deutsch) mit vorinstalliertem Chrome. 0.9.1 per `install -r` über 0.8.12 installiert, ohne Deinstallation. Satz aktiv, Deutsch + Englisch, QWERTY, Wischtippen (Beta) an.
- Wischspuren über die Touch-Schnittstelle des Emulators: gerade Linien durch die Tastenmitten, 8 ms je Punkt.

## Prüfpunkte
| Punkt | Ergebnis | Beleg |
|---|---|---|
| a) Chrome-Adressleiste: „hallo“ wischen | bestanden: Feld `hallo `, Leiste `halo · hall · Hal`; Tipp auf „halo“ ersetzt das Wort (`halo `), danach bietet die Leiste „hallo“ wieder an | `handproben.json`, `a-adressleiste-gewischt.png`, `a-adressleiste-lesart.png` |
| a) Suchfeld einer Webseite (`<input type=search>`) | bestanden: Wischen schreibt ein Wort und zeigt Lesarten (Erkennung siehe Befund 2) | `a-suchfeld-gewischt.png` |
| b) Chrome-Inkognito, Adressleiste | bestanden: nach dem Wischen bleibt das Feld leer, keine Lesarten. Das Feld meldet `IME_FLAG_NO_PERSONALIZED_LEARNING`. Bildschirmfotos sperrt Chrome im Inkognito-Modus, Beleg daher aus dem Bedienbaum | `handproben.json` |
| c) Normales Textfeld (Prüf-App) | bestanden: 6 von 7 Wörtern richtig (hallo, danke, morgen, Haus, Zeit, heute; „wetter“ → „were“) | `handproben.json` |
| d) Gelernte Wörter | bestanden: „danke morgen danke morgen“ in der Adressleiste gewischt, Zähler unverändert (8 Wörter, 7 Wortpaare, 7 gelernte Wörter). Gegenprobe im Textfeld einer Webseite: dieselben Wischer erhöhen die Zähler (11 Wörter, 10 Wortpaare). „halo“ steht nicht in der Liste | `handproben.json` |
| e) VERIFY `swipe` | bestanden im zweiten Lauf (19 von 20 Wörtern, „schön“ → „Schon“; schnelles Tippen 0 Fehler; Passwortfeld wischt nicht). Erster Lauf rot, siehe Befund 1 | `verify-swipe.json` |
| e) VERIFY `practice` | bestanden (9 von 9 Teilprüfungen, inklusive `focus_from_own_slips`) | `verify-practice.json` |

## Befunde
1. **Prüfung `swipe` hängt von der Einstellung „Satzanfang groß“ ab.** Auf diesem Emulator war sie aus (Stand aus früheren Läufen). Der erste Lauf scheiterte daran: erwartet „Das ist sehr gut“, bekommen „das ist sehr gut“. Mit eingeschalteter Einstellung lief die Prüfung grün; danach habe ich die ursprünglichen Einstellungen zurückgespielt. Die Prüfung sollte die Einstellung selbst setzen (`swipe-on`). Kein Fehler der App.
2. **„wetter“ wird als „were“ erkannt**, im normalen Feld und im Suchfeld gleich. Der Weg w‑e‑t‑e‑r über eine gerade Linie ist kaum von w‑e‑r‑e zu trennen. Das betrifft die Erkennung und nicht die Änderung in 0.9.1. Gegen 0.9.0 nicht verglichen.

## Nicht geprüft
- Inline-Vervollständigung in der Adressleiste (Chrome hat auf dem Emulator keine gezeigt), Firefox, Samsung Internet.
- Telefon (G).
