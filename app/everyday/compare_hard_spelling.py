"""Join touch trials by intended word and typed input. Exclude one-edit accidents and mistouches."""
from collections import defaultdict
import json
from pathlib import Path
import sys

from compare_spaces import load_trials


def distance(left, right):
    rows = [list(range(len(right) + 1))]
    for i, char in enumerate(left, 1):
        row = [i]
        for j, target in enumerate(right, 1):
            cost = min(row[-1] + 1, rows[-1][j] + 1, rows[-1][j-1] + (char != target))
            if i > 1 and j > 1 and char == right[j-2] and left[i-2] == target:
                cost = min(cost, rows[-2][j-2] + 1)
            row.append(cost)
        rows.append(row)
    return rows[-1][-1]


def compare(directory):
    groups = defaultdict(lambda: dict(total=0, distance_excluded=0, input_excluded=0, paired=0, satz=0, gboard=0))
    left = load_trials(directory / "v2-hard-spelling.log")
    right = load_trials(directory / "gboard-hard-spelling.log")
    if len(left) != 24:
        raise ValueError("Incomplete panel")
    for a, b in zip(left, right, strict=True):
        if any(a[k] != b[k] for k in ("group", "word", "typed")):
            raise ValueError("Inputs differ")
        group = groups[a["group"]]
        group["total"] += 1
        if distance(a["word"], a["typed"]) != 2:
            group["distance_excluded"] += 1
        elif not (a["valid"] and b["valid"]):
            group["input_excluded"] += 1
        else:
            group["paired"] += 1
            group["satz"] += a["inserted"]
            group["gboard"] += b["inserted"]
    return dict(groups)


if __name__ == "__main__":
    print(json.dumps(compare(Path(sys.argv[1])), indent=2))
