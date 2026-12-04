# Großgeschriebene Vertipper an der Leertaste

Stand 04.12.2026 · Messbericht · Anlass: Gboard-Vergleich mit 0.8.4 (`docs/research/gboard-vergleich-0.8.4.md`, PR #161) · Baseline `380afc8` (0.8.4) · alle Zahlen Stufe **R** (Desktop-Replay auf dev), wo nicht anders genannt

## Kurzfassung

1. **Befund (E, gbv2):** Groß geschriebene Wörter mit starken Vertippern, Drehern oder fehlendem Umlaut repariert Satz 85 von 227, Gboard 186. Alle diese Wörter stehen in gbv2 mitten im Satz und sind mit Shift getippt (Substantive, Namen). Satzanfänge enthält gbv2 nicht.
2. **Satzanfang ist nicht das Problem.** Ein automatisch großgeschriebenes Wort am Satzanfang entscheidet die Leertaste wie ein klein getipptes (T, Code gelesen; R: Satzanfang mit Buchstabe 1, 2 und 4 daneben 78 % repariert auf Deutsch, 85 % auf Englisch). Die Lücke liegt allein bei Wörtern, die mit Shift begonnen werden.
3. **Ursache (R, Aufschlüsselung auf dev):** Für Shift-Wörter gelten seit #58 vier Sperren: (a) das Ziel muss ein Wort sein, das das Lexikon großschreibt; (b) Schwelle 0,98 statt 0,935; (c) keine zweite Frage; (d) ist das Getippte ein bekanntes Wort, bleibt es stehen, auch wenn nur der Umlaut fehlt. Größter Einzelgrund ist (a): Das Lexikon führt jede Schreibung nur einmal; deutsche Substantive, die auch Verb oder englisches Wort sind („Start“, „Million“), und fast alle englischen Wörter in Namen und Titeln („Church“, „President“) stehen dort klein. Bei englischen Shift-Wörtern mit Buchstabe 1, 2 und 4 daneben war der Kandidat in 496 von 2.500 Fällen richtig und mindestens 98 % sicher, wurde aber nur wegen (a) nicht eingesetzt. (d) und feste Regeln hielten 500 von 2.500 Shift-Wörtern ohne Umlaut fest („Kurze“ für „Kürze“).
4. **Vorschlag „vorsichtig“ (im Code):** (a) fällt weg, (d) wird für die Umlaut-Regel geöffnet. Schwelle 0,98 und „keine zweite Frage“ bleiben. Auf dev: Shift-Wörter mit eingebauten Fehlern 28,7 → 36,8 % repariert (Deutsch), 19,3 → 39,1 % (Englisch); natürliche Shift-Vertipper 21,3 → 31,3 %. Richtig getippte Shift-Wörter ersetzt 5 → 10 von 15.771 (0,63 ‰, vergleichbar mit klein Getipptem heute: 40 von 58.365 = 0,69 ‰; bei so kleinen Zahlen ist kein Unterschied belegt), davon Namen 2 → 6 von 7.440. Falsches Wort für einen Vertipper 21 → 78 von 27.559.
5. **Stufe „mutig“ (Schalter `SHIFT_SECOND_QUESTION`, aus):** zusätzlich die zweite Frage für Shift-Wörter, wenn das Lexikon den Kandidaten großschreibt. Natürliche Shift-Vertipper 45,7 %, eingebaute Fehler 47,8 / 52,0 %. Kosten: richtig getippte ersetzt 21 von 15.771 (1,3 ‰), davon Namen 13 („Fujishima“ → „Fukushima“, „Mölker“ → „Möller“), falsches Wort 269.
6. Klein Getipptes und Satzanfänge bleiben bitgleich (dev 120.022 Zeilen, `chat`, `chat-context`: 0 Unterschiede). Latenz unverändert.
7. Beide Stufen lockern eine Sperre und ersetzen mehr richtige Wörter als 0.8.4. Empfehlung: „vorsichtig“.
8. **Gewählt: Stufe „vorsichtig“.** „mutig“ bleibt aus.

## Was sich ändert

`SpaceCorrection.correct(..., taps, ...)`, nur für Wörter, die mit Shift begonnen werden (erster Buchstabe groß, Rest klein, nicht automatisch großgeschrieben), nur mit Tipp-Positionen:

- **Ziel darf klein im Lexikon stehen.** Der Kandidat des Touch-Decoders wird auch eingesetzt, wenn das Lexikon ihn kleinschreibt; ausgegeben wird er großgeschrieben wie getippt („Untied“ → „United“, „Dzatt“ → „Start“). Schwelle bleibt `CAPITALIZED` (0,98) bzw. AGREE mit den Buchstabenregeln wie bisher. Ein End-s wird weiter nie gestrichen (Genitiv-Schutz).
- **Umlaut auch für bekannte Wörter.** Ist das mit Shift Getippte ein bekanntes Wort, prüft die Umlaut-Regel von 0.8.4 trotzdem, ob die Umlautform im Satz deutlich wahrscheinlicher ist (gleicher Abstand e⁶, nur zu Wörtern, die das Lexikon großschreibt): „Kurze“ → „Kürze“, „Geraten“ → „Geräten“. Ohne Umlaut gemeinte Wörter mit Umlaut-Zwilling („Mutter“, „Zahlen“) prüft `shift-umlaut-meant`: 1 von 851 ersetzt, wie vorher.
- **Unverändert:** Schwelle 0,98, keine zweite Frage für Shift-Wörter (Konstante `SHIFT_SECOND_QUESTION = false`), alles klein Getippte und automatisch Großgeschriebene, Wörter ohne Tipp-Positionen, gelernte und abgelehnte Wörter (`SatzIME.applyCorrection`), Rückgängig. Keine neuen Daten, keine Änderung an Tastatur oder Leiste.

## Daten und Vorgehen

- **Neue dev-Prüfung `--split capitals`** (`touch_space.py capitals()`): die ungeraden dev-Sätze (UD German-GSD train, UD English-EWT train, TSI-Schreiber 01–08; die Shift-Prüfung liest die geraden). Jedes groß geschriebene Wort wird an zwei Stellen geprüft: `shift-*` mitten im Satz mit Shift, `start-*` als erstes Wort mit automatischer Großschreibung. Je Stelle sechs Arten wie in gbv2: `clean` (richtig getippt), `strong` (Buchstabe 1, 2 und 4 auf einer anderen Taste), `swap` (Dreher), `swapslip` (Dreher und ein Ausrutscher), `umlaut` (Umlaut als a/o/u), `umlaut-meant` (gültiges Wort mit Umlaut-Zwilling). Tipps aus den echten Abweichungen der Schreiber, gezogen bis jeder Tipp dort landet, wo er soll („normal“). Höchstens 2.500 Wörter je Art, Stelle und Sprache. Panel `920ddcab…`. Der Messaufbau gibt `autoCapital` jetzt je Zeile mit (fünfte Spalte; die bisherigen Prüfungen schreiben sie nicht und sind unverändert).
- **Shift-Prüfung `--split shift`** (wie in `leertaste-shift.md`, natürliche Vertipper, Panel `c1de9feb…`), Hauptpanel `dev`, `chat`, `chat-context`.
- Gepaart gegen `380afc8` mit Tipp-Positionen und neuronalem Kontext auf beiden Seiten (`--taps-baseline --neural --neural-baseline`).
- **Kein Held-out verbraucht.** gbv2 ist nur ein Vergleichsset (Satz gegen Gboard) und wurde für diese Arbeit nur für den Befund oben gelesen, nicht zum Abstimmen. Die Varianten wurden allein auf dev gewählt; die Stufen haben keine abgestimmten Zahlen, nur an/aus.
- Die Ersetzungen richtig getippter Wörter wurden erst nach der Wahl angesehen.

## Ursache im Einzelnen (0.8.4, `shift-*`, dev)

| Art (Deutsch / Englisch, je 2.500) | repariert | Kandidat richtig, aber klein im Lexikon | Kandidat richtig, groß im Lexikon, unter 0,98 | anderer Kandidat | Getipptes bekanntes Wort oder feste Regel | sonst |
|---|---:|---:|---:|---:|---:|---:|
| Buchstabe 1, 2, 4 | 619 / 510 | 715 / 1.124 | 502 / 467 | 660 / 398 | 3 / 1 | 1 / 0 |
| Dreher | 806 / 531 | 624 / 949 | 280 / 264 | 663 / 443 | 121 / 247 | 6 / 66 |
| Dreher + Ausrutscher | 684 / 410 | 597 / 930 | 380 / 351 | 753 / 631 | 83 / 176 | 3 / 2 |
| Umlaut fehlt (nur Deutsch) | 759 | 480 | 102 | 656 | 500 | 3 |

„Klein im Lexikon“ zählt alle Sicherheiten; davon waren mindestens 0,98 sicher und wären sonst eingesetzt worden: 149 / 496, 189 / 446, 171 / 424, 44. „Sonst“ sind vor allem zweibuchstabige Wörter und falsche Ersetzungen (höchstens 3 je Art). Zum Vergleich am Satzanfang (gleiche Prüfung, automatisch groß): Buchstabe 1, 2, 4 repariert 1.499 von 1.911 (Deutsch), 1.260 von 1.474 (Englisch).

## Alle Varianten auf dev, gepaart gegen 380afc8

Gemessen mit vorübergehenden Schaltern im Arbeitsbaum (Ergebnisse unter `varianten/`, dort `worktree_dirty`). (a) = Ziel darf klein im Lexikon stehen, (b) = Schwelle, (c) = zweite Frage, (d) = Umlaut auch für bekannte Wörter. „capitals“ fasst `strong`, `swap`, `swapslip`, `umlaut` zusammen (Deutsch 10.000, Englisch 7.500); „richtig getippt“ in capitals sind `shift-clean` (5.000) und `shift-umlaut-meant` (851).

| Variante | capitals repariert de / en | falsches Wort | richtig getippt ersetzt (Namen) | Shift-Prüfung repariert von 27.559 | richtig getippt ersetzt von 15.771 (Namen von 7.440) | falsches Wort |
|---|---:|---:|---:|---:|---:|---:|
| 0.8.4 | 2.868 / 1.451 | 10 | 1 (0) | 5.859 | 5 (2) | 21 |
| (b) 0,97 | 3.203 / 1.721 | 14 | 1 (0) | 7.059 | 8 (4) | 29 |
| (b) 0,935 | 3.619 / 2.051 | 30 | 3 (1) | 8.578 | 16 (10) | 57 |
| (c) | 3.966 / 2.418 | 123 | 2 (0) | 9.825 | 16 (9) | 212 |
| (a) | 3.504 / 2.932 | 31 | 1 (0) | 8.639 | 10 (6) | 78 |
| (d) | 3.046 / 1.451 | 11 | 1 (0) | 5.859 | 5 (2) | 21 |
| **(a) + (d) = „vorsichtig“** | **3.682 / 2.932** | **32** | **1 (0)** | **8.639** | **10 (6)** | **78** |
| (a) + (b) 0,97 | 4.159 / 3.439 | 46 | 1 (0) | 10.703 | 19 (11) | 108 |
| **(a) + (c) nur großgeschriebene Kandidaten + (d) = „mutig“** | **4.780 / 3.899** | **145** | **2 (0)** | **12.605** | **21 (13)** | **269** |
| (a) + (c) | 5.966 / 5.129 | 423 | 7 (4) | 16.460 | 48 (36) | 785 |
| (a) + (b) 0,97 + (c) | 5.988 / 5.144 | 426 | 7 (4) | 16.478 | 50 (37) | 786 |
| (a) + (b) 0,935 + (c) | 6.147 / 5.188 | 430 | 12 (6) | 16.606 | 60 (44) | 797 |

(b) allein lohnt sich nicht: 0,935 kostet so viele richtige Wörter wie (a), bringt aber weniger. (c) ohne Einschränkung ersetzt dreimal so viele richtige Wörter wie „mutig“, vor allem Namen. (d) kostet auf dev nichts.

## Die zwei Stufen im Einzelnen

**Shift-Prüfung (natürliche Vertipper)**, 0.8.4 → vorsichtig → mutig:

| Teil | Vertipper | repariert | richtig getippt | ersetzt | davon Namen | falsches Wort |
|---|---:|---|---:|---|---|---|
| Deutsch normal | 6.951 | 1.732 → 2.304 → 3.235 | 8.049 | 3 → 8 → 15 | 0 → 4 → 9 | 5 → 19 → 57 |
| Deutsch fuzzy | 12.806 | 2.857 → 3.650 → 5.719 | 2.194 | 0 → 0 → 4 | 0 → 0 → 2 | 10 → 35 → 154 |
| Englisch normal | 2.557 | 431 → 1.013 → 1.332 | 4.108 | 1 → 1 → 1 | 1 → 1 → 1 | 2 → 7 → 10 |
| Englisch fuzzy | 5.245 | 839 → 1.672 → 2.319 | 1.420 | 1 → 1 → 1 | 1 → 1 → 1 | 4 → 17 → 48 |

**capitals (eingebaute Fehler, je 2.500)**, 0.8.4 → vorsichtig → mutig:

| Art | Deutsch | Englisch |
|---|---|---|
| Buchstabe 1, 2, 4 | 619 → 790 → 1.268 | 510 → 1.025 → 1.468 |
| Dreher | 806 → 1.037 → 1.261 | 531 → 1.062 → 1.268 |
| Dreher + Ausrutscher | 684 → 865 → 1.211 | 410 → 845 → 1.163 |
| Umlaut fehlt | 759 → 990 → 1.040 | – |
| richtig getippt ersetzt | 0 → 0 → 1 von 2.500 | 0 → 0 → 0 von 2.500 |
| gültiges Wort mit Umlaut-Zwilling ersetzt | 1 → 1 → 1 von 784 | 0 → 0 → 0 von 67 |

**Ersetzte richtig getippte Wörter der Shift-Prüfung** (nach der Wahl angesehen, nicht zum Abstimmen): In 0.8.4 sind es 5, davon vier Schreibfehler im Korpus, die richtig werden („Itallien“, „Wehwechen“, „Louisianna“ zweimal), echt falsch „Geizes“ → „Geistes“. „Vorsichtig“ fügt fünf echt falsche hinzu: die Namen „Xamax“ → „Xanax“, „Allier“ → „Aller“, „Kämpgen“ → „Kämpfen“, „Commerciales“ → „Commercials“ und „Markung“ → „Marking“. „Mutig“ fügt elf weitere hinzu, überwiegend Namen („Fujishima“ → „Fukushima“, „Fujioka“ → „Fukuoka“, „Mölker“ → „Möller“ zweimal, „Cimway“ → „Conway“, „Hamry“ → „Handy“, „Urspring“ → „Ursprung“) und seltene Wörter („Hauptkamm“ → „Hauptmann“, „Mahd“ → „Maus“, „Tekke“ → „Stelle“, „Geizes“ fuzzy).

**Unverändert (R, „vorsichtig“):** Hauptpanel dev (klein getippt) 39.363 repariert, 40 von 58.365 ersetzt, 1.316 falsche Wörter, beides gleich; `chat` 41, `chat-context` 49 gleich; alle `start-*` gleich. Leertaste p95 Desktop für Shift-Wörter 1,66 → 1,65 ms (gepaart, Rauschen), Hauptpanel 1,39 → 1,34 ms. „Mutig“ 1,60 ms.

## Abwägung und Empfehlung

„Vorsichtig“ schließt gut die Hälfte des Abstands bei englischen Shift-Wörtern und einen Teil bei deutschen. Richtig getippte Shift-Wörter ersetzt es vergleichbar selten wie die Leertaste heute klein Getipptes (0,63 gegen 0,69 je 1.000; 10 Fälle, Unterschied nicht belegt), Namen ähnlich selten (6 von 7.440 gegen 11 von 4.780 bei klein Getipptem in 0.8.3). Das Risiko sind Namen außerhalb des Lexikons, die einem gewöhnlichen Wort sehr nahe sind („Allier“ → „Aller“). Rückgängig sperrt eine Ersetzung wie bisher 7 Tage, beim zweiten Mal dauerhaft.

„Mutig“ repariert fast die Hälfte aller natürlichen Shift-Vertipper, ersetzt aber doppelt so viele richtige Wörter wie „vorsichtig“ und trifft dabei vor allem Namen. Weil Namen fast immer mit Shift getippt werden und ein zerstörter Name im Alltag besonders stört, **Empfehlung: „vorsichtig“**. Die zweite Stufe lässt sich später mit einer Konstante einschalten, wenn „vorsichtig“ im Alltag nicht auffällt.

Was diese Arbeit nicht löst: Deutsche Shift-Wörter, bei denen der Decoder ein anderes Wort vorn sieht (rund ein Viertel der Fälle, viele lange Komposita und Namen außerhalb des Lexikons). Dafür bräuchte es Zerlegung von Komposita oder ein größeres Lexikon, eigener Punkt.

## Ungeprüft

- Emulator (E) und Telefon (G). gbv2 wurde nicht erneut gemessen; ein Emulator-Neuvergleich nach dem Merge ist der richtige Nachweis.
- Wörter mit mehreren Großbuchstaben und Feststelltaste bleiben gesperrt (T).
- Persönliche Tastenmitten waren in den Läufen aus.

## Wiederholen

```
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split capitals --baseline 380afc8 --taps-baseline --neural --neural-baseline out.json
KEYBOARD_CACHE=<cache> python app/everyday/touch_space.py --split shift --baseline 380afc8 --taps-baseline --neural --neural-baseline out.json
```

„Mutig“: `SHIFT_SECOND_QUESTION = true` in `SpaceCorrection.java`. Ergebnisse (nur Summen): `app/everyday/results/touch-space/grossschreibung/` (`*-main` = Baseline gegen sich selbst, `*-final` = vorsichtig, `*-bold` = mutig, `varianten/`).
