# Satz – Design System 1.0

Verbindliche visuelle Grundlage für die Android-Tastatur **Satz** und ihre Companion-App
(Einstellungen, Intelligence, Training, Diagnose, Diktat).

- **Werte:** [`DESIGN_TOKENS.json`](DESIGN_TOKENS.json) (maschinenlesbar, die einzige Quelle für Zahlenwerte)
- **Themes & Matrix-Analyse:** [`THEMES_AND_MATRIX.md`](THEMES_AND_MATRIX.md)
- **Referenzen:** `references/` (Original-Screenshots mit Erläuterung, nur im privaten Arbeitsstand)
- **Umsetzung in Satz (Java):** `app/src/ink/satz/Style.java` (Tokens), `Kit.java` (Komponenten), `Charts.java` (Visualisierungen), `Insights.java` (Datenverträge). Bedienung: [`DESIGN_HANDOFF.md`](DESIGN_HANDOFF.md)
- **Entscheidungen:** [`DECISIONS.md`](DECISIONS.md)
- **Visuelle Vorschau:** [`preview/specimen.html`](preview/specimen.html) (im Browser öffnen, Theme umschaltbar)

Das Dokument ist in drei Ebenen gegliedert. Das ist die wichtigste Idee des Systems:

| Ebene | Inhalt | Austauschbar? |
|---|---|---|
| **1. Designsprache** | Prinzipien, Layout, Formen, Komponenten, Hierarchie, Visualisierungs-Grammatik, Motion, Iconsprache | Nein – gilt immer |
| **2. Theme** | Farbrollen + Schriftrollen (`satz` = Standard, `matrix` = optional) | Ja – über Tokens |
| **3. Inhalt / Daten** | Texte, Zahlen, Zustände | Muss echt sein (Abschnitt 9) |

Code darf niemals Hex-Werte oder Schriftnamen direkt verwenden, sondern nur **Rollen**
(`textSecondary`, `accent`, `metricLarge` …). Dann ist ein Theme-Wechsel eine Ein-Zeilen-Änderung.

---

## 1. Charakter in einem Satz

> **Ein ruhiges, tiefschwarzes Instrument, das sichtbar mitdenkt.**

Satz wirkt wie ein präzises technisches Gerät: viel Schwarz, wenige klar abgegrenzte Flächen,
eine einzige weiche Akzentfarbe (Lavendel) und Daten, die wie Messwerte eines lebenden
Systems dargestellt werden. Futuristisch durch Präzision und Zurückhaltung, nicht durch
Neon, Glas oder Effekte.

### Prinzipien

1. **True Black.** Der Hintergrund ist immer `#000000`. Flächen heben sich in kleinen
   Graustufen ab (`#151515` → `#222222` → `#292929`). Keine Schatten, keine Verläufe als Fläche.
2. **Flach und rund.** Großzügig gerundete Karten (24 dp), keine Rahmen um Karten, keine Elevation.
3. **Ein Akzent.** Lavendel `#BCA9EF` ist die Markenfarbe. Mint, Blau, Amber und Koralle sind
   *Bedeutungsfarben* (positiv, Info, warm/Warnung, negativ) und erscheinen klein:
   als Icon, Punkt, Balken oder einzelnes Wort, nie als große Fläche.
4. **Zwei Stimmen.** Monospace (JetBrains Mono) ist die *technische Stimme*: Titel, Kennzahlen,
   Scores, analysierte Wörter. Sans ist die *erklärende Stimme*: Beschreibungen und Fließtext.
   Im Matrix-Theme spricht alles mit der technischen Stimme.
5. **Daten statt Dekoration.** Jede Visualisierung bildet echte, lokal erfasste oder abgeleitete
   Daten ab. Kein Wert ist erfunden, keine Animation täuscht Aktivität vor (Abschnitt 9).
6. **Privat sichtbar machen.** Vertrauen wird gestaltet: lokale Verarbeitung wird ruhig, aber
   konsequent kommuniziert (Footer „stays on your device“, Pill „On-device“, Status „Local“).
7. **Ruhige Bewegung.** Animation erklärt Zustandsänderungen oder zeigt echte Aktivität,
   sonst steht alles still.

---

## 2. Farbe (Rollen)

Konkrete Werte pro Theme stehen in `DESIGN_TOKENS.json → theme.<name>.color`. Hier die Bedeutung:

