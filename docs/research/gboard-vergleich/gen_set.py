"""Build the frozen Gboard comparison set "gbv1" (Wikinews DE/EN sentences plus synthetic names and chat words).

Each item is a sentence context and one target word, typed as taps: key plus offset in key widths (dx) and
row heights (dy). Both keyboards get the same offsets on their own key geometry. The typist model is a 2-D
Gaussian around the key centre (sigma 0.28 key widths, 0.22 row heights), kept inside the letter block so a
tap never lands on Shift, Delete, the space row or the strip.

Groups:
  tippfehler  real word, at least one tap lands on a wrong key under the nominal layout
  korrekt     real word, every tap lands on its own key (false replacements of valid words)
  dreher      real word with two neighbouring letters swapped, every tap on its key
  namen       synthetic first and last names in short carrier sentences, every tap on its key
  englisch    English words in German carrier sentences, every tap on its key
  slang       chat spellings and short forms, every tap on its key
Words with ä/ö/ü are typed with the base vowel (neither keyboard has umlaut keys by default); words with ß
are skipped. A capital first letter is typed with Shift.

usage: python gen_set.py wikinews-raw.json gbv1.jsonl
"""
import hashlib, json, math, random, re, sys

SEED = "gbv1-2026-11-30"
SIGMA_X, SIGMA_Y = 0.28, 0.22
ROWS = ["qwertzuiop", "asdfghjkl", "yxcvbnm"]
ROW_X0 = [0.5, 1.0, 2.0]                         # key centre of the first key, in key widths
ROW_X_RANGE = [(0.06, 9.94), (0.55, 9.45), (1.52, 8.48)]   # letter area of each row
BASE = {"ä": "a", "ö": "o", "ü": "u"}
WORD = re.compile(r"^[A-Za-zÄÖÜäöü]+$")
STOP_SECTIONS = {"quellen", "sources", "related news", "themenverwandte artikel", "external links", "weblinks",
                 "sister links", "see also", "siehe auch", "interviews", "references"}

def centre(ch):
    for r, row in enumerate(ROWS):
        if ch in row: return ROW_X0[r] + row.index(ch), float(r)
    raise KeyError(ch)

def landing(x, y):
    r = int(round(y)); row = ROWS[r]
    i = int(round(x - ROW_X0[r])); i = max(0, min(len(row) - 1, i))
    return row[i]

def tap(rng, ch, clean):
    """One tap aimed at ch. clean=True: resample until it lands on ch. Returns (dx, dy, landed)."""
    cx, cy = centre(ch)
    for _ in range(200):
        x = cx + rng.gauss(0, SIGMA_X); y = cy + rng.gauss(0, SIGMA_Y)
        y = min(max(y, -0.49), 2.49); r = int(round(y))
        lo, hi = ROW_X_RANGE[r]; x = min(max(x, lo), hi)
        hit = landing(x, y)
        if not clean or hit == ch: return round(x - cx, 3), round(y - cy, 3), hit
    return 0.0, 0.0, ch

def taps_for(rng, word, mode):
    """mode: 'typo' (at least one wrong key) or 'clean'."""
    letters = [BASE.get(c, c) for c in word.lower()]
    for _ in range(500):
        seq = [tap(rng, c, mode == "clean") for c in letters]
        wrong = sum(1 for (dx, dy, hit), c in zip(seq, letters) if hit != c)
        if mode == "clean" or wrong >= 1:
            taps = ([["Shift", 0, 0]] if word[0].isupper() else []) + [[c, dx, dy] for (dx, dy, hit), c in zip(seq, letters)]
            return taps, "".join(hit for dx, dy, hit in seq), wrong
    raise RuntimeError(word)

def sentences(article, lang):
    out = []
    for line in article["extract"].split("\n"):
        line = re.sub(r"\s+", " ", line).strip()
        if line.lower().strip("= ") in STOP_SECTIONS: break
        if len(line.split()) < 6: continue
        line = re.sub(r"^[^.–\n]{0,60}, \d{1,2}\.\d{1,2}\.\d{2,4} [–-] ", "", line)   # German dateline
        for s in re.split(r"(?<=[.!?])\s+(?=[A-ZÄÖÜ„\"])", line):
            words = s.split()
            if 6 <= len(words) <= 30 and not re.search(r"https?:|@|\d{4,}", s): out.append(s)
    return out

def candidates(sentence):
    """(context, word) for every plain word after the first."""
    res = []
    for m in re.finditer(r"\S+", sentence):
        w = m.group(0)
        if m.start() == 0 or not WORD.match(w) or "ß" in w or not 2 <= len(w) <= 14: continue
        if len(w) > 1 and w.isupper(): continue
        res.append((sentence[:m.start()], w))
    return res

