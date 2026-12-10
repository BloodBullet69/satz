# Wischspur (PR #344) · Emulatorprüfung

Build: Gerätetest-Build von `a26f0fe`, Versionsname 0.9.4, Zertifikat SHA-256 `052c9c04…d78f` (gleich wie die Releases). Installiert als Update über die vorhandene Installation, App-Daten vorher gesichert und danach wiederhergestellt.

Geräte (Nachweisstufe **E**):
- Telefon: Android 16 (API 36), 1080×2400, Systemsprache Englisch. Nicht das große Android-17-AVD: Dort bricht `system_server` bei jedem App-Wechsel ab (#205), und diese Prüfung wechselt zwischen Einstellungen und Textfeld.
- Tablet: Android 16 (API 36), 2560×1600 quer. Android-Animationen sind dort aus (Skalierung 0).

Gewischt wurde über gRPC-Berührungen des Emulators, durch die Tastenmitten, etwa 15 ms pro Punkt. Die Bilder entstanden während des Wischens.

| Punkt | Ergebnis |
|---|---|
| a) `VERIFY.ps1 -Checks settings,typing` | bestanden: settings 37/37, typing 34/34 (`verify-settings.json`, `verify-typing.json`) |
| b) Design: Zeile „Swipe trail“ unter „Character“ | bestanden (`design-zeile.png`); dieselbe Zeile steht auch unter „Keys and appearance“ |
| b) Jede Form antippen (Schweif, Faden, Pixel, Tinte, Tastenleuchten, Aus) | bestanden: kein Absturz, die Vorschau spielt nach jedem Wechsel die Demo, bei „Aus“ keine Spur (`sheet-formen.png`) |
| b) Stärke → Voll, Dauer → Lang, Farbe → Grau | bestanden: Werte gespeichert, kräftige graue Spur in der Vorschau, 1 s nach dem Loslassen verschwunden (Lang = 900 ms beim Schweif) (`sheet-regler.png`) |
| b) „…zurücksetzen“ | bestanden: Stärke, Dauer, Breite und Farbe entfernt, Form bleibt, Zeile verschwindet (`zurueckgesetzt.png`) |
| c) „hallo“ wischen im Textfeld: Schweif, Pixel, Tastenleuchten | bestanden: jeweils „Hallo “ geschrieben, Spur sichtbar (`sheet-wischen-telefon.png`) |
| c) „hallo“ mit „Aus“ | bestanden: „Hallo “ geschrieben, keine Spur |
| c) logcat (Crash-Puffer) | keine Einträge für ink.satz |
| d) Tablet quer, geteilte Tastatur (Einstellung) | bestanden: Tastatur geteilt, „Hallo“ getippt; Wischen zeichnet keine Spur und schreibt nichts, kein Absturz (`sheet-tablet-geteilt.png`) |
| d) Tablet quer, ungeteilt, Schweif | bestanden: „Hallo “ geschrieben, Spur sichtbar (`sheet-tablet-ungeteilt.png`). Weil die Animationen dort aus sind, bleibt der ganze Weg als ruhige Spur stehen, wie vorgesehen. |

## Befund (klein, kein Blocker)

Auf der Seite „Wischspur“ ändert eine senkrechte Wischgeste zum Scrollen, die auf einem Regler beginnt, dessen Wert auf die Berührungsstelle (z. B. Dauer Lang → Kurz), und die Seite scrollt nicht. Verursacht wird das vom Regler `Kit.Stepper`, der beim Aufsetzen sofort `requestDisallowInterceptTouchEvent` aufruft. Er ist nicht neu: Die Seite „Charakter“ auf main nutzt ihn auch. Auf der Wischspur-Seite stehen aber drei Regler untereinander und belegen fast den ganzen Bildschirm, deshalb passiert es hier im Alltag leicht. Vorschlag: Der Regler übernimmt eine Geste erst, wenn sie eher waagerecht als senkrecht läuft, sonst gibt er sie an die Seite zum Scrollen weiter.

Nicht geprüft: Telefon des Maintainers (G), Formen Faden und Tinte im echten Textfeld (nur in der Vorschau), die Breite-Stufen im Einzelnen, Wischen mit zwei Fingern zum Teilen (geteilt wurde über die Einstellung).

**Behoben im selben PR (R):** `Kit.Stepper` übernimmt eine Geste erst, wenn sie die Tippschwelle seitlich überschreitet; eine senkrechte Geste lässt er der Seite, ein Antippen wählt weiter. Neue Prüfung `CheckCharakter.stepperLeavesVerticalSwipesToThePage` (auf dem alten Stand rot), `stepperReportsWhenTheDragEnds` weiter grün, CheckCharakter 8/8. Auf dem Emulator nicht erneut geprüft (U).
