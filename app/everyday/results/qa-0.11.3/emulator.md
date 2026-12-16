# Emulatorprüfung 0.11.3 (Release-Kandidat)

Stufe **E**, 16.12.2026. Android 16 (API 36) Telefon-AVD, 1080×2400, 420 dpi, Host-GPU, Systemsprache Englisch, Satz-Oberfläche per App-Sprache Deutsch.

- Build: `7c59bced` (der spätere Branch-Commit `54cd82c0` ändert nur `STATUS.md`), lokal mit `app/BUILD.ps1`.
- APK: versionName 0.11.3, versionCode 75, 116.220.689 Bytes, SHA-256 `ca5877ba1670c5dbefa3aa07078a71c102fdc5895bb9eb2ce8afc9cdcba03b47`.
- Signatur: Zertifikat SHA-256 `052c9c04…d78f`, gleich wie bei allen bisherigen Releases.
- Ausgangsstand für das Update: die veröffentlichte 0.11.2 (APK SHA-256 `1d6e2e8a…88d4`, gleich dem Asset von `satz-0.11.2`).

## Ergebnis

| Punkt | Ergebnis | Beleg |
|---|---|---|
| #505 Update 0.11.2 → 0.11.3, Subtyp „German“ gewählt | bestanden | Satz bleibt aktiviert und ausgewählt (`default_input_method` = Satz, `enabled_input_methods` enthält Satz). Tastatur öffnet sich im Textfeld. Androids Auswahl zeigt einen Eintrag „Satz Keyboard“ mit Haken, vorher „English (United States)“ und „German (Germany)“. Prefs, `memory.v1` und `personal.v1` sind vor und nach dem Update bytegleich (md5). Das vorher gelernte Wort wird nach dem Update weiter vorgeschlagen. |
| #505 dasselbe mit Subtyp „English“ | bestanden | Gleiches Ergebnis. Einmal blieb die Tastatur beim ersten Öffnen etwa 2 s nach `install -r` zu; beim nächsten Antippen öffnete sie sich normal. Das passt zum Neustart des IME-Prozesses nach dem Paketwechsel und ließ sich nicht wiederholen. |
| #505 nach Neustart des Geräts | bestanden | Satz bleibt Standard, die Tastatur öffnet sich. Android setzt `selected_input_method_subtype` auf -1, weil es keinen Subtyp mehr gibt. |
| VERIFY typing | 34/34 bestanden | `result-typing.json` |
| VERIFY settings | 38/38 bestanden | `result-settings.json` |
| a) Design-Seite, Satz Schwarz: acht Akzente | bestanden | Zwei Reihen zu vier. Jede Fläche ist 85×48 dp groß, alle acht antippbar, die Auswahl wandert jeweils mit (`a-akzente-2x4.png`). |
| b) Eigenes Design bei Schrift 1,5 | bestanden | Die Namen der Bausteine stehen in eigener Zeile unter der Überschrift (`b-eigenes-design-schrift15.png`). |
| c) Speichern einer inaktiven Mischung (#530) | bestanden | Mischung geändert, dann Satz Hell gewählt (`theme=satz-hell`), danach gespeichert: Die Liste wächst, `theme` bleibt `satz-hell`. Erst „Dieses Design verwenden“ setzt `theme=eigenes`. |
| d) Leerer Name, zweimal (#531) | bestanden | Zweimal leer gespeichert ergibt „Mein Design 2“ und „Mein Design 3“. Kein Eintrag wurde ersetzt. |
| e) Zwölf Plätze | bestanden | Bei 12 Einträgen heißt der Knopf „Gespeichertes Design ersetzen“. Ersetzen per Name „Mein Design 5“ ändert nur diesen Eintrag, es bleiben 12. Entfernen von „Mein Design 3“ über die Abfrage lässt 11 übrig. |
| f) Mit dem System wechseln, System hell, Satz Schwarz | bestanden | Die Design-Seite zeigt Satz Hell. Die erste Mischung startet mit allen Bausteinen von Satz Hell. |
| g) 20-mal seitlich durch die Hintergrund-Reihe wischen | bestanden | Kein Absturz. Dieselbe PID, `logcat -b crash` bleibt leer. |
| h) TalkBack-Beschreibungen der Akzentpunkte | bestanden | Jeder Punkt ist eigens beschrieben, z. B. „Akzent von Satz Schwarz, Salbei“ und „…, Eis“ (uiautomator). |
| i) Einrichtung Schritt 5 ohne Modell (#507) | bestanden | „Sprachmodell herunterladen“ und „Heruntergeladene Datei auswählen“ sind sichtbar, der Lösch-Hinweis steht vor der Auswahl. Import des lokalen Archivs über die Dateiauswahl zeigt den Fortschritt „x % geprüft“ mit Balken (`i-import-fortschritt.png`). Danach folgt der Mikrofon-Schritt mit „Modell bereit. Die Download-Datei wurde gelöscht.“ Die Datei ist aus Download verschwunden (`i-modell-bereit.png`). Nicht neu heruntergeladen. |
| j) Cursor mitten in „other“ | bestanden | Leiste: „Others · There · Otherwise“, drei ganze Wörter, kein Wortteil. |
| k) „Neu in Satz“ nach dem Update | bestanden | Zeigt Version 0.11.3, „Eigenes Design“ ist hervorgehoben (`k-neu-in-satz.png`). |

