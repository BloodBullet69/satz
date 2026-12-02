#!/usr/bin/env python3
"""Convert Lucide SVG icons into Android VectorDrawable XML (stdlib only).

Usage:
  python tools/lucide_to_vector.py <svg_dir> <out_dir> [--stroke 2] [--prefix ic_lucide_]

Get more icons (pin the same version used in this package):
  https://cdn.jsdelivr.net/npm/lucide-static@1.66.0/icons/<name>.svg

Output: one <prefix><name>.xml per icon, 24dp, white strokes. Tint at the usage
site (Compose: Icon(painterResource(..), tint = ...); Views: app:tint).
Path data is re-serialised with explicit separators, because compact SVG arc
flags such as "a4 4 0 01-3-4" are mis-parsed by some Android PathParser versions.
"""
import os, re, sys, xml.etree.ElementTree as ET

NUM = re.compile(r'[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?')
ARGS = {'M':2,'L':2,'H':1,'V':1,'C':6,'S':4,'Q':4,'T':2,'A':7,'Z':0}

def fmt(v):
    s = ('%.4f' % v).rstrip('0').rstrip('.')
    return '0' if s in ('-0', '') else s

def normalize_path(d):
    out, i, cmd = [], 0, None
    while i < len(d):
        c = d[i]
        if c.isspace() or c == ',':
            i += 1; continue
        if c.upper() in ARGS:
            cmd = c; i += 1; out.append(cmd)
            if cmd.upper() == 'Z': continue
        n, args = ARGS[cmd.upper()], []
        while len(args) < n:
            while i < len(d) and (d[i].isspace() or d[i] == ','): i += 1
            if cmd.upper() == 'A' and len(args) in (3, 4):   # single-char flags
                args.append(float(d[i])); i += 1; continue
            m = NUM.match(d, i)
            if not m: raise ValueError('bad path near %r' % d[i:i+12])
            args.append(float(m.group())); i = m.end()
        out.append(' '.join(fmt(a) for a in args))
        if cmd == 'M': cmd = 'L'          # implicit lineto after moveto
        elif cmd == 'm': cmd = 'l'
    return ' '.join(out)

def f(e, k, default=0.0):
    v = e.get(k); return float(v) if v not in (None, '') else default

def shape_to_path(tag, e):
    if tag == 'path': return normalize_path(e.get('d'))
    if tag in ('circle', 'ellipse'):
        cx, cy = f(e,'cx'), f(e,'cy')
        rx = f(e,'r') if tag == 'circle' else f(e,'rx'); ry = f(e,'r') if tag == 'circle' else f(e,'ry')
        return 'M%s %s A%s %s 0 1 0 %s %s A%s %s 0 1 0 %s %s Z' % tuple(map(fmt, (
            cx-rx, cy, rx, ry, cx+rx, cy, rx, ry, cx-rx, cy)))
    if tag == 'line':
        return 'M%s %s L%s %s' % tuple(map(fmt, (f(e,'x1'), f(e,'y1'), f(e,'x2'), f(e,'y2'))))
    if tag in ('polyline', 'polygon'):
        p = [float(x) for x in NUM.findall(e.get('points'))]
        s = 'M' + ' L'.join('%s %s' % (fmt(p[j]), fmt(p[j+1])) for j in range(0, len(p), 2))
        return s + (' Z' if tag == 'polygon' else '')
    if tag == 'rect':
        x, y, w, h = f(e,'x'), f(e,'y'), f(e,'width'), f(e,'height')
        rx = f(e,'rx', None) if e.get('rx') else None; ry = f(e,'ry', None) if e.get('ry') else None
        rx = rx if rx is not None else (ry or 0); ry = ry if ry is not None else rx
        rx, ry = min(rx, w/2), min(ry, h/2)
        if rx == 0:
            return 'M%s %s H%s V%s H%s Z' % tuple(map(fmt, (x, y, x+w, y+h, x)))
        return ('M%s %s H%s A%s %s 0 0 1 %s %s V%s A%s %s 0 0 1 %s %s H%s '
                'A%s %s 0 0 1 %s %s V%s A%s %s 0 0 1 %s %s Z') % tuple(map(fmt, (
            x+rx, y, x+w-rx, rx, ry, x+w, y+ry, y+h-ry, rx, ry, x+w-rx, y+h, x+rx,
            rx, ry, x, y+h-ry, y+ry, rx, ry, x+rx, y)))
    raise ValueError('unsupported element <%s>' % tag)

def convert(svg_path, stroke):
    root = ET.parse(svg_path).getroot()
    vb = root.get('viewBox', '0 0 24 24').split()
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             '<!-- Lucide icon "%s" (lucide-static 1.66.0, ISC License, see assets/lucide/LICENSE) -->'
             % os.path.basename(svg_path)[:-4],
             '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
             '    android:width="24dp" android:height="24dp"',
             '    android:viewportWidth="%s" android:viewportHeight="%s">' % (vb[2], vb[3])]
    for e in root.iter():
        tag = e.tag.split('}')[-1]
        if tag in ('svg', 'title', 'desc', 'g'): continue
        filled = e.get('fill') == 'currentColor'
        attrs = ['android:pathData="%s"' % shape_to_path(tag, e)]
        if filled: attrs.append('android:fillColor="#FFFFFFFF"')
        attrs += ['android:strokeColor="#FFFFFFFF"', 'android:strokeWidth="%s"' % fmt(stroke),
                  'android:strokeLineCap="round"', 'android:strokeLineJoin="round"']
        lines.append('    <path\n        ' + '\n        '.join(attrs) + ' />')
    lines.append('</vector>')
    return '\n'.join(lines) + '\n'

def main(argv):
    if len(argv) < 2: sys.exit(__doc__)
    src, dst = argv[0], argv[1]
    stroke = float(argv[argv.index('--stroke')+1]) if '--stroke' in argv else 2.0
    prefix = argv[argv.index('--prefix')+1] if '--prefix' in argv else 'ic_lucide_'
    os.makedirs(dst, exist_ok=True); n = 0
    for name in sorted(os.listdir(src)):
        if not name.endswith('.svg'): continue
        out = os.path.join(dst, prefix + name[:-4].replace('-', '_') + '.xml')
        with open(out, 'w', encoding='utf-8', newline='\n') as fh:
            fh.write(convert(os.path.join(src, name), stroke))
        n += 1
    print('converted %d icons -> %s' % (n, dst))

if __name__ == '__main__':
    main(sys.argv[1:])
