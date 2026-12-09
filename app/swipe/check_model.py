"""Checks that SwipeModel.java turns the ONNX model's output into the same probabilities as the training code.

Usage: python check_model.py <run folder with model.pt and swipe.onnx> <onnxruntime jar>
Prints the largest difference in ln probability over values above -20, fails above 1e-3.
"""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
import torch

import swipe_common as sc
import train
from swipe_model import Encoder

ROOT = Path(__file__).resolve().parents[2]


def main():
    run, jar = Path(sys.argv[1]), sys.argv[2]
    state = torch.load(run / "model.pt", map_location="cpu")
    model = Encoder(width=state["width"]); model.load_state_dict(state["model"]); model.eval()
    rng = np.random.default_rng(11)
    lines, expected = [], []
    for case in range(40):
        layout = (sc.QWERTY, sc.QWERTZ, sc.QWERTZ_UMLAUT)[case % 3]
        centres = np.array(layout.centres, dtype=np.float64); width = float(layout.width)
        x = torch.tensor(rng.normal(0, 1 + case % 4, (1, sc.POINTS, 7)).astype(np.float32))
        i = torch.arange(8).view(1, 1, -1)
        c = torch.tensor(centres, dtype=torch.float32)[None]
        bx = torch.cos(np.pi * i * (c[:, :, 0:1] / width).clamp(0, 1)); by = torch.cos(np.pi * i * (c[:, :, 1:2] / 3).clamp(0, 1))
        basis = (bx.unsqueeze(-1) * by.unsqueeze(-2)).flatten(2)
        with torch.no_grad():
            expected.append(train.log_probs(model, x, basis, torch.ones(1, len(centres), dtype=torch.bool))[0].numpy())
        lines.append(" ".join([repr(width), str(len(centres))] + [repr(float(q)) for q in centres.flatten()] + [repr(float(q)) for q in x.flatten()]))
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-cp", jar, "-d", tmp, str(ROOT / "app/src/ink/satz/SwipeTrace.java"),
                        str(ROOT / "app/src/ink/satz/SwipeModel.java"), str(ROOT / "app/swipe/java/SwipeModelCheck.java")], check=True)
        out = subprocess.run(["java", "-cp", tmp + os.pathsep + jar, "ink.satz.SwipeModelCheck", str(run / "swipe.onnx")],
                             input="\n".join(lines) + "\n", capture_output=True, text=True, check=True).stdout
    worst = 0.0
    for line, want in zip(out.strip().split("\n"), expected):
        got = np.array(line.split(" "), dtype=np.float32).reshape(want.shape)
        seen = want > -20
        worst = max(worst, float(np.abs(got - want)[seen].max()))
    print("largest difference", worst)
    sys.exit(worst > 1e-3)


if __name__ == "__main__":
    main()
