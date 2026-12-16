# Emulatorprüfung 0.11.5 (Release-Kandidat)

Stufe **E**, 16.12.2026. Android 16 (API 36) Telefon-AVD, 1080×2400, 420 dpi, Host-GPU, Systemsprache Englisch, Satz-Einstellungen für die Handprüfung per App-Sprache Deutsch.

- Geprüfter Build: `94874ebf` (Versions-PR #569), lokal mit `app/BUILD.ps1`. Ein erster Build auf `2ed837f4` wurde verworfen, als `94874ebf` dazukam; alle Prüfungen unten liefen auf dem Build von `94874ebf`.
- APK: versionName 0.11.5, versionCode 77, 116.220.689 Bytes, SHA-256 `47208d3c86abe18773dd249aeb7926bdd3c5c1bb678fce79b363e4b24c0a6834`.
- Signatur: Zertifikat SHA-256 `052c9c04ee91742aebe025a5df9ea05e6a06d7517099ccf3bda8391ae545d78f`, gleich wie bei allen bisherigen Releases. `scripts/release/verify.py` bestanden (55 Assets).
- Berechtigungen: `RECORD_AUDIO`, `VIBRATE`, keine Netzwerkberechtigung.
- Ausgangsstand für das Update: 0.11.4 (versionCode 76, APK SHA-256 `4ec792f8…b44b`, der Release-Kandidat von 0.11.4).

## Ergebnis

| Punkt | Ergebnis | Beleg |
|---|---|---|
| Update 0.11.4 → 0.11.5 per `install -r` | bestanden | Vorher mit 0.11.4 das neue Wort „Zimtwolke“ dreimal getippt; 0.11.4 schlägt es nach „Zimtw“ vor. Nach dem Update bleibt Satz Standard-Tastatur. Prefs, `context.xml`, `memory.v1` und `personal.v1` sind vor und nach dem Update md5-gleich. „Zimtwolke“ steht nach „Zimtw“ weiter vorn in der Leiste (`update-gelerntes-wort.png`). |
| „Neu in Satz“ | bestanden | Zeigt oben Version 0.11.5 mit „Behoben“: Passwortfelder, Eigenes Design (Schriftgröße), Rückgängig nach „Private Eingabe“, Kopieren (`k-neu-in-satz.png`). |
| VERIFY typing | 34/34 bestanden | `result-typing.json` |
| VERIFY settings | 38/38 bestanden | `result-settings.json` |
| a) Textfeld vom Typ Text (ohne Passwort-Variante) mit Hinweis „Passwort“ | bestanden | Eigene kleine Test-App mit zwei Feldern. Im Feld „Passwort“ zeigt die Leiste nur Werkzeuge, „Private field“ (englische Systemsprache; deutsch „Geschütztes Feld“) und Einstellungen; nach „geheim“ kommen keine Wörter (`a-hinweis-passwort-leiste.png`). Gegenprobe im Feld „Notiz“ derselben App: „zimtw“ bringt Zimtwolke · Zimt · Time. |
| b) Chat-Fixture: „Private Eingabe“ an, wieder aus, Wort tippen, Rückgängig | bestanden | An: Leiste zeigt „Private, on“ (`b-privat-an.png`). Aus, dann „hallo “ getippt (`b-nach-privat-getippt.png`). Rückgängig in der Werkzeugleiste: Feld leer, „Redo“ wird aktiv (`b-rueckgaengig.png`). |
| c) Design „Hoher Kontrast“, dann Eigenes Design, nur Akzent geändert (Gelb → Lavendel) | bestanden | Vorschau vorher/nachher (`c-eigenes-design-vorher.png`, `c-eigenes-design-nachher.png`, Ausschnitt nebeneinander `c-vergleich-vorschau.png`). Zahlen- und Buchstabenreihen der Vorschau sind pixelgleich, nur Akzentstellen (erstes Leistenwort, Enter) ändern die Farbe. Schrift bleibt „Kräftig“. Danach mit Zurück → „Verwerfen“ verlassen. |
| d) Kopier-Pille: Text kopiert, Pille antippen | bestanden | Kopiert wie aus einer anderen App (Strg+A/Strg+C, Feld neu geöffnet). Pille „kopiertext“ vorn (`d-pille-angeboten.png`); Tipp fügt den Text genau einmal ein, Pille weg (`d-pille-eingefuegt.png`). |
| d) Kopier-Pille lang drücken (900 ms) | bestanden | Neuer Text kopiert, Pille lang gedrückt: Feld bleibt leer, Pille weg (`d-pille-langdruck.png`). |
| `logcat -b crash` am Ende | leer | 0 Zeilen (Puffer vor dem Update geleert) |

