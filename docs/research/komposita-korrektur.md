# Komposita aus Lexikonteilen (CompoundGate)

Stand 08.12.2026. Teil des Korrektur-Sprungs für 0.9.0. Am 08.12. wurde „Beide angehen“ gewählt: Komposita aus Lexikonteilen und Korrektur vor Satzzeichen (#179) werden je mit frischem Held-out gebaut. Als neue Art automatischer Eingriffe braucht diese Regel seine Freigabe vor dem Merge. Abnahmeregel (07.12.): höchstens eine neue falsche Ersetzung je 20 zusätzliche Reparaturen und insgesamt höchstens 0,2 % der Fälle; Namen und fremde Wörter zählen doppelt.

## Problem

Ein deutsches Kompositum, das das Lexikon nicht als Ganzes führt, kann nie Kandidat des Touch-Decoders sein. Vertippt man es, bleibt es stehen: „Prüfungorogramme“, „Wohnungsbesichtigunf“, „Kundentermim“. Auf dev lehnen Hauptentscheidung und Umlautregeln 4.649 Shift-Vertipper ab; ein Teil davon sind solche Komposita.

## Was die Regel tut

An der Leertaste, nur wenn alle Bedingungen gelten:

- Das Wort wurde mitten im Satz mit Shift begonnen (nicht am Satzanfang, nicht klein getippt).
- Deutsches Layout ohne Umlauttasten, nicht „Nur Englisch“.
- 8 bis 24 Buchstaben, dem Lexikon unbekannt.
- Die Hauptentscheidung (`ShiftGate`/`ShiftGateContext`) und beide Umlautregeln lassen das Wort stehen.
- Die Buchstaben wie getippt bestehen nicht schon aus zwei Lexikonwörtern (mit oder ohne Fuge). Ein richtig geschriebenes, unbekanntes Kompositum wie „Katzenbaum“ bleibt also stehen.

Dann liest `SpaceCorrection.compoundTouch` die Berührpunkte als Lexikonwort (ab 4 Buchstaben) + Fuge + Lexikon-Nomen (ab 4 Buchstaben). Jeder Teil wird wie ein ganzes Wort dekodiert (Nachbartasten, ein fehlender oder zusätzlicher Tipp, ein Dreher), über das neue `TouchDecoder.part()`; `TouchDecoder.whole()` bleibt unverändert. Fugen sind keine, s, n, en, e, es, er oder ein fehlendes s.

Welche Fuge ein Stamm nimmt, liest die Regel aus den Komposita des Lexikons selbst (`attested`: wie viele Lexikonwörter mit Stamm + Fuge beginnen und auf ein Nomen enden). Eine Fuge, die das Lexikon für diesen Stamm nicht zeigt, während es eine andere zeigt, rückt nach hinten (Prüfungs-, nicht Prüfung-; Bundes-, nicht Bunds-), ebenso ein fehlendes s nach -ung, -heit, -keit, -schaft, -tum, -ion, -ling, -ität. Es gibt dafür keine neue Datei, kein neues Asset und keine neue Datenart; gespeichert wird nichts.

Die Regel streicht nie ein getipptes End-s (ein Genitiv wie „Bürgerzentrums“ bleibt).

Ob die beste Lesung ersetzt, entscheidet `CompoundGate`: 120 Bäume der Tiefe 3 über 20 Eingaben (Tippkosten der Teile, Häufigkeit der Teile, Fuge, Rang und Abstand zur zweitbesten Lesung, belegte Fugen, Länge, Änderungen gegenüber dem Getippten), monoton in Kosten, Häufigkeiten, Rang, Änderungen, belegten Fugen und Abstand. Erzeugt von `app/everyday/touch_space_compound.py fit` nur aus dev. Ersetzt wird ab 0,945. Die Ersetzung läuft als `COMPOUND_ACCEPTED` mit derselben Rücknahme wie jede Leertasten-Korrektur: Rücktaste direkt danach gibt das Getippte zurück, die Ablehnung ruht wie gewohnt.

Schalter im Code: `SpaceCorrection.COMPOUND`.

## Schwellenregel (vor jedem Held-out festgelegt)

Fünffache Kreuzvalidierung über Sätze auf dev. Gewählt ist die niedrigste Stufe im Raster von 0,005, ab der auf jeder höheren Stufe der Schaden aller drei Teile zusammen höchstens 1/40 der Reparaturen ist. Die Grenze ist 1/20; der Faktor zwei ist Reserve für ein Held-out, das schwerer ausfällt als dev.

## Daten

dev: UD German-GSD train und English-EWT train, TSI-Schreiber 01–08, drei Teile:

- **natural:** großgeschriebene Wörter mitten im Satz mit echter Tipp-Streuung, Namen eingeschlossen (43.330 Zeilen);
- **planted:** eingebaute Fehler (drei Buchstaben daneben, Dreher, fehlende Umlaute, saubere Wörter) (42.112);
- **cross:** großgeschriebene Wörter englischer Sätze auf dem deutschen Layout, wie eine zweisprachige Schreiberin sie tippt; fast nichts zu reparieren, dieser Teil zeigt nur Schaden (12.804).

Schaden heißt: ein richtig getipptes Wort ersetzt (Namen und fremde Wörter doppelt) oder ein Vertipper durch ein falsches Wort ersetzt.

## Ergebnisse (R)

Alle Dateien unter `app/everyday/results/komposita-korrektur/`. Baseline main `8fe4ab9`, Kandidat `b6fb4dc` (danach nur Ergebnisdateien, Doku, Emulator-Studie).

| Prüfung | Ergebnis | Datei |
|---|---|---|
| dev, Kreuzvalidierung, 98.246 Zeilen | bei 0,945: 690 Reparaturen, 16 Fehlgriffe (2 richtig getippte ersetzt, keine Namen; 14 falsche Wörter), 1 je 43 | `dev-fit.json` |
| **Held-out test22c**, einmal, 139.187 Zeilen | **bestanden**: 431 Reparaturen, 14 Fehlgriffe (erlaubt 21,55, also 1 je 31), 0,019 % von 75.000 gezählten Zeilen (erlaubt 0,2 %), keine richtig getippten ersetzt | `test22c.json` |
| sechs dev-Prüfungen ohne Shift-Wörter | 0 Unterschiede in 151.587 Zeilen | `unchanged.json` |
| gbv2, nur Vergleich, nie abgestimmt | 489 → 490 von 600 (Gboard 17: 496), falsche Wörter 12 → 12, Kontrollen 0 von 448 | `gbv2.json` |
| Rechenzeit der Leertaste (Desktop), nur Wörter, die die Teilsuche erreichen | siehe unten | `dev-reach.json` |
| ohne Kontextmodell, dev, geschriebene Tabelle (in-sample) | 726 Reparaturen, 10 Fehlgriffe (mit Kontextmodell 716 und 10) | `dev-reach.json` |

**Held-out test22c** (WikiNEuRal train, per Hash eingefroren, Abnahme vor dem Herunterladen festgelegt, TSI-Schreiber 09–16, beide Seiten mit Berührpunkten und Kontextmodell; Panel-SHA-256 `a733a1d8…c6f8`, eingetragen in der Held-out-Liste des Projekts, jetzt verbraucht):

| Teil | Zeilen | repariert vorher → nachher | neuer Schaden | geänderte Zeilen |
|---|---|---|---|---|
| natural | 30.000 | 9.458 → 9.787 von 19.174 | 12 falsche Wörter, 0 richtig getippte ersetzt | 341 |
| planted | 15.000 | 6.410 → 6.511 von 10.000 | 2 falsche Wörter, 0 richtig getippte | 103 |
| cross | 30.000 | 8.224 → 8.225 | 0 | 1 |
| Satzanfänge | 23.077 | unverändert | 0 | 0 |
| englisches Layout | 41.110 | unverändert | 0 | 0 |

Jede geänderte Zeile ist eine Reparatur oder ein gezählter Fehlgriff (341 = 329 + 12, 103 = 101 + 2, 1 = 1 + 0).

**Rechenzeit** (Host-Zeit der ganzen Leertasten-Entscheidung am Desktop, dev, 9.339 der 98.246 Shift-Zeilen erreichen die Teilsuche):

| Länge | n | p50 vorher → nachher | p95 vorher → nachher | p99 nachher |
|---|---|---|---|---|
| 8–11 | 5.040 | 1,35 → 2,25 ms | 2,14 → 4,62 ms | 5,73 ms |
| 12–15 | 2.779 | 1,29 → 4,71 ms | 2,06 → 7,74 ms | 9,47 ms |
| 16–19 | 1.116 | 0,86 → 6,43 ms | 1,31 → 9,91 ms | 12,31 ms |
| 20–24 | 404 | 0,51 → 6,38 ms | 0,79 → 9,98 ms | 11,65 ms |
| alle erreichten | 9.339 | 1,26 → 3,26 ms | 2,07 → 7,93 ms | 10,0 ms |

Über das ganze Held-out-Panel steigt p95 nur von 1,7 auf 2,2 ms, weil die meisten Wörter die Teilsuche nicht erreichen. Die ersten Aufrufe nach dem Start sind langsamer (am Desktop bis etwa 70 ms beim allerersten). Auf dem Telefon ungemessen; Emulator und Telefontest sollen das prüfen.

## Persönliche Tastenmitten und Fingerstreuung (R, dev)

Die Tabelle ist ohne persönliches Touch-Modell gefittet und gemessen. Nachgeprüft auf 30.000 deutschen Shift-Zeilen von dev (Kern `a5e2544`, geschriebene Tabelle), jeder Satz mit den späteren Tipps eines TSI-Schreibers, das Modell aus dessen früheren Tipps (`compound_personal.py`, `dev-personal.json`):

| Seite | angenommen | Reparaturen | Fehlgriffe |
|---|---|---|---|
| ohne Modell (so gemessen) | 445 | 430 | 15 |
| eigenes Modell | 507 | 492 | 15 |
| fremdes Modell (Schranke für ein junges oder unpassendes Modell) | 453 | 441 | 12 |

Das eigene Modell bringt 14 % mehr Reparaturen bei gleichem Schaden. Einzelfälle kippen trotzdem: 3 % der ohne Modell angenommenen richtigen Reparaturen fallen mit dem eigenen Modell unter die Schwelle, mit einem fremden Modell 7 %.

Fingerstreuung (`compound_scatter_probe.py`, dev-Schreiber 01–08, alle Nachbartasten-Ersetzungen, 4.224 Ziehungen, keine falsche Ersetzung): „zahnarzttermun“ wird in 157 von 160 Ziehungen ersetzt, „kundentermim“ in 80 von 80. Ein Fehler im Kopf: zahnarzttermin 98 %, kundentermin 92–100 %, hausaufgabenhilfe 74–88 %. Ein Fehler im ersten Teil: 73–100 %. „katzenbaun“ (ein Fehler im vierbuchstabigen Kopf „baum“) 0 von 80, Sicherheit 0,854: Das ist gewollte Vorsicht.

## Telefon (G, 09.12., Galaxy S26 Ultra, Testbuild `58cbf1f`)

„Der nächste Kundentermim“ und „Morgen ist mein Zahnarzttermun“, jeweils in einer leeren Notiz, wurden ersetzt. Ein erster Versuch mit „Zahnarzttermun“ blieb stehen, ohne dass die Ursache sich klären ließ (wahrscheinlich nicht in einem Zug getippt). „Zahnarzttermum“ mit zwei Ausrutschern bleibt stehen (Sicherheit 0,928). „Katzenbaun“ bleibt stehen. Nebenbefund: Die Korrektur-Diagnose war nach dem App-Wechsel leer (#286, unabhängig von dieser Regel).

## Unabhängiges Review (Opus, 08.12.)

Nur Diff und Abnahme, nicht die Begründung. Kein Fehler in Code und Zählung, R und H aus der JSON nachgerechnet, `whole()` unverändert, kein Leck vom Held-out in die Tabelle. Daraus nachgemessen: Rechenzeit je betroffenem Wort und der Lauf ohne Kontextmodell (oben). Kleinigkeiten ohne Wirkung, bewusst nicht mehr angefasst, damit die Held-out-Messung gilt: der Zwischenspeicher `rights[cut]` wird nie zweimal gelesen, `Object[]` mit ungeprüftem Cast, `runs()` ist nur auf dem IME-Thread sicher (dort läuft es).

## Emulator (E)

Studie `compound-parts` in `app/qa/TypingTest.java` (Aufruf über `app/qa/VERIFY.ps1`). Fälle auf Tastenmitten mit dem Kandidaten im Replay nachgerechnet: „Kundentermim“, „Hausaufgabenhilge“, „Zahnarzttermun“, „Versicherungsnummwr“, „Wohnungsbesichtigunf“ und „Verfassungsrtikel“ werden ersetzt, Rücktaste gibt „Kundentermim“ zurück; „Katzenbaum“, „Fahrradkeller“, „Transwestern“, „Kundentermins“ (End-s), „Wohnungbesichtigung“ (nur das Fugen-s fehlt), ein klein getipptes Wort und ein Satzanfang bleiben. Die Studie hält zu jedem Fall fest, wie lange das Feld nach der Leertaste zum Ändern braucht, für einen gepaarten Vergleich gegen einen Build vor der Regel.

Lauf am 08.12. (KeyboardLab35, Android 15, QWERTZ, Umlauttasten aus, Build von `58cbf1f` mit dem Release-Zertifikat 052c9c04…d78f; Dateien unter `app/everyday/results/komposita-korrektur/emulator/`):

| Studie | Kandidat |
|---|---|
| `compound-parts` | 14 von 14 |
| `shift-gate` | 9 von 9 |
| `compound-umlaut` | 6 von 6 |
| `mark-correction` | 13 von 13 |
| `typing` | 34 von 34 |

main `8fe4ab9` (gleicher Schlüssel) besteht `compound-parts` erwartungsgemäß nur 8 von 14: die sechs Ersetzungsfälle bleiben wie getippt stehen.

Zeit bis zur Feldänderung nach der Leertaste (13 Fälle, Läufe abwechselnd Kandidat, main, Kandidat, main): Median Kandidat 52 und 65 ms, main 75 und 74 ms; Maximum Kandidat 69 und 110 ms, main 115 und 94 ms. Das Rauschen zwischen Läufen liegt bei etwa ±30 ms je Fall und ist größer als jeder Unterschied. Auf dem Emulator ist die Regel also nicht messbar langsamer. Die Zeit enthält den Weg über Eingabeereignis und Editor, nicht nur die Entscheidung; das Telefon bleibt der eigentliche Prüfstein.

Vor jeder Korrektur-Studie vergisst VERIFY jetzt deren Testwörter (AppChecks-Modus `study-forget`): Die Rücktaste nach einer Ersetzung merkt sich die Ablehnung, und ein zweiter Lauf auf derselben Installation fand das Wort sonst ruhend (so schlug `mark-correction` `j_corrected` im Swipe-Lauf zweimal fehl).

Nachtrag: Nach dem Lauf kam PR #281 (ß-Wörter bekommen ihr Gewicht in `lex.pack`) nach main und ist in diesen Branch eingemergt. Wortliste und Ids sind gleich, aber `CompoundGate` sieht für 774 ß-Gruppen andere Häufigkeiten. Die Held-out-Messung und der Emulatorlauf gelten für den Stand davor.

Gepaarte Nachprüfung nach #281 (R, Tabelle und Schwelle unverändert, je Commit ein eigener Arbeitsbaum, weil das Replay `app/assets` aus dem Arbeitsbaum liest; `compound_lexicon_dump.py`, `compound_lexicon_pair.py`):

- dev (98.246 Zeilen, `58cbf1f` gegen `03dde53`): 716 Reparaturen / 10 Fehlgriffe → 730 / 10. 14 Annahmen gewonnen (13 mit ß-Teil), alle richtig, keine verloren. Von 68 Lesarten mit ß wurden 13 angenommen, die 38 falschen alle abgelehnt. `dev-after-281.json`.
- Held-out-Panel test22c, vorab als reine Regressionsprüfung eingetragen, nichts abgestimmt: alt gibt 431 / 14 exakt wieder, neu 445 / 14 (1 je 32). 14 gewonnen, alle mit ß, alle richtig, keine verloren. `test22c-after-281.json`. Eine Regressionsprüfung auf einem verbrauchten Set ist schwächer als ein frisches Held-out.
- Nicht neu gefittet: Die dev-Kreuzvalidierung auf dem neuen Lexikon hält bei 0,945 (703 / 16); die Schwellenregel selbst bräche dort wegen einer Stufe (0,97 mit 12 statt erlaubten 11,45 Fehlgriffen) erst bei 0,975 ab. Ein Refit bräuchte ein frisches deutsches Held-out, das es derzeit nicht gibt. Ausgeliefert bleibt die gemessene Tabelle mit 0,945.

## Grenzen

- Der Kopf muss im Lexikon als Nomen geführt sein. „Restaurant“ ist es zum Beispiel nicht, solche Komposita bleiben stehen.
- Fehlt nur das Fugen-s und ist alles andere richtig getippt („Wohnungbesichtigung“), bleibt das Wort stehen, weil das Getippte schon aus zwei Lexikonwörtern besteht.
- Nur zweiteilige Lesungen; drei- und mehrteilige Komposita nur, wenn ein Teil davon schon im Lexikon steht.
- Wörter mit ä, ö, ü, die ohne Umlauttasten als a, o, u getippt wurden, laufen weiter über die Umlautregel von PR #262 ([komposita-umlaute.md](komposita-umlaute.md)).
- Die Robolectric-Prüfung in der Cloud tippt ohne Berührpunkte und erreicht die Regel nicht. Nachweis über Replay und Emulator.
- Ehrliche Einordnung: ein kleiner, sauberer Gewinn (Held-out +329 natürliche Shift-Vertipper von 19.174). Den Gleichstand mit Gboard auf gbv2 bringt die Regel nicht (490 gegen 496).

## Werkzeuge

Cloud: `export KEYBOARD_CACHE=…`, aus `app/everyday`: `python3 touch_space_compound.py fit|compare|heldout|unchanged|reach` (siehe Docstring). `heldout` für test22c nicht noch einmal laufen lassen. Ändern sich Tippkosten des `TouchDecoder`, das Lexikon oder die Eingaben, wird `CompoundGate` neu erzeugt und neu gemessen.
