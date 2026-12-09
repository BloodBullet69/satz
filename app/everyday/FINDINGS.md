# Satz Keyboard 0.8.12: benchmarks

Measured on 7 December 2026 with the replay script `context_bench.py` in this folder. It runs on a desktop JVM against the real prediction code and the shipped models, with no phone or emulator. [Reproduce](#reproduce) · [Raw results](results/benchmarks-0.8.12/)

## What is measured

The suggestion strip: how often the word being typed is among the three suggestions, before the first letter and after each letter. The words are running text from public sources, typed as touch points with real human tap offsets from a public touch dataset. Nobody typed these words on a phone, and there are no usefulness ratings.

**Panel `dev8`**: German (UD German-GSD train), English (UD English-EWT train) and German chat with English switches (Denglisch corpus), about 3,000 running words per panel. The "loose taps" rows repeat the same words with larger tap scatter. A hit means the target is among the three suggestions. Each cell shows hits / cases. The panel hash is `0b748eee…a64`. This is a development panel, used while the strip was built, so treat it as a general picture and not as an independent test.

## Results

| Panel | Next word in top 3 before typing | Target in top 3 after 2 letters | Clean word in top 3 at the end | Damaged word in top 3 at the end | Damaged word, first slot right at the end |
|---|---:|---:|---:|---:|---:|
| German | 431 / 2,825 (15 %) | 1,164 / 2,750 (42 %) | 1,850 / 1,939 (95 %) | 871 / 1,072 (81 %) | 682 / 1,072 (64 %) |
| English | 762 / 2,807 (27 %) | 1,327 / 2,335 (57 %) | 2,101 / 2,124 (99 %) | 807 / 881 (92 %) | 578 / 881 (66 %) |
| Chat (German with English switches) | 638 / 2,829 (23 %) | 1,422 / 2,569 (55 %) | 2,002 / 2,036 (98 %) | 884 / 984 (90 %) | 670 / 984 (68 %) |
| German, loose taps | – | 982 / 2,750 (36 %) | 767 / 788 (97 %) | 1,784 / 2,223 (80 %) | 1,237 / 2,223 (56 %) |
| English, loose taps | – | 1,133 / 2,334 (49 %) | 1,043 / 1,055 (99 %) | 1,711 / 1,941 (88 %) | 1,070 / 1,941 (55 %) |
| Chat, loose taps | – | 1,209 / 2,567 (47 %) | 934 / 942 (99 %) | 1,790 / 2,070 (86 %) | 1,195 / 2,070 (58 %) |

- **Before typing**, the next word is in the top 3 in 15 % (German), 27 % (English) and 23 % (chat) of cases.
- **After two letters**, 42 % to 57 % of targets are in the top 3 with normal taps and 36 % to 49 % with loose taps.
- **After the last letter**, 95 % to 99 % of correctly typed words are in the top 3. For words with a typing slip the figure is 80 % to 92 %, and the right word is in the first slot in 55 % to 68 % of those cases.
- **Letters saved** when the first correct suggestion is taken with one tap: German 4,910 of 17,921 letters, English 4,528 of 13,002, chat 5,188 of 15,395. With loose taps: 4,322, 4,116 and 4,713.
- **Speed** on the desktop JVM (not on a phone): the 95th-percentile time per tap is 1.7 to 1.8 ms, and building the suggestions before the first letter takes 1.1 to 1.4 ms.

## Limits

- Only the suggestion strip is measured here. The Space key correction, false replacements, dictation, battery and speed on real phones are not part of this benchmark.
- The panel is synthetic typing from public texts. Results on real writing, other layouts and other phones will differ.
- One run per cell, no repeats.

## Reproduce

Needs Python 3, a JDK 17, and the cache described in the script (public treebanks, Denglisch corpus, touch data, ONNX Runtime). Run from `app/everyday` with `KEYBOARD_CACHE` pointing to the cache:

~~~
python3 context_bench.py --split dev8 --baseline bc14854 --variant v0.8.12 \
  results/benchmarks-0.8.12/context-dev8-0.7.0-to-0.8.12.json
~~~

The script needs a baseline commit to compare against; the figures above are the `candidate` values of the variant `v0.8.12`, the working tree at the commit of this report. The script writes only counts, no typed or target text.
