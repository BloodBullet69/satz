# Offene Geräteprüfungen nach 0.8.12 auf dem Emulator (E)

Stand **main 6ee31c7**, lokal gebaut (Zertifikat `052c9c04…d78f`). Emulator Android 14 (API 34), 1080x2400 @420 dpi, Systemsprache Englisch. Geprüft am 08.12.2026. Rohdaten: [ergebnisse.json](ergebnisse.json). Den Kopier-Vorschlag habe ich bewusst nicht geprüft (ändert sich mit #264).

| # | Punkt | Ergebnis | Beleg |
|---|---|---|---|
| 1 | Update 0.8.12 → main | grün | Release-APK 0.8.12 (SHA-256 `3315b9c6…610e`) frisch installiert, Design Midnight, Tastenhöhe 52 dp, Vorschau an, „Zorblat“ 3× getippt; dann main mit `adb install -r`. Einstellungsdatei vorher und nachher gleich, Satz bleibt Tastatur, kein FATAL. „zorblat“ steht danach unter Learned words („1 of 3 days“). Beim ersten Halten von „s“ nach dem Update steht die Vorschau sofort über der Taste. |
| 2 | „i“ → „I“ (#272) | grün | Beide Sprachen: „Yes and i “ → „Yes and I “, „I think so i “ → „I think so I “, „Das war so i “ bleibt, „i) “ bleibt, Rücktaste direkt danach gibt „Yes and i“. Nur Englisch: „ok i “ → „Ok I “, Rücktaste → „Ok i“. |
| 3 | Nur Englisch | grün | Umschalten unter Keys and appearance > Typing languages. Danach QWERTY (y oben, z unten), Leertaste „EN“, „I think teh “ → „I think the “. Zurück auf English and German: QWERTZ, Leertaste „DE · EN“. Ob die App bei deutscher Systemsprache Englisch wird, lässt sich hier nicht sehen: Der Emulator läuft auf Englisch. |
| 4 | Satzzeichen-Tausch | grün | „Das ist gut .“ → „Das ist gut. “, Rücktaste direkt danach → „Das ist gut .“ |
| 5 | Regler Design > Character | grün | Ganz links (Classic) und ganz rechts (Playful) steht der Kasten vollständig im Bild: [links](charakter-links.png), [rechts](charakter-rechts.png). |
| 6 | Zwischenablage-Liste | grün | Drei Einträge kopiert. Stern bei „Alpha test“: wird ★ und rückt nach oben. „×“ bei „Beta“: Eintrag weg. Nach erneutem Öffnen ist der Zustand derselbe. |

## Nebenbefunde

- **Abgelehntes „I“ ruht auch beim Wechsel der Sprache.** Mein erster Lauf unter „Nur Englisch“ änderte „ok i “ nicht. Grund: Kurz davor hatte ich im Fall „Rücktaste direkt danach“ die Korrektur abgelehnt. Die Ablehnung gilt für das Wort „i“ und ruht dann 7 Tage (nach der zweiten Ablehnung dauerhaft, AGENTS.md). Nach einer frischen Installation griff die Regel. Das ist dokumentiertes Verhalten. Bei einem einzelnen Buchstaben reicht aber ein versehentliches Löschen, um die Regel eine Woche lang abzuschalten.
- **Zwischenablage-Verlauf ist nach frischer Installation aus.** Die Liste bietet „Enable clipboard history“ an. Gewünscht ist er für 0.9.0 standardmäßig an.
- Nach dem Update auf main zeigt das erste Öffnen der Einstellungen die Einrichtung ab Schritt 3 („Choose languages“). Hier lag das daran, dass 0.8.12 frisch installiert und nie in den Einstellungen geöffnet war; bei Bestandsnutzern mit abgeschlossener Einrichtung habe ich das nicht geprüft.

## Nicht geprüft

Kopier-Vorschlag (#264), Android 11 und 17, Telefon (G), App-Sprache bei deutscher Systemsprache.
