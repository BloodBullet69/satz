# Swipe-Tippen (Wischtippen): Entwurf, Ansätze und Messplan

Stand 08.12.2026, Auftrag des Maintainers für 0.9.0 (Issue #230, Roadmap L9). Dieses Dokument ist die Arbeitsgrundlage; es wird mit den Messungen fortgeschrieben. Nachweisstufen nach AGENTS.md. Die Vorlage vom 05.12.2026 (nur Stufe T) ist hier eingearbeitet und in zwei Punkten überholt (siehe „Was sich geändert hat“).

## Ziel

Wörter durch Wischen über die Buchstabentasten eingeben, wie man es von Gboard kennt, in Deutsch und Englisch, vollständig offline. Die Funktion gilt erst als fertig, wenn sie gemessen **mindestens Gboard-Niveau** hat. Sie lernt aus dem, was der Schreiber nach dem Wischen in der Leiste wählt.

**Nicht-Ziele:** Wischen über Satzzeichen, Ziffern und Symbolebenen; Sätze in einem Zug („phrase gestures“); eine schwebende Live-Vorschau des Worts während des Wischens (möglich, aber erst nach der Grundfunktion).

**Was das Ergebnis wertlos machen würde:** Tippen wird schlechter (verlorene Buchstaben, verzögerte Tasten, kaputter Langdruck); ein Wischwort wird von der Leertasten-Korrektur „korrigiert“; Spuren oder Wortfolgen landen auf der Platte; Zahlen, die nur auf simulierten Spuren gut aussehen.

## Was sich gegenüber der Vorlage vom 05.12. geändert hat

1. **Es gibt echte, frei lizenzierte Spuren.** FUTO hat im Juni 2026 rund 1,04 Mio. echte englische Wischspuren (108.759 verschiedene Wörter, 12.278 Sitzungen, ganze Sätze Wort für Wort) unter **MIT** veröffentlicht (`futo-org/swipe.futo.org` auf Hugging Face, Bericht arXiv 2606.25247). Damit lässt sich auf echten Spuren entwickeln und messen. Die Vorlage ging noch davon aus, dass echte Daten fehlen.
2. **Der rein geometrische Ansatz reicht voraussichtlich nicht.** Derselbe Bericht misst auf diesen Spuren (Validierung, n = 52.629): SHARK2 (Formvergleich, englisch abgestimmt) Top-1 80,1 %, ein kleines gelerntes Netz (635.000 Parameter) 92,9 %; auf einem zweiten Satz echter Nutzerspuren 91,2 % gegen 97,7 %. Das sind Zahlen Dritter (Stufe T für uns), aber der Abstand ist zu groß, um auf Geometrie allein zu setzen.

FUTOs fertige Gewichte stehen unter der „FUTO Model License“ und werden nicht verwendet; ihre Bibliothek (GPL, C++/ExecuTorch) auch nicht. Verwendet wird nur der MIT-Datensatz, um ein eigenes Modell zu trainieren.

## Ansätze

| | A: geometrisch (SHARK2-Familie) | B: eigenes kleines Netz + Wörterbuchsuche |
|---|---|---|
| Idee | Spur mit der Ideallinie jedes Worts vergleichen (Form, Ort), dazu Häufigkeit und Kontext | Netz sagt je Zeitschritt, welche Taste gemeint ist (oder keine); Suche über alle Wörter des Lexikons, dazu Kontext |
| Erwartete Güte | ~80 % Top-1 auf den FUTO-Spuren (Bericht Dritter) | ~93 % (Bericht Dritter, ähnliche Bauart) |
| Layouts | jede Tastenlage | jede Tastenlage: das Netz sieht nur Positionen, die Tasten kommen zur Laufzeit dazu |
| APK | +0 | +1 bis 3 MB (`swipe.onnx`), ONNX Runtime ist schon da |
| Risiko | Güte | Training, Übertragung auf Deutsch |

**Entscheidung (vorläufig, wird durch die eigene Messung bestätigt oder verworfen):** B ist der Hauptweg. A wird als Vergleichsbasis auf denselben Spuren gemessen (Regel „mindestens zwei verglichene Ansätze“) und bleibt die Rückfallebene, falls das Modell auf einem Gerät nicht lädt. Ein drittes Verfahren, die proprietäre Google-Bibliothek, scheidet aus (nicht verteilbar).

## Bauplan

```
Finger auf Buchstabentaste, bewegt sich über die Tastengrenze
   └─ Board: Wisch-Erkennung, Spur im Arbeitsspeicher (x, y, Zeit), Spur zeichnen
        └─ SwipeTrace: Tastenmitten des aktuellen Layouts, 64 Punkte gleichmäßig in der Zeit, Merkmale
             └─ SwipeModel (swipe.onnx): je Schritt eine Funktion über die Tastatur + „keine Taste“
                  └─ SwipeDecoder: Suche über alle Wörter (Trie der Tastenfolgen)  ← fertig, K
                       └─ SwipeWords.read: + Satzkontext, Gelerntes, eigene Wörter, Großschreibung
                            └─ SatzIME: Wort einsetzen wie ein gewähltes Wort der Leiste, Alternativen in die Leiste
```

- **Koordinaten:** Tasteneinheiten (u in Tastenbreiten, v in Reihen), damit dasselbe Modell QWERTZ, QWERTY, die Umlautreihe und jede Tastenhöhe bedient. Das Seitenverhältnis der Taste ist ein Eingang.
- **Modell:** zeitliches Faltungsnetz (5 Blöcke, Breite 128, rund 0,5 Mio. Parameter), 64 Punkte hinein, 32 Schritte heraus. Je Schritt 64 Kosinus-Koeffizienten (eine Funktion über die Tastaturfläche, an den Tastenmitten des Layouts ausgewertet) und ein Wert „Taste gemeint oder nicht“. Training mit CTC auf der Tastenfolge des Worts. Das Modell kennt keine Buchstaben.
- **Tastenfolge eines Worts:** Doppelbuchstaben zählen einmal („hello“ = h, e, l, o). Ohne eigene Taste gehen ä, ö, ü, ß auf a, o, u, s (wie bei Gboard), Akzentbuchstaben auf den Grundbuchstaben; Apostroph und Bindestrich werden übergangen. Wörter mit gleicher Tastenfolge („schon/schön“, „to/too“) trennt nur der Kontext.
- **Suche (`SwipeDecoder`, reines Java):** CTC-Präfixsuche über einen Trie aller Tastenfolgen (434.771 Knoten für die 183.421 Lexikonwörter mit Gewicht, Aufbau ~0,1 s am Desktop, K). Das Kontextgewicht kommt am Wortende dazu.
- **Kontext (`SwipeWords.read`, eigene Klasse neben `Predictor`, damit die Replays, die `Predictor` allein übersetzen, vom Wischen nichts brauchen):** Passung der Tasten plus `CONTEXT` mal ln des Anteils des Worts an denselben `scores` wie in der Leiste (4-Gramm, `context.onnx`, Gelerntes). Eigene Wörter außerhalb des Lexikons bekommen ihre Passung einzeln (`SwipeDecoder.fit`) und treten auf derselben Skala an.
- **Einsetzen:** wie `SatzIME.choose` (Wort plus eigenes Leerzeichen, Satzzeichen-Tausch, Rücktaste). Ein Wischwort ist bereits entschieden: `SpaceCorrection` und `FuzzyRepair` fassen es nicht an. Die Rücktaste direkt danach nimmt das ganze Wort zurück.
## Bedienung

Auslöser, Regeln, Rückmeldung und Zustände des Wischens. Die Schwellen folgen HeliBoard (Recherche vom 08.12.2026) und werden im Emulator mit den Tipp-Prüfungen nachgemessen.

```
Ruhe ──Finger auf Buchstabentaste──▶ Taste gedrückt ──loslassen──▶ Tippen wie heute
                                        │  └─lange halten──▶ Akzentwahl wie heute (danach kein Wischen)
                                        └─schnell über die Tastengrenze──▶ Wischen ──loslassen──▶ Wort eingesetzt
Wort eingesetzt ──weiter schreiben──▶ bestätigt (zählt fürs Lernen)
                ──Alternative antippen──▶ ersetzt (Alternative zählt, das erste Wort nicht)
                ──Rücktaste──▶ ganzes Wort weg, Zustand wie vor dem Wischen (nichts zählt)
```

- **Auslöser:** nur von einer Buchstabentaste aus. Wischen beginnt, wenn der Finger sich schneller als 1,5 Tastenbreiten je Sekunde bewegt und danach mindestens 20 ms und 0,35 Tastenbreiten zurückgelegt hat. Kurz nach schnellem Tippen (unter 500 ms seit der letzten Taste) liegt die Schwelle höher (300 ms und 6 Tastenbreiten, linear fallend über 450 ms), damit hastige Tipper kein Wischen auslösen. Alle Zwischenpunkte der Bewegung (`getHistorical*`) gehen in die Spur.
- **Regeln:** Mit dem Erkennen verschwinden Tastenvorschau und Langdruck-Uhr. Ein zweiter Finger beendet das Wischen an seinem letzten Punkt und beginnt eine eigene Taste. Eine Spur ohne Weg oder mit nur einer Taste bleibt ein Tipp. Vor dem Wort steht ein Leerzeichen, wenn davor ein Wort endet; danach setzt Satz sein eigenes Leerzeichen wie bei einem gewählten Vorschlag. Großschreibung nach Satzanfang und Umschalttaste wie beim Tippen.
- **Rückmeldung:** die Spur (Entscheidung des Maintainers vom 08.12.2026: kurzer Schweif in der Akzentfarbe des Tastatur-Designs, der dem Finger folgt und nach etwa 0,3 s verblasst; in den Einstellungen abschaltbar), das Wort im Text, die nächsten Kandidaten in der unveränderten Leiste. Kein Ton und keine Vibration je überfahrener Taste; die Vibration der ersten Taste bleibt. Mit „Animationen entfernen“ des Systems steht die Spur ohne Verblassen.
- **Fehler verhindern statt abfragen:** kein Dialog. Die Rücktaste direkt danach nimmt das ganze Wort samt Leerzeichen zurück; ein zweites Wischen an derselben Stelle bekommt das eben zurückgenommene Wort nicht noch einmal als ersten Kandidaten (nur im Arbeitsspeicher). Passt kein Wort gut genug, setzt Satz nichts ein und zeigt die besten Kandidaten nur in der Leiste.
- **Aus in:** Passwort- und E-Mail-Feldern, Inkognito-Feldern, Privatmodus, Symbol- und Ziffernebene, Emoji-Suche und solange TalkBack die Berührung erkundet. Dort bleibt alles wie heute. (Seit #310 an in Adress- und Suchleisten und anderen Textfeldern ohne Wortvorschläge, ohne Lernen.)
- **Sichtbarer zweiter Weg:** Tippen bleibt vollständig; Wischen ist nie der einzige Weg zu einem Wort.

## Einbau (umgesetzt am 08.12.2026 hinter dem Schalter „Wischtippen (Beta)“, aus; Stufe R, Emulator offen)

Die Bausteine und wo sie in der App anschließen:

| Baustein | Aufgabe | Anschluss |
|---|---|---|
| `SwipeGesture` | Tippen oder Wischen, sammelt die Spur | `AlternateKeys.bind`: `down` bei ACTION_DOWN auf einer Buchstabentaste, `move` für jeden Punkt samt `getHistorical*`; wird es ein Wischen, endet die Taste ohne Buchstabe (heute verwirft das Verlassen der Taste den Tipp) |
| `SwipeTrail` | zeichnet den verblassenden Schweif | eine Zeichenebene über den Tasten im Board, Farbe aus der Tastatur-Palette, Schalter in den Einstellungen |
| `SwipeKeys` | Tastenmitten am Bildschirm → Tasteneinheiten des Modells | aus den echten Buchstabentasten des Boards (Abstand zweier Nachbarn der oberen Reihe = eine Tastenbreite, Abstand zweier Reihen = eine Reihe); neu bei jedem Layoutwechsel |
| `SwipeTrace` | Spur → Modelleingabe | Punkte über `SwipeKeys.u`/`v` |
| `SwipeWord` | das eben gewischte Wort, seine weiteren Lesarten, zurückgenommene Wörter (nur im Arbeitsspeicher) | Leiste zeigt `others()`; Rücktaste ruft `takenBack()`, danach überspringt das nächste Wischen die zurückgenommenen Wörter, bietet sie aber weiter in der Leiste an; jede andere Eingabe ruft `left()` |
| `SwipeModel` | `swipe.onnx` → Wahrscheinlichkeiten je Schritt | auf dem Vorhersage-Thread, geladen wie das Kontextmodell, nur bei eingeschaltetem Wischtippen |
| `SwipeWords.read` | Wörter, bestes zuerst | nach `predictor.context(history)` auf dem Vorhersage-Thread |
| `WordMemory.Origin.SWIPED` | Zähler „gewischt“ | `stageObservation` beim Einsetzen, `commitObservation` beim Weiterschreiben, `dropObservation` bei Rücktaste oder Ersatz |

Einsetzen in `SatzIME` wie ein Vorschlag vor dem ersten Buchstaben (Abstand davor, eigenes Leerzeichen danach, `autoSpaceEnd`), mit drei Unterschieden: ein angefangenes getipptes Wort wird vorher unverändert abgeschlossen; die Leiste zeigt die weiteren Lesarten des Wischens statt der Folgewörter, und ein Antippen dort ersetzt das Wischwort (Herkunft „gewählt“); die Rücktaste direkt danach nimmt Wort und Leerzeichen in einem Schritt zurück.

So ist es gebaut (`SatzIME`, Abschnitt „Swipe typing“; `Board`, Abschnitt „Swipe typing“; `AlternateKeys.bind`):

- **Wo gewischt wird:** nur mit eingeschaltetem Schalter, geladenem Modell und Lexikon, auf der Buchstabenebene und in Textfeldern. Auch in Adress- und Suchleisten von Browsern (Webadresse, ohne Wortvorschläge; Issue #310, 09.12.2026): dort liest der Wischer ohne persönliches Gedächtnis, und nichts wird gelernt oder gezählt, weil das Feld geschützt bleibt (`secret()`). Nie in Passwort- und E-Mail-Feldern, in Inkognito-Feldern (`IME_FLAG_NO_PERSONALIZED_LEARNING`), im Privatmodus, in der Tippübung, während des Diktats oder mit TalkBacks Tasterkundung (`SatzIME.swipeOn`). Ist der Schalter aus, verhält sich jede Taste wie zuvor.
- **Tippen bleibt Tippen:** Die Berührung bleibt bei der Taste, auf der der Finger landet. Erst wenn `SwipeGesture` ein Wischen erkennt, lässt die Taste los (kein Buchstabe, keine Zweitbelegung, Vorschau weg). Ein Finger, der die Taste verlässt, ohne zu wischen, schreibt wie bisher nichts. Landet ein zweiter Finger, bevor es ein Wischen ist, tippen beide wie bisher; während eines Wischens schreibt ein zweiter Finger nichts.
- **Getipptes Wort davor:** Es wird wie getippt abgeschlossen, mit Leerzeichen, ohne Leertasten-Korrektur. Grund: Die Rücktaste nach dem Wischen nimmt das Wischwort zurück und könnte eine Korrektur davor nicht mehr rückgängig machen. Ob die Korrektur hier doch laufen soll, ist eine spätere Frage mit eigener Messung.
- **Lesen:** auf dem Vorhersage-Thread, mit demselben Satzkontext wie die Leiste. Hat sich bis zum Ergebnis etwas am Text getan (eine Taste, der Cursor), wird das Wischen verworfen statt an der falschen Stelle eingesetzt.
- **Leerzeichen:** Abstand davor nach Buchstabe, Ziffer oder schließendem Satzzeichen; Leerzeichen danach am Feldende und vor einem Wort, keines vor einem Satzzeichen; ein Leerzeichen, das schon dastand, bleibt auch nach der Rücknahme. Direkt hinter `.`, `!`, `?` beginnt das Wischwort groß. Ein Satzzeichen nach dem Wischwort rückt an das Wort, wie nach einem Vorschlag. Eine Markierung wird ersetzt.
- **Woran „eben gewischt“ hängt:** am Text, nicht am Aufrufer. Solange das Wischwort unverändert direkt vor dem Cursor steht, zeigt die Leiste die Lesarten und die Rücktaste nimmt das ganze Wort. Die Leiste wird auch ohne Taste neu gezeichnet (Einstellung, Vault), das beendet den Zustand nicht. Nach der Rücknahme bringt dasselbe Wischen die nächste Lesart, bis der Cursor die Stelle verlässt.
- **Feststelltaste:** das ganze Wort groß.
- **Editor lehnt ab:** Das Wort wird zuerst geschrieben, ein Leerzeichen hinter dem Cursor erst danach übernommen. Eine Lesart aus der Leiste wird nur eingesetzt, wenn der Editor das alte Wort gelöscht hat; lehnt er die Lesart danach ab, steht das alte Wort wieder da. Die Rücknahme setzt nichts ein, wenn der Editor das Löschen ablehnt (Regel aus #255; Befunde 1 bis 3 des Reviews).
- **Erstes Wischen:** Sobald eine Bewegung als Wischen gilt, baut der Vorhersage-Thread schon die Wortsuche für das Layout (am Desktop 50 bis 100 ms, einmal je Layout) und lässt das Netz einmal leer laufen. Das erste Wort kommt damit so schnell wie die späteren. Eine Taste, die vor der Antwort des Modells getippt wird, verwirft das Wischen (nichts landet an falscher Stelle); wie oft das am Gerät vorkommt, zeigt die Latenzmessung im Emulator (U).

Geprüft (R) mit `app/qa/render` `CheckSwipe`: der echte Dienst, die echte ausgelegte Tastatur, Touch-Ereignisse über die Tastenmitten, ein nachgestellter Editor. Elf Prüfungen: aus heißt unverändert; Tastenmitten in Modelleinheiten (QWERTZ, QWERTY, mit Umlautreihe); Wort mit Leerzeichen und Lesarten in der Leiste; Ersetzen und Zurückersetzen; Rücknahme und nächste Lesart; nach getipptem Wort, am Wortende, zwischen und vor Wörtern, vor und nach Satzzeichen, über einer Markierung; Tippen und Verrutschen schreiben weiter Buchstaben; geschützte Felder; Spur lebt und verblasst, abschaltbar; Feststelltaste; ein Editor, der Löschen oder Schreiben ablehnt (rot vor der Korrektur); Lernen aus der Leiste (nach einer gewählten und stehen gelassenen Lesart bringt dasselbe Wischen sie zuerst, hier „Halo“ statt „Hallo“, die auf denselben Tasten liegen). Jede Prüfung beginnt mit leerem Gelernten. Mit dem Modell der App (`SATZ_RENDER_SWIPE=1 -Dcheck.exact=true`, vorläufiges Modell `pathaug12`, 5a8ea93) bestehen alle elf auf QWERTZ und QWERTY, und das gelesene Wort stimmt: Spur, Tastenmitten, Netz und Wortsuche passen also in der echten Tastengeometrie zusammen. Mit einem Übungsmodell prüft der Lauf nur das Verhalten. Die bestehenden Eingabeprüfungen (`CheckSpacePunctuation`, `CheckSpaceBatch`, `CheckSymbolApostrophe`, `CheckEntryPrefix`, `CheckKeyNames`, `CheckCharakter`) laufen unverändert durch. Offen: Emulator (`typing`, `fast-typing` mit Schalter an und aus, Wischen über eingespielte Spuren) und das Telefon.

**Unabhängiges Review (08.12.2026, Stand 1b98c93, Kommentar im PR #267):** Schalter aus verhält sich in 11 gepaarten Touch-Fällen zeichengleich zu efd83cd (R); kein Lernen in geschützten Feldern (R/T); nichts von der Spur gespeichert oder geloggt (R/T); APIs passen zu minSdk 28 (K/T); Zählgedächtnis Format 3 wird von Format 4 ohne Abweichung gelesen (R). Befunde 1 bis 3 (Editor lehnt ab) sind behoben und geprüft, Befund 5 (Taste vor der Antwort) ist oben beschrieben und entschärft. Befund 4 (eine ältere App kann die Datei im Format 4 nicht lesen) ist entschärft: Solange kein Wort gewischt wurde, schreibt das Zählgedächtnis weiter Format 3, das die Versionen davor lesen (R: die Klasse von vor dem Wischtippen liest eine solche Datei ohne Abweichung); erst mit dem ersten gewischten Wort wird es Format 4. Wer gewischt hat und auf eine ältere Version zurückgeht, verliert dort die Anzeige des Gelernten; das kommt in die interne Release-Doku.

## Lernen (Zähler „gewischt“ vom Maintainer am 08.12.2026 freigegeben)

Der Maintainer hat am 08.12.2026 festgelegt, dass Swipe aus der Auswahl in der Leiste mitlernt. Vorgesehen, alles im Zählgedächtnis (`WordMemory`), abschaltbar mit `learn`, löschbar mit den gelernten Wörtern:

1. **Gewähltes zählt wie heute:** Tippt der Schreiber nach dem Wischen eine Alternative der Leiste an, zählt sie als „aus der Leiste gewählt“ (volles Gewicht, samt Wortpaar mit dem Wort davor). Das zuerst eingesetzte Wort zählt dann nicht.
2. **Gewischtes zählt vorsichtig (neuer Zähler `WordMemory.Origin.SWIPED`, Dateiformat 4 ab dem ersten gewischten Wort, davor weiter Format 3; ältere Dateien werden weiter gelesen):** Ein gewischtes Wort, das stehen bleibt, zählt unter einer eigenen Herkunft „gewischt“ mit halbem Gewicht. Halb, weil ein unbemerkt falsches Wischwort sonst sich selbst verstärkt. Ein zurückgenommenes Wort zählt nicht. Gewischte Wörter machen nie ein neues eigenes Wort: dafür muss ein Wort weiterhin zweimal getippt sein.
3. **Kontext:** Die Wortpaare, die dabei entstehen, sind der Hebel für Verwechslungen („uns“ gegen „und“): nach demselben Vorwort gewinnt künftig das gewählte Wort. Ein eigener Speicher für Verwechslungspaare entfällt deshalb.
4. **Später, nur mit eigener Messung und eigener Karte:** persönliche Wischlage je Taste (Zählwerte, wie weit bestätigte Spuren an der Tastenmitte vorbeigehen). Ob das etwas bringt, lässt sich an den Sitzungen des Datensatzes messen (erste Hälfte lernt, zweite prüft).

Spuren selbst werden nie gespeichert oder geloggt.

## Messplan

- **Daten:** FUTO swipe-1 `train` zum Trainieren, `dev` zum Entwickeln und Abstimmen, `test` (50.000 Spuren) bleibt ungelesen bis zur Schlussmessung. Rohdaten liegen nur lokal, im Repo stehen Kennzahlen und Werkzeuge (`app/swipe/`).
- **Replay (R):** Top-1 und Top-3 je Wortlänge, mit und ohne Satzkontext (die Daten enthalten die Sätze), A gegen B auf denselben Spuren, Latenz.
- **Deutsch:** FUTO swipe-5 enthält 5.199 echte deutsche Spuren (Layout `german` mit Umlautreihe 2.594, `qwertz` 1.402, `qwerty` 1.203), ungefiltert, mit dem Feld `distance` für die Güte der Spur. Sie dienen zum Entwickeln (Übertragung auf QWERTZ und die Umlautreihe, deutsches Lexikon, lange Wörter). Für die Schlussmessung auf Deutsch sind die deutschen Spuren aus den HeliBoard-Gestendaten vorgesehen (CC BY-SA 4.0, vom Maintainer am 08.12.2026 nur zum Messen freigegeben: nie im Repo, nie zum Trainieren; Format und Umfang noch nicht gesichtet). Reichen sie nicht, bleibt der geeichte Erzeuger synthetischer Spuren als schwächere, so ausgewiesene Aussage.
- **Gegen Gboard (E):** dieselben Spuren im Emulator in Satz und in Gboard eingespielt, Punkt für Punkt zu den aufgezeichneten Zeiten (`SwipeRunner` im Vergleichs-Harness, Tastenlage aus den Tasten des jeweiligen Tastaturfensters). Je Wort ein eigener Fall: der Satz davor wird als Text gesetzt, das Wort gewischt, gezählt wird das eingesetzte Wort, dazu die Vorschläge der Leiste. So hängt kein Fall von einem Fehler davor ab. Den Satz zieht `app/swipe/tools/gbswipe.py` mit festem Zufallskern, ausgewertet wird gepaart mit Vorzeichentest (`app/swipe/gb_analyze.py`). Entwickelt wird der Prüfstand mit Spuren aus `dev`; die Messung nimmt Spuren aus `test` (`gbswipe1`), auf Deutsch die HeliBoard-Spuren.
- **Abnahme (Vorschlag; die verbindliche Fassung steht unter „Schlussmessung: vorab festgelegt“):** Top-1 von Satz auf identischen Spuren mindestens so hoch wie Gboard, Toleranz 1 Prozentpunkt, Englisch und Deutsch getrennt; Tipp-Prüfungen (`typing`, `fast-typing`) unverändert; Latenz p95 unter 50 ms vom Abheben bis zum Wort.

## Erste Messung auf echten Spuren (08.12.2026, Stufe R)

Training auf FUTO swipe-1 `train` (924.879 Spuren), 12 Epochen, 541.761 Parameter, Werkzeuge auf Commit bf1c8fa. Gemessen mit `app/swipe/bench.py`: die Wortsuche der App (`SwipeDecoder`) über dem ganzen Satz-Lexikon, Wortgewicht nur die Worthäufigkeit, **ohne Satzkontext**. Das Gewicht der Worthäufigkeit ist auf denselben Daten gewählt, die Bestwerte sind also leicht geschönt. Ergebnisdateien: `app/everyday/results/swipe/`.

| Lauf | Englisch QWERTY, swipe-1 `dev` (n 53.373) Top-1 / Top-3 | Deutsch QWERTZ, swipe-5 (n 1.402) | Deutsch Umlautreihe, swipe-5 (n 2.594) | Englisch QWERTY, swipe-5 (n 28.267) |
|---|---|---|---|---|
| A, geometrisch (SHARK2-Art, erste 20.000 von `dev`, nicht gepaart) | 74,0 % / 85,3 % | – | – | – |
| B, Wegsicht | 89,9 % / 94,4 % | 59,6 % / 72,8 % | 33,4 % / 47,7 % | 80,0 % / 85,7 % |
| B, Zeitsicht | 89,7 % / 94,3 % | 61,6 % / 75,0 % | 34,2 % / 50,4 % | 79,9 % / 86,0 % |
| B, Wegsicht mit Verformung (gespiegelt, gestreckt, verschoben) | 89,3 % / 94,1 % | 67,8 % / 79,8 % | 52,0 % / 64,4 % | 79,4 % / 85,7 % |

- **A oder B:** B liegt 16 Punkte vor A. A bleibt nur Vergleichsbasis.
- **Weg- oder Zeitsicht:** auf sauberen Spuren gleich (0,2 Punkte), auf fremden Layouts hat die Zeitsicht ohne Verformung leichte Vorteile. Die Doppelbuchstaben-Hilfe senkt die Trefferquote der Tastenfolge (77,6 % statt 79,7 %) und entfällt.
- **Verformung** kostet auf QWERTY 0,6 Punkte und bringt auf anderen Layouts 8 bis 26 Punkte. Sie bleibt an.
- **Wo die Fehler liegen (Englisch):** 2,9 % der Zielwörter stehen nicht im Lexikon, weitere 0,6 % fehlen unter den 64 besten Kandidaten. Bei 6,6 % steht das richtige Wort unter den Kandidaten, aber nicht vorn. Das ist der Teil, den Satzkontext und ein besseres Netz holen können.
- **Deutsch ist die Baustelle:** auf demselben Layout (QWERTZ) liegen deutsche Wörter 13 Punkte unter englischen (67,8 % gegen 81,2 %), auf der Umlautreihe noch tiefer. swipe-5 ist ungefiltert und allein dadurch rund 10 Punkte schwerer als swipe-1. Das Netz kennt keine Buchstaben, nur Orte; die Lücke kommt also aus Lexikon und Wortgewicht (Beugungsformen, Umlaut-Zwillinge wie „schon“/„schön“ mit derselben Spur auf QWERTZ), aus langen Wörtern und aus dem Layout mit elf Tasten, das im Training fehlt.
- **Zeit:** Wortsuche im Median 0,05 bis 0,18 ms, p95 unter 1,2 ms (Desktop).

## Zweite Runde: 30 Epochen und gemischtes Training (08.12.2026, Stufe R)

swipe-5 ist nach Sitzungen geteilt (`tools/split.py`, keine Sitzung auf beiden Seiten): 26.184 Spuren aus 376 Sitzungen zum Training (darunter 2.635 deutsche), 30.355 aus 411 Sitzungen zum Messen (`swipe-5-dev`, darunter 2.564 deutsche). Alle Läufe Wegsicht mit Verformung, 30 Epochen, gemessen wie oben **ohne Satzkontext**, hier einheitlich beim Wortgewicht 0,75. Ergebnisdateien je Lauf unter `app/everyday/results/swipe/<lauf>/`. Die Zahlen der ersten Messung auf swipe-5 galten dem ganzen Satz und sind mit diesen nicht gepaart; `pathaug12` ist deshalb auf `swipe-5-dev` neu gemessen.

| Lauf (Top-1) | Englisch swipe-1 `dev` (n 53.373) | Deutsch QWERTZ (n 507) | Deutsch Umlautreihe (n 1.688) | Deutsch QWERTY (n 369) | Englisch QWERTY swipe-5 (n 15.149) | Englisch Clearflow (n 5.569) | Englisch Dvorak (n 1.966) |
|---|---|---|---|---|---|---|---|
| `pathaug12` (erste Runde, nur swipe-1) | 89,3 % | 67,6 % | 50,6 % | 77,2 % | 81,2 % | 9,9 % | 65,0 % |
| `aug30` (nur swipe-1, 30 Epochen) | 89,5 % | 60,0 % | 35,6 % | 69,9 % | 81,0 % | 9,8 % | 66,0 % |
| **`aug30mix`** (plus swipe-5-Training ×4) | **89,4 %** | **71,8 %** | **68,1 %** | **82,7 %** | **81,9 %** | **91,9 %** | **90,8 %** |
| `aug30mixw` (wie `aug30mix`, Breite 256, 2,1 Mio. Parameter) | 89,4 % | 70,8 % | 60,8 % | 78,9 % | 80,9 % | 91,0 % | 89,9 % |
| `warp30mix` (wie `aug30mix`, zusätzlich gedreht, geschert, umgekehrt) | 89,0 % | 73,2 % | 70,6 % | 82,9 % | 82,2 % | 29,7 % | 89,3 % |

- **Mischen ist der Hebel für Deutsch:** Die Umlautreihe steigt von 50,6 % auf 68,1 %, QWERTZ von 67,6 % auf 71,8 %. Längeres Training allein (`aug30`) macht fremde Layouts sogar schlechter.
- **Das Netz liest mit gemischtem Training wirklich das Layout:** Clearflow und Dvorak, die es vorher kaum lesen konnte, liegen bei 91 bis 92 %. Für Satz zählt das, weil die echten Tasten nicht genau wie die der Trainingsdaten liegen.
- **Breiter hilft nicht** (`aug30mixw`): gleiche Quote auf Englisch, schlechter auf Deutsch, viermal so groß.
- **Stärkere Verformung** (`warp30mix`) bringt auf Deutsch 1,4 bis 2,5 Punkte (QWERTZ 4 Wörter von 507, nicht belastbar; Umlautreihe 42 von 1.688, knapp), kostet auf Englisch 0,5 Punkte (bei n 53.373 belastbar) und bricht auf Clearflow ein.
- **Gewählt als Kandidat: `aug30mix`** (0,54 Mio. Parameter, 2,2 MB). Zuversicht, dass es der richtige der fünf Läufe ist: ca. 85 %. Offen bleibt, ob mehr Gewicht auf den deutschen Spuren noch etwas bringt (Lauf `aug30mixde`).
- **Wo Deutsch noch verliert (`aug30mix`, QWERTZ):** 5,5 % der Zielwörter stehen nicht im Lexikon, weitere 8,5 % fehlen unter den 64 besten Kandidaten (bei Englisch auf denselben ungefilterten Daten 6,4 %), bei 14 % steht das richtige Wort unter den Kandidaten, aber nicht vorn. Lange Wörter sind der schwächste Teil: ab 10 Tasten 50,5 %, davon 22 % nicht im Lexikon.
- **Einordnung:** swipe-5 ist ungefiltert. Englisch auf QWERTY liegt dort bei 81,9 % statt 89,4 % auf swipe-1. Der Abstand Deutsch zu Englisch auf gleicher Datenart ist damit rund 10 Punkte (QWERTZ), nicht 18.
- **Bonus je Taste des Worts** (`SwipeWords.KEYS`, gegen die Neigung zu kurzen Wörtern: ein häufiges kurzes Wort braucht nur einen Teil des Wegs, um zu passen, etwa „to“ für ein Wischen über „today“). Raster mit `aug30mix`, Wortgewicht 0,75, Bonus 0 → 1,5: Englisch swipe-1 `dev` 89,44 % → 90,35 % (Top-3 94,10 % → 94,83 %), Umlautreihe 68,1 % → 71,9 %, QWERTZ 71,8 % → 74,4 %, Deutsch QWERTY 82,7 % → 85,4 %, Englisch QWERTY swipe-5 81,9 % → 83,3 %. Der Gewinn wächst mit der Wortlänge (12 Tasten: 74,0 % → 76,6 %); Wörter mit zwei Tasten bleiben gleich (swipe-1 97,17 % → 97,24 %, swipe-5 86,64 % → 86,46 %); Wörter mit einer Taste verlieren, kommen in der App aber nicht als Wischen an. Eingebaut mit 1,5 (vorläufig): der Bestwert liegt am Rand des Rasters, ein weiteres Raster läuft, und endgültig wird der Wert zusammen mit dem Kontextgewicht im Replay mit Satzkontext gesetzt.
- **Fehlerbild Deutsch (`aug30mix`, Umlautreihe, n 1.688, `errors-de.json`):** richtig 68,1 %; nicht im Lexikon 5,7 %; gewähltes Wort liegt auf denselben Tasten 0,7 %; Ziel auf Rang 2 bis 3 9,2 %; Rang 4 bis 64 8,5 %; nicht unter den 64 besten 7,8 %. Rund 18 % sind also Reihenfolge (dort greifen Bonus und Satzkontext), 8 % liest das Netz nicht.
- **Güte der Spuren:** Nach dem Feld `distance` gedrittelt liegt Deutsch im besten Drittel bei 85,6 %, im schlechtesten bei 60,4 %; Englisch QWERTY bei 91,4 % und 81,4 %. Spuren ganz ohne `distance` (Deutsch 5,5 %, Englisch 8,1 %) liest kaum jemand (22,7 % und 20,4 %). Auf sauberen Spuren ist der Abstand Deutsch zu Englisch also rund 6 Punkte.
- **Saubere Linien am Desktop (`CheckSwipe`, 43 Wörter je Layout, nur als Anhalt):** Mit Bonus liest die App auf QWERTZ und QWERTY alle 20 Wörter der Emulatorstudie richtig, ohne Bonus auf QWERTZ „to“ für „today“ und „alles“ für „always“. Auffällig bleibt ein kurzes deutsches Wort: „da“ auf QWERTY wird mit Bonus „day“, weil das Netz dort mitten im Weg eine Taste meldet, über die der Finger nicht geht. Das Netz hat aus den überwiegend englischen Spuren auch Wortbilder gelernt, nicht nur Orte. Dagegen helfen mehr deutsche Spuren im Training (Lauf `aug30mixde`) und, falls nötig, künstliche Spuren deutscher Wörter als Zugabe.
- **Vorbehalt:** Die deutschen Sätze der beiden Hälften können dieselben Wörter enthalten, auch wenn keine Sitzung auf beiden Seiten liegt. Wie gut Deutsch auf fremden Daten ist, zeigt erst die Schlussmessung auf den zurückgehaltenen deutschen Spuren.

Noch offen aus dieser Runde: Satzkontext über den echten `Predictor` (`replay.py`).

## Dritte Runde: Bonus bis 4, mehr Gewicht auf Deutsch (08.12.2026, Stufe R)

Ohne Satzkontext, dieselben Entwicklungssets wie in der zweiten Runde (`results/swipe/aug30mix/bench-*-bonus2.json`, `results/swipe/aug30mixde/`).

| `aug30mix`, Kontextgewicht / Bonus | EN swipe-1 dev (n 53.373) | DE Umlautreihe (n 1.688) | DE QWERTZ (n 507) | DE QWERTY (n 369) | EN QWERTY swipe-5 (n 15.149) | 2 Tasten swipe-5 (n 4.873) |
|---|---|---|---|---|---|---|
| 0,75 / 1,5 (Stand der App) | 90,35 % | 71,9 % | 74,4 % | 85,4 % | 83,3 % | 86,5 % |
| 0,75 / 2,5 | 90,46 % | 73,9 % | 75,2 % | 85,6 % | 83,5 % | 86,1 % |
| 1,0 / 2,5 | 90,41 % | 74,9 % | 76,1 % | 85,9 % | 83,7 % | 85,7 % |
| 1,0 / 3,0 | 90,41 % | 75,4 % | 76,3 % | 85,9 % | 83,7 % | 85,2 % |
| 1,25 / 4,0 | 90,04 % | 75,7 % | 76,7 % | 86,5 % | 83,4 % | 82,6 % |

- **Bonus:** Englisch hat sein Optimum bei Bonus 2 bis 2,5 und Gewicht 0,75; Deutsch steigt mit beiden weiter, kurze Wörter (2 Tasten) verlieren dabei. Ein Kompromiss liegt bei Gewicht 1 und Bonus 2,5 bis 3: Englisch unverändert, Deutsch auf der Umlautreihe +3 Punkte gegenüber dem Stand der App. Festgelegt wird erst mit dem Replay im Satzkontext, weil der Kontext dieselben Fälle anders gewichtet.
- **`aug30mixde`** (deutsche swipe-5-Spuren zusätzlich zwölffach im Training): schlechter als `aug30mix`. Deutsch Umlautreihe 64,6 % gegen 68,1 % (Gewicht 0,75, ohne Bonus), QWERTZ 69,2 % gegen 71,8 %, „nicht unter den 64 besten“ 195 gegen 131 von 1.688; Englisch swipe-1 dev 89,4 % wie zuvor. Dieselben 2.635 deutschen Spuren öfter zu zeigen prägt sie ein, statt zu verallgemeinern. Verworfen; mehr deutsches Können braucht andere Spuren (künstliche Zugabe, Lauf `aug30mixsyn`) oder eine zweite Stimme, die keine Sprache kennt (nächster Abschnitt).

## Emulatorprüfung des Einbaus und geometrischer Zweitblick (08.12.2026)

**Emulator (E, Build 270f2c3 mit `aug30mix`, API 35, `results/swipe/emulator-270f2c3/`):**

- Mit ausgeschaltetem Schalter (Standard): `typing` in allen Stufen bestanden, `fast-typing` (Tippen mit 40, 30 und 20 ms, Rollover 35 ms, je 4 Läufe) ohne falsches Zeichen. Das Tippen ist vom Einbau nicht berührt.
- Mit eingeschaltetem Schalter: Der gewischte Satz „Das ist sehr gut“ steht mit Leerzeichen und Großbuchstabe, der Punkt nimmt den Platz des Leerzeichens. Danach brach die Studie ab: Die saubere Linie über „heute“ schrieb „Here“. Lesarten, Antwortzeiten und die 20 sauberen Wörter liegen deshalb aus diesem Lauf nicht vor (U).

**Ursache (R, in der Cloud nachgestellt mit `CheckSwipe -Dcheck.words=… -Dcheck.jitter=6`):** Für die saubere Linie über „heute“ liegen beim Netz „heute“ und „here“ fast gleichauf (Passung −4,37 gegen −4,26; „heure“, das kein gebräuchliches Wort ist, −1,51). Der Weg von u zurück nach e läuft über z, t und r, und das Netz meldet dort lieber r als t: Es hat an den überwiegend englischen Spuren auch Wortbilder gelernt. „Heute“ gewann am Desktop nur durch den Bonus je Taste, mit 0,8 Punkten Abstand (ln). Bis zu 6 ms ungleichmäßige Abstände zwischen den eingespielten Punkten verschieben die Passung um rund einen Punkt und kippten in einem von 18 Versuchen die Lesart; fünf Bildschirmgrößen und Tempo 0,4 bis 3 Pixel je ms taten das nicht. Im Emulator kamen die Punkte mit der Zeit ihrer Einspielung an, nicht mit der geplanten.

**Folgen:**

1. **Emulatorstudie:** `TypingTest.swipe` gibt jedem Punkt die Zeit mit, für die er gedacht ist, so wie ein Touchscreen seine Abtastungen meldet. Der Teil nach dem Punkt prüft Leerzeichen, Großbuchstabe, Lesarten, Ersetzen und Rücknahme mit dem Wort, das dasteht; welches Wort gelesen wurde, steht als `after_period` und `after_period_right` im Ergebnis, ebenso wie die 20 sauberen Wörter. Die Lesequalität wird damit weiter berichtet, hält aber die Prüfung des Einbaus nicht mehr an.
2. **Geometrischer Zweitblick (`SwipeDecoder.away`, `SwipeWords.SHAPE`):** Zur Wertung kommt der mittlere Abstand der Spur zur geraden Linie durch die Tastenmitten des Worts (beide an 64 Stellen gleichmäßig entlang des Wegs, in Tastenbreiten). Er kennt keine Sprache: „here“ wendet bei r, der Finger bei u, das sind im Mittel weit über eine Tastenbreite. Gefragt wird er für die 32 besten Wörter nach Passung, Kontext und Bonus; zurück kommen wie bisher höchstens 8. Das ist die Ortsspur von SHARK2 (Ansatz A) als zweite Stimme neben dem Netz. **Gewicht noch 0 (aus)**, bis das Replay im Satzkontext vorliegt (Raster ohne Kontext: Abschnitt „Vierte Runde“) (`bench.py … <W> <B> <S,S,…>`, `replay.py --shape`; `train.py --emit` schreibt dafür `<split>.trace` und `centres.tsv`).
3. **Anhalt auf sauberen Linien (R, Cloud, 39 Wörter mit ungleichmäßigen Zeitabständen, kein Ersatz für echte Spuren):** ohne Zweitblick drei falsch („today“ → „toy“, „da“ → „D“, einmal „heute“ → „Here“), mit Gewicht 2 bis 8 keines außer „schön“ → „schon“ (gleiche Tasten ohne Umlautreihe, das entscheidet der Kontext). Auf 3.000 künstlichen deutschen Spuren (`tools/synth.py`, nur zur Prüfung der Werkzeuge) steigt Top-1 mit Bonus 1,5 von 69,7 % auf 78,3 % bei Gewicht 8. Künstliche Spuren sind aus Tastenmitten gebaut und bevorzugen die Geometrie; ob und mit welchem Gewicht der Zweitblick auf echten Spuren hilft, zeigt erst das Raster am PC.

## Vierte Runde: Satzkontext, künstliche Spuren, Raster des Zweitblicks (08.12.2026, Stufe R)

**Replay im Satzkontext** (`replay.py`, die Wörter davor gehen wie in der Tastatur durch `Predictor.context` mit `context.onnx`; Modell `aug30mix`, Commit 3876a50, `results/swipe/aug30mix/replay-*.json`). Top-1, in Klammern Top-3, Kontextgewicht 0,75:

| Bonus je Taste | EN swipe-1 dev (jede zweite Spur, n 26.686) | DE Umlautreihe (n 1.688) | DE QWERTZ (n 507) | DE QWERTY (n 369) | EN QWERTY swipe-5 (n 15.149) | bis 3 Tasten EN / DE (swipe-5) |
|---|---|---|---|---|---|---|
| 0 | 90,5 % (94,6 %) | 70,9 % (79,7 %) | 75,7 % | 83,5 % | 84,2 % | 93,4 % / 87,8 % |
| 1,5 | 91,3 % (95,1 %) | 75,1 % (83,1 %) | 77,3 % | 86,2 % | 85,3 % | 93,6 % / 88,2 % |
| 2,5 | 91,5 % (95,3 %) | 76,7 % (84,0 %) | 78,7 % | 86,5 % | 85,6 % | 93,5 % / 88,1 % |
| 4 (nur swipe-5) | | 76,7 % (84,2 %) | 78,5 % | 86,2 % | 85,5 % | 93,0 % / 87,6 % |

- **Festgelegt: Kontextgewicht 0,75, Bonus 2,5** (`SwipeWords.CONTEXT`, `KEYS`). Englisch hat dort sein Maximum (Gewicht 1: 91,3 %, Gewicht 0,5 gleichauf), Deutsch liegt mit Gewicht 1 um 0,5 Punkte höher (77,2 %), das ist bei n 1.688 Rauschen. Kurze Wörter lesen sich mit Bonus 2,5 wie ohne; Bonus 4 kostet dort.
- **Was der Satzkontext bringt** (gleiches Modell, Gewicht 0,75, Bonus 1,5, gegen die Messung ohne Kontext): Englisch +1,0 Punkte, Umlautreihe +3,2, QWERTZ +3,0.
- **Erstes Wort eines Satzes** (kein Kontext davor): Englisch 88,7 %, Deutsch 76,5 % (n 277), also nicht schlechter als mitten im Satz auf Deutsch (78,8 %).
- **Zeit** je Wischen in der Wortsuche samt Wertung (Desktop): Median 0,05 ms, p95 0,34 ms (swipe-1) und unter 0,8 ms (swipe-5).
- **Die früheren Läufe im Satzkontext:** `pathaug12` und `path12` erreichen auf swipe-1 dev ebenfalls 91,5 % (Bonus 1,5), liegen aber auf Deutsch klar darunter (Umlautreihe 65,5 % auf dem ungeteilten swipe-5). `aug30mix` bleibt der Kandidat.

**Künstliche deutsche Spuren als Zugabe (`aug30mixsyn`, 200.000 Spuren aus `tools/synth.py`):** im Rahmen des Rauschens neutral. Umlautreihe 72,3 % gegen 71,9 %, QWERTZ 73,4 % gegen 74,4 %, Deutsch auf QWERTY 86,5 % gegen 85,4 %, Englisch 90,3 % gegen 90,4 % (ohne Satzkontext, Gewicht 0,75, Bonus 1,5). Die künstlichen Wege sind gerader als echte (Weg über Luftlinie im Median 0,95 gegen 1,05). Nicht weiter verfolgt; der größere Lauf mit 600.000 Spuren wurde nicht gestartet.

**Geometrischer Zweitblick auf echten Spuren** (ohne Satzkontext, Gewicht 1, Bonus 2,5; `bench-*-shape.json` linear, `…-shape2.json` quadriert):

| Gewicht S (linear) | EN swipe-1 dev | DE Umlautreihe | DE QWERTZ | DE QWERTY | EN QWERTY swipe-5 | 2 Tasten swipe-1 / swipe-5 |
|---|---|---|---|---|---|---|
| 0 | 90,41 % | 74,9 % | 76,1 % | 85,9 % | 83,7 % | 97,3 % / 85,7 % |
| 2 | 90,66 % | 76,2 % | 76,1 % | 87,3 % | 84,2 % | 97,1 % / 87,1 % |
| 3 | 90,71 % | 76,8 % | 76,5 % | 87,8 % | 84,3 % | 97,1 % / 87,4 % |
| 4 | 90,70 % | 77,1 % | 76,5 % | 87,8 % | 84,5 % | 96,9 % / 87,5 % |
| 6 | 90,60 % | 76,9 % | 77,5 % | 88,4 % | 84,5 % | 96,6 % / 87,7 % |
| 12 | 90,09 % | 76,3 % | 77,3 % | 87,8 % | 84,1 % | 96,0 % / 87,2 % |

- Der Zweitblick hilft Deutsch um rund 2 Punkte und Englisch um 0,3; alle swipe-5-Spuren zusammen gewinnen 1,7 Punkte (77,1 % → 78,8 % bei S 4). Der Gewinn ist bei beiden Kontextgewichten und allen Boni gleichgerichtet. Quadriert ist das Bild dasselbe mit Maximum bei S 1 bis 2 und früherem Abfall.
- Kosten: Wörter mit zwei Tasten verlieren auf swipe-1 mit S 4 0,4 Punkte (auf swipe-5 gewinnen sie 1,8). Ab S 8 linear wird alles schlechter.
- Festgelegt wird S mit dem Replay im Satzkontext (S 0, S 4 linear, S 1 quadriert laufen).

## Erster Probelauf gegen Gboard (08.12.2026, Probe, keine Schlussmessung)

Vom Maintainer am 08.12. freigegeben. Zweck: läuft der Prüfstand, und wo steht Satz ungefähr. Ergebnisse in `results/swipe/gboard-trial/` (nur Zählwerte; Spuren und Rohprotokolle bleiben lokal).

- **Sets:** `trial-en` 304 gewischte Wörter ganzer Sätze aus swipe-1 dev (Englisch, QWERTY, SHA-256 ec536c0e…a0db), `trial-de` 305 aus der Entwicklungshälfte von swipe-5 (Deutsch, QWERTZ, SHA-256 76081491…7dc3). Beides Entwicklungsdaten, auf denen auch Gewicht und Bonus gewählt wurden; die zurückgehaltenen Sets bleiben zu.
- **Gboard (E):** Version 17.2 ohne Konto im Emulator (API 35), Sprache jeweils nur English (US) QWERTY bzw. nur Deutsch QWERTZ, Gelerntes vor jedem Lauf gelöscht. `SwipeRunner` spielt jede Spur mit den Zeiten der Aufnahme ein: verspätete Punkte im Median 0 bis 1 ms, p95 13 ms (Englisch) und 7 ms (Deutsch), 5 Spuren mit mehr als 20 ms. Antwort von Gboard im Median 28 ms und 14 ms, p95 51 ms und 24 ms.
- **Satz (R):** dieselben Spuren als Desktop-Replay im Satzkontext (`aug30mix`, Commit 3876a50, Kontextgewicht 0,75, Bonus 1,5, ohne Zweitblick). **Das ist nicht dieselbe Bedingung wie bei Gboard**; Satz im selben Emulator folgt.

| | n | Gboard richtig | Satz richtig | nur Gboard / nur Satz | richtiges Wort unter den ersten drei: Gboard / Satz |
|---|---|---|---|---|---|
| Englisch | 304 | 86,2 % | 86,5 % | 13 / 14 (p 1,0) | 280 / 282 |
| Deutsch QWERTZ | 305 | 82,6 % | 75,1 % | 39 / 16 (p 0,003) | 284 / 253 |

- **Englisch liegt gleichauf, Deutsch 7,5 Punkte zurück.** Bei Gboard zählt als „unter den ersten drei“, was in seiner Leiste steht (die liefert Beschriftungen doppelt und einige Knöpfe; geprüft wird nur, ob das Wort vorkommt).
- **Wo Deutsch fehlt (Satz, nach Tastenzahl des Zielworts):** bis 3 Tasten 86,6 % (n 97), 4 bis 6 83,0 % (n 106), 7 bis 9 69,8 % (n 53), 10 und mehr 40,8 % (n 49). Von den 49 langen Wörtern stehen 16 nicht im Lexikon: zusammengesetzte Wörter, die Gboard offenbar bilden kann. Das allein sind 5 Punkte der Lücke.
- Die Spalte `satz_nothing` der gepaarten Dateien zählt beim Desktop-Replay nur die falsch gelesenen ersten Wörter eines Satzes (der Replay-Datensatz kennt keinen geschriebenen Text); Satz hat dort nicht „nichts eingesetzt“.

**Folgerung:** Der Prüfstand trägt. Für Deutsch reichen Gewichte und Zweitblick nicht (zusammen etwa 2 bis 4 Punkte); der größte einzelne Hebel sind zusammengesetzte Wörter außerhalb des Lexikons.

## Fünfte Runde: Zweitblick im Satzkontext, Gewichte festgelegt (08.12.2026, Stufe R)

Replay im Satzkontext mit `aug30mix`, Bonus 2,5 (`results/swipe/aug30mix/replay-*-b2.5-s*.json`, Commit 6b66f41; Randprüfung `…-s4-w125.json`). Top-1 in Prozent, je Zelle Kontextgewicht 0,75 / 1:

| Gruppe | n | ohne Zweitblick | S 3 | S 4 | S 1 quadriert |
|---|---|---|---|---|---|
| Englisch swipe-1 dev | 26.686 | 91,5 / 91,2 | 91,8 / 91,7 | 91,8 / 91,7 | 91,8 / 91,6 |
| Englisch swipe-5 QWERTY | 15.149 | 85,6 / 85,5 | 86,1 / 86,1 | 86,1 / 86,2 | 86,0 / 86,0 |
| Deutsch Umlautreihe | 1.688 | 76,7 / 77,2 | 78,2 / 79,4 | 78,2 / 79,7 | 78,1 / 79,1 |
| Deutsch QWERTZ | 507 | 78,7 / 78,7 | 79,7 / 80,9 | 80,3 / 81,3 | 79,7 / 81,3 |
| Deutsch QWERTY | 369 | 86,5 / 87,0 | 88,1 / 88,6 | 88,3 / 88,3 | 88,3 / 88,6 |
| bis 3 Tasten, Englisch swipe-1 | 10.127 | 96,5 / 96,5 | 96,5 / 96,7 | 96,5 / 96,6 | 96,5 / 96,6 |
| bis 3 Tasten, Deutsch | 816 | 88,1 / 88,8 | 89,2 / 90,8 | 89,2 / 91,3 | 88,8 / 90,4 |
| erstes Wort, Deutsch | 277 | 76,5 / 76,5 | 79,4 / 80,9 | 79,4 / 80,5 | 79,4 / 79,8 |

- Der Zweitblick hilft in jeder Gruppe, im Satzkontext deutlicher als ohne. Die drei Formen liegen im Rauschen beieinander, S 4 linear knapp vorn.
- Mit Zweitblick darf der Kontext voll zählen: Gewicht 1 bringt Deutsch 1 bis 1,5 Punkte über 0,75, Englisch bleibt innerhalb von 0,1 Punkten (swipe-1 −0,1, swipe-5 +0,1). Gewicht 1,25 ist gleich oder minimal schlechter (Englisch swipe-1 91,6, Umlautreihe 79,5), 0,5 überall schlechter: 1 liegt nicht am Rand des Rasters.
- Kurze Wörter leiden nicht. Die Wertung kostet im Median 0,01 bis 0,03 ms mehr.
- **Festgelegt: `CONTEXT` 1, `KEYS` 2,5, `SHAPE` 4 linear** (Commit 6c7a921). Gegenüber der vierten Runde (0,75 / 2,5 / ohne): Deutsch Umlautreihe 76,7 → 79,7 %, QWERTZ 78,7 → 81,3 %, Englisch swipe-1 91,5 → 91,7 %, swipe-5 QWERTY 85,6 → 86,2 %.

## Emulator: Einbau und Satz gegen Gboard auf denselben Spuren (08.12.2026, Stufe E, Build 6c7a921)

- **Einbau (API 35, `results/swipe/emulator-6c7a921/`):** Die Wischstudie besteht alle zehn Prüfungen. Nach dem Punkt steht „Heute“ (im ersten Lauf „Here“). Saubere Wörter 19 von 20 (verfehlt „schön“ als „Schon“: dieselben Tasten ohne Umlautreihe). Antwortzeit p50 0 ms, p95 15 ms (28 Messungen). Schnelles Tippen mit Schalter an 16 Läufe ohne Fehler, `typing` mit Schalter aus 34 von 34.
- **Satz gegen Gboard (`results/swipe/gboard-trial/paired-*-e.json`):** derselbe Emulator, dieselben Probesätze und Spuren wie im ersten Probelauf, Satz mit geleertem Gelerntem, Sprachen „Englisch und Deutsch“ (Gboard lief je einsprachig). Probe auf Entwicklungsdaten, keine Schlussmessung.

| | n | Gboard richtig | Satz richtig | nur Gboard / nur Satz | unter den ersten drei: Gboard / Satz |
|---|---|---|---|---|---|
| Englisch | 304 | 86,2 % | 86,5 % | 13 / 14 (p 1,0) | 280 / 283 |
| Deutsch QWERTZ | 305 | 82,6 % | 78,0 % | 31 / 17 (p 0,06) | 284 / 268 |

- Antwort vom Loslassen bis zum Text: Satz Median 7 und 8 ms, p95 11 und 14 ms (Englisch, Deutsch); Gboard 28 und 14 ms, p95 51 und 24 ms. Verspätete eingespielte Punkte p95 8 und 5 ms.
- **Bei 5 der 609 Wischer setzte Satz nichts ein** (3 englische von 0,5 bis 1,1 s, 2 deutsche mit sehr langen Spuren von 5,8 und 13,3 s). Gboard setzt immer etwas ein. Ursache wird untersucht (Vermutung: Zweitzeichen-Auswahl öffnet sich, wenn der Finger am Anfang ruht).
- **Wo Deutsch fehlt (`k1-k2-de.json`):** Satz richtig 238 (davon Gboard falsch 17). Wort nicht in der Wortliste des Wischens 22 (Gboard schreibt 11 davon richtig), in Satz' Leiste auf Platz 2 bis 3: 30 (Gboard richtig 16), sonst falsch 15 (Gboard richtig 4). Nach Tasten: bis 3 Tasten Satz 87 / Gboard 88 von 97, 4 bis 6: 90 / 89 von 106, 7 bis 9: 39 / 42 von 53, 10 und mehr: 22 / 33 von 49. Der Rückstand liegt fast ganz bei langen Wörtern und dort zur Hälfte bei Wörtern, die beim Wischen nicht zur Wahl standen.

**Ursache der fehlenden Wörter.** `SwipeWords` ließ nur Wörter mit Gewicht aus der Häufigkeitsliste zu (`prior > 0`). Das Lexikon kennt aber 52.948 weitere Wörter nur aus seinen Sätzen (`base > 0`), darunter alle 1.669 Wörter mit ß: die Häufigkeitsliste (wordfreq) schreibt jedes ß als ss, „außerdem“ steht dort als „ausserdem“. Satz wischte deshalb „Ausserdem“ und „weissen“, und viele zusammengesetzte Wörter („Fußballtraining“, „Hausschlüssel“) standen nicht zur Wahl. Beim Tippen zählen beide Gewichte; dort gewinnt meist die Form mit ß, die ss-Form erscheint gelegentlich als Vorschlag (R, Stichprobe von 16 Wortanfängen).

Von den 136 deutschen Zielwörtern in swipe-5 dev, die beim Wischen nicht zur Wahl standen (140 Wischer), sind 22 Wörter mit ß, 37 aus zwei Lexikonwörtern zusammensetzbar (21 Nomen + Nomen, 4 mit Fugen-s, 2 mit anderer Fuge, 9 Wort + Nomen, 1 mit kurzem Teil), 5 aus drei Teilen, 8 gebeugte Formen, der Rest Namen und seltene Formen.

**Folge (Commit f1843bd, alles noch aus, zum Messen schaltbar):**

- `SwipeWords.WIDE`: auch die Wörter aus den Sätzen nehmen teil. Wo das Lexikon ein Wort mit ß und mit ss führt, zählen beide als eines, gezeigt in der Schreibung, die in den Sätzen mindestens dreimal häufiger ist („außerdem“, aber „dass“); näher beieinander bleiben beide („Maße“, „Masse“).
- Zusammengesetzte Nomen (`SwipeDecoder.Joined`, `SwipeWords.JOIN`): Die Wortsuche folgt neben den Reihen der Wortliste auch Reihen, die ein Wort beenden und mit einem zweiten weitergehen, direkt oder mit Fugen-s, mit geteilter Taste an der Naht („Zahnarzt“ + „Termin“). Beide Teile sind Nomen des Lexikons ab vier Buchstaben. Sie laufen in einer eigenen Suche neben der Wortliste: was die Wortsuche in der Liste findet, bleibt bis auf die letzte Stelle gleich (`SwipeJoinCheck`). Ein zusammengesetztes Wort bekommt statt eines Kontextanteils den festen Wert `JOIN`, dazu die Anteile seiner Teile (`JOIN_PARTS`), und steht nur mit Vorsprung `JOIN_LEAD` vorn. Die Recherche (Projektablage `swipe/recherche-komposita.md`) stützt den Weg mit 75 %: keine der offenen Wischtastaturen setzt Wörter zusammen, Google beschreibt es nur fürs Tippen; nur als Rückfall, mit Mindestlängen und Strafwert, und gegen falsche Zusammensetzungen bilanziert.
- Eine Probe mit 87 erdachten Alltagswörtern, die der Wortliste des Wischens fehlten („Zahnarzttermin“, „Kinoabend“, „Hausschlüssel“), auf künstlichen Spuren (nur zur Werkzeugprüfung, keine Messung): mit `WIDE` stehen 28 % richtig vorn, mit zusammengesetzten Nomen 44 %. Ohne Begrenzung entstehen viele falsche Zusammensetzungen aus Namen und kurzen Wörtern; die Gewichte werden deshalb auf den Entwicklungsdaten gewählt und die falschen mitgezählt.

## Sechste Runde: breitere Wortliste, zusammengesetzte Nomen, Wischer ohne Ergebnis (08.12.2026, Stufe R, Commit f1843bd)

Replays im Satzkontext mit den festgelegten Gewichten (Kontext 1, Bonus 2,5, Zweitblick 4), Ergebnisse `results/swipe/aug30mix/replay-*-wide0|wide1*.json` und `results/swipe/gboard-trial/paired-*-wide*.json`. Richtig vorn / unter den ersten drei:

| | Englisch swipe-1 dev (n 26.686) | Englisch swipe-5 QWERTY (15.149) | Deutsch Umlautreihe (1.688) | Deutsch QWERTZ (507) | Deutsch QWERTY (369) | Deutsch ab 10 Tasten |
|---|---|---|---|---|---|---|
| nur Häufigkeitsliste | 91,7 % / 95,4 % | 86,2 % | 79,7 % / 85,4 % | 81,3 % / 86,6 % | 88,3 % | 62,1 % / 65,1 % |
| `WIDE` | 91,8 % / 95,5 % | 86,3 % | 80,1 % / 86,0 % | 82,1 % / 87,6 % | 88,1 % | 62,4 % / 65,7 % |
| `WIDE` + Nomen (`JOIN` −14, Teile 1, erstes Wort beliebig) | 91,8 % | 86,3 % | 80,3 % / 86,3 % | 82,5 % / 88,2 % | 88,3 % / 94,6 % | 63,9 % / 67,4 % |

- **`WIDE` ist an (Commit c6c08d9).** Deutsch gewinnt 0,4 bis 0,8 Punkte, Englisch 0,1; die eine Gruppe mit Verlust (QWERTY, n 369) verliert ein Wort. Wörter mit ß werden richtig geschrieben. Auf den Probesätzen (Replay gegen Gboards Emulatorlauf, n 305): 242 → 245 richtig (Gboard 252), von den 22 Wörtern, die vorher nicht zur Wahl standen, 4 richtig.
- **Zusammengesetzte Nomen an erster Stelle bringen wenig und kosten Vertrauen.** Im ganzen Raster (`JOIN` −18 bis −2, Teile 0 bis 2, Vorsprung 0 und 3, erstes Wort Nomen oder beliebig) lag der beste Stand bei den Zahlen oben: Deutsch +0,2 bis +0,4 Punkte vorn, ab 10 Tasten +1,5, Probesätze 247 richtig. Dafür stand in swipe-1 dev 19-mal ein zusammengesetztes Wort vorn, 2-mal zu Recht, in den deutschen Gruppen 18-mal, 6-mal zu Recht. Die falschen fallen fast nur auf Wischer, die ohnehin falsch gelesen wurden (die englischen Summen ändern sich nicht), aber sie schreiben Wörter, die es nicht gibt („Apothekemodell“, „Foldküste“). Großzügigere Werte (−6, −2) mehren nur die falschen (bis 386). Eine falsche Einsetzung wiegt schwerer als ein verpasster Vorschlag: ein zusammengesetztes Nomen soll deshalb nur in der Leiste stehen, nie vorn (`JOIN_LEAD` unendlich). Diese Variante wird gemessen.
- **Rechenzeit:** Wortsuche samt Wertung Median 0,23 ms, p95 0,49 ms (swipe-1 dev), mit Nomen 0,28 und 0,88 ms. Der PC maß für denselben Stand ohne `WIDE` rund das 3,5-Fache eines früheren Laufs. Die Gegenprobe (beide Stände abwechselnd, je allein) zeigt gleiche Zeiten: Median 0,227 ms, p95 0,48 ms alt wie neu. Der frühere Wert von 0,065 ms war ein Messfehler des Replays: es maß bei mehreren Kontextgewichten nur den letzten, warmen Aufruf je Wischer. Es misst jetzt den ersten.
- **Wischer ohne Ergebnis (5 von 609 im Emulator):** Die drei englischen begannen im Rand neben „a“ (0,2 bis 0,5 Tastenbreiten links der Taste; die mittlere Reihe ist um eine halbe Taste eingerückt), dort lag keine Taste. Behoben (Commit 46b0d50): mit Schalter an reicht der Rand die Berührung an die Nachbartaste weiter, die daraus nur einen Wischer macht, nie einen Buchstaben oder die Zweitzeichen-Auswahl (R, `CheckSwipe.aSwipeMayBeginBesideTheMiddleRow`; die Emulatorstudie wischt jetzt auch aus dem Rand). Die zwei deutschen ruhten über 400 ms auf der ersten Taste: die Zweitzeichen-Auswahl geht auf und der Wischer endet. Das bleibt so (Tastatur-Bedienung, nur mit Freigabe zu ändern).

**Vertipper in der Leiste.** Die Listen des Lexikons enthalten, was Menschen schreiben, also auch Vertipper („vieleicht“, „immmer“, „tommorow“), mit `WIDE` mehr davon. Ein Vertipper liegt fast auf denselben Tasten wie sein Wort und steht deshalb nach jedem Wischer dieses Wortes unter den Lesarten: nach „vielleicht“ bot die Leiste „vieleicht, vielleich, villeicht“, nach „immer“ „inner, immmer, imner“. Das kostet Plätze unter den ersten drei, dort liegt Satz weiter hinter Gboard als vorn (Probesätze Deutsch 268 gegen 284). `SwipeWords.LAPSE` (gebaut, aus, wird gemessen): eine Lesart rückt hinter die anderen, wenn eine andere Lesart im Lexikon mindestens `LAPSE`-mal so üblich ist und einen Vertipper entfernt liegt (ein Buchstabe mehr, weniger, anders oder zwei vertauscht; Umlaute, ß und Apostrophe beiseite). Eine Änderung in den letzten zwei Buchstaben, die eine Endung sein kann („dankte“ neben „danke“, „thee“ neben „the“), zählt nicht. Die erste Lesart bleibt, nichts fällt weg; es ändert sich nur die Reihenfolge der Leiste. Das Replay zählt, wie oft das gemeinte Wort dadurch unter die ersten drei kommt und wie oft es herausfällt.

## Siebte Runde: Leiste aufräumen, Nomen nur in der Leiste, deutsche Fehler nach Art (08.12.2026, Stufe R, Commit f02e4c5)

Ergebnisse `results/swipe/aug30mix/replay-*-n.json`, `results/swipe/gboard-trial/*-n.json`. Basis mit `WIDE`: unter den ersten drei 95,48 % (swipe-1 dev), 90,17 % (Englisch swipe-5), Deutsch 86,02 % / 87,57 % / 94,04 % (Umlautreihe, QWERTZ, QWERTY).

- **Vertipper-Lesarten nach hinten (`LAPSE`) bleibt aus.** In allen 14 Einstellungen (Faktor 30 bis 1000, ab 1, 4 oder 5 Buchstaben, Endungen geschont oder nicht) fallen in swipe-1 dev mehr gemeinte Wörter aus den ersten drei, als hineinkommen: beim Faktor 100 ab 5 Buchstaben 6 hinein, 36 heraus, beim Faktor 1000 noch 1 gegen 6. Deutsch gewinnt höchstens zwei Wischer. Heraus fallen fast nur seltene Namen und Fremdwörter neben einem üblichen Wort („polder“ neben „polar“, „collège“), also genau die Wörter, die nur über die Leiste erreichbar sind. Die Leiste sähe sauberer aus, messbar besser wird sie nicht. Sauberer wäre ein Lexikon ohne Vertipper; das ist eine Aufgabe für die Wortliste, nicht für das Wischen.
- **Gedehnte Schreibungen stehen nicht mehr zur Wahl** (Commit d7fafaf): 117 Wörter der Listen haben einen Buchstaben viermal in Folge („nooooo“, „hmmmm“), weitere kurze dreimal („waaas“). Ein Wischer kann sie vom schlichten Wort nicht unterscheiden. Lange Wörter mit drei gleichen Buchstaben bleiben („Schritttempo“).
- **Zusammengesetzte Nomen bleiben aus, auch in der Leiste.** Nie vorn, nur als Vorschlag (`JOIN` −14 bis −2, Teile 1): Deutsch unter den ersten drei +0,2 bis +0,8 Punkte, ab 10 Tasten +2, Probesätze 265 → 268 (Gboard 284). Dafür stand in swipe-1 dev bei 590 Wischern ein falsches zusammengesetztes Wort unter den ersten drei, bei 9 ein richtiges; in swipe-5 dev 1.296 gegen 16 („Teammathe“, „Jacksaft“, „Turnieraffen“). Die Wortsuche wird dabei 20 bis 30 % langsamer. Der Nutzen liegt bei 0,03 % der Wischer, der sichtbare Unsinn bei 2 %. Der Weg ist damit gemessen und verworfen; fehlende zusammengesetzte Wörter gehören ins Lexikon.
- **Wo Deutsch noch falsch liest (Probesätze, n 305, 60 falsch, Gboard davon 27 richtig):** englisches Wort statt des deutschen 14 (Gboard 6 richtig; „Wahl“ als „wall“, „Anzahl“ als „actual“), anderes deutsches Wort 19 (10), gemeintes Wort fehlt in der Wortliste 17 (8), andere Form desselben Wortes 6 (1), Name 3 (1), Vertipper 1 (1). Gboard lief dabei nur mit Deutsch, Satz mit beiden Sprachen.

Der Code beider verworfenen Versuche (zusammengesetzte Nomen in `SwipeDecoder` und `SwipeWords`, `LAPSE`, die Replay-Schalter dazu) ist nach der Messung wieder entfernt; er steht in den Commits f1843bd, c6c08d9 und 8e000bf, die Ergebnisdateien nennen ihren Commit. Die Wortsuche ist damit wieder die von 6c7a921.

**Sprache des Satzes (`SwipeWords.LANGUAGE`, gebaut in 8e000bf, aus, wird gemessen).** Das Netz neigt zu englischen Wortformen, und viele deutsche und englische Wörter liegen auf denselben Tasten („Wahl“, „wall“: das h liegt auf dem Weg von a nach l). Mit beiden Sprachen bekommt ein Wort `LANGUAGE` mal ln davon, wie gut sein englischer Anteil (lang.share) zu den letzten `LANGUAGE_WORDS` Wörtern des Satzes passt, mindestens `LANGUAGE_FLOOR`: ein Wort der anderen Sprache bleibt möglich, wie in einem gemischten Satz. Am Satzanfang wirkt nichts, eigene Wörter des Nutzers passen in jeden Satz. Saubere Wischer durch gemischte Sätze („Das Meeting war nice“, „Ich finde den Song cool“) lesen mit Gewicht 1,5 wie ohne (R, `CheckSwipe`, künstliche Spuren). Übernommen wird nach vorab festgelegter Regel: unter den Einstellungen, bei denen Englisch höchstens 0,05 Punkte verliert, die mit dem höchsten deutschen Anteil richtig, und nur bei mindestens 0,3 Punkten Gewinn.

**Gleiche Bedingungen für den Vergleich.** Satz liest immer mit beiden Sprachen (oder nur Englisch), Gboard lief bisher je einsprachig. Der Emulatorlauf nimmt Gboard deshalb zusätzlich mit beiden Sprachen auf (mehrsprachiges Tippen), auf denselben Spuren. Berichtet werden beide Bedingungen.

## Achte Runde: die Sprache des Textes davor (08.12.2026, Stufe R, Basis 8e000bf, übernommen in 6369f34)

Ergebnisse `results/swipe/aug30mix/replay-*-o.json`, `results/swipe/gboard-trial/*-o.json`. Richtig vorn / unter den ersten drei; Deutsch zusammen sind die drei deutschen Gruppen aus swipe-5 dev (n 2.564):

| `LANGUAGE` (Untergrenze 0,1, fünf Wörter) | Englisch swipe-1 dev | Englisch swipe-5 QWERTY | Deutsch zusammen |
|---|---|---|---|
| 0 | 91,76 % / 95,49 % | 86,26 % / 90,18 % | 81,67 % / 87,48 % |
| 0,5 | 91,82 % | 86,40 % | 81,67 % / 87,56 % |
| 1 | 91,85 % | 86,47 % | 81,98 % / 87,64 % |
| 1,5 | 91,86 % | 86,51 % | 82,14 % / 87,75 % |
| 2 | 91,89 % / 95,56 % | 86,50 % / 90,36 % | 82,25 % / 87,91 % |
| **3** | 91,88 % / 95,58 % | 86,51 % / 90,38 % | **82,49 % / 87,91 %** |

- Untergrenze 0,03 statt 0,1 ändert ab Gewicht 1 nichts, drei oder acht Wörter statt fünf liegen bei Gewicht 1,5 gleichauf (82,22 % und 82,18 %). Die Rechenzeit bleibt gleich (Median 0,27 ms, p95 0,60 ms je Wischer).
- Der Gewinn liegt wie gedacht bei Wörtern mit Wörtern davor: Deutsch 81,68 % → 82,60 % (n 2.287), Englisch 92,06 % → 92,20 % (n 24.065). Am Satzanfang ändert sich im Replay nichts (dort steht nichts davor).
- **Übernommen nach der vorab festgelegten Regel:** kein Verlust in Englisch bei allen zwölf Einstellungen, höchster deutscher Anteil bei Gewicht 3, Gewinn 0,82 Punkte (Schwelle 0,3). 3 ist der Rand des Rasters; der deutsche Anteil steigt bis dahin, größere Werte und eine höhere Untergrenze werden nachgemessen.
- Probesätze im Replay gegen Gboards Emulatorlauf (Richtwert): Deutsch 245 → 247 richtig (Gboard 252, nur Satz 21, nur Gboard 26, p 0,56), Englisch 265 → 266 (Gboard 262).
- **Gemischte Sätze (Probe, keine Messung):** 30 deutsche Sätze mit englischen Wörtern („Das Meeting war nice“, „Schick mir bitte die Files“), saubere Wischer mit ungleichmäßigen Zeitabständen, zwei Durchgänge, 146 Wörter: mit Gewicht 3 lesen 143 und 141 richtig, ohne 143 und 143. Anders liest ein Wort („shoppen“ als „Spuren“). Echte Spuren gemischter Sätze gibt es nicht; das Risiko bleibt, dass ein englisches Wort in einem deutschen Satz bei unsauberem Wischen eher als deutsches gelesen wird. Was der Nutzer wiederholt schreibt, lernt das Zählgedächtnis wie bisher.
- **Über das Satzende hinweg (Commit 4fceee5, Stufe R für den Aufbau, T für den Nutzen):** Die Tastatur gibt den Text vor dem Cursor mit (96 Zeichen, nichts davon wird behalten), die letzten fünf Wörter zählen auch, wenn sie im Satz davor stehen. Nach „Das ist wirklich sehr gut.“ liest der Wischer über w, a und l als „Wal“, nach „This is really very good.“ als „Wall“, ohne das Gewicht beide Male „Wall“ (`CheckSwipe.theLanguageBeforeCounts`). Im Replay ist der Text davor der Satz bis zum Wischer, die Zahlen oben gelten unverändert; die Entwicklungsdaten haben keine aufeinander folgenden Sätze, der Nutzen am Satzanfang ist deshalb nicht gemessen.

## Neunte Runde: Rand des Sprachrasters, Emulator mit Build 90996e9, Gboard mit beiden Sprachen (08.12.2026, Stufen R und E)

- **Rand des Rasters (R, `results/swipe/aug30mix/replay-*-p.json`, `summary-language-p.json`):** größere Gewichte und eine höhere Untergrenze, richtig vorn in Englisch swipe-1 dev / Englisch swipe-5 QWERTY / Deutsch zusammen: 4 mit 0,1: 91,82 % / 86,48 % / 82,57 %; 5 mit 0,1: 91,73 % / 86,40 % / 82,64 %; 3 mit 0,2: 91,87 % / 86,49 % / 82,49 %; 3 mit 0,3: 91,86 % / 86,48 % / 82,37 %; 4 mit 0,3: 91,81 % / 86,45 % / 82,49 %. Über 3 hinaus gewinnt Deutsch höchstens 0,15 Punkte und Englisch verliert bis 0,15; die höhere Untergrenze bringt nichts. **Es bleibt bei 3, Untergrenze 0,1, fünf Wörter.** Der Stand 90996e9 gibt die Zahlen der achten Runde genau wieder.
- **Einbau im Emulator (E, API 35, Build 90996e9 mit geprüftem Zertifikat, `results/swipe/emulator-90996e9/`):** Die Wischstudie besteht alle elf Prüfungen, darunter neu der Wischer, der im Rand neben „a“ beginnt. Saubere Wörter 19 von 20 („schön“ als „Schon“, wie zuvor). Antwort p50 0 ms, p95 12 ms, höchstens 13 ms (29 Messungen). Schnelles Tippen mit Schalter an 16 Läufe ohne Fehler, `typing` mit Schalter aus 34 von 34. Die Studie `mark-correction` scheitert im zweiten Lauf an `j_corrected`; das liegt an der Studie selbst (sie hinterlässt eine abgelehnte Korrektur) und wird in einem eigenen PR behoben.
- **Satz gegen Gboard, derselbe Emulator, dieselben Probesätze (E gegen E, `results/swipe/gboard-trial/paired-*-90996e9.json`).** Probe auf Entwicklungsdaten, keine Schlussmessung; die Gewichte der Sprache sind auf den Daten gewählt, aus denen die deutschen Probesätze stammen. Satz immer mit beiden Sprachen, Gboard einsprachig in der Sprache des Satzes und zusätzlich mit Deutsch und Englisch zugleich (mehrsprachiges Tippen, ohne Konto):

| | n | Satz richtig | Gboard einsprachig | Gboard zweisprachig | unter den ersten drei: Satz / Gboard ein- / zweisprachig |
|---|---|---|---|---|---|
| Englisch | 304 | 268 (88,2 %) | 262 (86,2 %), nur Satz 14, nur Gboard 8, p 0,29 | 266 (87,5 %), nur Satz 11, nur Gboard 9, p 0,82 | 285 / 280 / 281 |
| Deutsch QWERTZ | 305 | 248 (81,3 %) | 252 (82,6 %), nur Satz 19, nur Gboard 23, p 0,64 | 251 (82,3 %), nur Satz 20, nur Gboard 23, p 0,76 | 273 / 284 / 286 |

- Antwort vom Loslassen bis zum Text: Satz Median 8 ms, p95 13 ms; Gboard einsprachig 28 und 14 ms (p95 51 und 24), zweisprachig 30 und 36 ms (p95 58 und 63). Replay und Emulator stimmen überein (Deutsch 247 gegen 248, Englisch 266 gegen 268).
- Bei zwei deutschen Wischern setzt Satz weiter nichts ein: Der Finger ruht 0,44 s und 8,7 s auf der ersten Taste, die Zweitzeichen-Auswahl geht auf. Das ist Tastatur-Oberfläche und bleibt eine Frage an den Maintainer.
- Der deutsche Abstand unter den ersten drei (273 gegen 284 bis 286) liegt im Wesentlichen an Wörtern, die der Wortliste fehlen (17 der 305).
- **Daten für die Schlussmessung gesichtet (nur Aufbau, nichts gemessen):** swipe-2 bis swipe-4 sind rein englisch (28.095, 38.228 und 50.300 Spuren) und wurden nie benutzt. Die deutschen Spuren aus swipe-5 stecken im Training (2.635) und in der Entwicklung (2.564). **Unberührte deutsche Spuren in Sätzen gibt es nicht.** Die HeliBoard-Gestendaten (Deutsch) sind 50.474 einzeln gewischte Wörter ohne Satz, 31.937 verschiedene, aus der HeliBoard-Wortliste gezogen und zu seltenen Wörtern hin gewichtet, mit den Tastenmaßen je Geste; 28.231 davon auf QWERTZ ohne Umlautreihe.

## Schlussmessung: vorab festgelegt (08.12.2026, vor dem Öffnen der zurückgehaltenen Daten)

**Stand.** Gemessen wird der App-Stand 90996e9 (Modell `aug30mix`, `CONTEXT` 1, `KEYS` 2,5, `SHAPE` 4, `WIDE` an, `LANGUAGE` 3 / 0,1 / 5 Wörter), derselbe Build wie in der neunten Runde. Nach 90996e9 hat sich an `app/src` und `app/assets` nichts geändert.

**Hälften.** Jedes zurückgehaltene Set wird nach einer festen Regel geteilt. Gemessen wird nur Hälfte A; Hälfte B bleibt unausgewertet als Reserve für eine spätere, unabhängige Messung.

- swipe-1 `test`: Hälfte A sind die Sitzungen mit CRC-32 von „<Teil>/<Sitzung>“ modulo 10 unter 5 (die Regel von `tools/split.py`).
- HeliBoard Deutsch: Hälfte A sind die Wörter, deren SHA-256 von „swipe-de-a:“ + Wort (klein, wie `target`) mit einer Hex-Ziffer unter 8 beginnt.

**Sätze für den Emulator.**

- `gbswipe1` (Englisch, im Satz): `gbswipe.py <packed> test <out> --seed gbswipe1 --words 1000 --language en --layout qwerty --dev-tenths 5`, ganze Sätze, je Wort ein Fall mit den Wörtern davor.
- `heliswipe1` (Deutsch, einzelne Wörter): aus Hälfte A die Gesten auf QWERTZ ohne Umlautreihe mit einem Finger, mindestens zwei Punkten und einem Zielwort aus mindestens zwei Buchstaben (a bis z, ä, ö, ü, ß). Je Wort eine Geste (die mit dem kleinsten SHA-256 von „heliswipe1:“ + Kennung der Geste), die Wörter nach SHA-256 von „heliswipe1:“ + Wort geordnet, die ersten 1.000. Die Spur wird mit den Tastenmaßen der Geste in Tastenbreiten und Reihen umgerechnet (Mitte von „q“ bei 0,5 / 0,5, wie `gbswipe.py`), der Text davor ist leer. Kein Filter nach Güte, nach Häufigkeit oder danach, ob Satz das Wort kennt. Was die Regeln ausschließen, wird gezählt.
- Beide Sätze werden mit ihrem SHA-256 in einem Commit festgehalten, bevor ein Wischer eingespielt wird (`tools/heliswipe.py` kommt dazu).

**Bedingungen.** Derselbe Emulator (API 35) für alle Läufe, die Prüfstand-App spielt die Spuren Punkt für Punkt zu den aufgezeichneten Zeiten ein, jeder Wischer beginnt eine frische Eingabe mit dem Text davor im Feld. Satz: Schalter an, beide Sprachen, Englisch auf QWERTY, Deutsch auf QWERTZ ohne Umlautreihe. Gboard 17.2.2 ohne Konto, **einsprachig in der Sprache des Satzes (Hauptvergleich)** und mit Deutsch und Englisch zugleich (Nebenvergleich). Gelerntes wird vor jedem Lauf geleert.

**Zwei Abschnitte.** Abschnitt 1 sind die Fälle 0 bis 499 jedes Satzes mit Satz und Gboard einsprachig; sein Ergebnis wird als Zwischenstand berichtet und entscheidet nichts. Abschnitt 2 sind die Fälle 500 bis 999 und Gboard zweisprachig auf allen 1.000. Entschieden wird nur auf allen 1.000 Fällen.

**Zählung.** Wie bisher (`gb_analyze.py`): Ein Wort gilt als richtig, wenn der eingesetzte Text das gemeinte Wort ist, Großschreibung und Satzzeichen am Rand zählen nicht. Setzt eine Tastatur nichts ein, ist der Fall für sie falsch. Berichtet werden richtig vorn, unter den ersten drei, die gepaarten Zahlen mit Vorzeichentest und die Antwortzeit.

**Abnahme, je Sprache auf 1.000 Fällen:**

1. Satz richtig vorn höchstens 1,0 Prozentpunkte unter Gboard einsprachig (höchstens 10 Wörter weniger).
2. Antwort von Satz p95 unter 50 ms.
3. Die Tipp-Prüfungen sind für diesen Build schon bestanden (neunte Runde) und laufen nicht erneut.

„Gboard-Niveau erreicht“ heißt: 1 und 2 in beiden Sprachen. Der Vorzeichentest wird berichtet, entscheidet aber nicht; bei 1.000 Fällen liegt die Unschärfe des Abstands bei etwa einem Punkt, ein Ergebnis nahe der Grenze wird als solches benannt.

**Zusätzlich berichtet, ohne Regel:** derselbe Abstand gegen Gboard zweisprachig; nach Tastenzahl (bis 3, 4 bis 6, 7 bis 9, 10 und mehr); Deutsch getrennt nach Wörtern in und außerhalb von Satz' Wortliste und nach Dritteln der Häufigkeit in der HeliBoard-Liste; Satz allein im Replay auf der ganzen Hälfte A von swipe-1 `test` mit Satzkontext (Erwartung: höchstens 0,7 Punkte unter den 91,88 % der Entwicklungsdaten).

**Was die deutsche Messung sagt und was nicht.** Unberührte deutsche Sätze gibt es nicht. `heliswipe1` misst einzelne, überwiegend seltene Wörter ohne Text davor: Dort wirkt weder der Satzkontext noch die Sprache des Textes, und es zählt vor allem, ob das Wort in der Wortliste steht. Für Deutsch im Satz bleibt die Probe der neunten Runde der einzige Beleg (248 gegen 252 von 305, auf Entwicklungsdaten).

**Eigene Schätzung vorab:** Englisch besteht 85 %. Deutsch besteht 30 %: Gboards Wortliste ist größer, und bei den Probesätzen fehlten Satz 17 von 305 Wörtern. Besteht Deutsch nicht, wird auf `heliswipe1` nichts abgestimmt; die Aufschlüsselung zeigt, ob der Abstand bei fehlenden Wörtern liegt, und eine neue Messung nimmt andere Wörter (Rest von Hälfte A oder Hälfte B).

## Schlussmessung: Ergebnis auf je 500 Fällen (08. und 09.12.2026, Stufen E und R, Build 90996e9)

**Was gemessen ist und was nicht.** Abschnitt 1 lief wie festgelegt: die Fälle 0 bis 499 von `gbswipe1` und `heliswipe1` mit Satz und Gboard einsprachig, dazu das Replay auf der ganzen Hälfte A von swipe-1 `test`. Abschnitt 2 ist nicht gelaufen. Die Berechtigungsprüfung des Arbeitsplatzes lehnte den zweiten Emulatorlauf vor dem ersten Wischer ab, und der Maintainer hat am 09.12.2026 entschieden, bei den 500 Fällen zu bleiben. **Die vorab festgelegte Abnahme gilt für 1.000 Fälle je Sprache und ist damit formal nicht durchgeführt.** Die Zahlen unten sind der Stand, auf dem entschieden wird; gegen die Regel gelesen werden sie mit halber Fallzahl (1,0 Punkte sind dann 5 Wörter). Nicht gemessen sind die Fälle 500 bis 999 beider Sätze (gezogen und festgeschrieben, nie eingespielt), Gboard mit beiden Sprachen auf den zurückgehaltenen Daten und alles aus Hälfte B.

**Satz gegen Gboard einsprachig (E, GboardCompare35g, API 35, Gboard 17.2.2 ohne Konto, `results/swipe/final/interim-en.json`, `interim-de.json`, Bedingungen in `conditions.json`):**

| | n | Satz richtig | Gboard richtig | gepaart | in der Leiste (eingesetzt oder eine der drei Alternativen): Satz / Gboard | Antwort Satz Median / p95 / höchstens | Antwort Gboard |
|---|---|---|---|---|---|---|---|
| Englisch im Satz (`gbswipe1`, 59 Sätze) | 500 | **455 (91,0 %)** | 435 (87,0 %) | beide 423, nur Satz 32, nur Gboard 12, keiner 33; p 0,004 | 476 / 466 | 8 / 16 / 29 ms | 34 / 68 / 111 ms |
| Deutsch, einzelne Wörter ohne Text davor (`heliswipe1`) | 500 | 306 (61,2 %) | **347 (69,4 %)** | beide 255, nur Satz 51, nur Gboard 92, keiner 102; p 0,0008 | 369 / 411 | 12 / 36 / 106 ms | 17 / 35 / 43 ms |

- Englisch am Satzanfang (n 52) 49 gegen 47, mit Wörtern davor (n 448) 406 gegen 388 (p 0,008). Nichts eingesetzt: Satz 2, Gboard 1; Deutsch Satz 1, Gboard 0.
- Der Abstand mit 95-%-Bereich (gepaart, eigene Rechnung): Englisch +4,0 Punkte (±2,6), Deutsch −8,2 Punkte (±4,6). Damit die Entscheidung auf 1.000 Fällen anders ausfiele, hätte Satz in der zweiten Hälfte auf Englisch über 30 Wörter hinter und auf Deutsch über 30 Wörter vor Gboard liegen müssen. Das ist eine Abschätzung (T), keine Messung.
- **Replay Satz allein auf der ganzen Hälfte A von swipe-1 `test` (R, n 23.842 in 354 Sitzungen, mit Satzkontext, `replay-test-a.json`):** richtig vorn 92,03 %, unter den ersten drei 95,68 %; am Satzanfang (n 2.383) 88,29 % / 92,82 %, mit Wörtern davor (n 21.459) 92,45 % / 96,00 %; nach Tastenzahl bis 3: 96,68 % (n 8.915), 4 bis 6: 90,21 % (n 8.547), 7 bis 9: 89,12 % (n 4.956), 10 und mehr: 83,99 % (n 1.424); 670 Wörter (2,8 %) stehen nicht im Lexikon; Wortsuche samt Wertung Median 0,29 ms, p95 0,84 ms. Die Erwartung (höchstens 0,7 Punkte unter den 91,88 % der Entwicklungsdaten) ist erfüllt: Die Wertung ist nicht auf die Entwicklungsdaten überangepasst.

**Aufschlüsselung der 500 Fälle (E, aus den Aufzeichnungen von Abschnitt 1, ohne neuen Lauf, `interim-de-breakdown.json`, `interim-en-breakdown.json`; „steht zur Wahl“ heißt: das Wort gehört zu den Wörtern, die `SwipeWords.ready()` beim Wischen nutzt, nachgebildet von `app/swipe/vocab.py`; das sind 236.117 der 236.369 Wörter des Lexikons):**

| Deutsch `heliswipe1` | n | Satz richtig | Gboard richtig | gepaart |
|---|---|---|---|---|
| Zielwort steht zur Wahl | 402 | **306 (76,1 %)** | 293 (72,9 %) | nur Satz 51, nur Gboard 38, keiner 58; p 0,20 |
| Zielwort steht nicht zur Wahl | 98 | 0 | 54 | nur Gboard 54, keiner 44 |

- **Der deutsche Rückstand von 41 Wörtern besteht aus 54 Wörtern, die Satz beim Wischen gar nicht schreiben kann, abzüglich 13 Wörtern Vorsprung bei den Wörtern, die es kennt.** Ein Fünftel der Testwörter (98 von 500) fehlt der Wortliste; Gboard schreibt gut die Hälfte davon.
- Die 98 fehlenden Wörter nach Form (grobe Regel, in dieser Reihenfolge geprüft): 24 sind Beugungen eines Listenworts (Gboard richtig 13), 59 lassen sich als Zusammensetzung aus Listenwörtern lesen (35; eher eine Obergrenze, weil das Lexikon viele kurze Wörter hat), 15 Rest (6). Bei zwei Wörtern mit ß stünde die Schreibung mit ss zur Wahl.
- Nach Tastenzahl, Satz gegen Gboard: bis 3: 5 / 6 (n 11), 4 bis 6: 67 / 67 (n 107), 7 bis 9: 101 / 105 (n 149), 10 und mehr: 133 / 169 (n 233). Der Abstand liegt fast ganz bei den langen Wörtern, und fast die Hälfte der Testwörter ist so lang (in englischen Sätzen 8 %).
- Satz falsch in 194 Fällen: 98 nicht in der Liste; 50 in der Liste und in der Leiste auf Platz 2 oder 3 (Gboard richtig 21); 46 in der Liste und nicht unter den ersten drei (17; davon 13 als dritte Alternative in der Leiste). In einem der 194 Fälle setzte Satz nichts ein. In 44 der 96 Fehler mit Listenwort hat Satz ein überwiegend englisches Wort eingesetzt: Ohne Text davor fehlt der Wertung die Sprache des Textes, und Satz liest mit beiden Sprachen gegen ein rein deutsches Gboard.
- Die Drittel nach Häufigkeit entfallen: Die Gestendaten führen keine Häufigkeit, und die HeliBoard-Wortliste wird nicht als Quelle benutzt.
- Englisch: Zielwort steht zur Wahl in 484 Fällen (Satz 455, Gboard 433), nicht zur Wahl in 16 (Satz 0, Gboard 2; meist Wörter mit Bindestrich, Namen, Mehrzahlformen). Nach Tastenzahl bis 3: 184 / 179 (n 187), 4 bis 6: 143 / 135 (n 159), 7 bis 9: 101 / 95 (n 116), 10 und mehr: 27 / 26 (n 38): Satz liegt in jeder Länge vorn. Satz falsch in 45 Fällen: 16 nicht in der Liste, 20 auf Platz 2 oder 3, 9 weiter hinten.

**Gegen die Regel gelesen (auf 500 statt 1.000 Fällen):**

| | 1 · richtig vorn höchstens 1,0 Punkte unter Gboard | 2 · Antwort p95 unter 50 ms | 3 · Tippen unberührt |
|---|---|---|---|
| Englisch | erfüllt (4,0 Punkte darüber) | erfüllt (16 ms) | erfüllt (neunte Runde) |
| Deutsch | **nicht erfüllt** (8,2 Punkte darunter) | erfüllt (36 ms; ein Fall mit 106 ms) | erfüllt |

„Gboard-Niveau erreicht“ hieß: 1 und 2 in beiden Sprachen. **Das ist nicht erreicht.** Die Schätzung vorab (Englisch besteht 85 %, Deutsch 30 %) hat beide Richtungen getroffen.

**Was das bedeutet.**

- **Englisch:** Auf zurückgehaltenen Sätzen echter Schreiber liest Satz mehr Wörter richtig als Gboard, in jeder Wortlänge, am Satzanfang wie mitten im Satz, und antwortet schneller. Das ist der stärkste Beleg der ganzen Arbeit (E, n 500, gepaart). Grenzen: ein Emulator, eine Gboard-Version ohne Konto und ohne Gelerntes, Spuren von Freiwilligen auf QWERTY; Gboard mit beiden Sprachen ist nur auf den Probesätzen gemessen (268 gegen 266 von 304).
- **Deutsch, seltene einzelne Wörter:** Hier liegt Satz klar hinter Gboard, und die Ursache ist gemessen: die Wortliste. Wo das Wort in der Liste steht, liest Satz nicht schlechter als Gboard (306 gegen 293 von 402, nicht signifikant), obwohl es ohne Text davor mit zwei Sprachen gegen eine antritt. Lesen kann das Netz deutsche Spuren also; es fehlen gebeugte Formen und Zusammensetzungen.
- **Deutsch im Satz:** Unberührte deutsche Sätze gibt es nicht. Der einzige Beleg bleibt die Probe der neunten Runde auf Entwicklungsdaten (248 gegen 252 von 305, nicht signifikant, die Sprachgewichte sind auf diesen Daten gewählt). Gleichstand im Alltagssatz ist damit plausibel, aber nicht auf zurückgehaltenen Daten gezeigt.
- **Wie weit die Aussage trägt:** `heliswipe1` ist zu seltenen Wörtern hin gewichtet (aus einer Liste mit 1,34 Mio. Wörtern gezogen) und überschätzt den Anteil fehlender Wörter im Alltag; in den deutschen Probesätzen fehlten 17 von 305 Wörtern (6 %), hier 98 von 500 (20 %). Der Befund bleibt: Ein Wort, das die Liste nicht kennt, lässt sich nicht wischen, und das trifft Deutsch mit seinen Zusammensetzungen und Beugungen deutlich härter als Englisch.
- **Für den Stand des PR:** Der Auftrag „gemessen mindestens Gboard-Niveau“ ist für Englisch erfüllt und für Deutsch nicht. Die Funktion bleibt eine Beta hinter dem Schalter, standardmäßig aus; die bekannte Einschränkung (fehlende Wörter) steht in der README. Ob dieser Stand gemergt wird, entscheidet der Maintainer.

**Abweichungen von der Festlegung, vollständig:**

1. Nur Abschnitt 1 (500 statt 1.000 Fälle je Sprache); Grund und Entscheidung oben.
2. Gboard mit beiden Sprachen auf den zurückgehaltenen Daten nicht gemessen.
3. Die Aufschlüsselung war nach Abschnitt 2 vorgesehen und ist auf den 500 Fällen vorgezogen worden, ohne Änderung am gemessenen Stand. Die Drittel nach Häufigkeit entfallen (oben).
4. Zwischen den Läufen Gboard `heliswipe1` und Gboard `gbswipe1` endete die Arbeitssitzung; der Emulator lief weiter, kein Fall wurde zweimal eingespielt (`conditions.json`).
5. Die Abweichungen beim Festschreiben der Sätze (Name des Teils, 1.001 statt 1.000 Fälle in der Datei, Ordner de-AT) stehen in `frozen.json`.
6. „Unter den ersten drei“ in `interim-*.json` zählt das eingesetzte Wort und alle drei Alternativen der Leiste, also vier Plätze; die Tabelle oben nennt es deshalb „in der Leiste“. Mit dem eingesetzten Wort und zwei Alternativen sind es bei Satz 356 (Deutsch) und 475 (Englisch); für Gboard ist diese Zählung nicht ausgewertet.

**Was verbraucht ist.** Die Fälle 0 bis 499 von `gbswipe1` und `heliswipe1` und die Hälfte A von swipe-1 `test` sind gemessen und aufgeschlüsselt; auf ihnen wird nichts mehr abgestimmt. Die fünf Probewörter gelten als benutzt. Nie eingespielt und nie ausgewertet: die Fälle 500 bis 999 beider Sätze und die Hälften B.

**Der Hebel für Deutsch: eine größere Wortliste fürs Wischen (nicht Teil dieses PR, Recherche Stufe T).**

- Der Decoder nimmt jede Wortliste mit Nutzungsmarken (`SwipeDecoder`), eine Wischwortliste neben dem Lexikon braucht kein anderes Netz. Was fehlt, sind die Wörter und ihre Gewichte.
- Quelle nach der Recherche vom 08.12.2026: die Häufigkeitslisten der Leipzig Corpora Collection (laut Dritten CC BY; Lizenz und Dateien vor der Nutzung auf der Seite selbst bestätigen), gesäubert über die Schnittmenge mit einer unabhängigen Formenquelle: Wiktionary-Formen (CC BY-SA) oder Hunspell de_DE als reiner Filter (GPL). Beide Filter und jede Copyleft-Quelle brauchen die Freigabe des Maintainers. DeReWo scheidet aus (nicht kommerziell), die HeliBoard-Liste auch (aus ihr stammen die Testwörter). Zuversicht etwa 70 %; eine Handprobe von 200 Zufallswörtern der Schnittmenge soll sie heben.
- Zweiter Weg daneben: unbekannte Zusammensetzungen beim Wischen aus Teilen lesen, wie es Gboard beschreibt (Kabel u. a. 2022). Die einfache Fassung (zwei Nomen aneinander) ist in der siebten Runde gemessen und verworfen; die 59 Fälle oben sind der Anlass, es mit Bindungsregeln und Fugen neu zu prüfen.
- Dritter Befund: 44 Fehler mit einem englischen Wort an erster Stelle. Ohne Text davor hat die Wertung keinen Hinweis auf die Sprache; ob und woher sie einen nehmen darf (etwa aus dem zuletzt Geschriebenen im selben Feld über den Absatz hinaus), ist offen.
- Daten dafür: Entwickelt wird auf den Wörtern von HeliBoard Hälfte A, die weder zu den 1.000 von `heliswipe1` noch zu den fünf Probewörtern gehören (8.921 Wörter auf QWERTZ ohne Umlautreihe). Gemessen wird danach einmal auf Wörtern, die nie ausgewertet wurden: Hälfte B, oder die Fälle 500 bis 999 von `heliswipe1`. Mehr Wörter heißt auch mehr ähnliche Spuren: Jede Erweiterung wird gepaart gegen den Stand ohne sie gemessen, auch auf Englisch und auf den deutschen Sätzen der Entwicklungsdaten.

## Zuversicht je Punkt (09.12.2026, nach der Schlussmessung auf je 500 Fällen)

| Punkt | Zuversicht | Was fehlt |
|---|---|---|
| Ansatz B statt A | ~97 % | – (gemessen: 89,9 % gegen 74,0 %) |
| Lizenz der Daten, eigenes Modell frei nutzbar | ~95 % | – |
| Latenz und Größe | ~92 % | Messung am Gerät (Desktop: Wortsuche samt Wertung p95 unter 1 ms, Netz 0,54 Mio. Parameter) |
| Englisch erreicht Gboard-Niveau | ~95 % | Zurückgehaltene Sätze: 455 gegen 435 von 500 (E), Replay auf 23.842 Wischern 92,0 % (R). Formal fehlen die Fälle 500 bis 999 und Gboard mit beiden Sprachen (dort nur die Probe: 268 gegen 266 von 304) |
| Deutsch erreicht Gboard-Niveau | im Satz ~60 %, seltene einzelne Wörter: nicht erreicht (gemessen) | Einzelne seltene Wörter 306 gegen 347 von 500 (E); mit Wörtern aus der Wortliste 306 gegen 293 von 402. Im Satz nur die Probe auf Entwicklungsdaten (248 gegen 252 von 305), unberührte deutsche Sätze gibt es nicht |
| Eine größere deutsche Wischwortliste schließt den Abstand bei seltenen Wörtern | ~70 % | 54 der 98 fehlenden Wörter schreibt Gboard. Offen: Quelle und Lizenz bestätigen, Säuberung, gepaarte Messung samt neuer Verwechslungen (Recherche T) |
| Modellwahl `aug30mix` | ~92 % | – (mehr Gewicht auf Deutsch und künstliche Spuren gemessen und verworfen; im Satzkontext vor den früheren Läufen) |
| Gewichte (`CONTEXT` 1, `KEYS` 2,5, `SHAPE` 4, `LANGUAGE` 3) | ~92 % | – (Raster im Satzkontext, Rand nachgemessen, neunte Runde) |
| Geometrischer Zweitblick und breitere Wortliste (`WIDE`) | ~93 % | – (fünfte und sechste Runde) |
| Gboard-Vergleich im Emulator | ~95 % | – (drei vollständige Läufe, Replay und Emulator stimmen überein) |
| Tippen bleibt unberührt | ~95 % | – (Emulator, Build 90996e9: `typing` 34 von 34, `fast-typing` mit Schalter an ohne Fehler) |
| Lernkonzept | ~85 % | Messung auf Spuren mit Wiederholungen |

## Schritte

Stand 08.12.2026:

1. Daten laden und packen (`app/swipe/tools/futo_pack.py`), Decoder (`SwipeDecoder`). **fertig** (R)
2. Training von B, Basis A, Replay auf `dev`, Entscheidung A/B. **fertig** (R, Modell `aug30mix`)
3. `SwipeModel`, `SwipeTrace`, `SwipeWords.read`, Replay mit Kontext (`app/swipe/replay.py`). **fertig** (R, echte Spuren)
4. Tippen oder Wischen (`SwipeGesture`), Spur (`SwipeTrail`), Einbau in Board und Eingabe, Schalter „Wischtippen (Beta)“ (aus) und „Wischspur zeigen“. **fertig** (E, Build 90996e9)
5. Lernen: Zähler „gewischt“ im Zählgedächtnis. **fertig** (R, `MemoryBench`, `CheckSwipe`)
6. Gboard-Vergleich im Emulator: drei Probeläufe auf Entwicklungsdaten **fertig** (E); Schlussmessung auf je 500 zurückgehaltenen Fällen **fertig** (E, Englisch vor Gboard, Deutsch bei seltenen einzelnen Wörtern dahinter; die zweite Hälfte entfällt nach Entscheidung des Maintainers)
7. Größere deutsche Wortliste fürs Wischen: offen, eigener PR (Abschnitt „Der Hebel für Deutsch“)

## Quellen

- FUTO Swipe, Datensatz (MIT) und Bericht: https://huggingface.co/datasets/futo-org/swipe.futo.org, https://arxiv.org/abs/2606.25247, https://swipe.futo.tech/
- Kristensson, Zhai: SHARK2 (2004); Graves u. a.: Connectionist Temporal Classification (2006)
- Vorlage vom 05.12.2026 (Projektablage `swipe/swipe-tippen-entscheidungsvorlage.md`)
