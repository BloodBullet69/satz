# Mehrwort-Wendungen in der Vorschlagsleiste (Roadmap M1)

Stand 03.12.2026. Ziel: Wendungen wie „Vielen Dank“ oder „Liebe Grüße“ vorschlagen, mit Schalter zum An- und Ausschalten. Risiko: mehr Fehlgriffe in der Leiste.

## Was gebaut ist

- **Nur ein Angebot, nie ein Eingriff.** Die Wendung steht auf Platz 3 der Leiste (dem Platz, den die gelernte Wendung aus `Vault.prefixedPhrase` schon hat; die behält ihn, wo es sie gibt). Eingefügt wird sie nur beim Antippen. Leertaste, Autokorrektur und Decoder sind unverändert.
- **Wann:** `Predictor.phrase` nimmt das erste Wort der Leiste und hängt das nächste Wort an, wenn die ganze Wendung wahrscheinlich ist: Anteil des ersten Worts unter allen Wörtern mit den getippten Buchstaben (Werte der Leiste) mal Anteil des nächsten Worts ≥ `PHRASE_MIN` = 0,45. Der Anteil des nächsten Worts mischt die N-Gramme aus `lex.pack` mit einem zusätzlichen Lauf von `context.onnx` auf Verlauf plus Wort (wie `context()`: N-Gramme plus 1,2 × Modell, durch 2,2; pro Text zwischengespeichert; er läuft, wenn das erste Wort der Leiste wechselt und allein schon sicher genug für eine Wendung ist, sonst nicht). Eigene Wortpaare aus `WordMemory` kommen wie in Stufe 2 hinzu, aber mit `PHRASE_MU` = 3 statt 30: eine Folge, die man 10–20 Mal benutzt hat und nach der fast nie etwas anderes kommt, genügt. Höchstens zwei Wörter, nur Buchstabenwörter, nie ein bekannter eigener Vertipper.
- **Platz:** wie bei der Vault-Wendung `Math.min(2, Länge)`; mit nur einem Leistenwort steht sie auf Platz 2, ein gemerkter Eintrag (`offers`) kann sie hinter Platz 3 schieben, dann ist sie nicht sichtbar.
- **Schalter** „Wendungen vorschlagen“ (Pref `phrases`, **standardmäßig aus**, Entscheidung des Maintainers vom 03.12.2026 nach dieser Messung) unter Vorschläge und Lernen › Beim Tippen. Er schaltet nur die Wendungen aus `Predictor.phrase`. Die bisherige gelernte Wendung aus dem Vault bleibt unabhängig davon wie bisher, damit „aus“ niemandem etwas Gewohntes nimmt.
- **Gewählte Wendung:** Jedes Wort wird im Zählgedächtnis wie ein gewähltes bzw. vorhergesagtes Wort gezählt (erstes Wort „gewählt“, wenn schon Buchstaben getippt waren, sonst „vorhergesagt“; weitere „vorhergesagt“), jeweils nach dem Wort davor. Bisher wurde eine gewählte gelernte Wendung gar nicht gezählt. Keine neue Datenart: Paare und Herkunft zählt `memory.v1` schon.
- Nicht in geschützten Feldern, Adressfeldern, beim Bearbeiten eines Worts mitten im Text oder bei einer Auswahl.

## Messung (R)

`app/everyday/personal_bench.py --java` (One Million Posts, dev9p, Tippen ohne Fehler auf den Tastenmitten). Neu im Werkzeug: Varianten `general+ph` und `personal+ph`, gepaart gegen dieselbe Leiste ohne Wendungen im selben Lauf. Der Schreiber nimmt eine Wendung, sobald sie genau das Wort und die folgenden Wörter desselben Satzes ist (nur Leerzeichen dazwischen), spätestens bei dem Buchstaben, bei dem er das einzelne Wort genommen hätte; die so geschriebenen Wörter zählen als voll gespart. Kosten: Wörter, die die Wendung von Platz 3 verdrängt (`displaced`), und Leisten, in denen das erste Wort stimmte, die Fortsetzung aber nicht (`first-right-rest-wrong`, die Gelegenheit für ein versehentliches Antippen). Baseline: dieselbe Leiste ohne Wendung = main a33cd5d (0.8.3).

**Abstimmen auf `tune` (23 Schreiber, alle Läufe, `results/phrases/`):**

