"""Screenshot comparator for the visual-parity gate (Pillow + numpy; run with `python -I`).

    python -I tests/visual/compare.py --ref tests/visual/reference/<gpu-id> --config 1280x720-s2 \
        --new <capture-dir> [--only gallery/] [--out tests/visual/output]
    python -I tests/visual/compare.py --ref <dir-of-pngs> --new <dir-of-pngs>      # plain dirs

<capture-dir> holds <name>.png files laid out like the references (e.g. gallery/fills.png);
every PNG found there is compared with the reference of the same name. With a reference root
(one that has manifest.json) --config picks the resolution/GUI-scale set and "same_as" entries
are followed.

A shot passes when, inside its Sigma-owned mask, at least --frac (99.95%) of the pixels have a
per-channel absolute difference <= --tol (2) and no pixel differs by more than --max (16).
Masks: masks/<first path component>.json, e.g. masks/gallery.json for gallery/fills:
    {"default": {"include": "all", "exclude": []},
     "shots": {"<fnmatch glob on the shot name>": {"include": [[x, y, w, h], ...], "exclude": [...]}}}
Rect values are pixels or w/h/cx/cy with an optional +-offset ("w-200", "cx+64"); negative
width/height mean "to the edge minus n". No mask file means the whole frame.

Output (gitignored): <out>/<config>/<name>.heat.png (reference dimmed to grey; blue <= tol,
orange <= max, red > max; masked-out area darkened; magenta box = failing bbox) and
<out>/<config>/report.json. Exit status 1 when any shot fails or is missing.
"""
import argparse
import fnmatch
import json
import os
import re
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))


