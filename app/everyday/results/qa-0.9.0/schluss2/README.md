# Kurz-QA main ce16ae1 (schluss2)

Stufe **E** (Emulator), Telefon nicht angesprochen. Build von ce16ae1 (#288, #302, #303), signiert, Fingerprint SHA-256 052c9c04…d78f geprüft, APK `satz-0.9.0-test-ce16ae1.apk`, SHA-256 7c795a6f…. versionCode ist noch 62 (0.8.12); für die Updateproben wurden zwei Wegwerf-Builds (63 und 64 mit Testblöcken in whatsnew, nicht committet) aus demselben Stand gebaut.
Geräte: Android 15 (Wischen per gRPC-Touch, Regression) und Android 14 (Zwischenablage, Karte, Regression). Die Wischproben A1–A5 liefen nur auf Android 15 (Android 14 hat hier keinen gRPC-Touch); auf Android 14 lief das VERIFY-`swipe`.

## A) #302 Wischen (Android 15, de-en QWERTY; Cursorposition per Tippen im Feld, Wisch und Tippen per gRPC-Touch)
Text „sag bitte“ (klein, Shift aus).
1. Wischen „hallo“, sofort Tippen hinter „sag“ (Verzögerung 0–50 ms, 21 Läufe, a1-*.json): 14× nichts geschrieben, Cursor bleibt (3); 5× war das Wort schon am Ende geschrieben, bevor der Tipp wirkte (zulässig, Cursor danach bei 3); **1× „sag hallo bitte “ (Cursor 10): das Wort wurde an die neue Cursorposition geschrieben** (Lauf1 Nr. 5, Verzögerung 20 ms); 2× zusätzliches Leerzeichen an der angetippten Stelle („sag  bitte“). Außerdem bleibt bei verworfenem Wort ein Leerzeichen am Textende („sag bitte “).
2. Wischen, sofort Doppeltipp auf „bitte“ (6 Läufe): 2× Markierung „bitte“ (4–9) ohne Wort, 4× Wort vorher geschrieben, danach „hallo“ markiert; nie wurde ein Wort in die Markierung geschrieben.
3. Wort vorher markieren, wischen (3 Läufe): „sag hallo “, Markierung ersetzt.
4. „sag| bitte“, wischen, Rücktaste (3 Läufe): „sag bitte“, Cursor 3; Tippen von „x“ → „sagx bitte“.
5. „sag“, dann schnell dreimal wischen (Pause 0/50/200 ms, 6 Läufe): immer „sag hallo Welt gut “ (Welt wird als Nomen groß geschrieben).

## B) #303 (Android 14)
(a) Text kopieren, Verlauf löschen (Einstellungen › Datenschutz), Tastatur neu starten (force-stop, Satz neu wählen), Systemzwischenablage unverändert: Verlauf leer; neue Kopie erscheint: ok.
(b) × an einem Eintrag, Neustart: bleibt weg; neue Kopie erscheint: ok.
(c) Schalter: Neuinstallation → an, Kopie wird erfasst; Upgrade von 0.8.12 mit ungesetztem Wert → an, erfasst; 0.8.12 an→aus, Upgrade → aus (Schalter aus, Kopie nicht erfasst): ok.
(d) 0.8.12 → Build 63, Karte erscheint, App beendet ohne Schließen → Build 64: Seite „What’s new“ mit 0.9.1 und 0.9.0; nach „OK“ und Neustart keine Karte mehr: ok.

## C) #288
Testfeld der Diktierseite: Wischen geht (de-en, en); privater Modus: nichts; Passwortfeld (Login-Formular): nichts, Benutzernamenfeld geht: ok.

## D) Regression
Android 15: typing, settings, key-preview, voice-gestures grün. Android 14: typing, settings, key-preview, swipe grün.

## Befunde
1. Wischen #302 schließt die Lücke nicht vollständig: In 1 von 21 Läufen wurde das Wischwort an die neue Cursorposition geschrieben (A1, 20 ms Verzögerung); in 2 weiteren blieb ein zusätzliches Leerzeichen an der angetippten Stelle. Nachstellung mit Tipp 20 ms nach Loslassen; echte Finger sind langsamer, die Wahrscheinlichkeit am Telefon ist daher geringer (nicht geprüft).
2. Bei verworfenem Wischwort bleibt ein Leerzeichen am Textende (Komfort, kein Textverlust).
3. Android 14: Wischproben (A1–A5) nicht per Hand, nur VERIFY-swipe.
4. versionCode noch 62: das Update 0.8.12 → Release wird erst mit dem Release-Bump prüfbar (hier mit Wegwerf-Builds nachgestellt).
5. Frühere Befunde unverändert (siehe schluss/README).
