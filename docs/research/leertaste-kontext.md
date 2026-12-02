# Leertaste mit neuronalem Satzkontext

Stand 01.12.2026 · Messbericht und Entscheidungsvorlage zu Issue #59 und #61, Folgeschritt aus [leertaste-schwellen.md](leertaste-schwellen.md) · Baseline `main` = `a725dde` (0.7.1 plus Kontextmodell auf einem Thread) · alle Zahlen Stufe **R** (Desktop-Replay), wo nicht anders genannt

## Kurzfassung

1. **Die Leertaste liest jetzt den Satzkontext des neuronalen Modells mit.** Das Modell (`context.onnx`) läuft ohnehin auf dem Vorhersage-Thread, sobald ein Wort fertig ist, für die Leiste des nächsten Worts. Seine Wortanteile bleiben jetzt für genau diesen Satzanfang liegen; die Leertaste rechnet damit, ohne das Modell ein zweites Mal laufen zu lassen.
2. **Zwei Ansätze auf dev verglichen** (Kreuzvalidierung, gleiche Grenzen für Fehlgriffe wie heute): A, zwei zusätzliche Merkmale für das Gate: +1,6 % Reparaturen. **B, der Kontext fließt in die Kandidatensuche selbst: +4,2 %**, dabei weniger falsche Wörter. Gewählt: B.
3. **Am Satzanfang bleibt alles wie heute.** Ein erster Lauf mit Kontext auch ohne Vorwort ersetzte seltene Chat-Wörter mehr als doppelt so oft (41 → 102) und reparierte 9 % weniger echte Rechtschreibfehler. Deshalb gilt der Kontext nur mit mindestens einem Wort davor. Ohne Modell (abgeschaltet, zu langsam, noch nicht gelaufen) entscheidet die Leertaste bitgleich wie 0.7.1.
4. **Held-out test12s, einmal gemessen:** repariert 57,6 → 59,5 % (16.603 → 17.158 von 28.817), falsche Wörter für Vertipper 181 → 182, **richtig getippte Wörter ersetzt 27 → 30** von 31.229. Drei der vier neuen Ersetzungen sind Endungen von Ordnungszahlen („2nd“, „4th“), die das Panel als eigene Wörter tippt. Dagegen hilft eine neue Regel (Buchstaben direkt hinter einer Ziffer werden nie ersetzt, T). Die vierte ist „geliftet“ → „gelüftet“; dafür entfällt „fachkraefte“ → „fachkräfte“.
5. Weil die Rohzahl der falschen Ersetzungen steigt, entscheidet der Eigentümer. **Empfehlung: B mit der Ziffern-Regel übernehmen.** Der Eigentümer hat am 01.12.2026 „Ja, nach Review und Emulator“ gewählt.

## Was sich ändert

- `Predictor.neural` gibt nach jedem Lauf die Wortanteile des Modells (16.382 Werte, 64 KB, nur im Speicher) samt Eingabefolge an `SpaceCorrection.neural`. `Predictor.sequence` baut diese Folge an einer Stelle für beide.
- `SpaceCorrection.correct(..., taps, ...)` holt die Anteile nur, wenn die Folge genau zur Vorgeschichte des Worts passt und sie mindestens ein Wort enthält (`neuralShares`). Dann mischt `touchCandidate` sie wie `Predictor.context()` in den Kontext (N-Gramm-Anteil + 1,2 × Modell), und `SpaceGateContext` entscheidet: neu angepasst wie `SpaceGate` (120 monotone Bäume, Tiefe 3, dieselben 18 Merkmale), Schwellen 0,935 für unbekannte Wörter ab 4 Buchstaben, 0,97 für bekannte und kurze, 0,98 für großgeschriebene bekannte (Namen, Substantive), AGREE 0,8. Sonst gilt `SpaceGate` wie bisher.
- `SatzIME.applyCorrection`: Steht direkt vor dem Wort eine Ziffer (2nd, 4th, 3te, 10er), ersetzt die Leertaste nichts.
- Keine neuen Daten, nichts wird gespeichert; Leiste, Tastatur und Modell unverändert. Die Leiste rechnet mit demselben Ausdruck wie vorher und sollte bitgleich bleiben (T, nicht neu gemessen).

## Daten und Vorgehen

