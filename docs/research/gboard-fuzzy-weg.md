# Weg zu Gboard-naher Fuzzy-Korrektur

Stand 29.11.2026 · Recherche und Plan, noch kein Code · Basis: `main` bei `4e19aaa` (nach PR #34)

## Kurzfassung

1. **Ein größeres Sprachmodell ist möglich, löst aber dein Hauptproblem nicht.** Dein 15-Wörter-Test sind Einzelwörter ohne Satzkontext. Dort hilft ein Sprachmodell fast nichts, egal wie groß. Gboard selbst nutzt kein großes Modell, sondern ein kleines LSTM mit 30.000 Wörtern Vokabular (T, Quelle 3).
2. **Gboards Vorsprung kommt aus dem Touch-Decoder.** Gboard wertet für jeden Tipp den echten Berührpunkt aus: Wie wahrscheinlich ist dieser Punkt für jede Taste in der Nähe? Satz wirft diese Information heute weg. Der Wort-Decoder (`FuzzyRepair`) sieht nur die fertige Buchstabenfolge, und ein Tipp knapp neben der Tastengrenze kostet genauso viel wie ein Tipp mitten auf die falsche Taste (T, Code gelesen).
3. **Präzision kommt aus einer echten Wahrscheinlichkeit, nicht aus immer mehr Regeln.** Gboard ersetzt nur, wenn der beste Kandidat das Getippte mit deutlichem Abstand schlägt, und bestraft das Wegkorrigieren gültiger Wörter extra (T, Quelle 1). Satz' heutiges Gate (Trigramm, Margin, Kosten pro Buchstabe) ist eine Annäherung daran. Ein kalibrierter Konfidenzwert ersetzt es sauberer.
4. **Empfohlene Reihenfolge:** (A) realistische Touch-Messung mit Gboard-Vergleich, (B) Touch-Decoder mit Wahrscheinlichkeit pro Tipp und Suche schon während des Tippens, (C) kalibriertes Konfidenz-Gate, (D) persönliche Tastenmodelle aus der Heatmap, (E) erst danach ein größeres Kontextmodell.

Die Zahlen zum erwarteten Gewinn unten sind begründete Schätzungen (T). Gemessen wird erst in Schritt A.

## 1. Was Satz heute macht

| Baustein | Stand | Folge für Fuzzy-Typing |
|---|---|---|
| Tipp → Buchstabe (`Board`, `SatzIME.resolveTap`) | Beim Tippen wird sofort ein Buchstabe gewählt; nur der waagerechte Nachbar wird erwogen, mit Touch-Bias und Präfix-Bonus | Die Unsicherheit des Tipps geht verloren, bevor das Wort entschieden wird |
| Wort-Reparatur (`FuzzyRepair`) | Gewichtete Editierdistanz mit fester Nachbartasten-Matrix (Nachbar 50, sonst 113, Auslassen 86, Einfügen 89) plus Häufigkeit; erst ab 5 Buchstaben; Kandidaten über seltene Buchstaben vorgefiltert | Kosten hängen nicht davon ab, wo genau getippt wurde; obere/untere Reihe nur grob; kurze Wörter und frühe Erkennung fehlen |
| Leertasten-Korrektur (`SpaceCorrection`, PR #34) | Mehrfachfehler nur mit Gate: kein Kompositum, seltener Trigramm-Übergang, Margin ≥ 80, Kosten ≤ 20/Buchstabe | Sicher, aber viele Treffer bleiben liegen. Held-out ~175 von ~600 korrigiert (R, PR #34) |
| Kontextmodell (`context.onnx`, 12 MB GRU) | Nächstes-Wort-Verteilung, im Cache | Wirkt auf Vorhersage, kaum auf die Reparatur isolierter Wörter |
| Touch-Heatmap | 9×7-Bins je Taste und Profil, nur bestätigte Touches, verschlüsselt, standardmäßig aus; ändert keine Entscheidung | Daten für persönliche Tastenmodelle liegen bereit, werden aber nicht genutzt |

## 2. Wie Gboard es nach veröffentlichter Forschung macht

- **Decoder:** Tastenmodell × Lexikon × Sprachmodell als gewichtete endliche Automaten, Strahlsuche Tipp für Tipp. Jeder Tipp ist eine Gauß-Verteilung um jede Tastenmitte. Auslassungen, zusätzliche Tipps, fehlende Leerzeichen und Apostrophe sind eigene, gewichtete Übergänge. Antwortzeit-Ziel etwa 20 ms (Quelle 1).
- **Sprachmodell:** klein. Ursprünglich n-Gramme mit etwa 64.000 Wörtern und 5 bis 10 MB; heute ein LSTM (CIFG) mit 30.000 Wörtern, das zur Laufzeit in den Suchraum eingespeist wird. Gewinn dadurch nur 0,26 bis 1,19 % weniger veränderte Wörter, bei 17 bis 28 % mehr Latenz (Quellen 1, 3).
- **Autokorrektur-Schutz:** Ersetzt nur, wenn der Kandidat das Getippte „mit einigem Abstand“ schlägt. Unbekanntes Getipptes bekommt eine Bewertung über ein Buchstabenmodell, damit absichtliche neue Wörter eine Chance haben. Das Wegkorrigieren eines gültigen Wortes kostet extra. Nachträgliche Korrekturen nur in einem kurzen Zeitfenster und nur bei sehr hoher Sicherheit (Quelle 1).
- **Personalisierung des Tastenmodells:** nur auf dem Gerät, nur Verschiebung der Tastenmitte (Kovarianz brachte nichts), aus den letzten 800 Tipps von Wörtern, die danach nicht geändert wurden. Gewinn klein, aber positiv: Deutsch 1,09 % weniger veränderte Wörter und 0,57 % schneller (Quelle 2).

Warum das zu deinem Befund passt (T): Mit dem echten Berührpunkt ist ein Fehler an Buchstabe 1, 2 und 5 kein „dreifacher Fehler“, sondern dreimal ein etwas unwahrscheinlicherer Tipp. Weil der Decoder alle Lexikonwörter mit diesem Präfix gleichzeitig verfolgt, steht das Wort oft schon nach wenigen Buchstaben vorn. In einer Simulation mit 12,8 % falschen Einzeltipps (38,4 % der Wörter mit Fehler) senkte der Decoder mit Sprachmodell die Wortfehlerrate auf 5,7 % (Quelle 4). Das ist die Größenordnung, die du bei Gboard erlebst.

## 3. Optionen

### A · Realistische Messung und Gboard-Vergleich (Voraussetzung)

- **Was:** Ein Tipp-Simulator, der Berührpunkte statt Buchstaben erzeugt: 2D-Gauß um die Tastenmitte mit `LetterGeometry`, Streuung etwa 0,4 bis 0,55 Tastenbreiten (Gboard-Werte, Quelle 2), dazu Auslassen, Doppeltipp und Vertauschen. Gezielte Fälle „Fehler an Position 1, 2 und 5“. Dieselben Koordinaten werden über das vorhandene `LIVE.ps1` auf dem Emulator in Satz und Gboard eingespeist.
- **Kennzahlen:** richtig nach Leertaste; **falsche Ersetzungen pro 1.000 korrekt getippte Wörter** (inkl. Namen, englische Wörter, seltene Wörter, absichtliche Schreibweisen); Buchstaben bis zur ersten richtigen Anzeige (frühe Erkennung); p95-Latenz.
- **Daten:** neue, eingefrorene Held-out-Sets per Hash (UD-PUD, HDT/GUM und crate-ci 4000–8000 sind verbraucht). Vorschlag: OpenLegalData/Wikipedia-Satzlisten mit klarer Lizenz oder weitere UD-Treebanks (z. B. German-LIT, English-GENTLE), vor Nutzung Lizenz prüfen.
- **Optional, braucht deine Freigabe:** eine Übungsseite mit festen öffentlichen Wörtern, deren Berührpunkte lokal als Testset gespeichert und nur auf deinen Wunsch exportiert werden. Das wären die einzigen echten Fuzzy-Daten von dir. Keine persönlichen Texte, aber Touch-Rohdaten.
- **Kosten:** eine Cloud-Arbeitsrunde plus eine Emulator-Runde. Kein Produktcode.
- **Gewinn:** keiner direkt, aber ohne das lässt sich B bis E nicht ehrlich bewerten. Heute misst Satz mit Buchstaben-Ersetzungen; das unterschätzt Gboard und überschätzt nichts Konkretes.

### B · Touch-Decoder mit Wahrscheinlichkeit pro Tipp (größter Hebel)

- **Was:** Für das aktuelle Wort bleibt pro Tipp die Liste „Taste → −log P(Punkt | Taste)“ der nächsten 3 bis 5 Tasten im Speicher (nicht auf der Platte, verfällt beim Festschreiben, wie heute `TouchTap`). `FuzzyRepair` wird zur Strahlsuche über einen Lexikon-Trie: jede Taste kostet ihren Touch-Wert statt fester 50/113, Auslassen/Einfügen/Vertauschen bleiben eigene Kosten. Die Suche läuft inkrementell bei jedem Tipp. Dadurch funktionieren auch Wörter unter 5 Buchstaben und die frühe Erkennung in der Vorschlagsleiste.
- **Aufwand:** groß. Neuer Kern in `FuzzyRepair`/`SpaceCorrection` (wird derzeit anderweitig bearbeitet), Weitergabe der Koordinaten aus `Board`. Das Aussehen der Tastatur ändert sich nicht, `Board` gibt nur Daten weiter. Etwa 2 bis 3 Arbeitsschritte inkl. Review. Speicher: Trie aus `lex.pack` etwa 10 bis 30 MB im RAM (T, zu messen).
- **Erwarteter Gewinn (T):** deutlich mehr Treffer bei Mehrfachfehlern und bessere frühe Erkennung, weil grenznahe Tipps billig und weit entfernte teuer werden. Wie viel, zeigt erst A.
- **Risiken:** Latenz bei jedem Tipp (Ziel p95 unter 10 ms auf Mittelklasse), Rangänderungen in der Vorschlagsleiste, mehr Kandidaten heißt mehr Gelegenheit für falsche Ersetzungen. Deshalb nur zusammen mit C automatisch ersetzen. Eine neue Art automatischer Ersetzung braucht deine Freigabe.

### C · Kalibriertes Konfidenz-Gate (Präzision)

- **Was:** Aus Touch-Kosten, Häufigkeit und Kontext eine Wahrscheinlichkeit P(Wort | Tipps, Kontext) berechnen, in der auch „das Getippte war Absicht“ ein Kandidat ist (Buchstabenmodell für unbekannte Wörter, wie bei Gboard). Ersetzt wird nur, wenn diese Wahrscheinlichkeit über einer Schwelle liegt und das Getippte kein bekanntes oder persönliches Wort ist. Rückgängig gemachte Paare heben die Schwelle für diesen Nutzer.
- **Schwelle:** nur auf Dev-Daten so wählen, dass falsche Ersetzungen höchstens 1 pro 1.000 korrekt getippte Wörter betragen (Ziel aus Phase 1); auf dem Held-out-Set einmal prüfen. Ab hier gilt: lieber verpasst als falsch.
- **Aufwand:** mittel, ein Arbeitsschritt nach B. Die heutigen Schutzregeln (Kompositum, Präfix/Suffix, ß) bleiben als harte Sperren.
- **Erwarteter Gewinn (T):** ersetzt die Handregeln durch eine Größe, deren Fehlerrate man direkt einstellen kann. Fowler et al. zeigen den Zielkonflikt: Schwelle 0,7 gab 0,70 % falsche Korrekturen, Schwelle 0 über 3,5 % (Quelle 4).
- **Risiko:** Kalibrierung auf synthetischen Fehlern passt nicht genau zu echtem Tippen; deshalb die optionale Übungs-Aufnahme aus A.

### D · Persönliche Tastenmodelle aus der Heatmap

- **Was:** Aus den 9×7-Bins je Taste die mittlere Verschiebung (und optional die Streuung) schätzen und als Mitte der Gauß-Verteilung in B nutzen. Ab etwa 50 Tipps pro Taste (Quelle 5), sonst Rückfall auf Tastengruppen oder Standard. Nur bestätigte Wörter, wie heute.
- **Aufwand:** klein, sobald B steht. Die Heatmap erfasst bereits; nur die Alltagserfassung ist standardmäßig aus. Sie für den Decoder standardmäßig einzuschalten wäre eine Änderung der Lernregeln und braucht deine Freigabe.
- **Erwarteter Gewinn:** klein. Gboard: etwa 1 % weniger veränderte Wörter auf Deutsch (Quelle 2). Ohne Sprachmodell 13 % weniger Buchstabenfehler, mit Sprachmodell schrumpft der Effekt (Quelle 5). Lohnt sich, ist aber nicht der Grund für Gboards Vorsprung.
- **Risiko:** gering; falsch gelernte Verschiebungen bei wechselnder Haltung. Gegenmittel: Begrenzung der Verschiebung und Halbierung bei 513 Samples wie heute.

### E · Größeres Kontextmodell

**Nachtrag 30.11.2026:** Ergebnis und Entscheidungsvorlage zu diesem Schritt stehen in [kontextmodell-schritt-e.md](kontextmodell-schritt-e.md). Umgesetzt ist die gemeinsame Bewertung von Decoder und vorhandenem Kontextmodell in der Leiste; ein größeres Modell ist offen.

| Kandidat | Lizenz (laut Modellkarte, vor Nutzung exakte Dateien prüfen) | Größe int8/int4 | Eignung |
|---|---|---|---|
| Eigenes Wort-LSTM/Transformer 5–30 M Parameter, trainiert auf freien Texten (Tatoeba CC BY, Wikipedia CC BY-SA) | eigene Gewichte; Trainingsdaten-Lizenz klären (CC BY-SA bei abgeleiteten Gewichten offen) | 5–30 MB | Bester Kompromiss, entspricht Gboards Weg |
| Qwen3-0.6B | Apache-2.0, mehrsprachig inkl. Deutsch | ca. 400–600 MB | Nur als Neubewertung der Top-5 beim Leerzeichen, nicht pro Tipp. Über 20 MB APK-Zuwachs, braucht deine Freigabe |
| SmolLM2-135M/360M | Apache-2.0, vor allem Englisch | 100–360 MB | Für Deutsch schwach |
| Gemma 3 270M, LFM2.5-350M, FUTO-DE 33M | eigene Bedingungen bzw. ungeklärt (PHASE-2.md) | – | Nicht verwenden |

- **Gewinn (T):** nur mit Satzkontext, also bei Wortpaaren wie „die/dir“ oder „war/was“, und bei der Entscheidung zwischen zwei gleich guten Reparaturen. Bei deinem Einzelwort-Test praktisch null. Die früheren Messungen in PHASE-2 zeigen schon für Gemma nur kleine Gewinne bei hoher Laufzeit (Gemma etwa 51 ms Median je Wortgrenzen-Anfrage auf dem Windows-PC, auf dem Telefon ungemessen; R/U laut PHASE-2).
- **Kosten:** APK ist mit Diktat bereits ~775 MB; ein 0.6B-Modell kostet weitere ~0,5 GB, ~300–600 MB RAM und spürbar Akku; das kollidiert mit Priorität 4.
- **Empfehlung:** Kein großes LLM jetzt. Nach B–D prüfen, ob ein eigenes, kleines Wortmodell (unter 30 MB) als Kontextterm in der Konfidenz (C) messbar falsche Ersetzungen senkt. Qwen3-0.6B höchstens als Forschungs-Vergleich in der Cloud.

## 4. Empfohlene Reihenfolge

| Schritt | Ergebnis | Nachweis | Freigabe nötig |
|---|---|---|---|
| 1. A Messung | Touch-Simulator, neue Held-out-Sets, Satz vs. Gboard auf denselben Koordinaten | R, E | Nur die optionale Übungs-Aufnahme |
| 2. B Touch-Decoder, zunächst nur Vorschlagsleiste | Mehr richtige Vorschläge, frühe Erkennung; Leertaste unverändert | R, dann E | Nein (nur Vorschläge) |
| 3. C Konfidenz-Gate für die Leertaste | Automatische Ersetzung nur über kalibrierter Schwelle, ≤ 1/1.000 falsch | R, E, dann G durch dich | Ja, neue Art automatischer Ersetzung |
| 4. D Persönliches Tastenmodell | Mitten aus Heatmap im Decoder | R, G | Ja, falls die Erfassung dafür standardmäßig an sein soll |
| 5. E Kontextmodell | Entscheidungsvorlage mit zwei verglichenen Ansätzen | R | Ja bei > 20 MB oder unklarer Lizenz |

Schritt 2 zuerst nur für die Vorschlagsleiste ist der sichere Einstieg: Er macht nichts automatisch, zeigt aber sofort, ob das Wort früher und öfter richtig vorn steht. Erst wenn das auf A gemessen gut aussieht, darf die Leertaste mit Schritt 3 darauf zugreifen.

## 5. Abhängigkeiten und Risiken

- `FuzzyRepair` und `SpaceCorrection` werden gerade anderweitig bearbeitet. Schritt 2 und 3 brauchen eine eigene Übergabe.
- `Board` muss Koordinaten weiterreichen. Das ändert nichts Sichtbares, berührt aber eingefrorenen Code; das sollte vor dem Start mit dir abgesprochen sein.
- Datenschutz: Koordinaten nur im Speicher und nur für das gerade getippte Wort; nichts davon in Logs oder Diagnose. Geschützte Felder bleiben ohne Lernen.
- Größtes fachliches Risiko: synthetische Tipps sind kein echtes Tippen. Deshalb Gboard-Vergleich auf denselben Koordinaten und, wenn du willst, die Übungs-Aufnahme.

## Quellen

1. Ouyang et al. 2017, *Mobile Keyboard Input Decoding with Finite-State Transducers*, https://arxiv.org/pdf/1704.03987
2. Sivek & Riley 2022, *Spatial Model Personalization in Gboard*, https://arxiv.org/pdf/2209.11311
3. *Neural Search Space in Gboard Decoder* 2024, https://arxiv.org/html/2410.15575v1
4. Fowler et al. 2015, *Effects of Language Modeling and its Personalization on Touchscreen Typing Performance*, https://research.google/pubs/pub43272
5. Yin et al. 2013, *Making Touchscreen Keyboards Adaptive to Keys, Hand Postures, and Individuals*, https://research.google/pubs/pub41930/
6. Satz intern: `PHASE-2.md` (Modellvergleiche, Lizenzen), `app/everyday/STATUS.md`, PR #34, Code `FuzzyRepair.java`, `SatzIME.resolveTap`, `Board.touchBin`

Nachweisstufen: Aussagen über Gboard stammen aus den Veröffentlichungen, nicht aus eigener Messung. Aussagen über Satz-Code sind T (gelesen). Erwartete Gewinne sind T. Lizenzangaben stammen aus Modellkarten und sind vor jeder Nutzung an den exakten Dateien zu prüfen.
