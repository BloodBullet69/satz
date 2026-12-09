"""The swipe encoder: a small temporal convolution network from a resampled trace to, per time step, a function
over the keyboard (cosine coefficients) and the share of steps that mean a key at all (CTC blank otherwise).

The model never sees letters, only positions: which key a step means is read off its function at the key centres
of the layout in use (swipe_common.key_basis). Training is CTC over the key sequence of the swiped word.
"""
import torch
from torch import nn
import torch.nn.functional as F

from swipe_common import FEATURES, POINTS

ORDER = 8


class Block(nn.Module):
    def __init__(self, width, dilation):
        super().__init__()
        self.depth = nn.Conv1d(width, width, 5, padding=2 * dilation, dilation=dilation, groups=width)
        self.norm = nn.LayerNorm(width)
        self.wide = nn.Linear(width, 3 * width)
        self.back = nn.Linear(3 * width, width)

    def forward(self, x):                                    # [B, T, C]
        y = self.depth(x.transpose(1, 2)).transpose(1, 2)
        return x + self.back(F.gelu(self.wide(self.norm(y))))


class Encoder(nn.Module):
    def __init__(self, width=128, dilations=(1, 2, 3, 5, 8), order=ORDER):
        super().__init__()
        self.inp = nn.Linear(FEATURES, width)
        self.blocks = nn.ModuleList(Block(width, d) for d in dilations)
        self.down = nn.Conv1d(width, width, 2, stride=2)
        self.norm = nn.LayerNorm(width)
        self.coef = nn.Linear(width, order * order)
        self.gate = nn.Linear(width, 1)

    def forward(self, x):                                    # [B, POINTS, FEATURES]
        h = self.inp(x)
        for b in self.blocks:
            h = b(h)
        h = self.norm(F.gelu(self.down(h.transpose(1, 2)).transpose(1, 2)))
        return self.coef(h), self.gate(h).squeeze(-1)       # [B, POINTS/2, order²], [B, POINTS/2]


def log_probs(coef, gate, basis):
    """CTC log probabilities [B, T, 1+K], blank first. basis: [B, K, order²] or [K, order²]."""
    logits = torch.einsum("btd,bkd->btk", coef, basis) if basis.dim() == 3 else coef @ basis.T
    keys = F.log_softmax(logits, -1) + F.logsigmoid(gate).unsqueeze(-1)
    return torch.cat([F.logsigmoid(-gate).unsqueeze(-1), keys], -1)


def features(u, v, aspect):
    """swipe_common.features in torch, [B, POINTS] each (aspect [B] or a number)."""
    def grad(a):
        g = torch.empty_like(a)
        g[:, 1:-1] = (a[:, 2:] - a[:, :-2]) / 2
        g[:, 0] = a[:, 1] - a[:, 0]
        g[:, -1] = a[:, -1] - a[:, -2]
        return g
    aspect = torch.as_tensor(aspect, dtype=u.dtype, device=u.device).reshape(-1, 1).expand_as(u)
    du, dv = grad(u), grad(v) * aspect
    return torch.stack([u - 5, v - 1.5, du, dv, torch.hypot(du, dv), aspect], -1)
