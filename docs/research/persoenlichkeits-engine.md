# Persönlichkeits-Engine · Entwurf und Entscheidungsvorlage

Stand 30.11.2026. Auftrag des Maintainers: eine der bestmöglichen persönlichen Engines für Satz entwerfen. Sie soll aus dem eigenen Schreiben des Nutzers lernen (Wörter, Namen, Formulierungen, Deutsch und Englisch, Stil, Kontext je App und Feld, Wortfolgen), vollständig offline, damit Vorhersage und Korrektur spürbar persönlicher werden. Dieses Dokument ist **nur Entwurf und Entscheidungsvorlage**. Es ändert keinen Produktcode. Die Umsetzung beginnt erst nach dem „Go“ des Maintainers.

**Umsetzung:** Der Maintainer gab am 30.11.2026 das „Go“. Stufe 0 ist umgesetzt (`WordMemory`), Stufe 1 ebenfalls; was davon vom Entwurf abweicht, steht in den Abschnitten 10.1 und 10.2.

Nachweisstufen wie in [CONTRIBUTING.md](../../CONTRIBUTING.md): **G** Telefon · **E** Emulator · **R** Desktop-Replay · **K** kompiliert bzw. Code gelesen · **T** theoretisch · **U** ungeprüft.

## 1. Kurzfassung

- **Heute** lernt Satz Wörter über eine Regelliste (`Vault.observe`, `Vault.personal`): Ein Wort zählt nach zwei bis drei verschiedenen Tagen und steht dann vor allen allgemeinen Vorschlägen. Das Gelernte erreicht weder den Touch-Decoder noch die Bewertung aus Schritt E, gewählte Vorschläge werden nie gelernt, und bei 3.000 Zeilen ist Schluss. Im Replay bringt diese Regel **+1,4 %** gesparte Buchstaben und verliert bei der Vorhersage des nächsten Worts mehr Wörter, als sie gewinnt (R).
- **Drei Ansätze** sind ausgearbeitet: **A** zählt, was der Nutzer schreibt, und verrechnet die Zählwerte als Beobachtungen mit dem allgemeinen Modell (Häufigkeiten, eigene Wörter, Wortpaare, Satzanfänge, später Kontext je App). **B** speichert zu jedem Wort den inneren Zustand des Kontextmodells und ruft ähnliche Stellen ab. **C** trainiert das Kontextmodell auf dem Telefon nach.
- **Gemessen** (R) an 47 öffentlichen deutschen Schreibern mit je 20.000 Wörtern, die Kontrollhälfte mit 24 Schreibern einmal: gesparte Buchstaben allgemein 34,42 %, heutige Regel 34,89 %, **A 37,76 %**, **B 37,53 %**, A und B zusammen 37,91 %. A spart 8,2 % mehr Buchstaben als die heutige Regel und ist bei allen 24 Schreibern besser. Am Satzanfang, wo die Leiste heute leer bleibt, stimmt das erste Wort in 17 % der Fälle. Der Gewinn beginnt in den ersten 1.000 Wörtern und wächst bis 20.000 Wörter weiter. C ist nicht gemessen; die Literatur zeigt dafür kleine Gewinne bei hohen Kosten.
- **A und B sind gleich gut. A kostet nichts** (0 MB, kein Training, unter 6 MB Speicher), ist einsehbar, vergisst exakt und hängt an keinem Modell. B braucht gespeicherten Text, rund 13 MB je 100.000 Wörter und bringt zusammen mit A 0,15 Punkte.
- **Empfehlung:** A als Kern in sechs Stufen (Abschnitt 10), beginnend mit einem unsichtbaren Fundament, das Belege mit Herkunft sammelt und auf dem Telefon ohne Text mitzählt, was Persönliches bringt. B und C nicht jetzt.
- **Entschieden (Maintainer, 30.11.2026):** „A in Stufen, nur Zählwerte“ (Abschnitt 12). Satz führt kein Schreib-Tagebuch, B und C sind zurückgestellt. Alles Weitere, was freigabepflichtig ist (neue Datenarten, Vorschläge am Satzanfang, eigene Wörter an der Leertaste), kommt mit seiner Stufe. Die Umsetzung beginnt mit Stufe 0 nach seinem „Go“.
- **Grenzen:** Forenkommentare statt Chat, fehlerfreies Tippen, ein Python-Nachbau des allgemeinen Modells. Kontextprofile, Herkunftsgewichte und alles an der Leertaste sind Entwurf (T). Telefon und Emulator: nichts geprüft (U), es gibt keinen Produktcode.

## 2. Was Satz heute über den Nutzer lernt

Gelesen wurden `Vault`, `SatzIME`, `Predictor`, `SpaceCorrection`, `TouchDecoder`, `TouchModel` und `EditorMemory` auf dem Stand `8292a03` (0.6.9). Alle Aussagen dieses Abschnitts sind Stufe K, wenn nichts anderes dasteht.

### 2.1 Die Speicher

| Speicher | Inhalt | Entsteht aus | Wirkt auf | Grenze |
|---|---|---|---|---|
| Gelernte Wörter (`Vault.observe`) | je Wort bis zu drei Zeilen: das Wort allein, nach dem Vorwort, nach zwei Vorwörtern. Je Zeile letzter Tag, Zahl verschiedener Tage, ein Aktualitätswert | nur von Hand getippten Wörtern, die mit einem Leerzeichen aufeinander folgen | Leiste: steht **vor** den allgemeinen Vorschlägen (`Vault.personal`). Schutz vor Korrektur ab 3 Tagen (`keepsSpelling`). Ziel der Reparatur (`repair`) | 3.000 Zeilen insgesamt |
| Wörterbuch, Kürzel | vom Nutzer eingetragen | Eintrag in der App | Leiste, Schutz | keine |
| Eigene Korrekturen (`practice`) | Paare falsch → richtig | Der Nutzer bessert ein Wort selbst aus | Leertaste, ab 3 Tagen oder 3 Bestätigungen | 192 Paare |
| Abgelehnte Ersetzungen (`declined`, seit 0.6.8) | getipptes Wort, abgelehnter Ersatz, Tag, Anzahl | Rückgängig nach der Leertaste | Leertaste ruht 7 Tage, nach der zweiten Ablehnung dauerhaft | 256 Zeilen |
| Berührpunkte (`touchHistogram` → `TouchModel`, seit 0.6.7) | Zählwerte in 9×7 Feldern je Taste und Tastaturprofil | bestätigten Tipps | Touch-Decoder und Leertaste rechnen mit den persönlichen Tastenmitten | ab 100 Tipps |
| Textfeld (`EditorMemory`) | Wörter und Folgen des aktuellen Textfelds | Lesen des Felds | `scores[]`, also Leiste und Decoder | flüchtig, höchstens 1.024 Wörter, nichts wird gespeichert |

Dazu kommen Emoji-Verlauf, Zwischenablage-Einträge und die Aktivitätstage für die Statistik. Alles liegt in einer verschlüsselten Datei (`personal.v1`, AES-GCM, Schlüssel im Android Keystore). In Passwort-, E-Mail-, Webadress- und Zahlenfeldern, im Privatmodus und in Feldern mit `IME_FLAG_NO_PERSONALIZED_LEARNING` wird nichts gelernt (`SatzIME.secret`).

### 2.2 Sechs Lücken

1. **Regel statt Modell.** `Vault.personal` ist eine Liste mit Schwellen. Ein gelerntes Wort steht entweder vor allen allgemeinen Vorschlägen oder gar nicht in der Leiste. Wie oft der Nutzer es schreibt und wie gut es in den Satz passt, spielt nach der Schwelle kaum eine Rolle (Rang aus Kontexttiefe, Logarithmus der Tage und Aktualität).
2. **Das Gelernte erreicht den Rest der Engine nicht.** Persönliche Wörter gehen nicht in `Predictor.scores[]` ein. Der Touch-Decoder (schnelles, ungenaues Tippen) und die gemeinsame Bewertung aus Schritt E wissen deshalb nicht, welche Wörter der Nutzer oft schreibt. Wörter außerhalb des Lexikons kennt der Decoder überhaupt nicht (`TouchDecoder` indexiert nur Lexikonwörter mit Prior). Die Leertaste nutzt Persönliches nur als Schutz und über die Korrekturpaare.
3. **Langsam und klein.** Gezählt werden verschiedene Tage. Ein Wort ohne Kontext zählt ab dem dritten Tag, mit Kontext ab dem zweiten, wenn schon zwei Buchstaben getippt sind und der letzte Gebrauch höchstens zehn Tage zurückliegt. Jedes getippte Wort belegt bis zu drei Zeilen, bei 3.000 ist Schluss. Zum Vergleich (R, Abschnitt 7): Nach 20.000 Wörtern hat ein Schreiber im Mittel 4.600 verschiedene Wörter und 14.600 verschiedene Wortpaare benutzt.
4. **Blind für angenommene Vorschläge.** Gelernt wird nur, was von Hand getippt wurde. Ein Wort, das der Nutzer aus der Leiste wählt, wird nie beobachtet. Der Speicher erfährt so nichts über die häufigsten Wörter des Nutzers, und Wortfolgen reißen an jedem gewählten Vorschlag ab.
5. **Kein Kontext jenseits des Satzes.** Die App oder die Art des Felds (Chat, Mail, Suche, Notiz) wird beim Lernen nicht festgehalten. Am Satzanfang bleibt die Leiste leer, solange kein gelerntes Wort greift. Die Sprachmischung (wann Deutsch, wann Englisch) wird nicht gelernt.
6. **Der Speicher skaliert nicht.** `Vault` setzt 150 ms nach jeder Änderung die gesamte JSON-Datei neu zusammen (auf dem Hauptthread) und verschlüsselt und schreibt sie vollständig neu. Für 3.000 Zeilen reicht das. Für ein Gedächtnis mit Zehntausenden Einträgen braucht es einen eigenen Speicher.

### 2.3 Gemessen: was die heutige Regel bringt

Der Nachbau von `Vault.observe` und `Vault.personal` im Replay (R, Abschnitt 7) erhöht die gesparten Buchstaben von 34,42 % auf 34,89 %, wenn jedes Wort von Hand getippt worden wäre (der günstigste Fall für die Regel). Ohne die Grenze von 3.000 Zeilen sind es 35,24 %. Bei der Vorhersage des nächsten Worts vor dem ersten Buchstaben verliert die Regel mehr Wörter, als sie gewinnt (257 gewonnen, 275 verloren), weil ein gelerntes Wort einen besseren allgemeinen Vorschlag verdrängt. Das passt zum Replay aus 0.4.5 (`app/everyday/0.4.5.md`, 17 Schreiber, Emulator), in dem die Personalisierung nichts messbar verbesserte.

### 2.4 Was bleibt

Die Korrekturpaare, das Gedächtnis für abgelehnte Ersetzungen, der Schutz eigener Schreibweisen, die persönlichen Tastenmitten und alle Sperren für geschützte Felder sind gut und bleiben. Die neue Engine ersetzt nur das Lernen und Einordnen von Wörtern und Wortfolgen (`observe`, `personal`).

## 3. Stand der Technik

Was über das Personalisieren von Tastaturen veröffentlicht ist, in der Reihenfolge der Nützlichkeit für Satz. Zahlen stammen aus den verlinkten Arbeiten.

**Zählende Modelle (Cache-Modelle).** Fowler u. a. (Google, CHI 2015) mischten bei 45 Testschreibern die eigenen Worthäufigkeiten linear in das Sprachmodell einer Touch-Tastatur. Nach im Mittel 1.429 Wörtern Vorlauf sank die Wortfehlerrate von 5,7 % auf 4,6 %, die gesparten Tastendrücke stiegen von 42,1 % auf 45,7 %, der Anteil unbekannter Wörter fiel von 1,6 % auf 0,9 %, und falsche Korrekturen wurden seltener (0,70 % → 0,39 %). Ein Cache mit Vergessen war nicht besser. Drei Schreiber mit wenig Vorlauf wurden schlechter. Die Grundlagen sind älter: Häufigkeiten als Umgewichtung eines allgemeinen Modells (Kneser u. a. 1997), Zählwerte als Beobachtungen auf einem Vorwissen (MacKay und Peto 1995; Bacchiani und Roark 2003), exponentiell vergessende Caches (Clarkson und Robinson 1997). Adhikary und Vertanen (Interspeech 2023) fanden bei 44 Schreibern mit dem besten adaptiven Modell 9,9 % mehr gesparte Tastendrücke als mit dem statischen Modell.

**Gboard.** Der Decoder von Gboard (Ouyang u. a. 2017) führt neben dem Hauptmodell „dynamische Modelle“: die eigenen Wörter und Wortfolgen des Nutzers als N-Gramm-Zähler, die beim Dekodieren mitbewertet werden. Wörter außerhalb des Vokabulars kommen über ein Zeichenmodell hinein. Das föderierte Lernen von Gboard (Hard u. a. 2018) verbessert das gemeinsame Modell für alle und ist kein persönliches Lernen. Persönliches Nachtrainieren hat Google als Studie veröffentlicht (Wang u. a. 2019): Die Treffergenauigkeit stieg im Mittel von 0,166 auf 0,19, aber nur 47 % der Nutzer gewannen merklich, und ein persönliches Modell wurde nur behalten, wenn es auf zurückgehaltenem Text desselben Geräts besser war.

