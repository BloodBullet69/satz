# Leertaste: Schwellen nach dem Gboard-Vergleich nachkalibrieren

Stand 30.11.2026 · Entscheidungsvorlage und Messbericht zu Issue #59 (Vertipper bleiben stehen, obwohl das Wort in der Leiste steht) und Issue #61 (Buchstabendreher) · Baseline `main` = `aced060` (Satz 0.7.0 plus Messbericht) · alle Zahlen Stufe **R** (Desktop-Replay), wo nicht anders genannt

## Kurzfassung

1. **Die Leertaste findet das Wort, traut sich aber nicht.** Auf dev ist das beste Wort des Touch-Decoders bei 78 % der Vertipper das richtige (48.234 von 61.657), ersetzt werden 50 %. Von den 17.233 Fällen dazwischen liegt gut die Hälfte knapp unter der Schwelle (Sicherheit 0,8 bis 0,98).
2. **Die Schwelle sitzt schon an der Grenze dessen, was die Merkmale hergeben.** Bei gleich vielen falschen Ersetzungen bringen größere Bäume, neun zusätzliche Merkmale, Gewichtung und sogar das neuronale Kontextmodell höchstens etwa 3 % mehr Reparaturen (Kreuzvalidierung auf dev, Tabelle unten, `touch_space_frontier.py`). Getrennte Schwellen für kurze, bekannte und unbekannte Wörter ändern daran kaum etwas (+0,6 %).
3. **Mehr Reparaturen gibt es also nur gegen mehr falsche Ersetzungen.** Drei vorab auf dev gewählte Varianten wurden einmal auf dem neuen Held-out **test10s** gemessen: +1,8, +5,0 und +10,3 Prozentpunkte repariert, dafür 8, 16 und 49 zusätzliche falsche Ersetzungen auf 31.239 richtig getippte Wörter. Darüber entscheidet der Maintainer.
4. **Buchstabendreher (#61):** Bei langen Wörtern repariert Satz schon 70 % (dev-Panel). Die Lücke sind kurze Wörter (14 %), deren Dreher meist selbst ein Wort ergibt (no/on, ist/its). Die Schwelle für kurze und bekannte Wörter entscheidet hier; ein eigener Übergang im Decoder ist schon vorhanden.
5. **Nach dem Review: Kombination F.** B kauft die kurzen Dreher genau mit seltenen Kurzwörtern (amd → and, msn → man, yo → to, tim → tom). F nimmt die langen Wörter von E (0,93), lockert kurze und bekannte Wörter nur auf 0,97 und lässt bekannte Wörter, die das Lexikon großschreibt (Namen, deutsche Substantive), bei 0,98. Auf dev erreicht F fast Bs Gewinn, die seltenen Kurzwörter steigen nur von 23 auf 41 statt 93. Auf dem neuen Held-out **test11s** einmal gemessen: 52,3 → 56,0 % repariert, falsch ersetzt 8 → 9 von 28.929 richtig getippten Wörtern.
6. **Empfehlung: F.** Vergleichbar mit Gboards 4,1 % falsch ersetzten richtigen Wörtern (Namen, Englisch, Chat) ist am ehesten die chat-Prüfung: heute 0,35 %, mit F 0,62 %, mit B 1,4 %.

## Ausgangslage

Im Gboard-Vergleich (`docs/research/gboard-vergleich-0.7.0.md`, Stufe E) reparierte Satz 56 % der Vertipper, Gboard 89 %. In 248 der 259 stehen gelassenen Fälle stand das Zielwort in Satz' Leiste. Die Leertaste entscheidet seit 0.6.8 mit `SpaceGate` (120 monotone Bäume über 18 Merkmale aus `SpaceCorrection.touchCandidate`, angepasst nur auf dev): Ersetzt wird ab 0,95 Sicherheit, ab 0,98 bei bekannten Wörtern und Wörtern bis drei Buchstaben (STRICT), ab 0,8, wenn die Buchstabenregeln dasselbe Wort nennen (AGREE). Die Schwellen wurden am 30.11. nach dem Review von PR #43 bewusst streng gewählt („lieber verpasst als falsch“).

gbv1 wurde hier nicht benutzt, weder zum Abstimmen noch zum Auswählen.

## Daten

- **dev** (wie Schritt C): UD German-GSD train, UD English-EWT train, TSI-Schreiber 01–08, je Sprache 30.000 laufende Wörter, Bedingungen „normal“ und „fuzzy“, 120.022 Zeilen, Panel `3100aaf0…` (zählwertgleich mit `results/touch-space/dev-fit.json` reproduziert).
- **Dev-Prüfungen:** `chat` (seltene gültige Kurzwörter wie yo, amd, msn, sauber getippt, 6.629 Züge), `crate` (echte englische Rechtschreibfehler, 16.000 Zeilen), neu `swap` (jeder siebte dev-Satz, je Wort ein Dreher zweier Nachbarbuchstaben, alle Tipps auf der gezielten Taste, 8.051 Wörter; Gegenstück zur Gruppe „dreher“ im Gboard-Vergleich).
- **test10s** (neu, Held-out, vorher nie gelesen): UD German-LIT test, UD English-CHILDES dev, UD English-ESLSpok dev und test (alle r2.17, Hashes in `touch_space.py`), TSI-Schreiber 09–16, je Sprache 15.000 Wörter, 60.078 Zeilen, Panel `90bedf38…`. Einmal gemessen mit allen drei vorab gewählten Varianten, danach verbraucht. Weil der Maintainer zwischen diesen Varianten wählt, ist test10s faktisch auch Auswahlset (Review); F wurde dort nur zum Vergleich nachgemessen. German-LIT ist Literaturgeschichte in älterem Deutsch; das macht das Set zu einem harten Test für seltene gültige Wörter (schon die Baseline ersetzt dort 41 von 14.168 richtig getippten deutschen Wörtern).
- **test11s** (neu nach dem Review, Held-out, vorher nie gelesen): XQuAD de (Kontexte, `google-deepmind/xquad` 7d30520) und die Nutzerzüge von Taskmaster-2 restaurant-search und music (`google-research-datasets/Taskmaster` d92cb6a), TSI-Schreiber 09–16, je Sprache 15.000 Wörter, 60.034 Zeilen, Panel `36fd989d…`. Ohne Wortarten, deshalb keine Namenszählung. Einmal gemessen, nur mit F, danach verbraucht. Der englische Teil wiederholt Nutzerzüge stark („nope .“): 5.011 der 30.002 englischen Zeilen sind exakte Kopien (gleiche Tipps, gleicher Kontext). Ohne sie ändert sich das Ergebnis kaum: 52,1 → 55,8 % repariert (14.884 → 15.949 von 28.587), falsch ersetzt 8 → 9 von 26.420, falsches Wort 141 → 181 (Re-Review).

## Was die Schwelle begrenzt (dev, Kreuzvalidierung)

Fünffache Kreuzvalidierung über Satzblöcke wie in `touch_space_fit.py`. Verglichen wird, wie viele Vertipper ein Modell repariert, wenn es höchstens so viele richtig getippte Wörter ersetzt (14) und höchstens so vielen Vertippern ein falsches Wort gibt (209) wie das heutige Gate mit 0,98 / 0,95. Das Budget gilt **ohne den AGREE-Zweig** (mit ihm wären es 18 / 319, die Zeile „chosen“ in `dev-fit.json`). Die Schwellen jedes Modells werden dafür auf dev frei gewählt. `app/everyday/touch_space_frontier.py` wiederholt alle Zeilen außer den neun Merkmalen und den 500 Bäumen Tiefe 6 (Ergebnis `results/touch-space/recal/frontier.json`); diese beiden liefen einmal mit von Hand ergänztem Code und sind für andere Prüfungen Stufe U.

| Ansatz | repariert bei gleichem Budget |
|---|---:|
| heutiges Gate (120 Bäume, Tiefe 3) | 28.990 |
| 300 Bäume Tiefe 4 / 300 Tiefe 5 / 500 Tiefe 6 (U) | 29.048 / 29.001 / 28.923 |
| + neun Merkmale (mittlere Buchstabenwahrscheinlichkeit, Zahl naher Kandidaten, größte Einzeltipp-Kosten, Prior des Getippten, Großschreibung, Sprache, Wortähnlichkeit des Kandidaten, Präfix, Art des Zweiten), einzeln (U) | höchstens 29.048 |
| alle neun zusammen (U) | 28.714 |
| Fehlklassen dreifach gewichtet | 29.106 |
| + neuronaler Kontext (Kosten von Kandidat und Getipptem aus `Predictor.scores[]`) | 29.775 (+2,7 %) |
| drei getrennte Schwellen (bekannt ab 4, bis 3 Buchstaben, unbekannt ab 4) | 29.152 (+0,6 %) |

Der neuronale Kontext wäre der einzige messbare Gewinn ohne zusätzliche Fehlgriffe. Er bräuchte eine Verbindung von `Predictor` zur Leertaste (SatzIME und Predictor liegen gerade bei der Persönlichkeits-Engine, PR #56) und bringt pro Wortgruppe kaum etwas. Er ist hier nicht umgesetzt, sondern als Folgeaufgabe notiert.

Wo die verpassten Reparaturen liegen (dev, Kandidat richtig, nicht ersetzt, nach Sicherheit des Gates): 2.084 unter 0,5, 4.607 von 0,5 bis 0,8, 3.878 von 0,8 bis 0,9, 4.105 von 0,9 bis 0,95, 2.559 von 0,95 bis 0,98. In denselben Bereichen liegen 399, 107, 46 und 16 richtig getippte Wörter, deren bester anderer Kandidat ebenso sicher aussieht (meist seltene Namen und Wörter außerhalb des Lexikons wie „heiningen“, „sichtete“, und Kurzwortpaare wie if/of, us/is, go/to).

## Buchstabendreher (#61)

`touch_space.py --split swap`, heutiges Gate: lange Wörter (ab 4 Buchstaben) 3.370 von 4.800 repariert (70 %), kurze 454 von 3.251 (14 %). Bei kurzen Wörtern ist der Dreher in 1.769 von 1.989 verpassten Fällen mit richtigem Kandidaten selbst ein bekanntes Wort (no/on, an/na, ist/its), dort gilt STRICT. Der Decoder schlägt den Dreher schon als eigenen Kandidaten vor (Kosten der getippten Buchstaben plus ein Edit). Mehr Dreher-Reparaturen kommen deshalb nur über die Schwelle für kurze und bekannte Wörter, also über dieselbe Abwägung wie bei #59. Die Annahme von 0,2 % Drehern je Buchstabenpaar im Trainings-Panel blieb unverändert; sie ist nicht gemessen und würde mit einem anderen Wert nur das Vorwissen verschieben.

## Varianten

Vor dem test10s-Lauf auf der dev-Kreuzvalidierung gewählt, je ein Punkt auf der Grenze bei etwa +3, +9 und +41 falschen Ersetzungen in der dev-Kreuzvalidierung. Das angepasste Gate (Tabellen) bleibt bitgleich, nur die zwei Schwellen ändern sich. AGREE bleibt 0,8.

- **E** STRICT 0,98, THRESHOLD 0,93: nur unbekannte Wörter ab 4 Buchstaben werden lockerer (der häufigste Alltagsbefund sind komplexe Wörter).
- **B** STRICT 0,96, THRESHOLD 0,94: beide Gruppen etwas lockerer. Gibt einen Teil der STRICT-Verschärfung aus dem Review von PR #43 zurück.
- **D** STRICT 0,93, THRESHOLD 0,90: deutlich lockerer.

Gepaart gegen `aced060` mit Tipp-Positionen auf beiden Seiten (`--taps-baseline`), gleiche Eingaben:

| Variante | Set | repariert | richtig getippt falsch ersetzt | davon Namen | falsches Wort für Vertipper | gewonnen / verloren |
|---|---|---|---|---|---|---|
| E | dev | 31.041 → 32.218 von 61.657 (50,3 → 52,3 %) | 17 → 21 von 58.365 | 2 → 3 | 321 → 376 | 1.177 / 0 |
| E | **test10s** | 13.307 → 13.825 von 28.839 (46,1 → 47,9 %) | 50 → 58 von 31.239 | 0 → 0 | 204 → 238 | 518 / 0 |
| B | dev | 31.041 → 33.670 (50,3 → 54,6 %) | 17 → 25 | 2 → 4 | 321 → 406 | 2.629 / 0 |
| B | **test10s** | 13.307 → 14.741 (46,1 → 51,1 %) | 50 → 66 | 0 → 0 | 204 → 259 | 1.434 / 0 |
| D | dev | 31.041 → 36.809 (50,3 → 59,7 %) | 17 → 50 | 2 → 12 | 321 → 578 | 5.768 / 0 |
| D | **test10s** | 13.307 → 16.276 (46,1 → 56,4 %) | 50 → 99 | 0 → 0 | 204 → 362 | 2.969 / 0 |

| **F** | dev | 31.041 → 33.385 (50,3 → 54,1 %) | 17 → 24 | 2 → 4 | 321 → 407 | 2.344 / 0 |
| F | test10s (nachgemessen, Auswahlset) | 13.307 → 14.486 (46,1 → 50,2 %) | 50 → 65 | 0 → 0 | 204 → 253 | 1.179 / 0 |
| **F** | **test11s** | 16.263 → 17.408 von 31.105 (52,3 → 56,0 %) | 8 → 9 von 28.929 | – | 149 → 190 | 1.145 / 0 |

Die dev-Zahlen sind mit dem auf ganz dev angepassten Gate gemessen (in-sample), die Kreuzvalidierung oben ist die ehrlichere dev-Schätzung. Auf test10s stammen die zusätzlichen falschen Ersetzungen von E alle aus dem deutschen Teil (älteres Literaturdeutsch), bei B 6 deutsche normal, 3 deutsche fuzzy, 7 englische normal.

Dev-Prüfungen, gleiche Paarung:

| Variante | chat: sauber getippte seltene Kurzwörter ersetzt | crate: echte Rechtschreibfehler repariert | crate: richtige Schreibung ersetzt | crate: falsches Wort | Dreher kurz | Dreher lang |
|---|---|---|---|---|---|---|
| heute | 23 von 6.629 | 4.820 von 13.693 | 2 von 2.307 | 150 | 454 von 3.251 | 3.370 von 4.800 |
| E | 23 | 5.332 | 3 | 182 | 454 | 3.426 |
| B | 93 | 5.108 | 2 | 163 | 730 | 3.421 |
| D | 167 | 5.803 | 6 | 240 | 949 | 3.513 |
| **F** | 41 | 5.333 | 3 | 182 | 616 | 3.431 |

Bei B entfallen die 70 zusätzlichen chat-Ersetzungen vollständig auf vier Wörter: amd → and 34, msn → man 19, yo → to 10, tim → tom 7 (Review). Auf test10s sind Bs 16 zusätzliche Fälle 7× haf → had (Transkription), 5 historische Schreibungen (sublimazion, stehn, andre …) und 4 echte Verwechslungen gültiger Wörter (deklamieren → reklamieren, lüste → küste, marter → matter, kömmt → könnt). Latenz: nur Schwellen, kein zusätzlicher Rechenschritt; Host-p95 der Leertaste auf test10s 0,85 ms vorher und nachher.

## Kombination F (nach dem Review)

Das Review zeigte, dass B die kurzen Dreher (454 → 730) genau mit der Fehlerklasse kauft, wegen der STRICT im Review von PR #43 auf 0,98 stand, und dass E bei echten Rechtschreibfehlern sogar mehr repariert als B. Gesucht war deshalb eine Kombination, die Bs Gewinn ohne diese Kosten bringt. Geprüft auf dev, chat und swap (alles Entwicklungsdaten), ohne Held-out:

- **Schutz nach Seltenheit des Getippten** (bekanntes Wort unter einer Häufigkeit bleibt bei 0,98): hält chat bei 23, verliert aber fast den ganzen Gewinn bei kurzen Drehern. Grund: viele Dreher („hte“, „edr“, „edn“, „fo“, „dei“) stehen mit winziger Häufigkeit selbst im Lexikon und sind von amd, msn und yo über die Häufigkeit nicht zu trennen. Verworfen.
- **Schutz großgeschriebener Wörter** (bekanntes Wort, das das Lexikon großschreibt: Namen wie „tim“, deutsche Substantive): trifft genau „tim“. amd, msn und yo stehen klein im Lexikon und lassen sich mit Lexikon-Angaben nicht von den Dreher-Einträgen unterscheiden; diesen Schutz liefert erst der eigene Wortschatz (Persönlichkeits-Engine Stufe 4) oder die Rücknahme-Sperre.
- **F = E für lange Wörter (0,93) + 0,97 für kurze und bekannte Wörter + 0,98 für großgeschriebene bekannte Wörter.** Auf dev 2.344 statt Bs 2.629 zusätzliche Reparaturen, chat 41 statt 93 (zusätzlich nur yo → to 10 und amd → and 8), kurze Dreher 616 statt 730, echte Rechtschreibfehler wie E (5.333). Neu im Code ist nur `SpaceGate.CAPITALIZED` und eine Zeile in `SpaceCorrection.correct`.

F wurde danach einmal auf test11s gemessen (Tabelle oben): +3,7 Punkte repariert, 1 zusätzliche falsche Ersetzung auf 28.929 richtig getippte Wörter, 41 zusätzliche falsche Wörter für Vertipper auf 31.105.

## Abwägung und Empfehlung

Alle drei Varianten ersetzen mehr richtige Wörter als heute. Das entscheidet der Maintainer. Zählt man auf test10s jede gewonnene Reparatur einfach, jedes falsche Wort für einen Vertipper ebenfalls einfach und jede falsche Ersetzung eines richtigen Worts w-fach, liegt B vor E, solange w unter etwa 110 liegt, und D vor B, solange w unter etwa 43 liegt. Die Entscheidung hängt also daran, wie schwer ein Fehlgriff wiegt. D verdoppelt die falschen Ersetzungen richtiger Wörter (50 → 99) und ersetzt 2,5 % der sauber getippten seltenen Kurzwörter der chat-Prüfung; das würde man im Alltag bemerken. Im Alltag kommen Schutzmechanismen hinzu, die das Replay nicht abbildet: Wörter, die schon im selben Feld stehen, eigene Wörterbucheinträge und gelernte Wörter werden nie ersetzt, und eine zurückgenommene Ersetzung ruht 7 Tage und nach der zweiten Rücknahme dauerhaft. Wiederkehrende Namen und Chat-Wörter eines Schreibers begrenzen sich dadurch selbst.

**Empfehlung F** nach dem Grundsatz „eine falsche Ersetzung wiegt schwerer als ein verpasster Vorschlag“: knapp 90 % von Bs Gewinn auf dev, auf dem frischen test11s fast keine zusätzliche falsche Ersetzung richtiger Wörter, und die seltenen Kurzwörter steigen deutlich weniger als bei B. Gegen F spricht dasselbe in kleinerem Maß: yo → to (10) und amd → and (8) kommen in der chat-Prüfung zusätzlich vor (23 → 41 von 6.629), msn und tim bleiben wie heute. Bleibt der Maintainer lieber bei null zusätzlichen Kurzwort-Fehlgriffen, ist E die Wahl (lange Wörter, chat unverändert).

Unabhängig von der Wahl schließt keine Schwelle die Lücke zu Gboard (89 %): Gboard ersetzte im Vergleich 4,1 % der richtig getippten Wörter, Namen, englischen und Chat-Wörter. Am ehesten vergleichbar ist die chat-Prüfung (andere Wörter, nur als Größenordnung): heute 0,35 %, mit E 0,35 %, mit F 0,62 %, mit B 1,4 %, mit D 2,5 %. Die größeren Hebel liegen anderswo:

- **#58** Shift-Wörter: 114 von 600 Vertippern im Vergleich, Satz 0 %. Neue Ersetzungsart, braucht die Freigabe des Maintainers.
- **#60** fehlende Umlaute, ebenfalls neue Ersetzungsart.
- **Persönlichkeits-Engine Stufe 4** (Leertaste und Decoder mit dem eigenen Wortschatz, Held-out test9p-c reserviert): Wer ein Wort selbst schreibt, ist davor geschützt; damit wird eine lockerere Schwelle sicherer.
- **Neuronaler Kontext an der Leertaste** (+2,7 % bei gleichen Fehlgriffen auf dev), nach PR #56, eigene gepaarte Messung.

## Ungeprüft

- Emulator und gbv1 (Stufe E) mit der gewählten Variante: nach der Wahl des Maintainers.
- Telefon (G), echte Schreiber, Großschreibung: das Panel tippt alles klein, Shift-Wörter (#58) entscheidet die Leertaste weiterhin nicht.
- Die chat- und crate-Prüfungen sind Entwicklungshilfen auf dev-Schreibern, keine Held-outs.

## Wiederholen

```
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split dev --baseline aced060 --taps-baseline out.json
# --split test10s | test11s | chat | crate | swap; --gate STRICT,THRESHOLD[,CAPITALIZED] für Varianten (B: 0.96,0.94), ohne --gate gilt SpaceGate.java (F)
KEYBOARD_CACHE=<cache> python app/everyday/touch_space_frontier.py frontier.json   # Grenz-Tabelle, ca. 20 min
KEYBOARD_CACHE=<cache> python app/everyday/touch_space_fit.py app/everyday/results/touch-space/dev-fit.json   # erzeugt SpaceGate.java, Tabellen bitgleich
```

Ergebnisse: `app/everyday/results/touch-space/recal/` (je Split und Variante, nur Zählwerte; F-Dateien vom Arbeitsstand, der als `SpaceGate.java`/`SpaceCorrection.java` dieses PRs committet ist).
