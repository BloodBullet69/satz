# Charakter: spielerische Details und ein Regler dafür

Stand 04.12.2026, Hinweis ergänzt am 05.12.2026. **Stufe 1 ist seit 0.8.8 umgesetzt (Regler unter Design › Charakter, sechs Meilenstein-Stränge, siehe docs/releases/0.8.8.md); was hier darüber hinausgeht, ist offen.** Anlass ist der Wunsch des Maintainers vom 04.12.2026: Gamification, spielerische Interaktionen und besondere visuelle Effekte erkunden, um Satz mehr Persönlichkeit und Wiedererkennungswert zu geben, gesteuert über einen Regler mit den Stufen Classic, Enhanced und Playful. Classic bleibt Standard, die Einrichtung fragt nicht danach. **Überarbeitet am 04.12.2026 nach Rückmeldung des Maintainers:** Regler, Gestaltung mit Pixeln und die dynamischen Effekte gefallen und werden ausgebaut. Der „Setzkasten“ mit Begriffen aus der Setzersprache ist verworfen (zu abstrakt und konstruiert, siehe §2). Erfolge sind jetzt Meilensteine in Klartext mit echtem Bezug zum Tippen. **Dritte Fassung, ebenfalls 04.12.2026:** Die Meilensteine gefallen. Die Effekte der zweiten Fassung waren dem Maintainer auch für „Verspielt“ zu heftig; gewünscht sind viele verschiedene leise Effekte statt weniger lauter, angenehm für die Augen (Regel 7), dazu eine Reaktion beim Schieben auf der Leertaste und eine sichtbare Folge für abgeschlossene Meilensteine (§5). **Entscheidung des Maintainers, 04.12.2026, 14:34 Berlin:** „Bauen, mit allen Meilensteinen“. Damit sind die erste Stufe aus §8 (Tastatur-UI) und die zwei neuen gespeicherten Zahlen aus §7 (längste Strecke ohne Löschen, bestes Tempo) freigegeben. Die Umsetzung übernimmt ein eigener Thread; die Projektregeln, PRIVACY.md und DECISIONS.md werden dort im selben PR ergänzt. Mockups zum Anfassen: [`docs/design/review/charakter.html`](../design/review/charakter.html).

Zur Benennung: Der Regler heißt hier **„Charakter“**, die Stufen **Klassisch, Lebendig, Verspielt** (englisch Classic, Enhanced, Playful). „Persönlichkeit“ ist im Repository schon der Name der lernenden Vorhersage (`WordMemory`, [persoenlichkeits-engine.md](persoenlichkeits-engine.md)); zwei Dinge mit demselben Namen wären in Doku und App verwirrend. Der Name ist ein Vorschlag.

## 1. Worum es geht und worum nicht

Ziel ist, dass man Satz an Kleinigkeiten wiedererkennt, so wie man ein gutes Instrument am Anschlag erkennt. Kein Ziel ist, Menschen zu mehr Tippen zu bringen. Eine Tastatur ist ein Werkzeug, das man nicht bemerken will, während man schreibt. Daraus folgen sieben Regeln, an denen jede Idee unten gemessen ist:

