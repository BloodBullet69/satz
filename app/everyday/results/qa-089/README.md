# QA vor 0.8.9 (05.12.2026)

Geprüft: main `1436b2e` (Merge #209), gebaut mit `app/BUILD.ps1`; Zertifikat SHA-256 `052c9c04…d78f` wie bei allen Releases, Berechtigungen nur `RECORD_AUDIO` und `VIBRATE` wie in 0.8.8. Die APK trug noch Version 0.8.8 (Code 58). Vergleichsstand: `satz-0.8.8`.

## Ergebnis

Kein Release-Blocker gefunden.

## Nachweise

| Stufe | Was | Ergebnis |
|---|---|---|
| E | Regression Android 11, 15, 16 (Tablet), 17; alle Läufe in `runs.tsv`, auch die fehlgeschlagenen | keine neue Regression |
| E | Upgrade 0.8.8 → main (Android 14) mit gelernten Wörtern, Kurzbefehl, Clips, Einstellungen | Prefs gleich, keine neue Einrichtung, gelernte Wörter und Vorschläge gleich, angepinnte Clips werden Sterne und bleiben über 24 h |
| E | #209 „Nur Englisch“: Neuinstallation (englische und deutsche Systemsprache), Wechsel hin und zurück, Tablet | wie beschrieben; Ausnahme Vorschau (#213) |
| E | #207 Kopier-Vorschlag und Zwischenablage, #208 Wort und Leerzeichen, #210 Regler an den Enden | wie beschrieben |
| G | Telefon, Android 17: Upgrade 0.8.8 → main mit `adb install -r` | Zähler des Gelernten und geprüfte Einstellungen gleich, keine neue Einrichtung, Satz bleibt Tastatur, kein Satz-Absturz im Log; im nicht lernenden Testfeld der Diktatseite wird ein Vertipper korrigiert |
| K | #212 (`ui.add` mit der Zahl 16) | in 0.8.8 schon achtmal, jetzt neunmal; kein Blocker |

## Fehlgeschlagene Läufe und Einordnung

- `outside`, `personal-multi-repair`, `phrase-prefix` (Android 15, deutsch): scheitern auf 0.8.8 genauso (#214).
- `decision-diagnostics`, `relative-editor`: scheitern mit Lerndaten im Gerät, bestehen auf main mit sauberen Daten.
- Android 11 `settings`, `rotation`, `outside`: `clearCache()` fehlt vor API 33 (#203); mit lokalem, nicht eingecheckten API-Schutz in der Prüfung bestanden.
- Android 17 `speed`, `missing-spaces`: Systemabsturz des Emulator-Images (#205); Wiederholung bestanden.

## Befunde

- #213: Tastaturvorschau zeigt in „Nur Englisch“ weiter Deutsch.
- #214: drei Prüfungen schon auf 0.8.8 rot.
- #215: „Meine Angaben“ zeigt beim ersten Öffnen nach dem Start „—“ (unverändert seit 0.8.8).
- Beobachtung ohne Issue: Wer vorher Deutsch geschrieben hat, bekommt in „Nur Englisch“ weiter selbst gelernte deutsche Satzanfänge vorgeschlagen; eine Neuinstallation nicht.

## Nicht geprüft

Drehung auf Android 17 (#205), Diktat, die in `STATUS.md` offenen Handytests in fremden Apps, auf dem Telefon „Nur Englisch“ und das Tauschen von Satzzeichen (nur Emulator). #206 und #211 waren nicht gemergt.
