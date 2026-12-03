# Buchstabendreher und fehlende Umlaute an der Leertaste (#61, #60)

Stand 03.12.2026. Folgeschritt zu [starke-vertipper.md](starke-vertipper.md). Gepaart gegen `a33cd5d` (0.8.3, Stufe „mutig“), Tipp-Positionen und neuronaler Kontext auf beiden Seiten. Alle Zahlen Stufe R (Desktop-Replay), Compile-Check der ganzen App K. Emulator und Telefon ungeprüft (U).

## Kurzfassung

1. **Dreher mit Nachbartaste.** `TouchDecoder.whole` liest für jedes Wort gleicher Länge auch „zwei Nachbartipps vertauscht“, jeder Tipp an der Taste des jeweils anderen Buchstabens, für einen Preis wie ein fehlender Tipp (`swapped()`). Ein Dreher, bei dem zusätzlich ein Tipp daneben liegt, hat damit einen Kandidaten. Auf dem Held-out test15s: repariert **4,1 → 61,8 %** (6.010 Wörter), falsches Wort für den Vertipper 517 → 191.
2. **Der Abstand zum Zweitbesten bleibt gerade gelesen.** Die Leertasten-Tabellen sind auf Abständen zwischen gerade gelesenen Wörtern angepasst. Ein Mitbewerber, den erst ein Dreher plus Ausrutscher billig macht, verengt den Abstand deshalb nicht (`olds` in `SpaceCorrection.touchCandidate`). Ohne das verlor die Prüfung sauberer Dreher auf dev 30 Reparaturen (häufige Kurzwörter wie „edn“ → „den“), mit ihm 3.
3. **Kosten.** Im Alltagspanel test15s +129 Reparaturen, aber 4 zusätzlich ersetzte richtig getippte Wörter (22 → 26 von 29.894, davon Namen 8 → 10) und 40 zusätzliche falsche Wörter für Vertipper. Auf dev ebenso: richtig ersetzt 35 → 40, bei sauberen Drehern falsches Wort 51 → 64 von 8.051 (test15s 49 → 66), bei echten Rechtschreibfehlern (`crate`) neben +586 Reparaturen auch 543 → 626 falsche Wörter. Leertaste p95 auf dem Desktop 1,13 → 1,33 ms. Weil falsche Ersetzungen zunehmen, hat der Maintainer entschieden: Stufe „voll“ (A2).
4. **Fehlende Umlaute.** Neue Eingriffsart, braucht Freigabe. Lehnt das Gate ab, ersetzt die Leertaste das Getippte durch die Umlautform (a→ä, o→ö, u→ü in jeder Kombination), wenn diese im Satzzusammenhang mindestens e⁶ ≈ 400-mal wahrscheinlicher ist als das Getippte (unbekanntes Getipptes zählt als ungesehen). Held-out: ohne Umlaut getippte Wörter **44,3 → 69,1 %** richtig, gemeinte Wörter ohne Umlaut (schon, waren, wurde, englisch fur) 1 → 1 ersetzt von 2.401, Alltagspanel unverändert bis auf ein falsches Wort mehr.

## Dreher: vier Ansätze auf dev

Prüfungen auf dev (UD German-GSD und English-EWT train, TSI-Schreiber 01–08): das Alltagspanel `dev` (120.022 Zeilen), `swap` (saubere Dreher, 8.051), `swap-slip` (neu: Dreher plus genau ein Tipp auf einer anderen Taste, 6.031, Sätze [5::7]), `chat`, `chat-context` (seltene Kurzwörter), `crate` (echte Rechtschreibfehler), `shift`.

| Ansatz | dev repariert | dev richtig ersetzt | dev falsches Wort | swap | swap-slip | Bemerkung |
|---|---:|---:|---:|---:|---:|---|
| 0.8.3 | 39.124 | 35 | 1.240 | 4.536 | 292 | |
| A1: `swapped()`, Tabellen unverändert | 39.339 | 39 | 1.295 | 4.506 | 3.589 | saubere Dreher −30 |
| **A2: wie A1, Abstand gerade gelesen** | **39.363** | **40** | **1.315** | **4.533** | **3.596** | gewählt als Empfehlung |
| A3: wie A2, zweite Frage nicht für Dreher + Ausrutscher | 39.306 | 39 | 1.223 | 4.533 | 2.962 | weniger falsche Wörter |
| B: wie A1, alle vier Tabellen neu angepasst | 38.540 | 32 | 1.257 | 4.054 | 3.119 | verworfen |

