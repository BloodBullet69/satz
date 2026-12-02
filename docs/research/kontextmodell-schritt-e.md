# Kontextmodell · Schritt E des Gboard-Plans · Entscheidungsvorlage

Stand 30.11.2026. Auftrag: prüfen und, wenn messbar besser, ein kleines offline Kontextmodell einbauen (unter rund 30 MB APK-Zuwachs, freizügige Lizenz), das die Wortvorhersage und die Auswahl unter den Decoder-Kandidaten aus dem Satzkontext verbessert, auf Deutsch und Englisch. Mindestens zwei Ansätze vergleichen. Plan dazu: [gboard-fuzzy-weg.md](gboard-fuzzy-weg.md), Abschnitt E.

Nachweisstufen wie in [CONTRIBUTING.md](../../CONTRIBUTING.md): **G** Telefon · **E** Emulator · **R** Desktop-Replay · **K** kompiliert · **T** theoretisch · **U** ungeprüft.

## 1. Kurzfassung

- Satz hat bereits ein neuronales Kontextmodell (`context.onnx`, 12 MB). Es wirkt aber nur auf die Fortsetzungen in der Vorschlagsleiste. **Der Touch-Decoder, die Mehrfachfehler-Reparatur und die Leertaste wählen ihre Kandidaten ohne Satzkontext** (die Leertaste nutzt nur die N-Gramm-Zähler). Der Harness der bisherigen Messungen nutzt das Modell seit PR #39 so wie die App; der Review-Befund dazu ist behoben (R, nachgerechnet).
- **Ansatz A, umgesetzt in diesem PR:** Die Leiste bewertet die Kandidaten des Touch-Decoders und die gewohnten Fortsetzungen gemeinsam, mit dem Satzkontext an der Stelle des Lexikon-Priors. Kein neues Modell, 0 MB, keine neue Abhängigkeit. Ergebnis auf dem neuen Held-out test8e (R): gesparte Buchstaben **+8,8 %** (34.471 → 37.521 von 121.574), gemeintes Wort nach zwei Tipps in den ersten drei Plätzen 7.955 → 9.617 von 20.397 (1.806 gewonnen, 144 verloren), vertippte Wörter am Wortende in den ersten drei Plätzen 9.974 → 10.380 von 11.910 (604 gewonnen, 198 verloren), korrekt getippte 11.909 → 11.912 von 12.102 (21 gewonnen, 18 verloren). Das nächste Wort vor dem ersten Tipp bleibt gleich. Auf dem Desktop sinkt die Rechenzeit der Leiste je Tipp im p95 oder bleibt gleich, im Median steigt sie um 0,15 bis 0,42 ms.
- **Ansatz B, nicht umgesetzt:** ein größeres Kontextmodell mit mehr deutschem Wortschatz. Das heutige Modell kennt nur 16.382 Wörter und deckt damit 70 % der deutschen laufenden Wörter ab (Englisch 92 %). In der Cloud lässt es sich nicht trainieren (Lehrermodell und Trainingsdaten sind dort nicht erreichbar, keine GPU). Es braucht den Windows-PC und als Austausch eines Kernmodells die Freigabe des Maintainers.
- **Ansätze C und D, gemessen und verworfen:** das Gewicht des neuronalen Modells in der Mischung ändern (kein Gewinn) und schon am Satzanfang vorhersagen (3 Treffer bei 232 Satzanfängen).
- **Empfehlung:** A mergen. B als eigenen Schritt auf dem PC nur dann, wenn der Maintainer es will; die Messung dafür steht mit `context_bench.py` bereit.

## 2. Was die App heute nutzt

`Predictor.context()` rechnet nach jedem Wort eine Bewertung `scores[]` für alle 236.369 Wörter des Lexikons aus dem aktuellen Satz (höchstens 12 Wörter, `SatzIME.contextOf`):

| Baustein | Quelle | Größe | Wirkt auf |
|---|---|---|---|
| Wortliste, Prior, 4-Gramm-Zähler mit Rückfall | `lex.pack` | 55 MB | alles |
| Neuronales Modell: 2 Attention-Blöcke, Breite 128, Fenster 12 Wörter, Vokabular 16.382 Wörter plus Endungs-Hashes, aus Qwen3-0.6B destilliert (`app/engine2/`) | `context.onnx` | 12 MB | `scores[]`, mit Gewicht 1,2 auf seine Wahrscheinlichkeiten |
| Wörter und Folgen aus dem aktuellen Textfeld, gelernte Wörter | Arbeitsspeicher, Vault | – | `scores[]` |

Wer `scores[]` nutzt (T, Code gelesen; R, Ablation in Abschnitt 5):

