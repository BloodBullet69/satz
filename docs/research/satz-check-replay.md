# Satz-Check (A1) als Desktop-Replay

Stand 16.12.2026. Erste Stufe: reiner Desktop-Prototyp, kein App-Code. Werkzeug `app/everyday/a1_replay.py`, Ergebnisse `app/everyday/results/satz-check/`. Alle Zahlen Stufe **R**.

## Ergebnis

**Der Abbruchpunkt ist auf dem frischen Held-out `test28a` bestanden.** Satz-Check würde in 184 von 1.644 Sätzen, die nach der Leertaste noch Fehler haben, den ganzen Satz richtig machen (5,6 je 50; Grenze: mindestens 1) und dabei 1.114 Wörter reparieren, bei 7 falsch geänderten richtigen Wörtern (doppelt gezählt 14, also 0,25 je 20 Reparaturen; Grenze: höchstens 1). A1 geht damit weiter zur nächsten Stufe (Leisten-Entwurf und Freigabe der Tastatur-UI durch den Maintainer).

| test28a, tau 12 | Sätze | mit Fehlern nach Leertaste | ganz repariert | Wörter repariert | richtige Wörter falsch geändert | falsch → anders falsch | je 50 | je 20 (doppelt) |
|---|---|---|---|---|---|---|---|---|
| alle | 2.400 | 1.644 | 184 | 1.114 | 7 | 189 | 5,60 | 0,25 |
| Deutsch (Wiki-40B) | 1.200 | 971 | 42 | 660 | 7 | 127 | 2,16 | 0,42 |
| Englisch (Chat, TM-3) | 1.200 | 673 | 142 | 454 | 0 | 62 | 10,55 | 0,00 |
| careful | 600 | 255 | 41 | 83 | 3 | 7 | 8,04 | **1,45** |
| normal | 600 | 376 | 47 | 190 | 2 | 16 | 6,25 | 0,42 |
| fast | 600 | 550 | 37 | 528 | 1 | 123 | 3,36 | 0,08 |
| one-hand | 600 | 463 | 59 | 313 | 1 | 43 | 6,37 | 0,13 |

Rechenzeit auf dem Desktop (kein Telefonwert): Satz-Check p95 200 ms je Satz, Leertaste p95 40 ms (mit Kontextmodell).

**Kosten und Grenzen, ehrlich:**
- Beim Tippertyp **careful** liegt die Gruppe über der Grenze (1,45 je 20): wenige Reparaturen, 3 falsch geänderte Wörter. Gesamt besteht der Lauf, je Typ nicht überall. Für die App heißt das: Satz-Check nur auf Antippen (so im Plan), nie automatisch.
- **Falsch → anders falsch** ist häufig (189 Wörter, 14,4 % aller 1.310 geänderten Wörter): Das Angebot ändert ein falsches Wort in ein anderes falsches. Kein neuer Schaden an richtigem Text, aber ein schlechtes Angebot.
- **Deutsch ist schwächer** (2,16 ganze Sätze je 50 gegen 10,55 im englischen Chat); lange Wikipedia-Sätze werden selten ganz richtig.
- Wiki-40B und Taskmaster haben **keine Namens-Tags**; jedes falsch geänderte Wort zählt deshalb doppelt. Auf dev (mit Tags) waren alle falsch geänderten Wörter Namen.
- Der Replay tippt alle Wörter klein. In der App kann Satz-Check mit Shift getippte Wörter (oft Namen) zusätzlich schonen; das ist nicht gemessen (T).
- Simulierte Tippspuren und Tippertypen sind Annahmen (G1); der Alltag einzelner Nutzer kann abweichen.

## Verfahren

1. Jedes Wort wird erst wie in der App an der Leertaste entschieden (`SpaceCorrection.correct` mit Tipp-Orten, Kontextmodell auf den Wörtern, die schon dastehen).
2. Am Satzende sucht eine Strahlsuche (Breite 8) den Satz mit den geringsten Kosten: je Wort Tippkosten des Touch-Decoders (`TouchDecoder.whole`, ohne Wortprior) plus λ mal die Kontextkosten der Leertasten-Entscheidung (n-Gramm-Anteil gemischt mit `context.onnx`, `SpaceCorrection.contextCosts`) **mit den eigenen Vorwörtern des Satzes**. So kann ein späteres Wort ein früheres umstimmen, was die Leertaste nicht kann.
3. Kandidaten je Wort: die 8 günstigsten Wörter des Decoders und das Wort auf dem Bildschirm. Buchstaben, die die Leertaste ersetzt hat, kommen nicht zurück. Ein unbekanntes Wort auf dem Bildschirm kostet fest `oov`.
4. Angeboten wird jedes geänderte Wort, dessen eigener Abstand (Kosten des besten Satzes mit diesem Wort zurückgesetzt, minus Kosten des besten Satzes) über τ liegt.

Parameter auf `zw-dev` gewählt (Sätze 21–80 je Sprache und Typ, λ 1,0/1,5/2,0, τ 4–14) und auf einem zweiten dev-Teil (Sätze 81–180) gegengeprüft: λ 1,5, oov 22, Strahl 8, τ 12; dev-Gegenprobe 5,54 Sätze je 50, 0,25 je 20 (Namen doppelt). Bei τ 10 lag die Gegenprobe mit 0,88 je 20 zu knapp an der Grenze, deshalb τ 12. Alle Läufe: `results/satz-check/dev-*.json`.

## Held-out test28a

Vorab reserviert und festgelegt (Parameter, Abnahme, Doppelzählung ohne Namens-Tags), dann heruntergeladen, eingefroren (Commit vor der Messung) und einmal gemessen; danach verbraucht. Quellen: Wiki-40B Deutsch validation Shard 00001-of-00002, erste 5.000 Artikel (sha256 c98cc35e…f19f, CC BY-SA 3.0, nur gezählt), Taskmaster-3 data_08 User-Turns (sha256 c2718197…e9b5, CC BY 4.0). Set `zw-test28a` (300 Sätze je Sprache, vier Tippertypen, TSI-Schreiber 09–16, sha256 d7ea4a0c…79fb5). Ergebnis `results/satz-check/test28a.json`.

## Nächste Schritte (zweite Stufe)

- Leisten-Entwurf als echte Cloud-Renders zur Auswahl; Umsetzung nur auf Antippen, Text vor dem Schreiben prüfen wie `StripOffer`, mit Rückgängig.
- Vorher auf dev: Shift-Wörter schonen, „falsch → anders falsch“ senken (etwa nur Wörter anbieten, die der Decoder selbst sicher findet), Rechenzeit auf dem Telefon messen (E).
