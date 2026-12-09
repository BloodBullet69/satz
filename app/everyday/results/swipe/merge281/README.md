# Swipe: gepaartes dev-Replay vor/nach dem Merge von #281

Frage: Ändert der Merge von main mit #281 (ß-Gewicht in `Predictor.java`, neues `lex.pack` und `lang.share`) in den Swipe-Branch die Wischerkennung?
Antwort (Stufe R, Desktop-Replay): **nein, praktisch nicht.** Auf swipe-1 dev ist ein einziger Wischer in Top-1 besser geworden, keiner schlechter. Auf swipe-5 dev gibt es weder bessere noch schlechtere Fälle. Top-3 und found sind auf beiden Splits gleich.

## Stände

| | 90996e9 (gemessener App-Stand) | 7735386 (Kopf mit #281) |
|---|---|---|
| `app/assets/lex.pack` SHA-256 | `96ef083402c4bd3d634ce1f7324913680997d755601f2cd8433957be87cfea26` | `a79c0eed6cc302a8742d9a130b6d4a0b8afb2e9f96e55cab656128ac412f85fe` |
| `app/assets/lang.share` SHA-256 | `6bd92603cb895965ff8fdf04f0cecb978d64bcfeb1e59395b2882e113f4715fd` | `7e016d241c9d76e51cd4a1d08f2ee2eb09ed1d77051ef21bdae8990a6eb8b54c` |

Die Dateien sind in git (kein LFS). In jedem Worktree stimmte `git hash-object` mit dem Blob des Commits überein.
In `app/src` unterscheidet sich zwischen den beiden Commits nur `Predictor.java`.

## Ergebnis

Nur dev-Splits. Modell: aug30mix-Emits. Standardkonstanten von SwipeWords, `--weights 1`. Gepaart wird je Wischer auf denselben Zeilen (gleiche Emits, gleiches Panel), Treffer ohne Groß-/Kleinschreibung wie in `SwipeReplay`.

| Split | n | Top-1 90996e9 | Top-1 7735386 | Top-3 (beide) | found (beide) | Top-1 besser / schlechter | Top-3 besser / schlechter |
|---|---|---|---|---|---|---|---|
| swipe-1 dev (Englisch, `--every 2`) | 26686 | 0.9188 | 0.9189 | 0.9558 | 0.9635 | 1 / 0 | 0 / 0 |
| swipe-5 dev (gemischt, Sätze) | 30353 | 0.8094 | 0.8094 | 0.8565 | 0.8739 | 0 / 0 | 0 / 0 |

Auch je Gruppe (Sprache, Layout, Tastenzahl, Satzstelle) sind alle Werte gleich. Die einzige Abweichung ist swipe-1 dev „lang en keys 4-6“: Top-1 0.8992 → 0.8993. Alle Werte stehen in `pair.json`.
Die Liste der ersten drei Lesungen unterscheidet sich auf swipe-1 dev in 1 Zeile und auf swipe-5 dev in 7 Zeilen. Davon ändert sich nur bei der einen Zeile auf swipe-1 dev der Treffer.
Der Lauf auf 90996e9 bestätigt `aug30mix/replay-swipe5dev-std-p.json` (n, Top-1, Top-3, found gleich).

Latenz (`swipe_ms`, nur die Leseschritte im Replay, die vier Läufe nacheinander auf demselben PC):

| Split | median 90996e9 | median 7735386 | p95 90996e9 | p95 7735386 |
|---|---|---|---|---|
| swipe-1 dev | 0.332 | 0.322 | 1.408 | 1.304 |
| swipe-5 dev | 0.366 | 0.342 | 2.772 | 2.114 |

Die Latenz wurde je Stand nur einmal gemessen. Die Unterschiede bei p95 liegen im Rauschen solcher Einzelläufe und belegen keine Verbesserung.

## Abweichung vom Ablauf

`app/swipe/replay.py` von 90996e9 kompiliert nicht: In `CLASSES` fehlen `ShiftGate`/`ShiftGateContext` (`SpaceCorrection` braucht sie). Behoben wurde das in 586e7a9, also nach 90996e9.
Deshalb lief **in beiden Worktrees das `replay.py` von 7735386**. Dessen einziger Unterschied ist diese eine Zeile.
App-Code (`app/src`), Assets und `SwipeReplay.java` stammen in jedem Worktree aus seinem Commit. Das Feld `commit` in `replay-*-90996e9.json` nennt 90996e9. Der Worktree hatte dabei nur die eine geänderte Werkzeugdatei.

Zuerst liefen die Replays paarweise parallel, mit denselben Trefferwerten. Wegen der Latenz wurden alle vier danach noch einmal nacheinander gerechnet. Die Dateien hier stammen aus diesem zweiten Lauf.

## Befehle

Je Worktree (`<wt>` = Worktree des Commits, `<runs>` = Ordner mit den aug30mix-Emits, `<packed>` = gepackte Splits), Umgebung `KEYBOARD_CACHE=<cache>`, Arbeitsordner `<wt>`:

```
python -X utf8 app/swipe/replay.py <runs>/aug30mix swipe-1-dev <packed> replay-dev-<commit>.json --every 2 --weights 1 --show <außerhalb>/show-dev-<commit>.tsv
python -X utf8 app/swipe/replay.py <runs>/aug30mix swipe-5-dev <packed> replay-swipe5dev-<commit>.json --sentences swipe-5-swipe5 --weights 1 --show <außerhalb>/show-swipe5dev-<commit>.tsv
```

Die `--show`-Dateien enthalten Wörter. Sie liegen nur außerhalb des Repositorys und dienen nur der Paarung je Wischer. `--show` ändert die Zählung nicht.
Zur Paarung wurde je Zeile verglichen, ob das gemeinte Wort an erster Stelle bzw. unter den ersten drei steht. Die Summe für Top-1 stimmt mit dem JSON überein.
