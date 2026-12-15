# Release-Prüfung 0.11.1

Stufe **E** (Emulator Android 16, API 36.0, pixel_6, Google-APIs-Image). App-Sprache Englisch, QWERTZ, DE · EN.

## APK

| | |
|---|---|
| Datei | `Satz-Keyboard-0.11.1.apk` |
| Größe | 116.203.878 Byte |
| SHA-256 | `5423658e6bd7d6cf73a107bb0e6e052651fe1e3e12d4e91c9c9d85a2bbc6ca40` |
| Commit | `7cf09adc` (main) |
| versionCode / versionName | 73 / 0.11.1 |
| Zertifikat SHA-256 | `052c9c04ee91742aebe025a5df9ea05e6a06d7517099ccf3bda8391ae545d78f` (Release-Zertifikat) |
| Berechtigungen | RECORD_AUDIO, VIBRATE (unverändert) |

Lokal gebaut mit `app/BUILD.ps1`. `scripts/release/verify.py --version 0.11.1` ohne Befund (49 Assets).

## Ablauf

1. App-Daten gesichert, offizielle 0.11.0 (versionCode 72) eingespielt, dann genau diese APK als Update darüber installiert. Hash der installierten `base.apk` auf dem Gerät gleich dem oben.
2. `app/qa/VERIFY.ps1`: **typing 34/34**, **settings 37/37** (JSON hier).
3. Handprüfung, alle bestanden:
   - Rechner per Emoji-Halten, „5+3“, danach ins Textfeld (Google Messages) getippt: Rechner bleibt offen, Rechnung und Chip „= 8“ stehen; Chip fügt „8“ ein (02).
   - Mehrzeiliges Feld mit Senden-Aktion (Test-App, zählt Senden): kurzer Tipp sendet einmal, 5× Enter halten 500–800 ms ergibt 5 Absätze, kein Senden (03).
   - Gegenprobe zum Fix in `onStartInputView` (Editor-Abgleich, Zuhören, Zwischenablage): nach mehreren Feldwechseln zwischen Test-App, Google Messages und einem Chrome-Feld normales Tippen mit Großschreibung am Satzanfang, Vorschläge beim Tippen („heu“ → heute, „mor“ → morgen) und nach dem Leerzeichen („Das passt“ → nicht, mir, gut). In Messages kopierter Text wird nach dem Wechsel in die Test-App als Einfügen-Angebot gezeigt (04).
4. App-Daten aus der Sicherung wiederhergestellt, Test-App entfernt.

Nicht geprüft: Telefon (diesmal nicht gewünscht), deutsche App-Sprache, Querformat, Diktat.
