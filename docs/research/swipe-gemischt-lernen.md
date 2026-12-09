# Wischen: gemischtes Deutsch/Englisch und Lernen aus der Leiste

Stand 09.12.2026, Studie „Wischen bei Deutsch und Englisch verbessern“. Baut auf `docs/research/swipe-tippen.md` und `docs/research/swipe-komposita.md` auf; gemessen auf main 6eceade (0.9.1) mit dem Modell der App (`aug30mix`), den Zusatzwörtern wie in der App und echten Spuren. Alles hier ist **R** (Desktop-Replay auf Entwicklungsdaten); kein Held-out wurde gelesen, weil kein Hebel die Entwicklungsmessung bestanden hat. **Ergebnis: keine Änderung am Verhalten.** Neu sind zwei Messwerkzeuge und die Zahlen unten.

## Fragen

1. Werden Wörter der anderen Sprache mitten im Text sauber gelesen („Das Meeting war cool“), und lässt sich das verbessern, ohne einsprachiges Wischen zu verschlechtern?
2. Lernt das Wischen aus der Auswahl in der Leiste, und lohnt es sich, stärker oder anders zu lernen?

## Messwerkzeuge

- `app/swipe/mixed_replay.py`: Es gibt keine aufgezeichneten Spuren in gemischten Sätzen. Deshalb bekommt jedes Wort eines Satzes aus dem Denglisch-Korpus (Osmelak und Wintner 2023, Reddit, jedes Wort als Deutsch D oder Englisch E markiert; die gerade Hälfte wie dev8 in `context_bench.py`) eine echte Spur desselben Worts aus swipe-1 dev oder swipe-5 dev (QWERTY, QWERTZ, Deutsch), gewählt per Hash. Der Satz davor ist Kontext, der Text davor (bis 96 Zeichen, auch frühere Sätze des Kommentars) bestimmt die Sprache wie in der App. Gruppen: `same` (gleiche Sprache wie das markierte Wort davor), `switch` (Wechsel), `start` (kein Wort davor bekannt: Anfang eines Kommentars oder erster Satz nach einem ausgelassenen Satz der anderen Hälfte; über eine solche Lücke trägt kein Kontext). Die ungerade Hälfte ist test12s und wird nicht gelesen. Mit `--mono` dieselbe Auswertung für die Spuren in ihren eigenen Sätzen (Kostenseite), mit `--languages` mehrere Einstellungen gepaart in einem Lauf.
- `app/swipe/learn_replay.py` mit `SwipeLearnReplay.java`: Ein Wischer, der falsch gelesen wird, dessen Wort aber auf Platz 2 oder 3 der Leiste steht, ist der Fall, in dem man das Wort antippt. Die App zählt es dann im Gedächtnis als gewählt (`SatzIME.replaceSwipe` → `WordMemory.Origin.CHOSEN`). Das Replay macht dasselbe in einem echten `WordMemory` (Datei nur im Temp-Ordner, nichts bleibt) und liest danach (a) denselben Wischer im selben Satz noch einmal, (b) einen anderen Wischer desselben Worts in seinem eigenen Satz, (c) bis zu 8 Wischer anderer Wörter, die das gelernte Wort unter ihren ersten drei hatten und richtig gelesen wurden („ähnliche Wörter“; die Kostenseite). Jeder Fall beginnt mit demselben Gedächtnis: leer oder mit 5.000 von Hand getippten Wörtern Vorgeschichte aus anderen Sätzen.
- Beide schreiben nur Zählwerte. `--show` schreibt Wörter für den Blick auf einzelne Fälle in eine Datei außerhalb des Repos.

Daten (nur zum Messen, nie im Repo): FUTO-Wischdaten swipe-1 dev und swipe-5 dev mit den Netzausgaben von `aug30mix`, Denglisch revision 0910130 (sha256 7f09a4f0…e04b). Kontrollmessung: `replay.py` auf swipe-5 dev gibt den bekannten Stand wieder (Deutsch 84,1 % Top-1 mit Zusatzwörtern).

## 1. Gemischtes Deutsch/Englisch

**Stand (Denglisch dev, 20.122 Wischer):**

