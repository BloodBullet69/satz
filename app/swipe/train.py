"""Trains the swipe encoder (swipe_model.Encoder) on prepared swipes (prep.py) and writes what the Java side needs.

  python train.py <prepared dir> <out dir> [--train swipe-1-train[,other-train*4]] [--dev swipe-1-dev] [--view path|time]
                  [--epochs 30] [--batch 512] [--lr 3e-3] [--width 128] [--limit N] [--augment [--warp]] [--doubles]
  python train.py <prepared dir> <out dir> --emit swipe-1-dev,swipe-5-swipe5   (needs <out dir>/model.pt)

Training is CTC over the key sequence of the swiped word on the layout it was swiped on. The dev figure printed
per epoch is lexicon-free: the share of swipes whose most likely key sequence, read greedily, is exactly the
word's. Word accuracy with the lexicon and context is measured in Java (SwipeBench) on the emitted step
probabilities, with the decoder the app uses.
"""
import argparse
import json
import math
import struct
import time
import unicodedata
from pathlib import Path

import numpy as np
import torch
import torch.nn.functional as F

import swipe_common as sc
from swipe_model import Encoder, ORDER

MAX_TARGET = 28


class Layouts:
    def __init__(self, path):
        raw = json.loads(Path(path).read_text(encoding="utf-8"))
        self.names = sorted(raw)
        self.frames = {n: sc.Frame(raw[n]["keys"], raw[n]["centres"], raw[n]["width"], n) for n in self.names}
        most = max(len(f.keys) for f in self.frames.values())
        self.centres = torch.zeros(len(self.names), most, 2)
        self.mask = torch.zeros(len(self.names), most, dtype=torch.bool)
        self.width = torch.zeros(len(self.names))
        for i, n in enumerate(self.names):
            f = self.frames[n]
            self.centres[i, :len(f.keys)] = torch.tensor(f.centres); self.mask[i, :len(f.keys)] = True; self.width[i] = f.width


class Split:
    def __init__(self, path, layouts, doubles=False, limit=0):
        z = np.load(path)
        words = bytes(z["words"]).decode("utf-8").split("\n")
        own = bytes(z["layouts"]).decode("utf-8").split("\n")
        n = len(words) if not limit else min(limit, len(words))
        self.words = words[:n]
        self.layout = torch.tensor([layouts.names.index(own[i]) for i in z["layout"][:n]], dtype=torch.long)
        self.time = torch.from_numpy(z["time"][:n].astype(np.float32))
        self.path = torch.from_numpy(z["path"][:n].astype(np.float32))
        self.aspect = torch.from_numpy(z["aspect"][:n]); self.duration = torch.from_numpy(z["duration"][:n])
        self.target = torch.zeros(n, MAX_TARGET, dtype=torch.long); self.length = torch.zeros(n, dtype=torch.long)
        cache = {}
        for i, w in enumerate(self.words):
            name = own[z["layout"][i]]
            seq = cache.get((name, w))
            if seq is None:
                seq = layouts.frames[name].sequence(unicodedata.normalize("NFC", w).lower(), collapse=not doubles) or []
                cache[(name, w)] = seq
            if 0 < len(seq) <= MAX_TARGET:
                self.target[i, :len(seq)] = torch.tensor(seq) + 1; self.length[i] = len(seq)
        self.meta = {k: z[k][:n] for k in ("word_idx", "session", "sentence", "shard", "language", "invalid", "distance", "id", "points", "length")}
        self.languages = bytes(z["languages"]).decode("utf-8").split("\n")

    def to(self, device):
        for k in ("layout", "time", "path", "aspect", "duration", "target", "length"):
            setattr(self, k, getattr(self, k).to(device))
        return self

    def add(self, other, times=1):
        """Appends another split's swipes for training, times over (a small set next to a large one)."""
        for k in ("layout", "time", "path", "aspect", "duration", "target", "length"):
            setattr(self, k, torch.cat([getattr(self, k)] + [getattr(other, k)] * times))
        self.words = self.words + other.words * times
        self.meta = None                                                      # a mix is for training only
        return self


def grad(a):
    g = torch.empty_like(a)
    g[:, 1:-1] = (a[:, 2:] - a[:, :-2]) / 2
    g[:, 0] = a[:, 1] - a[:, 0]
    g[:, -1] = a[:, -1] - a[:, -2]
    return g


