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
`Touch accuracy`, `Prediction and learning`, `Keys and appearance`, `Dictation`, `Privacy`, `About`, `Toolbar`,
`Learned words`, `Learned corrections`, `Personal dictionary`, `Text shortcuts`, `Setup`). Die Tippübung hat vier
Momente: `Practice` (Satz wartet), `Practice typing` (mitten im Satz, befüllt mit einem Vertipper), `Practice ready`
(Satz vollständig) und `Practice done` (Tagesziel erreicht). Weitere Schalter: `-Drender.font=<Faktor>` (Schriftgröße
des Systems, Standard 1), `-Drender.height=<dp>` (Standard 2400), `-Drender.motion=1` (Animationen nicht auf den
Endzustand stellen), `-Drender.on=<Schalter mit Komma>` bzw. `-Drender.off=<Schalter mit Komma>` (Einstellungen nach dem Befüllen ausschalten, etwa `learn` für
die zurücktretende Zeile „Persönliche Angaben lernen“), `-Drender.prefs=<Schlüssel=Wert&&…>` (Text-Einstellungen vor dem Aufbau setzen, etwa `hintKeys=q1w2&&numpad=calc` für die Erweiterte Anpassung), `-Drender.type=<Text>` (tippt den Text in das erste Eingabefeld
der Seite, etwa in die Suche der gelernten Wörter), `-Drender.ime=selected` (Satz ist die aktive Tastatur, für die Einrichtungsschritte 3 und 4), `-Drender.many=<n>` (n erfundene gelernte Wörter für lange Listen).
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
| `src/ink/satz/RenderThemes.java` | Die Tastatur in jedem Design (Buchstaben mit Leiste, Shift, Symbole, Ziffernblock, Emoji, Zwischenablage, Cursor), je Design ein Bogen und je Zustand ein Bild für den Pixelvergleich mit einem Baseline-Commit: `SATZ_RENDER_CLASS=ink.satz.RenderThemes render.sh x x <Ordner> [-Drender.themes=satz-schwarz]`. |
| `src/ink/satz/CheckThemes.java` | Lädt alle Designs wie die App, prüft Kontrast, „Satz Schwarz“ gegen den eingebauten Wert und die Einstellungen: `SATZ_RENDER_CLASS=ink.satz.CheckThemes render.sh empty x <Ordner>`. |
| `src/ink/satz/CheckSpaceBatch.java` | Leerzeichen nach Korrektur, Vorschlag und Satzzeichen-Tausch kommt mit dem Wort als eine Änderung bei der App an (`SPACE_IN_BATCH`), auch in vorbefüllten Feldern: `SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckSpaceBatch render.sh x x <Ordner>`. `SATZ_RENDER_LEX=1` packt das Lexikon (55 MB) mit, damit die Autokorrektur arbeitet. |
| `src/ink/satz/CheckSymbolApostrophe.java` | Apostroph von der Symbolebene hängt am laufenden Wort, statt es zu ersetzen (#241): `SATZ_RENDER_CLASS=ink.satz.CheckSymbolApostrophe render.sh x x <Ordner>`. Ohne Lexikon. |
| `src/ink/satz/RenderScreens.java` | Startet jede Seite über ihren gespeicherten Zustand und schneidet das Bild auf den Inhalt |
| `src/ink/satz/Fixtures.java` | **Synthetische** Füllstände für `filled` und `few`: erfundene Wörter, Zähler und Berührungen, über die echten Speicherpfade geschrieben |
| `src/ink/satz/FakeKeyStore.java` | „AndroidKeyStore“ im Arbeitsspeicher, damit `Vault` und `WordMemory` öffnen |
| `src/ink/satz/SpeechService.java` | Leerer Dienst anstelle des echten, der die sherpa-onnx-Klassen bräuchte |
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