- **dev** wie in Schritt C: UD German-GSD train, UD English-EWT train, TSI-Schreiber 01–08, 120.022 Zeilen, Panel `3100aaf0…`. Davon 111.500 mit mindestens einem Wort Vorgeschichte.
- **Dev-Prüfungen:** `chat` (seltene gültige Kurzwörter ohne Kontext), neu **`chat-context`** (dieselben Wörter nach den ersten ein bis acht Wörtern eines zufälligen dev-Satzes; ein harter Fall, weil das seltene Wort selten in einen Nachrichtensatz passt), `crate` (echte englische Rechtschreibfehler ohne Kontext), `swap` (Buchstabendreher, #61).
- **test12s** (neu, vorher nie gelesen): die ungerade Hälfte des Denglisch-Reddit-Korpus (HaifaCLG/Denglisch 0910130, Hälften nach dem Hash aus `context_bench.py`, dev8 hat die gerade) und die Nutzerzüge des Testteils von Schema-Guided Dialogue (google-research-datasets/dstc8-schema-guided-dialogue e852981, jeder Satz einmal), TSI-Schreiber 09–16, je Sprache 15.000 Wörter, 60.046 Zeilen, Panel `3a0d06d2…`. Ohne Wortarten, also ohne Namenszählung. Einmal gemessen, nur mit der fertigen Variante, danach verbraucht.
- Gepaart gegen `a725dde` mit Tipp-Positionen auf beiden Seiten (`--taps-baseline`). Auf der Kandidatenseite läuft das Modell vor jedem Wort außerhalb der Zeitmessung, wie in der App beim vorherigen Wort (`--neural`).
- Wahl der Schwellen: nur auf der dev-Kreuzvalidierung, als größte Zahl Reparaturen, bei der weder richtig getippte Wörter ersetzt noch Vertippern falsche Wörter gegeben werden als mit dem heutigen Gate. CAPITALIZED bleibt mindestens 0,98 (Wahl des Eigentümers in F, wegen „tim“ → „tom“).

## Zwei Ansätze (dev, Kreuzvalidierung, nur Wörter mit Vorgeschichte)

| Ansatz | repariert (von 57.765 Vertippern) | richtig getippt ersetzt | falsches Wort für Vertipper | Schwellen |
|---|---:|---:|---:|---|
| heute, Schwellen von F | 31.694 | 22 | 400 | 0,93 / 0,97 / 0,98 |
| heute, nur Schwellen neu gewählt | 31.762 (+0,2 %) | 22 | 393 | 0,935 / 0,965 / 0,98 |
| **A** zwei Merkmale: Kontextkosten von Kandidat und Getipptem mit Modell | 32.202 (+1,6 %) | 22 | 384 | 0,935 / 0,97 / 0,98 |
| **B** Modell im Kontext der Kandidatensuche, Gate neu angepasst | **33.039 (+4,2 %)** | **21** | **359** | 0,935 / 0,97 / 0,98 |

B findet öfter überhaupt das richtige Wort (Kandidat richtig bei 45.943 statt 45.333 Vertippern) und ist sich dabei sicherer. A kann nur die Sicherheit für denselben Kandidaten verschieben. Ohne die Untergrenze für CAPITALIZED läge B bei 33.086 (`unconstrained-capitalized/`).

**Erster Lauf, verworfen:** B auch am Satzanfang (dort sieht das Modell nur den Satzbeginn) brachte auf dev +4,2 % mit Schwellen 0,95 / 0,955 / 0,955, aber chat 41 → 102 und crate 5.333 → 4.862 echte Rechtschreibfehler repariert (−9 %). Beide Prüfungen tippen ohne Kontext. Ergebnisse in `first-run-with-sentence-start/`.

## Gewählte Variante B, gepaart gegen a725dde

| Set | repariert | richtig getippt ersetzt | davon Namen | falsches Wort für Vertipper | gewonnen / verloren | Leertaste p95 Desktop |
|---|---|---|---|---|---|---|
| dev (in-sample) | 33.385 → 34.637 von 61.657 (54,1 → 56,2 %) | 24 → 22 von 58.365 | 4 → 4 | 407 → 374 | 2.170 / 918 | 1,14 → 1,15 ms |
| dev ohne Modell | 33.385 → 33.385 | 24 → 24 | 4 → 4 | 407 → 407 | 0 / 0 | – |
| **test12s** | **16.603 → 17.158 von 28.817 (57,6 → 59,5 %)** | **27 → 30 von 31.229** | – | **181 → 182** | 947 / 392 | 0,95 → 0,99 ms |

test12s nach Teilen: Deutsch (Denglisch) normal 3.138 → 3.194, fuzzy 5.497 → 5.683, richtig getippt ersetzt 19 → 19; Englisch (Dialoge) normal 2.753 → 2.827, fuzzy 5.215 → 5.454, ersetzt 8 → 11. Die geänderten Ersetzungen richtiger Wörter (nach der Messung angesehen, nicht zum Abstimmen): neu „nd“ → „and“ (2×), „th“ → „the“, „geliftet“ → „gelüftet“; weggefallen „fachkraefte“ → „fachkräfte“. „nd“ und „th“ stehen im Korpus 3.623-mal direkt hinter einer Ziffer und nur 3-mal allein; der Satztrenner des Panels macht aus „2nd“ ein Wort „nd“. In der App bildet „nd“ nach „2“ tatsächlich ein eigenes Wort (`SatzIME` startet nach einer Ziffer ein neues), deshalb ist die Ziffern-Regel nötig. Sie ist nur gelesen geprüft (T), das Panel bildet Ziffern nicht ab.

Dev-Prüfungen:

| Prüfung | heute | B |
|---|---|---|
| chat: seltene Kurzwörter ohne Kontext ersetzt | 41 von 6.629 | 41 |
| chat-context: dieselben mitten im Satz ersetzt | 58 von 6.629 | 49 |
| crate: echte Rechtschreibfehler repariert / richtige Schreibung ersetzt / falsches Wort | 5.333 / 3 / 182 | gleich (ohne Kontext) |
| swap: Dreher kurz / lang repariert | 616 / 3.431 von 3.251 / 4.800 | 747 / 3.532 |

Gewinne liegen vor allem bei schlampigem Tippen (fuzzy) und kurzen Drehern (#61: +21 % bei kurzen Wörtern). Verluste (918 auf dev, 392 auf test12s) sind Wörter, die heute repariert werden und mit Kontext nicht mehr; die Summe ist deutlich positiv.

## Kosten

- **Latenz Leertaste:** zusätzlich nur das Bilden der Eingabefolge (bis 12 Wörter nachschlagen) und je Kandidat ein Tabellenzugriff. Desktop-p95 dev 1,14 → 1,15 ms, test12s 0,95 → 0,99 ms (R). Die Ziffern-Regel fragt das Textfeld einmal mehr ab (T). Telefon ungemessen (U).
- **Vorhersage-Thread:** je neuem Satzanfang ein Feld mit 16.382 Werten (64 KB) statt keinem; das Modell läuft nicht öfter (T).
- **APK:** `SpaceGateContext` mit 120 Bäumen, etwa so groß wie `SpaceGate` (wenige KB).
- Keine neuen Daten, keine Berechtigung, nichts verlässt das Gerät oder wird gespeichert.

## Abwägung und Empfehlung

Auf dev ersetzt B weniger richtige Wörter als heute (24 → 22) und gibt weniger falsche Wörter (407 → 374); in der Kreuzvalidierung ebenso. Auf test12s steigt die Rohzahl um 3 auf 31.229 richtig getippte Wörter, und 3 der 4 neuen Fälle sind Ordnungszahl-Endungen, die die neue Ziffern-Regel in der App abfängt. Seltene Chat-Wörter mitten im Satz werden seltener ersetzt (58 → 49), am Satzanfang und ohne Modell ändert sich nichts. **Empfehlung: B übernehmen**, mit Emulatorprüfung (Leertaste mit Kontext, „2nd“, Passwortfeld) vor dem Merge. Wer gar keine zusätzliche Rohzahl will: Nicht übernehmen; dann bleibt die Leertaste wie 0.7.1.

## Hinweise aus dem Review (01.12.)

- **Replay synchron, App asynchron (T):** Das Replay lässt das Modell vor jedem Wort laufen. In der App kommen die Anteile vom Vorhersage-Thread; ist die Leertaste schneller als dieser (schnell getipptes kurzes Wort nach einem neuen Satzanfang), fehlen sie, und es gilt bitgleich die Entscheidung von 0.7.1. Der Gewinn im Alltag ist deshalb eher etwas kleiner als gemessen, ein zusätzliches Risiko entsteht nicht.
- **Ziffern-Regel und gelernte Reparaturen:** Hinter einer Ziffer wird gar nichts ersetzt, auch keine gelernte Übungs-Reparatur (die Paare sind an Wörtern ohne Ziffer gelernt). Gewollt.
- **Nur Satzzeichen als Vorgeschichte** zählt jetzt als Satzanfang (`neuralShares` verlangt einen Buchstaben). In der App liefert `SatzIME.contextOf` ohnehin nur Wörter; das Panel ebenso, an den Messungen ändert sich nichts (T).

## Emulator (E, 01.12.)

ba57bf7 gegen main ae3d515, lokale Builds mit dem Release-Zertifikat: VERIFY typing 24/24 auf beiden, speed p95 209 gegen 230 ms. gbv1, erste 160 Wörter (nur Vergleich, nie zum Abstimmen): 52 statt 48 von 75 Vertippern repariert (of, who, müssen, auch), keine Verluste, 0 falsche Ersetzungen in allen Gruppen. „the 2nd one“, „am 3te mal“, „on the 4th“ bleiben stehen; im Passwortfeld ändert sich nichts. Ergebnisse: `app/everyday/results/touch-space/neural/emulator-ba57bf7/`.

## Ungeprüft

- Telefon (G), Privatmodus und die Latenz der Leertaste auf dem Gerät.
- PR #64 (Einträge lernen) ist eingemergt; dev auf dem zusammengeführten Stand zählwertgleich nachgemessen (R). Wie Einträge und Leertaste im Alltag zusammenspielen, ist nur auf dem Emulator prüfbar.
- Persönliches Gedächtnis (Stufe 1) wirkt nicht auf die Leertaste: genutzt werden nur die Anteile des Modells, nicht `scores[]` mit Gelerntem.
- gbv1 (Gboard-Vergleich) nicht benutzt.

## Nachuntersuchung 02.12.2026: weitere Hebel ohne Gewinn

Für 0.7.12 geprüft, ob sich über PR #71 hinaus mehr aus dem Kontext holen lässt. Alles auf **dev** (Panel `3100aaf0…`, Stufe R), dieselbe Kreuzvalidierung und dieselben Grenzen wie oben (höchstens 22 richtig getippte Wörter ersetzt, höchstens 400 falsche Wörter für Vertipper, CAPITALIZED ≥ 0,98), nur Wörter mit Vorgeschichte. Bezugspunkt ist B auf `main` 0718c9d (reproduziert bitgleich: 33.039 repariert, 21 / 359).

| Variante | repariert | richtig getippt ersetzt | falsches Wort |
|---|---:|---:|---:|
| B heute | 33.039 | 21 | 359 |
| Kontextgewicht in der Kandidatensuche 0,8 / 1,3 / 1,6 (heute 1) | 32.125 / 32.589 / 33.107 | 22 / 22 / 22 | 359 / 352 / 363 |
| Modellgewicht im Mix 0,7 / 2,5 (heute 1,2) | 32.781 / 32.410 | 22 / 22 | 372 / 327 |
| 16 statt 8 Decoder-Kandidaten | 33.039 | 21 | 359 |
| Gate mit 240 Bäumen, Tiefe 4 | 32.342 | 22 | 380 |
| + Modellkosten von Kandidat und Getipptem, Rang im Modell als eigene Merkmale | 33.265 (+0,7 %) | 22 | 354 |
| + Platz des Kandidaten in der Leiste (Befund aus #59) | 32.712 | 22 | 368 |
| + beides | 33.358 (+1,0 %) | 22 | 384 |

Die Schwankung zwischen gleichwertigen Varianten liegt bei etwa ±1,5 %; kein Ergebnis hebt sich davon ab, und die beste Variante gibt mehr falsche Wörter. **Nichts davon wird übernommen**, das zurückgehaltene Set test14s (GermEval-2014 dev, WNUT-17 dev und train) bleibt ungelesen und frei für den nächsten echten Kandidaten.

Warum die Leiste nicht hilft: Der Kandidat der Leertaste steht bei 30.289 seiner 45.943 richtigen Fälle auch auf Platz 1 der Leiste, aber bei richtig getippten Wörtern (51.855 mit Kandidat) ebenfalls 1.607-mal. Die Leiste rechnet mit denselben Tippkosten und demselben Kontext; sie trennt richtig getippte seltene Wörter nicht besser von Vertippern. Dass Gboard im Vergleich (#59) mehr ersetzt, kauft es mit deutlich mehr falschen Ersetzungen (gbv1: 23 gegen 0).

Was bleibt: Die Grenze setzt das Budget für falsche Ersetzungen, nicht die Kandidatensuche (richtiger Kandidat bei 45.943 von 57.765 Vertippern, davon 33.039 freigegeben). Mehr Reparaturen gibt es nur mit einem besseren Kontextmodell (Ansatz B aus [kontextmodell-schritt-e.md](kontextmodell-schritt-e.md), Freigabe des Eigentümers nötig), mit persönlichem Wissen an der Leertaste (Stufe 4 der Persönlichkeits-Engine, test9p-c) oder mit einer Lockerung, die mehr falsche Ersetzungen bringt (Freigabe des Eigentümers). Realwortfehler (no/on, ist/its, 2.293 der kurzen Dreher) brauchen eine neue Eingriffsart.

## Wiederholen

```
KEYBOARD_CACHE=<cache> python app/everyday/touch_space_neural.py compare results/touch-space/neural/dev-compare.json   # A gegen B, ca. 5 min
KEYBOARD_CACHE=<cache> python app/everyday/touch_space_neural.py fit B results/touch-space/neural/dev-fit.json        # erzeugt SpaceGateContext.java
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split dev --baseline a725dde --taps-baseline --neural out.json
# --split chat | chat-context | crate | swap | test12s; ohne --neural: Rückfall ohne Modell (bitgleich mit a725dde)
```

Der Cache braucht zusätzlich zu Schritt C `mixed.zip` (Denglisch) und `t12/sgd/dialogues_001…034.json`; das ONNX-Desktop-Jar (`onnxruntime-1.20.0.jar` als `phase2/ort/classes.jar`) lädt `context.onnx` auch unter Linux. Ergebnisse: `app/everyday/results/touch-space/neural/`.
