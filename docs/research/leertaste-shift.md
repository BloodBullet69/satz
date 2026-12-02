# Leertaste korrigiert auch mit Shift getippte Wörter

Stand 01.12.2026 · Messbericht und Entscheidungsvorlage zu Issue #58 · Baseline `main` = `db81b3c` (nach 0.7.3, mit dem neuronalen Kontext aus PR #71) · alle Zahlen Stufe **R** (Desktop-Replay), wo nicht anders genannt

## Kurzfassung

1. **Befund (E, Gboard-Vergleich gbv1):** Von 600 Vertippern waren 114 mit Shift begonnen (deutsche Substantive, Namen mitten im Satz). Satz korrigierte keinen davon, Gboard 94. Ursache: `Reason.CASING` sperrt jedes Wort mit einem von Hand gesetzten Großbuchstaben.
2. **Änderung:** Ein Wort mit großem Anfangsbuchstaben und sonst kleinen Buchstaben, das nicht automatisch großgeschrieben wurde, prüft jetzt das Gate der Leertaste, aber eng: Das Ziel muss ein Wort sein, das das Lexikon selbst großschreibt; das Getippte darf kein bekanntes Wort sein; die Buchstabenregeln ersetzen allein nichts; es gilt die strengste Schwelle (`CAPITALIZED`, 0,98), dieselbe wie für bekannte Namen und Substantive.
3. **dev (Shift-Prüfung, 43.330 Zeilen):** repariert 0 → 5.813 von 27.559 Vertippern (21 %), richtig getippte ersetzt 0 → 5 von 15.771 (0,32 je 1.000; vier davon sind Tippfehler im Korpus selbst), davon Namen 2 von 7.440, falsches Wort für Vertipper 0 → 21.
4. **Held-out test13s, einmal gemessen:** repariert 0 → 2.608 von 11.945 (22 %), richtig getippte ersetzt 0 → 7 von 7.162 (davon 4 Tippfehler im Korpus, echt falsch 3), davon Namen 3, falsches Wort 0 → 18.
5. Alles klein Getippte entscheidet die Leertaste bitgleich wie vorher (dev, 120.022 Zeilen, 0 Unterschiede).
6. Weil eine neue Art automatischer Ersetzung entsteht und die Rohzahl falscher Ersetzungen von 0 steigt, entscheidet der Eigentümer. **Empfehlung: übernehmen (Schwelle 0,98).**

## Was sich ändert

`SpaceCorrection.correct(..., taps, ...)`, nur mit Tipp-Positionen:

- `shifted` = nicht automatisch großgeschrieben, Getipptes ist `Predictor.upper` der Kleinschreibung (erster Buchstabe groß, Rest klein). „HAUS“, „HAus“ oder automatisch Großgeschriebenes am Satzanfang sind nicht betroffen.
- Die festen Regeln laufen wie bei automatischer Großschreibung. Ist das Getippte ein bekanntes Wort, oder würde eine feste Regel allein entscheiden (häufige Vertipper, Drei-Buchstaben-Regeln, Übungs-Reparaturen, Sonderzeichen), bleibt das Wort stehen (`Reason.CASING` wie bisher).
- Sonst wählt der Touch-Decoder den Kandidaten wie für klein Getipptes (mit Satzkontext und neuronalen Anteilen, wenn vorhanden). Ersetzt wird nur, wenn das Lexikon den Kandidaten großschreibt und das Gate ihn mindestens mit `CAPITALIZED` (0,98, `SpaceGate` wie `SpaceGateContext`) bewertet oder die Buchstabenregeln dasselbe Wort nennen (AGREE wie bisher). Ausgabe großgeschrieben.
- Ohne Tipp-Positionen (wieder aufgesuchtes Wort, geschütztes Feld, langer Druck) bleibt alles wie bisher.
- Unverändert: gelernte und persönliche Wörter schützen weiter nach der Entscheidung (`SatzIME.applyCorrection`: `keepsSpelling`, `previouslyTyped`, abgelehnte Ersetzungen), Rückgängig wie bisher, keine neuen Daten, nichts wird gespeichert, Tastatur und Leiste unverändert.

## Daten und Vorgehen

