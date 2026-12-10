# Geteilte Tastatur (#338) · Emulatorprüfung

Stand: Commit 5c5137a, lokaler Gerätetest-Build mit dem Release-Schlüssel (Zertifikat SHA-256 052c9c04…d78f geprüft). Geprüft am 10.12.2026, Nachweisstufe **E** wo nicht anders angegeben.

Geräte: Tablet-Emulator 2560×1600 px, 320 dpi (1280×800 dp quer), Android 16 · Fold-Emulator innen 2208×1840 px, 420 dpi (841 dp), Android 16 · Telefon-Emulator 1080×2400 px, 420 dpi, Android 16. Zwei-Finger-Gesten als echte Mehrfingerberührung (zwei Zeiger über das Touch-Eingabegerät des Emulators, je 65 dp auseinander bzw. zusammen).

## Ergebnis

**Nicht bestanden – ein Befund blockiert:** Im geteilten Zustand fehlt der Tastaturhintergrund unter den beiden Hälften. Die Tasten sind durchsichtig, die App scheint durch, weiße Beschriftungen sind auf hellen Apps kaum lesbar (`02-geteilt-quer.png`, `06-settings-suche-geteilt.png`). Nur Vorschlagsleiste und gefüllte Sondertasten sind sichtbar. Alles andere funktioniert.

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| Normal quer: Tasten 960 dp mittig | bestanden | 01 |
| Teilen per Zwei-Finger-Geste (g/h auseinander) | bestanden, nichts getippt | 02, `splitKeys=true` |
| Zusammenfügen per Geste | bestanden, nichts getippt | Video zusammenfügen |
| Einstellungen › Tasten › „Split keyboard“ an/aus | bestanden | 09 |
| Mitte durchsichtig (auch unter der Leiste) | bestanden | 06 |
| Berührung in der Mitte geht an die App | bestanden: Tipp auf ein Suchergebnis hinter der Mitte öffnete die Einstellungsseite | 06 → 07; Touch-Bereich des Tastaturfensters lässt x 664–1956 px bis zur Navigationszeile aus |
| Hälften haben Hintergrund | **nicht bestanden** | 02, 06, 11, 13 |
| Tippen aller Buchstaben links/rechts, beide Leertasten | bestanden: genau `Qwertzuiop asdfghjkl yxcvbnm ` | 08 |
| Symbole geteilt | funktioniert, gleicher Hintergrundbefund | 11 |
| Werkzeugleiste geteilt | funktioniert | 13 |
| Emoji, Zwischenablage | volle Breite, deckend, in Ordnung | 12, 14 |
| Ziffernfeld (Telefonnummernfeld) | volle Breite, deckend, in Ordnung | 15 |
| Drehen: hoch nie geteilt, quer wieder geteilt | bestanden (1 bzw. 2 Leertasten) | 16, 17 |
| Fold innen quer: keine Teilung, Geste ohne Wirkung, keine Einstellungszeile | bestanden | 18 |
| Telefon: keine Teilung, Geste ohne Wirkung, keine Einstellungszeile | bestanden | 19, 20, 21 |
| Absturzprotokoll | leer auf allen drei Geräten | `logcat -b crash` |

Nebenbefund (nicht neu): Auf dem Fold tippt die Zwei-Finger-Geste ein „G“ (die erste Berührung landet auf g). Der Stand vor der Teilung (53375da) verhält sich identisch, also keine Regression.

## Übergang (Animation)

Aufnahme per `screenrecord` mit Systemanimationen an (Skala 1). Bewegung der Tasten: gleichmäßig, etwa 270 ms, rund 15 Zwischenbilder, ohne Springen einzelner Tasten (`teilen-einzelbilder.png`, `teilen-zeitlupe4x.gif`). Insgesamt wirkt der Übergang aber **noch nicht ruhig**:

1. Beim Teilen verschwindet der schwarze Hintergrund im ersten Bild schlagartig auf der ganzen Breite, die Tasten gleiten danach ohne Hintergrund. Ein weiches Aufblenden der Mitte ist nicht zu sehen.
2. Beim Zusammenfügen gleiten die Tasten ohne Hintergrund zusammen, dann springt der schwarze Hintergrund in einem Bild wieder ein. Davor gibt es ein Zwischenbild, in dem die Leiste schon volle Breite hat, die meisten Tasten fehlen und nur die Leertaste steht (`zusammenfuegen-einzelbilder.png`, zweites Bild).
3. Leiste: Beim Teilen ist sie im ersten Bild schon geteilt, mit abgeschnittenem Wort („…eet“); die Vorschläge springen dann an ihren Platz.
4. Die Leertasten-Beschriftung „DE · EN“ wird während des Gleitens sichtbar breitgezogen (Skalierung statt Breitenänderung).
5. Zwischen Ende der Geste und Beginn der Bewegung lagen in der Aufnahme rund 0,4 s ohne Änderung (Emulator, Ursache nicht gemessen).

