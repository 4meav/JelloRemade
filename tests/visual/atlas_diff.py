"""Compare Slick font-atlas / texture dumps (index.json written by the capture fork's CaptureDump).

    python -I tests/visual/atlas_diff.py <dump-a> <dump-b> [<dump-c> ...]

The first dump is the baseline. For every texture (by name) and every font (by field name) it
reports whether the uploaded RGBA bytes (sha256) and the glyph tables match, and for differing
textures the share of differing bytes and the largest per-byte difference. Exit 1 on any drift.
"""
import json
import os
import sys

import numpy as np
from PIL import Image


def load(d):
    idx = json.load(open(os.path.join(d, 'index.json'), encoding='utf-8'))
    tex = {}
    for t in idx['textures']:
        tex.setdefault(t['name'], t)  # first upload of a name
    fonts = {}
    for f in idx['fonts']:
        fonts[f.get('field') or f.get('awtFont')] = f
    return idx, tex, fonts


def pixels(d, t):
    return np.asarray(Image.open(os.path.join(d, t['file'])), dtype=np.int16)


def main():
    dirs = sys.argv[1:]
    if len(dirs) < 2:
        sys.exit(__doc__)
    base_dir = dirs[0]
    base_idx, base_tex, base_fonts = load(base_dir)
    drift = 0
    print(f"baseline {base_dir}: java {base_idx.get('javaVendor')} {base_idx.get('javaVersion')}, {len(base_tex)} textures, {len(base_fonts)} fonts")
    for d in dirs[1:]:
        idx, tex, fonts = load(d)
        print(f"\n== {d}: java {idx.get('javaVendor')} {idx.get('javaVersion')}")
        for name in sorted(set(base_tex) | set(tex)):
            a, b = base_tex.get(name), tex.get(name)
            if a is None or b is None:
                print(f'  texture {name}: only in {"baseline" if b is None else d}')
                drift += 1
                continue
            if a['sha256'] == b['sha256']:
                continue
            drift += 1
            msg = f'  texture {name}: sha differs'
            if (a['width'], a['height']) == (b['width'], b['height']):
                pa, pb = pixels(base_dir, a), pixels(d, b)
                if pa.shape == pb.shape:
                    diff = np.abs(pa - pb)
                    msg += f', {100.0 * (diff > 0).mean():.3f}% bytes differ, max {int(diff.max())}'
            else:
                msg += f', size {a["width"]}x{a["height"]} vs {b["width"]}x{b["height"]}'
            print(msg)
        for name in sorted(set(base_fonts) | set(fonts)):
            a, b = base_fonts.get(name), fonts.get(name)
            if a is None or b is None:
                print(f'  font {name}: only in {"baseline" if b is None else d}')
                drift += 1
                continue
            if a.get('atlasSha256') != b.get('atlasSha256'):
                print(f'  font {name}: atlas bytes differ')
                drift += 1
            if a.get('glyphs') != b.get('glyphs') or a.get('fontHeight') != b.get('fontHeight'):
                n = sum(1 for x, y in zip(a.get('glyphs', []), b.get('glyphs', [])) if x != y)
                print(f'  font {name}: glyph table differs ({n} glyphs), fontHeight {a.get("fontHeight")} vs {b.get("fontHeight")}')
                drift += 1
        print(f'  -> {"identical" if drift == 0 else "drift"}')
    print(f'\n{drift} differences')
    return 1 if drift else 0


if __name__ == '__main__':
    sys.exit(main())
