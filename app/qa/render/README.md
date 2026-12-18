# Screens ohne Emulator rendern

Rendert die echten Seiten von `Settings` und die Tippübung als PNG: derselbe Java-Code, dieselben Ressourcen und Schriften,
gezeichnet von Robolectric 4.16.1 mit nativer Grafik (Skia) für API 35. Gedacht für die Designarbeit in
Umgebungen ohne Android-SDK und Emulator, etwa in der Cloud.

**Nachweisstufe R**, nie E: kein Gerät, keine Systemleisten und Insets, keine Gesten, kein echtes Scrollen,
keine Tastatur. Der Compile-Schritt übersetzt die ganze App und ist damit zugleich ein Compile-Check (K).
Emulator- und Telefonprüfung ersetzt das Werkzeug nicht.

## Benutzen

```bash
app/qa/render/setup.sh                                   # einmalig, lädt ca. 1 GB in den Cache
app/qa/render/render.sh filled all /tmp/satz-render      # alle 20 Bilder, befüllt, deutsch (ca. 30 s)
app/qa/render/render.sh empty all /tmp/satz-render       # frische Installation
app/qa/render/render.sh few all /tmp/satz-render         # nach den ersten drei Sätzen
app/qa/render/render.sh filled "Intelligence,Privacy" /tmp/satz-render -Drender.locale=en
app/qa/render/render.sh filled Keyboard /tmp/satz-render -Drender.font=1.3   # große Schrift
python3 app/qa/render/sheet.py blatt.png 520 2600 Vorher::alt.png Nachher::neu.png
```

Seiten heißen wie in `Settings` (`Keyboard`, `Intelligence`, `Learning activity`, `Diagnostics`,
`Touch accuracy`, `Prediction and learning`, `Keys and appearance` (mit den Themenseiten `Keys: language`, `Keys: size`, `Keys: typing`, `Keys: feel`), `Dictation`, `Privacy`, `About`, `Toolbar`, `Strip design`,
`Learned words`, `Learned corrections`, `Personal dictionary`, `Text shortcuts`, `Personal details`, `Setup`). Die Tippübung hat vier
Momente: `Practice` (Satz wartet), `Practice typing` (mitten im Satz, befüllt mit einem Vertipper), `Practice ready`
(Satz vollständig) und `Practice done` (Tagesziel erreicht). Weitere Schalter: `-Drender.font=<Faktor>` (Schriftgröße
des Systems, Standard 1), `-Drender.height=<dp>` (Standard 2400), `-Drender.width=<dp>` (Standard 411) mit `-Drender.sw=<dp>` (kürzere Seite, für Tablets etwa `-Drender.width=1280 -Drender.sw=800 -Drender.height=800`), `-Drender.motion=1` (Animationen nicht auf den
Endzustand stellen), `-Drender.on=<Schalter mit Komma>` bzw. `-Drender.off=<Schalter mit Komma>` (Einstellungen nach dem Befüllen ausschalten, etwa `learn` für
die zurücktretende Zeile „Persönliche Angaben lernen“), `-Drender.prefs=<Schlüssel=Wert&&…>` (Text-Einstellungen vor dem Aufbau setzen, etwa `hintKeys=q1w2&&numpad=calc` für die Erweiterte Anpassung), `-Drender.type=<Text>` (tippt den Text in das erste Eingabefeld
der Seite, etwa in die Suche der gelernten Wörter), `-Drender.ime=selected` (Satz ist die aktive Tastatur, für die Einrichtungsschritte 3 und 4), `-Drender.many=<n>` (n erfundene gelernte Wörter für lange Listen), `-Drender.voice=1` (eine Ersatz-Aufnahme, damit Seiten den Diktierknopf auch ohne Sprachmodell zeigen).
`-Drender.tap=<Beschriftung>[>Beschriftung]` tippt nach dem Aufbau eine Zeile an (jede weitere in der dann offenen
Karte oder Seite) und zeigt das Ergebnis: eine offene Dialog-Karte als ein Bildschirm (`-Drender.screen=<dp>`, Standard
891) mit abgedunkelter Seite dahinter, sonst die neue Seite. Beschriftungen mit Umlauten brauchen `LC_ALL=C.UTF-8` vor
dem Aufruf, sonst findet die JVM sie nicht.
Ein unbekannter Stand oder Seitenname bricht ab.

