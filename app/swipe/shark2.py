"""Approach A, the geometric baseline: SHARK2-style template matching (Kristensson and Zhai 2004) on the same swipes.

Every lexicon word is the line through its key centres, resampled to 32 points uniform along the path, as is the
swipe. Candidates are the words whose first and last key lie near the swipe's ends. Score: location channel
(mean point distance in key widths), shape channel (the same after moving both to their centroid and scaling to
unit size) and the lexicon prior:  -(location/sl)² / 2 - (shape/ss)² / 2 + W · ln prior.
sl, ss and W are chosen on a slice of the training swipes, never on dev.

Usage: python shark2.py <prepared dir> <out.json> [--dev swipe-1-dev] [--tune swipe-1-train] [--limit 0]
"""
import argparse
import itertools
import json
import unicodedata
from pathlib import Path

import numpy as np
import torch

import swipe_common as sc
from train import Layouts

N = 32


def even(points, n=N):
    """[M, P, 2] polylines to n points uniform along each path (torch)."""
    step = (points[:, 1:] - points[:, :-1]).norm(dim=-1)
    arc = torch.cat([torch.zeros_like(step[:, :1]), step.cumsum(1)], 1)
    total = arc[:, -1:].clamp(min=1e-6)
    grid = torch.linspace(0, 1, n, device=points.device).view(1, -1) * total
    hi = torch.searchsorted(arc.contiguous(), grid.contiguous()).clamp(1, points.shape[1] - 1)
    lo = hi - 1
    a0, a1 = arc.gather(1, lo), arc.gather(1, hi)
    f = ((grid - a0) / (a1 - a0).clamp(min=1e-6)).clamp(0, 1).unsqueeze(-1)
    take = lambda i: points.gather(1, i.unsqueeze(-1).expand(-1, -1, 2))
    return take(lo) * (1 - f) + take(hi) * f


def unit(p):
    p = p - p.mean(1, keepdim=True)
    size = (p.amax(1) - p.amin(1)).amax(-1).clamp(min=.5)     # a tap-like swipe keeps its size
    return p / size.view(-1, 1, 1)


def templates(frame, words, prior, device, aspect):
    rows, ids, longest = [], [], 0
    for i, w in enumerate(words):
        if prior[i] <= 0:
            continue
        seq = frame.sequence(w)
        if seq:
            rows.append(seq); ids.append(i); longest = max(longest, len(seq))
    pts = torch.zeros(len(rows), max(longest, 2), 2)
    centres = torch.tensor(frame.centres) * torch.tensor([1.0, aspect])
    for j, seq in enumerate(rows):
        c = centres[seq]
        pts[j, :len(seq)] = c; pts[j, len(seq):] = c[-1]
    pts = pts.to(device)
    t = even(pts)
    return t, unit(t), pts[:, 0], torch.stack([centres[r[-1]] for r in rows]).to(device), torch.tensor(ids, device=device)


def run(z, rows, frame_of, lex, device, params, radius=1.6, keep=512):
    """For every parameter set: hits at rank 1 and within 3 over the given rows."""
    words, prior = lex
    logprior = torch.log(torch.tensor(prior).clamp(min=1e-12)).to(device)
    own = bytes(z["layouts"]).decode("utf-8").split("\n")
    swiped = bytes(z["words"]).decode("utf-8").split("\n")
    index = {w: i for i, w in enumerate(words)}
    top1, top3, n = np.zeros(len(params)), np.zeros(len(params)), 0
    cache = {}
    for i in rows:
        name, aspect = own[z["layout"][i]], 1.4
        if name not in cache:
            cache[name] = templates(frame_of[name], words, prior, device, aspect)
        t, tu, first, last, ids = cache[name]
        w = unicodedata.normalize("NFC", swiped[i]).lower().strip(".,;:!?\"()[]")
        p = torch.tensor(z["path"][i][:, :2].astype(np.float32), device=device) * torch.tensor([1.0, aspect], device=device)
        p = even(p.unsqueeze(0))
        near = ((first - p[0, 0]).norm(dim=-1) < radius) & ((last - p[0, -1]).norm(dim=-1) < radius)
        cand = torch.nonzero(near).squeeze(1)
        n += 1
        if len(cand) == 0:
            continue
        location = (t[cand] - p).norm(dim=-1).mean(1)
        shape = (tu[cand] - unit(p)).norm(dim=-1).mean(1)
        target = index.get(w, -1)
        mine = torch.nonzero(ids[cand] == target).squeeze(1)
        if len(mine) == 0:
            continue
        lp = logprior[ids[cand]]
        for k, (sl, ss, weight) in enumerate(params):
            score = -(location / sl) ** 2 / 2 - (shape / ss) ** 2 / 2 + weight * lp
            better = int((score > score[mine[0]]).sum())
            top1[k] += better == 0; top3[k] += better < 3
    return top1 / max(n, 1), top3 / max(n, 1), n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("data", type=Path); ap.add_argument("out", type=Path)
    ap.add_argument("--dev", default="swipe-1-dev"); ap.add_argument("--tune", default="swipe-1-train")
    ap.add_argument("--limit", type=int, default=0); ap.add_argument("--tune-rows", type=int, default=3000)
    ap.add_argument("--device", default="cuda" if torch.cuda.is_available() else "cpu")
    a = ap.parse_args()
    layouts = Layouts(a.data / "layouts.json")
    words, _, prior = sc.read_lexicon()
    grid = list(itertools.product([.3, .45, .6, .8], [.04, .07, .1, .15], [.5, 1.0, 1.5]))
    z = np.load(a.data / (a.tune + ".npz"))
    rows = np.random.default_rng(1).choice(len(z["aspect"]), min(a.tune_rows, len(z["aspect"])), replace=False)
    t1, t3, n = run(z, rows, layouts.frames, (words, prior), a.device, grid)
    best = int(np.argmax(t1))
    z = np.load(a.data / (a.dev + ".npz"))
    rows = range(len(z["aspect"]) if not a.limit else min(a.limit, len(z["aspect"])))
    d1, d3, dn = run(z, rows, layouts.frames, (words, prior), a.device, [grid[best]])
    result = {"approach": "A, SHARK2-style", "tuned_on": a.tune, "tune_n": int(n), "tune_top1": float(t1[best]),
              "parameters": {"location_sigma": grid[best][0], "shape_sigma": grid[best][1], "prior_weight": grid[best][2]},
              "dev": a.dev, "dev_n": int(dn), "dev_top1": float(d1[0]), "dev_top3": float(d3[0])}
    a.out.parent.mkdir(parents=True, exist_ok=True)
    a.out.write_text(json.dumps(result, indent=1))
    print(json.dumps(result))


if __name__ == "__main__":
    main()
