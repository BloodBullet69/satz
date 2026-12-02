# Themes & Matrix-Analyse

Alle Referenz-Screenshots wurden in einem Chat-Werkzeug mit aktiviertem **Matrix-Designmodus** aufgenommen.
Dieser Modus überschreibt Teile der Darstellung (Schrift, Textfarben, Seitenhintergrund),
aber nicht alles. Dieses Dokument trennt drei Dinge:

1. **Designsprache** – Struktur, Komponenten, Formen, Hierarchie (theme-unabhängig).
2. **Original-Konzept** – die Farb- und Gestaltungsidee, die dort eigentlich gestaltet wurde.
3. **Matrix-Einfluss** – was nur durch den Modus so aussieht.

## 1. Befund (gemessen)

Die Farben wurden pixelgenau aus den PNGs in `references/` ausgelesen. Entscheidend ist ein
Detail: Der Matrix-Modus färbt **nur vererbten Text** um. Elemente, deren Farbe das Konzept
explizit gesetzt hat (Flächen, Akzente, Text innerhalb von SVG-Grafiken, Pills), behalten ihre
Originalfarbe. Daran lässt sich das Original rekonstruieren.

| Eigenschaft | Sichtbar in den Screenshots | Beleg | Einordnung |
|---|---|---|---|
| Seitenhintergrund außerhalb der Karten | `#040805` (grünliches Schwarz) | Rand aller Screenshots, Fläche in Ref. 00 & 08 | **Matrix** (Seite des Werkzeugs) |
| App-Hintergrund innerhalb des Widgets | `#000000` | alle App-Screens | **Original** |
| Karten/Flächen | `#151515`, `#222222`, `#292929` | alle Screens | **Original** |
| Hero-Fläche, Icon-Kacheln | `#1B1723`, `#25212D`–`#30263F` | Ref. 05, 07, 02 | **Original** |
| Akzent- und Bedeutungsfarben | `#BCA9EF`, `#8ED0AC`, `#93B9E7`, `#E0BB88`, `#EC9D96` | Charts, Icons, Diagnose | **Original** |
| Primärer Text | `#B8FFCA` (Mint) | Titel, Werte, Zeilentitel | **Matrix** |
| Sekundärer Text | `#7FAD8A` / `#78A683` | Untertitel, Labels | **Matrix** |
| Text in SVG-Grafiken | `#EEEEEE` (Tastenbuchstaben), `#999999`/`#AAAAAA` (Bildunterschriften) | Ref. 04, 09 | **Original** → neutrale Textfarben |
| Pill-Text „On-device“ | `#AFAFAF` auf `#292929` | Ref. 10 | **Original** → neutrales Sekundärgrau |
| Schrift | Monospace (Consolas-artig), überall | alle Screens, auch SVG-Text | **Matrix** |
| Grünliche Haarlinien, Chip-Hintergründe | `#131C16`, `#121A14`, `#0E130F` | Ref. 08 (Visual Identity) | **Matrix** |
| Ref. 00 (Paketstruktur) | komplett Matrix-Seite | – | kein Produkt-Screen, nur Idee der Paketstruktur |

**Schlussfolgerung:** Das Original-Konzept war eine AMOLED-Oberfläche mit neutral-weißem/grauem
Text, Lavendel-Akzent und – mit hoher Wahrscheinlichkeit – einer Sans-Serif-Systemschrift.
Matrix hat Textfarbe → Mint, Sekundärtext → Graugrün und Schrift → Monospace geändert.
Layout, Komponenten, Abstände, Radien, Icons und alle Datenvisualisierungen sind unverändert
und bilden die eigentliche Designsprache.

## 2. Bewertung: Was trägt der Matrix-Stil bei?

