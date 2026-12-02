# Satz 0.7.0 gegen Gboard im Emulator

Stand 30.11.2026 · Messbericht, kein Produktcode · Satz-Release `satz-0.7.0` (APK SHA-256 `060d6cc8…5588`, Zertifikat `052c9c04…d78f`) gegen Gboard 14.2.09 · Stufe **E** für alle Zahlen

## Kurzfassung

1. **Leertaste:** Gboard repariert 89 % der vertippten Wörter, Satz 56 %. Satz setzt dabei fast nie ein falsches Wort ein (1 von 600, Gboard 35), lässt aber 259 Vertipper stehen. In 248 dieser 259 Fälle stand das richtige Wort am Wortende schon in der Satz-Leiste, 153-mal auf Platz 1.
2. **Größte einzelne Lücke:** Ein mit Shift getipptes Wort (deutsche Substantive, Namen im Satz) korrigiert Satz beim Leerzeichen nie: 0 von 114 gegen 94 von 114 bei Gboard. Kleingeschriebene Vertipper: Satz 65 % (DE) und 73 % (EN), Gboard 89 % und 92 %.
3. **Schutz richtiger Wörter:** Satz ersetzte keines der 555 richtig getippten Wörter, Namen, englischen Wörter im deutschen Satz und Chat-Schreibweisen durch ein anderes Wort (bei einem änderte sich nur die Großschreibung). Gboard ersetzte 23 davon durch ein anderes Wort (4,1 %, davon 13 von 76 Namen, z. B. „Kofi“ → „Jodi“, „Lindqvist“ → „Linda ist“) und änderte zusätzlich bei 35 die Großschreibung, meist englische Wörter und Chat-Wörter („party“ → „Party“).
4. **Vorschlagsleiste:** Satz zeigt das Zielwort früher. Richtig getippte Wörter nach zwei Buchstaben unter den drei Vorschlägen: Satz 58 %, Gboard 48 %. Vertippte Wörter nach drei Buchstaben: 54 % gegen 43 %. Gesparte Buchstaben, wenn man den Vorschlag antippt, sobald er erscheint: 48 % gegen 42 % (richtig getippt), 46 % gegen 39 % (vertippt).
5. **Fehlende Umlaute** (getippt ohne Umlauttaste, z. B. „fur“, „uber“, „funf“): Satz ergänzt 11 von 40, Gboard 32 von 40. **Buchstabendreher:** Satz 48 von 100, Gboard 79.
6. **Reaktionszeit** im Emulator gleichauf: Tipp bis Text im Feld p50/p95 63/77 ms (Satz) und 68/76 ms (Gboard), Leiste fertig 125/166 gegen 149/232 ms, jeweils ab Fingeraufsetzen gemessen (darin 45 ms Kontaktdauer).

Die wichtigste Folgerung: Satz' Leertaste ist nicht schwach, weil der Decoder das Wort nicht findet, sondern weil sie es nicht einsetzt. Die Lücke zu Gboard liegt vor allem in der Freigabe der Ersetzung (Shift-Wörter, Gate-Schwellen) und nicht in der Kandidatensuche. Gboard kauft seine Trefferquote mit einer spürbaren Rate falscher Ersetzungen bei Namen und Chat-Wörtern; das ist der Spielraum, den Satz nicht übernehmen sollte.

## Aufbau

