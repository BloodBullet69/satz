# Emulatorprüfung PR #379 (Begriffe, Lernpause-Knopf)

Stand: 2026-12-11 · Commit 8277383 · Nachweisstufe **E**

Gerät: AVD KeyboardLab35 (Android 15, Systemsprache Deutsch, 1080×2400). Debug-Build nach `app/BUILD.ps1`, installiert per `adb install -r`, danach `app/qa/VERIFY.ps1`. App-Daten (Einstellungen, gelernte Daten) vorher gesichert und danach zurückgespielt (Prüfsummen gleich).

| Prüfung | Ergebnis | Datei |
|---|---|---|
| VERIFY `settings` (u. a. Seite „Werkzeuge“ per `R.string.toolbar_title`, Umsortieren und Ausblenden) | bestanden, 36/36 | `result-settings.json` |
| VERIFY `typing` | bestanden, 34/34 | `result-typing.json` |
| VERIFY `touch-histogram` (öffnet „Berührungsgenauigkeit“ per `R.string.touch_title`) | bestanden, 7 Stufen, 42 Einzelprüfungen | `result-touch-histogram.json` |
| Datenschutz › Lernpause, 100 % Schrift | bestanden | `privacy-100-*.png` |
| Datenschutz › Lernpause, 200 % Schrift | bestanden | `privacy-200-*.png` |
| Seite „Werkzeuge“: Titel, „Textkürzel“ in der Liste | bestanden (Sichtprüfung) | `toolbar-100.png` |

## Lernpause im Einzelnen

- Der Knopf „Eine Stunde pausieren“ steht als Tonal-Knopf in voller Breite unter dem Erklärtext, nicht mehr daneben.
- Antippen setzt `private=true` und `privateUntil` (jetzt + 1 h). Die Zeile zeigt dann „Läuft bis HH:MM“ und den Knopf „Pause beenden“.
- „Pause beenden“ entfernt `privateUntil` und setzt `private=false`. Die Zeile springt zurück auf Erklärtext und „Eine Stunde pausieren“.
- Bei 200 % Schrift dasselbe Verhalten. Text und Knopf sind vollständig lesbar, nichts abgeschnitten.
- Startseite zeigt „Persönliche Intelligenz“.

## Befunde (klein, kein Blocker)

1. **Design:** Zwischen Erklärtext und Knopf gibt es keinen Abstand. Die Knopffläche schließt direkt an die letzte Textzeile an (bei 100 % unter „Läuft bis …“, bei 200 % unter „Tastatur.“). Ein kleiner oberer Abstand (z. B. 8 dp) würde ruhiger wirken.
2. **Text außerhalb des PR:** Das Blatt „Neu in Satz“ (Version 0.10.3) schreibt weiterhin „Tippe in der Toolbar auf Rückgängig“. Nach der Umbenennung der Seite in „Werkzeuge“ passt das nicht mehr ganz. Ältere Versionshinweise müssen nicht umgeschrieben werden, das ist eine Abwägung.

## Nicht geprüft

- Englische Oberfläche (die AVD läuft auf Deutsch).
- Ablauf der Stunde von selbst (nur Start und manuelles Beenden geprüft).
- Langer Druck auf „Privat“ in der Tastatur.
