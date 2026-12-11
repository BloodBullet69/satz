# Rückgängig/Wiederholen · Emulatorprüfung (PR 351)

- Commit: `3314d9e`, lokal signiert, Zertifikat SHA-256 `052c9c04…d78f` (stimmt mit den Releases überein)
- Emulator: Android 15 (API 35), Systemsprache Deutsch, Satz als Update über die vorherige Testversion installiert (`install -r`), Daten vorher gesichert und danach wiederhergestellt
- Datum: 11.12.2026 · Nachweisstufe aller Punkte: **E**

| # | Schritt | Ergebnis |
|---|---|---|
| 1 | Branch frisch geholt, `3314d9e` | bestanden |
| 2 | Build mit `app/BUILD.ps1`, Zertifikat geprüft | bestanden |
| 3 | Installation als Update | bestanden |
| 4 | VERIFY `typing` | bestanden, 34/34 |
| 4 | VERIFY `settings` | bestanden, 36/36 |
| 5a | Mehrzeiliges Textfeld (inputType 0x20001): vier Wörter getippt, Rückgängig nimmt Wort für Wort zurück bis leer, weiteres Antippen ändert nichts; Wiederholen stellt Wort für Wort wieder her und verschwindet am Ende | bestanden |
| 5b | Mehrzeilig: alles markiert und gelöscht, die Leiste zeigt „Gelöschten Text zurückholen“ (bei geschlossenen Werkzeugen), Antippen bringt den Text vollständig zurück | bestanden |
| 5c | Einzeiliges Feld (inputType 0x1): Rückgängig ×3, Wiederholen ×2, alles löschen und zurückholen; das Angebot überstand dazwischen das Öffnen und Schließen der Zwischenablage | bestanden |
| 5d | Web-Feld (Chrome, textarea): Rückgängig ×3, Wiederholen ×2, alles markieren (Strg+A) und löschen, zurückholen | bestanden |
| 5e | Passwortfeld (nativ und Chrome `type=password`): nach dem Tippen zeigt die Leiste auch mit geöffneten Werkzeugen weder Rückgängig noch Wiederholen | bestanden |
| 5f | Frische Leiste (ohne gespeicherte Werkzeugwahl): Zwischenablage, Emoji, Textkürzel, Layout, Rückgängig, kein Cursor | bestanden |
| 5g | Cursor auf der Toolbar-Seite einschalten: wandert von „Ausgeblendet“ nach „In der Leiste“ (6), erscheint danach in der Tastaturleiste | bestanden |

## Beobachtung (kein Datenschaden)

- Nach einem Neustart der Test-App stand im wieder leeren Feld noch „Wiederholen“ aus der vorigen Sitzung des Felds. Antippen änderte nichts und entfernte den Verlauf (Schutzregel „Feld muss zeigen, was der Schritt hinterließ“ greift). Nur ein überzähliges Symbol, kein Textverlust.
- Die Cursor-Vorgabe gilt nur ohne gespeicherte Werkzeugwahl. Wer die Leiste schon einmal umsortiert hat, behält seine Auswahl samt Cursor.

## Bilder

- `leiste-standard-und-cursor.png` – Leiste ab Werk und nach dem Einschalten von Cursor
- `mehrzeilig-undo-redo.png`, `mehrzeilig-loeschen-zurueck.png`
- `einzeilig.png`, `web-undo-redo.png`, `web-delete-restore.png`
- `passwort.png`, `toolbar-einstellungen-cursor-an.png`

Alle Texte synthetisch.
