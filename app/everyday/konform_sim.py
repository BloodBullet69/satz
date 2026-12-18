"""Simulation behind docs/research/konforme-schwellen.md (B1): does a test of "false replacements per correctly typed
word <= alpha" keep its error level when the words of one text unit depend on each other, and how many units does it need?

No Satz code and no text is involved: clusters (text units) with N correctly typed words of a group and X false
replacements among them are drawn from stated distributions. Tests of H0 "rate >= alpha" at level delta:
  words     exact binomial test over all words as if they were independent (what a Wilson or Clopper-Pearson bound does)
  one       exact binomial test on one word drawn from every cluster (valid, wasteful)
  cluster   the cluster betting test of the paper: K_c = prod(1 + c / (1 - alpha) * (alpha * N_i - X_i) / m),
            N_i capped at m by a random subsample; reject when K >= 1/delta.
            c1, c05: K_1 and K_0.5 alone; mix: K = K_1 / 2 + K_0.5 / 4 + K_0.25 / 4 (the paper's default)
Dependence models at a true word rate r:
  independent  every word wrong with probability r
  repeat       errors come three at a time in one cluster (a name that recurs in a text), same rate r
  block        a cluster is wrong as a whole with probability r (the worst case a distribution-free test must cover)

Usage: python konform_sim.py results/konform/sim.json        (numpy only, a few minutes)
"""
import json
import math
import sys

import numpy as np

DELTA = 0.05
MIX = ((1.0, 0.5), (0.5, 0.25), (0.25, 0.25))


def binom_cdf(k, n, p):
    return sum(math.exp(math.lgamma(n + 1) - math.lgamma(i + 1) - math.lgamma(n - i + 1) + i * math.log(p) + (n - i) * math.log1p(-p))
               for i in range(k + 1))


def most_errors(n, alpha):
    """Largest k for which the exact binomial test still rejects H0 (rate >= alpha) at DELTA; -1 when none does."""
    k = -1
    while binom_cdf(k + 1, n, alpha) <= DELTA:
        k += 1
    return k


def draw(rng, reps, n, size, rate, model):
    """X per replicate and cluster (reps x n), every cluster with `size` words."""
    if model == "independent":
        return rng.binomial(size, rate, size=(reps, n))
    burst = size if model == "block" else min(3, size)
    return np.where(rng.random((reps, n)) < rate * size / burst, burst, 0)


def reject(rng, x, size, alpha, m, grid):
    """Share of replicates in which each test rejects H0, for every cluster count in grid (prefixes of the same draws)."""
    reps, n = x.shape
    one = np.cumsum(rng.random((reps, n)) < x / size, axis=1)  # the one drawn word is wrong with probability X/N
    total = np.cumsum(x, axis=1)
    kept = min(size, m)
    xc = rng.hypergeometric(x, size - x, kept) if size > m else x  # errors among the m words kept
    with np.errstate(divide="ignore"):
        log_k = {c: np.cumsum(np.log1p(c / (1 - alpha) * (alpha * kept - xc) / m), axis=1) for c, _ in MIX}
    out = []
    for g in grid:
        mix = sum(w * np.exp(np.minimum(log_k[c][:, g - 1], 50)) for c, w in MIX)
        out.append(dict(clusters=g,
                        words=float((total[:, g - 1] <= most_errors(g * size, alpha)).mean()),
                        one=float((one[:, g - 1] <= most_errors(g, alpha)).mean()),
                        c1=float((log_k[1.0][:, g - 1] >= math.log(1 / DELTA)).mean()),
                        c05=float((log_k[0.5][:, g - 1] >= math.log(1 / DELTA)).mean()),
                        mix=float((mix >= 1 / DELTA).mean())))
    return out


def main(path):
    rng = np.random.default_rng(20261216)
    out = dict(delta=DELTA, level=[], power=[], needed_for_90=[])
    # 1. Level: true rate exactly alpha (the edge of H0); a valid test rejects in at most 5 % of the replicates.
    for alpha, n, size in ((0.002, 3000, 15), (0.002, 6000, 4), (0.005, 1500, 15)):
        for model in ("independent", "repeat", "block"):
            x = draw(rng, 4000, n, size, alpha, model)
            out["level"].append(dict(alpha=alpha, words_per_cluster=size, m=size, model=model, **reject(rng, x, size, alpha, size, [n])[0]))
    # 2. Power: share of runs that certify, by true rate, dependence, cluster size and count (alpha 0.2 %).
    alpha = 0.002
    grid = [1000, 1500, 1750, 2000, 2500, 3000, 3500, 4000, 5000, 6000, 8000, 10000, 12000, 16000]
    for size, m in ((15, 15), (4, 4), (15, 4)):
        for share in (0.0, 0.25, 0.5):
            for model in ("independent", "repeat"):
                if share == 0 and model == "repeat":
                    continue
                x = draw(rng, 1000, grid[-1], size, alpha * share, model)
                rows = reject(rng, x, size, alpha, m, grid)
                head = dict(alpha=alpha, true_rate=alpha * share, model=model, words_per_cluster=size, m=m)
                out["power"].append(dict(**head, runs=rows))
                # smallest count of the grid from which every larger count certifies in at least 90 % of the runs
                need = {}
                for test in ("one", "c1", "c05", "mix"):
                    ok = [r["clusters"] for i, r in enumerate(rows) if all(s[test] >= 0.9 for s in rows[i:])]
                    need[test] = ok[0] if ok else None
                out["needed_for_90"].append(dict(**head, **need))
    with open(path, "w", encoding="utf-8") as f:
        json.dump(out, f, indent=1)
        f.write("\n")


if __name__ == "__main__":
    main(sys.argv[1])
