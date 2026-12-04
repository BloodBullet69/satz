# Erweiterte Anpassung der Tastatur · Entscheidungsvorlage

Stand 04.12.2026, nach 0.8.6. Anlass: Wunsch des Maintainers vom 04.12.2026, fortgeschrittenen Nutzern deutlich mehr Freiheit bei der Tastatur zu geben, ohne den durchschnittlichen Nutzer mit Einstellungen zu überladen, in einem eigenen, bewusst zugänglichen Bereich mit einer sichtbaren Warnung. Diese Datei ist ein Konzept, kein Produktcode. Alle Aussagen über Aufwand und Risiko sind **T** (Code gelesen auf `main` a706eae), nichts davon ist gemessen.

Mockups: `docs/design/review/erweiterte-anpassung.html` (drei Bildschirme im Designsystem, im Browser öffnen).

## Entscheidung

Der Maintainer hat am 04.12.2026 Ansatz A „Werkstatt“, Stufe 1 gewählt. Das ist die Freigabe für die Belegungsänderungen von Stufe 1 (Zweitzeichen, Symbolebenen, Ziffernblock) als Tastatur-UI. Buchstaben-Tausch ist damit nicht freigegeben.

**Nachtrag 04.12.2026:** Buchstaben-Tausch fällt ganz weg, auch als spätere Stufe, und die Warnung nennt die Korrektur nicht. Die Korrektur kennt nur die Lage der Buchstaben, die sich nicht ändert, und jedes Zeichen tut an jedem Platz dasselbe (Apostroph und Bindestrich bleiben Wortbestandteil, `Board.alternate`). Die Abschnitte zum Buchstaben-Tausch unten bleiben als Begründung stehen, warum er heikel wäre; geplant ist er nicht.

## Kurzfassung

- **Empfehlung:** Ansatz A „Werkstatt“ für Stufe 1: ein eigener Bereich **Erweiterte Anpassung** am Ende von „Tasten und Darstellung“, darin ein Tastatur-Abbild, auf dem man Tasten antippt und ändert. Stufe 1 ändert nur, was die Autokorrektur nicht berührt: **Zweitzeichen frei belegen, Symbolebenen umordnen, Ziffernblock-Variante**, dazu „Alles zurücksetzen“.
- **Buchstaben tauschen** ist möglich, aber erst nach einem Umbau, der die Tastenanordnung an eine einzige Stelle legt. Heute steht QWERTZ an sieben Stellen im Code fest (Touch-Decoder, persönliche Tastenmitten, Leertasten-Korrektur, Fuzzy-Reparatur, Vorhersage, Zweitzeichen). Ein Tausch ohne diesen Umbau würde die Korrektur still verschlechtern. Deshalb Stufe 2, mit Messung. *(Gestrichen, Nachtrag oben.)*
- **Textkürzel** gibt es schon (Vorschläge und Lernen › Textkürzel). Sie kommen nicht noch einmal.

## Was es heute schon gibt

Unter „Tasten und Darstellung“: Layout QWERTZ/QWERTY, Tastenhöhe (Hoch- und Querformat), Zahlenreihe, eigene Umlaut-Tasten, Halten auf a (@ oder ä), Zweitzeichen anzeigen, Tastenvorschau, Großschreibung, Vibration und Stärke, Haltedauer, Cursor-Tempo, Abstand unten, Design (20 Designs), Toolbar (Werkzeuge ordnen und ausblenden), Tippgenauigkeit. Das ist für den durchschnittlichen Nutzer schon viel. Neues gehört deshalb nicht in diese Liste, sondern dahinter.

## Mögliche Anpassungen

Aufwand: S bis 1 Tag · M wenige Tage · L eine Woche und mehr, mit Messung. Risiko bezieht sich auf Autokorrektur, Tippqualität und Bestandsnutzer.

