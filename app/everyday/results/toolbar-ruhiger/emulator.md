# Emulatorprüfung PR #361 · Toolbar ruhiger (Stufe E)

- Build-Commit: `1d584b2`, signiert mit `app/BUILD.ps1`, Zertifikat SHA-256 `052c9c04…d78f` (stimmt mit den bisherigen Releases überein), per `adb install -r` installiert.
- Emulator: Android 15 (API 35), 1080×2400, Systemsprache Deutsch, Satz-Layout für die Prüfung auf QWERTZ (danach zurück).
- Ein erster Durchlauf auf `52149bc` (alle drei VERIFY-Läufe bestanden) wurde nach dem Nachtrag durch diesen Lauf auf `1d584b2` ersetzt.
- Alle Eingaben sind synthetisch. Screenshots zeigen Textfeld und Tastatur (Statusleiste abgeschnitten).

## VERIFY (in dieser Reihenfolge)

| Prüfung | Ergebnis |
|---|---|
| typing | bestanden, 34/34 |
| text-actions (direkt nach typing, #358) | bestanden, 5/5 |
| settings | bestanden, 36/36 (inkl. „toolbar reorder“, „toolbar visibility“) |

## Handprüfung

| Punkt | Ergebnis | Belege |
|---|---|---|
| (a) „Bin gleich da “, Werkzeuge → Rückgängig: Leiste zeigt „Rückgängig“ und „Wiederholen“ als zwei Felder | bestanden („da “ entfernt) | `a1-rueckgaengig-reihe.png` |
| (a) zweites Rückgängig: Cursor steht hinter „gleich“, Reihe bleibt | bestanden (Text „Bin gleich“) | `a2-zweites-rueckgaengig.png` |
| (a) Wiederholen (2×): Reihe bleibt, Text wieder „Bin gleich da “ | bestanden | `a3-wiederholen.png` |
| (a) ein Buchstabe danach: normale Leiste mit Vorschlägen | bestanden | `a4-buchstabe-normale-leiste.png` |
| (b) leeres normales Feld ohne Vorschläge: kein Werkzeug-Knopf links, Werkzeuge direkt | bestanden | `b1-leeres-feld-ohne-knopf.png` |
| (b) „Bin“ getippt: Knopf wieder da | bestanden | `b2-bin-mit-knopf.png` |
| (b) E-Mail-Feld: Knopf bleibt | bestanden | `b3-email-feld.png` |
| (c) „gut gemacht“ markiert, ABC, ( ), „ “ → „(GUT GEMACHT)“ in Anführung; Zurück blieb nach jedem Tippen stehen | bestanden | `c1-markiert.png`, `c2-nach-abc-klammern-anfuehrung.png` |
| (c) dreimal Zurück: „(GUT GEMACHT)“ → „GUT GEMACHT“ → „gut gemacht“ | bestanden, Text wie vorher | `c3-nach-dreimal-zurueck.png` |
| (d) „Bis morgen “: Datumschip zeigt „Sa., 12.12.“ vollständig | bestanden | `d1-datumschip.png` |
| (d) dasselbe mit Systemschrift 130 % | bestanden, vollständig | `d2-datumschip-schrift-130.png` |
| (d) Chip antippen, direkt „3+4=“: Chip „= 7“ (#359) | bestanden | `d3-rechenchip-nach-datum.png` |
| (d) „1 000 * 2=“: kein Rechen-Chip | bestanden | `d4-kein-rechenchip-1000x2.png` |

## Beobachtungen

- Im leeren Feld zeigte die Leiste auf diesem Emulator zuerst gelernte Satzanfänge („das gut es“) bzw. das Angebot kopierten Texts; in beiden Fällen steht der Knopf links, wie vorgesehen. Für (b) habe ich „Vorschläge am Satzanfang“ kurz ausgeschaltet und danach mit den ursprünglichen Einstellungen zurückgesetzt.
- Nach den VERIFY-Läufen war die private Eingabe noch an (Schloss in der Leiste, Werkzeuge in der Privat-Ansicht). Ich habe sie per Antippen ausgeschaltet. Ob der text-actions-Lauf sie stehen lässt, habe ich nicht weiter verfolgt (U).
- Der Chip-Text wächst mit 130 % Systemschrift nicht mit (die Vorschlagswörter schon); das Datum passt dadurch in beiden Fällen.
