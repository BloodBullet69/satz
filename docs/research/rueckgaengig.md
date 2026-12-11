# Rückgängig und Wiederholen in Satz – Entscheidungsvorlage

Stand 10.12.2026, Grundlage main 888823b. Noch kein Code. Entwurf der Bedienelemente als Nachbau im Projektordner `rueckgaengig/entwurf.png`; beschrieben unter „Bedienung“.

## Wunsch des Maintainers

Rückgängig und Wiederholen wie bei anderen Tastaturen, möglichst weit zurück, auch nach „Alles markieren“ und Rücktaste. Ist es aufwendig, darf es warten.

## Was Satz heute hat (T, Code gelesen)

- **Rücktaste direkt nach einer Autokorrektur** nimmt genau diese Korrektur zurück (`SatzIME.undoCorrection`), ebenso einen Satzzeichen-Tausch (`undoGlue`) und ein gerade gewischtes Wort. Jeweils nur ein Schritt, nur unmittelbar danach.
- **Kein allgemeiner Verlauf**, keine Taste für Rückgängig/Wiederholen. Das Cursor-Feld hat nur ← ↑ ↓ →.
- Günstig für den Bau: Jede Änderung, die Satz am Text macht, läuft schon durch einen zentralen Wrapper (`SatzIME.Own`). Dort lässt sich ein Verlauf sauber einhängen.
- Die Arbeit an den Textaktionen plant für #320 ein eigenes „Zurück“ (nur im Arbeitsspeicher). Ein allgemeiner Verlauf würde das später mit abdecken.

## Wie es andere machen

| Tastatur | Weg | Umfang |
|---|---|---|
| Gboard (seit 2025 stabil) | eigener Verlauf der Tastatur, Knopf in der Werkzeugleiste, „Wiederholen“ erscheint nach dem ersten Rückgängig | Berichte: **ein Zeichen pro Tipp**, Verlauf gilt für die Sitzung in der App; ob er einen App-Wechsel übersteht, widersprechen sich die Berichte |
| SwiftKey | keine allgemeine Funktion gefunden, nur Autokorrektur per Rücktaste zurücknehmen | – |
| FlorisBoard | schickt **Strg+Z / Strg+Umschalt+Z an die App** (Code gelesen: `ImeEditor.kt`) | so weit und so fein, wie die App es kann |

## Was Android hergibt

**Weg 1: eigener Verlauf der Tastatur.** Satz merkt sich jede eigene Änderung (Stelle, alter Text, neuer Text) und nimmt sie selbst zurück.
- Funktioniert in jeder App gleich, weil Satz es selbst ausführt.
- Satz sieht nur, was Satz geändert hat. Tippt die App selbst um (Chat leert das Feld nach dem Senden, Telefonnummern werden formatiert, Erwähnungen), passt der Verlauf nicht mehr.
- Gegenmittel: **vor jedem Schritt prüfen**, ob genau der erwartete Text an der erwarteten Stelle steht (markieren, vergleichen). Passt er nicht, tut Satz nichts und sagt das kurz. So entsteht im schlimmsten Fall kein Schaden, nur ein Rückgängig, das nicht geht.

**Weg 2: Strg+Z an die App** (wie FlorisBoard).
- Normale Android-Textfelder (EditText) können das seit Android 6, Chrome-Felder und neuere Compose-Felder auch.
- Satz erfährt nicht, ob etwas passiert ist. In manchen Apps passiert nichts oder etwas anderes.
- Bei Tastatureingaben ist das Rückgängig der Apps oft grob oder seltsam (Chromium: ein Zeichen pro Schritt, das Wort wird markiert, Fehler seit 2017 offen).
- Satz' eigener Zustand (halb getipptes Wort, wartende Korrektur) muss danach neu eingelesen werden, sonst drohen doppelte Einfügungen.

**Beide Wege mischen** geht nicht: Satz' eigenes Rückgängig ist für die App wieder eine neue Änderung, und Strg+Z danach würde es durcheinanderbringen.

## Varianten

| | A · eigener Verlauf (empfohlen) | B · Strg+Z an die App | C · nur „Gelöschtes zurückholen“ |
|---|---|---|---|
| Nutzen | Rückgängig und Wiederholen in jeder App, wortweise, weit zurück; Alles markieren + Löschen inklusive | so gut wie die App; in vielen Apps gar nicht oder zeichenweise | genau das Beispiel des Maintainers, sonst nichts |
| Kein Textverlust / keine Doppelung | sicher durch Prüfung vor jedem Schritt | Satz kann das Ergebnis nicht prüfen | sicher (gleiche Prüfung) |
| Datenschutz | Text nur im Arbeitsspeicher | nichts gespeichert | Text nur im Arbeitsspeicher |
| Aufwand | ca. 2–3 Arbeitstage (Verlauf als eigene Klasse mit Desktop-Tests, Einhängen in SatzIME, Emulator in 4 Feldarten, Review) | ca. ½ Tag | ca. 1 Tag |