| # | Anpassung | Nutzen | Aufwand | Risiko für Korrektur | Was betroffen ist | Vorschlag |
|---|---|---|---|---|---|---|
| 1 | **Zweitzeichen je Buchstabe frei wählen** (was Halten auf q…m gibt und klein auf der Taste steht) | hoch, häufigster Wunsch bei Tastatur-Apps | S–M | keiner: die Buchstaben bleiben, wo sie sind | `AlternateKeys.symbol` liest heute eine feste Zeichenkette; neue Pref-Tabelle, Board zeichnet den Hinweis daraus | **Stufe 1** |
| 2 | **Symbolebenen umordnen** (Zeichen auf ?123 und =\\< tauschen oder ersetzen) | mittel bis hoch | M | keiner für Wörter. Punkt, Komma, Apostroph und Bindestrich sind für Leerzeichen- und Satzende-Logik wichtig: sie dürfen den Platz wechseln, aber nicht ganz verschwinden | `Board` Symbolreihen; Prüfung, dass jedes „Pflichtzeichen“ erreichbar bleibt | **Stufe 1** |
| 3 | **Ziffernblock-Variante** (Telefon 1-2-3 oben oder Rechner 7-8-9 oben) | mittel | S | keiner | `Board.numberPad` | **Stufe 1** |
| 4 | **Akzent-Reihenfolge beim Halten** (z. B. ß zuerst auf s, é zuerst auf e) | mittel, vor allem zweisprachig | S–M | gering: der Weg zum Zeichen wird kürzer, Korrektur unberührt | `AlternateKeys.options` | Stufe 1 möglich, sonst 1b |
| 5 | **Taste neben der Leertaste** (Komma, Emoji, Sprache, nichts) | mittel | M | gering: Leertasten-Breite ändert sich, die Cursor-Wischgeste auf der Leertaste und ihre Prüfungen müssen mit | `Board` untere Reihe | 1b |
| 6 | **Buchstaben frei tauschen** | für wenige Nutzer hoch | L | **hoch**, siehe unten | sieben Stellen mit fester Anordnung, Touch-Profile, Nachbarschafts-Kosten | gestrichen |
| 7 | **Fertige alternative Layouts** (AZERTY, Colemak, Dvorak, Neo-artig) | mittel, nur mit Wörterbuch der Sprache sinnvoll | L | wie 6, aber messbar, weil die Anordnungen fest sind | wie 6 | gestrichen |
| 8 | **Tastenhöhe je Reihe** | gering | M | mittel: das Touch-Profil hängt heute an einer Höhe; je Reihe verschieden heißt neue Profilschlüssel und neu lernen | `TouchModel`, `Vault`-Profilschlüssel | nicht empfohlen |
| 9 | **Anpassungen sichern und laden** (Datei) | gering bis mittel | M | keiner | gehört zu M10 „Daten mitnehmen“ | später mit M10 |
| 10 | Freie Farben je Taste, eigene Tastenformen | gering | M | keiner, aber Lesbarkeit | Design-Bibliothek | nein: „Bausteine mischen“ (FORMAT.md) deckt das kuratiert ab |

Nicht aufgenommen: Textkürzel (gibt es schon), Wischgesten frei belegen (Satz hat bewusst wenige Gesten, Muskelgedächtnis), Tasten ganz entfernen (bricht Erreichbarkeit).

## Warum Buchstaben-Tausch heikel ist

Die Korrektur weiß, wo jede Taste liegt, und nutzt das an sieben Stellen:

- `TouchDecoder` und `TouchModel` rechnen aus der Tippstelle, welche Taste gemeint war, über `LetterGeometry` (QWERTZ, QWERTZ+ÄÖÜ, QWERTY).
- `SpaceCorrection` (drei Stellen), `FuzzyRepair` und `Predictor` haben die Reihen „qwertzuiop / asdfghjkl / yxcvbnm“ als feste Zeichenketten. Daraus entstehen die Nachbarschafts-Kosten: „r statt t“ ist ein billiger Fehler, weil die Tasten nebeneinander liegen.
- `AlternateKeys.symbol` ordnet Zweitzeichen über die Position in derselben Zeichenkette zu.
- Die persönlichen Tastenmitten (`Vault.recordTouchBin`, Profil „DE+/46/1/9“) sind pro Taste gelernt.

