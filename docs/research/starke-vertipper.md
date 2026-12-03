# Starke Vertipper: warum Gboard mehr repariert und wie Satz herankommt

Stand 03.12.2026 · Entscheidungsvorlage mit Prototyp und Messung zu Issue #59 und #61 und zum Fall, dass der erste, zweite und vierte Buchstabe daneben liegen · Baseline `main` = `715ad5c` (0.8.2) · alle Zahlen Stufe **R** (Desktop-Replay), wo nicht anders genannt · ausgeliefert mit 0.8.3 · **Entscheidung des Maintainers vom 03.12.2026: Stufe „mutig“** (30 / 1, steht so im Code)

## Kurzfassung

1. **Ursache gefunden.** Satz findet bei Vertippern meist schon das richtige Wort, setzt es aber oft nicht ein. Auf dev steht das gemeinte Wort bei 79 % aller Vertipper als bester Kandidat bereit, eingesetzt wird es bei 56 %. Bei 23 % aller Vertipper liegt das richtige Wort also bereit und die Freigabe lehnt ab. Das ist der größte einzelne Posten; die Suche selbst verfehlt das Wort bei 14 %.
2. **Warum die Freigabe so vorsichtig ist.** Sie stellt eine einzige Frage: „Ist der Kandidat zu 93,5 % das gemeinte Wort?“ Damit behandelt sie zwei verschiedene Fehler gleich: ein richtig getipptes Wort zu zerstören und einem Vertipper das falsche Wort zu geben. Der erste Fehler ist schlimm, der zweite ersetzt nur einen Fehler durch einen anderen. Für Buchstabensalat wie „hwxkwcjejbe“ gilt deshalb dieselbe hohe Hürde wie für ein echtes Wort.
3. **Wie Gboard es macht.** Gboard vergleicht sein bestes Wort mit dem Getippten selbst und ersetzt, sobald der Abstand groß genug ist. Für Getipptes außerhalb des Wörterbuchs schätzt ein Buchstabenmodell, wie wortähnlich es ist (Ouyang et al. 2017). Unsinn verliert diesen Vergleich fast immer, deshalb repariert Gboard viel, auch bei drei falschen Buchstaben. Der Preis: Im Emulator-Vergleich ersetzte Gboard 4,1 % der richtig getippten Wörter und 17 % der Namen (E, 0.7.0 gegen Gboard 14.2).
4. **Vorschlag: eine zweite Frage.** Satz schätzt zusätzlich, wie wahrscheinlich das Getippte genau so gemeint war. Ist das sehr unwahrscheinlich, genügt ein weniger sicherer Kandidat. Die Regel gilt nur für Getipptes, das kein Wort des Lexikons ist, ab vier Buchstaben. Jedes gültige Wort bleibt geschützt wie heute, und alles, was heute ersetzt wird, wird weiter ersetzt.
5. **Messung auf dem Held-out test14s** (einmal gemessen, drei vorher festgelegte Stufen, gegen `715ad5c`):

   | Stufe | repariert (von 30.298 Vertippern) | richtig getippt ersetzt (von 29.810) | falsches Wort für Vertipper |
   |---|---:|---:|---:|
   | heute | 53,4 % | 34 | 207 |
   | vorsichtig | 56,0 % | 37 | 295 |
   | mittel (Empfehlung) | 58,4 % | 43 | 437 |
   | **mutig (gewählt)** | **60,6 %** | **55** | **677** |

   Für das Beispiel „erster, zweiter und vierter Buchstabe auf der Nachbartaste“ (dev): **68 % → 76 / 80 / 83 %** repariert.
