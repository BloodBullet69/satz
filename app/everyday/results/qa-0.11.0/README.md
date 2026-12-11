# Prüfung des Versions-Builds 0.11.0

Nachweisstufe **E** (Emulator), soweit nicht anders vermerkt. Geprüft wurde genau die APK, die veröffentlicht werden soll.

## Build

| | |
|---|---|
| Commit | `e3ba5cc` (PR #386, enthält main `48fe117`) |
| APK | `Satz-Keyboard-0.11.0.apk`, 116 187 494 Byte |
| SHA-256 | `d34da6057967bbf5fcc631b50f4e0bc0860180d4d17179229330d91bb7c4b403` |
| Zertifikat | SHA-256 `052c9c04ee91742aebe025a5df9ea05e6a06d7517099ccf3bda8391ae545d78f` (CN=Satz Local Development, wie alle Releases) |
| versionCode / versionName | 72 / 0.11.0 |
| Berechtigungen | `RECORD_AUDIO`, `VIBRATE` (unverändert gegenüber 0.10.3) |
| `scripts/release/verify.py` | bestanden (sha256, size, version_code 72, certificate, 49 assets) |

## Umgebung

Android-16-Emulator (API 36, x86_64, Google APIs), Systemsprache Englisch, Satz als aktive Tastatur. Text mit echten Tastentipps (Tastenpositionen aus `uiautomator dump --windows`), nur synthetischer Text.

## Update-Pfad 0.10.3 → 0.11.0

1. Offizielle APK 0.10.3 installiert (SHA-256 auf dem Gerät `1469a81d…306c`), etwas Text getippt; „Learned words“ zeigte 22 Einträge.
2. `adb install -r` der 0.11.0-APK bei aktiver Satz-Tastatur. Hash auf dem Gerät = Datei.
3. Ergebnis: `personal.v1`, `memory.v1` und Prefs bytegleich (md5 vor/nach), „Learned words“ weiter 22 Einträge, Satz blieb Standardtastatur. Beim ersten Öffnen erschien **„New in Satz 0.11.0“** (Rechner, Textkürzel, Halten, Undo-Fix), danach `whatsNewSeen=72` (`01-neu-in-satz.png`).
4. Bestandsschutz der Werkzeugleiste: ohne gespeicherte Textkürzel schrieb Satz die bisherige Leiste ohne „Text shortcuts“ (`Clipboard,Emoji,Layout,Undo`), wie in `Vault.keepTools` vorgesehen.

## VERIFY (`app/qa/VERIFY.ps1`)

| Check | Ergebnis |
|---|---|
| typing | 34/34 bestanden (`verify-typing.json`) |
| settings | 37/37 bestanden (`verify-settings.json`) |

Für den Lauf war `umlautKeys` aus den Prefs dieses Emulators entfernt (bekannte Eigenheit des Geräts); danach wurden die Originaldaten wiederhergestellt.

## Handprüfungen

| Punkt | Ergebnis |
|---|---|
| Emoji-Taste halten → Rechner | öffnet; `12 × 3 + 4` zeigt `= 40`; „Insert result“ setzt `40` ein (`02-rechner.png`) |
| Symbol oben links → Zahlen-Modus | „Numbers go straight into the field“, `7,5` landet direkt im Feld; zurück zum Rechner per Symbol (`03-zahlen-modus.png`) |
| Fach Textkürzel → „New text shortcut“ → Sichern | Formular mit Shortcut/Text/Save; nach Sichern steht der Eintrag im Fach. Das Fach musste zuvor in Settings › Tools eingeschaltet werden (Bestandsschutz, s. o.) |
| Kürzel tippen | `zf` bietet den gespeicherten Text in der Leiste an, Antippen setzt ihn ein (`04-kuerzel-vorschlag.png`) |
| Enter halten im mehrzeiligen Feld mit Senden-Aktion | Halten gibt Zeilenumbruch, nichts gesendet; kurzes Tippen sendet (Zähler 0 → 1) (`05-enter-halten.png`) |
| Punkt halten | Auswahl `! : ; ? … -`, Loslassen auf `?` setzt `?` (`06-punkt-halten.png`) |
| Datenschutz › Lernpause | Knopf „Pause for 1 hour“ startet die Pause („Until …“, „End pause“); Leiste zeigt „Learning paused until …“ und ein **goldenes Schloss** (`07-lernpause-schloss.png`). „End pause“ beendet sie |
| Rückgängig/Wiederholen nach „Bring back deleted text“, normales `EditText` | Text zurück → Undo entfernt das letzte Wort → Redo stellt es her, keine Markierung, nichts doppelt |
| dasselbe im Testfeld mit verzögertem Batch (aus `results/undo-bringback`, Modus `stale`) | gleiches Verhalten wie im `EditText` (`08-undo-batch-editor.png`: zurückgeholt, Undo, Redo) |

## Nicht geprüft (U)

- Leeren des goldenen Schlosses über die Stunde (nur der volle Anfangszustand gesehen).
- Jetpack-Compose-Feld und echte Apps auf dem Telefon für den Undo-Fix (siehe `results/undo-bringback`).
- Stift-Schild (#367): auf dem Emulator nicht injizierbar.
- Kein Gerät außer dem Emulator für diese Prüfung.

## Befunde

Keine. Hinweis ohne Fehler: Wer vor dem Update keine Textkürzel hatte, sieht das Werkzeug „Text shortcuts“ nicht mehr in der Leiste und muss es für „New text shortcut“ unter Settings › Tools einschalten. Das ist die gewollte Folge des Bestandsschutzes, die Telefon-Testanleitung sollte es aber erwähnen.
