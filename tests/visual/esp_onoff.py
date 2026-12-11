"""esp_onoff.py <old_dir> <new_dir>: on-minus-off comparison of jello-esp shots (vanilla 1.16 vs 26.3 cancels out).
For every pair, the overlay mask in each client is max|on - off| > 16; prints old/new overlay px, IoU, and how many
pixels of the overlap have the same on-minus-off delta (within 16) in both clients. Deltas, not absolute colours:
under a translucent fill the absolute colour mostly measures the (different) sky behind it."""
import sys
import numpy as np
from PIL import Image

PAIRS = [('vanilla', 'scene'), ('shadow', 'scene'), ('sims', 'scene'), ('box_outline', 'scene'),
         ('scene_after_esp', 'scene'), ('chestesp_outline', 'scene'), ('chestesp_box', 'scene'),
         ('tracers', 'scene'), ('nametags', 'scene'), ('search', 'search_off'), ('search_blocks', 'search_off'), ('projectiles', 'projectiles_off'),
         ('xray', 'xray_off')]


def load(d, name):
    return np.asarray(Image.open(f'{d}/esp/{name}.png').convert('RGB'), dtype=int)


old_dir, new_dir = sys.argv[1], sys.argv[2]
for on, off in PAIRS:
    mo = np.abs(load(old_dir, on) - load(old_dir, off)).max(axis=2) > 16
    mn = np.abs(load(new_dir, on) - load(new_dir, off)).max(axis=2) > 16
    inter, union = (mo & mn).sum(), (mo | mn).sum()
    iou = inter / union if union else 1.0
    do, dn = load(old_dir, on) - load(old_dir, off), load(new_dir, on) - load(new_dir, off)
    same = (np.abs(do - dn).max(axis=2) <= 16) & mo & mn
    col = same.sum() / inter if inter else 1.0
    print(f'{on:18s} vs {off:16s} overlay old {int(mo.sum()):7d}  new {int(mn.sum()):7d}  IoU {iou:6.1%}  '
          f'same delta in overlap {col:6.1%}')
