# Emulatorprüfung vor Release 0.9.4 (Stufe E)

**Ergebnis: bestanden.** Keine Befunde zum Release.

- Build: Commit 7a7530b (PR #340), lokal mit `app/BUILD.ps1` gebaut. versionName 0.9.4, versionCode 67. APK SHA-256 `21842847e1b21456358af51e7d4b934430fb9256fcde8e5fd0d838afb765fed8`.
- Signatur: Zertifikat SHA-256 `052c9c04…d78f` vor dem Build (Schlüsselspeicher) und nach dem Build (apksigner) geprüft, gleich wie Release 0.9.3. Berechtigungen unverändert: RECORD_AUDIO, VIBRATE, kein INTERNET.
- Ausgangsstand für das Update: offizielles Release-APK 0.9.3 von GitHub (SHA-256 `408d9d9a…0542`).
- Geräte: Pixel-6-AVD (Android 16, 1080 × 2400), Tablet-AVD (Android 16, 2560 × 1600 quer, 320 dpi), Pixel-Fold-AVD (Android 16, innen 2208 × 1840, außen 1080 × 2092). Systemsprache Englisch. Den Android-17-Telefon-AVD bewusst nicht genutzt (Drehabsturz des Emulators, Issue #205).

| Prüfpunkt | Ergebnis | Bild |
|---|---|---|
| (1) Pixel 6: `install -r` 0.9.4 über 0.9.3. SHA-256 aller App-Datendateien (memory.v1, personal.v1, preferences.xml, context.xml) vorher und nachher gleich; die vorher geänderte Einstellung (Zahlenreihe aus) bleibt erhalten. Einstellungen öffnen: „New in Satz 0.9.4“ mit 2 Zeilen (beide „Improved“). Kein Absturz (`logcat -b crash` leer). | bestanden | 1 |
| (4) Telefon hoch: Tastatur, Startseite und „Keys and appearance“ mit 0.9.3 verglichen (unterhalb der Statusleiste): Einstellungsseiten 0 abweichende Pixel, Tastatur nur der blinkende Textcursor. | bestanden | 2 |
| (4) Telefon quer: Tippen „abc “ ergibt „Abc “. Einstellungsseite 640 dp breit (x 359–2039 von 2400) und mittig. Zeile „Key height in landscape“ bleibt auf dem Telefon. | bestanden | 3, 4 |
| (2) Tablet quer: Buchstabentasten x 564–1996 (716 dp, Mitte 1280 = Bildschirmmitte), Tastenhöhe 46 dp (wie hochkant). Startseite, „Keys and appearance“ und Einrichtung 640 dp breit (x 640–1920) und mittig. Zeile „Key height in landscape“ fehlt. Nach dem Update erscheint „New in Satz 0.9.4“. Tippen „tablet“ ergibt „Tablet“. | bestanden | 5–8 |
| (3) Fold innen quer: Tasten über die volle Breite (x 5–2203), Tastenhöhe 46 dp. „Offen“ getippt, zugeklappt: Text bleibt, Tastatur auf dem Außendisplay, „ zu“ getippt. Aufgeklappt: „Offen zu“ bleibt, Tastatur da. Zweiter Zu-/Auf-Zyklus ebenso. Kein Absturz, Tastaturprozess läuft weiter. | bestanden | 9–11 |
| (5) VERIFY `settings` (Pixel 6) | 37/37 bestanden | `result-settings.json` |

Zu (5): Der erste Lauf blieb bei „enable dedicated umlaut row“ stehen, weil auf diesem AVD die Umlauttasten schon eingeschaltet waren (der Test erwartet den Standardwert). Mit dem Standardwert lief er vollständig durch. Kein Fehler der App.

Nicht geprüft: echtes Tablet und echter Fold, Samsung-Mehrfenster, halb aufgeklappter Fold (Scharnier), Tablet hochkant, die getrennte Touchprofil-Kennung „T46“ (nur per Code in PR #339), Telefon-Tastatur quer im Pixelvergleich mit 0.9.3, Telefon mit Android 17.

Nach der Prüfung: App-Daten auf allen drei AVDs aus der Sicherung zurückgespielt, Satz als Tastatur, Emulatoren heruntergefahren. 0.9.4 bleibt dort installiert.

Weitere Angaben: `result-qa-0.9.4.json`.