| Gruppe | n | Top-1 | Top-3 |
|---|---|---|---|
| Deutsch, Sprache bleibt | 6.774 | 91,1 % | 96,3 % |
| Deutsch nach Englisch (Wechsel) | 336 | 84,8 % | 93,5 % |
| Deutsch ohne Wort davor | 318 | 85,5 % | 95,3 % |
| Englisch, Sprache bleibt | 11.655 | 94,8 % | 98,0 % |
| Englisch nach Deutsch (Wechsel) | 598 | 87,8 % | 96,8 % |
| Englisch ohne Wort davor | 441 | 89,8 % | 98,0 % |

Am Sprachwechsel liegt Satz rund 6–7 Punkte unter dem Rest, aber das gemeinte Wort steht fast immer unter den ersten drei (93–97 %): ein Antippen. Typische Fehler sind kurze Wörter, die es in beiden Sprachen ähnlich gibt („you“ als „your“, „if“ als „of“, „am“ als „an“), und deutsche Nomen auf denselben Tasten („her“ als „Herr“, „kitchen“ als „Kuchen“). Vier Fünftel der Wechsel liegen mitten im Satz, nicht am Satzanfang.

**Hebel 1: Gewicht, Untergrenze und Fenster der Sprache (`SwipeWords.LANGUAGE`, `LANGUAGE_FLOOR`, `LANGUAGE_WORDS`).** Gepaart gegen 3 / 0,1 / 5 Wörter, Top-1 gewonnen/verloren:

| Einstellung | Denglisch Wechsel | Denglisch gleich | swipe-5 dev (DE+EN) | swipe-1 dev (EN, jeder 2.) | Summe |
|---|---|---|---|---|---|
| 3 / 0,15 / 5 | +5/−0 | +1/−2 | +0/−2 | +0/−2 | +6/−6 |
| 3 / 0,2 / 5 | +9/−0 | +4/−3 | +0/−3 | +1/−4 | +14/−10 |
| 3 / 0,3 / 5 | +22/−0 | +7/−8 | +3/−10 | +7/−12 | +39/−30 |
| 2 / 0,2 / 5 | +22/−0 | +15/−19 | +13/−23 | +25/−23 | +75/−65 |
| 1,5 / 0,3 / 5 | +30/−0 | +22/−39 | +24/−49 | +34/−44 | +110/−132 |
| 2 / 0,1 / 5 | +17/−0 | +12/−16 | +13/−20 | +22/−20 | +64/−56 |
| 4 / 0,1 / 5 | +0/−28 | +19/−21 | +10/−14 | +12/−29 | +41/−92 |
| 3 / 0,1 / 3 | +6/−8 | +13/−9 | +6/−9 | +9/−7 | +34/−33 |
| 3 / 0,1 / 8 | +1/−3 | +11/−16 | +2/−5 | +3/−4 | +17/−28 |

„Denglisch gleich“ umfasst `same` und `start`. Latenz (nur die Wortsuche `SwipeWords.read` je Wischer, ohne das Netz; alle Einstellungen im selben Lauf, abwechselnd zuerst gemessen, Desktop): bei jeder Einstellung Median 0,16 / 0,17 / 0,12 ms und p95 0,66–0,68 / 1,12–1,14 / 0,56–0,57 ms (Denglisch / swipe-5 / swipe-1), also ohne Unterschied. Die Sprachkonstanten verändern nur die Wertung, nicht die Suche.

Jede Lockerung holt am Wechsel einige Wörter und kostet fast genauso viele dort, wo die Sprache bleibt. Weil einsprachiger Text im Alltag weit häufiger ist als ein Wechsel, wäre keine Einstellung ein echter Gewinn; die beste Bilanz (0,2) ist +14/−10 auf rund 65.000 Wischern, im Rauschen. Die festgelegten Werte bleiben. Zuversicht, dass eine andere Einstellung dieser Konstanten im Alltag klar besser ist: unter 20 %.

**Hebel 2: Sprache des Schreibers am Anfang einer Nachricht.** Ohne Text davor (jede neue Chatnachricht) gibt es keine Sprache, und das Netz neigt zu englischen Formen (Schlussmessung: 44 von 500 deutschen Einzelwörtern mit englischem Wort vorn). Idee: Dann zählt der englische Anteil dessen, was der Schreiber sonst schreibt (aus dem Gedächtnis), wie ein Wort davor. Geprüft mit festen Werten (deutscher Schreiber 0,07, englischer 0,93, wie der mittlere Anteil deutscher und englischer Sätze in swipe-5 dev; dazu abgeschwächt 0,29 / 0,71). Code nur für die Messung, danach wieder entfernt.

