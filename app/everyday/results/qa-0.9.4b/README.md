# Emulatorprüfung vor Release 0.9.4, neuer Stand (Stufe E)

**Ergebnis: bestanden, mit einem kleinen Befund** (Stufenregler auf „Charakter“, siehe unten). Kein Blocker für das Release.

- Build: Commit 3036e9d (PR #345), lokal mit `app/BUILD.ps1` gebaut. versionName 0.9.4, versionCode 67, APK SHA-256 `10adfa39e270e656464f6f6fcc340114240add6841bea43154dada816dc8fd3b`.
- Signatur: Zertifikat SHA-256 `052c9c04…d78f` vor dem Build (Schlüsselspeicher) und nach dem Build (apksigner) geprüft, gleich wie die Releases. Berechtigungen unverändert: RECORD_AUDIO, VIBRATE, kein INTERNET.
- Ausgangsstand für das Update: offizielles Release-APK 0.9.3 (SHA-256 `408d9d9a…0542`).
- Geräte: Telefon-AVD Pixel 6 (Android 16, 1080 × 2400), Tablet-AVD (Android 16, 2560 × 1600 quer, 320 dpi, Systemanimationen aus), Pixel-Fold-AVD (Android 16). Systemsprache Englisch. Zwei-Finger-Gesten als echte Mehrfingerberührung über das Touch-Eingabegerät, Wischen über gRPC-Berührungen durch die Tastenmitten. Den Android-17-Telefon-AVD nicht genutzt (Issue #205).

| Prüfpunkt | Ergebnis | Bild |
|---|---|---|
| (1) Update über 0.9.3: Hashes aller App-Datendateien vorher und nachher gleich, geänderte Einstellung bleibt, „New in Satz 0.9.4“ mit 4 Zeilen (2 neu, 1 besser, 1 behoben), kein Absturz | bestanden | 01 |
| (4) Telefon hoch: Tastatur, Startseite und „Keys and appearance“ pixelgleich zu 0.9.3 (unterhalb der Statusleiste); keine Zeile „Split keyboard“ | bestanden | 02 |
| (4) Telefon quer: Einstellungsseite 640 dp breit, mittig | bestanden | 03 |
| (3) Design › Swipe trail: alle sechs Formen wählbar (Tail, Thread, Pixels, Ink, Key glow, Off), Beschreibung und Vorschau wechseln, kein Absturz | bestanden | 04 |
| (3) Wischspur-Seite: senkrechte Wischgesten, die auf Stärke oder Dauer beginnen (Schiene und Beschriftung), scrollen die Seite und ändern keinen Wert; Antippen und waagerechtes Ziehen auf der Schiene setzen ihn weiter | bestanden | 05 |
| (3) Design › Character: senkrechte Geste auf dem Stufenregler | **Befund**, siehe unten | – |
| (3) „hallo“ im Textfeld wischen mit Tail, Pixels, Key glow: jeweils „Hallo “, Spur sichtbar; mit Off: „Hallo “, keine Spur | bestanden | 06 |
| (5) VERIFY `settings` und `typing` (Telefon) | 37/37 und 34/34 | `result-settings.json`, `result-typing.json` |
| (2) Tablet quer normal: Buchstaben 956 dp breit (x 324–2236), mittig, Tasten 46 dp; Zeile „Split keyboard“ da, aus | bestanden | 07, 08 |
| (2) Zwei Finger auseinander: geteilt (`splitKeys` an), nichts getippt, Hälften x 4–664 und 1956–2556, Mitte frei; alle Buchstaben und beide Leertasten ergeben genau `Qwertzuiop asdfghjkl yxcvbnm ` | bestanden | 09 |
| (2) Wischen geteilt („was“ über die linke Hälfte): schreibt nichts, kein Absturz | bestanden | 10 |
| (2) Zwei Finger zusammen: wieder 956 dp, `splitKeys` aus; Wischen schreibt „Was “ | bestanden | 11 |
| (2) Drehen mit eingeschalteter Teilung: hochkant volle Breite, eine Leertaste, Tippen geht; zurück quer wieder geteilt; Feldtext bleibt | bestanden | 12, 13 |
| (2) Fold innen quer: volle Breite, 46 dp; Geste teilt nicht (tippt ein „G“, wie schon vor #343); keine Zeile „Split keyboard“; zu- und aufgeklappt mit Text: „Offen zu“ bleibt, Tastatur da, kein Absturz | bestanden | 14–16 |

Absturzprotokoll (`logcat -b crash`) auf allen drei Geräten leer.

## Befund (klein, kein Blocker)

Auf der Seite **Character** kann man auf diesem Bildschirm nicht scrollen. Eine überwiegend senkrechte Geste, die auf der Schiene des Stufenreglers beginnt, wählt beim Loslassen die Stufe unter dem Finger: senkrecht ab „Classic“ bleibt „Classic“, schräg nach oben bis über die Spalte „Lively“ wählt „Lively“. Auf der scrollbaren Wischspur-Seite passiert das nicht, dort übernimmt die Seite die Geste. Vermutete Ursache (Stufe T, Code gelesen): `Kit.Stepper.onTouchEvent` gibt eine senkrechte Bewegung nur ab (`return false`); scrollt die Seite nicht, kommt das Loslassen trotzdem beim Regler an und wird wie ein Tipp ausgewertet. Abhilfe: eine einmal als senkrecht erkannte Geste merken und das Loslassen dann ignorieren.

## Nicht geprüft

Echtes Tablet, echter Fold, Telefon des Maintainers; Thread und Ink im echten Textfeld (nur Vorschau); die einzelnen Breiten- und Farbstufen im Textfeld; Latenz der Wischspur auf dem Gerät; TalkBack-Ansage und Vibration beim Teilen; Diktat und Charakter-Effekte geteilt; die Animation von Teilen und Zusammenfügen (auf dem Tablet-AVD sind Systemanimationen aus); Android 17.

Nach der Prüfung: App-Daten auf allen drei AVDs aus der Sicherung zurückgespielt, Satz als Tastatur, Emulatoren heruntergefahren. Der geprüfte Build bleibt dort installiert.

Weitere Angaben: `result-qa-0.9.4b.json`.