def batch(split, idx, layouts, view, augment=False, warp=False, reverse=None):
    """Model input [B, 64, 7], key basis [B, K, order²], key mask [B, K] for the rows idx.

    augment: mirrored left to right, stretched and shifted, swipe and keys together. warp adds what makes the net
    read places instead of one layout: upside down, turned, sheared, a wider range of sizes. reverse [B] bool:
    these swipes run backwards (the caller turns their targets around).
    """
    lay = split.layout[idx]
    centres, mask, width = layouts.centres[lay], layouts.mask[lay], layouts.width[lay]
    source = split.path[idx] if view == "path" else split.time[idx]
    if reverse is not None:
        source = torch.where(reverse.view(-1, 1, 1), source.flip(1), source)
    u, v, aspect = source[:, :, 0], source[:, :, 1], split.aspect[idx]
    if augment:
        b = len(idx)
        r = lambda lo, hi: torch.rand(b, device=u.device) * (hi - lo) + lo
        mirror = torch.rand(b, device=u.device) < .5
        su, sv, tu, tv = r(.9, 1.1), r(.9, 1.1), r(-.25, .25), r(-.15, .15)
        def move(x, y):
            x = torch.where(mirror.view(-1, 1), width.view(-1, 1) - x, x)
            x = (x - width.view(-1, 1) / 2) * su.view(-1, 1) + width.view(-1, 1) / 2 + tu.view(-1, 1)
            y = (y - 1.5) * sv.view(-1, 1) + 1.5 + tv.view(-1, 1)
            return x, y
        u, v = move(u, v)
        cu, cv = move(centres[:, :, 0], centres[:, :, 1])
        aspect = aspect * sv / su
        if warp:
            flip = torch.rand(b, device=u.device) < .5
            angle, shear, size = r(-.2, .2), r(-.25, .25), r(.85, 1.2)
            cos, sin, w, asp = torch.cos(angle).view(-1, 1), torch.sin(angle).view(-1, 1), width.view(-1, 1), aspect.view(-1, 1)
            def turn(x, y):                                                   # in key widths around the middle of the keys
                x, y = x - w / 2, (y - 1.5) * asp
                y = torch.where(flip.view(-1, 1), -y, y)
                x = x + shear.view(-1, 1) * y
                x, y = (cos * x - sin * y) * size.view(-1, 1), (sin * x + cos * y) * size.view(-1, 1)
                return x + w / 2, y / asp + 1.5
            u, v = turn(u, v)
            cu, cv = turn(cu, cv)
            # Keys pushed off the canvas are pulled back in, swipe and keys alike, so that no two keys fall together at its edge.
            far = 1e6
            lo_u = torch.where(mask, cu, torch.full_like(cu, far)).amin(1); hi_u = torch.where(mask, cu, torch.full_like(cu, -far)).amax(1)
            lo_v = torch.where(mask, cv, torch.full_like(cv, far)).amin(1); hi_v = torch.where(mask, cv, torch.full_like(cv, -far)).amax(1)
            fu = torch.clamp((width - .5) / (hi_u - lo_u).clamp(min=1e-3), max=1).view(-1, 1)
            fv = torch.clamp(2.5 / (hi_v - lo_v).clamp(min=1e-3), max=1).view(-1, 1)
            mu, mv = ((lo_u + hi_u) / 2).view(-1, 1), ((lo_v + hi_v) / 2).view(-1, 1)
            fit = lambda x, m, f, off: (x - m) * f + m + off
            # shift only as far as needed to bring the outermost keys a quarter key inside
            off_u = torch.clamp(.25 - ((lo_u.view(-1, 1) - mu) * fu + mu), min=0) - torch.clamp(((hi_u.view(-1, 1) - mu) * fu + mu) - (w - .25), min=0)
            off_v = torch.clamp(.25 - ((lo_v.view(-1, 1) - mv) * fv + mv), min=0) - torch.clamp(((hi_v.view(-1, 1) - mv) * fv + mv) - 2.75, min=0)
            u, cu = fit(u, mu, fu, off_u), fit(cu, mu, fu, off_u)
            v, cv = fit(v, mv, fv, off_v), fit(cv, mv, fv, off_v)
            aspect = aspect * fv.view(-1) / fu.view(-1)
        centres = torch.stack([cu, cv], -1)
    a = aspect.view(-1, 1).expand_as(u)
    du, dv = grad(u), grad(v) * a
    if view == "path":
        last = torch.log1p(source[:, :, 2] / 50)
    else:
        last = torch.log1p(split.duration[idx] / 1000).view(-1, 1).expand_as(u)
    x = torch.stack([u - width.view(-1, 1) / 2, v - 1.5, du, dv, torch.hypot(du, dv), a, last], -1)
    i = torch.arange(ORDER, device=u.device).view(1, 1, -1)
    bx = torch.cos(math.pi * i * (centres[:, :, 0:1] / width.view(-1, 1, 1)).clamp(0, 1))
    by = torch.cos(math.pi * i * (centres[:, :, 1:2] / 3).clamp(0, 1))
    basis = (bx.unsqueeze(-1) * by.unsqueeze(-2)).flatten(2)
    return x, basis, mask


