# Emulatorprüfung PR #525 · 25 Designs und „Eigenes Design“

- Build: Commit `ba27f3c8`, lokaler Gerätetest-Build mit `app/BUILD.ps1`, versionName 0.11.2, versionCode 74. Zertifikat SHA-256 `052c9c04…d78f`, stimmt mit den Releases überein.
- Gerät: Android-16-Telefon-AVD der festen Reihe (API 36, 1080×2400), englische Systemsprache, Satz-App für die Prüfung auf Deutsch gestellt (per-App-Sprache), am Ende zurückgesetzt. App-Daten vorher gesichert und nachher wiederhergestellt (Prüfsummen gleich).
- Screenshots auf 540 px Breite verkleinert, Statusleiste und Navigationsleiste abgeschnitten.

## VERIFY (Stufe E)

| Check | Ergebnis |
|---|---|
| settings | 38/38 bestanden |
| typing | 34/34 bestanden |

## Gezielte Prüfung (Stufe E)

| Punkt | Ergebnis | Bilder |
|---|---|---|
| Design-Seite: Zeile „Eigenes Design“ vor „Fertige Designs 25“ | ja, 25 Designs (Zähler und 25 Seitenpunkte) | a1, a2 |
| Satz Schwarz: acht Akzentpunkte in einer Zeile, Gold gewählt | ja; Gold gilt im Textfeld (Enter, Shift, Leiste) | a3, a4 |
| Onyx, Düne, Porzellan, Heimcomputer, Blaupause: Buchstaben, Symbole, Emoji | alle lesbar, kein Absturz | b-* |
| Eigenes Design: Hintergrund Düne, Tasten Heimcomputer, Form Heimcomputer, Schrift Festbreite | Seite und echte Tastatur stimmen überein; „hallo welt das ist ein test “ kam vollständig an | c0–c4 |
| Hintergrund Abendrot + Tastenfarben Kontur | mit Form Heimcomputer kein Hinweis (die Form bringt Flächen mit, Tasten lesbar); mit Form Kontur erscheint „Tasten haben eine Fläche bekommen“ | c7, c8 |
| „Überrasch mich“ dreimal | drei verschiedene Mischungen, Tastatur jedes Mal lesbar | c9-* |
| Zurück zur Design-Seite | „Eigenes Design“ markiert („In Verwendung“) | c10 |
| Fertiges Design (Satz Hell) wählen | gilt im Textfeld; Mischung bleibt gespeichert („Deine Mischung ist gespeichert“) | c11, c12 |
| Seite „Eigenes Design“ mit Schriftgröße 1,3 | nichts abgeschnitten, Proben bleiben bedienbar | d1, d2 |
| Seite „Eigenes Design“ auf Englisch | vollständig übersetzt | e0–e2 |

Logcat (Crash-Puffer, FATAL, ANR): nach dem letzten Emulatorstart ohne Eintrag.

## Befunde

1. **Emulator-Absturz beim seitlichen Wischen der Hintergrund-Proben (E, nur Emulator).** Zweimal beendete sich der Emulator-Prozess selbst (Zugriffsverletzung im Host-Prozess) während der Hintergrund-Zeile von „Eigenes Design“ seitlich gewischt wurde, beide Male mit Software-Grafik (swiftshader). Mit Host-GPU lief derselbe Ablauf mehrfach ohne Absturz. Kein App-Absturz nachweisbar (die Logs der abgestürzten Läufe gingen mit dem Emulator verloren). Wahrscheinlich ein Problem der Emulator-Grafik mit den vielen Verlaufsflächen; auf dem Telefon beim Wischen durch die Hintergrund-Zeile kurz beobachten.
2. **Englisch uneinheitlich (K).** „Key colours“ (britisch) neben „Accent color“ und dem Filter „Color“ (amerikanisch) auf denselben Seiten.
3. **Seitenpunkte bei aktivem Eigenem Design (E, klein).** Die Design-Seite zeigt „Eigenes Design“, der erste Seitenpunkt (Satz Schwarz) bleibt aber hervorgehoben (c10).
4. **Hinweis nur abhängig von der Form (E, kein Fehler).** Abendrot + Kontur zeigt den Flächen-Hinweis nur, wenn die gewählte Form keine eigenen Flächen hat; mit gefüllter Form ist nichts zu retten. Verhalten passt zur Logik in `KeyboardTheme.mix`.
5. **Akzent-Zeile ohne Namen (E, kosmetisch).** Alle Baustein-Zeilen nennen die Wahl neben dem Titel, „Akzent“ nicht.

# Nachprüfung · gespeicherte Designs (Commit `4f534f48`)

- Build: `4f534f48`, lokaler Gerätetest-Build, versionName 0.11.2, versionCode 74, Zertifikat `052c9c04…d78f` (stimmt). Derselbe AVD, diesmal mit Host-GPU gestartet. App-Daten, App-Sprache und Tastatur danach wie vorgefunden (Prüfsummen gleich).
- VERIFY settings: 38/38 bestanden (E).

| Punkt | Ergebnis (E) | Bilder |
|---|---|---|
| a) Mischung bauen, „Als eigenes Design speichern“, Namen eingeben, speichern | erscheint unter „Gespeicherte Designs 1 / 12“ | f1–f4 |
| a) zweite Mischung unter anderem Namen | „2 / 12“, beide mit Bausteinen | f5a, f5 |
| a) „Überrasch mich“, dann die erste gespeicherte antippen | sie gilt wieder auf der Seite und in der Tastatur im Textfeld | f6, f7 |
| a) Entfernen mit dem Kreuz | Rückfrage „„Waldneon“ entfernen?“, danach nur noch Polarnacht | f8 |
| a) gleichen Namen erneut speichern (Form geändert) | ersetzt den Eintrag, weiter „1 / 12“, neue Form im Eintrag | f9, f10 |
| b) Baustein ändern, Tastatur folgt | über Feldwechsel: Schrift Serifen gewählt, Tastatur im Feld zeigt sie (g1, g2). Geteilter Bildschirm: Feld oben mit Tastatur, Hintergrund unten antippen. Android schließt dabei die Tastatur (Berührung im anderen Fenster), beim nächsten Tipp ins Feld zeigt sie sofort die neue Mischung (g4–g6). Gleichzeitiges Sichtbarbleiben ist auf diesem Weg nicht prüfbar. | g1, g2, g4–g6 |
| c) Design-Seite bei aktivem eigenem Design | kein Seitenpunkt hervorgehoben; nach links wischen wählt Satz Schwarz (erster Punkt), von dort nach rechts Blaupause (letzter Punkt); kein Absturz | h1–h3 |
| d) Einrichtung, Schritt „Design wählen“ bei aktivem eigenem Design | erscheint ohne Absturz, Knopf „Weiter mit Eigenes Design“, Satz Hell wählbar (Knopf dann „Weiter mit Satz Hell“) | i0–i3 |
| e) 20-mal zügig durch die Hintergrund-Reihe wischen | kein App- und kein Emulator-Absturz (Host-GPU); logcat ohne FATAL, ANR oder Crash-Eintrag, App-Prozess lief weiter | j1 |

Befunde der Nachprüfung: keine in der App. Hinweis zur Prüftechnik: Text per `input text` im Namensdialog ließ die Tastatur kurz zu- und wieder aufgehen, ein unmittelbar folgender Tipp auf „Speichern“ traf dann eine Taste. Das ist ein Effekt der Testbefehle, mit echten Fingern nicht zu erwarten.
