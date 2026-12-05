"""English share of every lex.pack word, for the typing language "English only" (assets/lang.share).

lex.pack's prior is the wordfreq 3.1.1 frequency of a word summed over German and English, where the word is among the
105,000 most frequent of that language (app/engine2/pack.py). The English share of such a word is exactly its English part
of that sum. A word outside both lists (it came from the training sentences only) gets the share of its full wordfreq
frequencies, and a word wordfreq knows in neither language gets the probability "English" of a letter-trigram classifier
trained on the two top lists. Nothing here comes from a test set.

lex.pack flags a word for display with a capital from the mixed training sentences, so German nouns that are also English
words (handy, mann) carry it. For English only, a word seen at least twice mid-sentence in the English Tatoeba sentences of
app/data (training data of lex.pack, no test set) keeps its flag only when it is written with a capital there more than twice
as often as without; an unseen word keeps it (most are names, which keep their capital in English too).

Format (big endian): int n, then n bytes, one per word in lex.pack order: 0 for a share below 2^-15.9, otherwise
round(255 + 16 * log2(share)) (255 = only English, one step = 2^(1/16)); then int m and the m ids whose capital flag
English only takes away (it never adds one).
Usage: python language_share.py [lex.pack] [lang.share]   (pip install wordfreq==3.1.1 numpy)
"""
import bz2
import math
import re
import struct
import sys
from collections import Counter
from pathlib import Path

from importlib.metadata import version
from wordfreq import top_n_list, word_frequency

APP = Path(__file__).resolve().parents[1]
WORD = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)*")


def lexicon(path):
    with open(path, "rb") as f:
        n = struct.unpack(">i", f.read(4))[0]
        words, capital = [], []
        for _ in range(n):
            size, flag = struct.unpack(">H?", f.read(3))
            words.append(f.read(size).decode())
            capital.append(flag)
    return words, capital


def english_case():
    """Mid-sentence counts of every word in the English Tatoeba sentences: (with a capital, without)."""
    upper, lower = Counter(), Counter()
    for name in ("tatoeba-eng-cc0.tsv.bz2", "tatoeba-eng-sample.tsv.bz2"):
        for line in bz2.decompress((APP / "data" / name).read_bytes()).decode().splitlines():
            for part in re.split(r"[.!?]+", line.split("\t")[2]):
                tokens = WORD.findall(part)
                for w in tokens[1:]:
                    (upper if w[:1].isupper() and w[1:] == w[1:].lower() else lower if w == w.lower() else Counter())[w.lower()] += 1
    return upper, lower


def english_capital(words, capital, values):
    """Ids whose capital flag English only takes away."""
    upper, lower = english_case()
    flips = []
    for i, w in enumerate(words):
        seen = upper[w] + lower[w] >= 2
        flag = capital[i] and (not seen or upper[w] >= 2 and upper[w] > 2 * lower[w])
        if flag != capital[i]:
            flips.append(i)
    return flips


def quantize(share):
    return 0 if share < 2 ** -15.9 else max(1, min(255, round(255 + 16 * math.log2(share))))


def trigrams(word):
    w = "^" + word + "$"
    return [w[i:i + 3] for i in range(len(w) - 2)]


def classifier(top):
    """Naive Bayes over letter trigrams, each language's top list counted once per word, add-one smoothing."""
    counts = {lang: Counter(g for w in words for g in trigrams(w)) for lang, words in top.items()}
    vocab = len(set(counts["de"]) | set(counts["en"]))
    totals = {lang: sum(c.values()) for lang, c in counts.items()}

    def english(word):
        score = sum(math.log((counts["en"][g] + 1) / (totals["en"] + vocab)) - math.log((counts["de"][g] + 1) / (totals["de"] + vocab))
                    for g in trigrams(word))
        return 1 / (1 + math.exp(-max(-30.0, min(30.0, score))))
    return english


def shares(words):
    assert version("wordfreq") == "3.1.1", version("wordfreq")
    top = {lang: top_n_list(lang, 105000) for lang in ("de", "en")}
    listed = {lang: set(t) for lang, t in top.items()}
    english = classifier(top)
    out = []
    for w in words:
        de = word_frequency(w, "de") if w in listed["de"] else 0.0
        en = word_frequency(w, "en") if w in listed["en"] else 0.0
        if de + en <= 0:
            de, en = word_frequency(w, "de"), word_frequency(w, "en")
        out.append(en / (de + en) if de + en > 0 else english(w))
    return out


def main():
    pack = Path(sys.argv[1]) if len(sys.argv) > 1 else APP / "assets/lex.pack"
    target = Path(sys.argv[2]) if len(sys.argv) > 2 else APP / "assets/lang.share"
    words, capital = lexicon(pack)
    values = shares(words)
    flips = english_capital(words, capital, values)
    with open(target, "wb") as f:
        f.write(struct.pack(">i", len(words)))
        f.write(bytes(quantize(s) for s in values))
        f.write(struct.pack(">i", len(flips)))
        f.write(b"".join(struct.pack(">i", i) for i in flips))
    print("words", len(words), "english share >= .5:", sum(s >= .5 for s in values), "capital flags turned:", len(flips),
          "on:", sum(not capital[i] for i in flips))


if __name__ == "__main__":
    main()
