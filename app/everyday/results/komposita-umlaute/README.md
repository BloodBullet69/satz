# Komposita-Umlaute (COMPOUND_UMLAUT)

Bericht: [docs/research/komposita-umlaute.md](../../../../docs/research/komposita-umlaute.md). Baseline main a7fa735, Kandidat e62f2a1, R.

- `dev8.json`: Panel aus PR #260 (SHA-256 c72df791…), Entwicklung.
- `devu.json`: UD German-GSD train, unbekannte großgeschriebene Wörter, Entwicklung.
- `dev-shift-tsi.json`: touch_space `--split shift` (dev, TSI-Streuung), Entwicklung.
- `gbv2-baseline.json`, `gbv2-candidate.json`: gbv2 (nur Vergleich).
- `latency-devu.json`: 5 Läufe je Seite, Median der p95.
- `test18s.json`: frisches Held-out, einmal gemessen, danach verbraucht.

Wiederholen: `KEYBOARD_CACHE=… python3 app/everyday/compound_umlaut_java.py --split dev8|devu|test18s --baseline a7fa735 --freeze`, dann mit `--sha256 HASH --out DATEI`.
