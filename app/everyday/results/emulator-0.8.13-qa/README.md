# Emulator-Kurzprüfung PR #259 (Shift-Dreher) – 07.12.2026

Nachweisstufe **E** (Emulator). Geprüft wurde die einzige App-Änderung seit 0.8.12: `SpaceCorrection.java`, zweite Prüfung der Leertastenkorrektur auch für mit Shift begonnene Wörter ab fünf Buchstaben bei einem einzelnen Decoder-Dreher und großgeschriebenem Lexikonkandidaten.

## Stände

| Stand | Commit | App-Code | APK SHA-256 | Zertifikat |
|---|---|---|---|---|
| A | 35046cd9 (main vor #259, App-Code = 0.8.12) | 0.8.12 | bfd1338b…db248 | 052c9c04…d78f ✓ |
| B | a7fa735 (main nach #259 und #260) | 0.8.12 + #259 | 7d6a4ccc…2fb48 | 052c9c04…d78f ✓ |

Zwischen 5d48e3d (Kopf des PR-Branches) und a7fa735 gibt es keine Änderung unter `app/src` oder `app/qa`. Beide APKs mit `app/BUILD.ps1` (normaler Build) gebaut, Release-Schlüssel aus dem eigenen Cache, Fingerprint per `apksigner verify --print-certs` geprüft.

## Umgebung

Emulator Android 15 (API 35, Google APIs x86_64, Systemsprache Deutsch), Update-Pfad per `adb install -r` über die vorhandene Installation. App-Daten (Einstellungen, `no_backup`) vor dem ersten Lauf gesichert und vor jedem Tipplauf und am Ende wiederhergestellt, damit A und B auf identischen Daten laufen. Rechtschreibprüfung des Systems während der Tippläufe aus.

## VERIFY

`app/qa/VERIFY.ps1 -Checks typing,settings` je Stand mit den QA-Tests desselben Stands:

| Check | A | B |
|---|---|---|
| typing | 33/33 bestanden | 33/33 bestanden |
| settings | 37/37 bestanden | 37/37 bestanden |

Kein Eintrag im Crash-Log (`logcat -b crash`), kein ANR. Ergebnisdateien in `verify-A/` und `verify-B/`.

## Tippfälle

Im QA-Fixture (`ink.satz.test/.Fixture`) mit echten Tastentipps (`input tap` auf die Tastenmitten aus `uiautomator dump --windows`). Vor jedem großgeschriebenen Wort mitten im Satz wird die Shift-Taste getippt, danach weiter bis zur Leertaste nach dem Folgewort; jeder Fall in einem geleerten Feld. Derselbe Weg und dieselben Daten auf A und B. Skript: `type_cases.py` (nutzt lokale adb-Hilfen, Pfad über `QA_HELPERS`).

Vorgegebene Fälle (`typed-A.json`, `typed-B.json`; A zusätzlich wiederholt in `typed-A-repeat.json`, identisch):

| Fall | getippt | A | B |
|---|---|---|---|
| Dreher | Bahnhfo | Bahnhof | Bahnhof |
| Dreher | Rechnugn | Rechnung | Rechnung |
| Dreher | Schwetser | Schwester | Schwester |
| Dreher | Gatren | Garten | Garten |
| Dreher | Regeirung | Regierung | Regierung |
| Dreher | Komptuer | Komptuer (bleibt) | Komptuer (bleibt) |
| Kontrolle | Marlies | Marlies | Marlies |
| Kontrolle | Jannik | Jannik | Jannik |
| Kontrolle | Aachen | Aachen | Aachen |
| Kontrolle | Kevin | Kevin | Kevin |
| Kontrolle | Wetter | Wetter | Wetter |

Zusätzliche Fälle, die ich ergänzt habe, weil die vorgegebenen Dreher schon auf A repariert wurden (`typed-A-extra.json`, `typed-B-extra.json`):

| Fall | getippt | A | B |
|---|---|---|---|
| Dreher | Termni | Termin | Termin |
| Dreher | Hungre | Hunger | Hunger |
| Dreher | Fenstre | Fenster | Fenster |
| Dreher | Mtuter | Mutter | Mutter |
| Dreher | Urlabu | Urlaub | Urlaub |
| Dreher | Wochenedne | Wochenende | Wochenende |
| Dreher | Zeitnug | Zeitung | Zeitung |
| Dreher | Besuhc | Besuch | Besuch |
| Dreher | Schlue | Schule | Schule |
| Dreher | Geburtstga | Geburtstag | Geburtstag |
| Dreher | Brlile | Brille | Brille |
| Dreher | Wassre | Wasser | Wasser |
| Kontrolle | Lennart | Lennart | Lennart |
| Kontrolle | Ronja | Ronja | Ronja |
| Kontrolle | Bottrop | Bottrop | Bottrop |
| Kontrolle | Hagen | Hagen | Hagen |

## Bewertung

- **Keine Regression (E):** VERIFY typing und settings auf beiden Ständen grün, alle 9 Namen und das Kontrollwort bleiben auf A und B stehen, keine Abstürze.
- **Kein sichtbarer Unterschied A gegen B (E):** Alle 27 Fälle enden auf A und B gleich. Die 17 reparierten Dreher werden schon von 0.8.12 repariert (die erste Prüfung reicht dort), also liegt keiner dieser Fälle in dem Bereich, den #259 zusätzlich öffnet. „Komptuer“ ist kein einzelner Dreher (K→C plus Vertauschung) und bleibt auf beiden Ständen stehen, wie vom PR erwartet.
- Der Gewinn von #259 aus der Desktop-Messung (dev8 2269 → 2641 von 4500, R) ist damit auf dem Emulator **nicht bestätigt, aber auch nicht widerlegt**: Mit Tastenmitten-Tipps und häufigen Wörtern ist die erste Prüfung schon sicher genug. Ein gezielter Nachweis bräuchte Fälle, bei denen A nachweislich stehen bleibt (aus dem Desktop-Panel abgeleitet, nicht aus gbv1/gbv2).

## Nicht geprüft

- Telefon (G), andere Android-Versionen, Tipps neben der Tastenmitte, englische Sätze mit Shift-Wörtern.
- Latenz und Speicher auf dem Gerät.
- Das „ü“ in „blüht“ hat das Skript nicht gefunden (Taste nicht als eigener Eintrag sichtbar); „blht“ wurde auf beiden Ständen zu „blüht“ korrigiert. Betrifft nur das Folgewort, nicht den geprüften Dreher.
