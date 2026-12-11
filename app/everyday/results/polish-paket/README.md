# Polish-Paket (PR #371): Emulatorprüfung

Stand: c8c82c9, 11.12.2026. Nachweisstufe **E**.
Gerät: Emulator Android 15 (API 35), 1080×2400, deutsche Systemsprache. App-Build per `app/BUILD.ps1`,
Release-Zertifikat geprüft (SHA-256 052c9c04…d78f), per `adb install -r` über 0.10.1 installiert (Update-Pfad, bestehende Daten).

## VERIFY

| Gruppe | Ergebnis | Datei |
|---|---|---|
| typing | 34/34 | result-typing.json |
| settings | 36/36 | result-settings.json |
| everyday | 4/4 | result-everyday.json |
| everyday-options | bestanden | result-everyday-options.json |
| everyday-reload | bestanden | result-everyday-reload.json |

- everyday scheiterte im ersten Lauf mit `Expected Ä; got ä`. Ursache ist der Gerätezustand, nicht der PR:
  die Prefs des Emulators haben `capital=false` (Großschreibung am Satzanfang aus; bekannte Falle dieses Emulators).
  Mit `capital=true` bestanden alle 4 Schritte; danach wurden die ursprünglichen Daten wiederhergestellt.
- Fixture-Änderung war **nicht** nötig: `tool("Layout")` und die Kürzel-Werkzeuge wurden gefunden.
  Das liegt am Update-Pfad: Das Gerät hatte keine eigene Leiste (`tools` fehlte), aber `layout=QWERTY` und keine Kürzel.
  `Vault.keepTools` schrieb daraufhin `Clipboard,Emoji,Layout,Undo`: Layout bleibt, weil das Layout einmal gewechselt wurde,
  Textkürzel fallen weg, weil keine angelegt waren. Damit ist die Regel „Layout ab Werk aus, außer man hat es gewechselt“
  auf diesem Gerät belegt (E). Die typing-Fixture setzt ihre Leiste ohnehin selbst (`Board.TOOLS_BEFORE+",Cursor"`).
- PanelTest ist kein VERIFY-Check (Gboard-Vergleichspanel) und lief hier nicht.

## Handprüfung

| | Prüfung | Ergebnis | Beleg |
|---|---|---|---|
| a | Emoji-Taste halten → Rechner; 1 2 × 3 → Leiste „12 × 3 = 36“; „Ergebnis einfügen“ schreibt 36 | bestanden | a1, a2 |
| a | Symbol oben links → Zahlen-Modus („Zahlen gehen direkt ins Feld“), 4 2 → Feld „42“; ABC → Buchstaben | bestanden | a4 |
| a | Emoji-Taste kurz tippen → Emoji-Fach (Häufig/Smileys) | bestanden | – |
| b | Punkt halten → Leiste `! : ; ? … -`, ohne Bewegung „?“, zu „!“ geschoben → „!“; Punkt tippen → „.“ | bestanden | b1 |
| c | Mehrzeiliges Feld mit Senden (Test-App, IME_ACTION_SEND): Enter halten → Zeilenumbruch, 0× gesendet; Enter tippen → gesendet | bestanden | c2, c3 |
| d | Leisten-Editor: Textkürzel „nicht in der Leiste“ → eingeblendet; Fach → „Kürzel anlegen“, „mfg“, Enter, Text, Sichern → in der Liste; „mfg“ im Feld → Text in der Leiste; Zielfeld blieb während des Formulars leer | bestanden, **ein Befund** | d1, d5–d7 |
| e | Schloss tippen → „Private Eingabe“, Schloss gold; lange drücken → „Lernpause bis …“, Schloss gold | bestanden | e1, e2 |
| f | Zahlenfeld (Dezimal und Telefon): Nummernfeld in 4 Spalten (`1 2 3 −`, `4 5 6 ␣`, `7 8 9 ⌫`, `#+= 0 . ⏎`), Punkt schreibt „.“ („1.5“) | bestanden | f2 |

Hinweis zu e: Das Schloss sieht bei „Private Eingabe“ und bei „Lernpause“ gleich aus (gold, gefüllt); unterschieden
wird über den Text in der Leiste.

## Befund: Shift im Kürzel-Formular schreibt Kleinbuchstaben

Im Kürzel-Formular zeigt die Tastatur nach Shift (und bei leerem Text automatisch) Großbuchstaben, eingefügt werden aber
Kleinbuchstaben. Gespeichert wurde „mit freundlichen grüßen“ statt „Mit freundlichen Grüßen“.

- Textanfang, automatisch großgestellt (Tasten zeigen Großbuchstaben), „a“ tippen → „a“ (d9 oben).
- Mitten im Text Shift, „b“ → „b“, die Tasten waren groß (d8, d9 unten).
- Gegenprobe im normalen App-Feld: Shift, „b“ → „B“.

Vermutete Ursache (T, Code gelesen): `Board.character` reicht beim Tippen den Kleinbuchstaben an `alternate(c)` →
`SatzIME.letter(value)`; im Formular (`board.searching`) geht er direkt an `Board.search(value)`, bevor die Shift-Logik
des normalen Pfads greift. f3dbfd4 setzt Shift im Formular zwar zurück und zeigt die großen Tasten, wendet ihn aber nicht
auf den Buchstaben an.

## Nicht geprüft

- Telefon-App/Wähltastatur selbst (die Wähltastatur nutzt keine Tastatur-App); geprüft mit Telefon- und Dezimalfeld einer Test-App.
- Echte Chat-App: Senden geprüft mit einer Test-App (mehrzeilig, IME_ACTION_SEND).
- Neuinstallation ohne Altdaten (Standardleiste ohne Layout/Textkürzel) nur im Code gelesen, nicht auf dem Emulator.