Voraussetzungen: JDK 17 oder neuer, Maven, `aapt`, Python mit Pillow (nur für `sheet.py`) und Zugriff auf
Maven Central. Der Cache liegt außerhalb des Repos (`$SATZ_RENDER_CACHE`, Standard `~/.cache/satz-render`).

## Was hier liegt

| Datei | Wofür |
|---|---|
| `setup.sh`, `pom.xml` | Abhängigkeiten in den Cache kopieren, Ersatzklassen übersetzen |
| `render.sh` | Ressourcen packen, App und Werkzeug übersetzen, Seiten rendern |
| `src/ink/satz/RenderVoice.java` | Einzelbilder der Diktat-Aufnahmeanzeige (`VoiceTrace`) zu einem synthetischen Pegelverlauf: `SATZ_RENDER_CLASS=ink.satz.RenderVoice render.sh empty x <Ordner> [-Drender.motion=0] [-Drender.fps=50]`. Die Leiste darum ist nachgebaut. |
| `src/ink/satz/RenderSymbols.java` | Buchstaben- und Symbolebene der Tastatur als Bild; gibt die Mitten von m und „?“ (und x, „!“) aus, damit die Ausrichtung prüfbar bleibt: `SATZ_RENDER_CLASS=ink.satz.RenderSymbols render.sh x x <Ordner>`. |
| `src/ink/satz/RenderThemes.java` | Die Tastatur in jedem Design (Buchstaben mit Leiste, Shift, Symbole, Ziffernblock, Emoji, Zwischenablage, Cursor), je Design ein Bogen und je Zustand ein Bild für den Pixelvergleich mit einem Baseline-Commit: `SATZ_RENDER_CLASS=ink.satz.RenderThemes render.sh x x <Ordner> [-Drender.themes=satz-schwarz] [-Drender.strip=classic]`; mit `classic` die Leiste wie bis 0.10.2 (Vergleich mit Commits vor dem neuen Standard). |
| `src/ink/satz/RenderTrail.java` | Die Wischspur (`SwipeTrail`) über der echten Tastatur: ein Finger fährt gleichmäßig durch die Tasten eines Worts, gezeichnet auf halbem Weg, an der letzten Taste, 100 und 220 ms nach dem Loslassen und in der Form ohne Animationen, je Design und Form ein Bogen (`<design>-<form>-wischspur.png`), dazu die Zeichenzeit: `SATZ_RENDER_CLASS=ink.satz.RenderTrail render.sh x x <Ordner> [-Drender.themes=satz-schwarz,satz-hell] [-Drender.word=hallo] [-Drender.forms=schweif,faden,pixel,tinte,tasten] [-Drender.setup=2,2,2,eigen]` (Stufen von Stärke, Dauer, Breite und die Farbe). Die Seite „Wischspur“ rendert `render.sh empty "Swipe trail" <Ordner> -Drender.on=swipe` mit `SATZ_RENDER_SWIPE=1`. |
| `src/ink/satz/CheckSwipe.java` | Wischtippen im echten Tastaturdienst: Touch-Ereignisse über die Tasten der ausgelegten Tastatur, ein nachgestellter Editor nimmt den Text. Prüft Einsetzen, Lesarten in der Leiste, Ersetzen, Rücknahme, Leerzeichen rund um den Cursor, eine Cursorbewegung vor und während des Schreibens (#294, #305), Tippen neben dem Wischen, geschützte Felder, die Spur, einen Editor, der ablehnt, und das Lernen aus der Leiste. Braucht Lexikon und Wischmodell: `SATZ_RENDER_LEX=1 SATZ_RENDER_SWIPE=<swipe.onnx oder 1 für das der App> SATZ_RENDER_CLASS=ink.satz.CheckSwipe render.sh x x <Ordner> [-Dcheck.exact=true] [-Dcheck.show=true]`. Mit einem Übungsmodell prüft der Lauf das Verhalten, mit `-Dcheck.exact=true` auch das gelesene Wort. Zum Nachsehen, ohne Anforderung: `-Dcheck.words=das,ist,.,heute,\|,morgen -Dcheck.report=<Datei>` wischt saubere Linien über diese Wörter („.“ tippt den Punkt, „\|“ öffnet ein leeres Feld) und schreibt Wort, Geschriebenes und Leiste in die Datei; dazu `-Dcheck.straight=true` (ohne Rundung), `-Dcheck.pace=<Pixel je ms>`, `-Dcheck.jitter=<ms>` mit `-Dcheck.seed=<n>` (ungleichmäßige Zeitabstände wie bei eingespielten Berührungen), `-Dcheck.screen=<Qualifier>`; `SATZ_RENDER_CONTEXT=1` packt `context.onnx` dazu (sonst läuft die Vorhersage ohne das neuronale Kontextmodell). |
| `src/ink/satz/CheckThemes.java` | Lädt alle Designs wie die App, prüft Kontrast, „Satz Schwarz“ gegen den eingebauten Wert und die Einstellungen: `SATZ_RENDER_CLASS=ink.satz.CheckThemes render.sh empty x <Ordner>`. |
| `src/ink/satz/CheckSpaceBatch.java` | Leerzeichen nach Korrektur, Vorschlag und Satzzeichen-Tausch kommt mit dem Wort als eine Änderung bei der App an (`SPACE_IN_BATCH`), auch in vorbefüllten Feldern: `SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckSpaceBatch render.sh x x <Ordner>`. `SATZ_RENDER_LEX=1` packt das Lexikon (55 MB) mit, damit die Autokorrektur arbeitet. |
| `src/ink/satz/CheckEnglishI.java` | Einzelnes englisches „i“ wird an der Leertaste „I“, auch nach einem „I“ im Feld, am Satzanfang nach einem englischen Satz, am Feldanfang mit QWERTY (#304) und in der Tippübung; Rücktaste gibt es zurück; deutscher Kontext, „i)“ und „i.“ bleiben: `SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckEnglishI render.sh x x <Ordner>` (`SATZ_RENDER_LEX=1` packt jetzt auch `lang.share` mit). |
| `src/ink/satz/CheckMarkCorrection.java` | Korrektur vor Satzzeichen (#179): jedes der sechs Zeichen direkt hinter dem Wort ergibt denselben Text wie die Leertaste, Wort und Zeichen als eine Änderung; Rücktaste gibt das getippte Wort zurück und die Ablehnung ruht; „i.“, „z.B.“, Webadressen und Ziffern bleiben, eine Ersetzung vor einem Punkt wird zurückgenommen, wenn sofort ein Buchstabe folgt (idealo.de): `SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckMarkCorrection render.sh x x <Ordner>`. |
| `src/ink/satz/CheckEntryPrefix.java` | Ein gemerkter Eintrag im Eingabefeld ersetzt den Text vor dem Cursor genau einmal; lehnt der Editor das Löschen ab, wird nichts geschrieben (#255): `SATZ_RENDER_CLASS=ink.satz.CheckEntryPrefix render.sh x x <Ordner>`. Ohne Lexikon. |
| `src/ink/satz/CheckSymbolApostrophe.java` | Apostroph von der Symbolebene hängt am laufenden Wort, statt es zu ersetzen (#241): `SATZ_RENDER_CLASS=ink.satz.CheckSymbolApostrophe render.sh x x <Ordner>`. Ohne Lexikon. |
| `src/ink/satz/CheckWhatsNew.java` | „Neu in Satz“: Datei in beiden Sprachen, Neuinstallation zeigt nichts, eine nicht geschlossene erste Karte übersteht das nächste Update (#299), Update zeigt die installierte Version einmal, übersprungene Versionen alle, Herabstufung nichts: `SATZ_RENDER_CLASS=ink.satz.CheckWhatsNew render.sh x x <Ordner>`. Die Seite rendert als `What's new`, die Karte auf `Keyboard` mit `-Drender.ints=whatsNewSeen=61`. |
| `src/ink/satz/CheckSentenceStarts.java` | Nach einem fertigen Satz drei Satzanfänge in der Sprache des Satzes davor, leeres Feld bleibt leer, Schalter „Vorschläge am Satzanfang“ ab Werk aus: `SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckSentenceStarts render.sh x x <Ordner>`. |
| `src/ink/satz/CheckRevisitedWord.java` | Cursor mitten in einem Wort eines fertigen Texts: an jeder Stelle des Worts dieselbe Leiste, nie der Wortteil vor dem Cursor („oth“ in „oth|er“), bei „other“ drei Angebote, keine Lexikon-Stümpfe als Ersatz, leere Plätze still, ein Rückgängig nach einem Wort aus der Leiste (#516), lange Wörter wie „Straftatbestand“ mit drei Angeboten aus Wörtern gleichen Anfangs: `SATZ_RENDER_LEX=1 SATZ_RENDER_CONTEXT=1 SATZ_RENDER_CLASS=ink.satz.CheckRevisitedWord render.sh x x <Ordner>`. |
| `src/ink/satz/MeasureRevisit.java` | Gepaarte Messung der Leiste bei Cursor im Wort: je Zeile eines Panels (Sprache, Satz, Wortanfang, Wort; `app/everyday/results/leiste-revisit/panel.py`) Leiste und Zeit in eine Datei: `SATZ_RENDER_LEX=1 SATZ_RENDER_CONTEXT=1 SATZ_RENDER_CLASS=ink.satz.MeasureRevisit render.sh x x <Ordner> -Dmeasure.panel=<tsv> -Dmeasure.out=<tsv>`. Auf Baseline und Branch laufen lassen und vergleichen. |
| `src/ink/satz/CheckFixes0112.java` | Fix-Paket 0.11.2: kein „Wiederholen“ aus einer früheren Sitzung eines Felds, das den Text nicht mehr zeigt (#357), Privatmodus und Lernpause aus den Einstellungen bei offener Tastatur (#354), kein Großbuchstabe nach einer Zahl am Satzanfang (#352), mit Gegenproben: `SATZ_RENDER_CLASS=ink.satz.CheckFixes0112 render.sh x x <Ordner>`. Ohne Lexikon. |
| `src/ink/satz/MeasureDigitShift.java` | Messung zu #352: Sätze, die mit einer Zahl beginnen, am Feldanfang, nach Satzende und mitten im Satz getippt; schreibt je Fall eine Zeile nach `-Dmeasure.out=<Datei>`. Auf Baseline und Branch laufen lassen und vergleichen: `SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.MeasureDigitShift render.sh x x <Ordner> -Dmeasure.out=<Datei>`. |
| `src/ink/satz/CheckStripOffer.java` | Datum und Rechenergebnis in der Leiste (#321, #322): welche Texte welches Angebot bringen (Datum, Rechnung, Umrechnung, Dezimal- und Tausenderzeichen) und im echten Tastaturdienst, dass ein Tipp genau eine Änderung schreibt, ein veraltetes Angebot nichts und geschützte Felder keins zeigen: `SATZ_RENDER_CLASS=ink.satz.CheckStripOffer render.sh x x <Ordner>`. |
| `src/ink/satz/CheckClipPill.java` | Kopier-Angebot als Pille (Wahl E, 16.12.2026): Pille vorn neben Werkzeugen bzw. zwei Wörtern, Tipp fügt einmal ein, langes Drücken legt weg, Passwort-, E-Mail- und Adressfelder behalten die Zeile, später Long-Press schreibt nichts (#543), Test-ID am Knoten (#542), geteilte Tablet-Tastatur behält die Werkzeuge (#544); schreibt `kopier-pille-<design>.png`: `SATZ_RENDER_CLASS=ink.satz.CheckClipPill render.sh x x <Ordner> [-Drender.themes=satz-schwarz,standard-hell]`. |
| `src/ink/satz/CheckFixes0130.java` | Fixes für 0.13.0 außerhalb des Tipp-Pfads: eine Tipp-Reparatur mit Geheimnis-Form wird nicht gelernt (#577), die Diktat-Einrichtung merkt den Download nur mit Browser als geöffnet (#576), je mit Gegenprobe: `SATZ_RENDER_CLASS=ink.satz.CheckFixes0130 render.sh x x <Ordner>`. Ohne Lexikon. |
| `src/ink/satz/CheckClipCapture.java` | Zwischenablage-Verlauf (Befund des Maintainers vom 15.12.2026): was in Adressleiste, Suche, E-Mail-, Zahlen- oder Terminalfeld kopiert wird, landet im Verlauf und als Angebot in der Leiste; Passwort, Inkognito und Privatmodus bleiben draußen; ausgeblendet und vor geöffnetem Speicher kopiert wird aufgenommen: `SATZ_RENDER_CLASS=ink.satz.CheckClipCapture render.sh x x <Ordner>`. |
| `src/ink/satz/CheckEmojiOffer.java` | Emoji in der Leiste (`EmojiWords`): welche Wörter welches Emoji bringen und welche nicht, im Tastaturdienst Platz 3, ein Tipp schreibt Wort und Emoji in einer Änderung, nichts in Passwortfeld, Privatmodus, mit Schalter aus oder für ein inzwischen geändertes Wort: `SATZ_RENDER_CLASS=ink.satz.CheckEmojiOffer render.sh x x <Ordner>` (`emoji.tsv` wird immer mitgepackt). |
| `src/ink/satz/RenderOffers.java` | Die Angebote in der Leiste (Datum, Rechenergebnis, Emoji) je Design (`-Drender.themes=…`), über einen nachgestellten Editor getippt: `SATZ_RENDER_CLASS=ink.satz.RenderOffers render.sh x x <Ordner>`. |
| `src/ink/satz/CheckClipsGone.java` | Zwischenablage (#296): ein gelöschter Clip (ganzer Verlauf oder einzelner Eintrag) kommt nach einem Neustart des Tastaturdiensts mit unveränderter Systemzwischenablage nicht zurück, eine neue Kopie wird wieder aufgenommen. Echter `captureClip`, Neustart = neuer Vault aus der Datei. |
| `src/ink/satz/RenderScreens.java` | Startet jede Seite über ihren gespeicherten Zustand und schneidet das Bild auf den Inhalt |
| `src/ink/satz/Fixtures.java` | **Synthetische** Füllstände für `filled` und `few`: erfundene Wörter, Zähler und Berührungen, über die echten Speicherpfade geschrieben |
| `src/ink/satz/FakeKeyStore.java` | „AndroidKeyStore“ im Arbeitsspeicher, damit `Vault` und `WordMemory` öffnen |
| (in `render.sh`) | Leerer `SpeechService` anstelle des echten, der die sherpa-onnx-Klassen bräuchte; `render.sh` schreibt ihn beim Bauen, damit die Klasse im Repository nur einmal steht (CodeQL) |
| `stubs/androidx/test/…` | Minimale Ersatzklassen für die wenigen `androidx.test`-Typen, die Robolectric lädt (liegen nur auf Google Maven) |
| `sheet.py` | Kontaktbogen aus mehreren Bildern, optional beschriftet |

Nichts davon gehört zur App oder zum Test-APK: der Release-Build übersetzt nur `app/src`, `VERIFY.ps1` nur die
Dateien direkt in `app/qa`. Die Fülldaten sind erfunden und bleiben hier; die App zeigt nie Demo-Werte.

## Fallstricke

- Das `aapt` aus den Paketquellen liest die Ressourcentabelle von API 35 nicht; für `-I` dient deshalb die
  android-all von Android 14. Gerendert wird mit Android 15.
- Schriften und Texte bis 5 MB aus `app/assets` werden mitgepackt, sonst erscheint Roboto. Modelle bleiben draußen;
  Vorhersage und Diktat laufen im Render nicht.
- `PixelCopy` im Hardware-Modus ist nötig, der Software-Canvas ignoriert `clipToOutline` (eckige Gruppen).
- `ANIMATOR_DURATION_SCALE` steht auf 0, sonst zeigt das Bild Zwischenzustände der Eintrittsbewegung.
- Die Activity bekommt den Fensterfokus (`windowFocusChanged(true)`): Seiten zeichnen neue Daten nur im
  Vordergrund neu, ohne Fokus bliebe der erste Aufbau ohne die Summen der Engine stehen.
- android-all steht am Ende des Classpath, sonst findet Robolectric die instrumentierten Klassen nicht.
- `Locale.getDefault()` der JVM bestimmt Zahlenformate; `render.locale` setzt sie mit.
