# Satz-Tippspuren (G1-lite) · Referenzlauf

Werkzeuge: [`tipp_zwilling.py`](../../tipp_zwilling.py) (Erzeuger), [`zwilling_replay.py`](../../zwilling_replay.py) (gepaarter Replay). Set-Manifeste: [`zwilling-sets/`](../../zwilling-sets/). Messfundament, Phase 0.

## Set zw-dev

dev-Quellen (UD German-GSD train, English-EWT train), TSI-Schreiber 01–08, je Sprache 1.000 Sätze, jeder Satz von vier Tippertypen getippt: 8.000 Satzspuren, 125.168 getippte Wörter. Nur zum Entwickeln und Abstimmen. Für jede Held-out-Messung zuerst einen neuen Namen in der Held-out-Registry reservieren und ein eigenes Set mit Schreibern 09–16 erzeugen.

| Tippertyp | Streuung | vertippte Wörter de / en | Buchstabenfehler de / en |
|---|---|---|---|
| careful | ×0,8 | 19,7 % / 16,1 % | 4,0 % / 4,1 % |
| normal (= touch_space-Panels) | ×1,0 | 35,6 % / 29,1 % | 8,2 % / 8,2 % |
| fast | ×1,6 | 74,8 % / 67,4 % | 26,5 % / 27,2 % |
| one-hand | ×1,2 + Daumenzug | 59,3 % / 51,9 % | 16,8 % / 17,3 % |

Die Tippertypen sind Annahmen (Stufe T), nicht an echten Tippern gemessen. Die TSI-Streuung ist auf der Satz-Geometrie groß; „careful“ liegt näher an üblichen Werten für Handytippen.

## Referenzlauf: 0.11.2 (10483fdc) gegen main 92b4a30

[`zw-dev-0112-vs-92b4a30.json`](zw-dev-0112-vs-92b4a30.json), beide Seiten mit Tippkoordinaten und Kontextmodell, Kontext = wahre vorherige Wörter. Stufe **R**.

- **Bestimmtheit:** 0 von 125.168 Wörtern unterschiedlich entschieden (main hat an der Leertaste nichts geändert); zugleich die Probe, dass der Harness reproduzierbar ist.
- **Falsche Ersetzungen je 1.000 richtig getippte Wörter:** Namen (PROPN, klein getippt) 28 von 5.874 = **4,77**, übrige Wörter 36 von 63.907 = **0,56**; zusammen 64 von 69.781 = 0,92. Der Gesamtwert verdeckt also die Namen, die schutzbedürftigste Gruppe; deshalb stehen beide Werte mit Nenner getrennt im Ergebnis. Namen: de 22 von 3.634, en 6 von 2.240. Groß-/Kleinschreibung allein (englisch i → I, 529 Fälle) zählt getrennt, weil das Panel klein tippt.
- **Obere 95-%-Grenzen (Wilson) sind nur beschreibend:** Sie behandeln Wörter als unabhängig. Das sind sie nicht (jeder Satz in vier Tippertyp-Varianten, Wörter eines Satzes, acht Schreiber). Keine Garantie, keine Freigabeschwelle; eine Abnahme braucht ein eigenes Held-out-Set und eine Auswertung, die diese Gruppen berücksichtigt (B1). Keine Aussage über reale Nutzer.
- **Reparaturquote vertippter Wörter:** 57–75 % je Typ und Sprache. Nach Fehlerart (nur eine Art im Wort): Nachbartaste 74 %, Dreher 68 %, Verdoppeln 53 %, Auslassen 31 %, Tipp auf Shift/Löschen 33 %, mehrere Arten 42 %.
- **Sätze:** 1.943 von 8.000 nach der Leertaste ganz richtig, 1.516 von 7.571 Sätzen mit Fehlern vollständig repariert, 64 Sätze mit mindestens einer falschen Ersetzung.
- **Zeit:** p95 der Leertasten-Entscheidung auf dem Desktop 1,3–1,7 ms je Gruppe (nur zum Vergleich der Seiten, keine Gerätezeit).

Auffällig für spätere Arbeit: Auslassen und Tipps neben die Buchstaben werden nur zu rund einem Drittel repariert, und Sätze mit Fehlern sind nur zu 20 % am Ende ganz richtig. Das ist der Raum für Satz-Check (A1) und die A4-Vorprüfung.

## Wiederholen

```
export KEYBOARD_CACHE=<Cache mit de-train.conllu, en-train.conllu, tsi/, phase2/ort/classes.jar>
python app/everyday/tipp_zwilling.py --verify zw-dev          # oder neu: --source dev --name zw-dev
python app/everyday/zwilling_replay.py --set zw-dev --baseline 10483fdc --neural app/everyday/results/zwilling/<name>.json
```

Laufzeit in der Cloud rund 8 Minuten (beide Seiten, mit Kontextmodell). `--sentences N` und `--typists` für schnelle Läufe (im Ergebnis als `partial` markiert).