| Schreiber | richtige Sprache am Anfang | andere Sprache am Anfang |
|---|---|---|
| deutsch 0,07 | DE-Anfänge swipe-5 +3/−1, Denglisch +10/−0 | EN-Anfänge swipe-5 +9/−85, swipe-1 +15/−144, Denglisch +0/−29 |
| deutsch 0,29 | DE-Anfänge +2/−0, +8/−0 | EN-Anfänge +4/−20, +13/−30, +0/−8 |
| englisch 0,93 | EN-Anfänge swipe-5 +11/−9, swipe-1 +17/−17 | DE-Anfänge swipe-5 +0/−86, Denglisch +0/−40 |

Wo die Sprache stimmt, gewinnt es fast nichts (das Netz liest die meisten Anfänge schon richtig), wo sie nicht stimmt, verliert es viel. Verworfen. Die 44 Fehler der Schlussmessung sind vor allem seltene Wörter, die der Sprachhinweis nicht rettet.

## 2. Lernen aus der Auswahl in der Leiste

**Das gibt es schon** (seit PR #267): Tippt man nach einem Wischer eine andere Lesart in der Leiste an, ersetzt sie das Wort und zählt im Gedächtnis als gewählt, mit vollem Gewicht und als Wortpaar zum Wort davor; das falsch gelesene Wort zählt nicht. In geschützten Feldern und ohne den Schalter „Lernen“ wird nichts gezählt.

**Wirkung eines einzigen Antippens** (5.000 Wörter Vorgeschichte in der Sprache des Falls; swipe-5 dev 735 Fälle, davon 144 deutsche, swipe-1 dev 1.000 von 1.964; alle Läufe einer Spalte lesen dieselben Fälle):

| | swipe-5 dev (DE+EN) | swipe-1 dev (EN) |
|---|---|---|
| derselbe Wischer danach richtig vorn | 506 von 735 (69 %) | 799 von 1.000 (80 %) |
| anderer Wischer desselben Worts richtig vorn | 316 → 339 von 386 (+23 / −0) | 498 → 590 von 674 (+92 / −0) |
| ähnliche Wörter, die danach als das gelernte gelesen werden | 79 von 1.871 (4,2 %) | 181 von 3.834 (4,7 %) |
| Zeit einer Lesung, Median vorher → nachher | 2,40 → 1,96 ms | 2,35 → 2,15 ms |

Ohne Vorgeschichte (leeres Gedächtnis, dieselben Fälle) wirkt ein Antippen stärker und kostet mehr: derselbe Wischer 522 / 816, andere Wischer +22 / +124, ähnliche Wörter kippen 120 von 1.882 (6,4 %) / 389 von 3.856 (10,1 %). Die Zahl der vorher richtigen ähnlichen Wischer unterscheidet sich leicht, weil die Vorgeschichte schon vor dem Antippen mitwertet. Ein Wort, das man schon oft schreibt, rückt durch ein Antippen kaum vor (das Gedächtnis zählt im Verhältnis zur erwarteten Häufigkeit); ein seltenes deutlich.

**Variante „doppelt zählen“** (ein Antippen zählt wie zwei, dieselben Fälle): derselbe Wischer 594 / 895 (81 % / 90 %), andere Wischer +29 / +108, ähnliche Wörter kippen 119 von 1.871 (6,4 %) / 282 von 3.834 (7,4 %). Gegenüber einmal: +6 / +16 andere Wischer für +40 / +101 gekippte ähnliche. Verworfen.

**Variante „Verwechslung merken“** (die App merkte sich „gelesen als A, gewählt B“ und zeigte B vorn, wenn ein späterer Wischer A ergibt und B unter den Lesarten ist; neue Datenart, nur im Replay geprüft): derselbe Wischer 100 %, andere Wischer +34 / +144, aber 704 von 1.871 bzw. 1.663 von 3.834 ähnlichen Wischern (38–43 %) kippen (gepaart mit denselben Vorher-Lesungen wie ohne die Variante); so wie die Regel gebaut ist, sind das alle Wischer des Worts A selbst, die vorher richtig waren. Verworfen; ohne einen besseren Gedanken auch keine Karte dafür.

**Latenz:** Gemessen ist je Fall die Lesung desselben Wischers vor und nach dem Antippen (nur die Wortsuche mit Gedächtnis, ohne Netz, Desktop). Der Median bleibt in allen Läufen bei 1,1–2,4 ms; nach dem Lernen nie langsamer als davor. Auf swipe-1 (ein Layout) liegt p95 bei 2,2–3,6 ms. Auf swipe-5 liegt p95 bei rund 220 ms, weil die Fälle zwischen elf Layouts wechseln und der Wortbaum je Layout neu aufgebaut wird (siehe swipe-komposita.md, rund 175 ms je Layout). Im Alltag bleibt das Layout gleich, deshalb ist das ein Effekt des Replays. In der Verwechslungs-Variante liest die Regel den Wischer direkt vorher, deshalb fällt dort der Wechsel weg (p95 nachher 2,5 ms).

**Angetippte Zusatzwörter dauerhaft lernen (Freigabe des Maintainers vom 09.12.2026, eigener PR nach dieser Studie):** Deutsche Zusatzwörter (Komposita und Formen aus `SwipeExtra`, die das Lexikon nicht hat) wurden nach dem Antippen bisher nur über den kurzen Horizont des Gedächtnisses bevorzugt; eigene Wörter wurden sie erst, wenn man sie zweimal von Hand tippte. Neu: Ein Zusatzwort, das zweimal in der Leiste gewählt wurde, wird ein eigenes Wort (`WordMemory.extra`, gesetzt in `SatzIME.loadSwipe`). Ein Wort aus der Leiste ist immer ein echtes Wort der Liste und jedes Mal bewusst gewählt; deshalb gilt das Wählen auch als Bestätigung für ein Wort nahe an einem Lexikonwort, das sonst erst nach einem Rückgängig eigenes Wort wird. Andere Wörter außerhalb des Lexikons ändern sich nicht. Wie alles im Gedächtnis: nur mit „Lernen“, nie in geschützten Feldern oder im Privatmodus, löschbar unter „Gelernte Wörter“.

Gepaart gemessen (swipe-5 dev, alle 5 Fälle mit einem Zusatzwort auf Platz 2 oder 3, davon einer in einem englischen Satz; zweimal angetippt, 5.000 Wörter Vorgeschichte in der Sprache des Falls; ohne und mit der Regel, dieselben Fälle; Kostenseite getrennt mit allen vorher richtigen Wischern einer Sprache, `--near-label D` bzw. `E`; `results/swipe/komposita-lernen/`, Dateien `extra-deutsch-*` und `extra-englisch-*`; `extra-sofort-*`/`extra-spaeter-*` mischen die Sprachen je Fall und sind nur der Vollständigkeit halber dabei. Das Commit-Feld der Dateien nennt main cf662a6: gemessen wurde mit dem Code dieses PRs, noch nicht committet, auf main; Messcode und Regel sind seitdem unverändert):

| | ohne Regel | mit Regel |
|---|---|---|
| derselbe Wischer danach richtig vorn | 1 von 5 | 5 von 5 |
| derselbe Wischer nach weiteren 35.000 Wörtern | 1 von 5 | 5 von 5 |
| deutsche Wischer, die vorher richtig waren (4 deutsche Fälle je 2.155 + 1 englischer Fall 2.071, zusammen 10.691) | 0 verloren | 0 verloren |
| dasselbe nach 35.000 Wörtern | 68 verloren | 68 verloren (dieselbe Zahl, alle im englischen Fall; sie kommen von der Vorgeschichte, nicht von der Regel) |
| englische Wischer, die vorher richtig waren (4 deutsche Fälle je 13.209 + 1 englischer Fall 13.254, zusammen 66.090) | 0 verloren | 0 verloren |
| alle 735 Lernfälle (zweimal angetippt, Kostenseite „ähnliche Wörter“) | 594 richtig, 119/1.871 gekippt | 598 richtig, 119/1.871 gekippt |

Zwei Antippen reichten ohne die Regel meist nicht einmal sofort: der kurze Horizont hebt ein Wort mit einem Hundertstel seiner Häufigkeit (`SwipeExtra.SHARE`) nicht weit genug. Die Zahl der Fälle ist klein (in den Entwicklungssätzen gibt es nur 5 solche Fälle; die HeliBoard-Einzelwörter liegen nur auf dem PC). Die Kostenseite ist dagegen breit gemessen. Lesezeit: der Median der Lesung nachher unterscheidet sich zwischen ohne und mit nicht (sofort 4,1 gegen 5,5 ms bei der deutschen Kostenseite, 4,0 gegen 3,9 ms bei der gemischten; die hohen Werte vorher kommen vom Layoutwechsel im Replay, siehe oben). Den Status als eigenes Wort hält das Gedächtnis auch bei ausgeschaltetem Wischen: Hat die Tastatur die Liste nicht übergeben, liest das Gedächtnis sie einmal selbst, sobald ein Wort außerhalb des Lexikons zweimal gewählt wurde (`WordMemory.extraSource`, auf seinem eigenen Thread; der Wortindex entsteht beim Laden ohne Boxing). „Gelernte Wörter“ zeigt solche Wörter im Abschnitt „Beim Wischen gelernt“, jedes einzeln löschbar (R, Render und `CheckSwipe.swipeOnlyWordStaysWithSwipingOff`). Nicht gemessen (T): Ein gelerntes Zusatzwort erscheint als eigenes Wort auch beim Tippen in der Leiste (nach den ersten Buchstaben, wie jedes eigene Wort) und in englischen Sätzen beim Wischen; in den englischen Wischern kostete das nichts. Prüfung im echten Tastaturdienst (R, `CheckSwipe.swipeOnlyWordChosenTwiceStays`): einmal gewählt kein eigenes Wort, zweimal gewählt ein eigenes Wort, ein unbekanntes Nicht-Zusatzwort zweimal gewählt bleibt keines.

## Bewertung

- Wischen am Sprachwechsel ist schwächer als in einsprachigem Text, aber fast immer einen Tipp entfernt. Die globalen Sprachgewichte sind auf dieser neuen Messung bereits im Optimum; ein Gewinn am Wechsel kostet gleich viel dort, wo die Sprache bleibt.
- Das Lernen aus der Leiste arbeitet: nach einem Antippen kommt derselbe Wischer meist richtig, andere Wischer des Worts gewinnen, verloren geht dabei keiner; der Preis sind einige ähnliche Wörter. Stärkeres Lernen verschiebt nur dieses Verhältnis zum Schlechteren.
- Unberührt und frei: alle Held-outs (swipe-1 test Hälfte B, HeliBoard Hälfte B, gbswipe1 500–999, Denglisch ungerade Hälfte nur für Tippen verbraucht).

## Nachstellen

```
export KEYBOARD_CACHE=<Cache mit phase2/ort/classes.jar>
E=<aug30mix-Ordner mit swipe-1-dev/swipe-5-dev .emit/.trace/.tsv, centres.tsv, layouts.tsv>; P=<futo/packed>
python app/swipe/mixed_replay.py $E <mixed.zip> out.json --languages "3,0.1,5;3,0.2,5;..."
python app/swipe/mixed_replay.py $E x out.json --mono swipe-5-dev:$P:swipe-5-swipe5 --languages "..."
python app/swipe/mixed_replay.py $E x out.json --mono swipe-1-dev:$P:swipe-1-dev --every 2 --languages "..."
python app/swipe/learn_replay.py $E swipe-5-dev $P swipe-5-swipe5 out.json --cases 1500 [--background 5000] [--times 2] [--pair]
python app/swipe/learn_replay.py $E swipe-1-dev $P swipe-1-dev out.json --cases 1000 [--background 5000] [--times 2] [--pair]
python app/swipe/learn_replay.py $E swipe-5-dev $P swipe-5-swipe5 out.json --cases 1500 --background 5000 --times 2 --only-extra --near-all [--near-label E] [--after 35000] [--extra-own]
```

Ergebnisse: `app/everyday/results/swipe/gemischt-lernen/` (die Läufe `schreibersprache-*` mit dem danach entfernten Messcode; Commit-Feld = Stand, auf dem gemessen wurde; `sprache-raster-*` und alle `lernen-*` nach einem unabhängigen Review neu gemessen: Kontext nicht mehr über ausgelassene Sätze, Latenz je Einstellung und je Lesung, Verwechslung erst nach den Vorher-Lesungen, Vorgeschichte je Sprache, gleiche Fälle für leer und mit Vorgeschichte).
