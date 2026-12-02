# Satz Design

Einstieg in Designsystem, Referenzen und Design-Übergaben. Neue App-Oberflächen entstehen konsequent mit diesem System.

| Datei | Wofür |
|---|---|
| [`DESIGN_SYSTEM.md`](DESIGN_SYSTEM.md) | Verbindliche Designsprache: Prinzipien, Farbrollen, Typografie, Layout, Icons, Komponenten, Visualisierung, Motion, ehrliche Daten, Screen-Rezepte, Checkliste |
| [`DESIGN_TOKENS.json`](DESIGN_TOKENS.json) | Alle Werte maschinenlesbar. Umgesetzt in `app/src/ink/satz/Style.java` |
| [`THEMES_AND_MATRIX.md`](THEMES_AND_MATRIX.md) | Was in den Referenzen vom Original stammt und was vom Matrix-Modus des Aufnahmewerkzeugs; Themes `satz` und `matrix` |
| [`DESIGN_HANDOFF.md`](DESIGN_HANDOFF.md) | Bedienung von `Kit`/`Charts`, Datenverträge (`Insights.java`), Datenaufgaben (erledigt), QA-Hinweise |
| [`DECISIONS.md`](DECISIONS.md) | Protokoll der Designentscheidungen |
| `references/` | Original-Referenzbilder (nur im privaten Arbeitsstand, da sie fremde Oberfläche zeigen); sie geben die Richtung vor, sind aber keine Pixelvorlage |
| [`preview/specimen.html`](preview/specimen.html) | Visuelle Vorschau im Browser mit Demo-Daten (umschaltbar zwischen den Themes) |
| [`assets/lucide/`](assets/lucide/README.md) + [`tools/lucide_to_vector.py`](tools/lucide_to_vector.py) | Lucide-Icons (ISC) als SVG und VectorDrawable sowie Konverter für weitere Icons |
| [`../../app/qa/render/`](../../app/qa/render/README.md) | Die echten App-Seiten und die Tippübung ohne Emulator als Bild rendern (Nachweisstufe R), für Sichtprüfung und Vorher/Nachher |
| [`renders/`](renders/) | Vorher/Nachher-Bögen der Design-Meilensteine, mit synthetischen Fülldaten gerendert; unter `m3/emulator/` Bilder der Emulatorprüfung |
| `BRIEF-2026-11.md` | Ursprüngliches Briefing (nur im privaten Arbeitsstand) |

Kurz gesagt: AMOLED-Schwarz, flache Karten mit Radius 24, Lavendel als einziger Akzent, JetBrains Mono
als technische Stimme, Inter als erklärende Stimme, Lucide-Icons, und nur echte lokale Daten. Die Tastatur selbst gehört nicht dazu.
