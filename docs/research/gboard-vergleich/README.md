# Gboard comparison set gbv1

The frozen test set and tools behind [the Gboard comparison](../gboard-vergleich-0.7.0.md) (in German). The set is used only to compare keyboards, never to tune thresholds or ranking.

| Path | Contents |
| --- | --- |
| `gbv1.jsonl` | 1,274 test words with sentence context, typed taps and source (SHA-256 `e21253b8b8fd9b84c2cacb0e17c7321c60dd714863476cd6ec52a7a13a46f6e3`) |
| `fetch_wikinews.py`, `gen_set.py` | How the set was built |
| `harness/` | The emulator app that typed the set into both keyboards |
| `results/` | Summaries and raw strips per run |
| `analyze.py`, `run.sh` | Evaluation |

## Sources and licenses

- **Wikinews.** The sentence contexts and target words of the items whose `source` names a page (groups `korrekt`, `tippfehler` and `dreher`), and the same sentences quoted in `results/raw/`, are taken from articles of [German Wikinews](https://de.wikinews.org/) and [English Wikinews](https://en.wikinews.org/), retrieved on 30 November 2026. Each item names the article's page ID, revision and title under `source`, so the authors can be found in that revision's history. The text is licensed under [Creative Commons Attribution 2.5](https://creativecommons.org/licenses/by/2.5/) by the Wikinews contributors. It was split into words and combined with simulated taps; it is not part of the Satz app.
- **Synthetic items** (`source` is `synthetic`: names, English words in German sentences, chat spellings) were written for this set in `gen_set.py`.
- **Gboard** is a trademark of Google LLC. Satz is not affiliated with Google. The raw results contain the suggestions Gboard showed during the test runs.
