# Schluss-QA 0.9.0 – Stand 7e25351 (main cda0f2c + PR #288)

Alles Stufe **E** (Emulator), außer wo anders vermerkt. Das Telefon wurde nicht angesprochen.
Testbuild: signiert, Zertifikat-Fingerprint SHA-256 052c9c04…d78f geprüft; APK `satz-0.9.0-test-7e25351.apk`, SHA-256 8ddcc9f7…19fda0.
Geräte: Android 15 (deutsches System), Android 14 (englisches System). Android 17 nicht erneut versucht (#205, System-Absturz des Emulators).

## 1. Regression (VERIFY)
| Prüfung | Android 15 | Android 14 |
|---|---|---|
| typing, settings, learn, key-preview, mark-correction, swipe, sentence-capital | grün | grün (soweit gelaufen) |
| practice (beide Sprachen) | grün | grün |
| audit | grün | rot bei frischen Daten (braucht Vorbestand, wie früher) |
| decision-diagnostics | rot bei Schritt 5 (Testschritt-Fehler, Befund 1 des ersten Berichts, kein Produktfehler) | wie Android 15 |
| outside | rot (Android-Einstellungs-Suche fehlt im deutschen Image) | grün |
| personal-multi-repair, phrase-prefix | nicht neu gelaufen; bekannt rot (#214), Meldungen im ersten Lauf unverändert | – |

Ergebnisdateien: `android15/`, `android14/`, `android15-beide-sprachen/`.

## 2. Neue Punkte
- (a) „i“ getippt, dann direkt gewischt → „I“: ok (Android 15, c1.json).
- (b) „i“ in der Tippübung → „I“: ok bei „Nur Englisch“; bei beiden Sprachen wird ein „i“ am Feldanfang eines Satzes mit „I …“ nicht groß geschrieben (Entwurfsfolge, Befund 5).
- (c) Satzanfang nach englischem Satz bei Shift aus: „i“ → „I“, auch nach „…“, „?!“ und Zeilenumbruch: ok (c1.json).
- (d) Wisch-Einstellungstext: „Nur Englisch“ nennt nur Englisch, beide Sprachen Deutsch/Englisch: ok.
- (e) Wischen im Testfeld der Diktierseite funktioniert; im Passwortfeld/privaten Modus weiterhin nicht: ok.
- (f) Lizenzseite: Gruppen auf/zu, Text, zurück (Gruppe bleibt offen), letzte Gruppe scrollt ins Bild: ok. TalkBack-Ansage nur aus dem Code (Stufe T), per uiautomator nicht prüfbar.
- (g) Tippübung mit neuen Sätzen: „Nur Englisch“ auf Android 14, alle 10 Sätze englisch und korrekt abgeschlossen („Sentence 2 of 10 … 10 of 10“, Tagesziel erreicht); beide Sprachen: deutsche und englische Sätze, grün (VERIFY practice).
- (h) Wischen allgemein (Deutsch, Englisch, groß/groß, „as“ ohne „aß“): ok (h1.json).

## 3. Update 0.8.12 → Testbuild
Gelerntes bleibt erhalten, Karte „Neu in Satz“ einmal, Punkt erscheint (update-und-handproben.json). Das Update-Testbuild trug einen vorübergehenden whatsnew-Block (nicht committet).

## Befunde (keine Produktänderung vorgenommen)
1. decision-diagnostics Schritt 5: Testschritt-Reihenfolge, kein Produktfehler.
2. personal-multi-repair, phrase-prefix, outside (Android 15): bekannt, unverändert.
3. audit braucht Vorbestand; auf frischen Daten rot.
4. practice-Prüfung ist tages-/satzabhängig und in „Nur Englisch“ auf einem Gerät mit anderem Systemsprachtext brüchig; kein bewiesener Produktfehler.
5. Beide Sprachen: Satz mit „I“ am Feldanfang → kleines „i“ (Befund teilweise bestehend).
6. 0.8.12 kann nach einem Wisch das Wortgedächtnis Format 4 nicht lesen (nur Doku, Rückfall).
7. TalkBack-Ansage der Lizenzgruppen nur Stufe T.
8. „Nur Englisch“: Wisch-Spur „schon“ ergibt „Schón“ (früherer Hinweis).
9. Nach dem Einrichten direkt nach einem Update erscheint die Karte erst beim nächsten Öffnen.
10. Für den Release fehlen noch die whatsnew-Texte 0.9.0 (check_whatsnew).
11. main ist inzwischen weiter (#302 Wischen, #303 Clips/Karte); diese Änderungen sind in dieser QA nicht enthalten.