- **B verworfen.** Die Neuanpassung wählt für den Kontext-Gate strengere Schwellen (STRICT 0,975, CAPITALIZED 0,995), damit die Budgets für Fehlgriffe halten. Folge: dev −584 Reparaturen, `shift` 5.813 → 909, saubere Dreher −482. Das dev-Panel enthält Dreher nur mit 0,2 % je Buchstabenpaar und kann den neuen Kandidatenraum kaum lehren.
- **A2 statt A1.** Der gerade gelesene Abstand hält saubere Dreher (−3 statt −30) und `crate`/`shift` gleichauf mit heute.
- **Die zusätzlichen Fehlgriffe** auf dev (35 → 40) sind richtig getippte seltene Namen, die ein Dreher plus Ausrutscher zu einem häufigen Wort macht. A3 nimmt davon nur einen weg und kostet ein Sechstel der neuen Dreher-Reparaturen.
- `chat` 41 → 41, `chat-context` 49 → 49, `crate` richtig ersetzt 4 → 4 (repariert 6.776 → 7.362, falsches Wort 543 → 626), `shift` 5 → 5 (repariert 5.813 → 5.859), saubere Dreher falsches Wort 51 → 64.
- Kurze saubere Dreher („dei“ → „die“, 2–3 Buchstaben) bleiben bei 23 %: Für sie gilt weiter die strenge Schwelle 0,97, und die zweite Frage gilt erst ab vier Buchstaben. Eigener Folgeschritt, braucht Daten zum Schaden bei unbekannten Kurzwörtern.

## Held-out test15s (einmal gemessen)

Neu, vor dem Lesen in der Held-out-Liste vergeben, Varianten vorher festgelegt: GermEval-2014 NER train (CC BY 4.0, sha `98682c21…0994`) und die Nutzer-Turns von Taskmaster-3 `data_00.json` (CC BY 4.0, sha `4edf9755…f7b6`, jeder Satz einmal), TSI-Schreiber 09–16, je Sprache 15.000 Wörter. Dazu dieselben Prüfungen auf diesen Sätzen: `test15s-swap`, `test15s-swapslip`, `test15s-umlaut`.

| | 0.8.3 | A2 | A3 |
|---|---:|---:|---:|
| Alltagspanel repariert (von 30.160 Vertippern) | 19.210 | 19.339 | 19.310 |
| richtig getippt ersetzt (von 29.894), davon Namen | 22 (8) | 26 (10) | 25 (9) |
| falsches Wort für Vertipper | 579 | 619 | 586 |
| saubere Dreher repariert (von 8.027) | 4.584 | 4.580 | 4.580 |
| Dreher + Ausrutscher repariert (von 6.010) | 244 | 3.712 | 3.055 |
| Dreher + Ausrutscher: falsches Wort | 517 | 191 | 184 |
| Leertaste p95 Desktop (Alltagspanel) | 1,13 ms | 1,33 ms | 1,45 ms |

Die Latenzen stammen aus parallel laufenden Messungen und schwanken um etwa ±0,2 ms; die Mehrarbeit von `swapped()` fällt nur für Wörter gleicher Länge an, deren gerade Summe unter der Schranke liegt.

## Umlaute

Regel in `SpaceCorrection.umlaut()`, nur im Pfad mit Tipp-Positionen, nur wenn das Gate ablehnt, nie mit Umlauttasten im Layout, ab drei Buchstaben, höchstens vier Vokale a/o/u. Ein mit Shift begonnenes Wort wird nur zu einem Wort, das das Lexikon großschreibt. Gelernte Wörter und zurückgenommene Korrekturen schützen wie bisher in `SatzIME.applyCorrection` (7 Tage Ruhe nach dem ersten Zurücknehmen, dauerhaft nach dem zweiten). Neuer Grund `UMLAUT_ACCEPTED` im Trace.