| Stelle | Satzkontext | Neuronales Modell |
|---|---|---|
| Fortsetzungen der Leiste (`Predictor.suggest(prefix, …)`) | ja | ja |
| Touch-Decoder in der Leiste (`TouchDecoder`, seit 0.6.6) | **nein**, nur Prior | nein |
| Mehrfachfehler-Vorschläge (`FuzzyRepair.suggest`) | nein | nein |
| Leertaste (`SpaceCorrection`, `SpaceGate`) | N-Gramm-Zähler | nein |

Bis 0.6.8 teilten sich Decoder und Fortsetzungen die drei Plätze nach einer festen Regel (erster Platz Fortsetzung, dann Decoder-Wörter mit einer Kostenmarge). Der Decoder konnte ein Wort, das im Satz sehr wahrscheinlich ist, nicht vorziehen, und die Fortsetzungen wussten nichts von den Tipp-Positionen.

## 3. Messung

`app/everyday/context_bench.py`, Aufbau wie `touch_strip.py` (TSI-Abweichungen echter Schreiber, „normal“ ×1,0 und „fuzzy“ ×1,6, 1 % ausgelassene und 0,5 % doppelte Tipps), aber jedes laufende Wort echter Sätze zählt, mit dem Satz davor als Kontext, je Gruppe 3.000 Wörter. Alles läuft durch die echten Klassen der App (`Predictor`, `TouchDecoder`, `FuzzyRepair`, ONNX Runtime 1.20.0) mit den Assets des Repositorys. Die Leiste füllt wie `SatzIME.predict` leere Plätze mit Ganzwort-Reparaturen.

Gemessen wird je Gruppe:

- **Nächstes Wort:** steht das gemeinte Wort vor dem ersten Tipp in der Leiste (nur wenn der Satz schon ein Wort hat, wie in der App).
- **Frühe Erkennung:** steht es genau nach dem 1., 2., 3. Tipp in den ersten drei Plätzen, und nach dem 4. Tipp bei Wörtern ab 5 Buchstaben.
- **Gesparte Buchstaben:** wie viele Buchstaben man nicht tippen muss, wenn man das Wort antippt, sobald es in den ersten drei Plätzen steht.
- **Wortende:** vertippte und korrekt getippte Wörter in den ersten drei Plätzen und auf Platz 1, jeweils mit gewonnenen und verlorenen Wörtern.
- **Latenz** auf dem Desktop je Tipp und je Neuberechnung des Kontexts, nur aus seriellen Läufen.

| Split | Texte | Schreiber | Zweck |
|---|---|---|---|
| dev8 | UD German-GSD train, UD English-EWT train, Denglisch-Reddit (Hälfte mit geradem Hash) | TSI 01–08 | alle Entscheidungen und Konstanten |
| **test8e** | 10kGNAD-Nachrichten aus `train.csv` (DE), XQuAD-Absätze und -Fragen (EN), GermEval-2018-Tweets (Chat), Taskmaster-1-Nutzerzeilen (Chat EN) | TSI 09–16 | einmal gemessen, danach verbraucht |

Die test8e-Texte hat kein früheres Satz-Panel benutzt; ihre Dateien sind per SHA-256 im Skript eingefroren. `touch_personal.py` hat für test8d auf 10kGNAD `test.csv` gemessen; der eine Artikel und die 125 Sätze, die `train.csv` mit `test.csv` teilt, sind hier ausgeschlossen (nachgezählt: kein gemeinsamer Satz bleibt). 10kGNAD steht unter CC BY-NC-SA 4.0, XQuAD unter CC BY-SA 4.0, die README-Dateien von GermEval 2018 und Taskmaster-1 nennen keine Lizenz. Die Texte dienen nur der Auswertung, liegen nicht im Repository und nicht in der App; die Ergebnisdateien enthalten nur Zählwerte. Die TSI-Schreiber 09–16 kamen schon in test5, test6, test6d, test7 und test8d vor, die Sätze sind neu.

