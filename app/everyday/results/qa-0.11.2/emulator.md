# Emulatorprüfung 0.11.2 (gesammelt, Stufe E)

Prüfstand: lokaler Prüfbranch `qa/0112` = `origin/main` `3e6bf4ab` + `--no-ff` gemergt #504 (`bf4cc826`), #502 (`4de15e69`), #503 (`1f2d2b1d`). Merge-Commit des Prüfstands: **`ca79a399`** (nicht gepusht). Einziger Konflikt war wie erwartet `app/everyday/STATUS.md`; alle drei Abschnitte behalten.

- Build: `app/BUILD.ps1`, normale Variante. Version im Build noch `0.11.1` / versionCode 73 (Versions-PR folgt). APK-SHA-256 `5657efe3…254b`.
- Zertifikat: SHA-256 `052c9c04…d78f` (gültiger Release-Schlüssel), geprüft mit `apksigner verify --print-certs`.
- Emulator: Android 16 (API 36, google_apis x86_64), Telefon 1080×2400, englische Systemsprache. Satz 0.11.1 war mit Daten installiert; Update per `install -r`, Daten blieben. App-Daten vorher gesichert und danach zurückgespielt (Prüfsummen gleich).

## VERIFY

`app/qa/VERIFY.ps1 -Checks typing,settings` gegen den frischen Build:

| Prüfung | Ergebnis |
|---|---|
| #355 classes.dex der installierten App = letzter Build | lief durch (kein Abbruch) |
| typing | 34/34 bestanden ([result-typing.json](result-typing.json)) |
| settings | 38/38 bestanden, inkl. „advanced: period hold“ und „enable dedicated umlaut row“ ([result-settings.json](result-settings.json)) |

Hinweis zu #347: Das Gerät hat in den Satz-Einstellungen `umlautKeys=true`. Früher brach `settings` deshalb bei „enable dedicated umlaut row“ ab; jetzt läuft es ohne Anpassung der Daten durch.

## Handprüfung

Test-Apps: Satz-Prüf-App (mehrzeiliges Feld) und eine einfache Test-App mit Adress- (`textUri`, Aktion Los), Such- (keine Vorschläge, Aktion Suchen) und Notizfeld. Nur synthetischer Text.

| Punkt | Schritte | Beobachtung | Ergebnis |
|---|---|---|---|
| a) #352 | Leeres Feld: „5 km“ (5 aus der Zahlenreihe), „1. text“, „hallo“ | „5 km“ bleibt klein; „1. Text“; „Hallo“ | bestanden (E) |
| b) #354 | Geteilter Bildschirm (Einstellungen › Privacy oben, Testfeld unten), Privat an/aus | Geteilter Bildschirm geht, aber jede Berührung des Einstellungsfensters blendet auf dem Emulator die Tastatur aus. Der eigentliche Fall „Tastatur bleibt offen, während umgeschaltet wird“ ist auf E **nicht prüfbar**. Prüfbar war: nach dem Umschalten zeigt die Tastatur beim Zurück ins Feld sofort Privat (Schloss, „Private input“) bzw. wieder Vorschläge; mit Privat aus den Einstellungen schaltet ein Tipp aufs Schloss in der Leiste auf **aus** (Pref `private=false`), nicht auf an. | teilweise (E), Kernfall G offen |
| c) #357 | Text tippen, zweimal Rückgängig (Wiederholen erscheint), Test-App `force-stop`, neu starten, ins leere Feld | Kein „Wiederholen“; in den Werkzeugen ist Rückgängig ausgegraut (`enabled=false`) | bestanden (E) |
| d) #391 | Emoji halten → Rechner, Modus „Zahlen“; im Feld 59× a, Leerzeichen, „2^3+4“ (65 Zeichen vor dem Cursor) | Chip zeigt „= 12“ | bestanden (E) |
| e) #502 | Punkt halten ab Werk; Tasten › Erweiterte Anpassung | Ab Werk kein Auswahlfeld beim Halten, kein „?!“ im Eck, es kommt nur der Punkt. Zeile „Holding the period“ mit „Nothing, just the period“ (Standard), „Sentence signs · ? ! : ; … -“, „A sign of your choice“. Nach Wahl der Satzzeichen: „?!“ im Eck, Halten zeigt `! : ; ? … -` | bestanden (E) |
| f) #503 | Bei offener Tastatur Text im Adressfeld bzw. Suchfeld markieren und kopieren, dann im Notizfeld Zwischenablage öffnen | Beide Einträge („satz.example/adresse-qa0112“, „suche-qa0112“) stehen im Zwischenablage-Verlauf; Leiste bot sie auch an | bestanden (E) |

Passwort- und Inkognito-Ausschluss der Zwischenablage deckt VERIFY typing ab („sensitive clipboard exclusion and removal“, „no password offer incognito …“), bestanden.

## Offen

- b) #354 Kernfall (Tastatur bleibt offen beim Umschalten) nur auf einem Gerät prüfbar (G).
- Alle Punkte G offen.
