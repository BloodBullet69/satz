# Held-out test17s: Shift-Dreher (PR #259)

Einmal gemessen am 07.12.2026, danach verbraucht. Werkzeug `app/everyday/test17s_shift_swap.py`, vor dem Lauf in 437b713 festgelegt
(Panel 6.000 Fälle, SHA-256 46864024…e812). Quellen nur gezählt, nie im Repo: GermEval-2021-Testdaten (deutsche Kommentare) und
Taskmaster-3 data_02 (englische Nutzerzeilen). Je 1.500 großgeschriebene Wörter mitten im Satz, sauber und mit einem Nachbar-Dreher,
QWERTZ-Tastenmitten, neuronaler Kontext. Baseline 35046cd9 (main), Kandidat 5d48e3d (PR #259).

| | Baseline | Kandidat |
|---|---:|---:|
| Dreher richtig repariert (von 3.000) | 1.568 | 1.853 |
| davon Deutsch / Englisch | 888 / 680 | 1.062 / 791 |
| falscher Ersatz für einen Dreher | 4 | 6 (+2, Deutsch) |
| saubere Wörter verändert (von 3.000) | 4 | 4 |
| p95 Leertastenentscheidung (Einzellauf) | 1,165 ms | 1,212 ms |

Abnahme nach der Regel vom 07.12.: +285 Reparaturen, gewichtet +2 neue Fehlgriffe (saubere Großwörter und Englisch doppelt).
Grenzen 285/20 = 14,25 und 0,2 % von 6.000 = 12. **Bestanden (R).** Nach der strengen Regel ohne jede neue Falschersetzung wäre die
Änderung durchgefallen. Emulator und Telefon gesondert.