def log_probs(model, x, basis, mask):
    coef, gate = model(x)
    logits = torch.einsum("btd,bkd->btk", coef, basis).masked_fill(~mask.unsqueeze(1), -1e9)
    keys = F.log_softmax(logits, -1) + F.logsigmoid(gate).unsqueeze(-1)
    return torch.cat([F.logsigmoid(-gate).unsqueeze(-1), keys], -1)


@torch.no_grad()
def evaluate(model, split, layouts, view, size=2048):
    model.eval()
    hit = total = 0
    loss = 0.0
    for a in range(0, len(split.words), size):
        idx = torch.arange(a, min(a + size, len(split.words)), device=split.layout.device)
        idx = idx[split.length[idx] > 0]
        lp = log_probs(model, *batch(split, idx, layouts, view))
        loss += F.ctc_loss(lp.transpose(0, 1), split.target[idx], torch.full((len(idx),), lp.shape[1], device=lp.device),
                           split.length[idx], reduction="sum", zero_infinity=True).item()
        best = lp.argmax(-1)
        keep = (best != 0) & (best != F.pad(best, (1, 0))[:, :-1])
        for row, k, target, n in zip(best.tolist(), keep.tolist(), split.target[idx].tolist(), split.length[idx].tolist()):
            hit += [c for c, use in zip(row, k) if use] == target[:n]
        total += len(idx)
    return hit / max(total, 1), loss / max(total, 1), total


