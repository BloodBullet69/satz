# Deutsche Komposita und seltene Wörter beim Wischen

Stand 09.12.2026, Studie „Deutsche Komposita beim Wischen erkennen“. Baut auf `docs/research/swipe-tippen.md` (PR #267, gemergt) auf; gemessen auf Stand b12572b. Nachweisstufen nach AGENTS.md. Die Entwicklung ist **R** auf Entwicklungsdaten; das vorab festgelegte Held-out ist bestanden (unten), der Einbau ins Produkt steht im letzten Abschnitt. Emulator und Telefon stehen noch aus.

## Frage

Im Emulator lag Satz beim deutschen Wischen knapp hinter Gboard (Probesätze aus dev: 248 gegen 252 von 305). Der Rückstand lag fast ganz bei langen Wörtern, und dort zur Hälfte bei Wörtern, die der Wortliste des Wischens fehlen. Der erste Versuch, zusammengesetzte Nomen beim Lesen frei zu bilden (`SwipeDecoder.Joined`, Runde 6 und 7 in swipe-tippen.md), wurde verworfen: auch nur in der Leiste standen bei 9 richtigen Komposita 590 falsche (swipe-1 dev), auf swipe-5 dev 16 gegen 1.296.

## Warum die freie Zusammensetzung scheiterte

Frei gebildete Wörter sind fast immer Nichtwörter („Teammathe“, „Jacksaft“). Jede Spur über zwei Wortteile passt zu Hunderten Kombinationen aus zwei Lexikonwörtern, und nur sehr wenige davon gibt es. Kontext, Häufigkeit und Fugenregeln können das nicht trennen, weil das Lexikon über die Verbindung nichts weiß.

## Was den deutschen Fehlschlägen wirklich fehlt (swipe-5 dev, `aug30mix`, Satz-Replay)

Von 2.564 deutschen Wischern liest Satz 2.115 richtig. Bei 115 der falschen steht das Wort nicht im Lexikon. Davon:

| | Anzahl |
|---|---|
| in wordfreq 3.1.1 `large_de` | 90 |
| davon aus zwei Lexikonwörtern zerlegbar (Teile ≥ 4, Fuge ∅/s/n/en/e/es/er) | 51 |
| nicht in wordfreq | 25 (Namen, Ortsnamen, sehr seltene Fachwörter) |

`lex.pack` enthält wordfreq nur bis etwa Zipf 2,5 vollständig, darunter 46 % (2,0–2,5), 16 % (1,5–2,0) und 7 % (1,0–1,5). Die übrigen rund 450.000 deutschen wordfreq-Wörter stammen aus derselben Quelle unter derselben Lizenz (CC BY-SA 4.0) wie das Lexikon. Alltägliche Komposita (Zahnarzttermin, Hausschlüssel, Steuererklärung) stehen schon im Lexikon; es fehlen vor allem seltenere.

**Folgerung:** Statt Wörter zu bilden, nimmt Satz belegte Wörter dazu. Ein Wort, das in einer großen Häufigkeitsliste vorkommt, ist ein echtes Wort; Nichtwörter wie „Teammathe“ entstehen nicht.

## Ansatz „Zusatzwörter fürs Wischen“

- Liste: `app/swipe/tools/extra_words.py` aus wordfreq `large_de` minus Lexikon, nur Buchstaben, ohne Schweizer ss- und umlautlose Schreibungen, wenn die Form mit ß oder Umlaut häufiger ist (448.669 Wörter; vor jeder Messung aus allgemeinen Gründen festgelegt).
- Nur fürs Wischen (nicht Tippen, nicht Leiste beim Tippen), im selben Suchbaum wie die Lexikonwörter. Gewicht: ln der wordfreq-Häufigkeit + ln β statt des Kontextanteils; Sprache wie ein rein deutsches Wort.
- Aus, solange der Satz englisch ist (englischer Anteil der letzten Wörter > 0,5); am Satzanfang an.
- Gewählt auf Hälfte A von swipe-5 dev (Sitzungen mit crc32 % 2 = 0) in 20 Varianten: Zipf-Untergrenze 1,0/1,5/2,0, β 0,001–1, Mindestlänge 4/6/8, nur zerlegbare Wörter. Regel: größter Nettogewinn Deutsch auf A bei Verlust ≤ 1/10 des Gewinns. Zipf 1,0 gewann auf A knapp (+38/−3 gegen +31/−2), Zipf 1,5 wurde wegen Speicher und Aufbauzeit am Telefon genommen (siehe Kosten), nicht wegen B.
- Gewählt: **Zipf ≥ 1,5, β = 0,01, ≥ 6 Buchstaben, Sprachsperre 0,5** (163.486 Wörter).
- Replay: `replay.py <emit> swipe-5-dev <packed> out.json --sentences swipe-5-swipe5 --weights 1 --extra <liste>,1.5,0.01,6,0.5` (ohne `--sentences` fehlt der Satzkontext).

Ehrlich offengelegt: Die Zahlen der Hälfte B standen beim Raster mit auf dem Bildschirm. B ist deshalb keine saubere Bestätigung, nur ein Hinweis.

## Ergebnisse (R, gepaart gegen b12572b, gleiche Netzausgaben)

| Satz | Wischer | Top-1 gewonnen / verloren | Top-3 gewonnen / verloren | Zusatzwort falsch vorn | Zusatzwort falsch unter den ersten 3 |
|---|---|---|---|---|---|
| swipe-5 dev Deutsch A | 1.640 | +31 / −2 | +32 / −2 | 14 | 192 |
| swipe-5 dev Deutsch B | 924 | +15 / −2 | +18 / −1 | 7 | 128 |
| swipe-5 dev andere Sprachen | 27.789 | +24 / −4 | +43 / −7 | 50 | 405 |
| swipe-1 dev Englisch | 53.373 | +14 / −3 | +20 / −3 | 16 | 283 |

Deutsch nach Tastenzahl (Top-1): 10 und mehr 62,9 → 70,5 % (n 396), 7 bis 9 79,5 → 81,9 %, kürzer unverändert. Nach Layout: QWERTZ 82,6 → 85,0 %, German 80,8 → 82,2 %, QWERTY 90,2 → 91,6 %.

„Zusatzwort falsch vorn“ heißt fast immer: Das Wort war vorher schon falsch gelesen, jetzt steht dort ein anderes, seltenes echtes Wort. Verloren (vorher richtig, jetzt falsch) sind 2 von 1.640 auf A.

**Probesätze gegen Gboard** (trial-de, 305 Wischer aus swipe-5 dev, Gboard 17.2.2 im Emulator, nur Deutsch): Satz-Replay 247 → 257, Gboard 252; unter den ersten drei 266 → 275, Gboard 284. Vorzeichentest Satz gegen Gboard p = 0,55 (vorher p = 0,56 in die andere Richtung). Der Abstand hat sich gedreht, bleibt aber im Rauschen. Achtung: Die Probesätze stammen aus swipe-5 dev und überschneiden sich mit Hälfte A, auf der gewählt wurde.

**Rechenzeit** (Desktop, je Wischer, erster Aufruf): Median 0,43 → 0,42 ms, p95 1,71 → 1,68 ms (swipe-5 dev); Englisch unverändert.

## Kosten

| | ohne | Zipf ≥ 1,5 | Zipf ≥ 1,0 |
|---|---|---|---|
| Zusatzwörter | 0 | 163.486 | 413.143 |
| Knoten im Suchbaum (QWERTZ) | 613.081 | 1.101.990 | 1.861.604 |
| Aufbau einmal je Layout (Desktop) | 49–62 ms | 175 ms | 332 ms |
| Heap für den Suchbaum (Desktop) | 12,5 MB | 17,9 MB | 32,9 MB |
| APK (Wortliste, gzip, Schätzung) | – | ~0,6 MB | ~1,1 MB |

Dazu kommen im Experiment die Wörter als einzelne Java-Strings (~10 MB bei Zipf 1,5); im Einbau liegen sie als ein String mit Anfangsstellen (~4,8 MB Heap am Desktop, siehe Einbau). Am Telefon (S26 Ultra) nicht gemessen; Erwartung 3–5-fache Aufbauzeit, also 0,5–0,9 s einmal je Layout im Hintergrund beim ersten Wischen (**T**).

## Unabhängiges Review (Sonnet, 09.12.2026)

Zahlen bestätigt: Replays bytegleich reproduziert (swipe-5 dev, Baseline und Kandidat; mit leerer Liste bytegleich zu b12572b), Paarzählungen mit eigenem Skript gleich, Wortliste aus der PyPI-Wheel bytegleich neu erzeugt; keine Überschneidung mit dem Lexikon; kein Index-Fehler im Code. Keine Blocker. Wichtige Hinweise, hier übernommen:

1. **Kein Held-out** (siehe unten, jetzt vorab festgelegt).
2. **Leiste:** In 725 von 30.353 Wischern (2,4 %, swipe-5 dev) und 283 von 53.373 englischen (0,5 %) steht ein falsches Zusatzwort unter den ersten drei. Dort stand vorher meist ein anderes falsches Wort; Top-3 verliert das gemeinte Wort trotzdem nur 10- bzw. 3-mal, gewinnt es 93- bzw. 20-mal. „Kein Schaden für Englisch“ gilt für Top-1 und für das gemeinte Wort in den ersten drei, nicht für die Ruhe der Leiste.
3. **Sprachsperre nur gegen Englisch.** In französischen, spanischen und polnischen Sätzen von swipe-5 stehen Zusatzwörter (oft fremdsprachige Einträge von wordfreq-de) häufiger falsch vorn als im Deutschen (50 gegen 21). Satz kennt nur Deutsch und Englisch; für die Tastatur zählt das wenig, die Liste sollte beim Einbau trotzdem Wörter mit hohem Anteil anderer Sprachen meiden.
4. **Vergleich mit der freien Zusammensetzung gleichartig:** Wörter der Zusatzliste in den ersten drei: 93 Gewinne gegen 725 falsche (etwa 1 : 8); frei gebildet waren es 16 gegen 1.296 (1 : 81). Die Richtung bleibt, der Faktor ist kleiner als „+46 / −4 gegen 16 / 1.296“ suggeriert.

Weitere Kleinigkeiten: Schweizer Schreibungen mit mehreren Umlauten oder ss rutschen durch („befehlsgemäss“); `stretched()` und die ß/ss-Zwillinge gelten für Zusatzwörter noch nicht (beim Einbau nachziehen). Nur etwa die Hälfte der deutschen Gewinne sind Komposita im engeren Sinn, der Rest gebeugte Formen, Namen und Fachwörter. Das Review schätzt die Übertragbarkeit über dev hinaus auf 60–70 %.

## Grenzen und offene Punkte

- **Großschreibung:** wordfreq ist klein geschrieben. Zusatzwörter erscheinen klein („zahnarzttermin“) wie heute schon viele Lexikonwörter ohne Satzbeleg (das Lexikon führt z. B. „resturlaub“, „vorschule“ ohne Großschreibung). Eine Regel „großschreiben, wenn der Kopf (letzter Wortteil ≥ 5 Buchstaben) im Lexikon großgeschrieben ist“ wäre möglich; „deutsche Nomen großschreiben“ ist beim Maintainer als spätere Idee vorgemerkt und braucht seine Zustimmung.
- **Daten:** swipe-5 dev besteht überwiegend aus Wikipedia-Sätzen; wordfreq enthält Wikipedia. Im Alltag (Chat) fehlen weniger seltene Wörter, der Gewinn dürfte dort kleiner sein (**T**).
- **Kein Held-out:** Unberührte deutsche Satzspuren gibt es nicht. Die HeliBoard-Einzelwörter (`heliswipe1`, Hälfte A) wird gerade gemessen; Hälfte B ist seine Reserve. Eine Bestätigung braucht Absprache.
- **Code:** siehe „Einbau ins Produkt“.

## Zuversicht je Entscheidung

| Entscheidung | Zuversicht | Grundlage |
|---|---|---|
| Belegte Wörter statt freier Zusammensetzung | 92 % | gleiche Daten, Top-3: frei gebildet 16 richtig / 1.296 falsch, belegt 93 / 725; Top-1 belegt +46 / −4 |
| Kein Schaden für Englisch (Top-1, gemeintes Wort in Top-3) | 92 % | 53.373 echte englische Spuren: +14 / −3, Top-3 +20 / −3, Rechenzeit gleich; Leiste zeigt in 0,5 % ein fremdes Zusatzwort |
| Gewinn trägt über dev hinaus (Deutsch) | 92 % | Held-out heliswipe1 500–999: +52 / −0; seltene Einzelwörter sind der günstigste Fall, im Satzalltag kleiner (dev: +46 / −4 auf 2.564) |
| Kosten am Telefon unauffällig | 75 % | nur Desktop; Emulator/Telefon nötig |
| Lizenz unbedenklich | 95 % | dieselbe wordfreq-Version und Lizenz wie lex.pack |

## Held-out, vorab festgelegt (09.12.2026, vor dem Laden der Daten)

- **Set:** `heliswipe1` (Swipe-Schlussmessung, `app/swipe/tools/heliswipe.py --seed heliswipe1`, 1.000 deutsche Einzelwörter aus HeliBoard Hälfte A, QWERTZ ohne Umlautreihe), nur die **Fälle 500–999** in der Reihenfolge der Datei. Sie wurden nie ausgewertet (Abschnitt 1 der Schlussmessung nahm 0–499). HeliBoard Hälfte B bleibt unberührt als Reserve.
- **Lauf:** `app/swipe/set_replay.py` mit `app/swipe/java/SwipeSetReplay.java`: Spur in Tasteneinheiten → `SwipeTrace.features` (Seitenverhältnis 1,4, Breite 10) → `swipe.onnx` (`SwipeModel`) → `SwipeWords.read` mit Satz' QWERTZ-Tastenmitten, ohne Text davor, Gelerntes leer. Baseline: Zusatzliste leer. Kandidat: `extra_words.py`-Liste, Zipf ≥ 1,5, β 0,01, ≥ 6 Buchstaben, Sperre 0,5. Code- und Listenstand werden vor dem Laden committet. Einmal.
- **Abnahme:** Top-1 gewonnen G, verloren L (gepaart, gleiche Spur und Netzausgabe). Ein Gewinn nimmt eine falsche Einsetzung weg, ein Verlust fügt eine hinzu; beide wiegen gleich. Bestanden, wenn G > L, der einseitige Vorzeichentest auf den ungleichen Paaren p < 0,05 ergibt und L ≤ G / 4. Berichtet ohne Regel: Top-3 gewonnen/verloren, falsche Zusatzwörter vorn, Rechenzeit (Median, p95), nach Tastenzahl und danach, ob das Wort im Lexikon steht.
- **Woher die Regel kommt (dev, vor dem Laden):** Zuerst war L ≤ G / 10 notiert. Die Werkzeugprobe von `SwipeSetReplay` auf den Probesätzen (trial-de, dev, 305) ergab +10 / −2 (ein Verlust ist ein Zusatzwort mit Tippfehler, „lebenlang“, der andere ein Lexikonwort aus einem anderen Suchweg), auf swipe-5 dev B +15 / −2: Das Verhältnis 1 : 10 trägt auf dev nicht, eine falsche Einsetzung weniger gegen eine mehr ist die sachgerechte Bilanz. Die Regel wurde deshalb vor dem Laden des Held-outs auf die obige geändert.
- **Werkzeugprobe trial-de (dev):** Satz ohne Zusatzwörter 256, mit 264 von 305 (Emulator 248, Emit-Replay 247; Unterschied durch angenommenes Seitenverhältnis 1,4 und Satz' Tastenmitten). Rechenzeit Median 0,66 → 0,68 ms, p95 1,90 → 1,95 ms.
- **Eigene Schätzung vorab:** besteht 85 %; erwartet G 30–70, L 2–10 (seltene Einzelwörter ohne Kontext sind der günstigste Fall für eine größere Wortliste).
- **Was es nicht zeigt:** Alltagstext im Satz (Kontext fehlt), Gboard-Vergleich (dafür bräuchte es den Emulator), Telefonkosten.

## Held-out: Ergebnis (einmal gemessen 09.12.2026 ~01:40 Berlin, Commit f6c28af, verbraucht)

`heliswipe1` Fälle 500–999 (sha 171be240…), 500 deutsche Einzelwörter, gepaart ohne / mit Zusatzwörtern, `results/swipe/komposita/heldout-heliswipe1-500-999.json`. **Bestanden.**

| | ohne | mit Zusatzwörtern |
|---|---|---|
| Top-1 | 310 (62,0 %) | 362 (72,4 %) |
| Top-3 | 364 | 423 |
| gewonnen / verloren (Top-1) | | +52 / −0 (Vorzeichentest p < 0,0001) |
| 10+ Tasten (n 240) | 141 | 181 |
| 7–9 Tasten (n 159) | 114 | 124 |
| Wörter im Lexikon (n 403) | 310 | 310 (Top-3 einmal verloren) |
| Wörter nicht im Lexikon (n 97) | 0 | 52 |
| falsches Zusatzwort vorn | | 8 (alle vorher schon falsch) |
| Lesen Median / p95 (Desktop) | 0,53 / 1,69 ms | 0,51 / 1,62 ms |

Einordnung: Die Schlussmessung des Wischens (Fälle 0–499, Emulator) ergab Satz 306, Gboard 347 von 500. Dieses Desktop-Replay liest auf den anderen 500 Fällen ohne Zusatzwörter 310, also im selben Bereich. Mit Zusatzwörtern 362. Ein direkter Vergleich mit Gboard ist das nicht (andere Fälle, Desktop statt Emulator); er braucht einen Emulatorlauf mit dem Einbau.

## Einbau ins Produkt (09.12.2026)

- **Asset `app/assets/swipe-extra.txt`:** die 163.486 gewählten Wörter mit Zipf-Wert (`wort<TAB>zipf`, 2,9 MB, gzip ~0,95 MB im APK), erzeugt aus der Ausgabe von `extra_words.py` mit Zipf ≥ 1,5 und ≥ 6 Buchstaben. Gleiche Quelle und Lizenz wie lex.pack (wordfreq 3.1.1, CC BY-SA 4.0), Eintrag in `app/assets/SOURCES.txt`. lex.pack und seine Ids bleiben unverändert.
- **`SwipeExtra`:** liest die Liste einmal, hält alle Wörter in einem String mit Anfangsstellen und je Wort das Gewicht `(zipf − 9) · ln 10 + ln 0,01`. Eine fehlende oder kaputte Datei ergibt eine leere Liste (Wischen wie vorher).
- **`SatzIME.loadSwipe`:** lädt die Liste auf dem Vorhersage-Thread direkt nach `swipe.onnx`, also nur bei eingeschaltetem Wischen; `SwipeWords` bekommt sie im Konstruktor.
- **`SwipeWords`:** Ids sind Lexikonwörter, dann Zusatzwörter, dann eigene Wörter. Zusatzwörter nehmen nicht teil bei „Nur Englisch“ und wenn sie gedehnt sind (`stretched`, nachgezogen aus dem Review); im englischen Satz (Anteil > `EXTRA_ENGLISH` 0,5) gibt ihnen das Gewicht minus unendlich, und `SwipeDecoder.decode` lässt solche Wörter jetzt ganz weg. Großschreibung nur am Satzanfang oder mit Shift (wie bisher bei Wörtern ohne Großschreibung im Lexikon).
- **`SwipeDecoder`:** zweiter Konstruktor, der die Wörter einzeln abfragt, damit keine Gesamtliste aus Lexikon und Zusatzwörtern entsteht.
- **Replays:** `-Dbench.extra=<datei>,zmin,beta,minlen[,sperre]` lädt über `SwipeExtra.load`; die statischen Experimentfelder sind entfernt.

Nachweise des Einbaus:

- **R, bytegleich:** `set_replay.py` auf den Probesätzen trial-de (dev, 305) mit der Werkzeugliste und mit dem Asset ergibt dieselben Gruppen wie `setreplay-trial-de-dev.json` (256 → 264). Das Held-out lief ohne Text davor, wo der Einbau sich nur durch die ausgelassenen gedehnten Zusatzwörter unterscheidet; es wird als verbrauchtes Set nicht neu gemessen (**T**).
- **R, swipe-5 dev (`results/swipe/komposita/replay-swipe5dev-einbau.json`, gepaart gegen den Experimentcode a633602 mit derselben Liste; der reproduziert `replay-swipe5dev-extra.json` bytegleich):** Deutsch und alle deutschen Gruppen gleich. In englischen (und französischen, spanischen) Sätzen unterscheiden sich 179 von 30.353 Wischern: der Experimentcode gab gesperrten Zusatzwörtern −10⁹ statt sie auszulassen, so rückten sie als Lückenfüller in die ersten drei der Leiste, wenn wenige Lexikonwörter passten („agricultura“ hinter „agriculture“). Der Einbau lässt sie ganz weg: 179-mal kein Zusatzwort mehr in den ersten drei eines englischen Satzes, dafür 4 Top-1- und 6 Top-3-Treffer weniger (gemeinte Wörter, die nur in der Zusatzliste stehen, etwa Eigennamen). Top-1 gesamt 81,15 → 81,13 %. Die Regel „im englischen Satz aus“ gilt damit wie beschrieben.
- **R, Robolectric (`app/qa/render`, `CheckSwipe`, ganze App übersetzt = K):** 15 von 15 Prüfungen mit Lexikon, Wischmodell und Kontextmodell, Asset mitgepackt. Saubere Linien über „hausaufgabenhilfe“, „fahrradkeller“, „basisausstattung“ schreiben mit Asset genau diese Wörter (ohne: „Hausaufgaben“, „Fahrradkette“, „Ausstattung“); englische Wörter im selben Lauf unverändert.
- **Laden (Desktop):** 20–60 ms, ~4,8 MB Heap für die Liste (String mit Umlauten, also UTF-16) plus ~5,5 MB Suchbaum; Aufbau des Suchbaums einmal je Layout ~175 ms. Telefon ungemessen (**U**); Erwartung einige hundert Millisekunden einmal im Hintergrund (**T**).
- **Review des Einbaus (Sonnet, 09.12.2026, unabhängig, nur Ziel und Diff):** keine Blocker; Ids, Sperren, Laden auf dem Worker, leere Liste bei fehlender Datei und unverändertes Tippen bestätigt. Übernommen: (1) ein `OutOfMemoryError` beim Aufbau des Suchbaums fiel nicht unter das Abfangen in `SatzIME`; jetzt baut `SwipeWords.ready` dann ohne Zusatzwörter weiter und gibt den alten Suchbaum vor dem Neubau frei (**T**, nicht erzwungen geprüft); (2) Replays nennen, dass sie ohne `-Dbench.extra` ohne Zusatzwörter laufen; (3) neue Prüfung `CheckSwipe.germanWordsOutsideTheLexicon` (Liste geladen, „fahrradkeller“ nach deutschem Text, nicht nach englischem): 16 von 16 (R). Offen gelassen: ohne `lang.share` gilt die Englisch-Sperre nicht (die Datei gehört zur App); eine kaputte Zeile verwirft die ganze Liste ohne Log (gewollt, kein Text in Logs).
- **E (Build 191527a gegen main 5c4e41a, Android 15 / API 35, beide mit dem Release-Zertifikat, `results/swipe/komposita/emulator-191527a/`):** Wischstudie je dreimal 11 von 11 auf beiden Builds (19 von 20 saubere Wörter wie bei 90996e9), schnelles Tippen mit Wischen ohne Fehler, `typing` 34 von 34 auf beiden. Saubere Wischlinien in ein leeres Feld, je Wort und Build dreimal: „Hausaufgabenhilfe“, „Fahrradkeller“, „Basisausstattung“ 9 von 9 auf dem Branch, 0 von 9 auf main („Hausaufgaben“, „Fahrradlenker“, „Basisstation“). Antwort p95 je Lauf main 16/19/21 ms, Branch 32/19/5 ms (kein klarer Unterschied, Höchstwert Branch etwas höher). Speicher der Tastatur nach `typing` +2 MB. Keine Abstürze. Nicht gemessen: Zeit bis zum ersten Wischer nach dem Einschalten (die Studie wartet vorher 1,5 s); der Stand dcf89fd (Speicher-Rückfall, neue Prüfung) ist nur R/K geprüft.
- **Lizenz:** Die Aufnahme (CC BY-SA 4.0 wie lex.pack) ist am 09.12.2026 freigegeben.
- **Offen:** Telefon (G), Kaltstart bis zum ersten Wischer.