**Nachtrainieren auf dem Gerät.** Popov u. a. (Samsung, 2017) trainierten ein kleines neuronales Modell auf dem Telefon weiter und mischten allgemeine Sätze dazu, damit es das Allgemeine nicht verlernt. Auf dem Text des Nutzers stiegen die gesparten Tastendrücke von 49,7 % auf 58,3 %, auf allgemeinem Text fielen sie von 67,9 % auf 65,9 %. 20 KB Text brauchten rund 140 Sekunden Rechenzeit. Bahmani und Vertanen (NeurIPS 2026, 44 Schreiber, großes Sprachmodell) berichten, dass längerer Kontext viel bringt und das Anpassen der Gewichte nur wenig zusätzliche Tastendrücke spart.

**Abrufen statt Trainieren.** Der „continuous cache“ (Grave u. a. 2017) und kNN-LM (Khandelwal u. a. 2020) speichern zu jedem gesehenen Wort den inneren Zustand des Modells davor. Bei der Vorhersage stimmen die ähnlichsten gespeicherten Zustände für die Wörter, die auf sie folgten. Das passt ein Modell ohne Training an neue Texte an und brachte auf großen Textmengen deutliche Gewinne. Für persönliche Tastaturen mit wenigen Zehntausend Wörtern gibt es dazu keine veröffentlichte Messung.

**Freie Tastaturen.** AOSP LatinIME und HeliBoard führen ein Nutzer-Verlaufswörterbuch mit Wortpaaren und einer Vergessenskurve. FUTO Keyboard dokumentiert persönliche Vorschläge, automatisches Lernen von Wörtern und eine Sperrliste. Ein Nachtrainieren auf dem Tippverlauf ist dort nicht dokumentiert.