def emit(model, split, layouts, view, path, name):
    """Step probabilities and model input of every swipe for SwipeBench: two binary files and one line per swipe."""
    model.eval()
    keys = int(layouts.mask.sum(1).max())
    with open(path / (name + ".emit"), "wb") as f, open(path / (name + ".trace"), "wb") as trace, \
            open(path / (name + ".tsv"), "w", encoding="utf-8", newline="\n") as meta:
        steps = sc.POINTS // 2
        f.write(struct.pack(">iiii", 0x53574950, len(split.words), steps, keys))
        trace.write(struct.pack(">iiii", 0x53575452, len(split.words), sc.POINTS, 7))     # the model input, for the geometry
        for a in range(0, len(split.words), 2048):
            idx = torch.arange(a, min(a + 2048, len(split.words)), device=split.layout.device)
            with torch.no_grad():
                x, basis, mask = batch(split, idx, layouts, view)
                lp = log_probs(model, x, basis, mask)[:, :, :keys + 1].clamp(min=-1e4)
            f.write(lp.cpu().numpy().astype(">f4").tobytes())
            trace.write(x.cpu().numpy().astype(">f4").tobytes())
            for i in idx.tolist():
                m = split.meta
                meta.write("\t".join(str(v) for v in (
                    split.words[i].replace("\t", " "), layouts.names[int(split.layout[i])], split.languages[int(m["language"][i])],
                    int(m["shard"][i]), int(m["session"][i]), int(m["sentence"][i]), int(m["word_idx"][i]), int(bool(m["invalid"][i])),
                    float(m["distance"][i]), int(m["points"][i]), float(m["length"][i]))) + "\n")
    with open(path / "layouts.tsv", "w", encoding="utf-8", newline="\n") as f:
        for n in layouts.names:
            f.write(n + "\t" + layouts.frames[n].keys + "\n")
    with open(path / "centres.tsv", "w", encoding="utf-8", newline="\n") as f:     # name, key widths across, u,v of every key
        for n in layouts.names:
            frame = layouts.frames[n]
            f.write(n + "\t" + repr(float(frame.width)) + "\t" + ";".join("%r,%r" % (float(c[0]), float(c[1])) for c in frame.centres) + "\n")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("data", type=Path); ap.add_argument("out", type=Path)
    ap.add_argument("--train", default="swipe-1-train"); ap.add_argument("--dev", default="swipe-1-dev")
    ap.add_argument("--view", default="path", choices=["path", "time"])
    ap.add_argument("--epochs", type=int, default=30); ap.add_argument("--batch", type=int, default=512)
    ap.add_argument("--lr", type=float, default=3e-3); ap.add_argument("--width", type=int, default=128)
    ap.add_argument("--limit", type=int, default=0); ap.add_argument("--augment", action="store_true")
    ap.add_argument("--warp", action="store_true", help="with --augment: also upside down, turned, sheared, resized, one in ten backwards")
    ap.add_argument("--doubles", action="store_true"); ap.add_argument("--emit", default="")
    ap.add_argument("--device", default="cuda" if torch.cuda.is_available() else "cpu"); ap.add_argument("--seed", type=int, default=1)
    a = ap.parse_args()
    a.out.mkdir(parents=True, exist_ok=True)
    torch.manual_seed(a.seed)
    layouts = Layouts(a.data / "layouts.json")
    for k in ("centres", "mask", "width"):
        setattr(layouts, k, getattr(layouts, k).to(a.device))
    if a.emit:
        state = torch.load(a.out / "model.pt", map_location=a.device)
        model = Encoder(width=state["width"]).to(a.device)
        model.load_state_dict(state["model"])
        for name in a.emit.split(","):
            emit(model, Split(a.data / (name + ".npz"), layouts, state["doubles"]).to(a.device), layouts, state["view"], a.out, name)
        return
    model = Encoder(width=a.width).to(a.device)
    train = None
    for part in a.train.split(","):                                           # "swipe-1-train,swipe-5-train*4"
        name, _, times = part.partition("*")
        one = Split(a.data / (name + ".npz"), layouts, a.doubles, a.limit)
        train = one if train is None else train.add(one, int(times or 1))
        if train is one and times:
            raise SystemExit("the first training split takes no factor")
    train = train.to(a.device)
    dev = Split(a.data / (a.dev + ".npz"), layouts, a.doubles, 20000 if a.limit else 0).to(a.device)
    usable = torch.nonzero(train.length > 0).squeeze(1)
    steps = a.epochs * (len(usable) // a.batch)
    optimizer = torch.optim.AdamW(model.parameters(), lr=a.lr, weight_decay=.01)
    schedule = torch.optim.lr_scheduler.OneCycleLR(optimizer, a.lr, total_steps=steps, pct_start=.1)
    print("train", len(usable), "dev", len(dev.words), "parameters", sum(p.numel() for p in model.parameters()), "device", a.device, flush=True)
    log = []
    for epoch in range(a.epochs):
        model.train()
        order = usable[torch.randperm(len(usable), device=a.device)]
        started, seen, total = time.time(), 0, 0.0
        for b in range(len(order) // a.batch):
            idx = order[b * a.batch:(b + 1) * a.batch]
            target, length, reverse = train.target[idx], train.length[idx], None
            if a.warp:                                                        # one swipe in ten runs backwards, and so does its word
                reverse = torch.rand(len(idx), device=a.device) < .1
                at = torch.arange(target.shape[1], device=a.device).view(1, -1)
                back = torch.gather(target, 1, (length.view(-1, 1) - 1 - at).clamp(min=0)) * (at < length.view(-1, 1))
                target = torch.where(reverse.view(-1, 1), back, target)
            lp = log_probs(model, *batch(train, idx, layouts, a.view, a.augment, a.warp, reverse))
            loss = F.ctc_loss(lp.transpose(0, 1), target, torch.full((len(idx),), lp.shape[1], device=lp.device),
                              length, zero_infinity=True)
            optimizer.zero_grad(set_to_none=True); loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            optimizer.step(); schedule.step()
            total += loss.item(); seen += 1
        exact, dev_loss, n = evaluate(model, dev, layouts, a.view)
        row = {"epoch": epoch + 1, "train_loss": total / max(seen, 1), "dev_loss": dev_loss, "dev_exact": exact, "dev_n": n, "seconds": time.time() - started}
        log.append(row); print(json.dumps(row), flush=True)
        torch.save({"model": model.state_dict(), "view": a.view, "doubles": a.doubles, "width": a.width, "args": vars(a) | {"data": str(a.data), "out": str(a.out)}}, a.out / "model.pt")
    (a.out / "train-log.json").write_text(json.dumps({"args": {k: str(v) for k, v in vars(a).items()}, "epochs": log}, indent=1))
    model.eval().cpu()
    torch.onnx.export(model, torch.zeros(1, sc.POINTS, 7), str(a.out / "swipe.onnx"), input_names=["trace"], output_names=["coef", "gate"],
                      dynamic_axes={"trace": {0: "batch"}, "coef": {0: "batch"}, "gate": {0: "batch"}}, opset_version=17, dynamo=False)


if __name__ == "__main__":
    main()
