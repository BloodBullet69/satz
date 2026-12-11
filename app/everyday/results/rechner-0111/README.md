# Emulatorprüfung Rechner, Punkt- und Enter-Halten (PR #389, 0.11.1)

Stufe **E**. Emulator Android 16 (API 36.0, pixel_6, Google-APIs-Image), Satz als Update über die installierte 0.11.0, lokaler Gerätetest-Build mit `app/BUILD.ps1`, Zertifikat SHA-256 `052c9c04…d78f` (stimmt mit den Releases überein). App-Sprache Englisch, Layout QWERTZ, Sprachen DE · EN.

Geprüft auf zwei Ständen des PR-Branches:

| Stand | APK SHA-256 | VERIFY typing | VERIFY settings | Handprüfung |
|---|---|---|---|---|
| 12538479 | b8ef1f60…9cbb | 34/34 | 37/37 | a–f bestanden |
| b5a07338 (0.11.1, versionCode 73) | 34b653fb…4004 | 34/34 | 37/37 | a–f bestanden |

Die Screenshots zeigen den Endstand b5a07338.

## Handprüfung

- **a) Symbole im Eck:** Emoji-Taste mit kleinem, blassem Rechner-Symbol oben rechts, Punkt-Taste mit „?!“ (01, 02). Bestanden.
- **b) Rechner bleibt beim Tippen ins Feld:** Emoji halten (900 ms) öffnet den Rechner, „5+3“ getippt, dann in das Textfeld getippt (zweimal): Rechner bleibt offen, Rechnung „5 + 3“ und Chip „= 8“ stehen noch (03). Geprüft im mehrzeiligen Feld von Google Messages und in einem einzeiligen Chrome-`<input>` (Chrome startet die Eingabe beim Antippen neu). Bestanden.
- **c) Ergebnis einfügen:** Chip „= 8“ antippen → Feld „8“. „=“ rechnet in der Leiste aus (Rechnung wird „8“, der Chip entfällt dann), danach „Insert result“ → Feld „8“. Beide Wege bestanden.
- **d) Zahlen-Modus:** Symbol oben links schaltet auf „Numbers“ (deutsch „Zahlen“), „12+30“ geht direkt ins Feld, Leiste bietet „= 42“, antippen → Feld „12+30=42“ (04). Erneutes Antippen schaltet zurück auf „Calculator“. Bestanden.
- **e) Enter halten in einem Senden-Feld:** Test-App mit mehrzeiligem Feld und `IME_ACTION_SEND` (zählt jedes Senden). Kontrolle: kurzer Tipp sendet einmal. Danach 10× halten mit 500–800 ms (`input swipe` auf die Taste): 10 Absätze, 0× Senden (05). Zusatz: 350 ms gilt als Tipp (sendet), ab 400 ms Absatz, nie beides. Hinweis: Google Messages setzt `IME_FLAG_NO_ENTER_ACTION`, dort ist Enter ohnehin ein Absatz; deshalb die Test-App. Bestanden.
- **f) Schalter und Werkzeug:** Keys and appearance › Typing and swiping › „Calculator on the emoji key“ aus (`calcHold=false`): kein Symbol mehr (06), Halten öffnet keinen Rechner, sondern wie ein Tipp das Emoji-Feld. Wieder an. Tools: „Calculator“ steht ab Werk unter „Hidden“ (07); eingeschaltet erscheint es in der Leiste (08) und öffnet den Rechner. Bestanden.

## Nicht geprüft

- Telefon (Stufe G), deutsche App-Sprache auf dieser Prüfung (Texte nur aus den Ressourcen gelesen), Querformat.
- Danach: App-Daten aus der Sicherung vor der Prüfung wiederhergestellt, Test-App entfernt, Emulator heruntergefahren.