Tauscht jemand z. B. y und z, ohne dass all das mitgeht, hält die Korrektur „Zug“ für einen Vertipper von „Yug“-Nachbarn, schlägt falsche Wörter vor und ersetzt im schlimmsten Fall richtig Getipptes. Das verletzt Priorität 1 („keine unerwünschte Ersetzung“) still, ohne dass der Nutzer weiß, warum.

**Sauberer Weg (wäre nötig gewesen, gestrichen):** eine Klasse `KeyLayout` als einzige Quelle der Anordnung, aus der alle sieben Stellen lesen. Erster PR nur Umbau, kein neues Verhalten, Nachweis R: alle Replays bitgleich zu main. Zweiter PR: Tausch zulassen. Das Touch-Profil bekommt die Anordnung im Schlüssel (ein Tausch beginnt ein neues Profil, das alte bleibt erhalten und gilt wieder, wenn man zurücktauscht). Messung: gepaarter Replay auf gbv2 mit einer vertauschten Anordnung (Tipps passend zur neuen Anordnung erzeugt) gegen QWERTZ; Abnahme, wenn falsche Ersetzungen nicht steigen.

Auch danach bleibt eine Grenze: Satz' Sprachmodell kennt Wörter, nicht Tasten. Ein Tausch ändert nur, wo die Finger hinmüssen. Das ist nach dem Umbau beherrschbar.

## Zwei Ansätze

### A · „Werkstatt“: ein Bereich, ein Abbild, gezielte Eingriffe (empfohlen)

