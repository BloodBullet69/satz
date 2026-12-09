# Wörter mit ß im Lexikon (#279)

Stand 08.12.2026 · Stufe **R** für alle Zahlen (Desktop-Replay mit dem echten `Predictor` und `SpaceCorrection`), **K** für den Code · Emulator und Telefon: ungeprüft (**U**)

## Kurzfassung

1. **Ursache:** Die Häufigkeitsliste in `lex.pack` (wordfreq 3.1.1) schreibt jedes ß als ss, weil wordfreq Wörter mit `casefold` vergleicht. Alle 1.669 Lexikonwörter mit ß hatten deshalb den Prior 0, ihr Gewicht lag bei der ss-Schreibung („ausserdem“, „strasse“). Ein Wort mit Prior 0 fehlt außerdem im Index des Touch-Decoders, wird also weder beim Tippen mit Tastenpositionen gefunden noch an der Leertaste als Ziel einer Reparatur. `lang.share` hatte für ß-Wörter den Englisch-Anteil der ss-Schreibung (aus demselben Grund).
2. **Lexikon:** `app/tools/eszett_prior.py` legt den deutschen Teil des Priors der ss-Schreibung auf die ß-Form, wo die Trainingszählungen (`base`) die ß-Form mindestens 3-mal häufiger zeigen (Regel aus `SwipeWords`, PR #267, vorher festgelegt, hier nicht abgestimmt). Aufgeteilt wird nach `base` mit einer Zählung Zuschlag für die ss-Schreibung: Sie bleibt ein bekanntes Wort mit Gewicht über 0, für Schweizer Schreibung und für englische Wörter („gross“, „fuss“ behalten ihren englischen Teil). 774 Gruppen. „dass“, „muss“, „Fluss“, „Masse/Maße“ und alle Paare mit ähnlicher Häufigkeit bleiben unverändert. Summe des Priors, Wortliste, Reihenfolge, Großschreibung, `base` und N-Gramme sind byteweise gleich.
3. **Alte Schreibungen bekommen kein Gewicht:** Die Trainingssätze enthalten etwas Text in alter Rechtschreibung. Eine ß-Form, die die alte Schreibung eines reformierten ss-Worts enthält („Schlußwort“, „Alkoholgenuß“, „Reißverschluß“, „Weißrußland“, „unfaßbare“), bleibt bei Prior 0; dazu drei von Hand („gemußt“, „gräßlich“, „Streßsituationen“). Als reformiertes Wort zählt eine deutsche Gruppe, deren ss-Form die Sätze mindestens 3-mal häufiger zeigen, ab vier Buchstaben, nicht direkt nach einem Vokal („heißt“ enthält nicht „ißt“).
4. **`lang.share`:** Die verschobenen ß-Formen bekommen den Anteil 0 (rein deutsch), die ss-Schreibung ihren neu gerechneten Anteil; der englische Teil des Priors bleibt bis auf die Rundung der Anteile gleich (höchstens rund 2 %). Ein Anteil unter `Predictor.ENGLISH_MIN` zählt dabei als 0, damit kein Wort mit „Nur Englisch“ neu erscheint. 69 Bytes ändern sich, 3 Wörter um mehr als 0,5 („assen“, „reiss“, „voss“), 18 um mehr als 0,1.
5. **Leiste mit Taps (`Predictor.suggest`):** Ein Wort aus den gewöhnlichen Vorschlägen durfte bisher nur in die Leiste, wenn es mit den getippten Buchstaben beginnt. „außerdem“ beginnt nicht mit „ausse“ und fiel heraus, sobald „ausserdem“ kein Gewicht mehr hatte. Jetzt zählt ein ß-Wort mit Prior auch, wenn die Taps seine ss-Schreibung beginnen (`Predictor.spelled`). Ohne die Bedingung „mit Prior“ kamen alte Schreibungen wie „daß“, „muß“, „wußte“ auf Platz 2 oder 3 (Befund des Reviews).

## Stichprobe (R, Leiste mit Taps auf die Tastenmitten, `results/eszett/sample.json`)

| Kontext · getippt | main | mit #279 |
|---|---|---|
| · ausse | aussehen, ausserdem, ausser | aussehen, außer, außerdem |
| ich wohne in der · stras | strasse, strassen, strassburg | straße, straßenbahn, strasse |
| das · heis | heisst, eis, heissen | heisst, heißt, eis |
| wir spielen heute · fuss | fußball, fuss, fussball | fußball, fuss, fuß |
| es macht · spa | spaß, spa, spass | spaß, spass, space |
| er sitzt · draus | draußen, draus, draussen | draußen, draus, raus |
| ich gehe · schlies | schliesslich, schliessen, schliesst | schließlich, schliessen, schliesslich |
| das ist · regelmäs | regelmässig, regelmässige, regelmässigen | regelmäßig, regelmässigkeit, regelmässig |

Unverändert: „weis“, „gro“, „stra“, „fu“, „hei“, „wei“, „grü“, „drau“ und die zehn Reformwörter aus dem Review („ich glaube dass“, „ich muss“, „der fluss“, „das schloss“, „ich wusste“, „ein biss“, „die masse“, „unfassb“, „schlussw“, „gemusst“; „gemußt“ stand schon auf main an zweiter Stelle). Nach „das heis“ steht „heisst“ weiter vorn: Die Trainingssätze kennen „das heisst“ als Wortpaar.

## Gepaarte Messung (R)

Vorher: main 8fe4ab9 mit dem bisherigen `lex.pack`/`lang.share`. Nachher: Commit 572b7cf mit den neuen (Code ohne Änderung im Arbeitsbaum). Werkzeuge `app/everyday/context_bench.py` (Leiste) und `app/everyday/eszett_replay.py` (Leertaste mit Taps, ß-Panel, Reformwörter). Entwicklungsdaten (UD GSD/EWT train, Denglisch gerade Hälfte, TSI-Schreiber 01–08); kein Schwellwert wurde auf ihnen gewählt, kein Held-out verbraucht.

**Leiste, dev8** (`strip-dev8.json`, 3.000 Wörter je Gruppe, zwei Rauschstufen, 92.636 Buchstaben): 66 gewonnen, 3 verloren (je einer in deutsch normal, deutsch mit mehr Rauschen und Chat, nach 3 Buchstaben). Am Wortende mit Vertipper +24/−0 unter den drei Vorschlägen, +15/−0 an erster Stelle; richtig getippte Wörter am Wortende unter den drei unverändert (8.697 von 8.884), an erster Stelle +2/−0. Gesparte Buchstaben 27.777 → 27.825. Englisch 0 Änderungen. p95 je Tap gleich oder niedriger.

**Leertaste** (gepaart, Ersatz an der Leertaste mit Taps, Panels von `touch_space.py`):

| Panel | Wörter | richtig getippte ersetzt | repariert | falsches Wort für Vertipper | geändert |
|---|---:|---:|---:|---:|---:|
| dev (Sätze, beide Sprachen) | 120.022 | 505 → **506** | 38.158 → 38.373 | 1.404 → 1.407 | 235 (+218/−3) |
| shift (großgeschrieben mitten im Satz) | 43.330 | 9 → 9 | 12.487 → 12.571 | 89 → 91 | 88 |
| capitals | 42.112 | 6 → 6 | 17.076 → 17.079 | 446 → 446 | 3 |
| umlaut | 4.225 | 1 → 1 | 1.537 → 1.539 | 15 → 15 | 2 |
| chat, crate, swap | 30.680 | 45 → 45 | 11.635 → 11.635 | 701 → 701 | 0 |

Das eine neu ersetzte richtig getippte Wort (dev, deutsch): „außerirdisch“ (nicht im Lexikon) → „Außerirdische“. Das ist der gewöhnliche Weg für unbekannte Wörter, der jetzt die ß-Wörter als Ziele kennt; nichts daran ist ß-spezifisch. Dem Merge mit dieser Zahl wurde zugestimmt (08.12.). Die drei verlorenen Reparaturen sind Schweizer Schreibungen im GSD-Korpus („füssen“, „fussboden“ als Ziel) und „füe“ → „für“.

**ß-Panel** (`eszett-panel.json`): jede verschobene Gruppe ohne Kontext, von den dev-Schreibern getippt, je Art 774 Wörter in zwei Rauschstufen.

| Art | Leertaste: richtig getippte ersetzt | repariert | falsches Wort | Leiste: Ziel unter den drei (Präfixe) | ss-Schreibung vor dem Ziel |
|---|---:|---:|---:|---:|---:|
| ß-Wort, ß per langem Druck | 0 → 0 | 0 → 1.087 | 12 → 22 | 1.643 → 4.669 von 13.713 | 795 → 14 |
| ß-Wort, als ss getippt | – | – | 1.065 → 847 (ss-Schreibung bleibt stehen) | 529 → 1.759 von 13.753 | 2.848 → 1.746 |
| ss-Schreibung gemeint (Schweiz) | 0 → 0 | 1.036 → 776 | 41 → 45 | 4.411 → 3.320 von 15.257 | – |

**Reformwörter** (`reform.json`, die ss-Form der 111 deutschen Gruppen, in denen ss mindestens 3-mal häufiger ist, getippt wie oben): Leertaste 0 Änderungen; Leiste: Ziel unter den drei 497 → 495 von 1.515 Präfixen, ein Wort mit ß in der Leiste 24 → 39 Präfixe, alle neuen davon heutige Schreibungen („schließlich“ nach „schl“, „anschließend“, „hinterließ“), keine alte Schreibung.

## Kosten und Grenzen

- **Ein** richtig getipptes Wort mehr ersetzt auf 58.365 richtig getippten Wörtern in dev (0,002 %), gegen 215 zusätzliche Reparaturen in dev und 1.087 im ß-Panel. Falsche Wörter für Vertipper +3 (dev), +2 (shift), +10 (ß-Panel).
- Wer die Schweizer Schreibung tippt, bekommt sie seltener vorgeschlagen (Leiste −25 % der Präfixe) und Vertipper darin seltener repariert (−25 %); ersetzt wird sie nie. Eine Einstellung „Schweizer Schreibung“ wäre eine eigene Aufgabe.
- 895 ß-Wörter behalten den Prior 0: 699, deren ss-Schreibung das Lexikon nicht kennt (dort gibt es kein Gewicht, das sich verschieben ließe), 188 mit ähnlicher Häufigkeit oder häufigerem ss („daß“, „muß“, „Maß“) und 8 alte Schreibungen.
- Die Erkennung alter Schreibungen ist eine Regel plus drei Wörter von Hand, keine vollständige Liste. Einzelne alte Formen mit sehr kleinem Gewicht können bleiben (etwa „Preßburg“, „Löß“, beide auch heute belegt).
- Schon vorher so und nicht Teil dieses PRs: 115 nicht verschobene ß-Formen tragen in `lang.share` den Englisch-Anteil ihrer ss-Schreibung (etwa „anschluß“, „biß“), was mit „Nur Englisch“ ihre Trainingszählungen gewichtet.
- p95 der Leertaste im ß-Panel 3,6 → 5,1 ms (Desktop, ein Lauf, Wörter ohne Kontext), dev 1,5 → 1,3 ms.
- Die Messung nutzt synthetisches Tap-Rauschen der TSI-Schreiber, keinen persönlichen Text. Gerät und Emulator sind ungeprüft.

## Neu bauen

`lex.pack` und `lang.share` entstehen wie bisher (`app/engine2/pack.py`, `app/tools/language_share.py`), danach einmal `python app/tools/eszett_prior.py`. Das Werkzeug verweigert einen zweiten Lauf. SHA-256 jetzt: `lex.pack` a79c0eed…85fe, `lang.share` 7e016d24…b54c.