| Bedingung | Wert |
|---|---|
| Emulator | AVD Pixel 6 (1080 × 2400, 420 dpi), `system-images;android-35-ext15;google_apis;x86_64` (Build `AE3A.240806.046.B2`), 4 Kerne, 4 GB, Emulator 37.3.10, `-gpu swiftshader_indirect`, frisch angelegt |
| Gboard | 14.2.09.629370537-preload-x86_64, vorinstalliert im offiziellen Google-System-Image. Sprachen „Deutsch (Deutschland), QWERTZ“ und „English (US), QWERTZ“, mehrsprachige Eingabe an. Alle anderen Einstellungen Standard (Autokorrektur, Vorschlagsleiste, Wortvorschläge, automatische Großschreibung an). Unbenutzt, kein Google-Konto |
| Satz | Release 0.7.0 (versionCode 32), frisch installiert, Auslieferungswerte (Standardlayout DE/EN ohne Umlauttasten, Autokorrektur an, Lernen an, leeres Gedächtnis) |
| Layout | Beide QWERTZ ohne Umlauttasten, gleiches Tastenraster (Tastenbreite 107 px, Mitte von „a“ bei 111,5 px). Zeilenhöhe Satz 121 px, Gboard 155 px |
| Feld | Eigene Test-App, einzeiliges Textfeld `TYPE_CLASS_TEXT · CAP_SENTENCES · AUTO_CORRECT`, Satzkontext vor dem Zielwort per `setText` und `restartInput` |
| Eingabe | Echte Touch-Events über `UiAutomation.injectInputEvent`, 45 ms Kontakt, danach Warten auf die Textänderung im Feld und eine stabile Leiste (zwei gleiche Lesungen im Abstand von 40 ms, mindestens 120 ms nach dem Tipp). Nach dem Wort ein Tipp auf die Mitte der Leertaste, danach 300 ms ohne Änderung |
| Läufe | Gboard zuerst, dann Satz, je ein Lauf über alle 1.274 Wörter in derselben Reihenfolge, keine Fehler, keine fehlenden Einträge. Vorher je ein Probelauf mit denselben 3 Wörtern |
| Kontrolle | Wiederholung der ersten 160 Wörter direkt danach, siehe „Wiederholbarkeit“ |

### Testset gbv1

Neues, eingefrorenes Set: `gboard-vergleich/gbv1.jsonl`, SHA-256 `e21253b8b8fd9b84c2cacb0e17c7321c60dd714863476cd6ec52a7a13a46f6e3`, 1.274 Wörter. Nur für Gboard-Vergleiche, nie zum Abstimmen von Schwellen oder Ranking.

- **Quelle:** je 200 zufällige Artikel aus de.wikinews.org und en.wikinews.org (CC BY 2.5), geholt am 30.11.2026 mit `fetch_wikinews.py`; jedes Wort nennt Seiten-ID, Revision und Titel. Wikinews kam in keinem bisherigen Set vor und steht in keiner Quelle der Satz-Assets (`app/assets/SOURCES.txt`). Tatoeba schied aus, weil es in den Satz-Trainingsdaten steckt. Ob Gboard Wikinews gesehen hat, ist unbekannt.
- **Synthetisch** (in `gen_set.py`): 76 Vor- und Nachnamen in kurzen Trägersätzen, 58 englische Wörter in deutschen Trägersätzen, 40 Chat-Schreibweisen. Keine echten persönlichen Texte.
- **Tippmodell:** je Tipp eine 2-D-Normalverteilung um die Tastenmitte, σ = 0,28 Tastenbreiten waagerecht und 0,22 Zeilenhöhen senkrecht, begrenzt auf den Buchstabenblock (kein Tipp auf Shift, Löschen, Leertastenzeile oder Leiste). Beide Tastaturen bekommen dieselben Abweichungen in Tasten-Einheiten auf ihrer eigenen Geometrie. Großer Anfangsbuchstabe wird mit Shift getippt. Umlaute werden mit dem Grundvokal getippt, Wörter mit ß sind ausgeschlossen.
- **Gruppen:** „tippfehler“ 600 (DE/EN je 300, mindestens ein Tipp auf einer falschen Taste, im Mittel 1,2), „korrekt“ 400 (jeder Tipp auf seiner Taste, enthält 19 Wörter mit Umlaut), „dreher“ 100 (zwei benachbarte Buchstaben vertauscht, Tipps sauber), „namen“ 76, „englisch“ 58, „slang“ 40. Wortlängen wie im laufenden Text (Vertipper im Mittel 5,5 Buchstaben).

## Ergebnisse

### Nach der Leertaste