Mit Systemanimationen aus (Skala 0, so war der Tablet-Emulator eingestellt) springt die Tastatur wie vorgesehen in einem Bild um (`sheet-split-animationen-aus.png`).

## Vermutete Ursache des Hintergrundbefunds (Stufe T, Code gelesen)

`Board`: Im geteilten Zustand wird der Hintergrund der Wurzel-View auf `null` gesetzt und soll in `draw(Canvas)` um die freie Mitte herum gemalt werden. Eine ViewGroup ohne Hintergrund hat `willNotDraw` gesetzt; Android ruft dann über die Hardware-Zeichenkette nur `dispatchDraw` auf, nicht `draw`. Der Hintergrund und das Ein-/Ausblenden der Mitte werden deshalb nie gezeichnet. Das erklärt auch Punkt 1 und 2 oben. Naheliegende Abhilfe: `setWillNotDraw(false)` an dieser View oder das Malen in `dispatchDraw` vor `super.dispatchDraw` verlegen. Desktop-Renderings rufen `draw` direkt auf und zeigen den Fehler daher nicht.

## Nicht geprüft

Echtes Tablet und Telefon des Maintainers (G), TalkBack-Ansage beim Umschalten, haptische Rückmeldung, dunkle App unter der geteilten Tastatur, Wischen über die Hälften, Diktat im geteilten Zustand.

## Nachprüfung nach der Korrektur (cb8c65a, 10.12.2026)

Gleicher Tablet-Emulator, Build mit dem Release-Schlüssel (052c9c04…d78f), Systemanimationen für die Prüfung auf 1 (danach wieder 0). Stufe **E**.

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| Hälften deckend auf heller App, Mitte frei | bestanden | n03 |
| Tipp in der Mitte geht an die App | bestanden (Suchergebnis hinter der Mitte öffnete die Seite) | n03 |
| Tippen aller Buchstaben, beide Leertasten | bestanden: genau `Qwertzuiop asdfghjkl yxcvbnm ` | n02 |
| Teilen: Hintergrund ohne Sprung, Mitte blendet weich auf | bestanden: Tasten gleiten auf schwarzem Grund, danach blendet die Mitte in drei bis vier Bildern auf (Emulator ~20–30 Bilder/s) | n-teilen-einzelbilder |
| „DE · EN“ nicht gestreckt | bestanden | n-teilen-, n-zusammenfuegen-einzelbilder |
| Zusammenfügen ohne Fehlbild | **nicht bestanden**: in allen drei Aufnahmen fehlen am Anfang für 2–3 Bilder (~50–80 ms) die äußeren Tasten (links q w a s y, ⇧, ?123, Leistensymbol; rechts o p k l m, ⌫, Enter, zweite Leertaste, „Meet“), danach gleitet alles sauber zusammen und die Mitte blendet zu | n-zusammenfuegen-start-wiederholungen |
| Leiste beim Teilen | kleiner Rest: im ersten Bild ist der linke Vorschlag abgeschnitten („H“ statt „Hallo“), danach sauber | n-teilen-einzelbilder, Bild 2 |
| Absturzprotokoll | leer | |

Vermutete Ursache des Fehlbilds (Stufe T): Beim Zusammenfügen stehen die Tasten im neuen Layout schon in den 960 dp breiten Zeilen und werden per Verschiebung an ihren alten Platz am Rand zurückgesetzt. Was dabei außerhalb der Zeile bzw. ihres Elternbereichs liegt, wird abgeschnitten (clipChildren), bis die Taste weit genug nach innen geglitten ist. Abhilfe: `setClipChildren(false)` (und ggf. `setClipToPadding(false)`) für Zeilen und Leiste während des Gleitens.

## Letzte Nachprüfung (891fa28, 10.12.2026)

Tablet-Emulator, Build mit dem Release-Schlüssel (052c9c04…d78f), Animationen für die Prüfung auf 1 (danach 0), Stufe **E**. Teilen und Zusammenfügen je dreimal per Zwei-Finger-Geste aufgenommen.

- Zusammenfügen: Die äußeren Tasten sind in allen drei Aufnahmen vom ersten Bild an da und gleiten sauber zusammen. Das Fehlbild ist behoben.
- Teilen: Der linke Vorschlag („Hallo“) ist im ersten Bild vollständig, nicht mehr abgeschnitten.
- Alle Buchstaben und beide Leertasten: genau `Qwertzuiop asdfghjkl yxcvbnm `. Absturzprotokoll leer.

Beleg: `f-erste-bilder-891fa28.png` (je die ersten zwei veränderten Bilder; oben zwei Mal Teilen, unten zwei Mal Zusammenfügen).
