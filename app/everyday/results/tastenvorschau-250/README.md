# Tastenvorschau ohne Flackern (PR #250) · Emulatorprüfung 06.12.2026

Gepaart gegen `main` e0150cf. Geprüft: `4a8b9ff` (PR-Stand) und `3c63446` (mit Korrektur aus dieser Prüfung). Alle Builds lokal mit dem Release-Schlüssel signiert (Zertifikat SHA-256 052c9c04…d78f geprüft). Nachweisstufe aller Punkte: **E**. Rohdaten: [ergebnisse.json](ergebnisse.json).

## Befund in 4a8b9ff (behoben in 3c63446)

`preview()` rechnete die Lage des Buchstabens ab der **Oberkante** der Taste, der Abstand `y` stammt aber aus dem früheren Drop-down-Versatz und zählt ab der **Unterkante**. Die Vorschau stand eine Tastenreihe zu hoch (über der Zahlenreihe statt direkt über der Taste), siehe [4a8b9ff-eine-reihe-zu-hoch.png](4a8b9ff-eine-reihe-zu-hoch.png). `VERIFY key-preview` schlug damit auf Android 14 und 17 fehl (`first/second/third=false`).

Zweiter, kleinerer Fehler: Das Fenster reichte bis in die Navigationsleiste (unteres Padding der Tastatur). Bei 3-Tasten-Navigation war es dadurch höher als der Platz, `PopupWindow` schob es um den Rest (17 px auf Android 17) nach oben, alle Buchstaben standen um diesen Rest zu hoch. Die Reichweite endet jetzt über den untersten Tasten ohne das Padding.

## VERIFY

| Gerät | Prüfung | main e0150cf | 4a8b9ff | 3c63446 |
|---|---|---|---|---|
| Android 17, groß | key-preview (an) | bestanden | **fehlgeschlagen** (Vorschau nicht über der Taste) | bestanden |
| Android 17, groß | key-preview (aus) | nicht auswertbar¹ | – | nicht auswertbar¹ |
| Android 14, mittel | key-preview (an + aus) | bestanden | **fehlgeschlagen** | bestanden |
| Android 11, klein | key-preview (an + aus) | bestanden | – | bestanden |
| Android 11, klein | typing | 33/33 bestanden | – | 33/33 bestanden |
| Android 14, mittel | typing | Abbruch bei „German long-press characters“² | – | gleicher Abbruch² |

¹ Der Android-17-Emulator bricht beim Wechsel der Test-App ab (system_server, `mapper.ranchu hasReadColorBufferDma`, bekannt als #205), bei main und Branch gleich. Die Tipp-Suite läuft dort aus demselben Grund nicht.
² Das Android-14-Gerät ist nur auf Englisch eingestellt; ein langer Druck auf „u“ liefert dort kein „ü“. Bei main und Branch gleich, unabhängig von der Vorschau.

## Flackern (Kernpunkt)

Android 14 (1080x2400, Gestennavigation), Design „Satz Schwarz“, Vorschau an. 300 Tipps je Lauf auf weit auseinanderliegende Tasten (h, s, o, v, q, p, jedes 7. Mal Leertaste), direkt als Touch-Ereignisse eingespielt, Bildschirm mit `screenrecord` aufgezeichnet, jedes Einzelbild ausgewertet ([ana.py](ana.py), Tippfolge [gen2.py](gen2.py), fester Zufallssamen). Gezählt: Bilder mit einem Buchstaben, der nicht zur Taste darunter gehört (der gemeldete Fehler), Bilder mit zwei Vorschau-Feldern, Felder abseits der erwarteten Lage.

| Lauf | Tempo | Bilder mit Vorschau | falscher Buchstabe über Taste | zwei Felder | Feld abseits |
|---|---|---|---|---|---|
| main r1 | ≈115 ms/Tipp | 551 | 0 | 0 | 0 |
| 3c63446 r1 | ≈114 ms/Tipp | 610 | 0 | 0 | 0 |
| main r2 | ≈108 ms/Tipp | 475 | **5** | 0 | 0 |
| 3c63446 r2 | ≈100 ms/Tipp | 535 | 0 | 0 | 0 |
| main r3 | ≈101 ms/Tipp | 405 | **5** | 0 | 0 |
| 3c63446 r3 | ≈92 ms/Tipp | 426 | 0 | 0 | 0 |
| main r5 | ≈166 ms/Tipp³ | 384 | **8** | 0 | 0 |
| 3c63446 r5 | ≈141 ms/Tipp³ | 397 | 0 | 0 | 0 |

Ein Lauf main r4 ist ungültig: die System-UI des Emulators hing (ANR der Gestensteuerung durch die Ereignisflut), danach erreichten Tipps das Feld nicht mehr. Er zeigte 3 Fehlbilder, wird aber nicht gewertet; r5 ist seine Wiederholung nach einem Neustart.
³ Langsamer, weil der Emulator nach dem Neustart noch Last hatte.

Ergebnis: Der gemeldete Fehler ist auf dem Emulator nachstellbar. Auf main standen in 3 schnellen Läufen 18 Bilder lang der vorige Buchstabe über der neuen Taste oder der neue über der vorigen ([main-falscher-buchstabe.png](main-falscher-buchstabe.png): „V“ über q, „p“ über v). Mit der Korrektur 0 von 1 358 Bildern mit Vorschau. Zwei gleichzeitige Felder gab es in keinem Lauf. Alle 300 Zeichen kamen in jedem Lauf im Feld an (das Fenster nimmt keine Berührung).

Nicht gezählt als Fehler: Bilder, in denen die Vorschau schon oder noch steht, die Taste aber (noch) nicht hervorgehoben ist, und wenige Bilder, in denen die ganze Vorschau (Buchstabe und Ort passend) einen Frame hinter der Tastenhervorhebung liegt. Beides kommt bei main und Branch vor, weil Taste und Vorschau in verschiedenen Fenstern liegen.

## Zusatzprüfungen (3c63446, Android 14)

- Lage: oberste Buchstabenreihe (q) steht über der Zahlenreihe, vollständig sichtbar; mittlere (s) und untere Reihe (v) direkt über der Taste. Abweichung zur erwarteten Lage in allen Videos ≤ 3 px (Bildschirmauflösung). Ziffern zeigen keine Vorschau, bei main ebenso.
- Pause: direkt nach dem Tippen 1 Vorschaufenster, nach 2,6 s Pause 0 (`dumpsys window windows`).
- Design wechseln (Satz Schwarz → Mitternacht) bei offenem Fenster: danach 0 Fenster, beim nächsten Tippen Vorschau in den Farben des neuen Designs an der richtigen Stelle.
- Tastatur schließen bei offenem Fenster: 0 Fenster; nach dem Öffnen Vorschau richtig.
- Emoji-Feld öffnen direkt nach dem Tippen: kein sichtbarer Buchstabe (das leere Fenster vergeht nach der Pause); zurück zu den Buchstaben: Vorschau richtig.
- Querformat: Vorschau über s richtig, nach Pause 0 Fenster; zurück ins Hochformat: richtig.

## Nicht geprüft

- Galaxy S26 Ultra und andere echte Telefone (G): steht aus, dafür braucht es einen Test auf dem Telefon.
- Android 17: nur die Stufe „Vorschau an“ (Emulator-Abbruch, siehe oben); Zusatzprüfungen nur auf Android 14.
- Andere Designs als Satz Schwarz und Mitternacht, Tablet-Format, Einhandmodus.