## Vorschlag für A im Einzelnen

- **Ein Schritt** = ein Wort samt Leerzeichen oder Satzzeichen, eine Löschfolge mit der Rücktaste, ein gelöschter markierter Text, ein Einfügen (Zwischenablage, Textbaustein, Diktat), ein Wort aus der Leiste, ein Wischwort, eine Korrektur. Das ist gröber und damit praktischer als Gboard (ein Zeichen pro Tipp).
- **Wie weit**: bis 500 Schritte je Feld, zusammen höchstens 1 Mio. Zeichen im Arbeitsspeicher (rund 2 MB). Ältestes fällt zuerst weg.
- **Wiederholen** gilt, bis neu getippt wird.
- **Je Feld**: die letzten 3 Felder behalten ihren Verlauf, damit er einen kurzen App-Wechsel übersteht. Beim Zurückkehren prüft Satz wie immer, ob der Text noch passt.
- **Datenschutz**: nur im Arbeitsspeicher, nie im Vault, nie in Logs. Kein Verlauf in Passwort- und geschützten Feldern und im Privatmodus. Gelöscht beim Sperren des Bildschirms und nach 30 Minuten ohne Nutzung. Satz lernt aus Rückgängig nichts (keine neue Lernregel); ein zurückgenommenes Wort, das schon gezählt wurde, bleibt gezählt.
- **Bedienung** (Tastatur-UI): Werkzeug „Rückgängig“ in der Werkzeugleiste (in den Einstellungen wie die anderen Werkzeuge ab- und umstellbar), „Wiederholen“ erscheint daneben nach dem ersten Rückgängig. Nach dem Löschen eines markierten Textes bietet die Leiste „Gelöschten Text zurückholen“ an, bis zur nächsten Eingabe (wie der Kopier-Vorschlag). Im Cursor-Feld kommen beide Knöpfe dazu.

## Risiken (A)

- Apps, die selbst Text ändern: Rückgängig verweigert dann ehrlich, statt falsch einzufügen. Wie oft das vorkommt, ist offen (U). Erster Schritt im Bau ist deshalb eine kurze Emulatorprobe in Nachrichten-App, Chrome, einem Compose-Feld und einer Notiz-App.
- Sehr große Markierungen (ganze Dokumente): Liefert die App den markierten Text nicht, merkt sich Satz diesen Schritt nicht und bricht den Verlauf dort ab, statt falsch zurückzunehmen.
- SatzIME ist ein Kernpfad: Der Bau beginnt erst nach dem Merge von „Datumschips und Rechner“ und nach dem Go des Maintainers.

## Empfehlung

**Variante A**, gebaut in einem PR mit unabhängigem Review (Datenschutz, Text-Einfügung).
Confidence 85 %, dass A der richtige Weg ist. Die Unsicherheit liegt darin, wie oft Apps den Text unter Satz' Händen ändern; die Emulatorprobe am Anfang klärt das. Confidence 90 %, dass A ohne Textverlust oder doppelte Einfügung gebaut werden kann, weil jeder Schritt vor dem Ausführen geprüft wird.
Ist dem Maintainer der Aufwand jetzt zu groß: C zuerst (deckt sein Beispiel), A später darauf aufbauen. B rate ich ab, weil Satz das Ergebnis nicht prüfen kann.

## Entscheidung

Maintainer, 10.12.2026: **Variante A wie im Entwurf** (eigener Verlauf, Werkzeug „Rückgängig“, „Wiederholen“ daneben nach dem ersten Rückgängig, Angebot „Gelöschten Text zurückholen“, beide Knöpfe im Cursor-Feld). Umgesetzt mit `EditHistory` (Verlauf) und `EditTrack` (Aufzeichnung im Editor-Wrapper), Stand in `app/everyday/STATUS.md`.

## Quellen

- Gboard: [Android Authority, stabil](https://www.androidauthority.com/gboard-undo-redo-buttons-stable-3536912), [Android Authority, Beta](https://www.androidauthority.com/gboard-undo-button-3514738/), [Make Tech Easier](https://maketecheasier.com/use-undo-redo-buttons-gboard-android/)
- SwiftKey: [Microsoft-Hilfe, Gesten](https://support.microsoft.com/en-US/swiftkey-keyboard/what-gestures-can-i-use-on-my-microsoft-swiftkey-keyboard), [Autokorrektur per Rücktaste](https://support.microsoft.com/en-us/topic/how-to-use-undo-autocorrect-on-backspace-8fe9c0f2-03f4-44fd-8b57-385bf0580593)
- FlorisBoard: github.com/florisboard/florisboard, `ime/keyboard3/ImeEditor.kt` (Strg+Z)
- Android: [Strg+Z in TextView](https://android.googlesource.com/platform/frameworks/base/+/f59152cf00520d1bd36949b44faca2e1fcf6d28f%5E%21), [Chromium: Rückgängig bei Tastatureingabe](https://groups.google.com/a/chromium.org/g/editing-dev/c/Rf5cK48yY3Y)
