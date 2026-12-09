# Fehlende Umlaute in unbekannten Komposita (COMPOUND_UMLAUT)

Stand 07.12.2026. Die Weiterentwicklung der Regel aus der Studie in PR #260 ist für 0.9.0 freigegeben (neue Eingriffsart, Merge erst nach der Entscheidung auf Basis der Zahlen). Abnahmeregel (07.12.): höchstens eine neue falsche Ersetzung je 20 zusätzliche Reparaturen und insgesamt höchstens 0,2 % der Fälle; Namen und englische Wörter zählen doppelt.

## Was die Regel tut

An der Leertaste, nur für ein mit Shift begonnenes Wort mitten im Satz, das die bisherige Entscheidung stehen lässt (Touch-Gate lehnt ab, die Umlautregel für Lexikonwörter findet nichts), in beiden Sprachen außer „Nur Englisch“ und ohne Umlauttasten im Layout:

- Getippt sind 8 bis 24 Buchstaben a–z oder ß, ohne Umlaut, und das Wort steht nicht im Lexikon.
- Für jede Teilung in zwei Teile von mindestens vier Buchstaben werden a, o, u einzeln zu ä, ö, ü. Der zweite Teil muss ein Lexikon-Nomen sein. Der erste Teil ist ein Lexikon-Nomen, ein Lexikonwort genau wie getippt oder ein Lexikon-Nomen mit Fugen-s.
- Ersetzt wird nur, wenn über alle Teilungen genau eine Schreibweise herauskommt.
- Sie enthält sich, sobald eine Teilung der Buchstaben wie getippt zwei Lexikonwörter ergibt (ein richtig geschriebenes Kompositum, das das Lexikon nicht kennt, etwa „Katzenbaum“), auch mit Fugen-s.

Beispiele (Selbsttest `app/everyday/compound_umlaut_check_java.py`): „Gemusesuppe“ → „Gemüsesuppe“, „Wassermuhle“ → „Wassermühle“; „Katzenbaum“, „Blumentopf“ und kurze Wörter bleiben. Die Ersetzung läuft als `UMLAUT_ACCEPTED`, also mit derselben Rücknahme (Rücktaste, Ablehnung merken) wie die bisherige Umlautregel. Es wird nichts gespeichert. Schalter im Code: `SpaceCorrection.COMPOUND_UMLAUT`.

Nicht abgedeckt (bewusst): Satzanfang (automatisch groß), klein getippte Wörter, drei- und mehrteilige Komposita, Teile unter vier Buchstaben, Fugen-n/-en (auf dev nur +4, weggelassen), erster Teil als Adjektiv oder Verb mit Umlaut („Südwestecke“, „Rückkauf“).

## Entwicklung (nur Entwicklungsdaten, R)