## Befund (neu in 0.11.3, kein Datenrisiko)

**Der Speichern-Dialog von „Eigenes Design“ liegt unter der Tastatur.** „Als eigenes Design speichern“ öffnet den Dialog, und die Tastatur geht von selbst auf (Namensfeld fokussiert, Name markiert). Der Dialog bleibt aber unten stehen und wird vollständig von der Tastatur verdeckt. Zu sehen sind nur die abgedunkelte Seite und die Tastatur. Namensfeld, „Abbrechen“ und „Speichern“ sind unsichtbar (`befund-speicherdialog-verdeckt.png`). Laut Barrierefreiheitsbaum liegt „Speichern“ bei y 2053–2179 unter der Tastatur. Wer dort tippt, trifft Tasten, so landete „N“ im Namen.

- Reproduziert: dreimal beim Öffnen des Dialogs, mit Satz als Tastatur.
- Erst wenn die Tastatur zu- und durch Antippen des Felds wieder aufgeht, rückt der Dialog korrekt über die Tastatur.
- Gegenprobe: Im Dialog „Wort hinzufügen“ (persönliches Wörterbuch, dieselbe `Kit.Ask.typing()`) rückt der Dialog sofort über die Tastatur.
- Der Unterschied liegt vermutlich in `MixPage` (`ask.typing(field).show(); field.selectAll()`) oder in der Design-Vorschau. Er ist nicht weiter untersucht.
- Ausweg für Nutzer: Zurück-Taste schließt die Tastatur, danach ist der Dialog bedienbar.
- Kein Datenverlust, aber ein deutlicher Bedienfehler in der neuen Hauptfunktion. Ob er auf echten Geräten (verschiedene Telefone) genauso auftritt, ist offen (U).

## Nachprüfung nach dem Fix (#537, #538)

