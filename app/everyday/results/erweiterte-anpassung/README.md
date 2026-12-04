# Emulatorprüfung PR #186 – Erweiterte Anpassung

Stand: b8a6430, Build mit dem Release-Schlüssel (Fingerprint 052c9c04…d78f geprüft), Emulator API 35, App-Sprache Englisch.

## Automatisch (E)
- `VERIFY.ps1 -Checks settings` – 30/30 bestanden, darunter `advanced: sign for q`, `advanced: swap on ?123`, `advanced: calculator pad`, `advanced: reset all` (`result-settings.json`)
- `VERIFY.ps1 -Checks typing` – 28/28 bestanden (`result-typing.json`)

## Von Hand per adb (E)
1. Advanced keys: o → 2, q → 1 gewählt; Änderungsliste zeigt beide (`seite-mit-aenderungen.png`).
2. Tastatur in einem Textfeld: Tastenecken zeigen 1 auf Q und 2 auf O (`tastatur-buchstaben.png`).
3. O halten: Popup `Ö Ó Ò Ô 2 Œ`, 2 ist vorausgewählt unter dem Finger (`tastatur-o-halten.png`); Loslassen fügt 2 ein. Q halten fügt 1 ein. Feldinhalt: `21`.
4. ?123: @ und # getauscht; die Tastatur zeigt `#` an erster, `@` an zweiter Stelle (`tastatur-123-getauscht.png`). Tippen beider Tasten ergibt `#@` – jeweils das angezeigte Zeichen. Feldinhalt: `21#@`.
5. „Reset all“ mit Bestätigung: „Nothing changed yet“, q zeigt wieder %, o wieder ö (`seite-nach-zuruecksetzen.png`).

Nicht geprüft: Rechner-Ziffernblock auf der Tastatur selbst (nur der Einstellungsschritt im Test), deutsche Oberfläche, echtes Gerät.