Baseline main a7fa735 (mit #259 und #260), beide Seiten in Java mit neuronalem Kontext, Tastenmitten. `app/everyday/compound_umlaut_java.py`.

| Variante | dev8 (6000, Panel aus #260) | devu (7339, UD German-GSD train) |
|---|---|---|
| Nomenpaar (Prototyp a1c5383, in Java nachgebaut, 0 Abweichungen vom Python-Prototyp) | +110 / 0 neue Fehlgriffe | +233 / 0 |
| erster Teil beliebiges Wort | +223 / 1 | +460 / 9 gewichtet (Namen: Mogendorf → Mögendorf, Hubengericht → Hübengericht …) |
| **Nomen oder Wort wie getippt (gewählt)** | +180 / 0 | +367 / 0 |
| + Fugen-s (**gewählt**, endgültig) | +212 / 0 | +436 / 0 |
| + Fugen-n/-en | +199 / 0 (vor einer Korrektur der Fugen-Logik) | +406 / 0 |
| Sperre nur bei Nomen als zweitem Teil | +285 / 5 | +575 / 27 gewichtet, verfehlt die Regel (Waldenburger → Waldenbürger u. a.) |

Weitere Entwicklungsprüfungen mit der gewählten Fassung:

- Realistische Tipp-Streuung (touch_space `--split shift`, dev, TSI-Schreiber 01–08, 43.330 Wörter, `--taps-baseline --neural --neural-baseline`, Baseline a7fa735): Ausgaben identisch zu main, falsche Ersetzungen 10 → 10. Die Regel greift dort nie, weil das Panel keine Komposita ohne Umlaut enthält; die Gewinne unten stammen aus angereicherten Panels (Tastenmitten, jeder Umlaut weggelassen) und überzeichnen die Alltagswirkung. `results/komposita-umlaute/dev-shift-tsi.json`.
- gbv2 (nur Vergleich, nicht abgestimmt, `gbv2_space.py`, Kandidat e62f2a1): 441 → 445 von 600 Vertippern richtig, falsche Änderungen 12 → 12, Kontrollen 448/448 unverändert. `gbv2-baseline.json`, `gbv2-candidate.json`.
- Latenz (devu, 5 Läufe je Seite abwechselnd, Host-Zeit der ganzen Leertastenentscheidung, `--latency 5`): Median der p95 2,027 → 1,997 ms, also kein messbarer Unterschied. Einzelläufe schwanken um ±15 % (etwa p95 in `devu.json` und `test18s.json`); diese Einzelwerte sind Rauschen. `latency-devu.json`. Speicher: Die Regel hält keine Daten; sie erzeugt je Aufruf nur kurze Listen (T).
- Gewichtung: Namen (PROPN bzw. Entity-Tags) und die englische Gruppe von dev8 zählen doppelt; die GermEval-Kommentare ohne Tags ganz doppelt. test18s enthält praktisch keine englischen Wörter und 292 Namen; Englisch prüfen dev8 (1.500 englische Wörter, 0 Änderungen), gbv2 und ein Review-Lauf über 180 großgeschriebene englische Wörter aus EWT train (0 Änderungen).
- Gleichheit mit dem Prototyp: Der erste Java-Stand (Nomenpaar) traf auf dev8 in allen Fällen dieselbe Entscheidung wie der Python-Prototyp a1c5383. Die gewählte Fassung weicht in `dev8.json` absichtlich in 102 Fällen ab (`prototype_disagrees`); das sind genau die 212 − 110 zusätzlichen Reparaturen, keine Fehler.

## Bestätigung auf frischem Held-out test18s (einmal, R)

Vor der Auswertung in der Held-out-Registry eingetragen und per Hash eingefroren: Gerichtsentscheidungen des Legal-Entity-Recognition-Korpus (elenanereiss/Legal-Entity-Recognition, data/ler.conll, CC BY 4.0, SHA-256 b05bf297…581f; Entity-Tags als Namen) und die Trainingskommentare von GermEval-2021 (nur gezählt, SHA-256 4ffb1f9a…58e3; ohne Tags, daher zählt dort jeder neue Fehler doppelt). Großgeschriebene Wörter mitten im Satz, die das Lexikon nicht kennt, 8–24 Buchstaben, je Zielwort ein Fall, sauber (nur Wörter ohne Umlaut) und ohne Umlaute. Panel 7.330 Fälle, SHA-256 d149a0cea75e71442aece462609ed1436b732ef9c915ca31bf77029c90ef26e8. Kandidat e62f2a1.

| Gruppe | Fälle | richtig vorher → nachher | neue Fehlgriffe |
|---|---:|---:|---:|
| Gericht, Nomen ohne Umlaut | 3000 | 0 → 1087 | 3 (an schon falschen Wörtern) |
| Gericht, Nomen sauber | 3000 | 2998 → 2996 | 2 |
| Gericht, Namen ohne Umlaut | 33 | 0 → 4 | 0 |
| Gericht, Namen sauber | 259 | 259 → 259 | 0 |
| Kommentare ohne Umlaut | 207 | 0 → 52 | 0 |
| Kommentare sauber | 831 | 807 → 807 | 0 |
| **Alle** | **7330** | **+1143** | **5 (gewichtet 5)** |

Erlaubt nach der Abnahmeregel: min(1143 / 20, 0,2 % × 7330) = 14,66. **Bestanden.** p95 im selben Einzellauf 1,854 → 1,994 ms (Rauschen, siehe Latenz oben).

Neue Fehlgriffe einzeln (aus den CC-BY-Gerichtstexten):

1. Fugen-s mit Wort, das dem Lexikon fehlt, dessen Umlautform es aber kennt: „Auszahlungsbetrag“ → „Auszählungsbetrag“, „Auszahlungsrichtlinie“ → „Auszählungsrichtlinie“ (beide sauber getippt) und „Auszahlungsanspruche“ → „Auszählungsansprüche“. Ein Stamm, drei Fälle.
2. Nur ein Teil repariert, weil der andere wie getippt ein Lexikonwort ist: „Bruhwurfel“ → „Bruhwürfel“ (gemeint „Brühwürfel“; „bruh“ steht im Lexikon), „Gansesager“ → „Gänsesager“ (gemeint „Gänsesäger“). Das Wort war vorher schon falsch und bleibt falsch.

Damit ist test18s verbraucht. Folgeideen (nur nach erneuter Messung auf neuem Held-out): Fugen-s nur, wenn die Stammform ohne Umlaut kein deutsches Wort sein kann; englische Kurzwörter als ersten Teil ausschließen.

## Ungeprüft

Telefon (G) und Emulator (E) offen. Latenz nur auf dem Desktop (Host-Zeit). Satzanfang und klein getippte Wörter nicht betroffen.
