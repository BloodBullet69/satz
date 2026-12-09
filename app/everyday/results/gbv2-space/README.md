## Vergleich der Leertastenentscheidung

Baseline 35046cd9, R, mit neuronalen Kontextanteilen. Der Replay verwendet dieselben 1048 gbv2-Fälle und dieselben unmittelbar vor Space beobachteten Buchstaben wie der Satz-Lauf aus PR #161. Die Touchpunkte werden aus dessen Tastengeometrie und den eingefrorenen Offsets rekonstruiert. QWERTZ in beiden Sprachen. Satz-Editor, UI, persönliche Schutzregeln und Zeitpunkt der Kontextbereitstellung sind im Desktop-Replay nicht abgebildet. Der historische Gboard-Lauf misst das fertige Editorfeld auf dem Emulator (E).

| Gruppe | n | Satz R | Gboard 17 E | Ziel, aufgerundet |
|---|---:|---:|---:|---:|
| Alle Fehlergruppen | 600 | 438 | 496 | 546 |
| Deutsch | 350 | 229 | 296 | 326 |
| Englisch | 250 | 209 | 200 | 220 |
| Großgeschrieben | 227 | 116 | 186 | 205 |

12 Vertipper wurden in ein anderes falsches Wort geändert; alle 448 Kontrollwörter erreichten das Zielwort. Separate Namens- und Sprachwechselkontrollen fehlen in gbv2. Keine Abstimmung auf diesem Set. Beide Baseline-Läufe stehen hier vollständig als Summen. p95 misst ausschließlich die Space-Entscheidung. Der zweite Lauf erfasst zusätzlich den Spitzen-RSS des Java-Replayprozesses (Linux wait4/ru_maxrss, inklusive JVM und ONNX). Telefon, APK und Ende-zu-Ende-Latenz ungeprüft.

Aus dem Checkout mit eingerichteter Replay-Umgebung (Python 3.10+, Java, KEYBOARD_CACHE für touch_space.py):

```sh
git fetch origin refs/pull/161/head
python3 app/everyday/gbv2_space.py --ref 35046cd9 /tmp/gbv2-baseline.json
```