def coord(v, w, h):
    if isinstance(v, (int, float)):
        return int(v)
    m = re.fullmatch(r'(w|h|cx|cy)?([+-]?\d+)?', v.replace(' ', ''))
    if not m or (m.group(1) is None and m.group(2) is None):
        raise ValueError('bad mask coordinate ' + v)
    base = {'w': w, 'h': h, 'cx': w // 2, 'cy': h // 2, None: 0}[m.group(1)]
    return base + int(m.group(2) or 0)


def rect_mask(rects, w, h, fill):
    m = np.zeros((h, w), bool)
    for r in rects:
        x, y = coord(r[0], w, h), coord(r[1], w, h)
        rw, rh = coord(r[2], w, h), coord(r[3], w, h)
        x2 = x + rw if rw >= 0 else w + rw
        y2 = y + rh if rh >= 0 else h + rh
        m[max(0, y):max(0, y2), max(0, x):max(0, x2)] = fill
    return m


def load_mask(name, w, h, mask_dir):
    path = os.path.join(mask_dir, name.split('/')[0] + '.json')
    spec = {'include': 'all', 'exclude': []}
    if os.path.exists(path):
        doc = json.load(open(path, encoding='utf-8'))
        spec = dict(doc.get('default', spec))
        for pat, s in doc.get('shots', {}).items():
            if fnmatch.fnmatch(name, pat):
                spec = dict(s)
    inc = spec.get('include', 'all')
    mask = np.ones((h, w), bool) if inc == 'all' else rect_mask(inc, w, h, True)
    if spec.get('exclude'):
        mask &= ~rect_mask(spec['exclude'], w, h, True)
    return mask


def ref_index(ref, config):
    man_path = os.path.join(ref, 'manifest.json')
    if not os.path.exists(man_path):
        return None
    if not config:
        sys.exit('--config is required with a reference root (manifest.json)')
    cfg = json.load(open(man_path, encoding='utf-8'))['configs'].get(config)
    if cfg is None:
        sys.exit(f'no config {config} in {man_path}')
    return {n: os.path.join(ref, e.get('file') or e['same_as']) for n, e in cfg.items()}


def heatmap(ref_img, delta, mask, tol, mx, bbox):
    grey = ref_img.mean(axis=2, keepdims=True).repeat(3, axis=2) * 0.35
    out = grey.copy()
    out[~mask] *= 0.35
    out[(delta > 0) & (delta <= tol) & mask] = (40, 110, 255)
    out[(delta > tol) & (delta <= mx) & mask] = (255, 150, 0)
    out[(delta > mx) & mask] = (255, 0, 0)
    im = Image.fromarray(out.astype(np.uint8))
    if bbox:
        ImageDraw.Draw(im).rectangle([bbox[0], bbox[1], bbox[0] + bbox[2] - 1, bbox[1] + bbox[3] - 1],
                                     outline=(255, 0, 255))
    return im


def compare(ref_path, new_path, name, args):
    a = np.asarray(Image.open(ref_path).convert('RGB'), dtype=np.int16)
    b = np.asarray(Image.open(new_path).convert('RGB'), dtype=np.int16)
    if a.shape != b.shape:
        return {'name': name, 'pass': False, 'error': f'size {b.shape[1]}x{b.shape[0]} != reference {a.shape[1]}x{a.shape[0]}'}
    h, w = a.shape[:2]
    delta = np.abs(a - b).max(axis=2)
    mask = load_mask(name, w, h, args.masks)
    n = int(mask.sum())
    d = delta[mask]
    within = int((d <= args.tol).sum())
    over = int((d > args.max).sum())
    frac = within / n if n else 1.0
    ok = frac >= args.frac and over == 0
    bad = (delta > args.tol) & mask
    bbox = None
    if bad.any():
        ys, xs = np.nonzero(bad)
        bbox = [int(xs.min()), int(ys.min()), int(xs.max() - xs.min() + 1), int(ys.max() - ys.min() + 1)]
    res = {'name': name, 'pass': bool(ok), 'within_tol': round(frac, 6), 'max_delta': int(d.max()) if n else 0,
           'over_max': over, 'over_tol': int(bad.sum()), 'mask_pixels': n, 'fail_bbox': bbox}
    if not ok or args.all_heatmaps:
        dst = os.path.join(args.out_dir, name + '.heat.png')
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        heatmap(a, delta, mask, args.tol, args.max, bbox).save(dst)
        res['heatmap'] = dst
    return res


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--ref', required=True)
    ap.add_argument('--new', required=True)
    ap.add_argument('--config')
    ap.add_argument('--only', default='', help='name prefix filter, comma-separated, e.g. gallery/ or world/,clickgui/')
    ap.add_argument('--masks', default=os.path.join(HERE, 'masks'))
    ap.add_argument('--out', default=os.path.join(HERE, 'output'))
    ap.add_argument('--tol', type=int, default=2)
    ap.add_argument('--max', type=int, default=16)
    ap.add_argument('--frac', type=float, default=0.9995)
    ap.add_argument('--all-heatmaps', action='store_true')
    args = ap.parse_args()
    only = tuple(args.only.split(','))
    args.out_dir = os.path.join(args.out, args.config or 'plain')

    index = ref_index(args.ref, args.config)
    shots = []  # (name, path) of the new captures: manifest.jsonl if present, else every PNG
    man = os.path.join(args.new, 'manifest.jsonl')
    if os.path.exists(man):
        with open(man, encoding='utf-8') as f:
            for line in f:
                if line.strip():
                    e = json.loads(line)
                    shots.append((e['name'], os.path.join(args.new, e['file'])))
    else:
        for dp, _, fns in os.walk(args.new):
            for fn in sorted(fns):
                if fn.endswith('.png') and not fn.endswith('.heat.png'):
                    p = os.path.join(dp, fn)
                    shots.append((os.path.relpath(p, args.new)[:-4].replace(os.sep, '/'), p))
    results = []
    for name, path in shots:
        if not name.startswith(only):
            continue
        ref_path = index.get(name) if index is not None else os.path.join(args.ref, name + '.png')
        if not ref_path or not os.path.exists(ref_path):
            results.append({'name': name, 'pass': False, 'error': 'no reference'})
            continue
        results.append(compare(ref_path, path, name, args))
    if index is not None:
        seen = {r['name'] for r in results}
        for n in sorted(index):
            if n.startswith(only) and n not in seen:
                results.append({'name': n, 'pass': False, 'error': 'missing in --new'})

    results.sort(key=lambda r: r['name'])
    os.makedirs(args.out_dir, exist_ok=True)
    passed = sum(r['pass'] for r in results)
    with open(os.path.join(args.out_dir, 'report.json'), 'w', encoding='utf-8', newline='\n') as f:
        json.dump({'config': args.config, 'passed': passed, 'total': len(results), 'tol': args.tol,
                   'max': args.max, 'frac': args.frac, 'results': results}, f, indent=1)
    for r in results:
        if r['pass']:
            print(f"PASS {r['name']}  {r['within_tol'] * 100:.3f}% <= {args.tol}, max {r['max_delta']}")
        elif 'error' in r:
            print(f"FAIL {r['name']}  {r['error']}")
        else:
            print(f"FAIL {r['name']}  {r['within_tol'] * 100:.3f}% <= {args.tol}, max {r['max_delta']}, "
                  f"{r['over_max']} px > {args.max}, bbox {r['fail_bbox']}  {r.get('heatmap', '')}")
    print(f'{passed}/{len(results)} passed  ({args.out_dir})')
    return 0 if results and passed == len(results) else 1


if __name__ == '__main__':
    sys.exit(main())