- **Ort:** Satz › Tasten und Darstellung › ganz unten eine eigene Gruppe „FÜR FORTGESCHRITTENE“ mit einer Zeile **Erweiterte Anpassung** (Icon `sliders-horizontal`, Untertitel „Zeichen und Belegung selbst festlegen“). Nicht auf der Startseite und nicht in der Einrichtung: wer es sucht, findet es mit zwei Tipps; wer es nicht sucht, sieht eine Zeile.
- **Wer etwas geändert hat**, sieht das auf der Zeile: Statuswort „3 Änderungen“ statt Chevron allein. So findet man zurück, wenn sich die Tastatur „komisch“ anfühlt.
- **Seite:** oben die Warnung (siehe unten), darunter ein Abbild der Tastatur in der gewählten Ebene (Buchstaben, ?123, =\\<, Ziffern), umschaltbar mit Segmenten. Geänderte Tasten tragen einen kleinen Punkt in `accent`. Antippen einer Taste öffnet die Dialog-Karte (`Kit.Ask`) mit den Möglichkeiten für genau diese Taste: auf der Buchstabenebene „Zweitzeichen“ (Zeichen wählen) und „Zurücksetzen“; auf den Symbolebenen tauschen zwei Tipps nacheinander zwei Zeichen. Darunter eine Liste der Änderungen in Worten („Halten auf q gibt jetzt 1 statt %“) mit Rücknahme je Zeile, und als letzte Zeile „Alles zurücksetzen“ in `negative`.
- **Grenzen eingebaut:** Auf den Symbolebenen gibt es nur Tauschen, kein Ersetzen, also geht kein Zeichen verloren (auch nicht . , ' - ?). Ein Zweitzeichen ist immer ein Zeichen der Symbolebenen, kein Buchstabe.
- **Daten:** reine Einstellungen (SharedPreferences), kein Text, keine Tasten-Verläufe. Keine neue Datenart, keine Datenschutz-Freigabe nötig.
- **Vorteil:** ein Ort, eine Bedienidee für alles, wächst mit späteren Stufen. Die Tastatur selbst ändert nur ihre Belegung, nicht ihr Aussehen.
- **Nachteil:** Das Abbild ist neue App-Oberfläche mit eigenem Zustand (Ebene, Auswahl, Tauschmodus) und braucht Tests in `SettingsChecks`.

### B · „Schalter-Liste“: einzelne Einstellungen in einer Gruppe

- Dieselbe Gruppe „Für Fortgeschrittene“, aber als Liste: „Ziffernblock: Telefon / Rechner“, „Zweitzeichen-Satz: Standard / Ziffern / Programmieren“, „Taste neben der Leertaste: …“. Keine freie Belegung, sondern je Option zwei bis vier vorgefertigte Varianten.
- **Vorteil:** schnell gebaut (je Option S), mit vorhandenen `valueRow`-Zeilen, kein neues Bedienelement, sehr wenig Risiko.
- **Nachteil:** Das ist nicht die gewünschte Freiheit. Jede neue Möglichkeit wird eine weitere Zeile; nach fünf Optionen ist die Gruppe genau die Überladung, die vermieden werden soll. Freier Tausch passt in dieses Muster nicht.

### Vergleich

| | A Werkstatt | B Schalter-Liste |
|---|---|---|
| Freiheit | hoch, wächst bis Buchstaben-Tausch | gering, nur Varianten |
| Durchschnittsnutzer | sieht eine Zeile | sieht eine Gruppe mit mehreren Zeilen |
| Aufwand Stufe 1 | M (Abbild + 3 Optionen) | S (3 Zeilen) |
| Risiko | gering in Stufe 1 | sehr gering |
| Designsystem | Abbild nach §6.17-Muster wie die Toolbar-Seite, `Ask`, `InlineNotice` | nur vorhandene Zeilen |

**Empfehlung: A.** Sie trifft das gewünschte Bild (eigener Bereich, maximale Freiheit, nach außen ruhig) und ist der einzige Weg, auf dem Buchstaben-Tausch später ohne neue Bedienidee dazukommt. B wäre die richtige Wahl, wenn es nur um zwei, drei Varianten ginge.

## Die Warnung

Komponente `InlineNotice` (§6.11) in `warning`, Icon `circle-alert`, oben auf der Seite in der ersten Karte, keine eigene farbige Fläche, damit sie zur ruhigen Sprache passt:

> **Für Fortgeschrittene**
> Geänderte Tasten können das Tippen langsamer machen, bis du dich daran gewöhnt hast. Alles lässt sich jederzeit zurücksetzen.

(Umgesetzt mit `Kit.inlineNotice`, dessen Icon `circle-alert` ist. Die Korrektur wird nicht erwähnt, weil sie unberührt bleibt.)

Keine Bestätigung per Häkchen oder Schalter „Ich habe verstanden“: Das wäre Reibung ohne Nutzen, weil jede Änderung einzeln und sofort zurücknehmbar ist.

## Freigaben

- Die Belegung der Tastatur zu ändern ist Tastatur-UI: Board, Tasten. Das braucht die Freigabe des Maintainers. Die Auswahl auf der Karte zu dieser Vorlage gilt als diese Freigabe für den gewählten Umfang. Das Aussehen der Tastatur ändert sich in Stufe 1 nicht; nur das Zweitzeichen auf der Taste folgt der Belegung.
- Stufe 1 braucht keine Datenschutz-Freigabe (nur Einstellungen).
- Die neue Seite ist App-Oberfläche nach Designsystem; vor dem Release bekommt der Maintainer Bilder vom Emulator.

## Stufe 1 im Überblick (bei Freigabe von A)

1. Seite „Erweiterte Anpassung“ mit Warnung, Abbild (Ebenen-Segmente), Dialog je Taste, Liste der Änderungen, „Alles zurücksetzen“; Zeile mit Statuswort auf „Tasten und Darstellung“.
2. Zweitzeichen je Buchstabe frei wählen (#1), Symbolebenen umordnen (#2) nur als Tausch, Ziffernblock Telefon/Rechner (#3).
3. Prüfungen: E mit `settings` und `typing` plus neuer Prüfschritt (Belegung ändern, auf der Tastatur tippen, zurücksetzen); R: Render der Seite in Hoch-/Querformat und 130 % Schrift. Korrektur-Replays unverändert, weil keine Korrektur-Datei berührt wird (K: Diff zeigt keine Änderung an `TouchDecoder`, `SpaceCorrection`, `FuzzyRepair`, `Predictor`).

Keine Stufe 2 mit Buchstaben-Tausch (Entscheidung vom 04.12.2026). Weitere Ideen aus der Tabelle (#4 Akzent-Reihenfolge, #5 Taste neben der Leertaste) nur nach eigener Rücksprache.