Stufe **E**, 16.12.2026, derselbe AVD. Build `54a9ecb6` (enthält den Dialog-Fix und `94a4ae7d` für #538), lokal mit `app/BUILD.ps1`. APK versionCode 75, SHA-256 `7f45ff77d1ca577ab6417277096b3b99671a2a523a35fc71ec8398354559c568`, Zertifikat `052c9c04…d78f`.

**Eingrenzung (#537).** Der Befund oben war zu eng beschrieben:

- Betroffen sind alle Dialoge, die mit `Kit.Ask.typing()` die Tastatur gleich mit öffnen, auch „Wort hinzufügen“ im persönlichen Wörterbuch (3 von 3 verdeckt).
- Der Fehler steckt schon in der veröffentlichten 0.11.2 (Wörterbuch 3 von 3 verdeckt).
- Mit Gboard als Tastatur tritt er nicht auf (3 von 3 sichtbar).
- Nach einem frischen Gerätestart war das erste Öffnen einmal richtig.

**Ursache.** Das Dialogfenster bekommt die Insets der Tastatur. Ein Protokoll im Versuchsbuild zeigte unten 546 px, also das ganze Fenster verdeckt. Android legt das Fenster danach aber nicht neu an. Laut `dumpsys window` blieb der Rahmen bei `[0,1728][1080,2274]`, obwohl die Tastatur ab y 1580 stand.

- Window-Animationen aus: hilft nicht.
- Tastatur erst nach dem Fensterfokus anfordern, auch 300 ms verzögert: hilft nicht.

**Fix.** In `Kit.Ask.typing()` hört das Fenster auf seine Insets. Solange die Tastatur die Karte noch verdeckt, setzt es seine eigenen Fensterattribute neu (`setAttributes`). Das löst das fehlende Neu-Layout aus. Danach steht das Fenster bei `[0,1034][1080,1580]` direkt über der Tastatur. Die Änderung ist eine Zeile in `Kit.java`; `MixPage` ist unverändert.

| Punkt | Ergebnis | Beleg |
|---|---|---|
| „Als eigenes Design speichern“ mit Satz | bestanden | 3 von 3 sichtbar, „Speichern“ bei y 1359 über der Tastatur (`nach-speicherdialog-sichtbar.png`). Tastatur zu: Dialog rückt nach unten. Feld antippen: wieder darüber, je zweimal. |
| „Wort hinzufügen“ (Wörterbuch) mit Satz | bestanden | 3 von 3 sichtbar |
| „Kürzel hinzufügen“ (Textkürzel) mit Satz | bestanden | 3 von 3 sichtbar |
| Gegenprobe Gboard | bestanden | Speicher- und Wörterbuch-Dialog je 3 von 3 sichtbar, unverändert |
| c) #530 erneut | bestanden | Gespeichert direkt bei offener Tastatur: `theme` bleibt `satz-hell`. „Dieses Design verwenden“ setzt `eigenes`. |
| d) #531 erneut | bestanden | Leerer Name ergibt „Mein Design 2“. Ein zweiter Lauf, mit Gboard als Tastatur, ergab „Mein Design 2“ und „Mein Design 3“. |
| e) erneut | bestanden | Bei 12 erscheint „Gespeichertes Design ersetzen“. Ersetzen nach Name „Mein Design 5“ behält 12 Einträge und übernimmt die neue Mischung. Entfernen von „Mein Design 3“ ergibt 11 Einträge. |
| #538 Archiv mit eigener `notiz.txt` | bestanden | „Modell bereit. Satz konnte modell-mit-notiz.zip nicht löschen. Du kannst die Datei in Downloads löschen.“ Das Archiv bleibt in Download. |
| #538 Archiv ohne Zusatz | bestanden | „Modell bereit. Die Download-Datei wurde gelöscht.“ Die Datei ist weg. Das Modell ist danach wieder entfernt. |
| VERIFY typing | 34/34 bestanden | `result-typing-nachpruefung.json` |
| VERIFY settings | 38/38 bestanden | `result-settings-nachpruefung.json` |

Hinweise:

- Der Text bei #538 sagt „konnte … nicht löschen“, obwohl Satz das Archiv absichtlich behält. Das ist inhaltlich nicht ganz genau, aber unschädlich. Eine eigene Formulierung wäre eine neue Zeichenkette und ist nicht Teil dieses Fixes.
- Für c ist `theme=satz-hell` direkt in den Prefs gesetzt, nicht über die Design-Seite gewählt.
- Ein Teil von d und das Entfernen in e liefen versehentlich mit Gboard, weil ein `force-stop` die Tastatur zurückgesetzt hatte. Die Dialog-Sichtbarkeit ist nur aus den Läufen mit Satz gewertet.
- Auf echten Geräten (verschiedene Telefone) ist der Fix ungeprüft (U).

## Abschlussprüfung (Release-Stand 7109371e)

Stufe **E**, 16.12.2026, derselbe AVD (Android 16, Gboard als System-Tastatur).

Geprüft ist der Commit `7109371e`. Er ist ein Fast-Forward des Release-Branches (`37ea0bd9`) und enthält main `9a316e80`, den Revert von #538 (`c38e68dc`) und einen einzigen neutralen, ASCII-fähigen Subtype (#505).

- APK: versionCode 75, 116.220.689 Bytes, SHA-256 `7c819ce7112acef8291a5594ef48a5a5103d39a490db7cfbd085c4a15d9f581e`.
- Zertifikat: `052c9c04…d78f`.