| Matrix-Eigenschaft | Wirkung | Entscheidung |
|---|---|---|
| **Monospace-Schrift** | Gibt den Screens den präzisen, technischen, „messenden“ Charakter, den die Referenzen so stark machen. Zahlen stehen ruhig (tabellarisch). Bei längerem Fließtext weniger gut lesbar und breit. | **Teilweise übernommen in die Grundidentität:** Monospace = *technische Stimme* für Titel, Kennzahlen, Scores, analysierte Wörter, Overlines, Achsen. Fließtext bleibt Sans. |
| **Mint-Text `#B8FFCA`** | Sehr atmosphärisch, harmoniert überraschend gut mit Lavendel. Kollidiert aber semantisch mit `positive` (Grün = „gut“) und würde bei Fehlertexten irritieren. | **Nur im optionalen Theme `matrix`.** Im Standard-Theme ist Mint ausschließlich `positive`. |
| **Graugrüner Sekundärtext** | Weich, gut lesbar (7.2:1). | Teil von `matrix`. |
| **Grünlicher Seitenhintergrund `#040805`** | Ist nicht AMOLED-schwarz (Pixel leuchten). | **Verworfen.** Auch `matrix` bleibt auf `#000000`. Grünstich nur in Trennlinien (`#1C2620`) und Chips. |
| **Grüne Haarlinien/Chips** | Subtile Verstärkung der Atmosphäre. | Teil von `matrix`. |

Damit beantwortet das System die drei offenen Optionen so:
- **Alternatives Theme:** ja – `matrix` (voll ausdefiniert in den Tokens).
- **Optionale Akzentgestaltung:** ja – Monospace als technische Stimme in *allen* Themes.
- **Teil der allgemeinen Identität:** die Typo-Idee ja, die grüne Textfarbe nein.

## 3. Die Themes

Beide Themes teilen **alle** Flächen, Akzente, Bedeutungsfarben, Komponenten und Maße.
Sie unterscheiden sich nur in diesen Rollen:

| Rolle | `satz` (Standard) | `matrix` (optional) |
|---|---|---|
| `textPrimary` | `#EEEEEE` | `#B8FFCA` |
| `textSecondary` | `#AAAAAA` | `#7FAD8A` |
| `textTertiary` | `#858585` | `#5E8569` |
| `outline` | `#292929` | `#1C2620` |
| `chipBackground` | `#292929` | `#121A14` |
| Font `display` | JetBrains Mono | JetBrains Mono |
| Font `text` | Inter 4.1 | JetBrains Mono |

**`satz`** – rekonstruiertes Original-Konzept + Monospace-Display. Ruhig, hochwertig,
alltagstauglich, beste Lesbarkeit. Standard für alle Nutzer.

**`matrix`** – entspricht weitgehend dem Aussehen der Screenshots. Für Nutzer, die die technische
Ästhetik überall möchten. Umsetzbar als Auswahl unter „Appearance → Theme“. Keine
Implementierungspflicht; die Rollen-Architektur muss ihn aber ohne Code-Änderungen an
Komponenten ermöglichen.

**Pixelnaher Vergleich mit den Screenshots:** Dafür das Theme `matrix` verwenden – es entspricht der Darstellung in den Referenzen. Das Standard-Theme `satz` sieht bewusst ruhiger aus (neutraler Text, Sans für Fließtext); die Sans-Wahl ist eine begründete Rekonstruktion, da alle Screenshots Monospace zeigen. Soll Satz standardmäßig wie die Screenshots aussehen, genügt es, `meta.defaultTheme` auf `matrix` zu setzen.

**Rekonstruiertes Original (nur Dokumentation):** `satz`-Farben mit Sans in *beiden* Font-Rollen.
Kein eigenes Theme – dient als Erklärung, wie die Konzepte ohne Matrix-Modus ausgesehen hätten.

## 4. Regeln für das Matrix-Theme

- Positive Zustände nie nur über grüne Textfarbe kommunizieren – immer Punkt, Icon oder Wort.
- `negative`/`warning`-Texte behalten ihre Farbe (Koralle/Amber), auch im Matrix-Theme.
- Kennzahlen bleiben `textPrimary` (Mint), nicht `positive`.
- Lavendel bleibt Akzent; Grün wird nie zur Akzentfarbe für Buttons oder Auswahl.
- Keine „Matrix-Klischees“: kein fallender Code, keine Scanlines, kein Glow auf Text, kein CRT-Flimmern.

## 5. Visueller Vergleich

`preview/specimen.html` im Browser öffnen und oben zwischen **Satz** und **Matrix** umschalten.
Beide Varianten verwenden dieselben Komponenten und dieselben Demo-Daten.
