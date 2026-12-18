# C1 Meilenstein 1: Messbasis des heutigen Kontextmodells (test27c)

Nachweisstufe **R** (Desktop-Replay, Cloud). Modell: `context.onnx` und `lex.pack` von main 929fda3 (0.11.5). Nichts am App-Code, nichts abgestimmt.

**Held-out `test27c`** (neu, einmal gemessen, danach verbraucht): Wiki-40B Deutsch validation, Shard 00000, erste 20.000 Artikel (sha256 der Datei b4b9bd6e…f2ab, CC BY-SA 3.0) und Taskmaster-3 data_07 User-Turns (sha256 becec1c0…fdb). Je Gruppe 3.000 laufende Wörter, Bedingungen normal und fuzzy (Faktor 1,6), TSI-Schreiber 09–16, Panel-SHA-256 72931662…47cd (Registry-Eintrag test27c). Die deutsche Seite ist formaler Wikipedia-Text, deutscher Chat ist nicht dabei. Nur Zählwerte, kein Text gespeichert.

| Gruppe, Bedingung | Wörter | nächstes Wort Top 1 | Top 3 | Top 3 nach 1 Buchst. | nach 2 | nach 3 | Wortende sauber / beschädigt (Top 3) |
|---|---|---|---|---|---|---|---|
| DE normal | 3.000 | 8,5 % | 16,0 % | 31,1 % | 42,4 % | 38,7 % | 94,7 % / 82,8 % |
| DE fuzzy | 3.000 | – | – | 26,6 % | 36,0 % | 31,0 % | 97,8 % / 81,0 % |
| EN (Chat) normal | 3.009 | 19,0 % | 30,9 % | 50,4 % | 63,0 % | 76,8 % | 99,7 % / 92,2 % |
| EN (Chat) fuzzy | 3.009 | – | – | 43,3 % | 52,5 % | 67,4 % | 99,6 % / 87,2 % |

Eingesparte Buchstaben bei einem Tipp auf die Leiste: DE normal 4.904 von 18.070, EN normal 4.488 von 11.955. Rechenzeit (Desktop, kein Telefonwert): Kontext p95 1,4–1,7 ms, Tipp p95 1,8–1,9 ms. Die Spalten nach 1 bis 3 Buchstaben haben je Stufe eine andere Wortmenge (längere Ziele), sie sind nicht direkt vergleichbar.

Da die Baseline (929fda3) und der Arbeitsbaum dasselbe Modell nutzen, sind alle Unterschiede null; die Datei `test27c-heute.json` dient als Referenzspalte für spätere Student-Läufe (Variante `assets=<Ordner>`).

## Top-3-Übereinstimmung („Vertrautheit“)

`app/everyday/top3_overlap.py` spielt dasselbe Panel für zwei Seiten (Commit und/oder Ordner mit `context.onnx` und `lex.pack`) und vergleicht die Leiste nach gleicher Eingabe: gleiche drei Wörter, gleiche Reihenfolge, gleiches erstes Wort, mittlere Überschneidung, getrennt nach Start, 1, 2, 3, 4 und mehr Buchstaben.

- **Selbstprobe** (`--self-check`, `test27c-top3-selbstprobe.json`): 100 % in allen vier Gruppen und allen Stufen; das Werkzeug bricht sonst ab.
- **Gegenprobe** (dev8-Ausschnitt, je 150 Wörter DE und EN, Modell gegen „ohne Modell“, nicht committet): gleiche drei Wörter 49–55 %, gleiche Reihenfolge 39–47 %, mittlere Überschneidung rund 79 %. Das Werkzeug erkennt also Abweichungen.

Verwendung für Meilenstein 5 (Austausch): neues Modell gegen das alte auf einem frischen Held-out, Übereinstimmung berichten, zusammen mit Treffern und Latenz. Eine Schwelle dafür gibt es noch nicht und wird erst vor der Messung festgelegt, nie auf dem Testset.

Geändert in `context_bench.py`: Split `test27c`, Leser für Wiki-40B-TFRecords (ohne TensorFlow) und vier zusätzliche Klassen in der Kopierliste (SwipeExtra, SecretShape, PracticeSet, CompoundGate), damit der Replay seit den neueren Quellen in der Cloud ohne `satz.jar` baut.