| Gruppe | n | Satz richtig | Gboard richtig | Satz anders | Gboard anders |
|---|---:|---:|---:|---|---|
| Vertipper DE | 300 | 139 (46 %) | 263 (88 %) | 161 stehen gelassen, 0 falsches Wort | 18 stehen gelassen, 19 falsches Wort |
| Vertipper EN | 300 | 199 (66 %) | 271 (90 %) | 98 stehen gelassen, 1 falsches Wort, 2 nur Groß/klein | 10 stehen gelassen, 16 falsches Wort, 3 nur Groß/klein |
| davon mit Shift getippt | 114 | **0** | 94 (82 %) | alle stehen gelassen | |
| davon klein getippt | 486 | 338 (70 %) | 440 (91 %) | | |
| Buchstabendreher | 100 | 48 | 79 | 51 stehen gelassen, 1 nur Groß/klein | 14 falsches Wort, 6 stehen gelassen, 1 nur Groß/klein |
| Richtig getippt (ohne Umlaut) | 381 | 380 | 374 | 1 nur Groß/klein | 6 falsch ersetzt, 1 nur Groß/klein |
| Umlaut ohne Umlauttaste, sauber getippt | 19 | 5 | 15 | 14 Umlaut nicht ergänzt | 3 nicht ergänzt, 1 falsch ersetzt („stunden“ → „Stunden“) |
| Umlaut ohne Umlauttaste, vertippt | 21 | 6 | 17 | 15 stehen gelassen | 3 falsches Wort, 1 stehen gelassen |
| Namen | 76 | 76 | 63 | | 13 falsch ersetzt (DE 4, EN 9) |
| Englisch im deutschen Satz | 58 | 58 | 28 | | 30 nur Groß/klein („party“ → „Party“) |
| Chat-Schreibweisen | 40 | 40 | 32 | | 4 falsch ersetzt („jaaa“ → „Haas“, „nen“ → „Ben“), 4 Groß/klein |

Gepaart über die 600 Vertipper: beide richtig 328, nur Gboard 206, nur Satz 10, keiner 56. Über Wortlängen: 2–3 Buchstaben Satz 54 % / Gboard 87 %, 4–6 Buchstaben 62 % / 91 %, ab 7 Buchstaben 52 % / 89 %.

Falsche Ersetzungen gültiger Wörter (richtig getippt ohne Umlaut, Namen, Englisch, Chat; n = 555): **Satz 0, Gboard 23 (4,1 %)**, dazu 35 reine Änderungen der Großschreibung bei Gboard (Satz 1). Gboards Ersetzungen sind teils Spaltungen („Uhlenbrock“ → „Ihnen Rock“, „Thistlewood“ → „Thistle wood“) und teils ein angehängter Punkt („Problemen“ → „Probleme.“). Die Groß-/Kleinschreibung zählt hier getrennt, weil sie im deutschen Satz bei Substantiven gewollt sein kann.

Von den 259 Vertippern, die Satz stehen ließ, stand das Zielwort am Wortende in 248 Fällen unter den drei Vorschlägen, 153-mal auf dem ersten Platz. Gboard: 20 von 28.

### Vorschlagsleiste

Anteil der Wörter, deren Zielwort nach n Buchstaben exakt (mit Groß-/Kleinschreibung) unter den drei Wortplätzen steht. Gezählt nur solange das Wort noch nicht fertig ist; „Ende“ ist nach dem letzten Buchstaben. Gboard belegt einen der drei Plätze mit dem Getippten, Emoji-Vorschläge zählen nicht als Wortplatz.

