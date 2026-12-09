"""Checks that SwipeTrace.java computes the model input exactly as the training code does (random traces).

Usage: python check_trace.py   (needs javac; prints the largest difference, fails above 1e-3)
"""
import subprocess
import sys
import tempfile
import types
from pathlib import Path

import numpy as np
import torch

import swipe_common as sc
import train

ROOT = Path(__file__).resolve().parents[2]


def python_features(u, v, t, aspect, width):
    _, by_path, _, length = sc.resample(u, v, t, aspect)
    if length <= 1e-6:
        return None
    by_path[:, 2] = np.clip(by_path[:, 2], 0, 5000)
    p = torch.tensor(by_path[None].astype(np.float32))

    one = types.SimpleNamespace(layout=torch.zeros(1, dtype=torch.long), path=p, time=p[:, :, :2],
                                aspect=torch.tensor([aspect], dtype=torch.float32), duration=torch.zeros(1))
    lay = types.SimpleNamespace(centres=torch.zeros(1, 2, 2), mask=torch.ones(1, 2, dtype=torch.bool), width=torch.tensor([float(width)]))
    x, _, _ = train.batch(one, torch.tensor([0]), lay, "path")
    return x[0].numpy()


def main():
    rng = np.random.default_rng(7)
    lines, expected = [], []
    for case in range(300):
        n = int(rng.integers(2, 120))
        u = np.cumsum(rng.normal(0, .4, n)) + 5; v = np.clip(np.cumsum(rng.normal(0, .15, n)) + 1.5, -.5, 3.5)
        t = np.cumsum(rng.choice([0, 4, 8, 8, 9, 16, 120], n)).astype(float)
        if case % 10 == 0:
            u[n // 2:] = u[n // 2]; v[n // 2:] = v[n // 2]      # the finger rests
        aspect, width = float(rng.uniform(.8, 1.6)), float(rng.choice([10, 11]))
        lines.append(" ".join([repr(aspect), repr(width), str(n)] + [repr(float(x)) for trio in zip(u, v, t) for x in trio]))
        expected.append(python_features(u, v, t, aspect, width))
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-d", tmp, str(ROOT / "app/src/ink/satz/SwipeTrace.java"),
                        str(ROOT / "app/swipe/java/SwipeTraceCheck.java")], check=True)
        out = subprocess.run(["java", "-cp", tmp, "ink.satz.SwipeTraceCheck"], input="\n".join(lines) + "\n", capture_output=True, text=True, check=True).stdout
    worst = 0.0
    for line, want in zip(out.strip().split("\n"), expected):
        if want is None or line == "null":
            assert want is None and line == "null", "one side has no path"
            continue
        got = np.array(line.split(" "), dtype=np.float32).reshape(want.shape)
        worst = max(worst, float(np.abs(got - want).max()))
    print("largest difference", worst)
    sys.exit(worst > 1e-3)


if __name__ == "__main__":
    main()