6. **Vier Ansätze verglichen** (dev): eine einzige gesenkte Schwelle (zerstört bei gleichem Gewinn etwa doppelt so viele richtige Wörter: 76 statt 40 bei 64 % Reparaturen), die zweite Frage (gewählt), Gboards gleichmäßiges Tastenmodell (schlechter als Satz' eigenes) und ein Tastenmodell mit breitem Rand (+0,3 Punkte, zurückgestellt). Ein fünfter Baustein löst eine andere Lücke: Dreher zusammen mit Nachbartaste (#61) findet der Decoder heute nicht; mit einer kleinen Erweiterung steigt das dort von 29 auf 69 % (nur dev, eigener Folgeschritt).
7. **Empfohlen war Stufe „mittel“, gewählt ist „mutig“.** Der Maintainer hat sich am 03.12.2026 für die mutige Stufe entschieden; sie steht seitdem im Code. Die Empfehlung lautete: „mittel“ holt auf dem Held-out gut zwei Drittel des Gewinns der mutigen Stufe (+5,0 statt +7,2 Punkte) mit weniger als der Hälfte der zusätzlichen Fehlgriffe (+9 statt +21 ersetzte richtige Wörter, +230 statt +470 falsche Wörter für Vertipper). Weil jede Stufe mehr falsche Ersetzungen zeigt als heute, lag die Entscheidung beim Maintainer. Mit „mutig“ repariert Satz auf dem Held-out 7,2 Punkte mehr als heute und ersetzt dafür 55 statt 34 von 29.810 richtig getippten Wörtern (1,85 statt 1,14 je 1.000) und gibt 677 statt 207 Vertippern ein falsches Wort.
8. **Ehrliche Einordnung.** Das schließt die Lücke zu Gboard nicht ganz. Gboards Trefferquote entsteht auch dadurch, dass es gültige Wörter und Namen überschreibt (41 von 1.000 richtigen Wörtern im Emulator-Test, Satz in der gewählten mutigen Stufe 1,85 auf test14s). Was nach diesem Schritt noch fehlt, sind vor allem fehlende und doppelte Tipps (28 % repariert), Dreher mit Nachbartaste und Vertipper, die zufällig ein gültiges Wort ergeben. Dazu stehen unten weitere Bausteine.

## Wie Gboard es macht

Öffentliche Quellen (Stufe T, gelesen, nicht nachgemessen):

- **Decoder** (Ouyang et al. 2017): Jeder Tipp bekommt für jede Taste eine Wahrscheinlichkeit aus einer Gauß-Glocke um die Tastenmitte. Ein Suchstrahl läuft Buchstabe für Buchstabe durch Wörterbuch und Sprachmodell und hält die besten Wortanfänge. Ein falscher Buchstabe kostet so viel, wie der Tipp von der Taste des richtigen Buchstabens entfernt liegt, ein fehlender, überzähliger oder vertauschter Tipp einen festen Preis. Die Zahl der falschen Buchstaben ist nicht begrenzt. Das Getippte wird also auch dann einem Wort zugeordnet, wenn mehrere Tipps auf Nachbartasten liegen.
- **Freigabe** (dieselbe Quelle): Ersetzt wird, „when the score of the best suggestion exceeds that of the literal by some margin“. Das Getippte tritt also selbst als Kandidat an. Steht es im Wörterbuch, kommt „an additional cost for correcting away from an already valid word“ dazu. Steht es nicht darin, bewertet es „a character-level model“. Die Werte nennt die Quelle nicht.
- **Tastenmodell** (Sivek & Riley 2022): eine in beide Richtungen gleich breite Glocke, Breite etwa eine halbe Taste (für Deutsch 0,50 Tastenbreiten). Persönlich angepasst werden nur die Tastenmitten.
- **Patente** US 9,830,311 (Suchstrahl über den Wörterbuchbaum mit 50 bis 200 Zuständen) und US 11,347,352 (Verschiebung der Tastenmitten aus einer Heatmap) beschreiben dasselbe Bild.
- **Beobachtet** (E, [gboard-vergleich-0.7.0.md](gboard-vergleich-0.7.0.md), Gboard 14.2.09 gegen Satz 0.7.0): Gboard repariert 89 % der Vertipper, Satz 56 %. Gboard gibt 35 von 600 Vertippern ein falsches Wort (Satz 1) und ersetzt 23 von 555 richtig getippten Wörtern (Satz 0), darunter 13 von 76 Namen.

Satz' Decoder rechnet im Kern schon wie Gboard: `TouchDecoder` bewertet jeden Tipp für jede Taste und durchsucht alle Wörter gleicher Länge und mit einem Tipp mehr oder weniger, mit beliebig vielen falschen Buchstaben. Der Unterschied liegt in der Freigabe: Satz' Gate schätzt nur, ob der Kandidat stimmt, und verlangt dafür 93,5 bis 98 %.

## Wo Satz die Wörter verliert

dev wie in den früheren Leertasten-Berichten: UD German-GSD train, UD English-EWT train, echte Tipp-Abweichungen der TSI-Schreiber 01–08, Bedingungen „normal“ und „fuzzy“ (1,6-fache Streuung), 120.022 Zeilen, Panel `3100aaf0…`. `main` mit neuronalem Kontext auf beiden Seiten gibt genau die dokumentierten Zahlen: 34.637 von 61.657 Vertippern repariert, 22 von 58.365 richtig getippten ersetzt, 374 falsche Wörter.

| Was mit den 61.657 Vertippern geschieht | Anteil |
|---|---:|
| repariert | 56 % |
| richtiges Wort ist der Kandidat, die Freigabe lehnt ab | 23 % |
| richtiges Wort in der Decoder-Liste, aber ein anderes gewinnt | 9 % |
| richtiges Wort nicht in der Liste | 5 % |
| gemeintes Wort fehlt im Lexikon | 7 % |

| Art des Vertippers | Wörter | Kandidat richtig | repariert |
|---|---:|---:|---:|
| 1 Buchstabe auf falscher Taste | 28.746 | 91 % | 69 % |
| 2 Buchstaben | 11.662 | 82 % | 61 % |
| 3 Buchstaben | 4.243 | 74 % | 57 % |
| 4 und mehr | 2.771 | 65 % | 49 % |
| Tipp fehlt oder ist doppelt | 14.235 | 58 % | 28 % |

Mit jedem falschen Buchstaben fällt die Reparatur, aber der Decoder hält gut mit. Die Freigabe lässt in jeder Zeile 16 bis 30 Punkte liegen.

**Das Beispiel erster, zweiter und vierter Buchstabe** (`touch_multi.py forced --positions 0,1,3`): Wörter aus dev-Sätzen, bei denen genau der erste, zweite und vierte Tipp auf einer Nachbartaste landen, mit echten Abweichungen der Schreiber, 12.019 Wörter.

| Stufe | repariert, normale Streuung | davon 4–6 Buchstaben | ab 7 Buchstaben | falsches Wort | repariert, unruhiges Tippen | falsches Wort |
|---|---:|---:|---:|---:|---:|---:|
| heute | 67,7 % | 63,0 % | 74,2 % | 0,7 % | 58,1 % | 0,9 % |
| vorsichtig | 75,6 % | 73,5 % | 78,6 % | 1,1 % | 66,7 % | 1,6 % |
| mittel | 80,0 % | 79,2 % | 81,2 % | 1,9 % | 71,8 % | 2,8 % |
| mutig | 83,0 % | 83,1 % | 82,9 % | 3,0 % | 75,1 % | 4,4 % |

Die Obergrenze mit dem heutigen Decoder liegt bei 85,6 % (Kandidat richtig, normale Streuung) und 77,9 % (unruhig). Die mutige Stufe schöpft sie fast aus. Heute lehnt die Freigabe bei diesen Wörtern jedes fünfte richtige Wort ab.

**Geprüft und verworfen** (alle dev):

- *Mehrfachfehler häufen sich beim echten Tippen.* Kaum: Ein Panel aus zusammenhängenden echten Tippfolgen statt einzelner Ziehungen hat 8 % mehr Wörter mit drei und 20 % mehr mit vier und mehr falschen Buchstaben (`touch_multi.py dev-seq`).
- *Das Gate ist bei mehreren Fehlern schlecht kalibriert.* Nein: Die geschätzte Sicherheit stimmt in der Kreuzvalidierung über alle Fehlerzahlen und Wortlängen.
- *Das Gate müsste wissen, wie unruhig jemand gerade tippt.* Selbst mit der wahren Streuung des Schreibers als Eingabe kein Gewinn (32.221 bis 32.801 statt 33.039 Reparaturen bei gleichen Fehlgriffen).
- *Mehr Wissen über Wortähnlichkeit* (Buchstaben-4-Gramme, Wortbildung): +0,3 bis 0,8 %, im Rauschen.

## Ansätze im Vergleich

Alle auf dev, fünffache Kreuzvalidierung über Satzblöcke, nur Wörter mit Vorgeschichte (57.765 Vertipper, 51.855 richtig getippte). Heute: 33.039 repariert (57,2 %), 21 richtig getippte ersetzt, 359 falsche Wörter.

| Ansatz | repariert | richtig getippt ersetzt | falsches Wort für Vertipper |
|---|---:|---:|---:|
| heute | 57,2 % | 21 | 359 |
| **eine Schwelle gesenkt** auf 0,90 / 0,95 | 61,3 % | 49 | 502 |
| … auf 0,85 / 0,93 | 64,2 % | 76 | 667 |
| … auf 0,80 / 0,90 | 66,7 % | 103 | 841 |
| **zweite Frage, nur Unbekanntes ab 4 Buchstaben**, Stufe vorsichtig | 59,9 % | 24 | 502 |
| … Stufe mittel | 62,5 % | 29 | 787 |
| … Stufe mutig | 64,5 % | 40 | 1.219 |
| zweite Frage für alle Wörter (erster Stand, verworfen), 50 / 2 | 67,0 % | 42 | 1.119 |
| Gboards Tastenmodell (gleich breit, 0,5 Tasten), Gate neu angepasst | 55,1 % | 31 | 374 |
| Tastenmodell mit breitem Rand, Gate neu angepasst | 57,6 % | 27 | 377 |
| Decoder liest Dreher mit Tipp-Positionen, Gate neu angepasst | 56,9 % | 24 | 348 |

- **Eine gesenkte Schwelle** kauft jeden Punkt mit richtig getippten Wörtern: bei 64 % sind es 76 statt 21. Das ist der Weg, den die früheren Nachkalibrierungen ausgereizt haben.
- **Die zweite Frage** kommt auf 64,5 % mit 40. Der Gewinn gegenüber heute kostet vor allem falsche Wörter für Vertipper. Dort stand vorher schon ein Fehler.
- **Erster Stand, verworfen:** Die zweite Frage auch für bekannte Wörter brachte auf dev noch mehr (67 %), ersetzte in der Prüfung `chat` aber richtig getippte seltene Kurzwörter durch ihre häufigen Nachbarn: „msn“ → „man“, „yo“ → „to“, „amd“ → „and“, „sus“ → „aus“; 41 → 81 / 176 / 245 von 6.629 Ziehungen je nach Stufe, mit Kontext 49 → 59 / 135 / 220 (`first-run-known-words/`, Commit `2f97efd`). Ein gültiges Wort ist kein Buchstabensalat. Deshalb bleibt für jedes Wort, das das Lexikon kennt, die heutige Regel. Unbekanntes bis drei Buchstaben bleibt ebenfalls beim Alten: dev enthält davon nur 20 richtig getippte Wörter, zu wenig für ein Urteil.
- **Gboards Tastenmodell** (gleichmäßige Glocke, 0,5 Tastenbreiten statt Satz' 0,31 × 0,22): Der richtige Kandidat steht seltener vorn (77,8 statt 79,5 % der Vertipper) und an jedem Arbeitspunkt werden 2 bis 3 Punkte weniger repariert. Satz' schmaleres, an den TSI-Daten gewähltes Modell ist besser.
- **Tastenmodell mit breitem Rand** (zwei Glocken, 80 % schmal und 20 % doppelt so breit, an den dev-Abweichungen angepasst, weil 7 % der Tipps bei normaler und 27 % bei unruhiger Streuung neben der Taste landen): Kandidat richtig 80,7 statt 79,5 %, an gleichen Arbeitspunkten +0,1 bis 0,5 Punkte. Zu wenig für einen Umbau, der auch die persönlichen Tastenmitten und die Leiste berührt. Zurückgestellt.
- **Dreher mit Nachbartaste** (#61): siehe „Weitere Bausteine“.

## Die Regel

```
ersetzen, wenn die heutige Regel ersetzt
     oder  sicher − FALSCH · gemeint − DANEBEN · max(0, 1 − sicher − gemeint) ≥ 0
```

- `sicher`: Schätzung des heutigen Gates, dass der Kandidat das gemeinte Wort ist (`SpaceGate`, `SpaceGateContext`, unverändert).
- `gemeint`: neu, Schätzung, dass das Getippte genau so gemeint war (`SpaceGateClean`, `SpaceGateCleanContext`). Gleiche Bauart wie das Gate: 120 Bäume der Tiefe 3 über dieselben 18 Eingangsgrößen, die `SpaceCorrection.touchCandidate` ohnehin berechnet. Monoton, wo die Richtung klar ist: Tipps näher an den Tasten des Getippten und ein Kandidat, der schlechter zu Tipps, Lexikon oder Kontext passt, machen „so gemeint“ nie unwahrscheinlicher. Angepasst nur auf dev, nur auf den Zeilen, für die die Regel gilt.
- `1 − sicher − gemeint` ist die Wahrscheinlichkeit, dass das Getippte ein Vertipper ist und der Kandidat trotzdem nicht stimmt.
- `FALSCH` und `DANEBEN` sind die Stufe: wie viele Reparaturen ein zerstörtes richtiges Wort und ein falsches Wort für einen Vertipper aufwiegen. Vorsichtig 100 / 4, mittel 50 / 2, mutig 30 / 1. Gewählt und im Code: mutig.
- Gilt nur, wenn das Getippte kein Wort des Lexikons ist und mindestens vier Buchstaben hat. Nie für mit Shift begonnene Wörter. Schutz durch gelernte Wörter, zurückgenommene Korrekturen (7 Tage, nach dem zweiten Mal dauerhaft) und schon einmal getippte Schreibweisen greift danach wie bisher in `SatzIME.applyCorrection`.
- Keine neuen Daten, nichts wird gespeichert. Tastatur, Leiste und Decoder unverändert. Die zweite Schätzung läuft nur, wenn die heutige Regel ablehnt, und kostet einige Mikrosekunden.

Umsetzung im Prototyp: `SpaceCorrection.correct(..., taps, ...)` (fünf Zeilen), zwei erzeugte Tabellen, `app/everyday/touch_space_clean.py` (Anpassung, Kreuzvalidierung, Abgleich Java gegen Python: größte Abweichung 2 · 10⁻¹⁶).

## Messung

Gepaart gegen `715ad5c` mit Tipp-Positionen und neuronalem Kontext auf beiden Seiten. Kandidat ist Commit `b04385a`; die Stufe setzt `--clean FALSCH,DANEBEN` ohne Änderung am Code. Mit `--clean off` entscheidet der Kandidat auf dev und in der Dreher-Prüfung Wort für Wort wie `main` (0 gewonnen, 0 verloren). In jeder Stufe ist „verloren“ 0: Was heute repariert wird, bleibt repariert.

Nach der Entscheidung steht die Stufe „mutig“ im Code (Commit `a848c6a`; die Tabellen sind neu erzeugt und bis auf den Quell-Commit im Kopf unverändert). Zur Kontrolle liefen dev, `chat`, `chat-context`, `crate` und die Dreher-Prüfung noch einmal ohne `--clean` gegen `715ad5c`: jede Zahl in jeder Gruppe gleich wie in den Läufen mit `--clean 30,1` (`results/touch-space/clean/chosen/`). test14s wurde dafür nicht noch einmal gelesen.

### Held-out test14s (einmal gemessen)

Neu, vorher nie gelesen, vor der Messung in der Held-out-Liste vergeben: GermEval-2014 NER dev (Wikipedia und Nachrichten, CC BY 4.0, sha `2ffe8405…aa05`) und WNUT-17 dev und train (Social Media, CC BY 4.0, sha `e053b752…12d8`, `731820e1…a7a5`), als laufende Wörter in Kleinschreibung getippt wie dev, TSI-Schreiber 09–16, je Sprache 15.000 Wörter, 60.108 Zeilen, Panel `9dadf245…`. Entitäten zählen als Namen (2.154 richtig getippte). Die drei Stufen standen vor der Messung in `touch_space_clean.py` (`STEPS`).

| Stufe | repariert | richtig getippt ersetzt | davon Namen | je 1.000 richtige Wörter | falsches Wort für Vertipper | Anteil der Vertipper |
|---|---:|---:|---:|---:|---:|---:|
| heute (`main`) | 16.184 (53,4 %) | 34 | 11 | 1,14 | 207 | 0,7 % |
| vorsichtig 100 / 4 | 16.957 (56,0 %) | 37 | 12 | 1,24 | 295 | 1,0 % |
| mittel 50 / 2 (Empfehlung) | 17.704 (58,4 %) | 43 | 13 | 1,44 | 437 | 1,4 % |
| **mutig 30 / 1 (gewählt)** | **18.347 (60,6 %)** | **55** | **18** | **1,85** | **677** | **2,2 %** |

Zum Vergleich Gboard im Emulator-Test: 41 ersetzte je 1.000 richtige Wörter und 5,8 % falsche Wörter für Vertipper (anderes Testset, E).

Nach Teilen, Stufe mittel: Deutsch normal 3.272 → 3.462 von 5.442 repariert, ersetzt 6 → 7 von 9.577; Deutsch unruhig 5.644 → 6.335 von 10.817, ersetzt 1 → 1 von 4.202; Englisch normal 2.568 → 2.728 von 4.420, ersetzt 20 → 25 von 10.615; Englisch unruhig 4.700 → 5.179 von 9.619, ersetzt 7 → 10 von 5.416.

Nach Teilen, Stufe mutig (gewählt): Deutsch normal 3.272 → 3.562 von 5.442 repariert, ersetzt 6 → 9 von 9.577, falsches Wort 31 → 102; Deutsch unruhig 5.644 → 6.577 von 10.817, ersetzt 1 → 3 von 4.202, falsches Wort 84 → 285; Englisch normal 2.568 → 2.800 von 4.420, ersetzt 20 → 30 von 10.615, falsches Wort 21 → 76; Englisch unruhig 4.700 → 5.408 von 9.619, ersetzt 7 → 13 von 5.416, falsches Wort 71 → 214.

**Was die neuen Ersetzungen richtig getippter Wörter sind** (nach der Messung angesehen, nicht zum Abstimmen). Von den 34 heutigen sind rund die Hälfte Tippfehler im Social-Media-Text, die richtig repariert werden („teh“ → „the“, „yoiu“ → „you“, „gettinhg“ → „getting“). Neu dazu kommen:

- vorsichtig (+3): „roxperience“ → „experience“ und „wnna“ → „wanna“ (Fehler bzw. Slang im Text), der Name „fhsu“ → „Thai“.
- mittel (+6 weitere): der Name „wefing“ → „wedding“, „zamu“ → „Sami“ und absichtliche Schreibweisen: „yeeah“ → „yeah“, „chix“ → „chic“, „fckin“ → „fuckin“, „dayzz“ → „days“.
- mutig (+12 weitere): Namen und Fremdwörter wie „sajed“ → „daher“, „moein“ → „mein“, „laurex“ → „lautes“, „woks“ → „works“, dazu „msguxx“ → „magic“, „padin“ → „pain“, „gased“ → „gases“.

Das ist die Schadensklasse dieser Regel: Namen und absichtliche Schreibweisen, die Satz noch nicht kennt, beim ersten Tippen. Bekannte Wörter trifft sie nie.

**Was die neuen falschen Wörter für Vertipper sind** (Stufe mittel, 230 neue, Stichprobe): meist das Nachbarwort des gemeinten („erhöhtr“ → „erhöhte“ statt „erhöhter“, „tjnk“ → „think“ statt „thank“, „fwxgzwitif“ → „rechtzeitig“ statt „gleichzeitig“) oder ein Wort für einen Namen, den das Lexikon nicht kennt („birmanej“ → „niemanden“ statt „Birmanen“). In jedem dieser Fälle stand vorher ein Vertipper im Text.

**Was neu repariert wird** (Stichprobe): „eentatanfem“ → „entstanden“, „sidcsdorsrrt“ → „aufgefordert“, „wurtsxhsftswachstums“ → „Wirtschaftswachstums“, „fesrlicgwn“ → „festlichen“, „sibglsaard“ → „sunglasses“, „notucws“ → „noticed“, „eibniz“ → „Leibniz“, dazu viele kurze wie „nezt“ → „next“, „maxh“ → „nach“, „dadw“ → „dass“.

### dev

120.022 Zeilen, Panel `3100aaf0…`. Die Tabellen der zweiten Frage sind auf dev angepasst, die Zahlen der vollen App-Entscheidung sind deshalb leicht geschönt; die Kreuzvalidierung steht in `results/touch-space/clean/dev-fit.json` (Wörter mit Vorgeschichte: 57,2 → 59,9 / 62,5 / 64,5 %, ersetzt 21 → 24 / 29 / 40, falsche Wörter 359 → 502 / 787 / 1.219).

| Stufe | repariert (von 61.657) | richtig getippt ersetzt (von 58.365) | davon Namen (von 4.780) | falsches Wort für Vertipper |
|---|---:|---:|---:|---:|
| heute | 34.637 (56,2 %) | 22 | 4 | 374 |
| vorsichtig | 36.229 (58,8 %) | 23 | 5 | 505 |
| mittel | 37.867 (61,4 %) | 27 | 7 | 803 |
| mutig | 39.124 (63,5 %) | 35 | 11 | 1.240 |

In der Kreuzvalidierung, nur die Gruppe, für die die Regel gilt (Getipptes außerhalb des Lexikons ab vier Buchstaben, 38.864 Vertipper und 1.196 richtig getippte Wörter mit Vorgeschichte): repariert 65,2 → 69,1 / 73,1 / 76,0 %, bei einer Obergrenze von 80,3 % (Kandidat richtig). Von den 1.196 richtig getippten unbekannten Wörtern werden 15 → 18 / 23 / 34 ersetzt (1,3 → 1,5 / 1,9 / 2,8 %). Der Gewinn verteilt sich über alle Fehlerzahlen: in der mittleren Stufe +745 bei Kandidaten mit einer Änderung, +1.190 mit zwei, +1.139 mit drei und mehr.

### Dev-Prüfungen

| Prüfung | heute | vorsichtig | mittel | mutig |
|---|---:|---:|---:|---:|
| `chat`: seltene gültige Kurzwörter ohne Kontext, ersetzt von 6.629 | 41 | 41 | 41 | 41 |
| `chat-context`: dieselben nach einem Satzanfang | 49 | 49 | 49 | 49 |
| `crate`: echte englische Rechtschreibfehler, wie geschrieben getippt, repariert von 13.693 | 5.333 | 5.703 | 6.242 | 6.776 |
| … falsches Wort | 182 | 244 | 365 | 543 |
| … richtige Schreibweise ersetzt, von 2.307 | 3 | 3 | 3 | 4 |
| `swap`: sauber getippte Dreher, repariert von 8.051 | 4.279 | 4.313 | 4.418 | 4.536 |
| … falsches Wort | 12 | 17 | 28 | 51 |
| `shift`: mit Shift getippte Wörter, repariert von 27.559 | 5.813 | | | 5.813 |

`chat` und `shift` ändern sich per Bauart nicht: Alle Wörter der Chat-Liste stehen im Lexikon, und Shift-Wörter nimmt die Regel aus. Echte Rechtschreibfehler profitieren mit (+17 % in der mittleren Stufe), obwohl dort kein Tipp daneben liegt.

### Latenz

Leertaste p95 auf dem Desktop, je ein Lauf auf ruhigem Rechner, Stufe mittel: Dreher-Prüfung 1,53 → 1,53 ms, `crate` 2,00 → 1,89 ms. Kein messbarer Unterschied. Die Stufe ändert nur zwei Zahlen in der Regel, nicht die Rechenarbeit; die Kontrollläufe der gewählten Stufe „mutig“ (nacheinander, Rechner sonst ruhig) zeigen 1,69 → 1,58 ms in der Dreher-Prüfung und 2,20 → 2,01 ms in `crate`, der Unterschied von 0,1 bis 0,2 ms zwischen den beiden Seiten ist Laufrauschen. Die zweite Schätzung sind 120 Baumdurchläufe über Größen, die ohnehin berechnet sind, und sie läuft nur, wenn die heutige Regel ablehnt. Die großen Läufe (dev, test14s) liefen parallel; ihre Zeiten in den Ergebnisdateien schwanken deshalb um ±0,2 ms und taugen nicht zum Vergleich. Auf dem Telefon nicht gemessen (U).

## Weitere Bausteine (nicht im Prototyp)

- **Dreher zusammen mit Nachbartaste (#61).** `TouchDecoder.whole` kennt beliebig viele falsche Buchstaben und einen fehlenden oder überzähligen Tipp, aber keinen Dreher. Dreher prüft nur `touchCandidate`, und nur für genau die getippten Buchstaben. Ein Dreher, bei dem zusätzlich ein Tipp daneben liegt, hat deshalb keinen Kandidaten. Versuch auf dev: Der Decoder bewertet für jedes Wort gleicher Länge auch die Lesart „zwei Nachbartipps vertauscht“ (jeder Tipp an der Taste des jeweils anderen Buchstabens, fester Preis wie für einen fehlenden Tipp). Bei den 334 dev-Wörtern mit sichtbarem Dreher und weiterem falschen Buchstaben ist der Kandidat dann in 231 statt 97 Fällen richtig (69 statt 29 %), bei reinen Drehern unverändert (358 statt 359 von 438). Im ganzen Panel sind das +0,4 Punkte Kandidat richtig, weil das Panel Dreher nur mit der angenommenen Rate von 0,2 % je Buchstabenpaar enthält. Der Umbau ändert die Decoder-Kosten, also müssen alle vier Tabellen neu angepasst und mit einem eigenen Held-out gemessen werden, dazu die Latenz von `whole`. Empfohlen als eigener Folgeschritt nach dieser Entscheidung. Der Versuch im Kern:

  ```java
  // TouchDecoder.whole, Wörter gleicher Länge: nach der geraden Summe s
  double v = swapped(cost, code, at, n, Math.min(s, bound)); if (v < s) s = v;

  /** Two neighbouring taps in the wrong order, each scored on the key of the other letter. */
  private static double swapped(double[][] cost, byte[] code, int at, int n, double bound) {
      double best = Double.MAX_VALUE, head = 0;
      for (int j = 0; j + 1 < n; j++) {
          if (head + EDIT >= bound) break;
          int a = code[at + j], b = code[at + j + 1];
          if (a != b) {
              double s = head + EDIT + cost[j][b] + cost[j + 1][a];
              for (int t = j + 2; t < n && s < bound; t++) s += cost[t][code[at + t]];
              best = Math.min(best, s);
          }
          head += cost[j][a];
      }
      return best;
  }
  // SpaceCorrection.touchCandidate: ein Wort gleicher Länge, das billiger ist als seine gerade Summe, zählt als Dreher (kinds = 3)
  ```
- **Bekannte Wörter** (Realwortfehler wie „bon“ statt „von“): Die zweite Frage würde auf dev noch einmal etwa 2.500 Reparaturen bringen, trifft aber seltene gültige Kurzwörter (siehe oben). Das braucht einen eigenen Schutz, etwa über die persönliche Häufigkeit des getippten Worts, und ist eine eigene Entscheidung.
- **Tote Zonen neben „a“ und „l“** (Issue #151): Die mittlere Buchstabenreihe hat links und rechts je eine halbe Tastenbreite ohne Funktion (`Board.spacer`). Tipps dort gehen verloren und erzeugen fehlende Buchstaben, bei normaler Streuung etwa 3,5 % der Tipps auf „a“. Fehlende Tipps sind die am schlechtesten reparierte Fehlerart (28 %). Die Fläche der Nachbartaste zuzuschlagen wäre eine Änderung am Board und braucht die Freigabe des Maintainers.
- **Unbekanntes bis drei Buchstaben** („hve“, „ls“): etwa 570 Reparaturen auf dev, aber keine Daten zum Schaden.

## Risiken und Ungeprüftes

- **Nicht auf Emulator oder Telefon geprüft (E, G: U).** Der Prototyp ist im Replay kompiliert (`javac --release 11`, K) und gemessen (R). Ob sich die gewählte mutige Stufe im Alltag richtig anfühlt, zeigt erst das Telefon. Sie ist die Stufe mit den meisten zusätzlichen Fehlgriffen; fällt das im Alltag auf, genügt für „mittel“ oder „vorsichtig“ eine Zeile in `touch_space_clean.py` (`FALSE_COST, WRONG_COST`) und ein neuer Lauf des Skripts, die Tabellen bleiben gleich.
- **Eigene Wörter, die Satz noch nicht kennt.** Die Regel trifft per Bauart nur Getipptes außerhalb des Lexikons, also auch neue Namen, Dialekt und Kürzel beim ersten Tippen. Das Held-out enthält genau solche Wörter (Namen aus Wikipedia, Nachrichten und Social Media); ihre Rate steht oben. Nach dem ersten Zurücknehmen ruht die Ersetzung 7 Tage, nach dem zweiten dauerhaft, und gelernte Wörter sind geschützt.
- **Das Panel überschätzt falsche Ersetzungen leicht**, weil Tippfehler im Quelltext und klein getippte Eigennamen als „richtig getippt“ zählen. Die gepaarten Unterschiede gelten trotzdem.
- **Alle Held-outs nutzen dieselben TSI-Schreiber 09–16.** Neu sind die Sätze, nicht die Hände.
- **Persönliche Tastenmitten** (`TouchModel`) waren in allen Läufen aus, wie in den früheren Leertasten-Messungen.
- test14s ist mit dieser Messung verbraucht.

## Nachstellen

```
KEYBOARD_CACHE=<cache> python app/everyday/touch_multi.py dev --neural out.json                               # Lagebild nach Fehlerzahl
KEYBOARD_CACHE=<cache> python app/everyday/touch_multi.py forced --positions 0,1,3 --neural [--clean 50,2|off] out.json
KEYBOARD_CACHE=<cache> python app/everyday/touch_space_clean.py app/everyday/results/touch-space/clean/dev-fit.json   # schreibt beide Tabellen
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split dev|chat|chat-context|crate|swap|shift --baseline 715ad5c --taps-baseline --neural --neural-baseline --clean 100,4|50,2|30,1 out.json
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split test14s --baseline 715ad5c --taps-baseline --neural --neural-baseline --clean 100,4|50,2|30,1 out.json   # verbraucht
```

Der Cache braucht zusätzlich zu den früheren Leertasten-Läufen `t14/germeval14-dev.tsv` (media.githubusercontent.com/media/philipp-kohl/ner-datasets/main/raw_data/germeval_14/NER-de-dev.tsv), `t14/wnut17-dev.conll` und `t14/wnut17-train.conll` (raw.githubusercontent.com/leondz/emerging_entities_17/master/emerging.dev.conll, wnut17train.conll); die Hashes prüft das Skript. Ergebnisse: `app/everyday/results/touch-space/clean/` (Stufen, Prüfungen, test14s, erster Stand, `chosen/` = Kontrollläufe der gewählten Stufe) und `app/everyday/results/touch-multi/` (Lagebild, Beispiel des Maintainers). Es stehen nur Summen darin, keine Wörter.

## Quellen

1. Ouyang, Rybach, Beaufays, Riley 2017, *Mobile Keyboard Input Decoding with Finite-State Transducers*, https://arxiv.org/abs/1704.03987
2. Sivek & Riley 2022, *Spatial Model Personalization in Gboard*, https://arxiv.org/abs/2209.11311
3. *Neural Search Space in Gboard Decoder* 2024, https://arxiv.org/abs/2410.15575
4. US 9,830,311, https://patents.google.com/patent/US9830311 · US 11,347,352, https://patents.google.com/patent/US11347352
5. [gboard-vergleich-0.7.0.md](gboard-vergleich-0.7.0.md), Testset gbv1 (nur Vergleich, nie zum Abstimmen)