### Subtype-Vergleich (#505)

| Stand | System-Tastatur abschalten | Beleg |
|---|---|---|
| main `9a316e80`, ohne Subtype | **gesperrt**: Der Gboard-Schalter ist grau (`enabled=false`), obwohl Satz aktiv und gewählt ist. | `abschluss-b1-ohne-subtype-gboard-gesperrt.png` |
| `7109371e`, ein ASCII-fähiger Subtype | **geht**: Der Gboard-Schalter ist bedienbar, Gboard ließ sich ab- und wieder einschalten. | `abschluss-b2-subtype-gboard-abschaltbar.png` |

Damit ist `7109371e` der Release-Stand.

Androids Tastaturauswahl zeigt unter „Satz Keyboard“ einen Eintrag „Keyboard“ (Systemsprache Englisch) mit Haken (`abschluss-b2-tastaturauswahl.png`). In den Tastatureinstellungen steht unter „Satz Keyboard“ der Untertitel „Keyboard“.

### Ergebnisse

| Punkt | Ergebnis | Beleg |
|---|---|---|
| Update 0.11.2 → `7109371e`, Subtyp „German (Germany)“ gewählt | bestanden | Satz bleibt Standard. Der aktuelle Subtyp wird der neue (`5a745a01`), die Tastatur öffnet sich. Prefs, `context.xml`, `memory.v1` und `personal.v1` sind md5-gleich. In `enabled_input_methods` bleibt die alte Subtyp-Kennung stehen, ohne Wirkung. |
| Danach Gerätestart | bestanden | Satz bleibt gewählt, Subtyp `5a745a01`, die Tastatur öffnet sich, Daten md5-gleich |
| „Als eigenes Design speichern“ mit Satz | bestanden | 4 von 4 sofort über der Tastatur („Speichern“ bei y 1359) |
| „Wort hinzufügen“ mit Satz | bestanden | 3 von 3 sofort über der Tastatur |
| Querformat, Schrift 1,5, „Wort hinzufügen“ | bestanden | Die Karte passt nicht ganz über die Tastatur: Titel und Feld sind sichtbar, die Knöpfe erreicht man durch Scrollen in der Karte. 10 s ohne Eingabe: 21 Frames (Cursor-Blinken), danach wieder 21. Satz-Prozess bei 0 % CPU, Fensterrahmen unverändert. Kein Dauer-Layout (`abschluss-quer-schrift15.png`). |
| #538 zurückgenommen: Archiv mit eigener `notiz.txt` | bestanden | „Modell bereit. Die Download-Datei wurde gelöscht.“ Download ist leer, das Modell ist danach wieder entfernt. |
| VERIFY typing | 34/34 bestanden | `result-typing-abschluss.json` |
| VERIFY settings | 38/38 bestanden | `result-settings-abschluss.json` |

Vorher lief auf main `9a316e80` (ohne Subtype) schon kurz dasselbe: Update über 0.11.2 bestanden (Daten md5-gleich), beide Dialoge 3 von 3 sichtbar. Dieser Build ist nicht der Release-Stand.

Grenzen:

- Geprüft ist ein AVD mit Systemsprache Englisch. Der deutsche Untertitel „Tastatur“ ist nicht gesehen.
- Der Ablauf auf einem echten Telefon (Samsung-Tastatur als System-Tastatur) ist ungeprüft (U).
- Das Update lief per `adb install -r`. Davor wurde in der Testumgebung mit `install -r -d` auf 0.11.2 zurückgestuft, die Daten blieben erhalten.

## Grenzen

- Ein AVD, keine Prüfung auf dem Telefon. Das Update lief per `adb install -r`, nicht über den Paketinstaller.
- Englisch-Subtyp und Gerätestart nur je einmal.
- Das importierte Archiv ist der lokale Nachbau (gleiche Modelldateien, andere Zip-Bytes als der veröffentlichte Download). Die App prüft die Hashes der Modelldateien, nicht die des Zips.
- App-Daten und Android-Einstellungen sind nach der Prüfung zurückgesetzt (md5 gleich), der Release-Kandidat bleibt installiert.
