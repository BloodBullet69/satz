# Release-Prüfung 0.11.2 (Kandidat 2)

Stufe **E** (Emulator Android 16, API 36.0, Google-APIs-Image). App-Sprache Englisch, QWERTZ, DE · EN.
Zweiter Kandidat nach #509 und #512 (Satzanfänge in der Leiste). Der erste Kandidat (`bf192537`) ist in `qa-0.11.2/` geprüft.

## APK

| | |
|---|---|
| Datei | `Satz-Keyboard-0.11.2.apk` |
| Größe | 116.203.941 Byte |
| SHA-256 | `1d6e2e8abd1900c02a67d05e4c320386a838abbcdac918179a985e692b0088d4` |
| Commit | `10483fdc` (main) |
| versionCode / versionName | 74 / 0.11.2 |
| Zertifikat SHA-256 | `052c9c04ee91742aebe025a5df9ea05e6a06d7517099ccf3bda8391ae545d78f` (Release-Zertifikat) |
| Berechtigungen | RECORD_AUDIO, VIBRATE (keine INTERNET, unverändert) |

Lokal gebaut mit `app/BUILD.ps1`. `scripts/release/verify.py --version 0.11.2` ohne Befund (50 Assets). `assets/starts.txt` liegt in der APK (1.790 Byte).

## Ablauf

1. Offizielle 0.11.1 (versionCode 73, SHA-256 `5423658e…ca40`) eingespielt, App-Daten aus der Sicherung vor der Prüfung zurückgeschrieben, dann genau diese APK als Update darüber installiert. App-Daten nach dem Update byte-gleich (MD5 aller Dateien in `shared_prefs/` und `no_backup/`), Hash der installierten `base.apk` gleich dem oben.
2. `app/qa/VERIFY.ps1`: **typing 34/34**, **settings 38/38** (JSON hier).
3. Handprüfung, alle bestanden:
   - (a) „Suggestions at sentence start“ ist ab Werk aus (Schalter aus, kein Eintrag in den Einstellungen). „I truly love you.“ ohne Leerzeichen: Leiste zeigt noch keine Satzanfänge; nach dem Leerzeichen „I | The | He“. „Ich liebe dich.“ ohne Leerzeichen: keine Satzanfänge; nach dem Leerzeichen „Ich | Er | Das“, Tipp auf „Ich“ ergibt „Ich liebe dich. Ich “. Leeres Feld: Leiste ohne Vorschläge, wie bisher.
   - (b) „5 km “ am Feldanfang bleibt klein.
   - (c) Punkt halten (2,5 s): kein Popup, kein „?!“ in der Tastenecke; beim Loslassen ein einfacher Punkt.
   - (d) Private input in den Einstellungen ein und wieder aus. Danach in einem normalen Textfeld kopiert: erscheint im Zwischenablage-Verlauf. In einem Suchfeld (inputType 0x80001) kopiert: erscheint ebenfalls im Verlauf und als Einfügen-Angebot.
   - (e) „1. Text “ am Zeilenanfang bleibt unverändert (Großschreibung nach „1. “ bleibt).
   - (f) Info-Seite (About & licenses) zeigt 0.11.2, „What’s new“ beginnt mit Version 0.11.2.
4. App-Daten aus der Sicherung wiederhergestellt.

Nebenbefund (kein Fehler, bekanntes Verhalten): In einem Suchfeld mit `NO_SUGGESTIONS` bietet die Tools-Leiste keinen Zwischenablage-Knopf; der Verlauf wurde aus einem normalen Feld geöffnet.

Nicht geprüft: Telefon, deutsche App-Sprache, Querformat, Diktat.