## Hinweise (keine Befunde)

- In (a) und (b) stehen getippte Wörter klein, weil das Testskript die automatische Großschreibung mit der Umschalttaste ausschaltet. Folge des Skripts, nicht der Tastatur.
- In (d) hatte die Tastatur das Design „Hoher Kontrast“ aus Punkt (c); das ändert an der Pille nichts.

## Grenzen

- Ein AVD, keine Prüfung auf dem Telefon. Das Update lief per `adb install -r`, nicht über den Paketinstaller.
- (a) prüft Leiste und Wortvorschläge im Hinweis-Passwortfeld. Dass dort nichts gelernt wird, ist nicht eigens auf dem Emulator nachgewiesen (Speicher verschlüsselt); dafür gibt es die Render-Prüfung `CheckFixes0115` (R).
- #561 (Leistenwort nach Cursorwechsel), #562 (zerlegte Akzente), #559 (Diktat-Wiederherstellung) und #565 (Pille unter dem Finger, während neue Wörter kommen) wurden auf dem Emulator nicht eigens herbeigeführt.
- App-Daten sind nach der Prüfung auf den Stand vor der Prüfung zurückgesetzt (md5 gleich), App-Sprache zurückgesetzt, der Release-Kandidat 0.11.5 bleibt installiert.

## Nachtrag: Build `8a30a4c6` (Kopier-Pille, 16.12.2026)

Stufe **E**, gleiches AVD. Anlass: Auf dem Telefon kam die Kopier-Pille nach Einfügen oder Ausblenden zurück (`641f49c6`: Weglegen gilt feldübergreifend; `8a30a4c6`: dieselbe Kopie, zweimal gemeldet, gilt nicht als neu).

- Geprüfter Build: `8a30a4c6`, lokal mit `app/BUILD.ps1`. APK: versionName 0.11.5, versionCode 77, 116.220.689 Bytes, SHA-256 `8d5824f5e9ba924bc1afdd71e13ca591ecb5f9faeae983bf68840a74c8b0a599`. Zertifikat `052c9c04…d78f`, `verify.py` bestanden (55 Assets), Berechtigungen nur `RECORD_AUDIO` und `VIBRATE`.
- Ausgangsstand: die veröffentlichte 0.11.3 (APK SHA-256 `7c819ce7…581e`) mit den Daten vor der Prüfung.

| Punkt | Ergebnis | Beleg |
|---|---|---|
| Update 0.11.3 → 0.11.5 direkt per `install -r` | bestanden | Mit 0.11.3 „Mohnzopf“ dreimal getippt (vorgeschlagen nach „Mohnz“). Danach bleibt Satz Standard-Tastatur, Prefs, `context.xml`, `memory.v1`, `personal.v1` md5-gleich, „Mohnzopf“ steht weiter vorn (`u2-update-0113-gelerntes-wort.png`). |
| Pille antippen | bestanden | Pille vorn (`p-b-pille.png`), Tipp fügt den Text einmal ein. |
| … anderes Feld (Chat-Fixture), dann zurück ins erste Feld | bestanden | Keine Pille, weder im anderen Feld noch nach der Rückkehr (`p-b-anderes-feld.png`, `p-b-zurueck.png`). |
| Neu kopiert, Pille lang drücken (900 ms) | bestanden | Pille weg, nichts eingefügt (`p-c-nach-halten.png`). |
| … Feld verlassen, anderes Feld, zurück | bestanden | Keine Pille (`p-c-zurueck.png`). |
| Anderen Text kopiert | bestanden | Pille erscheint wieder (`p-d-neue-kopie.png`). |
| VERIFY typing | 34/34 bestanden | `result-typing-8a30a4c6.json` |
| `logcat -b crash` am Ende | leer | 0 Zeilen |

Hinweise:

- Den zweiten Clip-Wechsel, den Samsung-Geräte nach jeder Kopie melden, gibt es auf dem AVD nicht. Ob die Pille auf dem Telefon nicht mehr zurückkommt, ist hier ungeprüft (U); dafür ist der Telefontest da.
- Gewollte Folge von `8a30a4c6`: Wer denselben Text binnen 60 s nach dem Einfügen noch einmal kopiert, bekommt keine Pille (auf dem AVD beobachtet). Der Text liegt trotzdem in der Zwischenablage und im Verlauf.
- Daten danach wieder auf den Stand vor der Prüfung gesetzt (md5 gleich), AVD heruntergefahren.