1. **Tippen zuerst.** Effekte ändern nur das Malen, nie Maße, Berührflächen, Reihenfolge oder Text (derselbe Grundsatz wie bei den Tastatur-Designs). Sie laufen nicht im Eingabepfad, sondern auf einer eigenen Malebene über der Tastatur mit festem Budget je Bild. Große Momente dauern höchstens 700 ms und verdecken nie die Leiste, solange ein Wort halb getippt ist. In Klassisch existiert diese Ebene nicht.
2. **Jede Reaktion antwortet auf etwas Echtes.** Eine Korrektur, ein Punkt, ein gelerntes Wort, ein tatsächlich gedrückter Buchstabe. Nichts bewegt sich von allein, nichts täuscht Aktivität oder Zahlen vor (Designsystem §8 und §9 bleiben in der App unverändert gültig).
3. **Nichts Neues auf der Platte ohne Freigabe.** Fast alles lässt sich aus vorhandenen Zählwerten ableiten oder lebt nur im Arbeitsspeicher. Was neu gespeichert werden müsste, steht in §7 und braucht Freigabe des Maintainers sowie Einträge in den Projektregeln und PRIVACY.md. Passwortfelder, Privatmodus und geschützte Felder bleiben vollständig still.
4. **Kein Druck.** Keine Serien („7 Tage in Folge“), keine Punkte, keine Benachrichtigungen, kein „Du hast heute noch nicht …“. Was erreicht ist, bleibt erreicht.
5. **Abgestuft statt dauernd laut.** Was bei jedem Tastendruck passiert, muss nach einer Woche noch angenehm sein; alles andere hat eine Obergrenze je Minute oder Tag.
7. **Leise und vielfältig.** Auch „Verspielt“ blitzt nicht. Ein Effekt ist blass, kurz und klein: wenige Pixel mit geringer Deckkraft, nach etwa einer halben Sekunde ist die Tastatur wieder schwarz, und nie ist mehr als ein kleiner Teil der Fläche beteiligt. Der Reiz kommt aus der Vielfalt der Anlässe, nicht aus der Stärke. Richtwert aus dem Mockup: Nachleuchten 4 bis 8 Pixel je Taste bei höchstens 50 % Deckkraft, Ringe bei 20 bis 35 %.
6. **Sofort verständlich.** Jede Reaktion und jeder Meilenstein erklärt sich ohne Nachlesen: Man sieht, was man gerade getan hat, und die Tastatur antwortet darauf. Keine Fachbegriffe, keine Rätsel, keine Belohnung für Beliebiges.

Automatisch still wie Klassisch, egal was gewählt ist: bei „Animationen entfernen“, im Energiesparmodus, mit TalkBack (Haptik-Signaturen bleiben, weil sie dort nützen) und in den geschützten Feldern.

## 2. Gesamtrichtungen im Vergleich

| | A · Punkte und Serien | B · Sammlung mit eigener Bildwelt („Setzkasten“) | C · Lebendige Tastatur mit Meilensteinen |
|---|---|---|---|
| Bild | Fitness-App: Punkte, Stufen, Tagesserie | Fundstücke mit Namen aus der Setzersprache | Die Tastatur antwortet sichtbar und spürbar auf das, was man tippt; dazu wenige Meilensteine in Klartext |
| Stärke | Bekannt, schnell gebaut | Eigenständig | Sofort verständlich, wirkt bei jedem Tastendruck, beeindruckt beim Zusehen |
| Schwäche | Austauschbar, erzeugt Druck, belohnt Menge | **Vom Maintainer verworfen (04.12.2026):** Begriffe und Auslöser unverständlich und konstruiert, Belohnungen für Beliebiges | Effekte müssen auf dem Telefon gemessen werden |
| Daten | Zeitreihen | Viele Ja/Nein-Marken | Wenige Zahlen (§7) |

**Gewählt wird C.** Der Charakter entsteht aus den Reaktionen der Tastatur selbst. Erfolge sind Meilensteine, die etwas Wirkliches über das eigene Tippen sagen (wie viel, wie genau, wie flüssig, wie schnell) und so heißen, wie man sie am Telefon einem Freund beschreiben würde.

Das verbindende Gestaltungsmittel bleibt das **Pixel der Diktatleiste**: kleine eckige Punkte mit weichem Rand, schwarz-weiß mit einem Hauch der Akzentfarbe. Alle Effekte sind daraus gebaut.

## 3. Der Regler

**Ort.** Auf der Seite „Design“, als eigene Karte unter dem Design-Browser. Keine Zeile auf der Startseite, kein Schritt in der Einrichtung. Die Karte nutzt eine neue Komponente „Stufenregler“ (drei Rastpunkte, Beschriftung darunter, Tick beim Einrasten), die später auch die Korrekturstärke (Roadmap M3) trägt.

**Dynamische Beschreibung.** Unter dem Regler steht je Stufe ein Absatz, und die Tastatur-Vorschau der Seite (`KeyboardPreview`) macht vor, was die Stufe tut.

