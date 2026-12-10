# Emulatorprüfung vor Release 0.9.3 (Stufe E)

**Ergebnis: bestanden.** Keine Befunde.

- Build: Commit d7a0531 (der spätere Commit 27ab4f4 ändert nur Release-Notizen, kein App-Code), lokal mit `app/BUILD.ps1` gebaut. versionName 0.9.3, versionCode 66. APK SHA-256 `1d78795c006a66a650a9952d996c4f1b7ebc051e3f1217cd049a00975d8aca5b`.
- Signatur: Zertifikat SHA-256 `052c9c04…d78f` vor dem Build (Schlüsselspeicher) und nach dem Build (apksigner) geprüft, gleich wie Release 0.9.2. Berechtigungen unverändert: RECORD_AUDIO, VIBRATE, kein INTERNET.
- Gerät: KeyboardLab35 (Android 15, API 35, Systemsprache Deutsch).
- Ausgangsstand: offizielles Release-APK 0.9.2 von GitHub (SHA-256 `2fe47f2f…1800`, wie im Release angegeben), Meine Angaben mit synthetischen Werten gefüllt: Vorname, Nachname, je eine E-Mail-Adresse und Telefonnummer.

| Prüfpunkt | Ergebnis | Bild |
|---|---|---|
| (a) `install -r` 0.9.3 über 0.9.2: Meine Angaben vollständig erhalten (Vorname, Nachname, E-Mail, Telefon), neue Zeile „Weitere Vornamen“ sichtbar, Abschnitte heißen jetzt „E-Mail-Adressen“/„Telefonnummern“. Gelernte Daten (memory.v1, personal.v1) unverändert, kein Absturz (`logcat -b crash` leer). | bestanden | 1, 2 |
| (b) Zweite E-Mail und zweite Telefonnummer über „Weitere … hinzufügen“ eingetragen: Liste zeigt „… und 1 weitere“. | bestanden | 3 |
| (b) Satz als Autofill-Dienst, QA-Formular (`Fixture --es form address`), Name zuerst fokussiert: ein Chip (Name). | bestanden | 4 |
| (b) Danach E-Mail-Feld: zwei Chips (beide Adressen). | bestanden | 5 |
| (b) Tipp auf den zweiten Chip: Name und E-Mail mit der zweiten Adresse gefüllt, Passwort leer. | bestanden | 6 |
| (b) Passwortfeld: kein Chip. | bestanden | 7 |
| (c) Nach dem Update erscheint „Neu in Satz 0.9.3“ mit 3 Zeilen (2× Neu, 1× Verbessert); Seite „Alle Versionen“ zeigt 0.9.3 „Installiert“ mit denselben 3 Zeilen über 0.9.2. | bestanden | 8, 9 |
| (d) VERIFY `settings` | 36/36 bestanden | `result-settings.json` |

Nicht geprüft: Telefonnummer-Chips (das QA-Formular hat kein Telefonfeld), der Vorschlag einer oft getippten E-Mail-Adresse, Chrome-Formulare, Samsung-Geräte, TalkBack, Telefon.

Nach der Prüfung: Autofill-Dienst und Tastatur wie vorher (Google), App-Daten aus der Sicherung zurückgespielt, Testprofil entfernt, Emulator heruntergefahren. 0.9.3 bleibt dort installiert.
