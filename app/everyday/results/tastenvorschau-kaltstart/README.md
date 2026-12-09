# Tastenvorschau nach Neuinstallation: Emulatorprüfung (E)

Prüfung des Fixes 12603a1 („Tastenvorschau zuverlässig“) gegen die Baseline **main c2ae222**, am 08.12.2026 auf dem Emulator. Beide Builds lokal gebaut, Zertifikat SHA-256 `052c9c04…d78f` (gültiger Schlüssel). Rohdaten: [ergebnisse.json](ergebnisse.json).

Geräte: **A14** = Android 14 (API 34), 1080x2400 @420 dpi, Gestennavigation, nur Englisch. **A11** = Android 11 (API 30), 720x1440 @320 dpi. **A17 nicht geprüft**: Dort bricht beim Feldwechsel der Prüfung bekanntermaßen system_server ab (#205, zuletzt bei der #250-Prüfung jedes Mal), deshalb wie vereinbart A14 und A11.

## 1. VERIFY key-preview nach Neuinstallation

Ablauf je Lauf: `adb uninstall ink.satz.keyboard`, frische Installation, Satz aktiviert und gewählt, Rechtschreibprüfung des Systems aus, dann sofort `VERIFY.ps1 -Checks key-preview` (setzt selbst „Satz Schwarz“ und `keyPreview` an).

| Build | A14 | A11 |
|---|---|---|
| Fix 12603a1 (VERIFY des Fix) | **rot**: shown ✓, search ✓, password ✗ | **rot**: gleiches Bild |
| Fix + 1 Zeile (siehe unten, nicht gepusht) | **grün**, alle Stufen | **grün**, alle Stufen |
| Baseline c2ae222 (VERIFY von main) | grün (alte Stufen) | grün (alte Stufen) |
| Baseline c2ae222 (VERIFY des Fix) | shown ✗ nur wegen `window_before_first_press=0` und `popups_after_pause=0`; search ✗ (keine Vorschau im Suchfeld); password ✓ | nicht gelaufen |

Fix: `shown` und `search` mit `window_before_first_press=1`, `first/second/third=true`, `letter_follows_key=true`. Die Stufe **password** scheitert, obwohl dort kein Buchstabe erscheint (`first/second/third=false`): das leere Vorschaufenster steht schon (`window_before_first_press=1`, `popups_after_pause=1`), die Prüfung erwartet 0. Einzeln wiederholt (3×, auch direkt nach dem Einschalten ohne vorheriges Suchfeld) jedes Mal gleich. Ursache (Code gelesen, T): `AlternateKeys.warm()` kehrt bei `!previewOn()` nur zurück und schließt ein Fenster aus dem vorigen Feld nicht; das Prüffeld wechselt den Feldtyp bei offener Tastatur. Mit
```java
if(!previewOn()){dismissPreview();return;}
```
statt `if(!previewOn())return;` sind alle Stufen auf A14 und A11 grün (Build „patch“). Das leere Fenster zeigt im Passwortfeld nichts an (kein Buchstabe gesehen), ein Datenleck ist es nicht; es widerspricht aber der Prüfung und dem Ziel „im Passwortfeld keine Vorschau“. Danach `off`/`hidden` auf dem Fix einzeln: grün.

## 2. Kurzer Tipp (≈30 ms) nach dem Öffnen und nach Pause (A14)

Tipp auf `s` als Touch-Ereignis direkt in `/dev/input/event2` (30 ms Druck), Bildschirm je Wiederholung mit `screenrecord` aufgezeichnet, jedes Bild mit demselben Erkenner wie in [../tastenvorschau-250/ana.py](../tastenvorschau-250/ana.py) ausgewertet („sichtbar“ = mindestens ein Bild mit Vorschaufeld über `s`). Skripte: [tap.py](tap.py), [cold-tap.py](cold-tap.py), [tapana.py](tapana.py).

| Reihe | Fix 12603a1 | Baseline c2ae222 |
|---|---|---|
| Feld neu öffnen (App neu, Feld antippen, 0,5 s, Tipp), 10× | 9/9 sichtbar (1 Tipp kam vor der Tastatur, nicht gewertet) | 8/10 |
| Tastatur offen, `h`, 3 s Pause, Tipp, 10× | 10/10 | 9/10 |
| **Neuinstallation**, Feld öffnen, Tipp 0,3 s nachdem das Tastaturfenster sichtbar ist, 10× | **1/10** | **10/10** |
| Neuinstallation, Tipp 1,0 s danach, 5× (nur Fix) | 5/5 | – |
| Neuinstallation, Tipp sofort, 10× (nur Fix) | 3 von 4 getippten (6 Tipps kamen vor den Tasten an) | – |
| Nur Tastaturprozess neu gestartet (keine Neuinstallation), 0,3 s, 5× | 1/5 | 1/5 |

Bewertung: Für die Pause und das erneute Öffnen eines Feldes zeigt der Emulator kaum eine Lücke, auch die Baseline schafft dort 8–9 von 10; der Unterschied zum Telefon lässt sich hier nicht sauber nachstellen. **Beim ersten Tipp nach einer Neuinstallation ist der Fix auf dem Emulator schlechter als die Baseline (1/10 gegen 10/10, gepaart, gleiche Abläufe)**; nach 1 s ist die Vorschau da (5/5), mit langem Halten ebenfalls (Bildschirmfoto bei 1,2 s gehalten: Fenster über der Tastatur, Buchstabe richtig). Vermutung (T): Das beim ersten Öffnen über `warmLater` angelegte Fenster ist in den ersten Hundert Millisekunden zwar vorhanden, zeigt den Buchstaben aber noch nicht, während die Baseline ihr Fenster beim Druck neu anlegt und das auf dem Emulator schnell genug geht. Nach einem bloßen Neustart des Tastaturprozesses sind beide gleich schwach (1/5), die Reihe ist also zustandsabhängig und klein; sie gehört vor dem Merge noch einmal geklärt (Telefon oder Ursache im Code).

## 3. Flacker-Regression (#250), A14

Gleicher Ablauf wie [../tastenvorschau-250](../tastenvorschau-250/README.md): 300 Tipps auf h, s, o, v, q, p und Leertaste, fester Zufallssamen, 30 ms Druck. Der Emulator lief nach einem Neustart (System-ANR durch die Ereignisflut im ersten Versuch, verworfen) langsamer, ≈360 ms je Tipp statt ≈100 ms; die Zahlen sind deshalb nicht direkt mit #250 vergleichbar, aber gepaart mit der Baseline.

| Lauf | Bilder mit Vorschau | falscher Buchstabe | zwei Felder | Feld abseits | Vorschau über anderer als der gedrückten Taste¹ |
|---|---|---|---|---|---|
| Fix r1 (30/40 ms) | 354 | **0** | 0 | 0 | 39 |
| Fix r2 (30/30 ms) | 350 | **0** | 0 | 0 | 37 |
| Fix r3 (20/20 ms) | 375 | **0** | 0 | 0 | 39 |
| Baseline r1 (30/40 ms) | 344 | **0** | 0 | 0 | 34 |

Alle 300 Zeichen kamen in jedem Lauf im Feld an. ¹ Vorschau und Tastenhervorhebung liegen in verschiedenen Fenstern; beim langsamen Emulator hinkt die Vorschau der Hervorhebung um ein Bild hinterher. Bei Fix und Baseline gleich häufig, Buchstabe und Ort passen jeweils zueinander.

## Nicht geprüft

Android 17 (#205), Kurzer-Tipp-Reihen auf A11, Telefon (G). Die Baseline-Reihen „Pause“ und „Feld öffnen“ zeigen, dass der Emulator die Lücke vom Telefon kaum nachbildet; die Telefonprüfung bleibt nötig.

## Nachprüfung 1634f5c (08.12.2026)

Gebaut mit gültigem Schlüssel (`052c9c04…d78f`), gleiche Abläufe und Skripte wie oben.

**Android 14:**
- VERIFY key-preview nach Neuinstallation: **alle Stufen grün** (shown, search, password, off, hidden; im Passwortfeld `window_before_first_press=0`).
- Kurzer Tipp nach Neuinstallation, 0,3 s nach Sichtbarwerden: **10/10** (12603a1: 1/10, main: 10/10). Nach 1,0 s: 5/5.
- Feld neu öffnen, 0,5 s: 8/8 sichtbar (2 Tipps kamen vor der Tastatur an, nicht gewertet). 3 s Pause: 10/10.
- Flacker-Reihe, 300 Tipps (≈137 ms je Tipp): 554 Bilder mit Vorschau, **0 falsche Buchstaben**, 0 doppelte Felder, 0 Felder abseits, alle 300 Zeichen angekommen.

**Android 11: rot, Absturz.** Die Tastatur öffnet sich nicht: Der Tastaturprozess stürzt in `Board.<init>` ab mit `NoClassDefFoundError: android.view.ViewTreeObserver$OnWindowVisibilityChangeListener` (verwendet in `AlternateKeys`, Zeilen 182/186/192). Die Klasse gibt es auf API 30 nicht, Satz hat minSdk 28; betroffen sind also mindestens Android 9 bis 11. VERIFY bricht deshalb in der ersten Stufe mit „Missing h among []“ ab, 4 von 4 Läufen. Gegenprobe auf demselben Emulator mit 12603a1 + der einen Zeile: grün. **Release-Blocker.** Die Javac-Prüfung gegen android-all-Stubs (K) fängt das nur, wenn sie gegen minSdk statt gegen targetSdk prüft.

## Nachprüfung 6870b52 (08.12.2026)

Stand 6870b52 (a7c49ce: Warten über `OnPreDrawListener` statt `OnWindowVisibilityChangeListener`), gültiger Schlüssel (`052c9c04…d78f`), gleiche Abläufe wie oben.

**Android 11:**
- Nach Neuinstallation öffnet sich die Tastatur ohne Absturz, kein FATAL im Crash-Puffer.
- VERIFY key-preview: **alle Stufen grün** (shown und search mit Fenster vor dem ersten Tipp, password ohne Fenster, off/hidden).

**Android 14:**
- VERIFY key-preview nach Neuinstallation: **alle Stufen grün**, kein FATAL.
- Erster 30-ms-Tipp 0,3 s nach Sichtbarwerden der Tastatur, jeweils nach Neuinstallation: **10/10 sichtbar** (12603a1: 1/10, 1634f5c: 10/10, main: 10/10).
- Flacker-Reihe mit 300 Tipps (≈125 ms je Tipp): 519 Bilder mit Vorschau, **0 falsche Buchstaben**, 0 doppelte Felder, 0 Felder abseits, alle 300 Zeichen angekommen.

Nicht erneut geprüft: die Reihen „Feld neu öffnen“ und „Pause“ (zuletzt mit 1634f5c: 8/8 und 10/10), Android 17 (#205), Telefon (G).