| Stufe | Text unter dem Regler |
|---|---|
| Klassisch | Satz bleibt still. Nichts bewegt sich, nichts wird gezählt. So wie bisher. |
| Lebendig | Die Tastatur fühlt sich an: Der Punkt ist ein satter Schlag, Senden ein Doppeltick, und eine Korrektur zeigt kurz, wo sie war. Deine Meilensteine findest du in der App. |
| Verspielt | Die Tastatur spielt mit: Tasten leuchten nach, Satzzeichen schlagen Wellen, schnelles Tippen bringt sie zum Glühen, und manche Wörter lösen etwas aus. |

Darunter „Einzeln anpassen“: je Baustein der gewählten Stufe ein Schalter. Eine höhere Stufe enthält die niedrigere.

**Abnahme für Klassisch:** pixelgleich und im Eingabepfad codegleich zum Stand davor.

## 4. Ideensammlung nach Stufe

Aufwand: S bis 1 Tag, M einige Tage, L eine Woche und mehr. Risiko bezieht sich auf Tippqualität, Leistung, Datenschutz und darauf, ob es nach vier Wochen noch gefällt. Alles auf der Tastatur ist Tastatur-UI und braucht Freigabe des Maintainers; die Spalte „Freigabe“ nennt nur, was darüber hinausgeht.

### Klassisch

Exakt die heutige Tastatur. Keine Malebene, keine neuen Zähler.

### Lebendig: spürbar, kaum sichtbar

| Idee | Was passiert | Aufwand | Risiko | Freigabe |
|---|---|---|---|---|
| L1 **Haptik mit Bedeutung** | Der Punkt ist ein kurzer, satter Schlag, Ausrufezeichen härter, Fragezeichen zwei ansteigende Ticks. Senden ist ein Doppeltick. Ein ganzes Wort löschen fühlt sich anders an als ein Buchstabe. Nutzt die Haptik-Bausteine von Android (ab API 30, darunter die heutige Vibration) | S–M | gering | – |
| L2 **Doppeltes Wort** | „die die“ gibt einen leisen Doppelschlag. Text wird nicht geändert | S | gering | – |
| L3 **Korrektur-Funke** | Nach einer Korrektur an der Leertaste springt ein kurzer Pixelfunke von der Leertaste zum ersetzten Wort in der Leiste. Man sieht, dass und wo eingegriffen wurde | M | gering bis mittel | – |
| L4 **Senden** | Beim Absenden hebt die Zeile sichtbar ab: ein Pixelstrich zieht von der Eingabetaste nach oben weg | S | gering | – |
| L5 **Sprachwechsel** | Die Beschriftung der Leertaste blättert einmal um | S | gering | – |
| L6 **Gelernt** | Wenn ein Wort zum ersten Mal als eigenes Wort vorgeschlagen wird, trägt es einmal einen Punkt in Akzentfarbe | S | gering | – |
| L7 **Meilensteine** | Seite in der App mit sechs Strängen in Klartext (§5). Kein Hinweis auf der Tastatur | M | gering | zwei neue Zahlen (§7) |
| L8 **Rückblick** | Einmal im Monat eine schön gesetzte Seite aus echten Zählwerten: geschriebene Wörter, Anteil Deutsch und Englisch, abgenommene Vertipper, meistgenutzte Emoji. Nur in der App, auf Wunsch als Bild teilbar (nur Zahlen, keine Wörter) | M | mittel | Datenschutz (Teilen) |

### Verspielt: die Tastatur spielt mit