| Rolle | Satz-Wert | Verwendung |
|---|---|---|
| `background` | `#000000` | Bildschirmhintergrund, Systemleisten (edge-to-edge) |
| `surface` | `#151515` | Alle Karten und Kacheln |
| `surfacePressed` | `#1E1E1E` | Gedrückte Karte/Zeile, Skeleton |
| `surfaceRaised` | `#222222` | Element *in* einer Karte: Tasten in Visualisierungen, verschachtelte Panels |
| `surfaceHigh` | `#292929` | Pills, Chips, Balken-Tracks |
| `surfaceAccent` | `#1B1723` | Genau **eine** Hero-Karte pro Bildschirm (z. B. „Personal Engine“) |
| `outline` | `#292929` | Trennlinien in Listen, Chart-Raster |
| `outlineStrong` | `#333333` | Tastenumrisse, dichte Trenner |
| `outlineAccent` | `#3A3049` | Umriss/Konnektoren auf Akzentflächen |
| `outlineEmphasis` | `#444444` | Hervorgehobene Tastenumrisse (Einzeltasten-Analyse) |
| `textPrimary` | `#EEEEEE` | Titel, Werte, Zeilentitel |
| `textSecondary` | `#AAAAAA` | Untertitel, Labels, Achsen, Status-Text |
| `textTertiary` | `#858585` | Indizes („01“), Fußnoten, deaktivierte Hinweise |
| `textOnAccent` | `#000000` | Text/Icons auf `accent`-Flächen (Primär-Button) |
| `accent` | `#BCA9EF` | Icons in Kacheln, Linien, aktive Balken, Fokus, Auswahl |
| `accentStrong` | `#B4A1E4` | Dichte Datenmarken (Waveform, Balken #1) |
| `accentHighlight` | `#C5B0F4` | Gedrückter/hervorgehobener Akzent |
| `accentMuted` | `#65577F` | Nachrangige Datenmarken (Balken #2, #3) |
| `accentDim` | `#3F3A4C` | Inaktive Datenmarken (noch nicht abgespielt, außerhalb des Zeitfensters) |
| `accentContainer` | `#2B2438` | Icon-Kacheln, runder Mic-Button, tonale Buttons |
| `positive` | `#8ED0AC` | „aktiv“, „lernt“, Anstieg, angewandte Korrektur, gelernter Mittelpunkt |
| `positiveText` | `#A2D8B6` | Große positive Wörter (beste Korrektur) |
| `info` | `#93B9E7` | Informativ, Vorhersage, Wortschatz |
| `warning` | `#E0BB88` | Hinweise („Correction not applied“), warme Kategorie (Diktat, Tastatur) |
| `negative` | `#EC9D96` | Fehlerhafte Rohinput-Darstellung, Fehler, destruktive Aktionen |
| `track` | `#292929` | Hintergrund von Score-/Fortschrittsbalken und Slidern |
| `chartGrid` | `#292929` | Gestrichelte Rasterlinien |
| `chipBackground` | `#292929` | Chips/Segmente (Matrix: `#121A14`) |
| `heatGlow` | `#9B83C9` | Dichte-Glow in Touch-Visualisierungen |
| `sampleDot` | `#E4D5FA` | Einzelne Touchpunkte (75 % Deckkraft) |
| `keyCenter` | `#EEEEEE` | Markierung der geometrischen Tastenmitte |

**Feature-Farben** (nur in Daten-/Statistik-Kontexten; Navigationslisten nutzen überall `accent`):
Engine & Touch → `accent` · Korrektur → `positive` · Vorhersage & Wortschatz → `info` ·
Diktat & Tastenanschläge → `warning`.

**Regeln**
- Text immer nur in den drei Textrollen oder einer Bedeutungsfarbe. Kontrast auf `surface`:
  Primary 15.7:1, Secondary 7.9:1, Tertiary 4.6:1, alle Bedeutungsfarben ≥ 8.5:1.
- Bedeutung nie allein über Farbe: Status hat immer Text, Icon oder Position dazu
  (wichtig im Matrix-Theme, in dem Text grün ist).
- Dynamic Color / Material You wird **nicht** verwendet; die Identität ist fest.
- Akzentfläche (`surfaceAccent`) sparsam: höchstens eine Hero-Karte pro Screen.

---

## 3. Typografie

Zwei Schriftrollen (Theme-abhängig, siehe Tokens `theme.<name>.font`):

| Rolle | Satz-Theme | Matrix-Theme |
|---|---|---|
| `display` (technische Stimme) | JetBrains Mono | JetBrains Mono |
| `text` (erklärende Stimme) | Inter 4.1 | JetBrains Mono |

JetBrains Mono (OFL 1.1) liegt als TTF in `app/assets/fonts/` (Regular 400, Medium 500, Bold 700); Lizenz in `app/assets/JETBRAINS-MONO-OFL.txt`.
Inter 4.1 (OFL 1.1) ist die feste Sans der App und liegt ebenfalls dort (Regular 400, Medium 500, SemiBold 600, Bold 700,
unveränderte statische TTFs aus dem offiziellen Release); Lizenz in `app/assets/INTER-OFL.txt`. Damit sieht der Fließtext
auf jedem Gerät gleich aus, auch wenn Samsung, Xiaomi und andere Hersteller eine eigene System-Sans mitbringen.
Fehlt eine Schriftdatei, fällt `Style.sans()` auf die System-Sans zurück. Die Tastatur nutzt weiterhin die System-Sans (siehe `DECISIONS.md`).

| Stil | Größe/Zeile (sp) | Gewicht | Rolle | Beispiel aus den Referenzen |
|---|---|---|---|---|
| `screenTitle` | 30/36 | 700 | display | „Settings“, „Learning activity“ |
| `heroTitle` | 24/30 | 700 | display | „Personal Engine“ in der Hero-Karte |
| `metricLarge` | 32/36 | 700 | display | „24,816“, „94.2%“, „02:48“ |
| `metricMedium` | 24/28 | 700 | display | „Available“, „8.4 ms“, „+8.2%“ |
| `wordLarge` | 26/32 | 700 | display | „Pershmokeiz“ → „Persönlichkeit“ |
| `word` | 15/20 | 500 | display | Ein getipptes Wort als Sache in einer Liste: „eigntlich“ über „eigentlich“, Kürzel „mfg“ |
| `sectionTitle` | 15/20 | 700 | text | „Candidate ranking“, „Learning sources“ |
| `rowTitle` | 15/20 | 600 | text | „Intelligence“, „NVIDIA Parakeet“ |
| `body` | 14/20 | 400 | text | Beschreibungen |
| `bodySmall` | 13/18 | 400 | text | Untertitel in Zeilen |
| `label` | 13/16 | 500 | text | „Touch samples“, „Training accuracy“ |
| `dataSmall` | 13/16 | 500 | display | „0.78“, „64%“, „0.6.0“, „↗ 6.8 pp“ |
| `axis` | 12/16 | 400 | display | „Mon … Sun“ |
| `overline` | 12/16, +0.06em, VERSALIEN | 500 | display | „PERSONAL EXPERIENCE“, „YOUR KEYBOARD, EVOLVING“ |

**Regeln**
- Zahlen sind immer tabellarisch (`fontFeatureSettings = "tnum"` bei Sans; Mono ist es von Natur aus).
- Zahlen werden mit der Locale des Geräts formatiert (`24.816` auf Deutsch). Die englische
  Formatierung in den Referenzen ist nur Beispiel.
- Hierarchie entsteht über Größe + Gewicht + Textrolle, nicht über Farbe.
- Ein Screen hat genau einen `screenTitle`. Kennzahlen sind das zweitgrößte Element.
- Unterstützt Schriftskalierung: Layouts umbrechen statt abzuschneiden; Kennzahlen dürfen ab
  Font-Scale > 1.3 auf `metricMedium` zurückfallen.

---

## 4. Layout, Abstände, Formen

**Raster:** 4 dp. Ausnahme: `gridGap = 10 dp` zwischen Karten (aus den Referenzen gemessen).

| Token | Wert | Wo |
|---|---|---|
| `screenHorizontal` | 16 | Seitenrand links/rechts |
| `contentMax` | 640 | Größte Inhaltsbreite einer Seite (plus Seitenrand); breiter (Tablet, Fold) steht die Spalte samt Kopfleiste in der Mitte |
| `screenTop` | 24 | Oberkante → Titel (unter der Statusleiste) |
| `titleToContent` | 16 | Titelblock → erste Karte |
| `gridGap` | 10 | Zwischen Karten und Kacheln (vertikal und horizontal) |
| `sectionGap` | 24 | Vor einem Overline-Abschnittslabel |
| `overlineToCard` | 10 | Overline → Karte (= `gridGap`) |
| `cardPadding` | 20 | Innenabstand großer Karten |
| `tilePadding` | 16 | Innenabstand halbbreiter Kacheln |
| `iconToText` | 16 | Icon-Kachel → Textspalte |
| `inlineGap` | 8 | Icon + Label, Punkt + Label |

**Radien:** Karten 24 · verschachtelte Panels/Hero-Icon-Kachel/Tasten 14 · Icon-Kachel 12 ·
Chips 8 · Pills, Balken, runde Buttons, Punkte voll rund.
Faustregel: Innenradius = Außenradius − Innenabstand (nie größer als der Container).

**Größen:** Icon inline 20 · klein 16 · in Kachel 22 · Top-Bar-Aktion 24 · Chevron 18 ·
Icon-Kachel 40 · Hero-Icon-Kachel 48 (Glyph 26) · runder Button 56 · Statuspunkt 6 · Pill-Höhe 28 ·
Listenzeile min. 72 · Touch-Target min. 48.

**Screen-Aufbau (immer gleich)**

```
┌ background #000 ─────────────────────────┐
│ [‹]  Screen Title (screenTitle)   [icon] │  Top-Bar: Aktion 24dp textSecondary, oder
│                                          │  Feature-Icon in accent (z. B. Touch)
│ Optionaler Untertitel (body, secondary)  │  oder Overline ÜBER dem Titel
│                                          │
│ ┌ Hero-Karte (surface / surfaceAccent) ┐ │  wichtigste Aussage + Visualisierung
│ └──────────────────────────────────────┘ │
│ ┌ Kachel ────────┐ ┌ Kachel ───────────┐ │  2er-Raster, gridGap 10
│ └────────────────┘ └───────────────────┘ │
│ ┌ Navigationszeile ───────────────── › ┐ │  „Your personal data“
│ └──────────────────────────────────────┘ │
│        🛡 All intelligence stays local.   │  Privacy-Footer (optional)
└──────────────────────────────────────────┘
```

---

## 5. Iconografie (Lucide)

- Ausschließlich **Lucide** (ISC-Lizenz), Version `lucide-static 1.66.0`.
  77 kuratierte Icons liegen als SVG und als fertige Android-VectorDrawables in `assets/lucide/`.
  Weitere Icons: `docs/design/tools/lucide_to_vector.py` (siehe `assets/lucide/README.md`); in der App liegen sie unter `app/res/drawable/ic_lucide_*.xml`.
- Stil: 24er-Viewport, Strich 2, runde Enden und Ecken, keine Füllung. Nie Icons anderer
  Bibliotheken mischen, nie Material Icons.
- Farbe kommt über Tint: in Icon-Kacheln `accent`, in Daten-Kontexten die Feature-Farbe,
  Aktionen/Chevrons `textSecondary` bzw. `textTertiary`.

| Konzept | Lucide-Name | Konzept | Lucide-Name |
|---|---|---|---|
| Personal Engine / Intelligence | `brain` | Touch | `fingerprint-pattern` |
| Korrektur | `spell-check` | Vorhersage | `text-cursor-input` |
| Diktat | `mic` | Stimme/Waveform | `audio-lines` |
| Tastatur | `keyboard` | Darstellung | `palette` |
| Haptik | `vibrate` | Training | `graduation-cap` |
| Diagnose | `square-activity` | Datenschutz | `shield-check` |
| Persönliche Daten | `database` | Wortschatz | `book-open` |
| Genauigkeit | `crosshair` | Tastenverschiebung | `move` |
| Geschwindigkeit/Latenz | `zap` | Modell/Engine-Hardware | `cpu` |
| Sprache | `languages` | Filter/Einstellungen | `sliders-horizontal` |
| Zeitraum | `calendar-days` | Hinweis | `circle-alert` |
| Navigation | `chevron-right`, `chevron-left` | Detail öffnen | `arrow-up-right` |
| Mehr | `ellipsis` | Suche | `search` |
| Zurücksetzen | `rotate-ccw` | Löschen | `trash-2` |
| Trend | `trending-up` | Pfeil zwischen Input→Kandidat | `arrow-down` |
| Unterstützen (Spende) | `heart` | | |

---

## 6. Komponenten

Jede Komponente ist theme-neutral beschrieben (nur Rollen). Die Namen hier (`SatzCard`, `StatTile` …) sind
Designnamen; in Satz entsprechen ihnen die Factory-Methoden in `Kit.java` (Zuordnung: `DESIGN_HANDOFF.md` §3.1,
z. B. `SatzCard` → `Kit.card`, `SettingsRow` → `navRow`/`bareRow`). Visuelle Beispiele in `preview/specimen.html`.

### 6.1 Karte (`SatzCard`)
`surface`, Radius 24, Padding 20 (Kachel: 16), **kein Rahmen, kein Schatten**.
Varianten: **Standard** · **Hero** (wichtigste Karte oben, meist mit Hero-Icon-Kachel; Fläche `surface`, oder `surfaceAccent` für die eine zentrale Karte des Screens, in Satz die Personal Engine: auf Start als Karte mit Lernstatus, unter Intelligenz mit dem Tippbild – höchstens 1× pro Screen) ·
**Klickbar** (gedrückt: `surfacePressed` + Scale 0.98; trailing `chevron-right` oder
`arrow-up-right` oben rechts in `textTertiary`).
Innerer Trenner: 1 dp `outline`, volle Innenbreite.

### 6.2 Icon-Kachel (`IconTile`)
40 dp, Radius 12, `accentContainer`, Icon 22 dp in `accent`. Hero-Variante 48 dp / Radius 14 / Icon 26 dp.
Steht links von Titel/Untertitel, vertikal zentriert.

### 6.3 Listen-Gruppe & Navigationszeile (`SettingsGroup`, `SettingsRow`)
Mehrere Zeilen in **einer** Karte; zwischen Zeilen 1 dp `outline` (volle Innenbreite).
Zeile: [IconTile] 16 [Titel `rowTitle` / Untertitel `bodySmall` secondary] … [Trailing].
Trailing: `chevron-right` 18 dp tertiary · Statuswort (`dataSmall`, secondary, z. B. „Local“) ·
Wert · Switch. Mindesthöhe 72. Über Gruppen ein **Overline**-Label („TOOLS & PRIVACY“).
**Variante „bare icon“:** In sekundären Listen und einzelnen Navigationskarten steht statt der Kachel ein freies 20-dp-Icon in `accent` (Ref. 04 „Personal touch profile“, Ref. 05 „Your personal data“, Ref. 06 Modell/Sprache). Regel: Hauptlisten der Einstellungen = Kachel, alles andere = bare icon.
**Nicht verfügbar** (`Kit.disable`): Eine Zeile, die gerade nichts bewirken kann, weil ihr Oberschalter aus ist, bleibt an ihrem Platz und tritt zurück: Titel `textTertiary`, Icon und Trailing mit 38 % Deckkraft (`opacity.disabled`), keine Druckfläche, kein Klick. Der Untertitel bleibt `textSecondary` und sagt, wodurch die Zeile wieder gilt. Erste Verwendung: „Persönliche Angaben lernen“ unter „Vorschläge und Lernen“, solange „Aus getippten Wörtern lernen“ aus ist; TalkBack liest die Zeile als nicht verfügbaren Schalter.
**Wert neben dem Titel** (`valueRow`): Der Wert steht rechts in `dataSmall`. Passen Titel und Wert nicht nebeneinander (große Schrift, langer Wert), rückt der Wert unter den Titel. Er wird nicht gekürzt, und der Titel bricht nicht mitten im Wort.
**Statuswort** (`statusRow`): steht rechts auf der Höhe des Titels, der Untertitel darunter hat die volle Breite. Passt das Wort nicht neben den Titel, rückt es unter ihn.
**Aktionszeile** (`actionRow`): Zeile einer Gruppe, die etwas anlegt oder mehr zeigt („Wort hinzufügen“, „Alle 120 anzeigen“). Titel in `accent`, davor optional ein freies Icon, kein Chevron. Anlegen steht als erste Zeile der Liste, zu der es gehört.
**Overline mit Anzahl** (`sectionLabel(parent, text, count)`): Rechts neben der Overline steht die Zahl der Zeilen der Gruppe in `dataSmall` `textTertiary`.

### 6.4 Kopfbereich einer Karte (`CardHeader`)
[IconTile] [Titel `sectionTitle` / Status] … [Aktion]. Status = `StatusDot` + Text
(„● Actively learning“) oder nur Text (`textSecondary`). Rechts optional Pill oder Statuswort.
Bricht der Status um, steht der Punkt auf Höhe der ersten Zeile.

### 6.5 Kennzahl-Kachel (`StatTile`)
Halbe Breite im 2er-Raster. Variante A (Dashboard): Icon 22 dp in Feature-Farbe oben →
Wert `metricLarge` → Label `label` secondary. Variante B (Detail): Icon → Label → Wert.
Innerhalb eines Rasters nur eine Variante. Werte ohne Daten: „—“ + Label, nie 0 vortäuschen.

### 6.6 Kennzahl-Kopf (`MetricHeader`)
Label (`label`, secondary) → Wert `metricLarge` + Delta (`dataSmall`, `positive`/`negative`,
mit `trending-up`/`↗`) auf derselben Grundlinie. Delta nur mit definierter Vergleichsbasis
(„vs. previous 7 days“ im Detail oder Tooltip).

### 6.7 Statuspunkt (`StatusDot`)
6 dp Kreis. `positive` = aktiv; `textTertiary` = pausiert/aus; `warning` = eingeschränkt;
`negative` = Fehler. Pulsiert (Ambient-Motion) **nur**, wenn der Prozess wirklich gerade läuft.

### 6.8 Pill / Statuswort
Pill: Höhe 28, voll rund, `surfaceHigh`, Text `dataSmall` `textSecondary` („On-device“).
Statuswort ohne Hintergrund rechts im Kartenkopf (passt es bei großer Schrift nicht neben Titel und Status, steht es darunter, bündig mit dem Titel): `dataSmall` `textSecondary`
(„Ready“, „Adaptive“, „Local“).

### 6.9 Score-Balken & Rangliste (`ScoreBar`, `RankingRow`)
Zeile: Index `dataSmall` tertiary („01“) · Wort `rowTitle` · Score rechts `dataSmall` in `accent` (alle Ränge, wegen Kontrast).
Darunter Balken 6 dp, Track `track`, Füllung: Rang 1 `accentStrong`, sonst `accentMuted`.
Für Verteilungen („Learning sources“): Name links, Prozent rechts, Füllung in Kategoriefarbe
in der Reihenfolge `accent → info → positive → warning → negative`.
Unter der Liste eine Fußzeile, was die Zahl ist („Internal ranking scores“).

### 6.10 Signal-Liste (`SignalRow`)
Key-Value-Zeilen ohne Trenner: Name `body` primary links, Zustand `dataSmall` tertiary rechts
(„Evaluated“, „Available“, „Not available“). Fehlende Fähigkeiten werden **gezeigt**, nicht versteckt.
Passen Name und Zustand nicht nebeneinander (große Schrift), steht der Zustand unter dem Namen; ebenso der Wert
einer Faktenzeile (`factRow`).

### 6.11 Hinweis (`InlineNotice`)
Icon `circle-alert` 16 dp + Titel in `warning` (bzw. `negative`/`info`), darunter Erklärung `body`
secondary. Inline in einer Karte, keine eigene farbige Fläche.

### 6.12 Erkenntnis-Karte (`InsightCard`)
Label (`label`, secondary) → Titel `sectionTitle` → Erklärung `body` secondary.
Für abgeleitete, menschenlesbare Aussagen („Consistent rightward deviation“) – nur, wenn
die Aussage statistisch gedeckt ist (Mindeststichprobe, siehe 9).

### 6.13 Privacy-Footer
Zentriert, `shield-check` 16 dp (optional) + `label` in `textSecondary`, 16 dp unter dem letzten Element.
Läuft der Text über mehrere Zeilen, bleiben die Zeilen zentriert. Der Textblock ist dann nur so breit wie
seine längste Zeile, damit das Icon direkt davor steht.
Text nennt konkret, was lokal bleibt („Your voice stays on your device.“).

### 6.14 Buttons & Steuerelemente (abgeleitet, nicht in den Referenzen)
- **Primär:** Höhe 48, voll rund, `accent`, Text `textOnAccent` (schwarz), `rowTitle`.
- **Tonal:** `accentContainer`, Text `accent`. **Text-Button:** nur `accent`-Text.
- **Destruktiv:** Tonal mit `negative`-Text; Bestätigung per Dialog-Karte (6.26).
- **Destruktive Zeile** (`destructiveRow`): letzte Zeile einer Gruppe, `trash-2` und Titel in `negative`, ohne Chevron. Löscht genau die Daten, die die Gruppe zeigt oder steuert; Bestätigung per Dialog-Karte (6.26).
- **Runder Aktionsbutton:** 56 dp, `accentContainer`, Icon 24 dp `accent` (Mic). Aktiv: Ring 2 dp `accent`.
- **Switch:** an = Track `accent`, Thumb `background`; aus = Track `surfaceHigh`, Thumb `textTertiary` (`satzSwitchColors()`).
- **Slider:** Track 4 dp `track`, aktiv `accent`, Thumb 20 dp `accent`; Wert rechts in `dataSmall` (`satzSliderColors()`).
- **Chips/Segmente:** Höhe 32, Radius 8, `chipBackground`; ausgewählt `accentContainer` + `accent`-Text.
- **Dialoge:** immer als Dialog-Karte (6.26), nie als Systemdialog.

### 6.15 App-Kopfkarte & Feature-Kachel
- **App-Kopfkarte** (Ref. 07, `AppHeaderCard`): Buchstaben-Kachel 48 dp („S“, `heroTitle` in `accent`), Name `heroTitle`, Claim `bodySmall` secondary, Version rechts `dataSmall`.
- **Feature-Kachel** (Ref. 05, `FeatureTile`): halbe Breite, Icon 22 dp in Feature-Farbe oben links, `arrow-up-right` 16 dp tertiary oben rechts, darunter Titel `rowTitle` + Untertitel `bodySmall` secondary.
- **Text-Kennzahlen** in Kacheln („Available“, „8.4 ms“) nutzen `metricMedium` statt `metricLarge`.

### 6.16 Leer-, Lade- und Fehlerzustände
- **Leer:** Icon 24 dp tertiary, Titel `sectionTitle`, eine Zeile Erklärung, *was* hier erscheinen wird
  und *wodurch* („Type for a few days – your touch map builds up locally.“). Visualisierung zeigt
  das leere Gerüst (Tasten, Achsen) ohne Daten.
- **Wenig Daten:** Visualisierung zeigen, aber mit Hinweis „Based on n = 37 touches – still learning“.
- **Laden:** statische Skeleton-Flächen `surfacePressed`; keine Spinner für < 300 ms.
- **Fehler:** `InlineNotice` mit `negative`, konkrete Ursache, ggf. Aktion.
- **Laden und Fehler sind zwei Zustände.** Solange ein Speicher öffnet, steht dort eine Zeile („wird geöffnet“),
  keine Zahl und kein Fortschrittsbalken. Lässt er sich nicht lesen, steht „nicht verfügbar“. Ein Fortschritt,
  der nie kommt, wird nicht gezeigt.

### 6.17 Tastaturoberfläche – bewusst außerhalb dieses Systems
Die Tastatur (Tasten, Sondertasten, Vorschlagsleiste, Tastatur-Palette und Akzentwahl) ist im
Design bereits final und wird **nicht** an dieses Designsystem angepasst. Das System gilt für die App:
Einstellungen, Intelligence, Diagnose, Training und alle Unterseiten.
Die Toolbar darf später punktuell angeglichen werden, aber nur nach ausdrücklicher Absprache mit dem Nutzer.
Tastaturdarstellungen *innerhalb* der App (z. B. Tippbild, Heatmap, Key-Offset-Karte) folgen weiter Abschnitt 7.

**Abbild der Leiste (Seite „Toolbar“).** Wo die App eine Einstellung der Tastatur zeigt, die man sonst erst auf der
Tastatur sähe, bildet sie das betroffene Stück ab, wie die Tastatur es zeichnet: dieselben Zeichen (`Style.Icon`, nicht
Lucide), dieselbe Reihenfolge und Gewichtung, auf der Fläche und in der Höhe der Leiste (42 dp), das erste Zeichen in
der gewählten Akzentfarbe, am Ende die Diktattaste mit ihrer Verlaufsfläche. Die Werte, die `Board` dafür benutzt,
stehen als Spiegel in `Style` (`STRIP_FILL`, `STRIP_H`, `STRIP_CELL`, `VOICE_FILL`, `VOICE_EDGE`, `VOICE_INK`,
`voiceKey`); die Palette der Tastatur bleibt, wie sie ist. Das Abbild liest dieselbe Einstellung wie die Tastatur (`tools`) und ändert sich mit jedem
Tipp; es ist kein Bedienelement und für TalkBack ein Satz, der die Reihenfolge nennt. Das Abbild zeigt die
Leiste eines gewöhnlichen Textfelds; was die Tastatur dort immer anfügt (Einstellungen, private Eingabe, Diktattaste),
steht mit im Abbild und wird darunter in einem Satz genannt. Ist die private Eingabe an, sagt ein `InlineNotice` in
derselben Karte, was die Tastatur stattdessen zeigt. In den Zeilen darunter
steht dasselbe Zeichen vor dem Namen des Werkzeugs und einer Zeile dazu, was es tut; ausgeblendete Werkzeuge stehen in
einer eigenen Gruppe. Die Leiste der Tastatur selbst bleibt unverändert.

**Leisten-Designs (`StripStyle`, Seite „Leiste“, seit 11.12.2026).** Ab Werk steht die Leiste auf dem Schwarz der Tastatur
mit Haarlinie, das erste Wort in der Akzentfarbe, Raster gedämpft und die Diktattaste still (Variante Schwarz, Maintainer nach dem
Telefontest von 0.10.2, auch für Bestandsnutzer ohne eigene Wahl). Klassisch bringt das bisherige Band mit Verlaufs-Diktattaste
zurück. Wählbar unter Design › Leiste sind vier
Varianten (Klassisch, Schwarz, Kapsel, Schlicht) und fünf Bausteine: Hintergrund bei Werkzeugen und bei Wörtern (Band,
Schwarz = Hintergrund der Tastatur, Kapsel in der Bandfarbe wie die Diktatleiste), Haarlinie unter schwarzer Leiste,
erstes Wort (Akzent oder heller und 600 mit den übrigen in `stripMuted`) und Diktattaste (Klassisch, Hell = Kapsel mit
Lucide `mic`, Still = nur `mic` in `stripPrimary`). Maße und Farben stehen in `Style` (`STRIP_CAPSULE_*`, `STRIP_LINE_*`,
`VOICE_LIGHT*`, `VOICE_QUIET_SIGN`). Schwarz gibt es nur, wo Text, gedämpfte Zeichen und Akzent der Leiste auf dem
Hintergrund 4,5:1 erreichen (`Look.stripOnBackground`), sonst bleibt still das Band und die Seite sagt es. Die Kapsel wird
nachgedunkelt, wo das Band sich kaum vom Hintergrund abhebt; die helle Taste und „Fertig“ kehren in hellen Designs ihre
Farben um. Geprüft in `CheckThemes.stripStyles`. Ein Tipp aufs Raster im leeren Feld öffnet den Bearbeiten-Modus der
Leiste (Sortieren, Ein/Aus, Lucide `palette` zur Seite „Leiste“, „Fertig“ am Platz der Diktattaste).

### 6.18 Kopfleiste und Navigation
- Der große Titel (`screenTitle`) scrollt mit dem Inhalt. Läuft er oben aus dem Bild, blendet eine **kompakte Leiste**
  ein: 56 dp, `background`, Haarlinie `outline`, Zurück und Titel in `barTitle` (Mono 16/20). Ihre Deckkraft folgt
  dem Scrollweg des Titels und ist voll, 20 dp bevor er ganz aus dem Bild ist; eine eigene Animation gibt es nicht.
  Der große Titel und sein Zurück verlieren im selben Maß an Deckkraft, sodass auf halbem Weg nie zwei Titel
  übereinander stehen. Berührungen und
  Screenreader übernimmt sie erst ab halber Deckkraft (`BAR_ACTIVE`), bis dahin gehören beide dem Inhalt darunter.
- Der Titel steht in der größten der Stufen 30, 26, 24 sp, die auf eine Zeile passt. Erst wenn auch 24 sp nicht
  reicht, bricht er um.
- **Zurück folgt dem Weg**, auf dem die Seite geöffnet wurde (Start → Intelligenz → Datenschutz → zurück zu
  Intelligenz). Ohne bekannten Weg (wiederhergestellter Zustand) gilt die natürliche Elternseite.
- Zurück stellt die Scrollposition der Elternseite wieder her. Baut sich eine Seite an Ort und Stelle neu auf
  (Schalter, Auswahl, Datenänderung), behält sie ihre Position und tritt nicht erneut ein.
- In der Titelzeile stehen keine dekorativen Icons. Rechts steht nur, was eine Aktion auslöst.

### 6.19 Statusstreifen (`StatusStrip`)
52 dp, `surface`, Radius 24: Statuspunkt, Aussage `rowTitle`, Wert `dataSmall` secondary, Chevron. Für einen
Zustand, der in Ordnung ist und keine Entscheidung verlangt („Aktive Tastatur · QWERTZ“). Verlangt der Zustand
eine Handlung, steht an seiner Stelle eine Karte mit `InlineNotice` und Primär-Button. Zwischen Aussage und
Wert bleiben mindestens 8 dp; reicht der Platz nicht, bricht die Aussage um.

### 6.20 Visueller Kartenkopf, Verweiszeile, Kleinzahl
- **`VisualHeader`:** Titel `sectionTitle` links, rechts optional Status mit Punkt und Chevron. Ohne Icon-Kachel,
  denn die Visualisierung darunter ist das Bild der Karte. Passen Titel und Status nicht nebeneinander (große
  Schrift, langer Status), rückt der Status unter den Titel.
- **`LinkRow`:** Zeile in einer Karte ohne Trenner: Titel `rowTitle`, Zahl `dataSmall`, Chevron, 48 dp. Führt
  dorthin, wo die gezählten Einträge einzeln zu sehen und zu löschen sind.
- **`MiniCount`:** Zahl `metricMedium` über Label; bis zu drei nebeneinander unter einer Visualisierung. Ohne
  Quelle „—“. Stehen alle auf null, entfällt die Reihe (ein leeres Bild sagt dasselbe). Passt eine Zahl nicht in
  ihre Spalte (große Schrift), stehen die Kleinzahlen untereinander.
- **Bestand** (`SettingsGroup` aus `valueRow`): je gespeicherter Datenart eine Zeile mit Icon, Name und echter
  Anzahl; jede Zeile öffnet die Seite, die diese Daten zeigt und löscht.

### 6.21 Schrittfolge (`Step`)
Nur für echte Abfolgen (Einrichtung). Alle Schritte bleiben sichtbar: erledigt = Haken in `positive` auf
`surfaceHigh`, aktuell = Nummer in `textOnAccent` auf `accent`, später = Nummer `textTertiary` im Umriss. Marker
28 dp. Nur der aktuelle Schritt zeigt seine Erklärung und trägt die Buttons.

### 6.22 Beweis (`Proof`)
Die Entscheidung der Korrektur als Buchstabenvergleich: getipptes Wort über dem besten Kandidaten, beide in
`wordLarge`. Buchstaben, die entfallen oder ersetzt wurden, stehen im getippten Wort durchgestrichen in
`negative`; neu hinzugekommene im Kandidaten unterstrichen in `positiveText`; gleiche bleiben `textPrimary`
(längste gemeinsame Teilfolge). Darunter das Urteil als `InlineNotice` und die Messwerte als `factRow`.

### 6.23 Trendzeile (`TrendRow`)
Label und echte Summe des Zeitraums (`metricMedium`) links, Sparkline der Tageswerte rechts (120 × 44 dp).
Jede Zeile hat ihre eigene Skala, damit eine große Reihe eine kleine nicht plattdrückt; verglichen wird die
Form, die Größe steht als Zahl daneben. Die Fußzeile der Karte nennt Zeitraum und diese Regel. Zählwerte
verschiedener Art (Korrekturen, Wörter, Berührungen) werden so gezeigt und nie als Anteile eines Ganzen.

### 6.24 Schreibblatt (`Sheet`)
Für die Tippübung: der Satz zum Abschreiben und die eigene Zeile in einer Karte, beide in `sentence` (Mono 20/28)
mit denselben Rändern, sodass das Getippte Buchstabe für Buchstabe unter der Vorlage steht. Die Vorlage beginnt
in `textSecondary`. Was richtig getippt ist, leuchtet in ihr in `accent` auf; ein abweichendes Wort steht in der
eigenen Zeile in `negative`, und die Zeile darunter nennt beide Schreibweisen. Die eigene Zeile liegt auf
`surfaceRaised` und ist so hoch wie die Vorlage. Cursor und Markierung sind `accent`. Der Button darunter ist
tonal und wird primär, sobald der Satz vollständig und richtig dasteht (`Kit.arm`): Eine Aktion wird erst dann
hervorgehoben, wenn sie der nächste Schritt ist. Das Blatt zeigt den Vergleich und erhebt dafür nichts Neues.

### 6.25 Listen eigener Daten (`TypedRow`, `PairRow`, `SearchField`)
Für Seiten, die zeigen, was Satz gelernt hat oder was man selbst eingetragen hat. Die Seite sagt in einem Satz, was
die Liste ist, ordnet die Zeilen danach, was Satz mit ihnen tut, und sagt unter jeder Gruppe in einer Zeile, was das ist.
Die Grenze zwischen den Gruppen ist die der Engine (`Vault.personal`, `Vault.practiced`, `Vault.knownMistake`) und keine
eigene der Oberfläche. Eine Schreibweise, die Satz als Tippfehler kennt, steht deshalb nie unter „Gelernt“, auch nach
vielen Tagen nicht, sondern in einer eigenen Gruppe „Als Tippfehler bekannt“ mit ihrem Ziel als Wert.
- **Wort als Sache:** Was getippt wird, steht in `word` (Mono 15/20): Tippfehler, Ziel, Kürzel. Was gelesen wird, bleibt Sans.
- **`TypedRow`:** Kürzel in `word` über seinem Text in `bodySmall` (höchstens zwei Zeilen), Chevron.
- **`PairRow`:** Tippfehler über dem Ziel, beide in `word` und markiert wie im Beweis (6.22): entfallene Buchstaben
  durchgestrichen in `negative`, hinzugekommene unterstrichen in `positiveText`. Rechts bis zu zwei Angaben in `dataSmall`
  (Tage, Sätze, „Zurückgenommen“). Passen Paar und Angaben nicht nebeneinander, stehen die Angaben linksbündig unter dem
  Paar. TalkBack liest die Zeile als einen Satz („eigntlich wird eigentlich, 4 Tage, 2 Sätze“).
- **`SearchField`:** ab zehn Zeilen. 48 dp, `surfaceRaised`, Radius 14, Lupe, Löschen-Knopf erst mit Text. Die Suche gilt
  für alles, was die Seite auflistet (Wörter und gemerkte Einträge), und folgt jedem Buchstaben; die Suchtaste legt nur
  die Tastatur weg. Das Feld lernt nicht und bekommt keine Vorschläge. Kein Treffer ist ein Leerzustand, der den
  Suchtext nennt. Verschwindet das Feld, weil die Liste unter zehn Zeilen fällt, endet auch die Suche. Ändert sich die
  Liste, während das Feld den Fokus hat, folgen nur die Gruppen darunter; der Rest der Seite baut sich neu auf, sobald
  das Feld den Fokus abgibt.
- **Lange Listen:** Eine Gruppe zeigt 40 Zeilen und darunter „n weitere anzeigen“ (`actionRow`): erst 40 weitere, dann
  jeweils doppelt so viele. Bleiben höchstens 10 übrig, stehen sie gleich mit da. Ein neuer Suchtext beginnt wieder bei 40.
- **Reihenfolge:** Gelerntes nach Gewicht (Tage, dann Name), Eigenes nach Alphabet in der Sprache des Geräts.
- **Löschen von allem** steht als eigene Gruppe am Ende der Seite (`destructiveRow`), nie über der Liste. Löscht die
  Zeile mehr, als die Liste zeigt (bei den gelernten Wörtern auch Wortverbindungen, Zählwerte und zurückgenommene
  Korrekturen), steht sie auch unter dem Leerzustand.
- **Angehalten:** Nutzt Satz eine Liste gerade nicht (Lernen aus, privater Modus, Korrektur beim Leerzeichen aus), steht
  das als `InlineNotice` in `warning` über der Liste, und die Zeilen unter den Gruppen, die sagen, was Satz mit den
  Einträgen tut, entfallen. Die Einträge bleiben sichtbar und löschbar.
- **Leer:** Leerzustand (6.16) mit dem, was hier erscheinen wird und wodurch. Wo man selbst etwas tun kann, trägt er
  einen Tonal-Button (Wort hinzufügen, Tippübung öffnen).
- **Hinweis im Suchfeld:** Passt er bei großer Schrift nicht in die Zeile, steht das kurze Wort („Suchen“) an seiner
  Stelle, statt abgeschnitten zu werden.

### 6.26 Dialog-Karte (`Ask`)
Was eine Seite zwischendurch fragt (einen Wert wählen, etwas Löschen bestätigen, einen Eintrag bearbeiten), steht auf
einer eigenen Karte am unteren Rand, in Reichweite des Daumens, während die Seite abdunkelt. Die Karte ist aus den
Teilen der Seiten gebaut und hat deren Maße; die Dialoge des Systems (`AlertDialog`) werden nicht verwendet.
- **Form:** `surface`, Radius 24 rundum, Seitenrand 16 wie die Karten der Seite, höchstens 480 dp breit und dann
  mittig. Innenabstand 20. Abdunklung des Systems (Schwarz, 60 %). Zurück und ein Tipp neben die Karte schließen sie.
- **Aufbau:** Titel in `sectionTitle` (für TalkBack Überschrift und Name des Fensters), optional eine Zeile `body` in
  `textSecondary`, dann der Inhalt, dann die Buttons. Titel und Buttons bleiben stehen; nur der Inhalt scrollt, wenn
  die Karte sonst nicht auf den Bildschirm passt. Bliebe dem Inhalt dabei weniger als zwei Zeilen Höhe (quer über der
  Tastatur, sehr große Schrift), wird nichts gestaucht: Die Karte behält ihre Höhe und scrollt als Ganzes, das Feld
  mit dem Cursor bleibt sichtbar.
- **Auswahl** (`Kit.choice`): je Option eine Zeile von 56 dp in `rowTitle`. Die aktuelle steht in `accent` mit `check`
  rechts und ist als ausgewählt gemeldet; vor dem Namen darf etwas stehen, das die Option zeigt (der Farbpunkt der
  Akzentfarbe). Ein Tipp wählt und schließt. Darunter „Abbrechen“ als Text-Button.
- **Frage** (`Kit.confirm`): Die Frage ist der Titel, eine Zeile darunter nennt bei Bedarf, was genau gemeint ist oder
  was danach gilt. Zwei Buttons: links „Abbrechen“ als Text, rechts die Antwort, die handelt. Löscht sie etwas, ist sie
  tonal auf `surfaceHigh` mit `negative`-Text und heißt wie das, was sie tut („Löschen“, „Vergessen“, „Beenden“).
- **Formular** (`Kit.ask`): Felder aus 6.14. Zwei oder mehr Felder tragen ihren Namen in `label` über sich, ein
  einzelnes nicht: Dann sagt der Titel, was es hält. Ein Fehler steht in `negative` unter dem Feld, das er betrifft,
  die Karte bleibt offen, der Cursor steht in diesem Feld, und der Fehler verschwindet, sobald dort wieder getippt wird. „Entfernen“ ist eine `destructiveRow` in der Karte und kein dritter Button: Speichern und
  Löschen liegen nicht nebeneinander. Eine Liste in der Karte (die Wortverbindungen eines gelernten Worts) besteht aus
  Zeilen mit `x` rechts; ihre Rückfrage ist eine zweite Karte über der ersten.
- **Buttons:** ein bis zwei, 48 dp hoch, nebeneinander in gleichen Hälften. Passt ein Wort nicht in seine Hälfte (große
  Schrift, lange Sprache), stehen sie untereinander, der handelnde oben; TalkBack liest sie dann in dieser Reihenfolge.
- **Tastatur:** Eine Karte für etwas Neues öffnet die Tastatur mit dem Fokus im ersten Feld. Wer etwas Bestehendes
  ändert, liest zuerst; die Tastatur kommt mit dem Tipp ins Feld. Die Karte steht über der Tastatur.
- **Geschützte Seiten:** Zeigt die Karte einen persönlichen Wert (Meine Angaben), trägt ihr Fenster denselben
  Aufnahmeschutz wie die Seite (`Ask.secure()`).
- **Drehen und Größe ändern:** Die Karte bleibt offen und behält, was getippt wurde. Die Einstellungen bauen sich
  dafür beim Drehen, Falten, Teilen des Bildschirms und beim Wechsel des Systemdesigns nicht neu auf, sondern ordnen
  sich nur neu an (`configChanges` im Manifest). Endet die Seite doch (andere Schriftgröße, andere Sprache), schließt
  sie ihre Karten mit (`Kit.closeCards`); Getipptes wird dabei nicht an das System übergeben und geht verloren.

### 6.27 Lesetext (Lizenzen und Nachweise)
Lange fremde Texte sind Seiten zum Lesen, keine Dialoge. Unter dem Titel steht der Dateiname in `dataSmall`
`textTertiary` (die Texte verweisen mit Dateinamen aufeinander), darunter der Text in `bodySmall` `textSecondary` direkt
auf dem Grund, ohne Karte.
- Zeilen, die für 80 Spalten umbrochen sind, fließen wieder zu Absätzen zusammen (`Settings.reflow`). Listen bleiben
  Listen: Zeilen mit Tabulator, Aufzählungen, Links, Copyright-Zeilen und alles Kurze bleibt, wie es ist. Am Wortlaut
  ändert sich nichts.
- Jeder Absatz ist ein eigener Text mit 12 dp Abstand zum vorigen (24, wo der Text mehr als eine Zeile frei lässt):
  TalkBack geht Absatz für Absatz. Listen ohne Leerzeile werden nach ganzen Zeilen geteilt.
- Der Text wird einmal von vorn nach hinten gelesen, in Stücken von etwa 8.000 Zeichen, das nächste zwei Bildschirme
  vor dem Ende; ein Stück endet vor einer Leerzeile, damit kein Absatz zerreißt. Der längste Nachweis (3,6 MB, eine
  Zeile mit 660.000 Zeichen) öffnet so schnell wie der kürzeste. Eine Leseseite ändert sich nicht und wird bei der
  Rückkehr in die App nicht neu aufgebaut.
- Auf „Über Satz“ stehen die Texte unter „Lizenzen und Nachweise“ nach Art (Daten und Modelle, Software, Schriften und
  Icons), je Art eine Aufklappzeile (6.28), anfangs geschlossen. Jede Textzeile sagt in einem Satz, wozu Satz das
  Genannte braucht, statt den Dateinamen zu zeigen.

### 6.28 Aufklappzeile (`Kit.disclosure`)
Eine Zeile einer Listen-Gruppe, die die Zeilen darunter an Ort und Stelle öffnet und schließt, für lange Listen
gleichartiger Einträge, die selten gebraucht werden. Freies Icon (20 dp), Titel, eine Unterzeile, die nennt, was
darin steht; rechts `chevron-down` in `textTertiary`, offen `chevron-up` (dasselbe Glyph gedreht, 180 ms
`move`, ohne Animationen sofort). Die inneren Zeilen und ihre Trenner beginnen auf der Höhe des Titels und bleiben bis
zum Rand drückbar. Öffnen schiebt den Inhalt darunter ohne weitere Bewegung; was unter den Bildschirmrand fällt, wird
hereingescrollt, die Zeile selbst bleibt sichtbar. Der Zustand hält, solange die App offen ist (zurück von einem Text
findet die Art offen). TalkBack: Button mit „ausgeklappt“/„eingeklappt“ und den Aktionen Ausklappen/Einklappen.

---

## 7. Datenvisualisierung

Alle Visualisierungen werden nativ gezeichnet (`View.onDraw` / Canvas) – keine Chart-Bibliothek.
Umsetzung: `Charts.java`; Daten kommen ausschließlich über die Verträge in `Insights.java`.

**Grammatik**
- Daten in `accent`, Kontext in Grau. Höchstens eine Hervorhebungsfarbe zusätzlich.
- Kein Rahmen um Plots, keine Y-Achse wenn nicht nötig; 3–4 gestrichelte Rasterlinien
  (1 dp `chartGrid`, Dash 4/6). X-Achsen-Labels `axis` `textSecondary` unter dem Plot.
- Jede Visualisierung hat eine Fußzeile: **was** + **Zeitraum** + **Stichprobe**, wo sie für die Aussage relevant ist
  („Learning activity · Last 7 days“, „Observed touch positions · n = 1,428“).

| Typ | Spezifikation | Datenquelle (Beispiel) |
|---|---|---|
| **Linien-/Flächenchart** | Linie 2.5 dp `accent`, runde Enden; Fläche `accent` 9 % Alpha; Interpolation **monoton kubisch** (kein Überschwingen). Die Wellen in Referenz 03 sind Dekoration und dürfen nicht künstlich erzeugt werden. | Tägliche Annahmerate von Korrekturen |
| **Sparkline** | Linie 2 dp, gerade Segmente, Fläche 9 %, Punkt am letzten Wert; ohne Achsen; in Karten neben einer Kennzahl oder in einer Trendzeile (6.23), dort in der Bedeutungsfarbe der Reihe. | Tagessummen der Lernaktivität |
| **Balken/Score** | 6 dp, voll rund, Track `track` (siehe 6.9). | Kandidaten-Scores, Lernquellen-Anteile |
| **Waveform** | Vertikale Kapseln 4 dp breit, 4 dp Abstand (auf großen Flächen bis 6/5 dp), symmetrisch zur Mittellinie; Höhe = echte RMS-Amplitude; abgespielt/aufgenommen `accentStrong`, Rest `accentDim`. Idle: flache Mindesthöhe, keine Fake-Bewegung. Variante „Aktivitätssignatur“ (Ref. 02): Deckkraft nimmt zu den Rändern ab (`accentDim` → `accentStrong` → `accentDim`); Höhen = echte Aktivität je Zeitabschnitt, nicht Zufall. | Mikrofonpegel beim Diktat |
| **Touch-Heatmap** | Tasten als `surfaceRaised`-Rechtecke (Radius ≈ 0.22 × Tastenbreite, 1 dp `outlineStrong`); Dichte als weicher radialer Glow (`lavender-500`, Alpha 0.3–0.9 ∝ √(n / nmax), Radius max(0.6× Tastenbreite, 3σ), höchstens 1.1× Tastenbreite; Tasten unter 30 Samples nur Punkte, kein Glow) aus den echten Touchpunkten (Gauß-Fit je Taste: Mittelpunkt = Mittelwert, Radius ∝ Streuung, Intensität ∝ √(n / nmax); alternativ vorberechnete Kerndichteschätzung); darüber **nur falls Roh-Samples bewusst gespeichert werden** Einzelpunkte 2 dp `sampleDot` 75 % (max. ~40 je Taste). Satz speichert aus Datenschutzgründen keine Rohkoordinaten: Standard ist der Glow aus aggregierter Statistik je Taste (Mittelwert x/y, Streuung, n) **ohne Punkte** – Punkte dürfen nie aus der Statistik nachsimuliert werden. Dichte-Legende mit 5 Punkten steigender Deckkraft. | Aggregat je Taste: Mittelwert x/y, Streuung, n (Rohpunkte nur mit bewusster Entscheidung) |
| **Tastenanalyse** | 3 Tasten groß (Radius ≈ 0.22 × Tastenbreite, Umriss `outlineEmphasis`); Tastenmittelpunkt = Ring 1.5 dp `keyCenter` (in der Legende als Punkt); gelernter Mittelpunkt = gefüllter Punkt `positive` 6 dp; Verschiebung = gestrichelte Linie `positive`; Streupunkte nur unter derselben Bedingung wie bei der Heatmap. | Mittelwert/Kovarianz der Touches je Taste |
| **Key-Offset-Karte** | Ganze Tastatur wie Heatmap, aber pro Taste nur der *gelernte Versatz*: Marker 6 dp an der Offset-Position, gestrichelte Linie zur Tastenmitte (Ring `keyCenter`). Zustand je Taste: aktiv (Schwellen erfüllt) = `positive`; in Kalibrierung = `textTertiary` + Hinweis; keine Daten = nur Taste. Tastenfüllung optional nach n gestuft (`surfaceRaised` → `accentDim`), Legende „Samples“. Nur die Achse(n) zeigen, die wirklich gemessen werden (Satz 0.6: nur horizontal). | Gelernter Offset je Taste, n, Aktiv-Schwelle |
| **Tippbild** (`TypingPortrait`) | Das Bild der Personal Engine unter Intelligenz (nicht auf Start, siehe `DECISIONS.md` 2026-12-01): die eigene Tastatur im aktiven Layout, jede Taste leuchtet so stark, wie sie gezählt wurde. Tastenkappen `accentContainer` (auf der Hero-Fläche) bzw. `surfaceRaised`; je belegtem Zählfeld (9 × 7 je Taste) ein weicher additiver Glow `heatGlow`, Stärke ∝ √(Feldwert / größter Feldwert), Radius 1,6 × Feldmaß, ab der halben Stärke ein heller Kern in `sampleDot`. Der Buchstabe steht in der Tinte, die über seinem Licht den höheren Kontrast hat: `textPrimary`, auf den hellsten Tasten `background`. Unter 30 Berührungen leuchtet eine Taste noch nicht: ihre Kappe wird mit jeder Berührung etwas wärmer (bis 40 % des Wegs zu `accentMuted`, `PORTRAIT_WARM`) und zeigt damit, wie oft, aber nicht wo; Buchstaben unberührter Tasten sind `textSecondary`. Das Bild zeigt damit auch, wo auf einer Taste die Finger landen, aus denselben Zählfeldern wie die Heatmap: keine Einzelpunkte, kein Text, keine Reihenfolge. Leer: das unbeleuchtete Gerüst mit einer Zeile, wodurch es sich füllt. Erscheint einmal je Seitenaufruf (600 ms). Die Module mit ihrem Zustand stehen als Liste darunter („Bausteine“), nicht mehr als Diagramm. | `Insights.TouchStats` des meistgenutzten Profils |
| **Wirkungsbalken** (`EffectBar`) | Zwei Werte auf derselben festen Skala 0–100 %: Ring = ohne Gelerntes, gefüllter Punkt = mit Gelerntem, dazwischen ein Balken (`accentStrong`, bei einem Rückgang `warning`); Marken bei 0, 50, 100. Der Punkt wandert einmal vom Ring zu seinem Wert. Eine Zeile erscheint erst, wenn ihre eigene Stufe im Zeitraum 100 Wörter hat (`MIN_EFFECT_WORDS`); die Fußzeile nennt die Spanne der n, die Beschreibung jeder Zeile ihr eigenes. Hat keine Stufe 100, steht nur der Stand „n von 100“. Beide Werte stammen aus denselben Wörtern, daher ohne Vergleichszeitraum. | Schattenzähler in `Insights.EngineStats` (`Effect`) |
| **Schrittleiste** (`StepRail`) | Ein Segment je Schritt einer festen, kurzen Folge (die zehn Sätze der Tagesübung): erledigt `accent`, aktuell `accentMuted`, später `track`; 6 dp hoch, voll rund, 4 dp Abstand. Das zuletzt erledigte Segment füllt sich einmal (300 ms). Die Zahl steht als Text daneben („Satz 4 von 10“), die Leiste selbst bleibt für Screenreader stumm. | Position in der Tagesübung (`practiceIndex`) |
| **Dichte-/Aktivitätsraster** (Erweiterung) | Quadrate 10 dp, Radius 3, Stufen `accentDim → accentMuted → accent`. | Schreibaktivität je Tag/Stunde |
| **„Zuletzt gesehen“-Verteilung** | Balken je Tag (kein Linienchart – es ist keine Zeitreihe), Beschriftung „Einträge, zuletzt gesehen am …“. Nur verwenden, solange kein echtes Tagesprotokoll existiert. | Letzter Beobachtungstag je Lerneintrag |

---

## 8. Motion & Mikrointeraktionen

Dauern/Easing in `DESIGN_TOKENS.json → motion`. Umgesetzt in `Kit.enter`, `Kit.count`, den Charts und
`Style.enter()`/`Style.move()`. `Kit.entering` ist nur für den einen Seitenaufbau nach einer Navigation wahr.

| Anlass | Verhalten |
|---|---|
| Drücken | Scale 0.98 + `surfacePressed`, 90 ms; Haptik `KEYBOARD_TAP`/`CLOCK_TICK` dezent |
| Screen-Eintritt (vorwärts) | Blöcke der Seite faden ein + 8 dp nach oben, 300 ms decelerate, Stagger 40 ms (max. 6) |
| Zurück | Die Seite setzt sich als Ganzes von links (12 dp), 180 ms, ohne Stagger: zurück ist schneller als hin |
| Neuaufbau an Ort und Stelle | Keine Bewegung; Scrollposition bleibt (6.18) |
| Dialog-Karte | Steigt um ein Zehntel ihrer Höhe und blendet ein (300 ms decelerate, Alpha 180 ms); geht in 180 ms. Fensteranimation des Systems (`R.style.Rise`), folgt dessen Animationsdauer |
| Schalter, Auswahl | Leichter Tick (`CLOCK_TICK`), folgt der Systemeinstellung für Berührungsrückmeldung |
| Erstes Erscheinen einer Kennzahl | Hochzählen auf den echten Wert, 600 ms – einmal pro Screen-Aufruf, nicht bei jeder Recomposition oder Datenaktualisierung. Die Zahl hält dabei die Breite ihres Endwerts, damit kein Frame die Seite neu anordnet |
| Nächster Satz (Tippübung) | Die Seite bleibt stehen: Die Vorlage wechselt, das Segment der Schrittleiste füllt sich (300 ms), ein Tick. Kein Seiteneintritt, die Tastatur bleibt offen |
| Chart-Erscheinen | Linie zeichnet sich von links ein, 600 ms – nur beim ersten Erscheinen; spätere Datenupdates ohne erneute Animation |
| Lernstatus | `StatusDot` pulsiert (Alpha 1 → 0.35, 2000 ms) solange der Lernprozess tatsächlich aktiv ist |
| Neuer Datenpunkt live | Punkt erscheint mit kurzem Glow (180 ms), z. B. neuer Touch in der Heatmap |
| Diktat | Waveform folgt dem echten Pegel in Echtzeit (~30 fps), Mic-Button-Ring atmet nur während Aufnahme |
| Theme-Wechsel | Farb-Crossfade 300 ms |

**Regeln:** Systemeinstellung „Animationen entfernen“ (`ANIMATOR_DURATION_SCALE == 0`) respektieren →
Endzustände sofort zeigen. Keine Endlos-Animationen ohne echten Prozess. Keine Parallax-, Glas- oder
Partikeleffekte. Ausnahme: die Pixel-Effekte von „Charakter“ auf der Tastatur und in der Vorführung der Karte
„Charakter“ (DECISIONS 2026-12-04).

---

## 9. Ehrliche Daten (verbindlich)

Die Zahlen in den Referenzen (24,816; 94.2 %; 0.78 …) sind **Beispiele** und nie als Default,
Platzhalter oder Seed im Produkt zu verwenden.

1. Jede Zahl und jede Visualisierung hat eine reale, lokal nachvollziehbare Quelle
   (Zähler, Log, Modellzustand) und eine klare Definition (z. B. „Corrections = angewendete
   Autokorrekturen, die nicht rückgängig gemacht wurden“).
2. Keine künstlichen Fortschrittsbalken, keine erfundenen Prozentwerte („accuracy“ nur, wenn
   sie gegen echte Ground Truth gemessen wird, z. B. nicht-rückgängig-gemachte Korrekturen).
3. Zeitraum und Stichprobe werden angegeben. Unter einer Mindeststichprobe (Vorschlag:
   n < 30 je Taste bzw. < 7 Tage) werden Aussagen als vorläufig markiert oder ausgeblendet.
4. Nicht verfügbare Funktionen werden als „Not available“ angezeigt statt als Fake-Zustand.
5. Interne Scores werden als solche beschriftet („Internal ranking scores“), nicht als Wahrscheinlichkeit.
6. Animationen spiegeln echte Aktivität (siehe 8).
7. Alle Daten bleiben auf dem Gerät; Visualisierungen dürfen keine Netzwerkzugriffe auslösen.
8. Nutzer können ihre Daten einsehen, zurücksetzen und löschen („Your personal data“).

---

## 10. Sprache & Mikrotexte

- Kurz, ruhig, präzise. Beschreibt, was das System *tut*, nicht was es *verspricht*.
- Untertitel als Nominalphrase („Prediction and personal learning“), Status als Partizip
  („Actively learning“, „Ready“).
- Privatsphäre konkret benennen („stays on your device“), ohne Marketing-Superlative.
- Die Referenzen sind englisch; die tatsächliche UI-Sprache folgt der bestehenden App-Lokalisierung.

---

## 11. Android-Umsetzung in Satz

Satz ist reines Java mit programmatischen Views (kein Gradle, kein AndroidX, kein Compose).
Bedienung, Methodennamen und Datenverträge: [`DESIGN_HANDOFF.md`](DESIGN_HANDOFF.md).

- **Tokens** in `Style.java` (Theme-Rollen `satz`/`matrix`, Abstände, Radien, Typo-Rollen). Außerhalb davon
  keine Hex-Werte, dp-Zahlen oder Schriftnamen. Die Tastatur-Palette in `Style` ist davon getrennt (6.17).
- **Komponenten** über `Kit.java`; das Kit setzt die Abstände zwischen Elementen selbst.
- **Visualisierungen** in `Charts.java`, Daten über `Insights.java` (Stub liefert „keine Daten“ → Leerzustand).
- **Icons:** `app/res/drawable/ic_lucide_*.xml`; neue mit `docs/design/tools/lucide_to_vector.py`. Kein Icon-Paket.
- **Schrift:** `app/assets/fonts/` über `Typeface.createFromAsset`. Lizenzen stehen in „About & licenses“.
- **Edge-to-edge**, Status- und Navigationsleiste schwarz, helle Icons.
- **Barrierefreiheit:** `contentDescription` für bedeutungstragende Icons, Charts mit zusammenfassender
  Beschreibung, Touch-Targets ≥ 48 dp, Schriftskalierung, Reduced Motion (`Style.reducedMotion()`).
  Chart-Beschreibungen kommen aus den String-Ressourcen (Deutsch und Englisch), nie als Text im Code, und nennen
  Menge, Stichprobe und Zustand in Worten („Taste N: deine Mitte liegt 3 % links und 6 % unterhalb der Tastenmitte,
  aus 510 Berührungen.“). Eine Heatmap mit Auswahl nennt die gewählte Taste mit.
- **Große Schrift (bis 200 %):** Kein Wort bricht zwischen zwei beliebigen Buchstaben. Über 130 % trennen die
  Rollen der Oberfläche (Titel, Zeilentitel, Fließtext, Label) an Silben mit Trennstrich (`Style.type`); Wörter,
  Zahlen und Daten in der technischen Stimme werden nie getrennt. Zahl und Einheit („52 %“, „46 dp“, „n = 4.704“)
  hängen über ein geschütztes Leerzeichen zusammen. Was neben etwas steht (Statuswort, Wert, Zustand), rückt
  darunter, statt es zu stauchen (`Kit.Beside`); Legenden umbrechen eintragsweise (`Kit.legend`).
- **Performance:** Aggregate statt Rohdaten speichern; Dichte-/Histogrammwerte nicht bei jedem Zeichnen neu berechnen.
  Die App-Seiten teilen Prozess und Main-Thread mit der Tastatur. Summen der Engine liest deshalb ein eigener
  Thread (`Insights.VaultTouchSource.engine`), und eine Seite baut sich für neue Daten nur neu auf, solange ihr
  Fenster vorn ist (`Settings.redrawInFront`), sonst beim nächsten Fokus.
- **Große Schrift:** Zeilen brechen um; was nebeneinander nicht passt, stapelt (Kartenkopf 6.20, Kleinzahlen,
  Kacheln 6.15), statt zu schrumpfen oder ineinanderzulaufen. Maßstab für Spalten ist das längste Wort: Passt ein
  Wort nicht in seine Spalte, stehen die Spalten untereinander, denn ein Wort wird nie mitten im Wort getrennt.
  Kleinzahlen halten zwischen ihren Spalten immer einen Abstand. In Wert- und Paarzeilen (6.3, 6.25) rückt der Wert
  unter den Titel. Der Seitentitel hat feste Stufen (6.18).

---

## 12. Screen-Rezepte (Referenz → Komponenten)

Kein Bauauftrag, sondern Übersetzungshilfe: Welche Bausteine ergeben welchen Referenz-Screen.
Designnamen → Kit-Methoden siehe `DESIGN_HANDOFF.md` §3.1. Umgesetzt sind Settings, Home,
Intelligence-Hub, Touch accuracy (inkl. Heatmap/Einzeltasten), Learning activity, Diagnostics und die Tippübung. Wo ein
Rezept von seinem Referenzbild abweicht, gilt das Rezept (Stand Meilenstein 3, Gründe in `DECISIONS.md`).
Welche Screens Satz tatsächlich bekommt, entscheidet die Produktplanung.

| Referenz | Aufbau mit Komponenten |
|---|---|
| 07 Settings | `SatzScreen(title, action = search)` → `AppHeaderCard` → `SectionLabel` + `SettingsGroup { SettingsRow … }` (×2) |
| Start | `SatzScreen` → `StatusStrip` (aktiv) oder Karte mit `InlineNotice` + Primär-Button (Einrichtung offen) → klickbare Hero-Karte „Personal Engine“ (`CardHeader` mit Icon-Kachel, Lernstatus und Chevron, darunter eine Zeile, was dahinter steht; zeigt nichts Erhobenes) → 2× `FeatureTile` → `SectionLabel` + `SettingsGroup` (×2) → `SettingsGroup` mit der Zeile „Design“ (Icon `palette`, Name des Designs; ohne Vorschau) → `PrivacyFooter` |
| 05 Intelligence-Hub | `SatzScreen(title, subtitle)` → Hero-`SatzCard(hero)` mit `VisualHeader` + `TypingPortrait` + Fußzeile (Profil, n) → Karte „Gedächtnis“ (`metricHero`, 2× `MiniCount`, `LinkRow` ×2) → Karte „Was das Gelernte bringt“ (`EffectBar` ×3, Skala, Legende, Fußzeile; darunter Stand oder Einschalten) → `SectionLabel` + `SettingsGroup` der Module (`bareRow`, Icon in Bedeutungsfarbe) → `SettingsGroup` (Lernaktivität, Daten) → `PrivacyFooter` |
| 02 Personal Intelligence | `SatzScreen(overline, title)` → `SatzCard` mit `CardHeader` + `Waveform` (Aktivitätssignatur) → 2×2 `StatTile` → `PrivacyFooter` |
| 01 Kompaktkarte | `SatzCard` → `CardHeader` → `SatzDivider` → Label + `metricLarge` + `Sparkline` → Fußzeile → `PrivacyFooter` |
| 03 Learning activity | `SatzScreen(title, subtitle)` → `SatzCard` mit `MetricHeader` + `AreaLineChart` → `SatzCard` mit `TrendRow` ×4 + Fußzeile → `SectionLabel` + Bestand (6.20) → `SettingsGroup` (Schalter, `destructiveRow`) → `PrivacyFooter`. Zähler aus: Leerzustand mit Tonal-Button zum Einschalten; der Schalter darunter erscheint erst, wenn gezählt wird oder Tage vorliegen (ein Bedienelement je Zustand) |
| 04 Touch-Heatmap | `SatzScreen(title, subtitle, action = Feature-Icon)` → `SatzCard` mit Kopfzeile + `TouchHeatmap` + `DensityLegend` → 2× `StatTile(labelFirst)` → `SettingsRow(bareIcon)` in Karte |
| 09 Einzeltasten-Analyse | `SatzCard` mit `KeyOffsetAnalysis` + Legende (`LegendDot`) → 2× `StatTile(labelFirst)` → `InsightCard` |
| 10 Diagnose | `SatzScreen(onBack, subtitle)` → Karte mit `Proof` + `InlineNotice` (Urteil) + `factRow` ×2 → Karte mit `RankingRow` ×n → Karte mit `SignalRow` ×n → `SettingsGroup` (Schalter) → `PrivacyFooter` |
| Einrichtung | `SatzScreen(title, subtitle = Schritt n von 3)` → eine Karte mit `Step` ×3, Buttons im aktuellen Schritt → Text-Button „Später“ → `PrivacyFooter` |
| Tippübung | `SatzScreen(title, onBack)` → `StepRail` + Zähler („Satz n von 10“) → `Sheet` (6.24) → Rückmeldezeile (`body`, wird vorgelesen) → Tonal-Button, der primär wird → `PrivacyFooter`. Tagesziel erreicht: volle `StepRail` → Hero-Karte mit der Aussage → Primär „Fertig“, Tonal „Weiter üben“ |
| Gelernte Wörter | `SatzScreen(title, subtitle, onBack)` → `InlineNotice` (nur angehalten) → `SearchField` (ab 10 Wörtern) → `SectionLabel(count)` + `SettingsGroup` aus `valueRow` + `caption`, zweimal (Gelernt, Wird gelernt) → `SectionLabel(count)` + `SettingsGroup` der gemerkten Einträge (`row` mit Icon der Art) + `caption` → `SettingsGroup` aus `destructiveRow` |
| Gelernte Korrekturen | `SatzScreen(title, subtitle, onBack)` → `InlineNotice` (nur angehalten) → `SectionLabel(count)` + `SettingsGroup` aus `PairRow` + `caption`, zweimal (Aktiv, Noch nicht aktiv) → `SettingsGroup` aus `destructiveRow`. Leer: Leerzustand mit Tonal-Button zur Tippübung |
| Wörterbuch, Textkürzel | `SatzScreen(title, subtitle, onBack)` → eine `SettingsGroup`: `actionRow` (Plus) zuerst, dann `row` bzw. `TypedRow` nach Alphabet. Leer: Leerzustand mit Tonal-Button zum Anlegen |
| Datenschutz | `SatzScreen` → Karte mit der Offline-Aussage (`shield-check`, `positive`) → `SettingsGroup` (Schalter) → `SectionLabel` + Bestand (6.20) + Fußzeile → `SettingsGroup` aus `destructiveRow` → `PrivacyFooter` |
| 06 Diktat | `SatzScreen(title)` → `SatzCard` (Kopf mit `audio-lines`, Mikrofonzugriff und Statuswort; ohne Zugriff der Button dazu) → `SatzCard` „Diktat ausprobieren“ (die Diktattaste, wie die Tastatur sie zeichnet, neben einem Satz, der sie beim Namen nennt; Probefeld; „Textfeld leeren“ tonal) → `SettingsGroup` „So nimmst du auf“ (drei Zeilen ohne Icon: Antippen, Stoppen, Abbrechen; aufgenommen wird nur per Antippen, Halten und Schieben gibt es seit 0.7.10 nicht mehr) → `SettingsGroup` „Auf diesem Gerät“ (Modell mit Statuswort, unterbrochene Aufnahme) → `PrivacyFooter`. Aufgenommen wird auf der Tastatur; die Seite zeigt deshalb keinen Pegel und keinen Timer. Eine `Waveform` gehört nur dorthin, wo echte Pegel vorliegen. |

Daten für `TouchHeatmap` kommen aus der echten Tastaturgeometrie der App (Tastenrechtecke des aktuellen Layouts), nicht aus einer festen Tabelle.

## 13. Checkliste für neue Screens

- [ ] Hintergrund `#000000`, Karten `surface`, keine Schatten/Rahmen um Karten
- [ ] Ein `screenTitle` in Display-Font, Kennzahlen in Display-Font, Fließtext in Text-Font
- [ ] Nur Farbrollen und Typo-Stile aus den Tokens, keine Hex-Werte im UI-Code
- [ ] Abstände: Rand 16, Kartenabstand 10, Padding 20/16; Radien 24/14/12
- [ ] Nur Lucide-Icons, Strich 2, Tint über Rolle
- [ ] Höchstens eine Hero-/Akzentfläche; Bedeutungsfarben nur klein
- [ ] Jede Zahl/Visualisierung mit echter Quelle, Zeitraum, ggf. Stichprobe; Leerzustand definiert
- [ ] Bewegung nur bei Zustandswechsel oder echter Aktivität; Reduced Motion respektiert
- [ ] Sichtbare Texte und Beschreibungen aus Ressourcen, deutsch und englisch; keine Literale im Screen-Code
- [ ] Leerzustand angesehen: kein Gerüst doppelt, keine Reihe aus Nullen, eine Zeile sagt, wodurch es sich füllt
- [ ] Funktioniert in beiden Themes (`satz`, `matrix`) und mit 130 % Schriftgröße
- [ ] Lokale Verarbeitung dort sichtbar gemacht, wo Nutzerdaten im Spiel sind
