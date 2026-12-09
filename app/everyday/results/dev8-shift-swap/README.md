Entwicklungspanel vor dem ersten Lauf eingefroren: 9000 Fälle, SHA-256 16810ce02ac06610c4cc72372e3fe4b9e29ba0337c61e40c9f565f59c5f25430. Nur dev8, je 1500 natürliche großgeschriebene Wörter nach dem ersten Token aus Deutsch, Englisch und gemischtem Chat, jeweils sauber und mit einem benachbarten Dreher. QWERTZ, Tastenmitten, mit neuronalen Kontextanteilen. Getestete Idee: die vorhandene zweite Prüfung bei Shift für großgeschriebene Lexikonkandidaten ab fünf Buchstaben zulassen, wenn die Decoderhypothese ein Dreher mit Editierabstand eins ist. Verglichen wird mit 35046cd9. Bereits ein zusätzlicher fehlerhafter Eingriff schließt die Variante aus.

## Ergebnisse (R)

| Panel | Baseline | Kandidat |
|---|---:|---:|
| dev8, korrekt reparierte Dreher von 4500 | 2269 | 2641 |
| dev8, gültige Kontrollwörter geändert von 4500 | 1 | 1 |
| dev8, falscher Ersatz für einen Dreher | 4 | 4 |
| gbv2, korrekt repariert von 600 | 438 | 441 |
| gbv2, falscher Ersatz für einen Vertipper | 12 | 12 |
| gbv2, falsche Änderung an einem Kontrollwort von 448 | 0 | 0 |

Auf gbv2: DE 229 → 231, EN 209 → 210, mit Großbuchstabe 116 → 119. Ziele 326, 220 und 205. Vergleichswerte aus PR #258 (zwei Baseline-Läufe). gbv1 separat mit dem Satz-vor-Space-Feld und der Geometrie aus satz084-gbv1 in #161: Null zusätzliche Fehlersetzungen auf 400 korrekten Wörtern, 76 Namen, 58 englischen Wörtern in deutschen Sätzen und 40 Chatwörtern. Die gbv-Sets wurden erst nach Festlegung der Variante verglichen.

dev8 p95 1,073 → 1,086 ms, Spitzen-RSS des Java-Kindprozesses 737764 → 701028 KiB. gbv2 p95 1,381 → 1,245 ms und Spitzen-RSS 331892 → 338888 KiB. Einzelne Prozessmessungen, Speicher inkl. JVM und ONNX. Keine APK-Messung, keine Änderung an Assets oder Abhängigkeiten. Desktop nutzt die bestehende Leertastenentscheidung mit vorbereiteten Kontextanteilen; Emulator und Telefon offen.

Eine Obergrenze für einen Decoder, der nur das Getippte oder einen Lexikoneintrag zurückgeben kann, ergibt sich durch Zählen der Fälle mit Ziel = getippt oder kleingeschriebenem Ziel in lex.pack. Gesamt 571/600, DE 326/350, EN 245/250, Großschreibung 203/227. Selbst perfekte Kandidatenwahl innerhalb dieses Wortschatzes reicht bei Großschreibung für das Ziel 205 nicht aus. Keine Einzelwörter aus dem Vergleich übernehmen. Eine mögliche Folgestudie wäre eine auf Entwicklungsdaten geprüfte produktive Wortbildung vor der Leertastenentscheidung; ein Austausch des Kernmodells benötigt eine eigene Freigabe.

Wiederholung: dev8-Quellen mit den Hashes aus context_bench.py, KEYBOARD_CACHE für touch_space.py, Python 3.10+ und JDK. Erst dev8_shift_swap.py --freeze, dann je Stand mit --ref COMMIT --sha256 HASH --out DATEI. Die JSON-Dateien enthalten ausschließlich Summen und Messwerte.

**Verworfener Folgeversuch (R).** Auf demselben eingefrorenen dev8-Panel wurde die Bedingung für die Großschreibung des Lexikonkandidaten bei einem Dreher aufgehoben (Patch und Summen daneben). Dadurch stiegen die korrekten Reparaturen von 2641 auf 3095 (Baseline 2269). Falsche Reparaturen stiegen von vier auf fünf, darunter Englisch von einer auf zwei; gültige Kontrollwörter auf allen drei Ständen einmal verändert. p95 im Einzellauf 1,332 ms gegenüber 1,073 ms auf der Baseline. Die Variante scheitert bereits am Sicherheitskriterium. Kein gbv2-Lauf für diesen Versuch.