| Idee | Was passiert | Aufwand | Risiko | Freigabe |
|---|---|---|---|---|
| V1 **Nachleuchten** | Jede gedrückte Taste glimmt in Pixeln nach. Schnelles Tippen zieht eine Spur über die Tastatur | M | mittel; Bildzeit und Akku messen | – |
| V2 **Wellen** | Jeder Anschlag schickt einen feinen Pixelring über die Nachbartasten, wie ein Tropfen auf Wasser | M | mittel; darf nicht flimmern | – |
| V3 **Satzzeichen mit Charakter** | Der Punkt schlägt einen blassen Ring über die Nachbartasten. Das Ausrufezeichen schickt einen kurzen Strich nach oben. Das Fragezeichen lässt einen kleinen Bogen aufsteigen. Passend zur Haptik aus L1 | M | gering bis mittel | – |
| V4 **Glut** | Je schneller man tippt, desto länger und farbiger leuchten die Tasten nach, und eine feine Linie unter der Leiste steigt mit dem Tempo. Hört man auf, kühlt alles in zwei Sekunden ab. Das Tempo wird dabei nur gemalt, nicht gespeichert | M | mittel | – |
| V5 **Im Fluss** | Nach zehn Wörtern ohne Löschen zeigt die Leiste klein „Im Fluss ×10“ und zählt mit; das Nachleuchten wird wärmer. Einmal Löschen beendet den Lauf ohne Aufhebens | S–M | mittel; eigener Schalter, weil es Druck machen kann | – |
| V6 **Löschen-Sog** | Bei gehaltener Löschtaste fliegen Pixel aus der Leiste in die Löschtaste, umso dichter, je schneller gelöscht wird | S | gering | – |
| V7 **Senden groß** | Beim Absenden steigt eine lockere, blasse Pixelreihe von unten nach oben über die Tastatur | S | gering | – |
| V8 **Aufwachen** | Beim Öffnen der Tastatur läuft einmal eine Helligkeitswelle von unten nach oben über die Tasten (150 ms, nur gemalt, die Tasten sind sofort bedienbar) | S | gering; Öffnungszeit messen | – |
| V9 **Umschalten** | Beim Einrasten von Shift springen die Beschriftungen in einer Welle nach oben | S | gering | – |
| V10 **Cursor-Spur** | Wer die Leertaste hält und schiebt, zieht eine kurze Pixelspur hinter dem Finger her und spürt je Zeichen einen feinen Tick (der Tick schon ab Lebendig). Vom Maintainer ausdrücklich gewünscht | S | gering | – |
| V11 **Wörter und Emoji, die etwas auslösen** | Eine kleine feste Liste: „Regen“ lässt Pixel fallen, „Konfetti“ oder 🎉 streut eckiges Konfetti, „haha“ oder 😂 lässt die Tasten wackeln, ❤️ lässt ein Pixelherz pulsieren, „psst“ dimmt die Tastatur kurz, „gute Nacht“ lässt die Beschriftungen einzeln ausgehen. Jede Reaktion höchstens einmal je Minute | M | mittel; Liste klein und unverfänglich | – (nichts wird gespeichert) |
| V12 **Meilenstein-Moment** | Wird ein Meilenstein erreicht, bekommt die Tastatur nach dem Satzende einen einzigen großen Moment: eine Welle über alle Tasten, ein kräftiger Schlag, und die Leiste nennt zwei Sekunden lang den Meilenstein | S | gering | – |
| V13 **Diktat landet** | Wenn diktierter Text eingefügt wird, zerfällt die Pixel-Linie der Diktatleiste in Richtung Textfeld | S | gering | – |
| V14 **Effekt passend zum Design** | Später: Jedes Tastatur-Design kann eine eigene Spielart der Effekte mitbringen (Funken, Wasser, Tinte), als weiterer Baustein im Design-Format | L | mittel | – |
| V15 **Tipp-Sprint** | Die Tippübung als 60-Sekunden-Spiel in der App mit allen Effekten: Wörter aus dem öffentlichen Lexikon, gezielt auf die eigenen schwachen Tasten. Jede Runde ist zugleich eine Übung, aus der das Touch-Modell lernt | L | gering für die Tastatur | Bestwert speichern (§7) |
| V16 **Töne** | Wählbare Klangfarben, standardmäßig aus: Schreibmaschine mit Glocke beim Absenden, Glas, Holz. Selbst erzeugte Klänge (CC0) | M | mittel; Ton ist schnell lästig | – |
| V17 **Schwerkraft** | In „Über Satz“ siebenmal auf die Versionsnummer tippen: Die Tasten der Vorschau fallen herunter und lassen sich herumschubsen | M | keins für die Tastatur | – |

### Verworfen

