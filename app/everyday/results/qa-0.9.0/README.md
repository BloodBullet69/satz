# QA vor 0.9.0 · Emulator (09.12.2026)

**Ergebnis:** Kein Blocker in der App gefunden. Ein Fehler in einer Prüfung (Befund 1). Auf dem Telefon nur eine Teilprobe (siehe unten).

## Stand und Testbuild
- Erst `ddb8173`, danach `809f7d7` (PR #287, #285/#286).
- Test-APK: `809f7d7`, versionName 0.8.12 / versionCode 62 (Version noch nicht angehoben), SHA-256 `ac2ddeb269071873eaba8f4a31d3f1738fa6b5d1e50a242de051a5aec5ffa9a2`. Zertifikat `052c9c04…d78f` (K). Berechtigungen: nur VIBRATE und RECORD_AUDIO (K).
- Update-Test mit einem Wegwerf-Build (versionCode 63, Platzhaltertext in „Neu in Satz“, auf `ddb8173`), nicht für das Telefon.

## Grün (E)
| Prüfung | Android 15 (de) | Android 14 (en) | Android 17 |
|---|---|---|---|
| typing (34 Schritte, mit Kopier-Vorschlag) | ja, beide Stände | nicht gelaufen | ja |
| settings | ja | ja | ja |
| mark-correction (#179) | ja | ja | ja |
| shift-gate, compound-parts | ja | ja | ja |
| compound-umlaut | ja | ja | nicht gelaufen |
| swipe (an: 19/20 Wörter, schnelles Tippen 0 Fehler) | ja, beide Stände | ja | nicht abschließbar |
| key-preview | ja, beide Stände | ja | nicht abschließbar |
| lex, hybrid, learn | ja | learn | ja |
| audit, speed, rotation, accepted-context, missing-spaces, personal-memory, sentence-capital, selected-word, touch-histogram | ja (`ddb8173`) | – | – |
| outside | rot (deutsches System, bekannt) | ja | – |

- **Update 0.8.12 → Testbuild (Android 14):** kein Absturz, gelernter Vorschlag bleibt, gelber Punkt, „Neu in Satz“ einmal, nach OK Karte und Punkt weg. Neuinstallation: kein Punkt am Einstellungssymbol. Die Karte selbst wurde bei Neuinstallation nicht bis zur Startseite geprüft (R durch `CheckWhatsNew` laut STATUS).
- **Wischtippen aus:** Wischer schreiben nichts, gleich wie 0.8.12.
- **Englisches i, ß in der Leiste:** wie beschrieben (`update-und-handproben.json`).
- **#285:** „gross“ bleibt im englischen Satz, „groß“ im deutschen, kein „aß“ bei „as“ (2 von 2 Läufen).
- **#286:** Entscheidung bleibt nach Adressfeld + Home; Passwortfeld zeigt keine; Inkognito löscht (siehe Befund 1). Die Handprobe lief nicht getrennt, die Schritte der Prüfung decken denselben Weg ab.

## Befunde
1. **Prüffehler `decision-diagnostics` (#287):** Schritt 5 erwartet nach dem Zurücknehmen wieder „isz“ → „ist“, die Tastatur lässt die abgelehnte Korrektur aber ruhen. Die Prüfung kann so nicht grün werden. Zur Kontrolle lokal (nicht committet) den Inkognito-Schritt vor das Zurücknehmen gestellt: „Erased by incognito field“ grün. Danach blieb in dieser Reihenfolge die Tastatur im Passwortfeld aus („Missing touch target a“, ebenso einmal im ersten Android-14-Lauf); in der Originalreihenfolge ist der Passwortschritt grün. Alle fünf Marken wurden einzeln gesehen, nie in einem Lauf. Vorschlag: Schritt umstellen oder ein zweites Tippfehlerwort nehmen.
2. **Zurück auf 0.8.12 nach einem Wischer:** 0.8.12 zeigt Gelerntes nicht mehr an (Format 4). Wieder auf dem neuen Stand ist es da. Nicht geprüft: längeres Tippen in 0.8.12 dazwischen (könnte die Datei überschreiben).
3. **Bekannt rot (#214), nicht verschlechtert:** `personal-multi-repair`, `phrase-prefix` mit denselben Meldungen; `outside` nur bei deutschem System.
4. **Prüfungen abhängig vom Gerätestand:** `decision-diagnostics` scheitert mit altem Lerndaten-Stand, offener „Neu in Satz“-Karte oder nicht beendeter Einrichtung; `audit` braucht Daten aus früheren Läufen (auf frischen Daten rot).
5. **Android-17-Emulator:** `system_server` bricht im Bild `TaskSnapshotPersister` ab (bekannt, #205). Danach scheitern `swipe` und `key-preview`. Kein Hinweis auf Satz.
6. **Kleinigkeiten, nicht weiter untersucht:** Wischtest liest „schön“ als „Schon“ (1 von 20). Bei „Viele Gruss“ steht „Russische“ vor „Gruß“ (nicht gegen 0.8.12 verglichen). Wird die Einrichtung erst nach einem Update beendet, erscheint die Karte erst beim nächsten Öffnen.

## Ungeprüft
Wischen, Tastenvorschau und Diagnose auf dem Telefon, Diktat, Tablet, Android 11, #255 mit einem ablehnenden Editor (nur R), Latenz gepaart (nur ein Lauf `speed`), Release-Build mit versionCode 63 und den echten Texten für „Neu in Satz“ (die fehlen noch in `whatsnew.txt`, ohne sie erscheint keine 0.9.0-Karte).

## Telefon (G): Galaxy S26 Ultra, Android 17, Testbuild `809f7d7`
Über der vorhandenen Installation (Testbuild von PR #278, gleiches Zertifikat) installiert, nichts deinstalliert. Getippt nur im nicht lernenden Testfeld auf der Diktat-Seite; danach geleert.

| Punkt | Ergebnis |
|---|---|
| Installation, Satz bleibt aktive Tastatur, kein Eintrag im Absturzprotokoll | ja |
| „Neu in Satz“-Karte beim Öffnen (Text 0.8.12) | erschienen, mit OK geschlossen |
| „Das isz“ + Leertaste | „das ist“; Rücktaste gibt „das isz“ zurück |
| „mprgen.“ | „morgen.“; Rücktaste gibt „mprgen“ zurück |
| „isz?“ | „ist?“ |
| Wischtippen, Tastenvorschau | **nicht prüfbar**: im nicht lernenden Feld sind beide absichtlich aus |
| Korrektur-Diagnose nach App-Wechsel | **nicht geprüft** (braucht ein lernendes Feld; die Seite zeigt eigene Eingaben) |

Der Wischtipp-Schalter wurde kurz eingeschaltet und wieder auf Aus gestellt. Verbindung danach getrennt.

## Nachtrag: Wischen mit „Nur Englisch“ (E, Android 15, `809f7d7`)
Wischtippen ist auch mit „Nur Englisch“ verfügbar. Saubere Linien durch die Tastenmitten, QWERTY, je ein Lauf, ohne Gelerntes, in beiden Modi dieselben Spuren (`swipe-nur-englisch.json`). Saubere Linien sind leichter als echte Finger.

| | Nur Englisch | Deutsch und Englisch |
|---|---|---|
| 25 englische Wörter in 5 Sätzen | 25 richtig | 25 richtig |
| schon, uber, strasse, gruss, fur, mussen | Schón, under, straw, Grus, fur, modern | Schon, über, Straße, Gruß, für, müssen |

Mit „Nur Englisch“ erschien weder als Wort noch in der Leiste ein ß oder Umlaut. Eine Auffälligkeit: Die Spur „schon“ ergibt dort „Schón“ (mit Akzent); „Schott“, „Scholl“, „Grus“ in Leiste oder Ergebnis wirken wie Namen aus dem Lexikon.
