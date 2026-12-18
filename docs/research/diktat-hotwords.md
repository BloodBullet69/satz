# Diktat: Namen per Hotword-Liste (Plan D1, Machbarkeit)

Stand 16.12.2026. Desktop-Skript, ob Hotwords mit Satz' Diktatmodell gehen, was sie kosten und ob sie normalen Text verschlechtern. Keine App-Änderung.

## Aufbau

- Modell: genau die Dateien, die die App importiert (`satz-voice-parakeet-v3.zip`, Parakeet TDT 0.6B v3, INT8-Export von sherpa-onnx), sherpa-onnx **2.0.3** (Version der App), 2 Threads, Desktop-CPU.
- Varianten auf denselben Aufnahmen: `greedy_search` (heute in `SpeechService`), `modified_beam_search` (4 Pfade) ohne Liste, `modified_beam_search` mit Liste von 206 Hotwords (60 Zielnamen und Ablenker, Zahl laut Ergebnis-JSON; 4 türkische Namen mit ı/ş/ğ ließen sich nicht in Modell-Token zerlegen). Hotword-Stärke 1,5 und 1,0.
- Aufnahmen synthetisch: Piper-Stimmen (thorsten DE, lessac EN) sprechen 60 Sätze mit Namen und 20 Kontrollsätze ohne Namen je Sprache (160 Aufnahmen). Die Sätze stehen im Skript.
- Werkzeug: `app/everyday/d1_hotwords.py` (gelaufene Fassung = `0d0fc40:app/everyday/d1_hotwords.py`; die Ergebnis-JSONs nennen irrtümlich e54e599, wo das Skript gelöscht war) (einmal `--synth` mit sherpa-onnx 1.12.x, weil 2.0.3 Piper-Stimmen ohne Lexikon nicht mehr spricht; dann Messung mit 2.0.3). Ergebnisse: `app/everyday/results/d1-hotwords/s15.json`, `s10.json`.

## Ergebnis (R, synthetische Stimmen, n klein)

| Variante (Stärke 1,5) | Namen richtig DE | Namen richtig EN | WER Kontrolle DE / EN | Zeit je Satz p50 / p95 | Text verloren |
|---|---|---|---|---|---|
| greedy (heute) | 15 / 60 | 9 / 60 | 2,2 % / 0 % | ~200 / 270 ms | 0 / 160 |
| beam ohne Liste | 15 / 60 | 9 / 60 | 2,2 % / 0 % | ~235 / 340 ms | **2 / 160** |
| beam mit Liste | 20 / 60 | 15 / 60 | 2,2 % / 0 % | ~250 / 360 ms | **2 / 160** |

Mit Stärke 1,0: Namen 16 und 14 von 60, sonst gleich, ebenfalls 2 Aufnahmen mit Textverlust.

- **Hotwords wirken:** +5 (DE) und +6 (EN) richtig erkannte Namen von je 60, Kontrollsätze unverändert. Häufig wird der Name nur näher getroffen, nicht ganz richtig. Wortfehler insgesamt bei Stärke 1,5: 151 → 147 von 1.079 Referenzwörtern; bei 1,0: 151 → 152.
- **Zeit:** beam mit Liste kostet rund +25 bis +40 % gegenüber greedy. Das liegt zwischen dem Ziel (höchstens +20 %) und dem Abbruchpunkt (+50 %).
- **Textverlust (entscheidend):** `modified_beam_search` verliert mit diesem TDT-Modell in 2 von 160 Aufnahmen ganze Satzteile oder alles, **auch ohne Liste**: „Schick die Unterlagen an Nakamura, sie wartet darauf.“ → „Sie wartet darauf.“; „Ximena is coming over for dinner tonight.“ → leer. Greedy verliert keinen vergleichbaren Satzteil (im ersten Beispiel fehlt dort ein einzelnes Wort). Es sind dieselben 2 Aufnahmen mit und ohne Liste, also keine vier unabhängigen Ausfälle. Der Verlust kommt damit vom Beam-Decoding in dieser Kombination (sherpa-onnx 2.0.3, dieser TDT-Export), nicht von den Hotwords; ein allgemeiner Fehler von sherpa-onnx ist damit nicht belegt (Review auf PR #575).

## Entscheidung

**D1 ruht** (Abbruchpunkt aus der Messung). Textverlust verletzt die oberste Produktpriorität; ein Diktat darf nie still Sätze weglassen. Confidence für „nicht einbauen in dieser Form“: hoch (über 90 %), weil der Verlust schon ohne Liste auftritt und greedy auf denselben Aufnahmen nie verliert. Unsicher ist nur die Häufigkeit (2 von 160, synthetische Stimmen).

Wieder aufnehmen, wenn eines davon eintritt:
- eine neuere sherpa-onnx-Version behebt das Beam-Decoding für TDT (gleiches Skript, neue Version, Spalte „Text verloren“ muss 0 sein);
- D4 (Diktatmodell-Vergleich) bringt ein Modell, dessen Beam-Decoding nicht verliert;
- ein Ansatz ohne Beam: z. B. Namen nach der Erkennung gegen die Liste abgleichen (nur Vorschlag, nie automatisch). Das wäre ein neues Vorhaben mit eigener Messung.

Nicht geprüft: echte Stimmen, Geräusche, lange Aufnahmen (in der App in Abschnitten), Telefon-Latenz.