| Gruppe | Tastatur | n = 1 | 2 | 3 | 4 | 5 | Ende | gesparte Buchstaben |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| richtig getippt (400) | Satz | 43 % | 58 % | 60 % | 67 % | 74 % | 98 % | 48 % |
| | Gboard | 35 % | 48 % | 51 % | 57 % | 64 % | 99 % | 42 % |
| vertippt (600) | Satz | 36 % | 48 % | 54 % | 67 % | 75 % | 98 % | 46 % |
| | Gboard | 30 % | 41 % | 43 % | 54 % | 58 % | 95 % | 39 % |
| Namen (76) | Satz | 0 % | 0 % | 4 % | 42 % | 64 % | 84 % | 18 % |
| | Gboard | 0 % | 3 % | 7 % | 21 % | 38 % | 93 % | 14 % |
| Englisch in DE (58) | Satz | 0 % | 2 % | 29 % | 71 % | 95 % | 100 % | 38 % |
| | Gboard | 0 % | 2 % | 7 % | 22 % | 31 % | 98 % | 13 % |

„Gesparte Buchstaben“: Anteil der Buchstabentipps, die entfallen, wenn das Wort angetippt wird, sobald es in der Leiste steht. Kosten des Antippens und Blickwechsel sind nicht abgezogen.

### Reaktionszeit (Emulator, nicht Telefon)

| Messpunkt, ms ab Fingeraufsetzen | Satz p50 / p95 / max | Gboard p50 / p95 / max |
|---|---|---|
| Buchstabe erscheint im Feld (n = 6.738) | 63 / 77 / 147 | 68 / 76 / 110 |
| Leiste stabil (Auflösung 40 ms) | 125 / 166 / 380 | 149 / 232 / 328 |
| Leertaste ändert das Feld (n = 1.274) | 67 / 87 / 116 | 68 / 76 / 89 |
| Feld nach der Leertaste fertig | 81 / 103 / 159 | 85 / 99 / 120 |

In allen Werten stecken 45 ms Kontaktdauer, beide Tastaturen schreiben beim Loslassen. Emulator auf einem x86-PC mit Software-Grafik; auf dem Referenztelefon sind andere Absolutwerte zu erwarten (U).

### Wiederholbarkeit und Lernen

Direkt nach den Hauptläufen liefen die ersten 160 Wörter ein zweites Mal durch beide Tastaturen (`results/raw/*-r2-0000.jsonl`). Das Feld nach der Leertaste war bei beiden in allen 160 Fällen identisch zum ersten Lauf (Satz 123, Gboard 145 richtig, wie zuvor). Die Satz-Leiste war nach allen 835 Tipps identisch. Die Gboard-Leiste änderte sich nach 358 von 835 Tipps, und das Zielwort stand mitten im Wort deutlich öfter unter den drei Vorschlägen: 58 % statt 43 %. Satz blieb bei 54 %. Gboard lernt also sofort aus dem Getippten und schlägt es beim nächsten Mal früher vor; Satz 0.7.0 zählt nur (Stufe 0 der Persönlichkeits-Engine) und ändert die Leiste nicht. Für die Hauptzahlen heißt das: Gboard profitierte im Hauptlauf schon von Wörtern, die früher im Lauf vorkamen; die Leistenwerte oben sind für Gboard eher etwas günstig.

## Einschränkungen

