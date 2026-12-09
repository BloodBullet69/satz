# Emulator-Kurzprüfung vor 0.9.2 (09.12.2026)

**Ergebnis:** Kein Blocker. Alle vier Prüfpunkte bestanden (Stufe **E**). Beim schnellen Tipp nach dem Wischen blieb einmal ein zusätzliches Leerzeichen an der angetippten Stelle stehen. Das ist die bekannte Einschränkung aus #305, Text ging nicht verloren.

## Stand und Testbuild
- Versions-Commit `0d8ad02` (Version 0.9.2, versionCode 65), lokal mit `app/BUILD.ps1` gebaut.
- APK SHA-256 `22cd3059de054ebe966a07f49bfbdc29793e8606ad5492fefb2c89d8369c2359`. Das Zertifikat `052c9c04…d78f` habe ich vor dem Build im Schlüssel und danach in der APK geprüft (K). Berechtigungen: nur VIBRATE und RECORD_AUDIO (K).
- Emulator: Android 15 (API 35, google_apis), Systemsprache Deutsch. 0.9.2 per `install -r` über den installierten 0.9.1-Testbuild (vC 64), ohne Deinstallation. Gelernte Daten blieben erhalten: Nach dem Update zeigte die Seite Intelligenz das bisherige Gedächtnis mit 230 gezählten Wörtern und 22 Wörtern in „Wird gelernt“. Die Seite „Neu in Satz“ zeigt 0.9.2 (`neu-in-satz.png`).
- Einstellungen: Deutsch und Englisch, QWERTY, Wischtippen (Beta) an, „Satzanfang groß“ aus (Bestand). Getestet wurde im Textfeld der Prüf-App.
- Wischspuren laufen über die Touch-Schnittstelle des Emulators: gerade Linien durch die Tastenmitten, 8 ms je Punkt. Tipps auf Tasten gingen per `input tap`.
- Nach der Prüfung habe ich Einstellungen und Gedächtnis auf den Stand vor der Prüfung zurückgespielt.

## Prüfpunkte
| Punkt | Ergebnis | Beleg |
|---|---|---|
| a) #304 QWERTY: „i“ + Leerzeichen im leeren Feld | bestanden, 3 von 3 Läufen ergeben `I ` (Leiste: have · am · don't) | `304-qwerty.json`, `304-qwerty.png` |
| a) #304 Gegenprobe QWERTZ | bestanden, 3 von 3 Läufen ergeben `i `. Danach Layout wieder QWERTY | `304-qwertz.json`, `304-qwertz.png` |
| b) #305 „sag bitte“ getippt, „hallo“ gewischt, sofort hinter „sag“ getippt (0/20/50 ms nach Loslassen, 12 Läufe) | bestanden. Das Wischwort landete **nie** an der neuen Stelle, kein Buchstabe fehlte. Ergebnisse: 7× `sag bitte ` (Wort verworfen, Cursor hinter „sag“), 4× `sag bitte hallo ` (Wort vor dem Tipp am Ende geschrieben, zulässig), 1× `sag  bitte` (zusätzliches Leerzeichen an der angetippten Stelle, Lauf 1, 0 ms). Zum Vergleich auf 0.9.0: 1 von 21 Läufen mit Wort an der neuen Stelle | `305-wisch-dann-tippen.json` |
| c) #317 Zusatzwort „tischnachbar“ (in `swipe-extra.txt`, nicht im Lexikon) | bestanden. Gewischt wurde „tischnachbarn“, das Feld zeigte „Tischnachbarn“, die Leiste bot „tischnachbar“ an erster Stelle der Lesarten an. Zweimal gewählt (je mit einem weiteren Wort danach). Nach der ersten Wahl: kein Abschnitt „Beim Wischen gelernt“. Nach der zweiten Wahl: Abschnitt mit 1 Wort „tischnachbar“. Antippen öffnet „tischnachbar löschen?“, nach „Löschen“ ist der Abschnitt weg, auch nach erneutem Öffnen | `317-wahl1.json`, `317-wahl2.json`, `317-wahl1-gewischt.png`, `317-gelernt-liste.png`, `317-loeschen-dialog.png`, `317-nach-loeschen.png` |
| d) VERIFY `swipe` (vorher „Satzanfang groß“ an, siehe #313) | bestanden. 19 von 20 sauberen Wörtern, „schön“ wurde zu „Schon“, wie bei 0.9.1. Schnelles Tippen: 0 Fehler in 16 Läufen. Antwortzeit p95 29 ms | `verify-swipe.json` |

## Beobachtungen
1. **#305, Rest:** In 1 von 12 Läufen blieb ein Leerzeichen an der angetippten Stelle stehen. Bei verworfenem Wischwort bleibt außerdem das Leerzeichen am Textende stehen. Beides ist als Einschränkung bekannt, Text ging nicht verloren.
2. **#317:** Ein Zusatzwort, das beim Wischen gleich vorn steht und nicht aus der Leiste gewählt wird, kommt nicht in den Abschnitt. Probiert habe ich das mit „wochenendausflug“, das direkt geschrieben wurde. Das entspricht der Regel, die nur die Wahl in der Leiste zählt.

## Nicht geprüft
- Ob das gelernte Zusatzwort danach beim Wischen oder Tippen vorn steht. Der saubere Wischer schrieb es schon vorher direkt.
- Telefon (G), andere Android-Versionen.