**Bekannte Fallen.** Ein System, das aus den eigenen Vorschlägen lernt, bestätigt sich selbst (Joachims u. a. 2017 für Ranglisten; in Satz Issue #48 für die Tastenmitten). Trainierte Modelle können seltene Eingaben wörtlich behalten (Carlini u. a. 2019), und Einzelnes lässt sich aus Gewichten nicht gezielt löschen.

**Folgerungen für Satz.**

- Der belegte, robuste Gewinn kommt aus Zählen und Mischen. Er stellt sich nach wenigen Tausend Wörtern ein und kostet weder Modellgröße noch Training.
- Nachtrainieren bringt im Mittel wenig mehr, braucht Schutz gegen Verschlechterung und gespeicherten Rohtext, und es ist nicht gezielt löschbar.
- Für das Abrufen fehlt die Evidenz bei kleinen persönlichen Textmengen. Deshalb misst Abschnitt 7 genau das.

## 4. Zielbild

Was „persönlich“ für den Nutzer beim Tippen heißen soll, als prüfbare Fähigkeiten:

1. **Eigene Wörter und Namen sofort.** Ein Name, ein Ort, ein Fachwort oder eine Abkürzung steht nach dem ersten Gebrauch in der Leiste, wird nach dem zweiten nicht mehr wegkorrigiert und wird auch bei ungenauem Tippen erkannt.
2. **Eigene Häufigkeiten.** Wörter, die der Nutzer oft schreibt, kommen früher. Wörter, die er nie benutzt, machen Platz. Das gilt auch für die Sprachmischung: Wer in einer App fast nur Deutsch schreibt, bekommt dort keine englischen Füllwörter.
3. **Eigene Wortfolgen und Satzanfänge.** Wendungen, Grußformeln, Adressen und typische Satzanfänge erscheinen als Fortsetzung, auch über mehrere Wörter.
4. **Kontext je App und Feld.** Chat, Mail, Suche und Notiz haben verschiedene Wörter, Sprachen und Schreibweisen (Groß- und Kleinschreibung, Emojis, Anrede).
5. **Eigene Fehler.** Welche Tasten der Nutzer verfehlt (`TouchModel`), welche Wörter er vertippt (Korrekturpaare) und welche Korrekturen er ablehnt, fließt in eine gemeinsame Entscheidung.
6. **Vergessen und Kontrolle.** Alles Gelernte ist einsehbar, einzeln löschbar, nach Zeitraum löschbar, pausierbar und abschaltbar. Vertipper verfestigen sich nicht.

Leitlinien für jeden Ansatz:

- **Ein Wahrscheinlichkeitsmodell an einer Stelle.** Persönliches Wissen fließt in `Predictor.scores[]`. Seit Schritt E lesen Leiste und Decoder-Reihung dieselbe Bewertung. Eine zweite Rangliste daneben entfällt.
- **Vorsicht nach Eingriffstiefe.** In der Leiste entscheidet der Nutzer selbst, dort darf die Engine früh und mutig sein. Automatische Ersetzungen an der Leertaste bleiben streng: Persönliches schützt zuerst und ersetzt erst nach eigener Messung und Freigabe.
- **Herkunft zählt.** Jede Beobachtung trägt, woher sie kommt (getippt, aus der Leiste gewählt, automatisch korrigiert, diktiert). Was die Tastatur selbst geschrieben hat, bestätigt sich nicht selbst.
- **Messbar auf dem Gerät.** Die Engine zählt lokal und ohne Text mit, wie oft das gemeinte Wort mit und ohne Persönliches in der Leiste gestanden hätte. Das ist die ehrliche Kennzahl für die App und der Nachweis auf dem Telefon für jede Stufe.

## 5. Gemeinsame Grundlage aller Ansätze

Die drei Ansätze unterscheiden sich darin, wie aus Beobachtungen Vorhersagen werden. Darunter liegt bei allen dieselbe Schicht.

### 5.1 Beobachtungen

Eine Beobachtung entsteht, wenn ein Wort im Text stehen bleibt (beim nächsten Wort, wie heute `commitPending`):

| Feld | Inhalt |
|---|---|
| Wort | Schreibweise wie im Text |
| Vorwörter | bis zu zwei Wörter desselben Satzes, „Satzanfang“ als eigenes Zeichen |
| Herkunft | von Hand getippt · aus der Leiste gewählt (mit oder ohne getippte Buchstaben) · automatisch korrigiert und stehen gelassen · Korrektur zurückgenommen · diktiert |
| Kontextklasse | Art des Felds (Chat, Mail, Suche, Notiz, Sonstiges) und App |
| Tag | wie heute `Vault.day()` |

Gelernt wird wie heute nicht in Passwortfeldern und anderen geschützten Feldern, nicht im Privatmodus und nicht bei ausgeschaltetem Lernen. Eingefügter Text (Zwischenablage) ist nicht vom Nutzer geschrieben und wird nicht gelernt.

### 5.2 Wie stark eine Beobachtung zählt

| Signal | Bedeutung | Startgewicht (T) | Heute |
|---|---|---|---|
| Wort getippt und stehen gelassen | Der Nutzer wollte dieses Wort | 1 | gelernt, nach Tagen |
| Vorschlag nach getippten Buchstaben gewählt | Der Nutzer wollte dieses Wort, die Leiste hat nur abgekürzt | 1 | nicht gelernt |
| Vorhersage ohne Buchstaben gewählt | Beleg, aber von der Leiste begünstigt | 0,5 | nicht gelernt |
| Automatische Korrektur stehen gelassen | Der Nutzer hat nicht widersprochen | 0,25, nie für neue Wörter | nicht gelernt |
| Automatische Korrektur zurückgenommen | starker Beleg für das Getippte, gegen den Ersatz | 1 für das Getippte | `declined` |
| Wort selbst ausgebessert | das erste Wort war ein Vertipper | 0 für den Vertipper, Paar falsch → richtig | `practice` |
| Diktiertes Wort | Wortwahl ja, Schreibweise unsicher | 0,5, nie für neue Wörter | nicht gelernt |
| Persönlicher Vorschlag mehrfach gezeigt und übergangen | Gegenbeleg | Abwertung | teilweise |

Die Gewichte sind Startwerte. Sie werden in der Umsetzung nicht auf einem Testsatz abgestimmt, sondern auf dem Gerät über die Zähler aus 5.4 geprüft.

**Gegen Selbstbestätigung** (die Klasse von Issue #48): Automatisch Eingesetztes zählt nie voll und legt nie ein neues Wort an. Ein Wort außerhalb des Lexikons gilt erst als eigenes Wort, wenn der Nutzer es zweimal von Hand getippt und stehen gelassen hat. Ausnahme seit 09.12.2026 (Freigabe des Maintainers): ein Wort nur fürs Wischen (`SwipeExtra`), das zweimal in der Leiste gewählt wurde (docs/research/swipe-gemischt-lernen.md). Liegt es einen Tippfehler neben einem viel häufigeren Wort und wurde es schon einmal ausgebessert, bleibt es in Quarantäne.

### 5.3 Speicher

Ein eigener, verschlüsselter Binärspeicher neben `personal.v1`, mit demselben Schlüssel im Keystore: Änderungen werden als kleine verschlüsselte Blöcke angehängt und gelegentlich verdichtet, geschrieben wird beim Verlassen eines Felds und nicht auf dem Hauptthread. Ein Absturz kostet höchstens die Beobachtungen des letzten Felds. `Vault` behält alles, was nicht Wort- und Folgenlernen ist.

### 5.4 Messen auf dem Gerät, ohne Text

Für jedes fertige Wort rechnet die Engine nach, ob es vor dem ersten, nach dem ersten und nach dem zweiten Buchstaben unter den ersten drei Plätzen gestanden hätte, einmal mit und einmal ohne Persönliches. Gespeichert werden nur Zähler je Tag (beide, nur allgemein, nur persönlich, keines). Daraus entstehen:

- die Kennzahl für die App („Dein Wort stand in den letzten 7 Tagen bei x % schon nach zwei Buchstaben in der Leiste, ohne Gelerntes wären es y %“), mit Zeitraum und Stichprobe, wie es das Designsystem verlangt,
- der Nachweis der Stufe G für jede Ausbaustufe, ohne dass ein Text das Gerät verlässt,
- ein Probelauf für neue Bausteine: Sie rechnen zuerst nur in den Zählern mit und werden eingeschaltet, wenn sie dort gewinnen.

### 5.5 Kontrolle

Abschaltbar und löschbar wie heute. Neu: einzelnes Wort vergessen (mit allen Folgen, in denen es vorkommt), Zeitraum vergessen („letzte Stunde“, „heute“), Wort sperren („nie vorschlagen“), Lernen je App ausschalten. Die Ansicht des Gelernten bleibt zurückhaltend und kommt hinter die spätere Biometrie-Sperre (`BiometricPrompt` gibt es ab API 28 im Framework, ohne neue Abhängigkeit).

## 6. Drei Ansätze

### A · Zählendes Gedächtnis

**Idee.** Die Engine zählt, was der Nutzer schreibt, und behandelt die Zählwerte als Beobachtungen auf dem Vorwissen des allgemeinen Modells. Je mehr sie gesehen hat, desto mehr zählt das Eigene. Solange sie wenig gesehen hat, bleibt die Vorhersage die allgemeine. Es gibt keine Schwelle, an der ein Wort plötzlich nach vorn springt.

**Rechnung.** `s(w)` ist die heutige Bewertung des Worts `w` im Satz (`Predictor.scores[]`). Vier Schritte, in dieser Reihenfolge:

1. **Eigene Häufigkeiten.** Der Nutzer hat `w` bisher `c(w)`-mal geschrieben, insgesamt `C` Wörter. Das allgemeine Lexikon erwartet `C·U(w)` (`U` = Lexikon-Prior). Jedes Lexikonwort bekommt den Faktor `((c(w) + a) / (C·U(w) + a))^β`. Ein oft benutztes Wort steigt, ein erwartetes, aber nie benutztes fällt, ein seltenes ungenutztes bleibt. Das lernt nebenbei die Sprachmischung: Bei jemandem, der nur Deutsch schreibt, fallen „the“ und „and“ von selbst.
2. **Eigene Wörter außerhalb des Lexikons.** Sie bekommen ihren eigenen Anteil `c(w) / (C + 1500)`, sobald sie zweimal vorkamen.
3. **Eigene Wortpaare und Satzanfänge.** Nach dem Vorwort `v` (oder am Satzanfang) wurde `w` bisher `c(v,w)`-mal geschrieben, `v` insgesamt `c(v)`-mal: `p(w) = max(c(v,w) − D, 0) / (c(v) + μ) + Rest · p_bisher(w)`. `μ` ist das Vertrauen in das Bisherige, `D` zieht von jedem Paar etwas ab, damit ein einzelnes Vorkommen wenig zählt.
4. **Kurzer Horizont.** Was in den letzten paar Tausend Wörtern vorkam, bekommt einen kleinen zusätzlichen Anteil `ρ`, auch Wörter, die erst einmal vorkamen.

Auf der Abstimmhälfte gewählt (Abschnitt 7): `a = 0,3`, `β = 1`, `μ = 30`, `D = 0,9`, `ρ = 0,05` mit Halbwertszeit 5.000 Wörter. Eigene Folgen aus drei Wörtern und ein Vergessen der Langzeit-Zählwerte brachten in der Messung nichts und entfallen zunächst.

**Kontextprofile (Stufe 3, ungemessen).** Dieselbe Rechnung eine Ebene tiefer: Zählwerte je Kontextklasse (Chat, Mail, Suche, Notiz) und je häufig benutzter App sind Beobachtungen auf dem persönlichen Gesamtmodell. Dazu wenige Kennwerte je App: Anteil Deutsch und Englisch, Kleinschreibung am Satzanfang, Emoji-Häufigkeit, Anrede. Dafür gibt es keinen öffentlichen Datensatz mit derselben Person in mehreren Apps. Der Nachweis kommt über die Zähler aus 5.4 auf dem Telefon.

**Selbst einstellende Gewichte (geprüft, verworfen).** Die Konstanten oben stammen von Forenschreibern. Naheliegend wäre, dass die Engine je Baustein mehrere Stärken parallel mitzählt und die nimmt, die auf dem eigenen Text des Nutzers am besten vorhergesagt hätte. Abschnitt 7.6 zeigt, dass selbst die im Nachhinein beste Stärke je Schreiber fast nichts bringt. Feste Konstanten genügen.

**Wo es wirkt.**

- *Leiste und Decoder:* Die Schritte 1 bis 4 laufen am Ende von `Predictor.context()`. Seit Schritt E wirkt alles, was dort ein Wort anhebt, auf die Fortsetzungen und auf die Reihung der Decoder-Kandidaten. Die Sonderstellung „Gelerntes zuerst“ aus `Vault.personal` entfällt. Eingetragene Wörter und Kürzel behalten ihren festen Platz.
- *Eigene Wörter im Decoder:* Wörter außerhalb des Lexikons werden Kandidaten des Touch-Decoders, damit auch ein ungenau getippter Name erkannt wird.
- *Leertaste, Schutz:* Ein eigenes Wort wird nach dem zweiten getippten Vorkommen nicht mehr ersetzt (heute nach drei Tagen). Das verringert Eingriffe.
- *Leertaste, Ersetzen:* Eigene Wörter als Ziel einer automatischen Korrektur und persönliche Häufigkeit als Merkmal in `SpaceGate` sind ein neuer automatischer Eingriff. Das kommt als eigene Stufe mit neu kalibriertem Gate, eigener Messung der falschen Ersetzungen und Freigabe des Maintainers.

**Daten.** Wörter mit Zählwerten je Herkunft und Kontextklasse, Wortpaare mit Zählwert, Kennwerte je App, Zähler aus 5.4. Kein zusammenhängender Text. Ein Wortpaar ist das längste gespeicherte Textstück.

**Stärken.** Kein neues Modell, 0 MB in der APK. Jede Vorhersage lässt sich erklären („du hast X nach Y 12-mal geschrieben“). Ein Wort vergessen heißt Zeilen löschen und wirkt sofort und vollständig. Unabhängig vom Kontextmodell: Ein neues `context.onnx` oder Lexikon ändert das Gedächtnis nicht. Wirkt nach wenigen Hundert Wörtern.

**Schwächen.** Versteht keine Ähnlichkeit: „Bin gleich da“ hilft nicht bei „Bin sofort da“. Wortpaare sind bei 20.000 Wörtern noch dünn besetzt (auf 20.000 Wörter kommen im Mittel 14.600 verschiedene Paare). Das Herabstufen ungenutzter Wörter kostet einzelne allgemeine Vorschläge (Spalte „verloren“ in Abschnitt 7).

### B · Abruf-Gedächtnis

**Idee.** Das neuronale Kontextmodell rechnet vor jedem Wort ohnehin einen inneren Zustand aus dem Satz (128 Zahlen). B speichert zu jedem geschriebenen Wort diesen Zustand zusammen mit dem Wort. Bei der Vorhersage sucht es die gespeicherten Zustände, die dem jetzigen am ähnlichsten sind, und lässt sie für die Wörter stimmen, die damals folgten (continuous cache, kNN-LM). Ähnliche Sätze helfen sich so gegenseitig, auch wenn die Wörter davor nicht dieselben sind.

**Rechnung.** Ähnlichkeit = Kosinus der Zustände. Die `k` ähnlichsten stimmen mit Gewicht `exp(θ·(Ähnlichkeit − 1))`, die Stimmen sind Beobachtungen auf dem Bisherigen mit Vertrauen `μ_B` (wie in A, Schritt 3). Gewählt für B allein: `θ = 15`, `μ_B = 25`, `k = 4.096`. Mehr Nachbarn waren durchweg besser. Zusammen mit A (Raster `combine`) gelten `k = 1.024` und `μ_B = 100`.

**Was es braucht.**

- `context.onnx` mit dem Zustand als zweiter Ausgabe. Die Gewichte bleiben gleich, die Datei ändert sich.
- Je gelerntem Wort 128 Zahlen. Als 8-Bit-Werte sind das rund 13 MB für 100.000 Wörter, im Arbeitsspeicher und auf der Platte (T). Bei geschätzt mehreren Hunderttausend Wörtern im Jahr braucht es eine Obergrenze oder eine Verdichtung (ungemessen).
- Je Wort einen Vergleich mit allen gespeicherten Zuständen: bei 100.000 Einträgen rund 13 Millionen Multiplikationen, geschätzt 5 bis 15 ms auf einem Telefonkern (T).
- **Gespeicherten Text.** Die Zustände gehören zu genau einem Kontextmodell. Wird das Modell ausgetauscht (Ansatz B aus Schritt E steht aus), sind alle Zustände wertlos und müssen aus dem geschriebenen Text neu gerechnet werden. Ohne Schreib-Tagebuch verliert B bei jedem Modellwechsel sein Gedächtnis.

**Stärken.** Nutzt Bedeutung und Satzbau, nicht nur gleiche Wörter. In der Messung die beste Vorhersage des nächsten Worts und die wenigsten verlorenen Vorschläge. Kein Training, lernt sofort.

**Schwächen.** Speicher und Rechenzeit wachsen mit jedem Wort. An das Kontextmodell gebunden. Ein Zustand lässt sich nicht lesen: Die App kann nicht zeigen, was gelernt wurde, nur welche Wörter folgten. Ein Wort zu vergessen löscht dessen Einträge, aber die Zustände der Nachbarwörter wurden mit ihm berechnet. Das Kontextmodell kennt nur 16.382 Wörter, alle anderen (also gerade Namen) sieht es nur als Endung.

### C · Trainiertes persönliches Modell

**Idee.** Das Kontextmodell selbst wird auf dem Telefon mit dem Text des Nutzers weitertrainiert, nachts am Ladegerät. Entweder kleine Zusatzgewichte (Adapter, LoRA; Hu u. a. 2021) oder die letzten Schichten. Dazu allgemeine Sätze als Gegengewicht (Popov u. a. 2017) und eine Prüfung auf zurückgehaltenem eigenem Text, ob das neue Modell wirklich besser ist (Wang u. a. 2019).

**Was es braucht.**

- Ein Schreib-Tagebuch mit Rohtext als Trainingsmaterial.
- Eine Trainingslaufzeit auf dem Gerät. ONNX Runtime kann trainieren, aber nur mit einer eigenen, größeren Bibliothek (Größe ungeprüft, U). Die Alternative ist handgeschriebene Rückwärtsrechnung in Java für wenige Schichten.
- Das Modell in voller Genauigkeit (4,8 Millionen Gewichte, rund 19 MB als Gleitkomma) statt der heutigen 8-Bit-Fassung, dazu ein allgemeiner Satzvorrat in der APK.
- Rechenzeit im Minutenbereich je Trainingslauf (Popov: 140 Sekunden für 20 KB auf einem Telefon von 2017), also nur am Ladegerät.

**Stärken.** Kann als einziger Ansatz Stil und Satzbau über lange Abstände lernen. Die Vorhersage kostet danach nicht mehr als heute.

**Schwächen.** Die einfachste Form des Nachtrainierens, nur die Ausgabe-Gewichtung je Wort anzupassen, ist rechnerisch Schritt 1 von Ansatz A, nur langsamer. Der Mehrwert von C liegt also allein in dem, was Zählen nicht kann. Dafür zeigt die Literatur kleine Gewinne bei den gesparten Tastendrücken, und ein Teil der Nutzer wird ohne Schutzprüfung schlechter. Das Kontextmodell kennt 16.382 Wörter. Eigene Namen und Wörter kann C nicht lernen, dafür bräuchte es ohnehin das Lexikon aus A. Einzelnes lässt sich nicht löschen, nur alles. Was gelernt wurde, ist nicht einsehbar. Jedes neue Kontextmodell beginnt von vorn. **In diesem Dokument nicht gemessen:** Das Training braucht die Gleitkomma-Gewichte, die nur im lokalen Cache auf dem Windows-PC liegen.

## 7. Prototyp-Messung (R)

Die Messung soll zwei Fragen entscheiden: Lohnt ein Wahrscheinlichkeitsmodell gegenüber der heutigen Regel? Und bringt das Abruf-Gedächtnis (B) genug mehr als das Zählen (A), um seine Kosten zu rechtfertigen?

### 7.1 Aufbau

- **Skript:** `app/everyday/personal_bench.py`. Kein Produktcode.
- **Daten:** One Million Posts Corpus (Schabus, Skowron, Trapp, SIGIR 2017), Leserkommentare einer österreichischen Nachrichtenseite, vor allem aus 2015 und 2016, CC BY-NC-SA 4.0. Der Korpus wird nur zum Zählen gelesen und liegt im lokalen Cache. Kein Text daraus steht im Repository, die Ergebnisdateien enthalten nur Zählwerte. Benutzt werden Schreiber mit mindestens 20.000 Wörtern, ohne Redaktionskonten, je Schreiber die ersten 20.000 Wörter in zeitlicher Reihenfolge (im Median rund 550 Kommentare an 111 verschiedenen Tagen, `tune` 99, `check` 120).
- **Aufteilung nach Schreibern**, über einen Hash der Schreiber-ID: **dev9p** mit der Hälfte `tune` (23 Schreiber, zum Abstimmen) und der Hälfte `check` (24 Schreiber, zum Berichten). **test9p** (88 Kandidaten) ist für die Umsetzung zurückgehalten und ungelesen. Das Skript verweigert das Lesen ohne ausdrücklichen Schalter.
- **Ablauf:** Die Kommentare eines Schreibers werden in der Reihenfolge abgespielt, in der sie geschrieben wurden. Jeder 25. Kommentar (nach Hash) wird gemessen: Vor dem ersten und nach jedem Buchstaben eines Worts werden die drei Vorschläge abgefragt, fehlerfrei getippt, ohne Tipp-Positionen, ohne Groß- und Kleinschreibung. Nach jedem Kommentar lernen alle Varianten ihn. Eine Variante kennt also immer nur frühere Kommentare. Das aktuelle Textfeld sehen alle Varianten, wie die App über `EditorMemory`.
- **Allgemeines Modell und Baseline:** ein Python-Nachbau von `Predictor.context()` und `Predictor.suggest()` mit `lex.pack` und `context.onnx` des Stands `8292a03` (0.6.9). „Allgemein“ ist dieses Modell ohne Persönliches. „Heutige Regel“ ist der Nachbau von `Vault.observe` und `Vault.personal` mit den Tagen aus dem Korpus, unter der Annahme, dass jedes Wort von Hand getippt wurde.
- **Kennzahlen** wie in `context_bench.py`: gesparte Buchstaben (das Wort gilt als gewählt, sobald es unter den drei Vorschlägen steht), das gemeinte Wort unter den ersten drei vor dem ersten Buchstaben und nach 1, 2 und 3 Buchstaben, jeweils mit gewonnenen und verlorenen Wörtern gegenüber dem allgemeinen Modell.

### 7.2 Abstimmung auf `tune`

Regel für die Auswahl: Es gewinnt die Variante mit den meisten gesparten Buchstaben. Liegen mehrere innerhalb von 0,05 Punkten, gewinnt die mit den wenigsten verlorenen Wörtern nach zwei Buchstaben. Alle Läufe, gesparte Buchstaben in Prozent (allgemein 34,26, heutige Regel 34,89):

| Lauf | Variiert | Bereich | Gewählt |
|---|---|---|---|
| `unigram` | fester Cache nach Fowler, Gewicht 0,1 bis 0,4 | 35,92 bis 36,14 | Vergleichswert 0,3 |
| `unigram` | Häufigkeitsfaktor: `a` 0,1 · 0,3 · 1 · 3 und `β` 0,5 · 0,75 · 1 · 1,25 | 35,02 bis 36,11 | `a` 0,3, `β` 1 |
| `unigram` | eigene Wörter ab 1, 2 oder 3 Vorkommen | 36,11 · 36,32 · 36,35 | 2 |
| `unigram` | Nenner für eigene Wörter: 0 · 500 · 5.000 statt 1.500 | 36,06 bis 36,17 gegenüber 36,11 | bleibt 1.500 |
| `ngram` | eigene Wörter ab dem ersten Vorkommen mit Abschlag 0,5 · 0,75 · 0,9 | 36,23 bis 36,44 gegenüber 36,32 | nicht übernommen (Abweichung, siehe unten) |
| `ngram` | Wortpaare: `μ` 1 · 3 · 10 · 30 und `D` 0 · 0,5 | 36,78 bis 37,40 | weiter in `recall` |
| `ngram` | Dreierfolgen zusätzlich: `μ` 0,5 · 1,5 · 5 und `D` 0 · 0,5 | 37,28 bis 37,31 gegenüber 37,25 ohne | entfällt |
| `recall` | Wortpaare: `μ` 30 · 100 · 300 und `D` 0,5 · 0,75 · 0,9 | 37,34 bis 37,49 | `μ` 30, `D` 0,9 |
| `recall` | B allein: `θ` 5 · 15 · 45 und `μ_B` 1 · 5 · 25, 256 Nachbarn | 34,46 bis 36,60 | `θ` 15 |
| `recall` | B allein: 32 oder 1.024 Nachbarn | 35,58 · 36,77 | mehr ist besser |
| `combine` | A mit kurzem Horizont: Halbwertszeit 200 · 1.000 · 5.000 Wörter, `ρ` 0,05 · 0,15 | 37,54 bis 37,76 | 5.000, `ρ` 0,05 |
| `combine` | A mit Vergessen der Langzeit-Zählwerte: Halbwertszeit 5.000 · 20.000 Wörter | 37,11 · 37,31 gegenüber 37,49 ohne | entfällt |
| `combine` | B allein: 1.024 · 4.096 Nachbarn, `μ_B` 5 · 25 | 36,77 bis 37,40 | 4.096, `μ_B` 25 |
| `combine` | A und B zusammen: `θ` 15 · 45 und `μ_B` 5 · 25 · 100 | 37,05 bis 37,71 | `θ` 15, `μ_B` 100 |

Abweichungen von der Regel: Bei den eigenen Wörtern lagen die Schwellen 2 und 3 gleichauf, nach der Regel hätte 3 gewonnen. Gewählt ist 2, weil ein Name nach dem zweiten Gebrauch verfügbar sein soll. Eigene Wörter ab dem ersten Vorkommen mit Abschlag 0,9 lagen mit 36,44 % um 0,12 Punkte vor der gewählten Variante und hätten nach der Regel gewonnen. Sie wurden nicht übernommen, weil der kurze Horizont (Schritt 4) einmal benutzte Wörter ebenfalls anbietet; ob er den Abstand ganz ausgleicht, ist nicht gemessen. Davor lagen zwei verworfene Anläufe: Die erste Fassung des Häufigkeitsfaktors hatte keine Dämpfung und zerstörte die Vorhersage (52.948 der 236.369 Lexikonwörter haben den Prior 0, der Faktor wurde beliebig groß). Ein erster Lauf des Rasters `unigram` lief wegen eines Auswahlfehlers nur über 9 Schreiber und wurde wiederholt.

### 7.3 Ergebnis auf `check`

24 Schreiber, 19.914 gemessene Wörter mit 108.504 Buchstaben, einmal gemessen mit den Konstanten aus 7.2. In Klammern gewonnene / verlorene Wörter gegenüber „allgemein“. Die Werte der Abstimmhälfte stehen zum Vergleich in der letzten Spalte.

| Variante | Gesparte Buchstaben | Nächstes Wort in den ersten drei (von 18.232) | Erstes Wort eines Satzes (von 1.682) | Nach 2 Buchstaben (von 18.166) | Gesparte Buchstaben bei Wörtern außerhalb des Lexikons (von 8.841) | `tune` |
|---|---|---|---|---|---|---|
| allgemein (0.6.9 ohne Gelerntes) | 37.342 · 34,42 % | 3.055 · 16,76 % | 0 | 10.780 | 86 | 34,26 % |
| heutige Regel | 37.853 · 34,89 % | 3.037 | 0 | 10.933 (360 / 207) | 97 | 34,89 % |
| heutige Regel ohne die Grenze von 3.000 Zeilen | 38.235 · 35,24 % | 3.017 | 0 | 10.976 (408 / 212) | 151 | 35,18 % |
| fester Cache (Fowler u. a.) | 39.364 · 36,28 % | 3.085 | 0 | 11.283 (719 / 216) | 518 | 36,14 % |
| A, Schritt 1 und 2: Häufigkeiten, eigene Wörter | 39.516 · 36,42 % | 3.082 | 78 | 11.387 (938 / 331) | 331 | 36,32 % |
| A, Schritt 3 dazu: Wortpaare, Satzanfänge | 40.684 · 37,50 % | 3.187 | 284 | 11.611 (1.217 / 386) | 457 | 37,49 % |
| **A vollständig** (Schritt 4 dazu: kurzer Horizont) | **40.972 · 37,76 %** | 3.188 · 17,49 % | 285 · 16,9 % | 11.654 (1.285 / 411) | 624 | 37,76 % |
| **B allein** | **40.724 · 37,53 %** | 3.306 · 18,13 % | 290 · 17,2 % | 11.571 (1.099 / 308) | 560 | 37,40 % |
| A vollständig und B | 41.135 · 37,91 % | 3.223 · 17,68 % | 286 | 11.710 (1.383 / 453) | 646 | 37,84 % |

- **Gegenüber heute:** A vollständig spart 3.119 Buchstaben mehr als die heutige Regel (+8,2 %) und 3.630 mehr als das allgemeine Modell (+9,7 %). Die heutige Regel selbst bringt +1,4 %.
- **Vor dem ersten Buchstaben** (nächstes Wort und Satzanfang zusammen, von 19.914 Wörtern): A gewinnt 985 Wörter und verliert 567, B gewinnt 745 und verliert 204, die heutige Regel gewinnt 257 und verliert 275.
- **Satzanfang:** Heute bleibt die Leiste dort leer. A und B treffen das erste Wort in 17 % der Fälle.
- **A gegen B:** gleichauf bei den gesparten Buchstaben (37,76 % und 37,53 %). B sagt das nächste Wort besser vorher und verliert dabei deutlich weniger. A ist nach den ersten Buchstaben besser und bei eigenen Wörtern.
- **A und B zusammen:** +0,15 Punkte gegenüber A allein, mit `k = 1.024` und `μ_B = 100` (Raster `combine`), nicht mit den Werten von B allein.
- **Satzanfang eingeschlossen:** Alle Varianten von A und B zeigen am Satzanfang Vorschläge, die die App erst mit Stufe 2 bekommt. Ohne sie sind es auf `tune` 0,07 Punkte weniger für Schritt 1 und 2 (36,32 → 36,25 %), 0,22 für A vollständig und 0,23 für B (Ablation im Review von PR #51). Die Erwartung für Stufe 1 in Abschnitt 10 ist um diesen Teil zu hoch.

### 7.4 Wie schnell es lernt

Gesparte Buchstaben auf `check` nach der Menge des schon Gelernten:

| Gelernt | Gemessene Wörter | allgemein | heutige Regel | A vollständig | B allein | A und B |
|---|---|---|---|---|---|---|
| unter 1.000 Wörter | 431 | 34,84 % | 34,80 % | 36,45 % | 36,04 % | 36,45 % |
| 1.000 bis 3.000 | 1.930 | 35,62 % | 35,67 % | 37,62 % | 37,42 % | 37,72 % |
| 3.000 bis 10.000 | 7.168 | 34,62 % | 34,84 % | 37,62 % | 37,45 % | 37,85 % |
| 10.000 bis 20.000 | 10.385 | 34,03 % | 34,78 % | 37,94 % | 37,67 % | 38,05 % |

Der Abstand von A zum allgemeinen Modell wächst von +1,6 Punkten in den ersten 1.000 Wörtern auf +3,9 Punkte bei 10.000 bis 20.000 Wörtern und ist dort noch nicht abgeflacht. Längere Verläufe gibt der Korpus kaum her (rund 8 Schreiber in dev9p mit mindestens 50.000 Wörtern), deshalb ist ungemessen, wo die Kurve endet.

### 7.5 Je Schreiber

Auf `check` sparen A vollständig und B bei allen 24 Schreibern mehr Buchstaben als das allgemeine Modell (A: +1,4 bis +5,1 Punkte, Median +3,3) und als die heutige Regel. Die heutige Regel ist bei 6 von 24 Schreibern schlechter als das allgemeine Modell. Bei der Vorhersage des nächsten Worts allein ist A bei 7 von 24 Schreibern schlechter als das allgemeine Modell (bis −3,7 Punkte), B bei einem. A ist bei 14 von 24 Schreibern besser als B.

### 7.6 Lohnen sich Gewichte, die sich je Person einstellen?

Obergrenze auf `tune`: Für jeden Schreiber wird im Nachhinein die beste Variante des Rasters genommen, statt einer für alle. Beim Häufigkeitsfaktor (16 Varianten) steigen die gesparten Buchstaben damit von 36,11 % auf 36,23 %, bei den Wortpaaren (8 Varianten) von 37,40 % auf 37,43 %. Ein Verfahren, das die Stärke während des Schreibens wählen muss, läge darunter. Der Aufwand lohnt nicht.

Ein Nebenbefund für die Umsetzung: Für die Vorhersage vor dem ersten Buchstaben war ein schwächerer Häufigkeitsfaktor besser (`a` 3 statt 0,3: 17,41 % statt 16,83 % auf `tune`, nur Häufigkeiten). Getrennte Stärken für Vorhersage und Vervollständigung könnten den Rückstand von A auf B beim nächsten Wort verkleinern. Das ist auf dev9p zu prüfen und hier nicht gemessen.

### 7.7 Was die Messung nicht zeigt

- **Forenkommentare sind kein Chat.** Sie sind länger, förmlicher und fast nur Deutsch. In kurzen Chatnachrichten wiederholen sich Wendungen häufiger, das spricht eher für größere Gewinne (T). Englisch, Sprachwechsel, Apps und Felder kommen im Korpus nicht vor.
- **Fehlerfreies Tippen.** Es gibt keine Tipp-Positionen und keine Tippfehler. Was Persönliches bei ungenauem Tippen und an der Leertaste bringt, ist ungemessen.
- **Nachbau statt App.** Das allgemeine Modell ist ein Python-Nachbau und nicht bitgleich gegen die Java-Klassen geprüft. Zur Plausibilität: Er trifft das nächste Wort in 16,8 % der Fälle, `context_bench.py` misst mit den Java-Klassen 15 % auf deutschen Nachrichten. Alle Varianten teilen denselben Nachbau, die Vergleiche untereinander sind davon nicht berührt.
- **Die heutige Regel im besten Fall.** Der Nachbau nimmt an, dass jedes Wort getippt wurde. In der App lernt die Regel aus gewählten Vorschlägen nichts, sie steht dort also eher schlechter da.
- **Herkunftsgewichte, Kontextprofile, Schutz und Ersetzen an der Leertaste** sind Entwurf (T) und nicht gemessen.
- **C ist nicht gemessen.**
- **Rechenzeit.** Der Nachbau rechnet mit numpy. Seine Zeiten sagen nichts über Java auf dem Telefon.

## 8. Vergleich

| | A · Zählen | B · Abrufen | C · Trainieren |
|---|---|---|---|
| Gesparte Buchstaben (R, `check`; allgemein 34,42 %, heute 34,89 %) | 37,76 % | 37,53 %, mit A zusammen 37,91 % | nicht gemessen. Literatur: kleine Gewinne über Zählen hinaus |
| Nächstes Wort in den ersten drei (R; allgemein 16,76 %) | 17,49 % | 18,13 % | nicht gemessen. Wang u. a.: Genauigkeit 0,166 → 0,19 |
| Schreiber, die verlieren (R) | 0 von 24 | 0 von 24 | Literatur: ein Teil, ohne Schutzprüfung |
| Wirkt ab (R) | sofort, +1,6 Punkte schon in den ersten 1.000 Wörtern | rund 200 Wörtern, +1,2 Punkte in den ersten 1.000 | dem ersten Trainingslauf, nach Tagen (T) |
| Eigene Namen und Wörter | ja | nur mit dem Lexikon aus A | nein, Vokabular fest |
| APK | 0 MB | 0 MB, `context.onnx` neu exportiert | Trainingsbibliothek und Modell in voller Genauigkeit, mindestens 19 MB (U) |
| Speicher nach einem Jahr (T) | unter 6 MB | 13 MB je 100.000 Wörter | Zusatzgewichte wenige MB, dazu Tagebuch |
| Rechenzeit je Wort (T) | ein weiterer Durchlauf über das Lexikon, unter 1 ms | 5 bis 15 ms bei 100.000 Einträgen | wie heute. Training Minuten, am Ladegerät |
| Akku (T) | nicht merklich | gering | Training nur am Ladegerät |
| Was gespeichert wird | Zählwerte, Wortpaare | Zustände und Schreib-Tagebuch | Schreib-Tagebuch |
| Einsehbar | ja, Wort für Wort | nur die Folgewörter | nein |
| Einzelnes vergessen | exakt und sofort | näherungsweise | nein, nur alles |
| Übersteht ein neues Kontextmodell | ja | nur mit Tagebuch | nein |
| Aufwand | mittel, in Stufen lieferbar | mittel, dazu Modell-Export und Tagebuch | hoch |

Die Speicherangabe für A ist aus den Größen bei 20.000 Wörtern hochgerechnet (im Mittel 4.600 Wörter und 14.600 Wortpaare je Schreiber, R) auf mehrere Hunderttausend Wörter im Jahr mit Obergrenzen von 40.000 Wörtern und 250.000 Paaren (T).

**Ergebnis des Vergleichs.** A und B sind in der Qualität gleichauf. A kostet nichts, ist einsehbar, löscht exakt und hängt an keinem Modell. B braucht gespeicherten Text, mehr Speicher und Rechenzeit und bringt zusammen mit A 0,15 Punkte. C verspricht nach der Literatur wenig mehr und hat die höchsten Kosten und Risiken. Das spricht für A als Kern.

## 9. Risiken und Gegenmittel

| Risiko | Wo es auftritt | Gegenmittel |
|---|---|---|
| **Selbstbestätigung** (wie Issue #48): Die Tastatur lernt aus dem, was sie selbst eingesetzt hat | alle Ansätze | Herkunft je Beobachtung (5.2). Automatisch Eingesetztes zählt ein Viertel und legt kein neues Wort an. Vorhersagen ohne getippten Buchstaben zählen halb. Die Zähler aus 5.4 vergleichen immer gegen das allgemeine Modell, nicht gegen den eigenen Vortag |
| **Vertipper werden gelernt** | eigene Wörter außerhalb des Lexikons | Zwei getippte Vorkommen vor dem Schutz. Quarantäne für Wörter, die einen Tippfehler neben einem viel häufigeren liegen und schon einmal ausgebessert wurden. Ausgebesserte Wörter zählen nicht. In der Messung stehen im Median 622 von rund 4.600 verschiedenen Wörtern eines Schreibers nicht im Lexikon (Mittel 643), aber nur 55 davon kamen mindestens zweimal vor (Mittel 63) |
| **Falsche Ersetzungen** | Leertaste | Persönliches schützt zuerst nur. Ersetzen mit eigenen Wörtern erst als eigene Stufe mit neu kalibriertem `SpaceGate`, Messung der falschen Ersetzungen auf frischem Held-out und Freigabe |
| **Verlorene allgemeine Vorschläge** | Leiste | In jeder Messung gewonnene und verlorene Wörter getrennt berichten. Abnahmegrenze je Stufe (Abschnitt 11). Eingetragene Wörter behalten ihren Platz |
| **Gewohnheiten ändern sich** | Zählwerte | Kurzer Horizont neben dem Langzeit-Zählwert. Zeitraum vergessen. Ein Vergessen der Langzeit-Zählwerte war in der Messung schlechter und bleibt aus, bis echte Daten etwas anderes zeigen |
| **Privates erscheint in der Leiste**, wenn jemand zusieht oder das Telefon in fremder Hand ist | alle | Nichts aus geschützten Feldern und dem Privatmodus. Lernen je App abschaltbar. Wort sperren. Wörter außerhalb des Lexikons erst nach getippten Buchstaben anbieten, nie als Vorhersage ohne Buchstaben in einer anderen App als der, in der sie gelernt wurden (T, als Startregel) |
| **Zugriff auf das Gelernte** | Speicher | Verschlüsselt mit dem Keystore-Schlüssel, nicht im Backup, nichts im Log. Ansicht hinter der späteren Biometrie-Sperre. Für ein Schreib-Tagebuch zusätzlich ein Schlüssel, der nur bei entsperrtem Gerät nutzbar ist |
| **Datenverlust** bei Gerätewechsel oder Neuinstallation | alle | Verschlüsselter Export und Import als Datei, vom Nutzer ausgelöst. Kein Cloud-Backup |
| **Latenz und Speicher** | B und C stärker als A | Feste Obergrenzen je Speicher, Messung p95 je Stufe auf Desktop und Emulator, Rechnen außerhalb des Tastendrucks (die Vorhersage läuft schon heute auf einem eigenen Thread) |
| **Modellwechsel löscht das Gedächtnis** | B und C | Nur mit Schreib-Tagebuch lösbar. A ist nicht betroffen |
| **Überanpassung an die Messdaten** | Entwurf | Konstanten nur auf der Abstimmhälfte gewählt, Kontrollhälfte einmal berichtet, test9p ungelesen für die Umsetzung. Forenkommentare sind kein Chat: Die Zähler auf dem Telefon sind der eigentliche Nachweis |

## 10. Empfohlener Weg

**A als Kern, in Stufen. B und C nicht jetzt.** Jede Stufe ist ein eigener PR mit eigener Messung und kann für sich veröffentlicht werden. Die erwarteten Gewinne sind die Werte von `check` (R) und gelten für fehlerfreies Tippen deutscher Forentexte.

| Stufe | Inhalt | Sichtbar für den Nutzer | Erwartung | Freigabe nötig für |
|---|---|---|---|---|
| **0 · Fundament** | Beobachtungen mit Herkunft (5.1, 5.2), eigener Speicher (5.3), Übernahme der heute gelernten Wörter, Zähler aus 5.4. Lernt ab jetzt auch aus gewählten Vorschlägen | nichts. Die Leiste liefert im Replay dieselben Vorschläge wie vorher | Das Telefon sammelt ab hier Belege, Stufe 1 startet nicht kalt, und die Zähler liefern den Vorher-Wert | neue Datenarten: Zählwerte je Herkunft, Kontextklasse und App, Tageszähler ohne Text (Eintrag in [docs/PRIVACY.md](../PRIVACY.md)) |
| **1 · Eigene Häufigkeiten und Wörter** | Schritte 1, 2 und 4 in `Predictor.context()`. „Gelerntes zuerst“ entfällt. Eigene Wörter nach dem ersten Gebrauch in der Leiste, nach dem zweiten vor Korrektur geschützt | eigene Wörter und Namen kommen früher und ohne Wartetage, ungenutzte allgemeine Wörter seltener | +2,0 Punkte gesparte Buchstaben gegenüber dem allgemeinen Modell, +1,5 gegenüber heute. Darin stecken Vorschläge am Satzanfang, die erst Stufe 2 bringt; ohne sie rund 0,1 Punkte weniger, und Schritt 4 ist nur zusammen mit Schritt 3 gemessen | nichts |
| **2 · Wortfolgen und Satzanfänge** | Schritt 3. Vorschläge am Satzanfang. Mehrwort-Wendungen aus Ketten sicherer Paare | die Leiste ist am Satzanfang nicht mehr leer, Wendungen erscheinen als Fortsetzung | zusammen +3,3 Punkte, erstes Wort eines Satzes in 17 % der Fälle | Vorschläge am Satzanfang (Verhalten der Leiste) |
| **3 · Kontextprofile** | Zählwerte je Feldart und App, Sprachmischung, Schreibweisen | andere Vorschläge im Chat als in der Mail, kein Englisch, wo der Nutzer Deutsch schreibt | ungemessen. Läuft zuerst zwei Wochen nur in den Zählern mit und wird eingeschaltet, wenn sie einen Gewinn zeigen | nichts |
| **4 · Ungenaues Tippen und Leertaste** | Eigene Wörter als Kandidaten im Touch-Decoder. Persönliche Häufigkeit als Merkmal in `SpaceGate`, eigene Wörter als Ziel einer Ersetzung, Gate neu kalibriert | ein ungenau getippter Name wird erkannt und an der Leertaste richtiggestellt | ungemessen | neuer automatischer Eingriff |
| **5 · Gelerntes in der App** | Ansicht, Wort vergessen, Zeitraum vergessen, Wort sperren, Lernen je App, Export und Import, die Kennzahl aus 5.4. Nach dem Designsystem mit `Kit` und `Charts`, Daten über `Insights.Source` | ein Bereich „Gelerntes“, später hinter der Biometrie-Sperre | keine Messgröße | Design-Review, falls neue Komponenten nötig sind |

Pausieren, alles löschen und einzelne Wörter vergessen gibt es schon heute und bleibt in jeder Stufe erhalten. Stufe 5 kann vorgezogen werden.

### 10.1 Stufe 0, wie umgesetzt

`WordMemory` (neu), angebunden in `SatzIME` und `Vault`. Es zählt nur und wirkt auf nichts: `Predictor`, `SpaceCorrection`, `SpaceGate`, `Vault.personal`, die Leiste und die Leertaste sind unverändert.

- **Was gezählt wird:** je Wort (normalisiert) die Beobachtungen nach Herkunft (getippt, nach Buchstaben gewählt, ohne Buchstaben gewählt, von der Leertaste korrigiert und stehen gelassen, nach Rückgängig wieder das Getippte) und nach Feldart (Chat, Mail, Suche, Notiz, Sonstiges, aus Eingabetyp und Aktion des Felds), wie oft es mitten im Satz groß geschrieben wurde und eine Schreibweise mit inneren Großbuchstaben („iPhone“). Je Wortpaar im selben Satz zwei Zähler (getippt oder nach Buchstaben gewählt · vorhergesagt oder korrigiert), der Satzanfang ist ein eigenes Vorwort. Je Tag die Schattenzähler aus 5.4 für 0, 1 und 2 getippte Buchstaben (beide, nur allgemein, nur mit Gelerntem, keines). Weil sie Tagessummen sind, gelten für sie dieselben Regeln wie für die Lernaktivität: nur mit dem Schalter „Lernaktivität zählen“ (Standard aus), höchstens 30 Tage (ältere fallen beim Laden und Speichern weg, auch nach dem Ausschalten), gelöscht mit „Aktivität löschen“. Ohne diesen Schalter gibt es für Stufe 1 keinen Vorher-Wert vom Telefon. „Mit Gelerntem“ ist in Stufe 0 die Leiste, wie sie angezeigt wurde (mit `Vault.personal`), „allgemein“ die Liste von `Predictor.suggest`. Die allgemeine Liste ist nicht ganz frei von Persönlichem: Sie nutzt die persönlichen Tastenmitten (`TouchModel`) und Wörter aus dem Textfeld, und die angezeigte Leiste enthält zusätzlich `wholeWordRepairs`, einen allgemeinen Baustein. Ein Treffer nur über diesen Baustein zählt als „nur mit Gelerntem“. Bis zwei Buchstaben ist das vermutlich selten (T); die Auswertung in Stufe 1 berücksichtigt es.
- **Wann:** an denselben Stellen und mit denselben Sperren wie `Vault.observe`: ein Wort zählt, wenn das nächste beginnt (oder beim Senden), nicht nach einem Sprung des Cursors zurück ins Wort, nicht in Passwort-, Adress- und Zahlenfeldern, nicht im Privatmodus, nicht bei ausgeschaltetem Lernen, nicht bei `IME_FLAG_NO_PERSONALIZED_LEARNING`, nicht im Übungsfeld, nicht für Wörter, die als eigener Tippfehler bekannt sind. Neu gegenüber `Vault.observe`: gewählte Vorschläge und stehen gelassene Korrekturen zählen mit ihrer Herkunft. Bekannte Lücke wie bei `Vault.observe`: Nach einer stehen gelassenen Korrektur hat das nächste Wort kein Vorwort, das Paar fehlt. Stufe 1 schließt sie, weil sie dort das Lernen ändert.
- **Speicher:** `memory.v1` im Ordner ohne Backup, AES-GCM mit dem Keystore-Schlüssel des Vault, geschrieben ganz und atomar auf einem eigenen Thread, wenn ein Feld verlassen wird. Auch jede Änderung (Zählen, Kürzen, Vergessen) läuft der Reihe nach auf diesem Thread, erst nach dem Laden. Der Thread der Tastatur übergibt nur. Abweichung vom Entwurf (5.3, angehängte Blöcke): Ein Anhang-Log hielte bis zum Verdichten je Nachricht die Menge ihrer Wortpaare fest, also fast die Nachricht selbst. Die Datei enthält deshalb nur Summen, Wörter nach Schreibweise und Paare nach Schlüssel sortiert; dieselben Beobachtungen in anderer Reihenfolge ergeben dieselben Bytes (geprüft, R). Das gilt unterhalb der Grenzen. Nach einem Kürzen überleben neben den häufigen Paaren die zuletzt hinzugekommenen mit dem Zähler 1. Die Datei zeigt dann ungefähr, welche Paare in den letzten Tagen dazukamen, nicht aber je Nachricht.
- **Grenzen:** 32.768 Wörter und 131.072 Paare; ein Achtel darüber werden die am seltensten beobachteten auf sieben Achtel gekürzt (Wörter mit ihren Paaren). Die Summen zählen gekürzte Wörter weiter.
- **Vergessen:** Jeder Weg, der in `Vault` Gelerntes löscht, löscht hier mit: ein Wort (mit allen Paaren), ein Wort nach einem Vorwort, Umbenennen, „Gelernte Wörter zurücksetzen“ (löscht die Datei samt Schattenzählern), „Aktivität löschen“ (nur die Schattenzähler). Ein Löschauftrag während des Ladens wirkt nach dem Laden. Eine unlesbare Datei bleibt unangetastet, bis etwas gelöscht werden soll. Dann wird noch einmal geladen, und klappt das wieder nicht, wird die Datei gelöscht: Ein vergessenes Wort darf nicht zurückkommen, und eine unlesbare Datei nützt nichts.
- **Übernahme:** einmal nach dem Laden die heutigen Zeilen aus `learn`: verschiedene Tage eines Worts zählen als getippte Beobachtungen, Zeilen mit einem Vorwort als Paare, Zeilen mit zwei Vorwörtern entfallen.
- **Nicht in Stufe 0:** App je Wort (wartet auf die Entscheidung des Maintainers), Diktat (kein Zählen aus Transkripten), kurzer Horizont (braucht keinen Vorlauf, kommt mit Stufe 1), Gewichte je Herkunft (werden beim Lesen in Stufe 1 angewandt, gespeichert sind Rohzählwerte).
- **Gemessen (R, `memory_bench.py` auf `dca799e`, dev9p `tune`, 23 Schreiber, je 20.000 Wörter, Desktop-JVM):** Auf dem Thread der Tastatur kostet eine Beobachtung p50 0,5 µs, p95 12 µs, p99 23 µs, höchstens 12 ms (einzelne Ausreißer, vermutlich Speicherbereinigung der JVM). Auf dem Thread des Gedächtnisses kostet sie p50 0,6 µs, p95 1,8 µs, p99 3,3 µs, höchstens 155 ms (ein Kürzen an der Grenze). Das blockiert die Tastatur nicht mehr. Nach 20.000 Wörtern hat ein Schreiber im Median 4.566 Wörter und 12.701 Paare, die Datei 178 KB, Speichern 17 ms. Alle 23 Schreiber in einem Gedächtnis (460.000 Wörter, das obere Ende eines Jahres) erreichen die Grenzen: 31.124 Wörter, 119.730 Paare, Datei 1,5 MB, Speichern 111 ms (davon 60 ms unter der Sperre), 13 MB Heap. Das liegt über den unter 6 MB aus Abschnitt 1; für Stufe 1 ist zu prüfen, ob kleinere Grenzen reichen.

### 10.2 Stufe 1, wie umgesetzt

Die Leiste rechnet mit dem Gedächtnis aus Stufe 0. `WordMemory` baut nach jeder Änderung auf seinem eigenen Thread eine unveränderliche Sicht (`WordMemory.View`, nach dem Zählen höchstens eine je Sekunde, nach Laden, Vergessen und Löschen sofort), `Predictor.context()` verrechnet sie am Ende mit den allgemeinen Bewertungen (`applyPersonal`).

- **Schritt 1, Häufigkeiten:** jedes Lexikonwort mit dem Faktor `(c + a) / (C·U + a)`, `a = 0,3`, `β = 1` wie auf `tune` gewählt. `c` ist der gewichtete Zählwert des Worts, `C` der aller Wörter (gekürzte eingeschlossen), `U` der Anteil des Worts am Lexikon-Prior. Die Gewichte je Herkunft sind die Startwerte aus 5.2: getippt 1, nach Buchstaben gewählt 1, ohne Buchstaben gewählt 0,5, korrigiert und stehen gelassen 0,25, nach Rückgängig wieder getippt 1 (T, nicht gemessen; der Replay tippt alles von Hand).
- **Schritt 2, eigene Wörter:** ein Wort außerhalb des Lexikons, das zweimal von Hand getippt wurde (getippt oder nach Rückgängig) oder als Wort nur fürs Wischen zweimal in der Leiste gewählt, bekommt den Anteil `c / (C + 1500)`. Wie es angezeigt wird: mit inneren Großbuchstaben wie geschrieben, sonst groß, wenn es mitten im Satz mindestens zur Hälfte groß geschrieben wurde (ein Name). Eigene Tippfehler (`Vault.mistakes`: ausgebesserte oder pausierte persönliche Korrekturen) erscheinen nie als eigenes Wort. Ein Wort, das auch im Textfeld steht, belegt einen Platz.
- **Schutz vor gelernten Vertippern (nach dem Review und dem Einwand des Maintainers vom 30.11.2026):** Ein Wort außerhalb des Lexikons, das einen Buchstaben neben einem Lexikonwort liegt (einer fehlt, ist zu viel, ist anders oder zwei sind vertauscht, wie „politker“ oder „ncht“), wird erst eigenes Wort, wenn man die Korrektur der Leertaste zurückgenommen und das Getippte behalten hat (wie Gboard ein Wort lernt). Häufiges Tippen allein reicht nicht, und über den kurzen Horizont kommt es nie. Ändert man ein Wort an Ort und Stelle (Cursor ins Wort, Buchstaben dazu oder weg), gilt eine unbekannte alte Form als Fehler wie beim Löschen und Neutippen (`Vault.practiceError`); das Wort gilt als verlassen, sobald der Cursor woanders steht, das Feld endet oder neu startet oder die Tastatur ausgeblendet wird. Pfeiltasten, Wischen auf der Leertaste, Tippen in den Text und das Wiederaufnehmen des Worts mit der Rücktaste am Wortende brechen das nicht ab (Emulatorbefund der zweiten Prüfung, behoben, Prüfung in `memory-typing`). Eine einmal korrigierte Form (Vorschlag gewählt, neu getippt oder im Wort geändert) zeigt die Leiste ab sofort nicht mehr als eigenes Wort (`Vault.mistakes`); nur die automatische Leertasten-Korrektur wartet auf drei Tage. Nimmt man eine solche Korrektur zurück, gilt die Form wieder als gewollt. Der Replay kennt keine Korrekturpaare, seine Zahlen ändern sich dadurch nicht. Abgestimmt auf `tune` (`results/personal-bench/typo-gate/`). Gezählt wird, wie oft je 1.000 Wörter die Leiste nach einem oder mehr Buchstaben einen Vertipper des gemeinten Worts zeigt, also ein Wort außerhalb des Lexikons, das einen Buchstaben vom gemeinten Lexikonwort entfernt liegt. Vorher waren es 4,50 (heutige Regel 0,48, allgemein 0,39 aus Wörtern des Textfelds). Bei drei Eingaben von Hand sind es 1,06, bei vier 0,82, mit dieser Regel 0,39 für 0,05 Punkte gesparte Buchstaben. Von 100 zufällig geprüften Kandidaten auf `tune` (außerhalb des Lexikons, zweimal geschrieben, einen Buchstaben neben einem Lexikonwort) waren 14 klare Vertipper, die übrigen vor allem Beugungen, Namen und Dialekt (Handprüfung, R). Gewohnheitsvertipper kommen über mehrere Tage wieder (11 der 14), Tage unterscheiden sie also nicht.
- **Schritt 4, kurzer Horizont (Freigabe des Maintainers vom 30.11.2026, Variante „verschlüsselt speichern“):** je Wort ein Zählwert, der sich mit jeweils 5.000 geschriebenen Wörtern halbiert. Wörter, die zuletzt vorkamen, auch einmalige und solche außerhalb des Lexikons, teilen sich 5 % aller Bewertungen (Anlauf 50 Wörter). Gespeichert in `memory.v1` (Format 3, die Formate 1 und 2 werden weiter gelesen), unter 0,01 fällt ein Wert beim Speichern weg (nach rund 33.000 Wörtern). Die Datei hält ihn nur in Stufen von einem Viertel einer Halbierung (1.250 Wörter, ein Byte je Wort); im Speicher bleibt er genau. Im Review stellte sich heraus, dass die genauen Werte von Format 2 die Stelle jedes einmal geschriebenen Worts auf das Wort genau verrieten. Die Datei zeigt jetzt ungefähr, welche Wörter zuletzt vorkamen, aber keine Reihenfolge innerhalb von 1.250 Wörtern und keine Zeit (geprüft: `recent_order_not_in_file`). Ein Wort, das nur über den Horizont kommt, erscheint erst ab 3 Buchstaben, wie ein einmal gesehenes Wort des Textfelds, nie ohne Buchstaben. Vergessen, Umbenennen und Zurücksetzen nehmen ihn mit.
- **„Gelerntes zuerst“ entfällt:** `SatzIME.predict` setzt gelernte Wörter aus `Vault.personal` nicht mehr vor die Leiste. Einträge des Wörterbuchs und Kürzel behalten den ersten Platz, eine gelernte Wendung (`Vault.personal`/`prefixedPhrase`) ihren Platz an dritter Stelle, bis Stufe 2 sie ersetzt. Vorschläge vor dem ersten Buchstaben eines Satzes gibt es weiter nicht (Stufe 2).
- **Unverändert:** was gelernt wird und wann (Sperren wie in Stufe 0), `SpaceCorrection`, `SpaceGate`, die Leertaste und ihr Schutz gelernter Wörter (`Vault.keepsSpelling`, drei Tage), `Vault.repair`, der Touch-Decoder (sucht weiter mit dem Lexikon-Prior; eigene Wörter werden erst in Stufe 4 seine Kandidaten).
- **Abweichung vom Entwurf:** Der Schutz eigener Wörter an der Leertaste nach dem zweiten Gebrauch (Tabelle oben) ist nicht in Stufe 1. Er ändert, wann die Leertaste eingreift, und wird mit Stufe 4 zusammen mit den falschen Ersetzungen auf test9p-c gemessen. Eigene Wörter erscheinen nach dem ersten Gebrauch über den kurzen Horizont und dauerhaft nach dem zweiten von Hand getippten.
- **Schattenzähler:** „mit Gelerntem“ ist die angezeigte Leiste, „allgemein“ die Liste derselben `Predictor`-Anfrage ohne Gedächtnis (`Predictor.withGeneral`), nur wenn „Lernaktivität zählen“ an ist.

- **Gemessen (R, Java-Modus von `personal_bench.py`, gepaart gegen `main` 1e0f195, fehlerfrei an den Tastenmitten des deutschen Layouts getippt, die allgemeine Leiste in allen Durchläufen gleich der von `main`):**

  | | Daten | allgemein | heutige Regel | Stufe 1 | gegenüber allgemein | gegenüber Regel | nach 2 Buchstaben verloren je 100 gewonnen | Schreiber schlechter als die Regel |
  |---|---|---|---|---|---|---|---|---|
  | Abstimmung | dev9p `tune`, 23 Schreiber, jeder 25. Kommentar, `1421db0` | 33,83 % | 34,33 % | 36,52 % | +2,69 | +2,19 | 31 (1.156 gewonnen, 363 verloren) | 0 von 23 |
  | **Held-out, einmal** | **test9p-a**, 24 Schreiber, jeder 5. Kommentar, 97.703 Wörter, `a7478dd` | 33,65 % | 34,22 % | **36,17 %** | **+2,52** | **+1,95** | **35** (5.360 / 1.867) | **0 von 24** (je Schreiber +0,97 bis +3,16) |
  | Endstand nach Review, Abstimmung | dev9p `tune`, wie oben, `54cf13c` | 33,83 % | 34,33 % | 36,47 % | +2,64 | +2,14 | 31 (1.147 / 360) | 0 von 23 |
  | Endstand, Bericht | dev9p `check`, 33 Schreiber, jeder 25. Kommentar, `54cf13c`, einmal | 34,28 % | 34,70 % | 36,85 % | +2,57 | +2,15 | 32 (1.524 / 491) | 0 von 33 |
  | Abnahmegrenze (§11) | | | | | ≥ +1,5 | ≥ +1,0 | ≤ 40 | ≤ 1 von 10 |

  test9p-a ist verbraucht und wurde vor den Änderungen aus dem Review gemessen (`a7478dd`). Der Endstand ist deshalb nur auf dev9p belegt. Dort kostet er gegenüber `a7478dd` 0,05 Punkte (`tune`). Vertipper des gemeinten Worts in der Leiste je 1.000 Wörter im Endstand: `tune` 0,39 und `check` 0,41, genau wie das allgemeine Modell (0,39 / 0,41; heutige Regel 0,48 / 0,44).

  Gesparte Buchstaben ohne Vorschläge am Satzanfang (die gibt es weiter nicht). Auf test9p-a nach Abschnitten des Stroms: in den ersten 1.000 Wörtern +1,0 Punkte gegenüber allgemein, bis 3.000 +1,7, bis 10.000 +2,4, bis 20.000 +3,0. Wörter außerhalb des Lexikons: 5,6 % ihrer Buchstaben gespart (allgemein 1,1 %, Regel 1,5 %). Nächstes Wort unter den drei Vorschlägen: 16,44 % (allgemein 16,19 %). Der erste Vorschlag nach dem ersten Buchstaben wechselt öfter zum Richtigen als weg davon (2.494 zu 2.273). Ohne den kurzen Horizont (auf `tune`, `f805a99`): 36,05 %, der Horizont bringt dort +0,47 Punkte. Dateien: `app/everyday/results/personal-bench/tune-java-stage1.json`, `test9p-a-java-stage1.json`, `tune-java-stage1-without-horizon.json`.
- **Rechenzeit (R, Desktop-JVM, ein Prozess ohne weitere Last, `tune-java-latency-1job.json`):** Kontext p50 1,16 → 1,54 ms, p95 1,69 → 2,37 ms (+0,68, Grenze +1), p99 2,21 → 4,65 ms. Leiste je Tipp p95 2,99 → 3,00 ms (Grenze +0,2). Unter Last (drei Rechenschleifen auf vier Kernen, `results/personal-bench/load/`) steigt Kontext p95 von 2,01 auf 5,82 ms. Das liegt nicht an der Rechnung selbst, sondern am Arbeitsthread von ONNX Runtime, der nach dem Kontextmodell weiter auf neue Arbeit wartet und dabei einen Kern belegt: Mit abgeschaltetem Warten (`session.intra_op.allow_spinning=0`, nur für diese Messung) sind es 2,05 → 2,77 ms (+0,73), und auch die Leiste je Tipp wird unter Last schneller (p95 5,43 → 3,24 ms, betrifft `main` genauso). Diese Einstellung ist nicht Teil dieses PRs; sie gehört geprüft auf dem Telefon in einen eigenen. Auf dem Telefon ungemessen (T): Die Schritte sind ein Durchgang über das Lexikon wie die übrigen in `context()`.
- **Speicher (R, `memory_bench.py replay` auf `tune`, alle 23 Schreiber in einem Gedächtnis, 460.000 Wörter, `results/personal-memory/replay-tune-stage1.json`):** 15,3 MB Heap an den Grenzen (Stufe 0: 13,2 MB). Davon Paare rund 8 MB, Wörter rund 6 MB, die Sicht 0,4 MB (26.867 Lexikonwörter, 2.685 eigene), die zwischengespeicherten Lexikon-Nummern 0,2 MB (zuerst als Tabelle 2,5 MB, jetzt ein Feld je Wort). Zwischen zwei Läufen schwankt die Messung um rund 1,5 MB. Eine Sicht zu bauen kostet 3 bis 4 ms auf dem Thread des Gedächtnisses, höchstens einmal je Sekunde. Datei 1,6 MB.
- **Reichen kleinere Grenzen?** Nicht belegt, deshalb bleiben sie. Ein Schreiber hat nach 20.000 Wörtern im Median 4.566 Wörter und 12.701 Paare, die Grenzen greifen in keinem Einzel-Replay; ob kleinere Grenzen nach einem Jahr Vorschläge kosten, lässt sich mit diesem Korpus nicht messen (kein Schreiber hat ein Jahr Text). Die 460.000 Wörter aller Schreiber zusammen ergeben 31.124 verschiedene Wörter, knapp unter der Wortgrenze von 32.768; eine halbierte Wortgrenze würde also Wörter verlieren, die vorkommen, und spart rund 3 MB. Die Paare sind der größte Posten, Stufe 1 liest von ihnen nur den Satzanfang für die Großschreibung. Ihre Grenze wird mit Stufe 2 entschieden, die sie nutzt und auf test9p-b misst. Die Schätzung „unter 6 MB“ aus Abschnitt 1 hielt die Objektkosten von Java zu niedrig; ein dichterer Wortspeicher (sortierte Felder statt `HashMap`) wäre der nächste Hebel (T).
- **Kontextmodell:** Eine neue Sicht entsteht höchstens einmal je Sekunde nach einem gezählten Wort. Bei unverändertem Text rechnet `context()` dann nur `applyPersonal` neu, auf den behaltenen allgemeinen Werten, ohne neuen Lauf des Kontextmodells. Geprüft ist das Ergebnis gleich einer vollen Rechnung (`view_change_same_as_full`). Bis zum Review lief das Modell dabei je Wort einmal zusätzlich.
- **Bewusst so gelassen:** Wörter des Textfelds aus dem Lexikon bekommen den Faktor aus Schritt 1 mit. Ein Wort, das man selbst nie schreibt, steigt also auch in einer Antwort-Mail weniger als vorher. Gemessen ist das im Replay mit Textfeld enthalten, eine Änderung wäre eine eigene Messung wert.
- **Ungeprüft:** auf dem Telefon (G) noch nichts. Emulator (E) auf `c484b1e`, vor dem Review: Lernen, Passwortfeld, Privatmodus, Vergessen, Neustart, Format 1, `VERIFY.ps1 -Checks speed,personal-memory` (`results/personal-memory/emulator/c484b1e/`). Die Gewichte je Herkunft (der Replay tippt jedes Wort von Hand). Vertipptes Schreiben (Stufe 4).

### 10.3 Stufe 2, wie umgesetzt

Die Leiste nutzt jetzt auch die Wortpaare aus Stufe 0: welches Wort nach welchem Vorwort im selben Satz kam, der Satzanfang als eigenes Vorwort. Es wird nichts Neues gespeichert und nichts anders gelernt; die Paare zählt `memory.v1` seit Stufe 0 (Issue #131, Roadmap M1).

- **Schritt 3, Wortpaare:** `WordMemory.View` hält je Vorwort eine Zeile mit den Wörtern, die darauf folgten (Lexikonwörter und eigene Wörter, gewichtet von Hand getippt oder nach Buchstaben gewählt 1, vorhergesagt oder von der Leertaste gesetzt 0,5). `Predictor.applyPersonal` gibt nach dem Vorwort `v` dem Wort `w` den Anteil `max(c(v,w) − D, 0) / (c(v) + μ)` aller Bewertungen und lässt dem übrigen Modell `(μ + D · Arten) / (c(v) + μ)`, wie interpolierte Kneser-Ney-Glättung, mit `μ = 30` und `D = 0,9` (aus den Rastern `ngram` und `recall` des Entwurfs auf `tune`, Abschnitt 7.2). Wörter, die nach dem Vorwort nie kamen, behalten ihre Reihenfolge untereinander. Das Vorwort ist das letzte Wort im Kontextfenster von `context()`, am Satzanfang `WordMemory.START`.
- **Vor dem ersten Buchstaben schwächerer Häufigkeitsfaktor (Issue #131):** Stufe 1 sagte das nächste Wort leicht schlechter voraus als das allgemeine Modell (Vorschlag vor dem ersten Buchstaben öfter verloren als gewonnen, 741 zu 695 auf `check`), weil der Faktor aus Schritt 1 häufige eigene Wörter auch dort hebt, wo der Satz etwas anderes verlangt. Vor dem ersten Buchstaben rechnet die Leiste deshalb mit `a = 10` statt `0,3` (`Predictor.NEXT_A`), auf den behaltenen allgemeinen Bewertungen, ohne neuen Lauf des Kontextmodells. Nach dem ersten Buchstaben bleibt alles wie in Stufe 1. Gewählt auf `tune` aus 0,3, 3 und 10: gesparte Buchstaben 37,49 / 37,57 / 37,57 %, nächstes Wort 17,27 / 17,72 / 17,70 %, vor dem ersten Buchstaben gegenüber allgemein gewonnen zu verloren 973/556, 937/434, 888/391, Schreiber mit schlechterer Vorhersage des nächsten Worts als allgemein 4, 3 und 0 von 23. Bei Gleichstand entschied die vorher festgelegte Regel „weniger Verluste“ (`results/personal-bench/stage2/tune-pairs-a*.json`).
- **Vorschläge am Satzanfang (Entscheidung des Maintainers vom 02.12.2026):** Vor dem ersten Buchstaben eines Satzes zeigt die Leiste nur Gelerntes: nur Wörter, die mindestens zweimal einen Satz begonnen haben (`Predictor.START_MIN`, gewichtet wie die Paare), geordnet nach der Rechnung oben. Alle anderen Wörter, auch die des Textfelds, fallen dort weg (`onlyLearnedStarts`). Bis dahin bleibt die Leiste leer. Zuerst ging hier die volle Rechnung auf dem allgemeinen Modell durch; das unabhängige Review fand, dass dann nach dem ersten gelernten Satzanfang allgemeine Wörter wie „Is“, „Has“, „And“ erschienen (Befund B1, in den ersten 3.000 Wörtern je Schreiber in 166 von 276 Satzanfang-Leisten auf `tune`). Die Mindestzahl wurde danach auf `tune` aus 1 und 2 gewählt: gesparte Buchstaben beide 37,58 %, Satzanfang unter den drei Vorschlägen 14,61 / 14,50 %; gewählt die strengere, die näher an „nur Gelerntes“ liegt. Abschaltbar mit dem Schalter „Vorschläge am Satzanfang“ unter „Vorschläge und Lernen › Beim Tippen“ (`sentenceStarts`, standardmäßig an); aus ist die Leiste dort leer wie bisher, und der Satzanfang wirkt auch nicht als Vorwort, wenn die Leiste dort aus anderen Gründen etwas zeigt (Wörterbucheinträge, gemerkte Einträge; Hinweis H2 des Reviews). Mit ausgeschaltetem Lernen, im Passwortfeld, im Privatmodus und in geschützten Feldern gibt es kein Gedächtnis und damit keine Vorschläge am Satzanfang. Die Toolbar bleibt über den Menüknopf links in der Leiste erreichbar. Der Schattenzähler „allgemein“ (5.4) bleibt am Satzanfang leer, weil das allgemeine Modell dort nie etwas zeigte. **Geändert am 15.12.2026 (Entscheidung des Maintainers):** Der Schalter ist ab Werk aus, und nach einem fertigen Satz füllen allgemeine Satzanfänge (`Predictor.generalStarts`, `assets/starts.txt`) die Leiste auf drei auf, gelernte zuerst; der Schattenzähler „allgemein“ sind dort diese Satzanfänge (app/everyday/STATUS.md).
- **Nicht in Stufe 2:** Mehrwort-Wendungen aus Ketten sicherer Paare (Tabelle oben). Die gelernte Wendung aus `Vault.personal` behält ihren dritten Platz. Ketten wären ein eigener Vorschlagstyp in der Leiste und eine eigene Messung wert. Die Paare werden weiter nur innerhalb eines Satzes gezählt.
- **Gemessen (R, Java-Modus von `personal_bench.py`, gepaart gegen `main` ee1f95e = Stufe 1, fehlerfrei an den Tastenmitten des deutschen Layouts getippt, je Schreiber 20.000 Wörter, die allgemeine Leiste in allen Läufen gleich der von `main`):**

  | | Daten | allgemein | Stufe 1 | Stufe 2 | gegenüber allgemein | gegenüber Stufe 1 | nächstes Wort (allgemein · Stufe 1 · Stufe 2) | vor dem ersten Buchstaben gewonnen zu verloren (gegenüber allgemein) | Satzanfang unter den drei Vorschlägen |
  |---|---|---|---|---|---|---|---|---|---|
  | Abstimmung, vor B1 | dev9p `tune`, 23 Schreiber, jeder 25. Kommentar | 33,83 % | 36,47 % | 37,57 % | +3,74 | +1,10 | 16,41 · 16,84 · 17,70 % | 888 / 391 | 14,2 % |
  | Abstimmung, nach B1 | wie oben, `START_MIN = 2` | 33,83 % | 36,47 % | 37,58 % | +3,75 | +1,11 | 16,41 · 16,84 · 17,70 % | 894 / 391 | 14,5 % |
  | Gegenprobe | dev9p `check`, 33 Schreiber, jeder 25. Kommentar, d7b7f4e | 34,28 % | 36,85 % | 37,87 % | +3,59 | +1,02 | 16,73 · 16,92 · 18,02 % | 1.197 / 511 | 15,9 % |
  | **Held-out, einmal** | **test9p-b**, 13 Schreiber, jeder 5. Kommentar, 51.248 gemessene Wörter, fb4e430 | 34,65 % | 37,02 % | **37,95 %** | **+3,30** | **+0,93** | 16,70 · 17,42 · **18,09 %** | **2.298 / 901** (255 je 100) | **15,2 %** |
  | Gegenprobe nach B1 | dev9p `check`, wie oben, 39376a4 mit Korrektur | 34,28 % | 36,85 % | 37,88 % | +3,60 | +1,03 | 16,73 · 16,92 · 18,02 % | 1.208 / 511 | 16,4 % |
  | Abnahmegrenze (§11) | | | | | ≥ +2,5 | | | ≥ 150 je 100 | |

  test9p-b wurde vor der Korrektur von B1 gemessen und ist verbraucht. Die Korrektur ändert nur die Leiste vor dem ersten Buchstaben eines Satzes; dort zählten auf test9p-b auch allgemeine Wörter mit, die Satzanfang-Zahl (15,2 %) gilt deshalb nicht mehr für den Endstand. Mitten im Satz ist die Leiste unverändert. Ohne die Satzanfänge, die gegenüber dem allgemeinen Modell nur gewinnen können (es zeigt dort nichts), stehen vor dem ersten Buchstaben auf test9p-b 1.544 gewonnene zu 901 verlorenen Wörtern (171 je 100), auf `check` nach der Korrektur 831 zu 511 (163 je 100); die Grenze ist also auch so erfüllt (Hinweis H1 des Reviews). Auf `check` ändert die Korrektur die gesparten Buchstaben um +0,01 Punkte und hebt den Satzanfang von 15,9 auf 16,4 %.

  Auf test9p-b ist kein Schreiber schlechter als allgemein (je Schreiber +2,40 bis +4,19 Punkte) oder als Stufe 1 (+0,63 bis +1,40), keiner sagt das nächste Wort schlechter voraus als allgemein. Gegenüber Stufe 1 vor dem ersten Buchstaben 1.817 gewonnen zu 753 verloren, nach zwei Buchstaben 799 zu 304. Vertipper des gemeinten Worts in der Leiste je 1.000 Wörter: 0,20, wie allgemein und Stufe 1. Auf `check` sagen 5 von 33 Schreibern das nächste Wort etwas schlechter voraus als allgemein (2 bis 8 von 670 bis 970 Wörtern), auf `tune` und test9p-b keiner. Satzanfänge zählen in den gesparten Buchstaben mit (Stufe 1 hatte dort keine Vorschläge). test9p-b ist verbraucht. Dateien: `app/everyday/results/personal-bench/stage2/` (`tune-startmin1/2.json`, `check-b1-startmin2.json` nach der Korrektur).
- **Rechenzeit (R, Desktop-JVM, ein Prozess ohne weitere Last, `tune`, 3 Schreiber, gepaart gegen ee1f95e mit demselben Harness, `tune-latency-1job*.json`):** Kontext p95 3,56 → 3,42 ms (allgemein 2,42 / 2,51), p99 6,31 → 5,09 ms; Leiste je Tipp p95 3,02 → 3,14 ms (allgemein 3,01 / 3,20). Die Unterschiede liegen in der Streuung zwischen Läufen; der Rechner war bei dieser Messung langsamer als bei Stufe 1 (allgemein 2,42 statt 1,69 ms). Vor dem ersten Buchstaben kommt ein Durchgang über das Lexikon dazu (der Faktor mit `a = 10`, zwischengespeichert, und das Kopieren der allgemeinen Bewertungen). Telefon ungemessen (T).
- **Speicher (R, `memory_bench.py replay` auf `tune`, alle 23 Schreiber in einem Gedächtnis, gepaart gegen ee1f95e, `results/personal-memory/replay-tune-stage2.json` und `replay-tune-main-ee1f95e.json`):** Heap 13,7 → 14,7 MB; die Sicht wächst um die Zeilen der Paare von 0,3 auf 1,4 MB. Eine Sicht zu bauen kostet 10,6 statt 1,8 ms (Median aus 9, zweiter Lauf 10,5 ms) auf dem Thread des Gedächtnisses, höchstens einmal je Sekunde, nicht auf dem Thread der Tastatur. Die Datei ist unverändert; Speichern je Schreiber p95 23,9 ms auf `main`, 44,5 und 27,0 ms in zwei Läufen von Stufe 2, bei unverändertem Speichercode Streuung (T). Die Grenze der Paare (131.072) bleibt: Stufe 2 nutzt sie jetzt, kleinere Grenzen sind mit diesem Korpus nicht zu bewerten (siehe 10.2).
- **Ungeprüft:** Telefon (G) und Emulator (E) zum Zeitpunkt der Messung; die Gewichte der Paare je Herkunft (T, der Replay tippt alles von Hand); wie sich die Vorschläge am Satzanfang im Alltag anfühlen.

**Später, jeweils nach eigener Entscheidung:**

- **B dazu**, wenn die Zähler auf dem Telefon zeigen, dass die Vorhersage des nächsten Worts der Engpass ist. Braucht das Schreib-Tagebuch (Abschnitt 12).
- **Kaltstart mit eigenen Texten:** Der Nutzer wählt eine Datei mit eigenem Text (zum Beispiel einen Chat-Export), die Engine lernt daraus mit dem Gewicht „getippt“. Rein lokal, nichts wird hochgeladen.
- **Eigene Wörter im Diktat:** Namen aus dem persönlichen Lexikon beim Nachbearbeiten des Diktats bevorzugen. Machbarkeit mit Parakeet ungeprüft (U).
- **C**, frühestens wenn ein größeres Kontextmodell (Ansatz B aus Schritt E) steht und ein Tagebuch mit genug eigenem Text existiert.

## 11. Messplan für die Umsetzung

- **Baseline:** der Stand von `main` beim Start der jeweiligen Stufe, im PR benannt. Jede Messung gepaart.
- **Harness:** `personal_bench.py` bekommt einen Modus, der wie `context_bench.py` die Java-Klassen der App aufruft. Der Python-Nachbau bleibt als Gegenprobe.
- **Daten:** dev9p (`tune`, `check`) zum Entwickeln. **test9p** wird nach dem dritten Byte des Schreiber-Hashes in drei Teile geteilt, jeder wird genau einmal gemessen: **test9p-a** (36 Kandidaten) für Stufe 1, **test9p-b** (23) für Stufe 2, **test9p-c** (29) für Stufe 4 mit Tipp-Abweichungen der TSI-Schreiber wie in Schritt C. Auf dev9p hatten 47 von 78 Kandidaten 20.000 Wörter; bei gleicher Quote bleiben rund 22, 14 und 17 gemessene Schreiber, die Grenze „einer von zehn Schreibern“ ist entsprechend grob. Gemessen wird jeder 5. statt jeder 25. Kommentar. Die Teile stehen im Held-out-Register des Projekts.
- **Kennzahlen:** wie in Abschnitt 7, dazu der Anteil der Schreiber, die schlechter werden, die Lernkurve, die Rechenzeit für Kontext und Leiste je Tipp (p50 und p95, Desktop, Java) und die Größe des Speichers. Ab Stufe 4 falsche Ersetzungen korrekt getippter Wörter, getrennt für eigene Wörter.
- **Abnahmegrenzen, vor der Messung festgelegt:**
  - Stufe 1 auf test9p-a, ohne Vorschläge am Satzanfang (die kommen erst mit Stufe 2): gesparte Buchstaben mindestens +1,5 Punkte gegenüber dem allgemeinen Modell und +1,0 gegenüber der heutigen Regel. Nach zwei Buchstaben höchstens 40 verlorene Wörter je 100 gewonnene. Höchstens einer von zehn Schreibern schlechter als mit der heutigen Regel. Leiste p95 je Tipp höchstens +0,2 ms, Kontext p95 höchstens +1 ms.
  - Stufe 2 auf test9p-b: mindestens +2,5 Punkte gegenüber dem allgemeinen Modell. Vor dem ersten Buchstaben mindestens 150 gewonnene Wörter je 100 verlorene. **Erfüllt am 02.12.2026:** +3,30 Punkte, 255 je 100 (10.3).
  - Stufe 4 auf test9p-c: nicht mehr falsche Ersetzungen korrekt getippter Wörter als auf der Baseline, eigene Wörter eingeschlossen, und mehr reparierte vertippte eigene Wörter.
- **Emulator (E), je Stufe die kürzeste aussagekräftige Prüfung:** lernt im normalen Feld, lernt nicht im Passwortfeld und im Privatmodus, ein vergessenes Wort verschwindet sofort, das Gelernte übersteht einen Neustart, die alten Daten werden übernommen, `VERIFY.ps1 -Checks speed`.
- **Telefon (G):** die Zähler aus 5.4 nach einer Woche, mit Zeitraum und Stichprobe. Das ist der einzige Nachweis für die Stufen 3 und 4 mit dem eigenen Schreiben des Nutzers.

## 12. Entscheidungen des Maintainers

**Entschieden am 30.11.2026:** Der Maintainer hat den Weg **„A in Stufen, nur Zählwerte“** gewählt. Satz führt kein Schreib-Tagebuch. Die Wege mit B sind damit zurückgestellt. Zur Wahl standen:

| Weg | Was passiert | Folge |
|---|---|---|
| **A in Stufen, nur Zählwerte** (Empfehlung) | Stufen 0 bis 5 wie oben. Gespeichert werden Zählwerte und Wortpaare, kein zusammenhängender Text | Holt den gemessenen Gewinn. B und C bleiben möglich, starten dann aber ohne Rückblick |
| A in Stufen, dazu ein Schreib-Tagebuch | Zusätzlich speichert Satz ab Stufe 0 die geschriebenen Sätze verschlüsselt auf dem Gerät, begrenzt auf die letzten rund 200.000 Wörter, abschaltbar und löschbar, nie angezeigt | Hält B und C offen, erlaubt jede neue Engine-Version sofort auf dem eigenen Text des Nutzers auf dem Telefon zu messen und nach Verbesserungen neu zu lernen. Dafür liegt erstmals Rohtext auf der Platte |
| A und B gleich zusammen | Wie der zweite Weg, dazu das Abruf-Gedächtnis ab Stufe 2 | Gemessen +0,15 Punkte gesparte Buchstaben und die bessere Vorhersage des nächsten Worts, für rund 13 MB Arbeitsspeicher je 100.000 Wörter und ein neu exportiertes Kontextmodell |
| Noch nicht bauen | Der Entwurf bleibt liegen | Nichts ändert sich |

Zur Abwägung beim Tagebuch: Der Maintainer hat erlaubt, lokal so viel zu erheben wie möglich, außer in Passwortfeldern. Die Projektregel ([docs/PRIVACY.md](../PRIVACY.md)) verlangt zugleich die sparsamste Form, die der Zweck braucht, und A braucht kein Tagebuch. Das Tagebuch lässt sich später einschalten. Was bis dahin geschrieben wurde, fehlt dann.

**Später, jeweils mit der Stufe als eigene Karte:** Vorschläge am Satzanfang (Stufe 2), eigene Wörter als Ziel der Leertaste (Stufe 4), Import eigener Texte, Lesen der Kontakte für Namen (wäre eine neue Berechtigung und ist nicht Teil dieses Entwurfs).

## 13. Quellen

In dieser Arbeit gelesen:

- Fowler u. a., „Effects of Language Modeling and its Personalization on Touchscreen Typing Performance“, CHI 2015: https://research.google.com/pubs/archive/43272.pdf
- Ouyang u. a., „Mobile Keyboard Input Decoding with Finite-State Transducers“, 2017: https://arxiv.org/pdf/1704.03987
- Wang u. a., „Federated Evaluation of On-device Personalization“, 2019: https://arxiv.org/pdf/1910.10252
- Popov u. a., „Distributed Fine-tuning of Language Models on Private Data“, 2017: https://arxiv.org/pdf/1712.07473
- Adhikary und Vertanen, Interspeech 2023: https://digitalcommons.mtu.edu/michigantech-p2/118
- Bahmani und Vertanen, NeurIPS 2026 (Poster): https://neurips.cc/virtual/2026/157943
- Grave u. a., „Improving Neural Language Models with a Continuous Cache“, 2017: https://arxiv.org/pdf/1612.04426.pdf
- Khandelwal u. a., „Generalization through Memorization: Nearest Neighbor Language Models“, 2020: https://arxiv.org/pdf/1911.00172
- FUTO Keyboard, Dokumentation: https://docs.keyboard.futo.tech/print
- HeliBoard, Diskussion zum Verlaufswörterbuch: https://github.com/HeliBorg/HeliBoard/discussions/789
- One Million Posts Corpus (Schabus, Skowron, Trapp, SIGIR 2017): https://github.com/OFAI/million-post-corpus

Aus dem Gedächtnis zitiert und für dieses Dokument nicht erneut geprüft: Kneser u. a. 1997 (Umgewichtung mit Häufigkeiten), MacKay und Peto 1995, Bacchiani und Roark 2003, Clarkson und Robinson 1997, Hard u. a. 2018 (föderiertes Lernen in Gboard), Hu u. a. 2021 (LoRA), Joachims u. a. 2017 (Lernen aus verzerrtem Feedback), Carlini u. a. 2019 (unbeabsichtigtes Merken).