| Idee | Warum nicht |
|---|---|
| Setzkasten, Fundstücke, Begriffe aus der Setzersprache, Fisch als Begleiter | Vom Maintainer verworfen: abstrakt, konstruiert, unverständlich |
| Erfolge für beliebige Alltagshandlungen (Einstellung geändert, Seite angesehen) | Bedeutungslos |
| Tagesserien, Punkte, Wochenziele, Benachrichtigungen | Druck, belohnt Menge, braucht Zeitreihen |
| Effekte, die Tasten bewegen, vergrößern oder verdecken | Tippqualität (Regel 1) |
| Schütteln, Neigen, Lagesensor; Bewegung im Leerlauf | Akku, kein echter Anlass |
| Reaktionen auf beliebige oder persönliche Wörter | Wäre ein Blick in den Text |

## 5. Meilensteine

Sechs Stränge, jeder mit wenigen Stufen. Jeder Meilenstein ist eine Zahl, die man ohne Erklärung versteht, und zeigt den echten Stand auf dem Weg zum nächsten. Unter der Mindeststichprobe steht „noch zu wenig Daten“ statt einer Zahl.

| Strang | Was gezählt wird | Stufen | Quelle |
|---|---|---|---|
| Geschrieben | Wörter, die du mit Satz geschrieben hast | 1.000 · 10.000 · 50.000 · 100.000 | vorhandener Zähler |
| Abgenommen | Vertipper, die Satz korrigiert hat und die du stehen gelassen hast | 100 · 1.000 · 5.000 | vorhandener Zähler |
| Eingespielt | Eigene Wörter, die Satz von dir gelernt hat | 50 · 250 · 1.000 | vorhandener Zähler |
| Treffsicher | Anteil deiner Anschläge nah an der Tastenmitte | 80 · 85 · 90 · 95 % | vorhandene Berührpunkte je Taste |
| Im Fluss | Längste Strecke ohne Löschen | 25 · 50 · 100 · 250 Wörter | **neu:** eine Zahl |
| Tempo | Bester Schnitt über mindestens 30 Sekunden | 30 · 45 · 60 · 80 Wörter pro Minute | **neu:** eine Zahl |

Die Stufen sind Vorschläge und werden vor der Umsetzung an echten Zählwerten geeicht, damit die erste Stufe nach Tagen und die letzte nach Monaten erreichbar ist. In Lebendig stehen Meilensteine nur in der App. In Verspielt kommt der Meilenstein-Moment (V12) dazu.

**Abgeschlossener Strang.** Sind alle Stufen eines Strangs erreicht, bekommt seine Karte einen goldenen Rand (im Designsystem die Farbe `warning`, hier als Gold verwendet; Eintrag in DECISIONS.md). Dazu schaltet jeder Strang eine Kleinigkeit für die Tastatur frei, damit der Meilenstein dort eine Folge hat, wo er erreicht wurde: eine weitere Farbe oder Spielart der Effekte, zum Beispiel goldene statt lavendelfarbene Funken, eine zweite Form des Nachleuchtens oder ein eigener Ring für den Punkt. Freigeschaltetes ist ein Schalter unter „Einzeln anpassen“ und standardmäßig aus. Es wird nur Zusätzliches freigeschaltet, nichts Vorhandenes weggesperrt; die 20 Designs bleiben frei. Der Maintainer hat den goldenen Rand vorgeschlagen und weitere Ideen freigestellt; die Freischaltung ist ein Vorschlag dazu.

## 6. Technik und Messung (für die Umsetzung, nicht Teil dieses Konzepts)

