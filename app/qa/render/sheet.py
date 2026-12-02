#!/usr/bin/env python3
"""Kontaktbogen: sheet.py out.png <Breite je Bild> <max. Höhe> [Beschriftung::]bild.png ...

Skaliert jedes Bild auf die Breite, schneidet es auf die Höhe und stellt die Bilder nebeneinander.
Mit "Beschriftung::" steht der Text über dem Bild (Schrift der App).
"""
import os, sys
from PIL import Image, ImageDraw, ImageFont

out, width, maxh = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
items = [a.split("::", 1) if "::" in a else ["", a] for a in sys.argv[4:]]
ims = []
for _, path in items:
    im = Image.open(path).convert("RGB")
    h = round(im.height * width / im.width)
    im = im.resize((width, h), Image.LANCZOS)
    ims.append(im.crop((0, 0, width, maxh)) if h > maxh else im)
gap, labelled = 16, any(label for label, _ in items)
top = gap + (round(width * .075) if labelled else 0)
sheet = Image.new("RGB", (len(ims) * width + (len(ims) + 1) * gap, max(i.height for i in ims) + top + gap), (38, 38, 44))
font = None
if labelled:
    ttf = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "fonts", "inter_semibold.ttf")
    font = ImageFont.truetype(ttf, round(width * .042)) if os.path.exists(ttf) else ImageFont.load_default()
draw, x = ImageDraw.Draw(sheet), gap
for (label, _), im in zip(items, ims):
    if label:
        draw.text((x + 2, gap + round(width * .008)), label, fill=(214, 214, 222), font=font)
    sheet.paste(im, (x, top)); x += width + gap
sheet.save(out, optimize=True)
print(out, sheet.size)