- **Shift-Prüfung `--split shift` (dev):** jeder zweite dev-Satz (UD German-GSD train, UD English-EWT train, TSI-Schreiber 01–08), daraus jedes Wort nach dem ersten, das als Großbuchstabe plus Kleinbuchstaben geschrieben ist, je Sprache bis 7.500 Wörter. Getippt wie das Hauptpanel (echte Tipp-Streuung, „normal“ und „fuzzy“, 0,2 % Dreher), danach der erste getippte Buchstabe groß, `autoCapital` falsch. PROPN zählt als Name. Panel `c1de9feb…`.
- **test13s** (neu, vorher nie gelesen, in der Held-out-Liste reserviert vor der Messung): GermEval-2014-NER Test (Wikipedia und Nachrichten, CC BY 4.0, 5.100 Sätze, sha `ec6e6adc…301b`) und WNUT-17 Test (Social Media, CC BY 4.0, sha `2aa79b76…78f0`), Entitäten zählen als Namen, TSI-Schreiber 09–16. Nur die Shift-Prüfung, 19.107 Zeilen, Panel `d1ab19ef…`. Einmal gemessen mit der auf dev gewählten Schwelle, danach verbraucht.
- Gepaart gegen `db81b3c` mit Tipp-Positionen und neuronalem Kontext auf beiden Seiten (`--taps-baseline --neural --neural-baseline`, neu: das Modell läuft auch auf der Baseline-Seite, weil `main` es seit PR #71 an der Leertaste nutzt).
- Wahl der Schwelle nur auf dev, nach der Regel: richtig getippte Wörter dürfen nicht häufiger ersetzt werden als heute bei klein Getipptem auf dev (22 von 58.365 = 0,38 je 1.000).

## Schwellen auf dev (Shift-Prüfung)

| Schwelle für Shift-Wörter | repariert (von 27.559) | richtig getippt ersetzt (von 15.771) | davon Namen | falsches Wort für Vertipper |
|---|---:|---:|---:|---:|
| 0,935 / 0,97 (wie klein Getipptes) | 8.496 | 15 (0,95 ‰) | 9 | 56 |
| 0,95 | 8.053 | 13 | 7 | 45 |
| 0,96 | 7.651 | 10 | 6 | 37 |
| 0,97 | 7.000 | 8 (0,51 ‰) | 4 | 28 |
| **0,98 = CAPITALIZED (gewählt)** | **5.813** | **5 (0,32 ‰)** | **2** | **21** |

Die fünf Ersetzungen richtig getippter Wörter bei 0,98 (angesehen nach der Wahl): „Louisianna“ (2×), „Itallien“ und „Wehwechen“ sind Schreibfehler im Korpus, die zum richtigen Wort werden; echt falsch ist nur „Geizes“ → „Geistes“.

## Ergebnis gepaart gegen db81b3c

| Set | repariert | richtig getippt ersetzt | davon Namen | falsches Wort für Vertipper | Leertaste p95 Desktop (Shift-Wörter) |
|---|---|---|---|---|---|
| dev Shift | 0 → 5.813 von 27.559 | 0 → 5 von 15.771 | 0 → 2 | 0 → 21 | 0,005 → 1,32 ms |
| dev Hauptpanel (klein) | 34.637 → 34.637 von 61.657 | 22 → 22 von 58.365 | 4 → 4 | 374 → 374 | 1,12 → 1,14 ms (Rauschen) |
| **test13s Shift** | **0 → 2.608 von 11.945** | **0 → 7 von 7.162** | **0 → 3** | **0 → 18** | 0,007 → 1,29 ms |

test13s nach Teilen: Deutsch normal 987 von 3.506 repariert, fuzzy 1.482 von 6.214, ersetzt 6 von 5.287; Englisch normal 57 von 725, fuzzy 82 von 1.500, ersetzt 1 von 1.875. Englische Shift-Wörter sind fast nur Namen, und das Lexikon kennt wenige davon großgeschrieben, deshalb der kleine Gewinn dort. Die sieben Ersetzungen richtig getippter Wörter (nach der Messung angesehen, nicht zum Abstimmen): „Märzt“ (2×), „Licoln“, „Marcusb“ sind Tippfehler im Korpus und werden richtig; echt falsch sind „Äderung“ → „Änderung“, „Zutritts“ → „Zutritt“ und der Name „Verbindingen“ → „Verbindungen“ (3 von 7.162, 0,42 ‰).

Die Latenz steigt nur für Shift-Wörter, die vorher sofort abgelehnt wurden; sie rechnen jetzt wie klein getippte Wörter (Desktop p95 rund 1,3 ms, R). Telefon ungemessen (U).

## Abwägung und Empfehlung

Mit Shift getippte Vertipper waren der größte einzelne Abstand zu Gboard im Deutschen. Die enge Variante repariert auf beiden Sets gut ein Fünftel davon und ersetzt richtige Wörter etwa so selten wie die Leertaste heute bei klein Getipptem. Die Kosten sind seltene gültige Formen, die das Lexikon nicht kennt (Genitiv „Zutritts“, „Geizes“), und Namen außerhalb des Lexikons, die einem großgeschriebenen Lexikonwort sehr nahe sind. Rückgängig sperrt eine Ersetzung wie bisher 7 Tage, beim zweiten Mal dauerhaft. **Empfehlung: übernehmen**, mit Emulatorprüfung (Shift-Wort mit Vertipper, richtiger Name, Passwortfeld) vor dem Merge. Mutiger (0,935 wie klein Getipptes) brächte 8.496 statt 5.813 auf dev, aber dreimal so viele Ersetzungen richtiger Wörter; nicht empfohlen.

## Nach Review und Emulator (01.12.)

- **Emulator (E, 1ffb325):** VERIFY typing grün; „mit Maria“ bleibt, Passwortfeld unverändert, Rückgängig sperrt dauerhaft. „ein Hasus“ → „Haus“, aber „das Hasus“ bleibt. Ursache (R, Einzelfall mit Tipps genau auf den Tastenmitten): Ein eingeschobener Buchstabe weit weg von jeder Nachbartaste ist für das Gate unsicher; nach „ein“ liegt „Haus“ bei 0,82 und wird nur übernommen, weil die Buchstabenregeln dasselbe Wort nennen (AGREE 0,8), nach „das“ bei 0,80 knapp darunter. **Klein getippt „hasus“ entscheidet die Leertaste genauso** (gleiche Werte); das ist kein Fehler der Shift-Regel, sondern die allgemeine Vorsicht des Gates bei eingeschobenen Buchstaben. Nicht in diesem PR gelockert.
- **Review:** Richtig getippte Genitive, die das Lexikon nicht kennt („Feierabends“, „Zutritts“, „Wolfgangs“), wurden um das End-s gekürzt. Neu: Für Shift-Wörter ersetzt die Leertaste nie durch das Wort ohne End-s. dev Shift-Prüfung danach unverändert (5.813 repariert, 5 ersetzt, R); „Zutritts“ aus test13s bliebe damit stehen (T, test13s nicht erneut gemessen).
- Präzisierungen: Bei Übereinstimmung mit den Buchstabenregeln genügt wie bisher AGREE 0,8 statt 0,98. Ist die automatische Großschreibung abgeschaltet, gilt auch ein von Hand großgeschriebenes Wort am Satzanfang als Shift-Wort. Wörter mit mehreren Großbuchstaben und die Feststelltaste sind ungemessen und bleiben gesperrt.

## Ungeprüft

- Telefon (G), Emulator (E, beantragt), Latenz auf dem Gerät.
- Wörter, die mit Shift beginnen und weitere Großbuchstaben haben (Abkürzungen, „McDonald“), und Feststelltaste: unverändert gesperrt (T).
- gbv1 (Gboard-Vergleich) nicht benutzt; der Emulatorlauf kann den Anfang von gbv1 nur zum Vergleich wiederholen.

## Wiederholen

```
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split shift --baseline db81b3c --taps-baseline --neural --neural-baseline out.json
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split test13s --baseline db81b3c --taps-baseline --neural --neural-baseline out.json   # verbraucht
```

Der Cache braucht zusätzlich zu PR #71 `t13/germeval14-test.tsv` (media.githubusercontent.com/media/philipp-kohl/ner-datasets/main/raw_data/germeval_14/NER-de-test.tsv) und `t13/wnut17-test.conll` (raw.githubusercontent.com/leondz/emerging_entities_17/master/emerging.test.annotated); die Hashes prüft das Skript. Ergebnisse: `app/everyday/results/touch-space/shift/` (die Schwellen-Varianten wurden mit vorübergehend geänderter Schwelle im Arbeitsbaum gemessen, `worktree_dirty`).