| Lauf | Kriterium | gespart Δ (persönlich) | sichtbar je 100 Leisten | genommen | verdrängt | 1. Wort richtig, Rest falsch je 1000 Wörter |
|---|---|---|---|---|---|---|
| Runde 1, N-Gramm, nur Anteil des nächsten Worts | 0,25 / 0,35 / 0,5 | −0,26 / −0,10 / −0,03 | 9,7 / 4,4 / 1,7 | 199 / 110 / 57 | 405 / 183 / 75 | 80 / 33 / 11 |
| Runde 1, μ = 10, 0,35 | | −0,09 | 3,9 | 93 | 166 | 28 |
| Runde 1, drei Wörter, 0,35 | | −0,10 | 4,4 | 107 | 183 | 33 |
| Runde 2, N-Gramm, ganze Wendung | 0,2 / 0,3 / 0,45 | −0,11 / −0,02 / ±0,00 | 8,3 / 2,8 / 0,9 | 106 / 48 / 23 | 160 / 51 / 16 | 135 / 46 / 15 |
| Runde 2, N-Gramm + Modell, ganze Wendung | 0,2 / 0,3 / **0,45** | −0,05 / ±0,00 / **±0,00** | 5,9 / 1,9 / **0,5** | 102 / 45 / **15** | 116 / 30 / **11** | 106 / 34 / **8** |

Runde 1 bewertete nur, wie sicher das nächste Wort ist, und bot Wendungen auch dann an, wenn das erste Wort nach einem Buchstaben noch geraten war; das verdrängte mehr, als es brachte. Gewählt: Runde 2 mit Modell, 0,45 (kein Verlust, am wenigsten Gelegenheiten für ein falsches Antippen).

**Gegenprobe auf `check` (`--part check --writers 33`, 33 Schreiber, 27.029 Wörter, einmal):** gesparte Buchstaben 37,88 % mit und ohne Wendungen (allgemein ohne Gelerntes 34,28 → 34,27 %); Wendung in 0,52 von 100 Leisten, 16-mal genommen, 13 Wörter verdrängt (20 Buchstaben), erstes Wort richtig und Rest falsch 9,9 je 1000 Wörter; 9 Schreiber leicht besser, 8 leicht schlechter, die übrigen gleich. Zum Vergleich nur N-Gramm bei 0,45: −0,01 Punkte, 27 verdrängt, 17,7 je 1000. Rechenzeit Leiste je Buchstabe (Desktop, mit persönlichem Gedächtnis, 147.185 Leisten, Läufe nacheinander auf derselben Maschine): ohne Wendungen (`--phrase-words 1`, `check-off.json`) p50 1,74 / p95 3,76 ms, nur N-Gramm 1,87 / 4,08 ms, Fassung mit Modell 2,17 / 4,86 ms. Nach dem Review (#158) bricht `phrase()` ab, bevor das Modell läuft, wenn das erste Wort allein schon zu unsicher ist (vorher waren rund 38 % der Läufe aussichtslos); Ergebnisse bitgleich (`checkN-fix.json`), Rechenzeit 1,92 / 4,32 ms, also +0,2 ms im Median und +0,6 ms im p95 gegenüber ohne Wendungen. Auf dem Telefon ist ein Modelllauf teurer (U).

**Trefferquote:** Den 16 genommenen Wendungen stehen rund 267 Wörter gegenüber, bei denen das erste Wort der Wendung stimmte, die Fortsetzung aber nicht (9,88 je 1000 Wörter): etwa 17 sichtbare, unpassende Wendungen je passender. Ein Netto-Schaden ist das nicht (nichts wird eingefügt, gespart bleibt gleich), aber es ist die Zahl, an der sich „standardmäßig an“ entscheidet.

**Einordnung:** Auf diesen Forenkommentaren bringen Wendungen messbar nichts und kosten messbar fast nichts. Der Grund liegt in der Messgröße: Ein Wort, das nach dem ersten ohnehin vor dem ersten Buchstaben vorgeschlagen würde, spart mit der Wendung nur einen Tipp mehr. Gruß- und Dankesformeln, eigene Wendungen und Chat kommen im Korpus kaum vor; dort liegt der erwartete Nutzen (T). Kein zurückgehaltenes Testset verbraucht: `check` ist die übliche Gegenprobe auf dev9p, test9p-c bleibt für Stufe 4 reserviert.

## Grenzen und Ungeprüftes

- Emulator und Telefon ungeprüft (U). Der Schalter ist gerendert (R) und in `SettingsChecks` eingetragen (E offen).
- Groß- und Kleinschreibung der Fortsetzung folgt dem Merker des Lexikons; Wörter, die es auch im Englischen gibt, bleiben klein („jeden fall“).
- Die ersten Wörter einer gewählten Wendung werden sofort gezählt, nur das letzte wartet wie ein einzelnes Wort auf das nächste Ereignis; eine sofort zurückgenommene Wendung bleibt für die ersten Wörter gezählt.
- Englisch nicht gemessen (Korpus deutsch).
- Bei Feststelltaste wird nur das erste Wort groß („VIELEN Dank“), wie bei der Vault-Wendung.
- Die Schattenzähler (`activityCounts`) sehen die Wendung in der persönlichen Leiste, die allgemeine nicht; der Vergleich mit und ohne Gelerntes ist dadurch leicht verzerrt (wie schon bei der Vault-Wendung).