NAMES = """Lena Jonas Merle Finn Jannik Ole Wiebke Hauke Smilla Kjell Lasse Mats Thore Femke Ronja Jule Malte Tjark
Ilka Benno Svea Nevio Elif Yusuf Aylin Kaan Zeynep Mehmet Dragan Milena Bogdan Tomasz Oksana Ingrid Siobhan Niamh
Declan Aoife Rhys Gwen Callum Hamish Isla Quentin Margot Ximena Joaquin Priya Arjun Kavya Hiroshi Yuki Kofi Amara
Chidi Tunde Schulte Brinkmann Kowalski Okafor Nakamura Lindqvist Haverkamp Vogelsang Uhlenbrock Featherstone
Abernathy Pemberton Thistlewood Kowalczyk Yilmaz Demir Brockhaus Lohmeyer Wendland Quandt""".split()
NAME_CTX = {"de": ["Morgen treffe ich ", "Hast du schon mit ", "Gestern hat mir ", "Die Nachricht kam von ",
                   "Wir fahren am Wochenende zu ", "Das Geschenk ist für ", "Ich habe gerade mit ", "Frag doch mal "],
            "en": ["I talked to ", "Tomorrow I will meet ", "This message is from ", "Can you ask ",
                   "We are visiting ", "The book was written by ", "Say hi to ", "I just saw "]}
ENGLISH = """meeting deadline feedback update weekend download shopping sorry nice cool anyway basically awesome
literally whatever challenge workflow lunch party happy thanks cheers team call link chat post story cloud backup
login password browser laptop gaming streaming podcast playlist feature release bug fix review sprint standup
outfit workout fitness recipe delivery tracking booking highlight lifestyle mindset skills random cringe""".split()
ENGLISH_CTX = ["Ich muss noch das ", "Heute Abend gibt es ein ", "Er schrieb nur ", "Das ist wirklich ",
               "Wir brauchen dringend ein ", "Danach kam noch ", "Sie meinte nur ", "Schick mir bitte das "]
SLANG = {"de": ("hab grad nen gehts isses vllt jaaa neee sooo hahaha oki hdl bissl nix jo naja mega krass digga "
                "ne").split(),
         "en": "gonna wanna kinda lol omg btw yeah nope sooo haha ya tho cuz idk ty pls thx yay hmm gotta".split()}
SLANG_CTX = {"de": ["Alles klar, ", "Ok ", "Ja ", "Bis gleich, ", "Na ", "Also "],
             "en": ["ok ", "lol ", "haha ", "yeah ", "well ", "so "]}

def swap(rng, w):
    idx = [i for i in range(1, len(w) - 1) if w[i] != w[i + 1] and w[i].islower() and w[i + 1].islower()]
    if len(w) < 4 or not idx: return None
    i = rng.choice(idx); return w[:i] + w[i + 1] + w[i] + w[i + 2:]

def main():
    raw = json.load(open(sys.argv[1], encoding="utf-8")); out = sys.argv[2]
    rng = random.Random(SEED); items = []
    def add(group, lang, context, target, mode, source, typed_word=None):
        taps, landed, wrong = taps_for(rng, typed_word or target, mode)
        items.append({"group": group, "lang": lang, "context": context, "target": target,
                      "typedWord": typed_word or target, "landed": landed, "wrongKeys": wrong,
                      "umlaut": any(c in "äöüÄÖÜ" for c in target), "taps": taps, "source": source})
    for lang in ("de", "en"):
        pool = []
        for a in raw[lang]:
            for s in sentences(a, lang):
                c = candidates(s)
                if c: pool.append((a, s, c))
        rng.shuffle(pool)
        plan = [("tippfehler", 300), ("korrekt", 200), ("dreher", 50)]
        k = 0
        for group, n in plan:
            made = 0
            while made < n:
                a, s, c = pool[k]; k += 1
                ctx, w = rng.choice(c)
                src = {"pageid": a["pageid"], "revid": a["revid"], "title": a["title"]}
                if group == "dreher":
                    t = swap(rng, w)
                    if not t: continue
                    add(group, lang, ctx, w, "clean", src, t)
                else:
                    add(group, lang, ctx, w, "typo" if group == "tippfehler" else "clean", src)
                made += 1
        print(lang, "sentences", len(pool), "used", k, file=sys.stderr)
    names = NAMES[:]; rng.shuffle(names)
    for i, n in enumerate(names):
        lang = "de" if i % 2 == 0 else "en"
        add("namen", lang, rng.choice(NAME_CTX[lang]), n, "clean", "synthetic")
    for w in ENGLISH: add("englisch", "de", rng.choice(ENGLISH_CTX), w, "clean", "synthetic")
    for lang in ("de", "en"):
        for w in SLANG[lang]: add("slang", lang, rng.choice(SLANG_CTX[lang]), w, "clean", "synthetic")
    rng.shuffle(items)
    for i, it in enumerate(items): it["id"] = "gbv1-%04d" % i
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        for it in items: f.write(json.dumps({"id": it.pop("id"), **it}, ensure_ascii=False) + "\n")
    h = hashlib.sha256(open(out, "rb").read()).hexdigest()
    print(len(items), "items sha256", h, file=sys.stderr)

if __name__ == "__main__":
    main()
