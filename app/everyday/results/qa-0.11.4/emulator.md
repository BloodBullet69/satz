# Emulatorprüfung 0.11.4 (Release-Kandidat)

Stufe **E**, 16.12.2026. Android 16 (API 36) Telefon-AVD, 1080×2400, 420 dpi, Host-GPU, Systemsprache Englisch, Satz-Oberfläche für die Handprüfung per App-Sprache Deutsch.

- Build: `9d732e92`, lokal mit `app/BUILD.ps1`.
- APK: versionName 0.11.4, versionCode 76, 116.220.689 Bytes, SHA-256 `4ec792f891f5e2590ac07741e0a335873809257fd906f95863c7f4739d08b44b`.
- Signatur: Zertifikat SHA-256 `052c9c04…d78f`, gleich wie bei allen bisherigen Releases. `scripts/release/verify.py` bestanden (55 Assets).
- Neubau auf dem späteren Stand `6d7cec4f` (nur Doku und ein Code-Kommentar geändert): bytegleiche APK, gleicher SHA-256.
- Berechtigungen: `RECORD_AUDIO`, `VIBRATE`, keine Netzwerkberechtigung.
- Ausgangsstand für das Update: die veröffentlichte 0.11.3 (APK SHA-256 `7c819ce7…581e`, gleich dem Asset von `satz-0.11.3`).

## Ergebnis

| Punkt | Ergebnis | Beleg |
|---|---|---|
| Update 0.11.3 → 0.11.4 per `install -r` | bestanden | Vorher mit 0.11.3 Satz als Standard, ein paar Sätze getippt. Danach bleibt Satz Standard und aktiviert, die Tastatur öffnet sich. Prefs, `context.xml`, `memory.v1` und `personal.v1` sind vor und nach dem Update md5-gleich. Das vorher gelernte Wort „Quarkladen“ wird weiter vorgeschlagen (`update-gelerntes-wort.png`). |
| „Neu in Satz“ | bestanden | Zeigt oben Version 0.11.4 mit den drei Punkten Kopieren, Leiste, Eigenes Design (`k-neu-in-satz.png`). |
| VERIFY typing | 34/34 bestanden | `result-typing.json` |
| VERIFY settings | 38/38 bestanden | `result-settings.json` |
| a) #548 Zurück-Taste mit Änderung | bestanden | Hintergrund geändert, Zurück-Taste: Karte „Nicht gespeichert“ mit Speichern / Verwerfen / Abbrechen (`a-karte-nicht-gespeichert.png`). |
| a) Abbrechen | bestanden | Die Seite „Eigenes Design“ bleibt offen, die Änderung bleibt stehen. |
| a) Verwerfen | bestanden | Zurück auf der Design-Seite. `theme` und alle `mix*`-Prefs sind wieder wie beim Öffnen (vorher nicht gesetzt, danach wieder nicht gesetzt). |
| a) Speichern in der Karte | bestanden | Namensabfrage „Design speichern“ steht über der Tastatur („Speichern“ bei y 1359–1485, Tastatur ab y 1580; `a-namensabfrage-ueber-tastatur.png`). Speichern legt „Mein Design 1“ an und verlässt die Seite. |
| a) Ohne Änderung / nach Speichern | bestanden | Öffnen und sofort Zurück: keine Frage. Ändern, über „Als eigenes Design speichern“ sichern, dann Zurück: keine Frage. |
| a) Kopf-Pfeil | bestanden | Gleiche Karte. Abbrechen bleibt auf der Seite; Verwerfen stellt den vorherigen Stand (eigenes Design mit „Mein Design 2“-Mischung) exakt wieder her. |
| a) Design-Seite, Satz Schwarz: acht Akzente | bestanden | Alle acht in einer Zeile (`a-akzente-eine-zeile.png`). Jeder der acht Punkte angetippt: Auswahl wandert mit, `themeAccent` wird ice, apricot, lavender, neutral, gold, rose, coral, sage. |
| b) #554 Cursor in „offensichtlich“ | bestanden | offensichtliche · offensichtlichen · offensiv |
| b) Cursor in „Straftatbestand“ | bestanden | Straftatbestände · Straftaten · Straftäter (`b-cursor-straftatbestand.png`) |
| b) Cursor in „ausserhalb“ | bestanden | außerhalb · außerdem · außerordentlich |
| b) Gegenprobe „other“ | bestanden | others · otherwise · Otter, drei ganze Wörter |
| b) #557 „The theoryx is wrong.“ auf QWERTZ, Cursor in „theoryx“ | bestanden | theory · theory's · theorem, keine deutschen Füllwörter (`b-theoryx-englisch.png`). Zwei Cursorstellen, gleiches Ergebnis. |
| b) Cursor in „California“ | bestanden | California’s · Californians · Caliber, kein zweites „California's“ (`b-california.png`). |
| b) Cursor in „California’s“ (typografischer Apostroph) | bestanden | Californias · California · Californians, keine Apostroph-Doppel. |
| c) #541 Kopier-Pille, leeres Feld | bestanden | Pille vorn, Werkzeuge daneben. |
| c) Ein Wort getippt | bestanden | Pille vorn, zwei Wörter daneben (`c-pille-mit-woertern.png`). |
| c) Tipp auf die Pille | bestanden | Kopierter Text genau einmal eingefügt, Pille weg. |
| c) Langes Drücken (900 ms) | bestanden | Feld unverändert, Pille weg, nichts eingefügt. |
| d) `logcat -b crash` am Ende | leer | 0 Zeilen |

## Hinweise (keine Befunde)

- Die acht Akzentflächen sind je 111×126 px groß, also etwa 42×48 dp. In 0.11.3 waren es 85×48 dp in zwei Reihen. Alle acht ließen sich per Tipp in die Mitte sicher wählen; ob die schmaleren Flächen mit dem Finger auf dem Telefon gut treffen, ist ungeprüft (U).
- „Otter“ (großgeschrieben) neben „other“ wirkt deutsch, ist aber ein ganzes Wort und kein Wortteil.
- Der Text der Testsätze begann teils klein („das ist …“, „we moved …“), weil das Testskript nach dem Leeren des Felds die automatische Großschreibung mit der Umschalttaste wieder ausgeschaltet hat. Das ist eine Folge des Skripts, nicht der Tastatur.
- „ausserhalb“ wurde beim Tippen nicht in „außerhalb“ geändert; die Leiste bietet „außerhalb“ an.

## Grenzen

- Ein AVD, keine Prüfung auf dem Telefon. Das Update lief per `adb install -r`, nicht über den Paketinstaller.
- Cursor wurde mit Pfeiltasten gesetzt, nicht durch Antippen.
- Kopieren lief über Strg+A/Strg+C im Testfeld bei geschlossener Tastatur, danach neu geöffnetes Feld (wie aus einer anderen App).
- App-Daten und App-Sprache sind nach der Prüfung zurückgesetzt (md5 gleich), der Release-Kandidat bleibt installiert.
