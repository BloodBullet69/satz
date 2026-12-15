# Fix-Paket 0.11.2 · Nachweise

Baseline: privates `main` `3e6bf4a`. Alle Läufe in der Cloud mit Robolectric 4.16.1 / SDK 35 (`app/qa/render`), echter `SatzIME`, nachgestellter Editor. Stufe **R**, der Compile-Schritt ist zugleich **K** für die ganze App. Kein Emulator, kein Telefon.

## Jeder Fehler zuerst auf main nachgestellt

| Issue | Prüfung | main `3e6bf4a` | Branch |
|---|---|---|---|
| #357 Wiederholen nach Neustart der App | `CheckFixes0112.redoFromAnEarlierRunOfTheAppIsGone` | rot | grün |
| #354 Privatmodus in den Einstellungen bei offener Tastatur | `CheckFixes0112.privateSwitchedInSettingsWhileOpenIsTakenAtOnce`, `pauseStartedInSettingsThenTapEndsIt` | rot, rot | grün |
| #352 „5 km“ am Satzanfang wird „5 Km“ | `CheckFixes0112.noCapitalAfterANumberAtTheStart` | rot („5 Km“) | grün |
| #391 Zahlen-Modus ab 65 Zeichen mit x/^ | `CheckCalcKeep.longTextBeforePowerAndTimesGivesTheWholeResult`, `longSumWithPowerOrTimesIsNotCut` | rot („=7“ statt „=12“ bzw. kein Chip) | grün |
| #347 `CheckWhatsNew.newInstallShowsNothingAndRemembers` | gleicher Test | rot | grün |

Gegenproben, auf main und Branch grün: Verlauf bleibt, wenn das Feld seinen Text noch zeigt; Tippen und Halten von Privat in der Tastatur; Großbuchstabe am Feldanfang, nach „Gut. “ und nach „(“.

## #352 gepaarte Messung

`MeasureDigitShift`: 24 synthetische Entwicklungssätze, die mit einer Zahl beginnen, klein über die Tasten getippt, Autokorrektur mit Lexikon an. Je Satz am Feldanfang, nach „Ok. “ und mitten im Satz („Also “, Referenz). Kein Held-out-Set, keine Schwelle daraus abgeleitet.

| Stelle | main: ganz richtig | Branch: ganz richtig |
|---|---|---|
| Feldanfang | 9/24 | 12/24 |
| nach Satzende | 9/24 | 12/24 |
| mitten im Satz (Referenz) | 12/24 | 12/24 |

Wort direkt nach der Zahl, Feldanfang und nach Satzende je gleich: main schreibt 13 Wörter fälschlich groß (km, kg, min, mal, oder, bis, und, ist, apples, more, days, people, sec), der Branch keins. Dafür bleiben 11 deutsche Nomen (Uhr, Tage, Minuten, Personen, Euro, Leute, Stunden, Bier, Grad, Wochen, Monate) klein, die main nur zufällig durch den Satzanfang groß schrieb. Mitten im Satz schreibt Satz sie ebenfalls nicht groß (Referenzzeile, auf main und Branch gleich): Satz macht aus einem klein getippten Nomen keinen Großbuchstaben. Die Zusammensetzung der 24 Sätze ist frei gewählt; die Zahlen zeigen die Richtung, kein Anteil im Alltag.

Rohdaten: `digit-shift-main-3e6bf4a.tsv`, `digit-shift-branch.tsv` (Spalten: Stelle, getippt, geschrieben, erwartet, Urteil).

## Weitere Läufe auf dem Branch (R)

`CheckUndo` 6/6, `CheckUndoBringBack` 4/4, `CheckUndoEdges` 8/8, `CheckUndoStrip` 4/4, `CheckLearnPause` 7/7, `CheckStripOffer` 7/7, `CheckPolish` 12/12, `CheckEnglishI` 7/7, `CheckMarkCorrection` 6/6, `CheckSpaceBatch` 5/5, `CheckTextActions` 5/5, `CheckClipsGone` 2/2, `CheckStripEdit` 12/12, `CheckCalcKeep` 16/16, `CheckWhatsNew` 7/7, `CheckFixes0112` 7/7; Desktop `EditHistoryChecks` 30/30.

## #355 VERIFY

`VERIFY.ps1` vergleicht vor den Prüfungen `classes.dex` der auf dem Emulator installierten App mit dem letzten Build und bricht bei Abweichung ab (`-AnyBuild` prüft absichtlich die installierte). `SettingsChecks` setzt `umlautKeys` vor dem Lauf auf den Standard und stellt danach wie bisher den alten Wert her. Stufe **K** (Syntax mit PowerShell 7.4 geparst, Hash-Vergleich an einer Test-ZIP geprüft); auf dem Windows-PC ungeprüft (**U**).
