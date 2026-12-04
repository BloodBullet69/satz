# Design von Start und als Einrichtungsschritt · Emulatorprüfung (E)

Drei Durchgänge. `setup-3.png` und `diktat-ohne-modell.png` sind aus der Schlussprüfung (`527c811`), die übrigen Bilder von Schritt 3 und 4 aus dem zweiten Durchgang (`a4c151e`), die Bilder der Startseite und der Tastatur aus dem ersten (`0927020`; die Startseite hat sich dazwischen nicht geändert).

- **Build:** lokaler Gerätetest-Build mit `app/BUILD.ps1`, Zertifikat in allen Durchgängen geprüft (gleicher Schlüssel wie die Releases), als Update installiert (App-Daten behalten).
- **Gerät:** Emulator API 35, 1080×2400, Satz aktive Tastatur, Systemsprache für die Bilder Deutsch (VERIFY lief mit Englisch).
- **VERIFY `-Checks settings`:** auf `0927020`, `a4c151e` und `527c811` jeweils bestanden, 26 Prüfungen, darunter `design page from home` und `setup design step skipped` (`result-settings.json` von der Schlussprüfung).

## Bilder

| Bild | Commit | Was | Beobachtung |
|---|---|---|---|
| `start.png` | 0927020 | Startseite | Zeile „Design“ mit Palette-Icon als erste Zeile unter „Schreiben“, Untertitel nennt das aktuelle Design („Satz Schwarz“, nach einer Wahl deren Namen). |
| `start-design.png` | 0927020 | Tipp auf „Design“ | Design-Browser öffnet sich. Zurück führt wieder auf die Startseite. |
| `setup-3-tastatur.png` | 0927020 | Design-Seite, Feld „Zum Ausprobieren“, nach Wahl von Mitternacht in der Einrichtung | Die Tastatur trägt Mitternacht: die Wahl im Einrichtungsschritt gilt sofort. |
| `setup-3.png` | 527c811 (Befund unten vom Stand a4c151e, siehe Schlussprüfung) | Schritt 3, Ausgangszustand | Großes Bild und Kachelreihe nutzen jetzt die volle Kartenbreite. Die dritte Kachel (Standard Dunkel) ist deutlich angeschnitten und blendet zum Rand aus. „Überspringen“ steht als zweiter Knopf unter „Weiter mit Satz Schwarz“ in der Karte. **Auffällig:** „Überspringen“ hat einen schwarzen Hintergrund (Pixel 0,0,0 auf der Karte 21,21,21), es wirkt als schwarzer Balken, nicht durchsichtig. |
| `setup-3-gewaehlt.png` | a4c151e | bis ans Ende der Reihe gewischt, „Pixel“ (letzte Kachel) angetippt | Großes Bild und Knopf („Weiter mit Pixel“) wechseln sofort, die Reihe bleibt stehen. Die Reihe beginnt links bündig mit dem großen Bild am Kartenrand, die angeschnittene linke Kachel blendet aus. Die gewählte Kachel ist mit Rahmen und Haken vollständig sichtbar. |
| `setup-3-200.png`, `setup-3-200-unten.png` | a4c151e | Schritt 3 bei Systemschrift 200 % | Die Designs erscheinen als Chips mit einzeiligem Namen („Mitternacht“ gewählt), kein Wortbruch. Knöpfe erreichbar. Angeschnittene Nachbarchips blenden aus. Die Vorschau der Tastatur zeigt „unterweg“ statt „unterwegs“ und „?123“ stößt an den Tastenrand; das ist die eingefrorene Tastaturvorschau, nicht Teil dieses PR. |
| `setup-4.png` | a4c151e | nach „Überspringen“ | „Schritt 4 von 4“ Spracheingabe, „Design wählen“ als erledigt markiert. Das vorher angetippte Design bleibt gewählt (so beschrieben im Code: Überspringen behält die Wahl). |

## Schlussprüfung auf 527c811 (Kit.textButton durchsichtig)

- Build mit `app/BUILD.ps1`, Zertifikat geprüft, als Update installiert. **VERIFY `-Checks settings`:** bestanden, 26 Prüfungen.
- `setup-3.png` (ersetzt, jetzt 527c811): „Überspringen“ ohne schwarzen Balken, der Hintergrund des Knopfes ist die Kartenfarbe (Pixel 21,21,21 wie die Karte; vorher 0,0,0).
- `diktat-ohne-modell.png` (neu): Seite Diktat ohne Sprachmodell. Der Textknopf „Datei auswählen“ im Karten-Schritt 2 hat ebenfalls keinen Balken (21,21,21 wie die Karte).
- Diesmal nur ruhige Gesten, kein Emulator-Absturz.

## Emulator-Abstürze im zweiten Durchgang

Der Emulator-Prozess (qemu, Host-Seite, Windows-Fehler c0000005) ist zweimal beendet worden, während die Kachelreihe schnell hin und her gewischt und zwischendurch der Bildschirminhalt per uiautomator ausgelesen wurde. Die App selbst meldete keinen Absturz (Logcat des dritten Laufs ohne FATAL/ANR). Ein dritter Lauf mit zwölf ruhigeren Wischgesten bis ans Ende der Reihe (bis „Pixel“) lief ohne Absturz. Die Ursache ist nicht geklärt; ob die ausblendenden Ränder der Reihe die Grafikemulation (SwiftShader) belasten, ist ungeprüft. Auf einem Telefon ist das noch nicht beobachtet (U).

## Zustand danach

Wie vor der Prüfung: kein eigenes Design gesetzt („Satz Schwarz“), `setupDesign` nicht gesetzt, Schriftgröße 1,0, Systemsprache Englisch, Satz aktive Tastatur. Zum Zurücksetzen wurden nur die Schlüssel `setupDesign` und `theme` in den App-Prefs entfernt (Emulator mit Root, App vorher beendet). Nach dem Beenden der App wählt Android die Systemtastatur; Satz wurde danach wieder gesetzt.
