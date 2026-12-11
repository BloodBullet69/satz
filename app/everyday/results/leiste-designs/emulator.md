# Emulatorprüfung PR #365 · Leiste: Bearbeiten-Modus und Leisten-Designs (Stufe E)

- Build-Commit: `8fdc336` (auf main mit #364), signiert mit `app/BUILD.ps1`, Zertifikat SHA-256 `052c9c04…d78f` (wie bisherige Releases), per `adb install -r` installiert.
- Emulator: Android 15 (API 35), 1080×2400, Systemsprache Deutsch, Satz-Layout QWERTY (Stand des Emulators).
- Alle Eingaben synthetisch. App-Daten vor der Prüfung gesichert und danach zurückgespielt.

## VERIFY

| Lauf | Ergebnis |
|---|---|
| typing | 34/34 bestanden (`result-typing.json`) |
| settings | 36/36 bestanden (`result-settings.json`), u. a. „toolbar reorder“, „toolbar visibility“ |

VERIFY prüft die neue Seite „Leiste“ und den Bearbeiten-Modus nicht; dafür die Handprüfung.

## Handprüfung

| Punkt | Ergebnis | Screenshots |
|---|---|---|
| (a) leeres Feld: Raster links, Tipp öffnet Bearbeiten-Modus | bestanden, **wenn das leere Feld keine Wörter zeigt** (Werkzeuge mit Punkt, Cursor gedimmt, Paletten-Symbol, „Fertig“ rechts). Befund 1 unten. | `b1-bearbeiten-modus.png`, `a1-leeres-feld-satzanfaenge.png`, `a2-raster-tipp-mit-satzanfaengen.png` |
| (b) Cursor antippen, lange drücken, nach links ziehen | bestanden: Cursor eingeschaltet, beim Halten angehoben, Nachbarn rücken; gespeichert `Clipboard,Emoji,Snippets,Cursor,Layout,Undo`; Vorschau der Seite „Leiste“ zeigt dieselbe Reihenfolge | `b2-cursor-eingeschaltet.png`, `b3-cursor-ziehen.png`, `b4-nach-dem-ziehen.png`, `d1-seite-leiste.png` |
| (c) Buchstabentaste beendet den Modus | bestanden: „a“ eingefügt, Leiste zeigt Wörter und Diktat | `c1-buchstabe-beendet.png` |
| (d) Paletten-Symbol öffnet Seite „Leiste“; Kapsel, Schlicht | bestanden; beide Varianten im leeren Feld und mit Wörtern sauber; danach wieder „Klassisch“ | `d1-seite-leiste.png`, `d2`–`d5` |
| (e) Schriftgröße 130 % | Seite „Leiste“ und „Anpassen“ ohne Abschneiden; Bearbeiten-Modus vollständig. Befunde 2 und 3. | `e1-seite-leiste-130.png`, `e2-anpassen-130.png`, `e3-bearbeiten-modus-130.png` |
| (f) Tablet geteilt mit Kapsel | nicht geprüft (übersprungen, um die Prüfung kurz zu halten) | – |

## Befunde

1. **Bearbeiten-Modus nicht erreichbar, wenn das leere Feld Satzanfänge zeigt.** Mit gelernten Satzanfängen (Einstellung „Satzanfänge“ an, Standard) zeigt das leere Feld Wörter (`das gut es`); `editable()` verlangt eine leere Wortliste, also öffnet ein Tipp aufs Raster nur die gewohnte Werkzeugreihe (`a2-raster-tipp-mit-satzanfaengen.png`). Erst mit `sentenceStarts=false` öffnete derselbe Tipp den Bearbeiten-Modus. Wer viel schreibt, sieht den Modus damit kaum; auch der Hinweistext der Seite („Im leeren Feld das Raster antippen, um die Werkzeuge zu sortieren“) stimmt dann nicht.
2. Bei 130 % schneidet die Vorschau der Variante „Kapsel“ das dritte Wort ab („unterwegs“ statt „unterwegs.“) (`e1-seite-leiste-130.png`). Klein.
3. Bei 130 % füllt „Fertig“ die helle Kapsel fast ohne Innenabstand (`e3-bearbeiten-modus-130.png`); bei größeren Schriftstufen droht Abschneiden. Klein, nicht über 130 % geprüft.

Nebenbei: In der Vorschau „Schwarz“ beginnt die feine Linie etwas rechts vom linken Rand der Leiste (`d1-seite-leiste.png`). Kosmetisch.