- Eine Malebene über `Board` und Leiste, nur vorhanden, wenn die Stufe sie braucht. Effekte sind kleine Zustandsobjekte mit fester Lebensdauer; ohne aktiven Effekt läuft kein Animator. Dauereffekte (Nachleuchten, Wellen, Glut) teilen sich ein festes Pixelbudget je Bild, große Momente (Satzzeichen, Senden, Meilenstein) laufen einzeln und höchstens 700 ms.
- Auslöser kommen aus Stellen, die es schon gibt (Tastendruck, angewandte Korrektur, Wortende, Aktionstaste). Der Eingabepfad bekommt keine neue Arbeit außer einem Funktionsaufruf, der sofort zurückkehrt.
- Abnahme je Baustein, gepaart gegen den Stand davor: Latenz vom Tastendruck bis zur Eingabe (p95) auf Emulator und Telefon in der Streuung; Bildzeit der Tastatur mit Effekt unter einem Bild bei 120 Hz; kein laufender Animator im Leerlauf; Öffnungszeit der Tastatur unverändert; Klassisch pixelgleich.
- Replays der Korrektur sind nicht betroffen, weil kein Baustein Text ändert oder Entscheidungen der Korrektur beeinflusst.

## 7. Daten

| Was | Neu? | Form | Hinweis |
|---|---|---|---|
| Stufe des Reglers und Einzelschalter | Einstellung | wie andere Einstellungen | – |
| Längste Strecke ohne Löschen | **neu** | eine Zahl im Vault | Ohne Zeit, löschbar, entsteht nie in Passwortfeldern, im Privatmodus, in geschützten Feldern und nicht in Klassisch |
| Bestes Tempo (und Bestwert im Tipp-Sprint) | **neu** | je eine Zahl im Vault | wie oben. Das laufende Tempo selbst wird nie gespeichert |
| Erreichte Meilensteine | abgeleitet | – | Ergeben sich aus den Zahlen, keine eigenen Marken |
| Geschrieben, Abgenommen, Eingespielt, Treffsicher, Rückblick | nein | vorhandene Zählwerte | Neue Verwendung vorhandener Daten, im PR und in PRIVACY.md benennen |

Rohtext, Tastenfolgen und Uhrzeiten werden nicht gespeichert. Wörter und Emoji, die etwas auslösen, werden nur im Arbeitsspeicher gegen die feste Liste geprüft.

## 8. Empfehlung für eine erste Stufe

1. **Regler „Charakter“** auf der Seite „Design“ mit Vorschau und dynamischer Beschreibung.
2. **Malebene mit Messung**, zuerst mit dem härtesten Fall (Nachleuchten und Wellen bei schnellem Tippen).
3. **Lebendig:** Haptik mit Bedeutung (L1), doppeltes Wort (L2), Korrektur-Funke (L3), Senden (L4).
4. **Verspielt:** Nachleuchten (V1), Wellen (V2), Satzzeichen (V3), Glut (V4), Löschen-Sog (V6), Senden groß (V7), Cursor-Spur (V10), sechs Auslöser aus V11, alles in der leisen Stärke nach Regel 7.
5. **Meilensteine** (L7) mit den vier Strängen aus vorhandenen Zahlen; „Im Fluss“ und „Tempo“ samt V5 und V12 nach Freigabe des Maintainers der zwei neuen Zahlen. Goldrand für abgeschlossene Stränge und je eine Freischaltung.

Trägt die Messung für Dauereffekte nicht, bleiben in Verspielt die Einzelmomente (Satzzeichen, Senden, Auslöser), die nichts kosten, solange nichts passiert.

Konzept und Gestaltung werden danach weiter verfeinert; die Umsetzung folgt getrennt davon (Entscheidung des Maintainers, 04.12.2026).

## 9. Was die Freigabe des Maintainers braucht

- Tastatur-UI: alle Bausteine auf Tasten und Leiste.
- Zwei neue gespeicherte Zahlen (§7), mit Einträgen in den Projektregeln und PRIVACY.md.
- Teilen des Rückblicks.
- Eintrag in `docs/design/DECISIONS.md`: Die Pixel-Effekte sind eine Ausnahme von „keine Partikeleffekte“ in Designsystem §8, begrenzt auf die Tastatur ab Stufe Verspielt; die App selbst bleibt bei §8.

## 10. Offene Fragen

- Wie weit die Dauereffekte auf dem Telefon gehen dürfen, bevor sie beim Schreiben ablenken; das klärt nur ein Prototyp in der Hand.
- Ob „Im Fluss“ und „Tempo“ gewünscht sind oder als Druck empfunden werden.
- Ob Töne überhaupt gewünscht sind.
