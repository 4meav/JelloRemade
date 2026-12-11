"""Collect repeated capture runs into the reference set.

    python -I tests/visual/collect_refs.py <runs-root> <scenario> [--gpu-id ID]

<runs-root>/<scenario>/<config>-r<n>/ are the per-repeat output dirs written by the old-client
capture fork (capture/capture-set.sh): manifest.jsonl + env.json + PNGs. For every config the
repeats must be byte-identical (sha256); the first repeat is copied to
tests/visual/reference/<gpu-id>/<config>/<name>.png. A GUI-scale-4 image identical to the
same resolution at scale 2 is not stored again: its manifest entry says "same_as".
The reference manifest.json is merged, so scenarios can be collected one at a time.
"""
import argparse
import json
import os
import re
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def read_manifest(run_dir):
    shots = {}
    with open(os.path.join(run_dir, 'manifest.jsonl'), encoding='utf-8') as f:
        for line in f:
            if line.strip():
                e = json.loads(line)
                shots[e['name']] = e
    return shots


def gpu_id(env):
    r = env.get('glRenderer', '')
    v = env.get('glVersion', '')
    m = re.search(r'(RTX|GTX|RX|Arc)\s*(\d+\w*)(\s*Ti)?', r)
    model = (m.group(1) + m.group(2) + ('ti' if m.group(3) else '')).lower() if m else re.sub(r'\W+', '-', r).strip('-').lower()
    vendor = env.get('glVendor', '').split()[0].lower() if env.get('glVendor') else 'gpu'
    d = re.search(r'(\d+\.\d+)\s*$', v)
    return f"{vendor}-{model}-{d.group(1) if d else 'driver'}"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('runs_root')
    ap.add_argument('scenario')
    ap.add_argument('--gpu-id')
    args = ap.parse_args()

    base = os.path.join(args.runs_root, args.scenario)
    runs = {}
    for d in sorted(os.listdir(base)):
        m = re.fullmatch(r'(\d+x\d+-s\d+)-r(\d+)', d)
        if m:
            runs.setdefault(m.group(1), []).append(os.path.join(base, d))
    if not runs:
        sys.exit('no runs under ' + base)

    env = json.load(open(os.path.join(next(iter(runs.values()))[0], 'env.json'), encoding='utf-8'))
    gid = args.gpu_id or gpu_id(env)
    ref_root = os.path.join(HERE, 'reference', gid)
    os.makedirs(ref_root, exist_ok=True)
    man_path = os.path.join(ref_root, 'manifest.json')
    man = json.load(open(man_path, encoding='utf-8')) if os.path.exists(man_path) else {}
    man.setdefault('gpu', gid)
    man['env'] = env
    configs = man.setdefault('configs', {})

    problems = 0
    order = sorted(runs, key=lambda c: (c.split('-s')[0], int(c.split('-s')[1])))
    for cfg in order:
        dirs = runs[cfg]
        shots = [read_manifest(d) for d in dirs]
        names = sorted(set().union(*[s.keys() for s in shots]))
        res, scale = cfg.split('-s')
        twin = configs.get(f'{res}-s2') if scale != '2' else None
        out = configs.setdefault(cfg, {})
        for n in names:
            present = [s[n] for s in shots if n in s]
            shas = sorted({p['sha256'] for p in present})
            stable = len(present) == len(dirs) and len(shas) == 1
            entry = {'sha256': present[0]['sha256'], 'width': present[0]['width'], 'height': present[0]['height'],
                     'repeats': len(present), 'stable': stable}
            if not stable:
                entry['repeat_sha256'] = [s[n]['sha256'] if n in s else None for s in shots]
                problems += 1
            dst = os.path.join(ref_root, cfg, n + '.png')
            if twin and n in twin and twin[n]['sha256'] == entry['sha256'] and 'file' in twin[n]:
                entry['same_as'] = twin[n]['file']
                if os.path.exists(dst):
                    os.remove(dst)
            else:
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                shutil.copyfile(os.path.join(dirs[0], present[0]['file']), dst)
                entry['file'] = f'{cfg}/{n}.png'
            out[n] = entry
        print(f'{cfg}: {len(names)} shots, {len(dirs)} repeats, '
              f'{sum(1 for n in names if not out[n]["stable"])} unstable, '
              f'{sum(1 for n in names if "same_as" in out[n])} same as scale 2')

    with open(man_path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(man, f, indent=1, sort_keys=True)
    total = sum(os.path.getsize(os.path.join(dp, fn)) for dp, _, fns in os.walk(ref_root) for fn in fns)
    print(f'reference {gid}: {total / 1e6:.1f} MB; {problems} unstable shots')
    return 1 if problems else 0


if __name__ == '__main__':
    sys.exit(main())
