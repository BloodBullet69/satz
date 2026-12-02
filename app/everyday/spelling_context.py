"""Compare a bounded previous-word likelihood against the production spelling prior."""
import hashlib
import json
import re
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "engine2"))
from corpus import LAB, WORD
from evaluate import Pack

ALPHABET = "abcdefghijklmnopqrstuvwxyzäöüß"

def edits(word, german):
    rows = ["qwertzuiop", "asdfghjkl", "yxcvbnm"] if german else ["qwertyuiop", "asdfghjkl", "zxcvbnm"]
    for i, char in enumerate(word):
        left, right = word[:i], word[i+1:]
        if right and char != right[0]:
            yield left + right[0] + char + right[1:], 1
        if i:
            yield left + right, 1 if char == word[i-1] else .26
            for added in ALPHABET:
                yield left + added + char + right, .4
        for r, row in enumerate(rows):
            if char not in row:
                continue
            col = row.index(char)
            for other in rows[max(0,r-1):r+2]:
                for neighbor in other[max(0,col-1):col+2]:
                    if char != neighbor:
                        yield left + neighbor + right, .65

def rank(pack, typed, german, successors, ceilings):
    if len(typed) < 4 or typed in pack.ids:
        return [None] * len(ceilings)
    weights = {}
    for word, weight in edits(typed, german):
        idx = pack.ids.get(word)
        if idx is not None:
            weights[idx] = max(weight, weights.get(idx, 0))
    result = []
    for ceiling in ceilings:
        scores = []
        for idx, weight in weights.items():
            prior = float(pack.prior[idx])
            # Limit the multiplier so a plausible typo after a switch can still win.
            score = weight * (prior + min(prior * (ceiling - 1), .10 * successors.get(idx, 0)))
            scores.append((score, idx))
        scores.sort(reverse=True)
        if scores and scores[0][0] >= .000012 and (len(scores)==1 or scores[0][0]>=6*scores[1][0]):
            result.append(pack.words[scores[0][1]])
        else:
            result.append(None)
    return result

def trial(pack, cases, ceilings):
    out = defaultdict(lambda: {str(c): [0,0,0,0,0] for c in ceilings})
    for group, history, target in cases:
        if not re.fullmatch("[a-zäöüß]{4,24}", target):
            continue
        german = group in ("chat-de","de","de-en")
        prev = WORD.findall(re.split("[.!?\n]",history.lower())[-1])
        context = pack.rows.get(pack.ids.get(prev[-1], -1)) if prev else None
        successors = {}
        if context:
            _, start, end = context
            successors = dict(zip(pack.edge[start:end].tolist(),pack.mass[start:end].tolist()))
        mid = 1 + int.from_bytes(hashlib.sha256(history.encode()).digest()[:4],"big") % (len(target)-2)
        rows = "qwertzuiopasdfghjklyxcvbnm" if german else "qwertyuiopasdfghjklzxcvbnm"
        pos = rows.find(target[-1])
        damaged = {target[:mid]+target[mid+1]+target[mid]+target[mid+2:],target[:mid]+target[mid+1:],
                   target[:mid]+target[mid]+target[mid:], target[:-1]+rows[pos-1 if pos+1==len(rows) else pos+1] if pos>=0 else target}
        for typed in [target, *sorted(damaged-{target})]:
            for c, fixed in zip(ceilings, rank(pack, typed, german, successors, ceilings)):
                counts = out[group][str(c)]
                if typed == target:
                    counts[0] += 1
                    counts[1] += fixed is not None
                else:
                    counts[2] += 1
                    counts[3] += fixed == target
                    counts[4] += fixed is not None and fixed != target
    return dict(out)

if __name__ == "__main__":
    pack = Pack(LAB/"wide.pack",False)
    if sys.argv[1] == "dev":
        rows = json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["dev"]
        cases = [(r["group"],r["context"],r["word"].lower()) for r in rows]
        ceilings = [1,2,4]
    else:
        cases = [line.split("\t")[:3] for line in Path(sys.argv[1]).read_text(encoding="utf-8").splitlines()]
        ceilings = [1,int(sys.argv[2])]
    print(json.dumps(trial(pack,cases,ceilings),indent=2))
