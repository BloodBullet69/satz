# Großgeschriebene Wörter: Rest der Lücke zu Gboard

Stand 09.12.2026 · Messbericht zum Kandidaten `2f1e584` (Basis main `dde96b2`) · Stufe **R** (Desktop-Replay der Leertasten-Entscheidung) für alle Zahlen, **K** für den Code · Emulator und Telefon: ungeprüft (**U**)

## Kurzfassung

1. **Ausgangslage (R):** Auf gbv2 löst main 489 von 600 Vertippern, mit PR #278 (CompoundGate) 490, Gboard 17 löst 496. Unter den großgeschriebenen Fällen löst nur Gboard 30: die Entscheidung lehnt das richtige Wort knapp ab 11 (Sicherheit 0,80 bis 0,94), das Zielwort fehlt im Lexikon 11 (davon 6 Komposita mit Umlaut), getippte Form ist selbst ein Wort 5, falscher Kandidat 3.
2. **Die Shift-Schwelle ist ausgereizt.** In der dev-Kreuzprüfung von `ShiftGateContext` (`results/korrektur-sprung/dev-shift-fit.json`) bringt jede weitere Stufe unter 0,94 nur noch etwa 10 Reparaturen je Fehlgriff, die Grenze ist 20. Die 11 knapp abgelehnten Fälle lassen sich so nicht holen.
3. **Zwei kleine Regeln für Shift-Wörter mitten im Satz** (nur `SpaceCorrection.umlaut()` und `compoundUmlaut()`):
   - **A, Umlaut-Komposita mit klein geführtem Kopf:** Bisher verzichtete `compoundUmlaut` immer, wenn sich das Getippte in zwei Lexikonwörter zerlegen lässt. Das Lexikon führt aber umlautlose Formen wie „flache“, „arzte“, „molekule“ klein. Neu gilt der Verzicht nur noch, wenn der Kopf als Nomen im Lexikon steht (Katzenbaum), einen englischen Anteil hat oder auf -en, -er oder -ern endet (Punktefahren, Haseldorfer, Freiburgern). Nach einem Fugen-s bleibt es beim alten Verzicht (jeder Lexikon-Kopf sperrt), dort ändert sich nichts. Beispiele: Wasserflache → Wasserfläche, Zahnarzte → Zahnärzte, Nebenflache → Nebenfläche.
   - **B, Kurze → Kürze:** Ist ein Shift-Wort ein Lexikonwort, das das Lexikon nur klein und ohne englischen Anteil führt (Adjektiv, Verb), kostet die getippte Form in der Umlautregel 2,5 log-Einheiten mehr (`LOWER_SHIFT`). Die Umlautregel mit ihrem Abstand e⁶ entscheidet weiter. Beispiele: Burgern → Bürgern, Hohle → Höhle.
4. **Held-out `test23u` (Common Voice DE, einmal, Regel vorab festgelegt): bestanden.** +47 Reparaturen, 0 neuer Schaden auf 61.273 Shift-Zeilen, keine Satzanfang-Zeile geändert.
5. **gbv2 (nur Vergleich, beide Seiten gemessen: `gbv2-main.json` für dde96b2, `gbv2.json` für den Kandidaten):** 489 → **492** (Nebenfläche, Bürgern, Höhle), Kontrollwörter 0 von 448 geändert, falsche Wörter 12 → 12. Nach dem Merge von #278 nachgemessen (main 5c4e41a gegen db6e89e, `gbv2-main-mit-278.json`, `gbv2-mit-278.json`): 490 → **493**, Kontrollen weiter 0, falsche Wörter 12 → 12; dev unverändert +74 / Schaden 1 (`dev-mit-278.json`). Gboard 496 ist damit **nicht erreicht**.

## Wie die Regeln entstanden

Die Fehlerklassen stammen aus der Ursachenanalyse auf gbv2 (wie in `korrektur-luecke-gbv2.md`). Regeln und die Stufe 2,5 wurden nur auf dev festgelegt (UD German-GSD und English-EWT train, TSI-Schreiber 01–08). gbv2 hat die Auswahl der Fehlerklassen beeinflusst, nicht die Werte; die gbv2-Zahl ist deshalb eher optimistisch.

Verworfen auf dev:

| Variante | dev | Grund |
|---|---|---|
| B ohne Englisch-Filter, 2 / 4 / 6 log-Einheiten | +59 / +99 / +132 bei Schaden 5 / 19 / 37 | Namen wie Forster, Walder, Hauser, Muller (im Lexikon klein und mit englischem Anteil) |
| B mit Filter, 3 log-Einheiten | +50, Schaden 4 (Asten) | 1 zu 12 |
| A ohne Ausnahmen | +75, Schaden 9 | Haseldorfer, Klausenburger, Waldenburger, Weinhauser, Punktefahren |
| A, linker Teil klein geführt mit Nomen-Umlautform (Militaraktion) | kein Unterschied auf dev | nicht belegt, weggelassen |

Gewählte Stufe für B nach der Regel „größte 0,5er-Stufe mit Schaden höchstens 1/40 der Reparaturen“ auf dem großen dev-Panel: 2,5 (+35, 0 Schaden; 3,0 hätte +50 bei 4).

## Messungen

Werkzeug `app/everyday/grossschreibung_rest.py`. Gepaart, Tipp-Orte und neuronaler Kontext auf beiden Seiten. Panels: `planted` = `touch_space.capitals()` ohne Obergrenze je Art, Arten clean, umlaut (fehlender Umlaut) und umlaut-meant (richtiges Wort mit Umlaut-Zwilling, etwa Mutter) an beiden Stellen, die Satzanfang-Zeilen sind Kontrolle; `natural` = `touch_space.shifted()`, großgeschriebene Wörter mit echtem Tipp-Rauschen. H zählt nur neuen Schaden (nicht verrechnet), jedes neu ersetzte richtig getippte Wort doppelt.

| | Shift-Zeilen | R | H | erlaubt (R/20) | Satzanfang geändert |
|---|---:|---:|---:|---:|---:|
| dev (`results/grossschreibung-rest/dev.json`) | 84.564 | 74 | 1 | 3,7 | 0 |
| test23u (`results/grossschreibung-rest/test23u.json`) | 61.273 | 47 | 0 | 2,35 | 0 |

Der eine dev-Schaden: „Bezugnahe“ (Vertipper für Bezugnahme) wird zu „Bezugnähe“. Im natürlichen Panel ändert sich auf test23u keine Zeile; alle Gewinne kommen aus fehlenden Umlauten.

**Wörterbuch-Gegenprobe (unabhängig, Sonnet-Worker; Zahlen nur hier, Wortliste GPL und nicht im Repository):** Regel A auf igerman98 (Hunspell de_DE, auf 58.703 großgeschriebene Vollformen erweitert, nur gezählt): richtig geschriebene Wörter ohne Umlaut, die neu verändert würden, 3 von 23.129 (Nachschlage, Schwiegersohne, ein Listenartefakt; vorher 10, davon 7 „-burgern“, deshalb die Ausnahme -ern); fehlende Umlaute neu repariert 61 von 5.450, 0 falsch.

## Zuversicht

| Entscheidung | Zuversicht | Begründung |
|---|---|---|
| A+B halten im Alltag 1 Fehlgriff je 20 Reparaturen | 90 % | dev 74:1, Held-out 47:0, Wörterbuch 61:3. Restrisiko: Namen und Demonyme außerhalb der Daten (etwa -dorfer-Formen). |
| Alles außer Shift-Wörtern mitten im Satz bleibt gleich | 97 % | beide Stellen verzweigen nur bei `shifted`; Satzanfänge auf dev und Held-out ohne Änderung. |
| Gleichstand mit Gboard auf gbv2 | erledigt: nein | 493 (mit #278) gegen 496. Der Rest liegt bei knapp abgelehnten Wörtern, die nur ein besseres Entscheidungsmodell trennt. |

## Grenzen

- Simulierte Tipps; der Gewinn hängt fast ganz an fehlenden Umlauten, die bei Satz' Layout mit Umlauten per Langdruck vorkommen. Wie oft sie im Alltag sind, ist nicht gemessen.
- Common Voice hat keine Namens-Tags; jedes richtig getippte Wort zählte deshalb doppelt.
- Rechenzeit: zusätzlich nur Lexikon-Nachschlagen in bereits laufenden Schleifen; nicht eigens gemessen.

## Nachrechnen

```
export KEYBOARD_CACHE=<Cache mit UD r2.17, TSI, ONNX Runtime, t23/cv-de-sentence-collector.txt>
python app/everyday/grossschreibung_rest.py dev out.json --baseline dde96b2 --candidate 2f1e584
python app/everyday/grossschreibung_rest.py test23u out.json --baseline dde96b2 --candidate 2f1e584   # verbraucht
python app/everyday/gbv2_space.py --ref 2f1e584 out.json
```