Gepaart gegen `595f93f` (main, 0.6.8). Die Leiste ist dort dieselbe wie in 0.6.7: Der dev8-Lauf gegen `eed995b` (0.6.7) vor dem Einmergen von main ergab in allen Gruppen und Varianten dieselben Zählwerte wie der Lauf gegen `595f93f` danach (R). Der danach eingemergte Stand `d629ebd` (PR #47) ändert nur die Leertaste; `Predictor`, `TouchDecoder`, `FuzzyRepair`, `LetterGeometry`, `TouchModel` und die Assets sind gegenüber `595f93f` unverändert, deshalb wurde nicht neu gemessen (T).

## 4. Ausgangslage (R, dev8, main)

- Nächstes Wort in den ersten drei Plätzen: Deutsch 431 von 2825 (15 %), Englisch 762 von 2807 (27 %), Chat 638 von 2829 (23 %).
- Ohne das neuronale Modell fallen die gesparten Buchstaben um 7,0 % und das nächste Wort von 1831 auf 1544 Treffer bei 8461 Wörtern. Das Modell trägt also schon heute deutlich.
- Das Vokabular des neuronalen Modells deckt 70,4 % der deutschen laufenden Wörter, 92,1 % der englischen und 87,0 % im Chat. Nur 885 seiner 16.382 Wörter enthalten Umlaut oder ß. Für alle anderen Wörter kommt der Kontext allein aus den N-Gramm-Zählern.
- Spielraum beim Decoder: Nach vier Tipps steht das gemeinte Wort viel öfter unter den Decoder-Kandidaten als in den ersten drei Plätzen. Mit 8 Kandidaten je Sicht wären es auf einem dev-Ausschnitt von 1.200 Wörtern je Gruppe 656 Wörter mehr, mit 32 Kandidaten 967 (obere Grenze, wenn die Reihung perfekt wäre).

## 5. Verglichene Ansätze

### A · Decoder und Kontext gemeinsam bewerten (umgesetzt)

Für jeden Kandidaten gilt eine gemeinsame Kostenrechnung in nats:

`Kosten = Tipp-Kosten − ln(Anteil des Worts an scores[])`

Für ein Decoder-Wort ist das seine bisherige Summe (Tipps plus Prior), in der der Kontext an die Stelle des Priors tritt (`Predictor.contextGain`). Beide Sichten des Decoders (Wort ist fertig, Wort geht weiter; je 16 Kandidaten, `Predictor.CANDIDATES`) und die gewohnten Fortsetzungen stehen auf dieser einen Skala. Dazu:

- Der erste Platz bleibt die beste gewohnte Fortsetzung. Ein Wort aus dem Textfeld, das nicht im Lexikon steht, hat keine gemeinsamen Kosten und behält seinen Platz unter den ersten drei.
- Ein fertiges Wort, das nicht dem Getippten entspricht (eine Korrektur), bekommt 2 nats Vorsprung (`FINISHED`), das Getippte selbst 4 (`LITERAL`). Ohne diesen Vorsprung verdrängten lange Fortsetzungen am Wortende die Korrektur und das getippte Wort.
- Die Marge aus 0.6.7 bleibt: Ein Wort, das die getippten Buchstaben nicht fortsetzt, braucht Kosten höchstens 6 nats über der besten Fortsetzung (`CORRECTION_MARGIN`).
- Die Suche des Decoders und seine Kosten sind unverändert (`TouchDecoder.views` ist die bisherige Suche mit getrennter Ausgabe der beiden Sichten). `TouchDecoder.whole`, `SpaceCorrection` und `SpaceGate` sind nicht berührt; die Kalibrierung der Leertaste aus Schritt C gilt weiter.

Auswahl der Konstanten nur auf dev8, mit einer vorab festgelegten Regel: korrekt getippte Wörter am Wortende höchstens 0,2 % schlechter, vertippte Wörter am Wortende im Saldo besser, darunter die meisten gesparten Buchstaben. Alle Läufe:

| Frage | Probiert | Ergebnis |
|---|---|---|
| Alles auf einer Skala ohne Vorsprung | 8, 16, 32 Kandidaten | Frühe Erkennung deutlich besser, aber am Wortende gingen auf 1.200 Wörtern je Gruppe rund 100 vertippte und 85 korrekt getippte Wörter verloren. Verworfen. |
| Sichten abwechselnd statt gemeinsam | 8, 16 Kandidaten | Wortende gehalten, aber nur ein kleiner Teil des frühen Gewinns (nach zwei Tipps +136 statt +660 Wörter). Verworfen. |
| Vorsprung für fertige Korrekturen | 0, 1, 1,5, 2, 3, 4, 6, 8 nats | Mehr Vorsprung holt vertippte Wörter am Wortende, kostet frühe Erkennung. 2 gewählt. |
| Vorsprung für das Getippte | 2, 3, 4, 5, 6 nats | Ab 4 bleiben korrekt getippte Wörter am Wortende praktisch stehen (Saldo −4 von 8884). 4 gewählt; 5 und 6 kosten frühe Erkennung. |
| Gewicht des Kontexts in der Rechnung | 0,7, 1,0, 1,3 | 1,0 (der Kontext ersetzt den Prior genau). |
| Kandidaten je Sicht | 8, 16, 32 | 16; 32 bringt fast nichts mehr. |
| Marge für Korrekturen | 3, 6, 10, unbegrenzt | 6 bleibt; 3 verliert vertippte Wörter, mehr als 6 ändert fast nichts. |
| Auch der erste Platz nach gemeinsamen Kosten | – | Das gemeinte Wort stünde viel öfter auf Platz 1, aber die Verluste nach 3 und 4 Tipps verdoppeln sich, und Platz 1 würde beim Tippen springen. Verworfen; für später offen. |

### B · Größeres Kontextmodell mit mehr deutschem Wortschatz (nicht umgesetzt, nicht gemessen)

Idee: dasselbe Verfahren wie `app/engine2` (kleines Attention-Modell, aus Qwen3-0.6B destilliert), aber mit rund 32.000 Wörtern, ausgewogen zwischen Deutsch und Englisch, und 8-Bit-Gewichten. Erwartete Größe 15 bis 25 MB statt 12 MB (T). Die Zuordnung Wort → Modellklasse käme als kleine eigene Datei mit, damit `lex.pack` unverändert bleibt.

- **Erwarteter Gewinn (T):** vor allem beim nächsten Wort und bei der frühen Erkennung auf Deutsch, weil dort 30 % der laufenden Wörter für das heutige Modell unsichtbar sind. Wie viel das bringt, ist ungemessen. Ein Anhaltspunkt: Das heutige Modell hebt das nächste Wort auf Deutsch von 10 % auf 15 % und auf Englisch von 25 % auf 27 %.
- **Warum nicht in diesem Schritt:** In der Cloud sind das Lehrermodell (Hugging Face), die Trainingsdaten (Tatoeba, OASST) und PyTorch-GPU-Pakete nicht erreichbar, und es gibt keine GPU. Der Cache mit Trainingsdaten und Lehrerverteilungen liegt auf dem Windows-PC.
- **Aufwand:** mehrere Stunden GPU auf dem PC, einige GB Download, danach Messung mit `context_bench.py` (dev8, neues Held-out) und Emulatorprüfung. Latenz und Speicher auf dem Telefon wären neu zu prüfen; die Notbremse (`Predictor`, drei Aufrufe über 60 ms schalten das Modell ab) bleibt.
- **Lizenzen (laut Modellkarte bzw. Quelle, vor Nutzung an den exakten Dateien zu prüfen):** Qwen3-0.6B Apache-2.0, Tatoeba CC BY 2.0 FR, OASST1 Apache-2.0. Die Gewichte wären eigene.
- **Freigabe:** Austausch eines Kernmodells, also nur mit Karte an den Maintainer.

Ansatz A ist die Voraussetzung dafür, dass B überhaupt beim Tippen wirkt: Erst durch A erreicht der Kontext die Decoder-Kandidaten.

### C · Gewicht des neuronalen Modells ändern (gemessen, verworfen)

Gewichte 0,6, 2, 3,5 und 6 statt 1,2, jeweils mit Ansatz A, auf 1.200 Wörtern je Gruppe (R, dev8). Nächstes Wort −10 bis +9 Treffer von rund 3.400, dabei 20 bis 65 verlorene; frühe Erkennung und Wortende ohne klare Richtung. Das Gewicht bleibt 1,2.

### D · Vorhersage schon am Satzanfang (gemessen, verworfen)

Die Leiste zeigt vor dem ersten Wort eines Satzes nichts. Mit Vorhersage träfe sie 3 von 232 Satzanfängen (R, dev8-Ausschnitt). Es bleibt dabei.

## 6. Ergebnis von Ansatz A

### dev8 (R, gepaart gegen `595f93f`, seriell)

| Bedingung | Gesparte Buchstaben | Top 3 nach 2 Tipps (gewonnen / verloren) | Top 3 nach 4 Tipps, Wörter ab 5 Buchstaben | Vertippte Wörter in Top 3 am Wortende | Korrekt getippte in Top 3 am Wortende | Leiste p95 je Tipp (Desktop) |
|---|---|---|---|---|---|---|
| normal DE | 4644 → 4910 / 17921 | 1048 → 1164 / 2750 (131 / 15) | 720 → 763 / 1613 (76 / 33) | 870 → 871 / 1072 (16 / 15) | 1848 → 1850 / 1939 (4 / 2) | 3,9 → 3,0 ms |
| normal EN | 4229 → 4528 / 13002 | 1168 → 1327 / 2335 (176 / 17) | 750 → 810 / 1104 (69 / 9) | 775 → 807 / 881 (40 / 8) | 2103 → 2101 / 2124 (2 / 4) | 2,8 → 3,0 ms |
| normal Chat | 4852 → 5188 / 15395 | 1292 → 1422 / 2569 (153 / 23) | 812 → 869 / 1333 (69 / 12) | 875 → 884 / 984 (23 / 14) | 2001 → 2002 / 2036 (2 / 1) | 3,0 → 3,1 ms |
| fuzzy DE | 3721 → 4322 / 17921 | 686 → 982 / 2750 (303 / 7) | 521 → 635 / 1614 (145 / 31) | 1768 → 1784 / 2223 (72 / 56) | 770 → 767 / 788 (0 / 3) | 5,7 → 3,0 ms |
| fuzzy EN | 3602 → 4116 / 13002 | 856 → 1133 / 2334 (288 / 11) | 601 → 711 / 1103 (119 / 9) | 1616 → 1711 / 1941 (117 / 22) | 1046 → 1043 / 1055 (1 / 4) | 3,1 → 3,0 ms |
| fuzzy Chat | 4160 → 4713 / 15395 | 887 → 1209 / 2567 (342 / 20) | 634 → 750 / 1332 (130 / 14) | 1705 → 1790 / 2070 (117 / 32) | 933 → 934 / 942 (2 / 1) | 4,1 → 3,1 ms |
| **Summe** | **25208 → 27777 / 92636 (+10,2 %)** | **5937 → 7237 / 15305 (1393 / 93)** | **4038 → 4538 / 8099 (608 / 108)** | **7609 → 7847 / 9171 (385 / 147)** | **8701 → 8697 / 8884 (11 / 15)** | |

| Bedingung | Nächstes Wort in Top 3 vor dem ersten Tipp | Top 3 nach 1 Tipp | Top 3 nach 3 Tipps | Gemeintes Wort auf Platz 1 am Wortende, vertippt | … korrekt getippt | Kontext neu rechnen p50 / p95 (Desktop) |
|---|---|---|---|---|---|---|
| normal DE | 431 → 431 / 2825 | 924 → 950 / 3002 (34 / 8) | 700 → 765 / 1922 (91 / 26) | 680 → 682 / 1072 (2 / 0) | 1680 → 1680 / 1939 (0 / 0) | 1,4 / 1,8 → 1,4 / 1,8 ms |
| normal EN | 762 → 762 / 2807 | 1213 → 1334 / 2866 (131 / 10) | 1043 → 1126 / 1678 (97 / 14) | 579 → 578 / 881 (0 / 1) | 1885 → 1885 / 2124 (0 / 0) | 1,3 / 1,7 → 1,2 / 1,6 ms |
| normal Chat | 638 → 638 / 2829 | 1166 → 1219 / 2967 (63 / 10) | 1051 → 1135 / 1853 (93 / 9) | 668 → 670 / 984 (4 / 2) | 1842 → 1842 / 2036 (0 / 0) | 1,2 / 1,6 → 1,3 / 1,7 ms |
| fuzzy DE | – | 705 → 799 / 3002 (107 / 13) | 506 → 631 / 1923 (147 / 22) | 1234 → 1237 / 2223 (13 / 10) | 701 → 701 / 788 (0 / 0) | – |
| fuzzy EN | – | 1021 → 1181 / 2865 (177 / 17) | 820 → 963 / 1674 (158 / 15) | 1065 → 1070 / 1941 (15 / 10) | 910 → 910 / 1055 (0 / 0) | – |
| fuzzy Chat | – | 958 → 1071 / 2967 (128 / 15) | 837 → 969 / 1851 (152 / 20) | 1183 → 1195 / 2070 (18 / 6) | 849 → 849 / 942 (0 / 0) | – |
| **Summe** | | **5987 → 6554 / 17669 (640 / 73)** | **4957 → 5589 / 10901 (738 / 106)** | **5409 → 5432 / 9171 (52 / 29)** | **7867 → 7867 / 8884 (0 / 0)** | |

### test8e (R, Held-out, einmal gemessen, gepaart gegen `595f93f`, seriell)

| Bedingung | Gesparte Buchstaben | Top 3 nach 2 Tipps (gewonnen / verloren) | Top 3 nach 4 Tipps, Wörter ab 5 Buchstaben | Vertippte Wörter in Top 3 am Wortende | Korrekt getippte in Top 3 am Wortende | Leiste p95 je Tipp (Desktop) |
|---|---|---|---|---|---|---|
| normal DE | 4816 → 5145 / 17603 | 1076 → 1227 / 2757 (170 / 19) | 794 → 861 / 1624 (88 / 21) | 913 → 920 / 1053 (27 / 20) | 1889 → 1892 / 1959 (4 / 1) | 3,2 → 2,4 ms |
| normal EN | 5137 → 5478 / 14910 | 1129 → 1259 / 2469 (151 / 21) | 934 → 1013 / 1423 (92 / 13) | 883 → 902 / 978 (30 / 11) | 1999 → 1998 / 2024 (1 / 2) | 2,4 → 2,4 ms |
| normal Chat | 4729 → 4981 / 16274 | 1228 → 1396 / 2785 (191 / 23) | 827 → 878 / 1497 (76 / 25) | 870 → 890 / 1002 (31 / 11) | 1958 → 1956 / 2003 (3 / 5) | 2,6 → 2,4 ms |
| normal Chat EN | 4124 → 4336 / 12000 | 1234 → 1358 / 2191 (138 / 14) | 742 → 773 / 959 (42 / 11) | 708 → 735 / 792 (38 / 11) | 2193 → 2195 / 2209 (5 / 3) | 2,2 → 2,3 ms |
| fuzzy DE | 3849 → 4374 / 17603 | 765 → 1013 / 2755 (265 / 17) | 602 → 705 / 1620 (130 / 27) | 1688 → 1728 / 2085 (92 / 52) | 914 → 916 / 926 (3 / 1) | 4,6 → 2,4 ms |
| fuzzy EN | 4359 → 4883 / 14910 | 812 → 1045 / 2467 (251 / 18) | 712 → 845 / 1420 (159 / 26) | 1652 → 1773 / 2023 (148 / 27) | 955 → 954 / 964 (1 / 2) | 3,2 → 2,4 ms |
| fuzzy Chat | 3888 → 4402 / 16274 | 859 → 1177 / 2783 (331 / 13) | 638 → 742 / 1498 (130 / 26) | 1757 → 1820 / 2134 (103 / 40) | 862 → 860 / 871 (1 / 3) | 4,0 → 2,4 ms |
| fuzzy Chat EN | 3569 → 3922 / 12000 | 852 → 1142 / 2190 (309 / 19) | 607 → 681 / 957 (88 / 14) | 1503 → 1612 / 1843 (135 / 26) | 1139 → 1141 / 1146 (3 / 1) | 2,4 → 2,3 ms |
| **Summe** | **34471 → 37521 / 121574 (+8,8 %)** | **7955 → 9617 / 20397 (1806 / 144)** | **5856 → 6498 / 10998 (805 / 163)** | **9974 → 10380 / 11910 (604 / 198)** | **11909 → 11912 / 12102 (21 / 18)** | |

| Bedingung | Nächstes Wort in Top 3 vor dem ersten Tipp | Top 3 nach 1 Tipp | Top 3 nach 3 Tipps | Gemeintes Wort auf Platz 1 am Wortende, vertippt | … korrekt getippt | Kontext neu rechnen p50 / p95 (Desktop) |
|---|---|---|---|---|---|---|
| normal DE | 427 → 427 / 2824 | 875 → 911 / 3008 (52 / 16) | 855 → 932 / 2009 (91 / 14) | 694 → 693 / 1053 (3 / 4) | 1692 → 1692 / 1959 (0 / 0) | 1,2 / 1,6 → 1,2 / 1,5 ms |
| normal EN | 789 → 789 / 2823 | 1120 → 1219 / 2928 (104 / 5) | 1085 → 1177 / 1880 (110 / 18) | 686 → 684 / 978 (0 / 2) | 1824 → 1824 / 2024 (0 / 0) | 1,1 / 1,4 → 1,1 / 1,4 ms |
| normal Chat | 439 → 439 / 2675 | 935 → 986 / 2993 (64 / 13) | 990 → 1061 / 1962 (95 / 24) | 669 → 669 / 1002 (1 / 1) | 1713 → 1713 / 2003 (0 / 0) | 1,1 / 1,4 → 1,1 / 1,3 ms |
| normal Chat EN | 737 → 737 / 2670 | 1287 → 1398 / 2769 (117 / 6) | 1111 → 1187 / 1618 (89 / 13) | 507 → 506 / 792 (0 / 1) | 1930 → 1930 / 2209 (0 / 0) | 1,0 / 1,2 → 1,0 / 1,3 ms |
| fuzzy DE | – | 713 → 782 / 3007 (93 / 24) | 687 → 781 / 2009 (112 / 18) | 1208 → 1213 / 2085 (22 / 17) | 835 → 835 / 926 (0 / 0) | – |
| fuzzy EN | – | 919 → 1082 / 2928 (167 / 4) | 843 → 962 / 1877 (137 / 18) | 1140 → 1150 / 2023 (20 / 10) | 878 → 878 / 964 (0 / 0) | – |
| fuzzy Chat | – | 744 → 838 / 2993 (117 / 23) | 787 → 902 / 1961 (146 / 31) | 1230 → 1232 / 2134 (12 / 10) | 755 → 755 / 871 (0 / 0) | – |
| fuzzy Chat EN | – | 1047 → 1215 / 2769 (175 / 7) | 922 → 1053 / 1618 (143 / 12) | 936 → 943 / 1843 (11 / 4) | 973 → 973 / 1146 (0 / 0) | – |
| **Summe** | | **7640 → 8431 / 23395 (889 / 98)** | **7280 → 8055 / 14934 (923 / 148)** | **7070 → 7090 / 11910 (69 / 49)** | **10600 → 10600 / 12102 (0 / 0)** | |

In Klammern stehen gewonnene und verlorene Wörter. „Verloren“ heißt: Das gemeinte Wort stand an dieser Stelle vorher in den ersten drei Plätzen und jetzt nicht mehr.

Lesart:

- Der Gewinn hält auf neuen Texten und neuen Schreibern, etwas kleiner als auf dev8 (+8,8 % statt +10,2 % gesparte Buchstaben). Alle acht Gruppen gewinnen: beim sauberen Tippen 5 bis 7 %, beim schnellen Tippen 10 bis 14 %.
- Frühe Erkennung: Auf ein verlorenes Wort kommen nach zwei Tipps rund zwölf gewonnene, nach vier Tipps rund fünf.
- Vertippte Wörter am Wortende: 604 gewonnen, 198 verloren. Am schwächsten ist Deutsch (normal 27 / 20, fuzzy 92 / 52). Das ist der Preis dafür, dass Fortsetzungen jetzt mit den Korrekturen um die Plätze 2 und 3 konkurrieren.
- Korrekt getippte Wörter am Wortende: 18 von 12.102 fallen aus den ersten drei Plätzen, 21 kommen dazu.
- Platz 1 am Wortende ändert sich kaum (vertippt 7.070 → 7.090, korrekt getippt unverändert), weil der erste Platz bei der gewohnten Fortsetzung bleibt.
- Das nächste Wort vor dem ersten Tipp ändert Ansatz A nicht. Dort bleibt die Lücke: Deutsch 15 %, deutsche Tweets 16 %, Englisch und englische Assistenten-Dialoge 28 %.

### Was das neuronale Modell dazu beiträgt (R)

test8e:

| Variante | Gesparte Buchstaben | Nächstes Wort in Top 3 | Top 3 nach 2 Tipps | Vertippte in Top 3 am Wortende | Korrekt getippte in Top 3 am Wortende |
|---|---|---|---|---|---|
| Ansatz A | 34471 → 37521 (+8,8 %) | 2392 → 2392 / 10992 | 7955 → 9617 / 20397 (1806 / 144) | 9974 → 10380 / 11910 (604 / 198) | 11909 → 11912 / 12102 (21 / 18) |
| Ansatz A ohne neuronales Modell | 34471 → 35294 (+2,4 %) | 2392 → 2079 / 10992 | 7955 → 9107 / 20397 (1878 / 726) | 9974 → 10295 / 11910 (536 / 215) | 11909 → 11918 / 12102 (27 / 18) |
| main ohne neuronales Modell | 34471 → 32184 (−6,6 %) | 2392 → 2079 / 10992 | 7955 → 7583 / 20397 (382 / 754) | 9974 → 9972 / 11910 (24 / 26) | 11909 → 11901 / 12102 (1 / 9) |

dev8:

| Variante | Gesparte Buchstaben | Nächstes Wort in Top 3 | Top 3 nach 2 Tipps | Vertippte in Top 3 am Wortende | Korrekt getippte in Top 3 am Wortende |
|---|---|---|---|---|---|
| Ansatz A | 25208 → 27777 (+10,2 %) | 1831 → 1831 / 8461 | 5937 → 7237 / 15305 (1393 / 93) | 7609 → 7847 / 9171 (385 / 147) | 8701 → 8697 / 8884 (11 / 15) |
| Ansatz A ohne neuronales Modell | 25208 → 26025 (+3,2 %) | 1831 → 1544 / 8461 | 5937 → 6885 / 15305 (1484 / 536) | 7609 → 7763 / 9171 (330 / 176) | 8701 → 8700 / 8884 (12 / 13) |
| main ohne neuronales Modell | 25208 → 23449 (−7,0 %) | 1831 → 1544 / 8461 | 5937 → 5615 / 15305 (263 / 585) | 7609 → 7594 / 9171 (15 / 30) | 8701 → 8699 / 8884 (1 / 3) |

Ansatz A wirkt auch mit den N-Gramm-Zählern allein, aber der größere Teil des Gewinns kommt vom neuronalen Modell.

### Beispiele (R, Desktop, eigene Testsätze)

- `ich habe` + „ke“: vorher `keine`, `ke`, `keinen`; jetzt `keine`, `keinen`, `kein`. Das Getippte belegt beim sauberen Tippen keinen Platz mehr, solange bessere Wörter da sind; am Wortende steht ein getipptes echtes Wort weiter in der Leiste (Tabelle „korrekt getippte“).
- Ein Wort, das nur im Textfeld vorkommt und nicht im Lexikon steht, behält seinen Platz, wenn man seine ersten Buchstaben tippt. Synthetische Prüfung (R, Desktop): 12.000 erfundene Wörter, je zweimal im Textfeld, 2 bis 4 Buchstaben auf die Tastenmitte getippt. Stand das Wort ohne Tipp-Positionen auf Platz 1, 2 oder 3, steht es mit Tipp-Positionen am selben Platz (11.816 von 11.816, 133 von 133, 28 von 28). Auf main rutschte es von Platz 2 immer auf Platz 3 und fiel von Platz 3 in 20 von 28 Fällen aus der Leiste. Der Benchmark sieht diesen Fall nicht, weil er ohne Textfeld rechnet; der Fehler auf Platz 3 fiel erst im Review auf und ist behoben.

## 7. Kosten

| Größe | Ansatz A | Nachweis |
|---|---|---|
| APK und Assets | unverändert (0 MB, kein neues Modell, keine neue Abhängigkeit) | K |
| Arbeitsspeicher | je Tipp vier Felder mit 16 Einträgen und eine kleine Tabelle, kein dauerhafter Zuwachs | T |
| Leiste p95 je Tipp, Desktop | test8e: normal DE 3,2 → 2,4 ms, normal EN 2,4 → 2,4, fuzzy DE 4,6 → 2,4, fuzzy EN 3,2 → 2,4; alle acht Gruppen gleich oder niedriger (höchstens +0,1 ms). dev8: normal EN 2,8 → 3,0, normal Chat 3,0 → 3,1, sonst niedriger. Vermutlich niedriger, weil seltener leere Plätze mit der teuren Ganzwort-Reparatur gefüllt werden (T) | R |
| Leiste Median je Tipp, Desktop | **steigt** in allen Gruppen: test8e von 0,93 bis 1,46 ms auf 1,35 bis 1,62 ms (+0,15 bis +0,42 ms), dev8 von 1,11 bis 1,52 ms auf 1,50 bis 1,66 ms. Vermutlich wegen 16 statt 8 Kandidaten je Sicht, die Suche kann später abbrechen (T) | R |
| Kontext neu rechnen | unverändert | R |
| Latenz auf dem Telefon | ungemessen | U |
| Falsche Ersetzungen | keine möglich: A ändert nur die Reihenfolge der Vorschläge, die Leertaste ersetzt wie in 0.6.8 | T |
| Verluste in der Leiste | siehe Tabellen, Spalten „verloren“ | R |

## 8. Schnittstelle für die Persönlichkeits-Engine

Die Leiste kennt nach A genau eine Stelle, an der Wissen über das nächste Wort einfließt: `scores[]` in `Predictor.context()`. Alles, was dort ein Wort anhebt (persönliche Wortfolgen, Stil, App-Kontext), wirkt ohne weitere Änderung auf die Fortsetzungen **und** auf die Reihung der Decoder-Kandidaten, weil `contextGain` den Anteil des Worts an `scores[]` liest. Eine Persönlichkeits-Engine braucht also keinen eigenen Weg in die Leiste. Zu beachten:

- `contextGain` normiert über die Summe aller `scores[]`. Ein Beitrag darf beliebig groß sein, verschiebt aber die Anteile aller anderen Wörter.
- Die Leertaste liest `scores[]` nicht. Soll Persönliches dort wirken, ist das eine eigene, neu zu kalibrierende Änderung (`SpaceGate`).

## 9. Grenzen und Ungeprüftes

- Alle Qualitätszahlen sind Desktop-Replays (R) mit Tipp-Abweichungen von einem Pixel 6 Pro und englischen Abschreibaufgaben. Telefon (G) und Emulator (E) fehlen für diesen Stand.
- Die Leiste ändert ihre Reihenfolge, nicht ihr Aussehen. Ob sich die neue Reihenfolge beim Tippen ruhig anfühlt (Wörter wechseln zwischen den Plätzen 2 und 3), zeigt nur das Telefon.
- test8e ist nach dieser Messung verbraucht. Für Ansatz B braucht es ein neues Held-out; die Denglisch-Hälfte mit ungeradem Hash ist noch unbenutzt.
- Ein erster Start der Held-out-Messung auf einer früheren Fassung des Splits (10kGNAD `articles.csv`) wurde abgebrochen, bevor ein Ergebnis geschrieben oder gelesen war, weil inzwischen eine andere Messung auf 10kGNAD `test.csv` lief. Danach wurde der Split wie oben neu festgelegt und einmal gemessen.
- Die Chat-EN-Gruppe (Taskmaster) sind Bestellungen und Buchungen an einen Assistenten, kein freier Chat.
