# Zerlegt den Clip in freigestellte Einzelbilder. Der Kühlschrank steht still: seine Kontur wird einmal
# aus allen Bildern bestimmt und geglättet. Pro Bild kommt nur dazu, was farbig über den Rand hinausragt.
import glob, os, sys
import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage as ndi

SRC = sorted(glob.glob('/home/claude/clip/full/f*.png'))
OUT = '/home/claude/clip/out'
os.makedirs(OUT, exist_ok=True)
for f in glob.glob(OUT + '/*'): os.remove(f)

def background(a):
    """Helle, farblose Fläche, die mit dem Bildrand verbunden ist."""
    mn = a.min(axis=2); sat = a.max(axis=2) - mn
    cand = (mn >= 186) & (sat <= 9)
    lab, n = ndi.label(cand)
    edge = np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))
    return np.isin(lab, edge[edge > 0])

def largest(mask, min_area=0):
    lab, n = ndi.label(mask)
    if not n: return mask
    sizes = ndi.sum(mask, lab, range(1, n + 1))
    if min_area: return np.isin(lab, 1 + np.where(sizes >= min_area)[0])
    return lab == 1 + int(np.argmax(sizes))

frames = [np.asarray(Image.open(f).convert('RGB')).astype(np.int16) for f in SRC]
fgs = [~background(a) for a in frames]
stable = np.mean(fgs, axis=0) >= 0.9
stable = largest(ndi.binary_fill_holes(ndi.binary_opening(stable, iterations=3)))
fridge = ndi.gaussian_filter(stable.astype(np.float32), 4) > 0.5      # glatte Kontur
core = ndi.binary_erosion(fridge, iterations=4)
box = None
masks = []
for a, fg0 in zip(frames, fgs):
    mn = a.min(axis=2); sat = a.max(axis=2) - mn
    out = fg0 & ~core & ((sat >= 22) | (mn <= 135))                    # farbige Lebensmittel am und ausserhalb des Rands
    out = ndi.binary_fill_holes(ndi.binary_closing(out, iterations=3))
    out = largest(ndi.binary_opening(out, iterations=2), min_area=1200)
    fg = ndi.binary_closing(fridge | out, iterations=2)                # keine Naht zwischen Kühlschrank und Lebensmittel
    fg = ndi.binary_erosion(ndi.binary_fill_holes(fg), iterations=2)   # heller Saum bleibt draussen
    ys, xs = np.where(fg)
    b = (xs.min(), ys.min(), xs.max(), ys.max())
    box = b if box is None else (min(box[0], b[0]), min(box[1], b[1]), max(box[2], b[2]), max(box[3], b[3]))
    masks.append(fg)
h, w = frames[0].shape[:2]
pad = 14
box = (int(max(0, box[0] - pad)), int(max(0, box[1] - pad)), int(min(w, box[2] + pad)), int(min(h, box[3] + pad)))
print('Ausschnitt', box, 'Seitenverhältnis', round((box[2] - box[0]) / (box[3] - box[1]), 3))
W = int(sys.argv[1]) if len(sys.argv) > 1 else 820
Q = int(sys.argv[2]) if len(sys.argv) > 2 else 70
total = 0
for i, (a, fg) in enumerate(zip(frames, masks)):
    im = Image.fromarray(a.astype(np.uint8), 'RGB').convert('RGBA')
    im.putalpha(Image.fromarray((fg * 255).astype(np.uint8), 'L').filter(ImageFilter.GaussianBlur(1.1)))
    c = im.crop(box)
    c = c.resize((W, round(W * c.height / c.width)), Image.LANCZOS)
    p = f'{OUT}/f{i:03d}.webp'
    c.save(p, quality=Q, alpha_quality=75, method=6)
    total += os.path.getsize(p)
print(len(masks), 'Bilder,', c.size, ',', total // 1024, 'KB gesamt,', total // 1024 // len(masks), 'KB pro Bild')