- **Gboard-Version:** 14.2.09 ist der Stand des Google-System-Images von 2024, nicht das aktuelle Gboard auf dem Telefon. Die neueren Images (Android 16 mit Gboard 17.2.2 und Android 17) stürzen auf diesem PC in einer Schleife ab (SurfaceFlinger, `hasReadColorBufferDma`, mit sechs Grafikvarianten und dem Canary-Emulator 37.4.2 geprüft). Ein Update über den Play Store braucht ein Google-Konto auf dem Emulator. Gboards Ergebnisse können mit der aktuellen Version besser oder anders sein.
- **Tippmodell:** synthetische, unabhängige Normalverteilung ohne Auslassungen, Doppeltipps, Wischgesten oder persönliche Verschiebung. Echte Schreiber treffen systematisch daneben; Satz nutzt dafür persönliche Tastenmitten, die hier leer waren (frisches Gerät), und Gboard ein eigenes Modell. Das Ergebnis gilt für einen fremden Schreiber am ersten Tag.
- **Kontext per setText:** Der Satz vor dem Zielwort wurde eingesetzt, nicht getippt. Beide Tastaturen lesen ihn über die Eingabeverbindung; persönliche Lerneffekte aus dem Kontext entstehen so nicht.
- **Lernen:** Beide Tastaturen lernten während des Laufs mit Standardeinstellungen. Die Reihenfolge war für beide gleich.
- **Umlaute:** Getippt wurde mit dem Grundvokal, weil keine der beiden Tastaturen standardmäßig Umlauttasten hat. Wer lange drückt oder Satz' Umlauttasten einschaltet, sieht diese Gruppe anders.
- **Groß/klein und Punkt:** Ergebnis ist der Text zwischen Kontext und Leerzeichen. Gboards angehängte Punkte zählen als falsches Wort.
- **Leiste:** Abgelesen über die Bedienungshilfen-Knoten beider Tastaturen. Was nur gezeichnet, aber nicht als Knoten veröffentlicht wird, fehlt.
- Ein Lauf je Tastatur über das ganze Set. Konfidenzintervalle (Wilson, 95 %) für die Hauptzahl: Satz 56,3 % [52,3; 60,2], Gboard 89,0 % [86,2; 91,3]; falsche Ersetzungen gültiger Wörter Satz 0 % [0; 0,7], Gboard 4,1 % [2,8; 6,1].

## Nächste Schritte (als Issues angelegt)

Nach erwartetem Gewinn geordnet. Alle betreffen automatische Ersetzungen und brauchen gepaarte Messung auf Dev-Daten; gbv1 dient nur dem Vergleich mit Gboard.

1. **#58 Shift-Wörter beim Leerzeichen korrigieren** (0 von 114 gegen 94). Größter einzelner Hebel im Deutschen, enge Ausnahme in `Reason.CASING`, Gegenprobe Namen. Neue Ersetzungsart, braucht die Freigabe des Maintainers.
2. **#59 Leertasten-Gate nachkalibrieren**: 248 von 259 stehen gelassenen Vertippern standen schon in der Leiste. Ziel: mehr Treffer bei 0 zusätzlichen falschen Ersetzungen gültiger Wörter; Gboards 4,1 % sind kein Vorbild.
3. **#60 Fehlende Umlaute ergänzen** (11 von 40 gegen 32), als eigene, sichere Klasse mit Gegenprobe gültiger Paare wie „stunden/stünden“.
4. **#61 Buchstabendreher** (48 von 100 gegen 79) als eigener Übergang.
5. **#62** Vergleich mit aktuellem Gboard 17 wiederholen, sobald ein Emulator-Image läuft oder der Play Store im Emulator angemeldet ist.

Das sofortige Lernen der Leiste (Gboard im zweiten Durchgang 58 % statt 43 %) ist das Ziel der Stufe 1 der Persönlichkeits-Engine und hat dort schon einen Platz.

## Wiederholen

```
python docs/research/gboard-vergleich/fetch_wikinews.py raw.json 200   # nur für ein neues Set
python docs/research/gboard-vergleich/gen_set.py raw.json gbv1.jsonl    # gbv1: Roh-Dump SHA-256 e46233a6…f514
powershell -File docs/research/gboard-vergleich/harness/build.ps1 -Out <dir>   # KEYBOARD_CACHE gesetzt
adb -s emulator-5580 install -r <dir>/satz-compare.apk
ADB=<adb> docs/research/gboard-vergleich/run.sh gboard com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME
ADB=<adb> docs/research/gboard-vergleich/run.sh satz ink.satz.keyboard/ink.satz.SatzIME
python docs/research/gboard-vergleich/analyze.py docs/research/gboard-vergleich/gbv1.jsonl satz=<raw satz,…> gboard=<raw gboard,…> > summary.json
```

Rohdaten je Wort (Feld vor und nach der Leertaste, Leiste nach jedem Tipp, Zeiten): `gboard-vergleich/results/raw/`, Auswertung: `gboard-vergleich/results/summary.json`. Für eine neue Satz-Version genügt der Satz-Lauf auf demselben Emulator; Gboard bleibt als Referenz stehen, solange seine Version gleich ist.
