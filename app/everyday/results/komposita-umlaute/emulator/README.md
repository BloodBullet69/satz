# Emulatorprüfung Komposita-Umlaute (#262) · Stufe E

Kurze gepaarte Prüfung von `SpaceCorrection.compoundUmlaut` (Schalter `COMPOUND_UMLAUT` an) über die echte Tastatur:
neuer VERIFY-Fall `compound-umlaut` in `app/qa/TypingTest.java`, Berührungen per UiAutomation auf die Tastenmitten,
Feldtext aus dem Test-Fixture gelesen. Nur synthetische Testwörter.

- **Vorher:** `fd66a2b` (main vor dem Merge), APK `7d6a4ccc…fb48`
- **Nachher:** `da2e6b5` (Merge von PR #262), APK `9946ebbe…573f`
- Beide lokal mit `app/BUILD.ps1` gebaut, Zertifikat `052c9c04…d78f` (Release-Schlüssel) geprüft.
- Vor jedem Lauf dieselben App-Daten aus einem Schnappschuss wiederhergestellt; kein Lauf lernt vom anderen.
- Alle Läufe in `result.json`, auch der ungültige.

## Ergebnis (Android 16, API 36, Standard-Einstellungen, je 2 Läufe, identisch)

| Fall | Getippt | Vorher (fd66a2b) | Nachher (da2e6b5) | Bewertung |
|---|---|---|---|---|
| a | „Es gibt heute ⇧gemusesuppe ␣“ | Gemusesuppe | **Gemüsesuppe** | ok |
| b | „Wir besuchen die alte ⇧wassermuhle ␣“ | Wassermuhle | **Wassermühle** | ok |
| c | „Das war ein ⇧gefuhlsausbruch ␣“ | Gefuhlsausbruch | **Gefühlsausbruch** | ok |
| d | „Der ⇧katzenbaum ␣“ | Katzenbaum | Katzenbaum | ok (bleibt) |
| e | nach a: Rücktaste | – | „Es gibt heute Gemusesuppe“ (Ersetzung und Leerzeichen zurückgenommen) | ok |
| f | Satzanfang „gemusesuppe ␣“ (automatisch groß, ohne Shift) | **Gemüsesuppe** | **Gemüsesuppe** | ok für #262 (s. u.) |

Abschlusslauf auf `da2e6b5` mit `compound-umlaut` und `typing`: beide bestanden (`result-typing-api36-da2e6b5.json`).

**Zu f:** Die neue Regel greift am Satzanfang nicht (nur Shift mitten im Satz). Das Wort wird dort aber schon
**vor** #262 zu „Gemüsesuppe“: die bisherige Leertasten-Korrektur für nicht mit Shift begonnene Wörter (niedrigere Schwelle)
ersetzt es. Das ist bestehendes Verhalten, in beiden Ständen gleich. Die Erwartung „bleibt unverändert“ aus dem Auftrag
traf deshalb nur im Sinn „von #262 unverändert“ zu; der Test erwartet nun „Gemüsesuppe“ und beschreibt das im Kommentar.

## Weitere Läufe

- **Umlaut-Tastenreihe an** (`umlautKeys=true`, so war das Android-16-AVD eingestellt): in beiden Ständen keine Ersetzung,
  auch nicht in f. Erwartet, denn die Regel ist bei eigener Umlautreihe bewusst aus (`!umlautKeys`); auch die bestehende
  Umlautregel und der Satzanfang-Fall bleiben dann aus. Je 2 Läufe, identisch.
- **Android 17 (API 37, groß):** Lauf 1 vorher/nachher wie oben (alte Fallreihenfolge a, e, b, c, d, f). Danach brach
  `system_server` ab (bekannter Emulatorfehler #205, `hasReadColorBufferDma`, TaskSnapshotPersister); die folgenden
  Installationen scheiterten, Lauf 2 „vorher“ testete daher erneut `da2e6b5` und ist **ungültig**. Deshalb Wechsel auf Android 16.
- In der alten Reihenfolge blieb f nach dem Merge „Gemusesuppe“: die Rücktaste in e hatte die Ersetzung abgelehnt, und eine
  abgelehnte Korrektur ruht 7 Tage (Vault.declineCorrection). Das ist gewolltes Verhalten; f läuft deshalb jetzt zuerst.

## Nicht geprüft

- Telefon (Stufe G), andere Layouts als QWERTZ-Standard, Englisch-Modus, gelernte Wörter mit gleichem Präfix.
- Latenz auf dem Gerät (die Desktop-Latenz steht im Bericht zu #262).