Prüfung `umlaut` (dev, Sätze [2::7]): deutsche Wörter mit Umlaut, sauber ohne Umlaut getippt (2.417), und Wörter ohne Umlaut, deren Umlautform ein Lexikonwort ist (1.178 deutsch, 630 englisch), sauber getippt.

| Abstand (log) | ohne Umlaut getippt: richtig | gemeinte ersetzt (de / en) | dev richtig ersetzt | chat-context |
|---|---:|---:|---:|---:|
| ohne Regel | 1.101 (45,6 %) | 0 | 40 (A2) | 49 |
| 2 | 1.957 | 5 / 2 | | 49 |
| 4 | 1.833 | 1 / 2 | 42 | 49 |
| **6** | **1.678 (69,4 %)** | **0 / 1** | **40** | **49** |
| 8 | 1.421 | 0 / 0 | 40 | 49 |
| 12 | 1.150 | 0 / 0 | | 49 |

Gewählt auf dev: 6, der größte Gewinn ohne zusätzliche Ersetzung im dev-Panel und mit einer Ersetzung eines englischen Namens unter 1.808 gemeinten Wörtern. Die Umlaut-Zeilen der Tabelle liefen gegen A1 statt A2 (die Regel greift erst nach dem Gate; die dev-Spalte lief gegen A2 `8a29451`).

Shift-Prüfung (dev, gegen A2 `8a29451`): mit Regel unverändert (richtig ersetzt 5 → 5, repariert 5.859 → 5.859); die Prüfung tippt Umlaute aber selbst exakt, sie misst also nur den Schaden an mit Shift begonnenen Wörtern, nicht den Gewinn.

Held-out `test15s-umlaut`: richtig 1.893 → 2.954 von 4.273, gemeinte ersetzt 1 → 1 von 2.401, falsches Wort 23 → 25. Alltagspanel test15s mit Regel: wie A2, ein falsches Wort mehr (620).

Grenzen: „fur“ bleibt in 28 dev-Fällen stehen (am Satzanfang oder nach Namen reicht der Kontext nicht für das 400-Fache); gültige Paare, die beide häufig sind (schon/schön, waren/wären, wurde/würde, lasst/lässt, lange/länge), ersetzt die Regel absichtlich fast nie. Getippt mit ß-Ersatz („strasse“) ist nicht Teil der Regel.

## Risiken und Ungeprüftes

- E und G ungeprüft. Im Alltag zeigt erst das Telefon, ob Namen häufiger angefasst werden.
- Alle Held-outs nutzen dieselben TSI-Schreiber 09–16; neu sind die Sätze, nicht die Hände.
- Das Panel enthält Dreher nur mit angenommener Rate; die Prüfungen `swap-slip` und `test15s-swapslip` messen die Klasse gezielt, sagen aber nichts über ihre Häufigkeit im Alltag.
- Die Umlaut-Prüfung tippt sauber; mit zusätzlichen Ausrutschern entscheidet zuerst das Gate.

## Nachstellen

```
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split dev|swap|swap-slip|chat|chat-context|crate|shift|umlaut --baseline a33cd5d --taps-baseline --neural --neural-baseline out.json
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split test15s|test15s-swap|test15s-swapslip|test15s-umlaut ...   # verbraucht
```

Cache zusätzlich: `t15/germeval14-train.tsv` (media.githubusercontent.com/media/philipp-kohl/ner-datasets/main/raw_data/germeval_14/NER-de-train.tsv), `t15/tm3-00.json` (raw.githubusercontent.com/google-research-datasets/Taskmaster/master/TM-3-2020/data/data_00.json). Ergebnisse: `app/everyday/results/touch-space/dreher/` (a1, a2, a3, b-alle-tabellen-neu, test15s) und `app/everyday/results/touch-space/umlaut/` (dev, test15s). Nur Summen, keine Wörter.
