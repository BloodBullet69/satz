# Swipe: ß-Lesungen in englischen Sätzen (Issue #285)

Frage: Warum stehen beim Wischen in englischen Sätzen Wörter mit ß in der Leiste, und lässt sich das ohne Verlust abstellen?
Antwort (Stufe R, Desktop-Replay, nur dev-Splits): **ja.** Mit der gewählten Regel (Fassung C) fällt die Zahl englischer Wischer mit einer ß-Lesung unter den ersten drei auf swipe-1 dev von 101 auf 21, keine ß-Lesung steht mehr an erster Stelle (vorher 3). Top-1 gepaart +3 / −1, Top-3 +3 / 0. Auf swipe-5 dev Top-1 +1 / 0, Top-3 +1 / 0.

## Ursache

`lang.share` kommt aus wordfreq, das ß als ss schreibt. Rund 100 der 1.669 ß-Wörter im Lexikon erben dadurch den Englisch-Anteil ihrer ss-Schreibung: „aß“ 0,88 wie „ass“, „miß“ 0,92, „paß“ 0,77, „groß“ 0 aber „gross“ 0,55. `SwipeWords.LANGUAGE` hielt „aß“ deshalb für englisch (76 der 101 Fälle: „as“ mit „aß“ an dritter Stelle). Zweitens: Wo die Sätze ein Wort fast nur mit ß schreiben, steht beim Wischen nur die ß-Form (`twin`, z. B. „groß“ für „gross“). In einem englischen Satz schrieb ein Wischer über „gross“ deshalb „groß“.

## Regel (`SwipeWords`)

1. Ein Lexikonwort mit ß hat beim Wischen den Englisch-Anteil 0, auch für die Sprache der Wörter davor.
2. In einem englischen Satz (Englisch-Anteil der Wörter davor über `EXTRA_ENGLISH` 0,5, dieselbe Grenze wie für die Zusatzwörter aus #284) nimmt kein Wort mit ß teil. Steht es zugleich für seine ss-Schreibung, die beim Wischen verborgen ist („groß“/„gross“), gilt dort die ss-Schreibung mit deren Englisch-Anteil.

Ohne Wörter davor (Satzanfang, Englisch-Anteil 0,5) bleibt alles wie bisher. `lex.pack`, `lang.share` und `Predictor` sind unverändert; nur das Wischen ist betroffen.

## Läufe (alle gemeldet)

Gleicher Stand für alle: Code von main ddb8173 (`SwipeWords` unverändert bis zum Fix; das Feld `commit` nennt 2a4af6e, den ersten Commit dieses Branches, der nur `SatzIME` und `TypingTest` ändert), Fix-Läufe aus dem Arbeitsbaum. Modell aug30mix-Emits, `--weights 1`, Zusatzwörter wie in der App (`--extra app/assets/swipe-extra.txt,1.5,0.01,6`), swipe-1 dev mit `--every 2` (n 26.686), swipe-5 dev mit `--sentences swipe-5-swipe5` (n 30.353). Gepaart je Wischer mit `pair_show.py` auf den `--show`-Dateien (liegen außerhalb des Repositorys).

| Fassung | Datei | swipe-1 dev Top-1 / Top-3 | gepaart Top-1 +/−, Top-3 +/− | ß in Top-3 (Top-1) | swipe-5 dev Top-1 / Top-3 | gepaart Top-1 +/−, Top-3 +/− |
|---|---|---|---|---|---|---|
| Basis | `replay-*-base.json` | 0,9190 / 0,9560 | | 101 (3) | 0,8113 / 0,8591 | |
| A: nur Regel 1 | `replay-*-variante-a.json` | 0,9190 / 0,9560 | 0/0, 0/0 | 39 (3) | 0,8113 / 0,8591 | 0/0, 0/0 |
| B: Regel 1, ß-Wörter in englischen Sätzen ganz raus | `replay-*-variante-b.json` | 0,9190 / 0,9560 | 0/0, 0/0 | 21 (0) | 0,8114 / 0,8592 | +1/0, +5/0 |
| **C: Regel 1 und 2 (gewählt)** | `replay-*-fix.json` | 0,9191 / 0,9562 | +3/−1, +3/0 | 21 (0) | 0,8114 / 0,8591 | +1/0, +1/0 |

C statt B: B nimmt in englischen Sätzen auch die verborgene ss-Schreibung mit weg („gross“, „miss“, „pass“, „stress“ wären dort nicht mehr zu wischen). Der eine schlechtere Fall in C ist „groups“, das jetzt hinter „gross“ steht. Die übrigen 21 ß-Lesungen auf swipe-1 dev stehen am Satzanfang ohne Wörter davor (dort weiß Satz die Sprache nicht).

Latenz (`swipe_ms`, je ein Lauf): swipe-1 dev median 0,436 → 0,451 ms, p95 0,965 → 1,000 ms; swipe-5 dev median 0,492 → 0,483 ms, p95 1,928 → 1,936 ms. Unterschiede im Rauschen von Einzelläufen.

Weitere Prüfungen: `CheckSwipe` 16/16 (Robolectric, R). Stichprobe mit sauberen Linien (`-Dcheck.words`, QWERTZ): „this is so gross“ schrieb vorher „groß“, jetzt „gross“; „das ist so gross“ schreibt weiter „groß“; „er ass das“ schreibt jetzt „aß“ (vorher „as“).
